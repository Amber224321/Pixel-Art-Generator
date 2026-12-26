//! Pixel Art Generator — 高速 Rust JNI コア（外部クレート依存ゼロ）
//! 提供関数:
//!   - kmeansExtractPalette: Redmean色距離・並列 K-Means 減色
//!   - boxBlurArgb: 並列・キャッシュ最適化 セパラブル ARGB ボックスブラー
//!   - areaAverageScale: 並列 エリアアベレージ縮小
//!   - medianScale: 並列 メディアン（中央値）縮小
//!   - lanczosScale: 並列 Lanczos-2 分離可能リサンプリング
//!   - edgePreservingDenoise: LUT最適化・並列 3x3 バイラテラル風ノイズ除去
//!   - floydSteinbergDither: フラット配列・整数Redmean高速 誤差拡散ディザ
//!   - simpleQuantize: 並列・整数Redmean高速 パレット減色

use std::ffi::c_void;
use std::ptr;
use std::thread;

type JInt = i32;
type JSize = i32;
type JBoolean = u8;
type JDouble = f64;
type JFloat = f32;
type JObject = *mut c_void;
type JClass = JObject;
type JArray = JObject;
type JIntArray = JObject;
type JNIEnv = *mut *const *const c_void;

// JDK 17 jni.h で検証済みの JNINativeInterface_ vtable インデックス
const IDX_GET_ARRAY_LENGTH: usize = 171;
const IDX_NEW_INT_ARRAY: usize = 179;
const IDX_GET_INT_ARRAY_ELEMENTS: usize = 187;
const IDX_RELEASE_INT_ARRAY_ELEMENTS: usize = 195;
const IDX_SET_INT_ARRAY_REGION: usize = 211;
const JNI_ABORT: JInt = 2;

type GetArrayLengthFn = unsafe extern "system" fn(JNIEnv, JArray) -> JSize;
type NewIntArrayFn = unsafe extern "system" fn(JNIEnv, JSize) -> JIntArray;
type GetIntArrayElementsFn =
    unsafe extern "system" fn(JNIEnv, JIntArray, *mut JBoolean) -> *mut JInt;
type ReleaseIntArrayElementsFn = unsafe extern "system" fn(JNIEnv, JIntArray, *mut JInt, JInt);
type SetIntArrayRegionFn = unsafe extern "system" fn(JNIEnv, JIntArray, JSize, JSize, *const JInt);

#[inline]
unsafe fn vtable_fn(env: JNIEnv, index: usize) -> *const c_void {
    *((*env).add(index))
}

unsafe fn read_jint_array(env: JNIEnv, arr: JIntArray) -> Option<Vec<i32>> {
    if env.is_null() || arr.is_null() {
        return None;
    }
    let get_len: GetArrayLengthFn = std::mem::transmute(vtable_fn(env, IDX_GET_ARRAY_LENGTH));
    let len = get_len(env, arr);
    if len <= 0 {
        return Some(Vec::new());
    }
    let get_elems: GetIntArrayElementsFn =
        std::mem::transmute(vtable_fn(env, IDX_GET_INT_ARRAY_ELEMENTS));
    let release_elems: ReleaseIntArrayElementsFn =
        std::mem::transmute(vtable_fn(env, IDX_RELEASE_INT_ARRAY_ELEMENTS));

    let ptr = get_elems(env, arr, ptr::null_mut());
    if ptr.is_null() {
        return None;
    }
    let slice = std::slice::from_raw_parts(ptr, len as usize);
    let out = slice.to_vec();
    release_elems(env, arr, ptr, JNI_ABORT);
    Some(out)
}

unsafe fn make_jint_array(env: JNIEnv, data: &[i32]) -> JIntArray {
    let new_arr: NewIntArrayFn = std::mem::transmute(vtable_fn(env, IDX_NEW_INT_ARRAY));
    let arr = new_arr(env, data.len() as JSize);
    if arr.is_null() || data.is_empty() {
        return arr;
    }
    let set_region: SetIntArrayRegionFn =
        std::mem::transmute(vtable_fn(env, IDX_SET_INT_ARRAY_REGION));
    set_region(env, arr, 0, data.len() as JSize, data.as_ptr());
    arr
}

#[inline(always)]
fn redmean_dist_sq(r1: i64, g1: i64, b1: i64, r2: i64, g2: i64, b2: i64) -> i64 {
    let r_mean = (r1 + r2) >> 1;
    let dr = r1 - r2;
    let dg = g1 - g2;
    let db = b1 - b2;
    (((512 + r_mean) * dr * dr) >> 8) + 4 * dg * dg + (((767 - r_mean) * db * db) >> 8)
}

#[inline(always)]
fn closest_palette_rgb(r: i64, g: i64, b: i64, pal_rgb: &[[i64; 3]]) -> [i64; 3] {
    let mut min_d = i64::MAX;
    let mut best = pal_rgb[0];
    for &c in pal_rgb {
        let d = redmean_dist_sq(r, g, b, c[0], c[1], c[2]);
        if d < min_d {
            min_d = d;
            best = c;
        }
    }
    best
}

#[inline(always)]
fn worker_count() -> usize {
    thread::available_parallelism()
        .map(|v| v.get())
        .unwrap_or(1)
        .clamp(1, 8)
}

#[inline(always)]
fn xorshift64(state: &mut u64) -> u64 {
    let mut x = *state;
    x ^= x << 13;
    x ^= x >> 7;
    x ^= x << 17;
    *state = x;
    x
}

// ============================================================================
// 1. K-Means 減色パレット抽出
// ============================================================================

fn kmeans_extract_impl(argb: &[i32], width: usize, height: usize, k_colors: usize) -> Vec<i32> {
    if argb.is_empty() || width == 0 || height == 0 || k_colors == 0 {
        return Vec::new();
    }
    let total = width * height;
    if argb.len() < total {
        return Vec::new();
    }

    let step = ((total as f64 / 50_000.0).sqrt() as usize).max(1);
    let mut samples: Vec<[u8; 3]> = Vec::with_capacity((total / (step * step)).min(60_000) + 1);
    let mut y = 0;
    while y < height {
        let row = y * width;
        let mut x = 0;
        while x < width {
            let p = argb[row + x] as u32;
            if ((p >> 24) & 0xFF) >= 128 {
                samples.push([
                    ((p >> 16) & 0xFF) as u8,
                    ((p >> 8) & 0xFF) as u8,
                    (p & 0xFF) as u8,
                ]);
            }
            x += step;
        }
        y += step;
    }

    if samples.is_empty() {
        return vec![0x000000, 0xFFFFFF];
    }

    let k = k_colors.min(samples.len());
    let mut centroids: Vec<[f64; 3]> = Vec::with_capacity(k);
    let mut rng_state: u64 = 42 ^ 0x9E37_79B9_7F4A_7C15;
    for _ in 0..k {
        let idx = (xorshift64(&mut rng_state) as usize) % samples.len();
        let px = samples[idx];
        centroids.push([px[0] as f64, px[1] as f64, px[2] as f64]);
    }

    let n = samples.len();
    let num_threads = worker_count();
    let use_parallel = n >= 8_000 && num_threads > 1;
    let mut prev_assignments = vec![u32::MAX; n];

    for _iter in 0..15 {
        let c_int: Vec<[i64; 3]> = centroids
            .iter()
            .map(|c| [c[0] as i64, c[1] as i64, c[2] as i64])
            .collect();

        let (sum, count, changed) = if use_parallel {
            let chunk_size = (n + num_threads - 1) / num_threads;
            let mut partials: Vec<(Vec<[i64; 3]>, Vec<usize>, bool)> = Vec::with_capacity(num_threads);
            thread::scope(|scope| {
                let mut handles = Vec::with_capacity(num_threads);
                for (s_chunk, p_chunk) in samples.chunks(chunk_size).zip(prev_assignments.chunks_mut(chunk_size)) {
                    let c_ref = &c_int;
                    handles.push(scope.spawn(move || {
                        let mut local_sum = vec![[0i64; 3]; k];
                        let mut local_cnt = vec![0usize; k];
                        let mut local_changed = false;
                        for (px, prev) in s_chunk.iter().zip(p_chunk.iter_mut()) {
                            let pr = px[0] as i64;
                            let pg = px[1] as i64;
                            let pb = px[2] as i64;
                            let mut min_d = i64::MAX;
                            let mut best = 0usize;
                            for (ci, cc) in c_ref.iter().enumerate() {
                                let d = redmean_dist_sq(pr, pg, pb, cc[0], cc[1], cc[2]);
                                if d < min_d {
                                    min_d = d;
                                    best = ci;
                                }
                            }
                            if *prev != best as u32 {
                                *prev = best as u32;
                                local_changed = true;
                            }
                            local_sum[best][0] += pr;
                            local_sum[best][1] += pg;
                            local_sum[best][2] += pb;
                            local_cnt[best] += 1;
                        }
                        (local_sum, local_cnt, local_changed)
                    }));
                }
                for h in handles {
                    if let Ok(part) = h.join() {
                        partials.push(part);
                    }
                }
            });
            let mut total_sum = vec![[0i64; 3]; k];
            let mut total_cnt = vec![0usize; k];
            let mut any_changed = false;
            for (ls, lc, ch) in partials {
                any_changed |= ch;
                for ci in 0..k {
                    total_sum[ci][0] += ls[ci][0];
                    total_sum[ci][1] += ls[ci][1];
                    total_sum[ci][2] += ls[ci][2];
                    total_cnt[ci] += lc[ci];
                }
            }
            (total_sum, total_cnt, any_changed)
        } else {
            let mut total_sum = vec![[0i64; 3]; k];
            let mut total_cnt = vec![0usize; k];
            let mut any_changed = false;
            for (px, prev) in samples.iter().zip(prev_assignments.iter_mut()) {
                let pr = px[0] as i64;
                let pg = px[1] as i64;
                let pb = px[2] as i64;
                let mut min_d = i64::MAX;
                let mut best = 0usize;
                for (ci, cc) in c_int.iter().enumerate() {
                    let d = redmean_dist_sq(pr, pg, pb, cc[0], cc[1], cc[2]);
                    if d < min_d {
                        min_d = d;
                        best = ci;
                    }
                }
                if *prev != best as u32 {
                    *prev = best as u32;
                    any_changed = true;
                }
                total_sum[best][0] += pr;
                total_sum[best][1] += pg;
                total_sum[best][2] += pb;
                total_cnt[best] += 1;
            }
            (total_sum, total_cnt, any_changed)
        };

        if !changed {
            break;
        }
        for ci in 0..k {
            if count[ci] > 0 {
                let inv = 1.0 / (count[ci] as f64);
                centroids[ci][0] = (sum[ci][0] as f64) * inv;
                centroids[ci][1] = (sum[ci][1] as f64) * inv;
                centroids[ci][2] = (sum[ci][2] as f64) * inv;
            }
        }
    }

    centroids
        .iter()
        .map(|c| {
            let r = c[0].round().clamp(0.0, 255.0) as i32;
            let g = c[1].round().clamp(0.0, 255.0) as i32;
            let b = c[2].round().clamp(0.0, 255.0) as i32;
            (r << 16) | (g << 8) | b
        })
        .collect()
}

// ============================================================================
// 2. 高速並列セパラブル ARGB ボックスブラー（縦パスも行並列化）
// ============================================================================

#[inline]
fn box_blur_row_slice(src: &[i32], out: &mut [i32], width: usize, y_start: usize, y_count: usize, radius: usize) {
    let span = (radius * 2 + 1) as i32;
    let r_i = radius as isize;
    let w_i = width as isize;

    for ly in 0..y_count {
        let row = (y_start + ly) * width;
        let o_row = ly * width;
        let mut sa = 0i32;
        let mut sr = 0i32;
        let mut sg = 0i32;
        let mut sb = 0i32;
        for k in -r_i..=r_i {
            let cx = k.clamp(0, w_i - 1) as usize;
            let p = src[row + cx] as u32;
            sa += ((p >> 24) & 0xFF) as i32;
            sr += ((p >> 16) & 0xFF) as i32;
            sg += ((p >> 8) & 0xFF) as i32;
            sb += (p & 0xFF) as i32;
        }
        for x in 0..width {
            out[o_row + x] =
                ((sa / span) << 24) | ((sr / span) << 16) | ((sg / span) << 8) | (sb / span);
            let x_out = (x as isize - r_i).max(0) as usize;
            let x_in = (x as isize + r_i + 1).min(w_i - 1) as usize;
            let p_out = src[row + x_out] as u32;
            let p_in = src[row + x_in] as u32;
            sa += (((p_in >> 24) & 0xFF) as i32) - (((p_out >> 24) & 0xFF) as i32);
            sr += (((p_in >> 16) & 0xFF) as i32) - (((p_out >> 16) & 0xFF) as i32);
            sg += (((p_in >> 8) & 0xFF) as i32) - (((p_out >> 8) & 0xFF) as i32);
            sb += ((p_in & 0xFF) as i32) - ((p_out & 0xFF) as i32);
        }
    }
}

fn box_blur_argb_impl(src: &[i32], width: usize, height: usize, radius: usize) -> Vec<i32> {
    let total = width * height;
    if src.is_empty() || width == 0 || height == 0 || src.len() < total {
        return Vec::new();
    }
    if radius == 0 {
        return src[..total].to_vec();
    }

    let mut tmp = vec![0i32; total];
    let mut dst = vec![0i32; total];
    let num_threads = worker_count();
    let span = (radius * 2 + 1) as i32;
    let r_i = radius as isize;
    let h_i = height as isize;

    // 水平パス（行並列）
    if height >= 64 && num_threads > 1 {
        let rows_per_chunk = (height + num_threads - 1) / num_threads;
        thread::scope(|scope| {
            for (ci, out_chunk) in tmp.chunks_mut(rows_per_chunk * width).enumerate() {
                let y_start = ci * rows_per_chunk;
                let y_count = out_chunk.len() / width;
                scope.spawn(move || box_blur_row_slice(src, out_chunk, width, y_start, y_count, radius));
            }
        });
    } else {
        box_blur_row_slice(src, &mut tmp, width, 0, height, radius);
    }

    // 垂直パス（出力行ごとにスライディング累計ベクトルで行アクセス → L1キャッシュ命中＋全コア並列）
    if height >= 64 && num_threads > 1 {
        let rows_per_chunk = (height + num_threads - 1) / num_threads;
        let tmp_ref = &tmp;
        thread::scope(|scope| {
            for (ci, out_chunk) in dst.chunks_mut(rows_per_chunk * width).enumerate() {
                let y_start = ci * rows_per_chunk;
                let y_count = out_chunk.len() / width;
                scope.spawn(move || {
                    let mut sum_a = vec![0i32; width];
                    let mut sum_r = vec![0i32; width];
                    let mut sum_g = vec![0i32; width];
                    let mut sum_b = vec![0i32; width];

                    for k in -r_i..=r_i {
                        let cy = (y_start as isize + k).clamp(0, h_i - 1) as usize;
                        let r_row = &tmp_ref[cy * width..(cy + 1) * width];
                        for x in 0..width {
                            let p = r_row[x] as u32;
                            sum_a[x] += ((p >> 24) & 0xFF) as i32;
                            sum_r[x] += ((p >> 16) & 0xFF) as i32;
                            sum_g[x] += ((p >> 8) & 0xFF) as i32;
                            sum_b[x] += (p & 0xFF) as i32;
                        }
                    }

                    for ly in 0..y_count {
                        let y = y_start + ly;
                        let o_row = &mut out_chunk[ly * width..(ly + 1) * width];
                        for x in 0..width {
                            o_row[x] = ((sum_a[x] / span) << 24)
                                | ((sum_r[x] / span) << 16)
                                | ((sum_g[x] / span) << 8)
                                | (sum_b[x] / span);
                        }
                        if ly + 1 < y_count {
                            let y_out = (y as isize - r_i).max(0) as usize;
                            let y_in = (y as isize + r_i + 1).min(h_i - 1) as usize;
                            let out_row = &tmp_ref[y_out * width..(y_out + 1) * width];
                            let in_row = &tmp_ref[y_in * width..(y_in + 1) * width];
                            for x in 0..width {
                                let po = out_row[x] as u32;
                                let pi = in_row[x] as u32;
                                sum_a[x] += (((pi >> 24) & 0xFF) as i32) - (((po >> 24) & 0xFF) as i32);
                                sum_r[x] += (((pi >> 16) & 0xFF) as i32) - (((po >> 16) & 0xFF) as i32);
                                sum_g[x] += (((pi >> 8) & 0xFF) as i32) - (((po >> 8) & 0xFF) as i32);
                                sum_b[x] += ((pi & 0xFF) as i32) - ((po & 0xFF) as i32);
                            }
                        }
                    }
                });
            }
        });
    } else {
        for x in 0..width {
            let mut sa = 0i32;
            let mut sr = 0i32;
            let mut sg = 0i32;
            let mut sb = 0i32;
            for k in -r_i..=r_i {
                let cy = k.clamp(0, h_i - 1) as usize;
                let p = tmp[cy * width + x] as u32;
                sa += ((p >> 24) & 0xFF) as i32;
                sr += ((p >> 16) & 0xFF) as i32;
                sg += ((p >> 8) & 0xFF) as i32;
                sb += (p & 0xFF) as i32;
            }
            for y in 0..height {
                dst[y * width + x] =
                    ((sa / span) << 24) | ((sr / span) << 16) | ((sg / span) << 8) | (sb / span);
                let y_out = (y as isize - r_i).max(0) as usize;
                let y_in = (y as isize + r_i + 1).min(h_i - 1) as usize;
                let po = tmp[y_out * width + x] as u32;
                let pi = tmp[y_in * width + x] as u32;
                sa += (((pi >> 24) & 0xFF) as i32) - (((po >> 24) & 0xFF) as i32);
                sr += (((pi >> 16) & 0xFF) as i32) - (((po >> 16) & 0xFF) as i32);
                sg += (((pi >> 8) & 0xFF) as i32) - (((po >> 8) & 0xFF) as i32);
                sb += ((pi & 0xFF) as i32) - ((po & 0xFF) as i32);
            }
        }
    }
    dst
}

// ============================================================================
// 3. エリアアベレージ縮小（並列）
// ============================================================================

fn area_average_impl(src: &[i32], src_w: usize, src_h: usize, dst_w: usize, dst_h: usize) -> Vec<i32> {
    if src.is_empty() || src_w == 0 || src_h == 0 || dst_w == 0 || dst_h == 0 || src.len() < src_w * src_h {
        return Vec::new();
    }
    let mut dst = vec![0i32; dst_w * dst_h];
    let block_w = src_w as f64 / dst_w as f64;
    let block_h = src_h as f64 / dst_h as f64;
    let num_threads = worker_count();

    let process_rows = |out_chunk: &mut [i32], y_start: usize| {
        let y_count = out_chunk.len() / dst_w;
        for ly in 0..y_count {
            let y = y_start + ly;
            let start_y = (y as f64 * block_h) as usize;
            let end_y = ((y + 1) as f64 * block_h).min(src_h as f64) as usize;
            let o_row = &mut out_chunk[ly * dst_w..(ly + 1) * dst_w];
            for x in 0..dst_w {
                let start_x = (x as f64 * block_w) as usize;
                let end_x = ((x + 1) as f64 * block_w).min(src_w as f64) as usize;
                let mut sum_a = 0u64;
                let mut sum_r = 0u64;
                let mut sum_g = 0u64;
                let mut sum_b = 0u64;
                let mut count = 0u64;
                for py in start_y..end_y {
                    let s_row = py * src_w;
                    for px in start_x..end_x {
                        let p = src[s_row + px] as u32;
                        sum_a += ((p >> 24) & 0xFF) as u64;
                        sum_r += ((p >> 16) & 0xFF) as u64;
                        sum_g += ((p >> 8) & 0xFF) as u64;
                        sum_b += (p & 0xFF) as u64;
                        count += 1;
                    }
                }
                o_row[x] = if count > 0 {
                    (((sum_a / count) as i32) << 24)
                        | (((sum_r / count) as i32) << 16)
                        | (((sum_g / count) as i32) << 8)
                        | ((sum_b / count) as i32)
                } else {
                    src[start_y.min(src_h - 1) * src_w + start_x.min(src_w - 1)]
                };
            }
        }
    };

    if dst_h >= 64 && num_threads > 1 {
        let rows_per_chunk = (dst_h + num_threads - 1) / num_threads;
        thread::scope(|scope| {
            for (ci, chunk) in dst.chunks_mut(rows_per_chunk * dst_w).enumerate() {
                let y_start = ci * rows_per_chunk;
                scope.spawn(move || process_rows(chunk, y_start));
            }
        });
    } else {
        process_rows(&mut dst, 0);
    }
    dst
}

// ============================================================================
// 4. メディアン（中央値）縮小（並列）
// ============================================================================

fn median_scale_impl(src: &[i32], src_w: usize, src_h: usize, dst_w: usize, dst_h: usize) -> Vec<i32> {
    if src.is_empty() || src_w == 0 || src_h == 0 || dst_w == 0 || dst_h == 0 || src.len() < src_w * src_h {
        return Vec::new();
    }
    let mut dst = vec![0i32; dst_w * dst_h];
    let block_w = src_w as f64 / dst_w as f64;
    let block_h = src_h as f64 / dst_h as f64;
    let max_block = ((block_w.ceil() as usize) * (block_h.ceil() as usize)).max(4);
    let num_threads = worker_count();

    let process_rows = |out_chunk: &mut [i32], y_start: usize| {
        let y_count = out_chunk.len() / dst_w;
        let mut a_arr = Vec::with_capacity(max_block.min(512));
        let mut r_arr = Vec::with_capacity(max_block.min(512));
        let mut g_arr = Vec::with_capacity(max_block.min(512));
        let mut b_arr = Vec::with_capacity(max_block.min(512));

        for ly in 0..y_count {
            let y = y_start + ly;
            let start_y = (y as f64 * block_h) as usize;
            let end_y = (((y + 1) as f64 * block_h) as usize).max(start_y + 1).min(src_h);
            let step_y = ((end_y - start_y) / 16).max(1);
            let o_row = &mut out_chunk[ly * dst_w..(ly + 1) * dst_w];

            for x in 0..dst_w {
                let start_x = (x as f64 * block_w) as usize;
                let end_x = (((x + 1) as f64 * block_w) as usize).max(start_x + 1).min(src_w);
                let step_x = ((end_x - start_x) / 16).max(1);

                a_arr.clear();
                r_arr.clear();
                g_arr.clear();
                b_arr.clear();

                let mut py = start_y;
                while py < end_y {
                    let s_row = py * src_w;
                    let mut px = start_x;
                    while px < end_x {
                        let p = src[s_row + px] as u32;
                        a_arr.push(((p >> 24) & 0xFF) as u8);
                        r_arr.push(((p >> 16) & 0xFF) as u8);
                        g_arr.push(((p >> 8) & 0xFF) as u8);
                        b_arr.push((p & 0xFF) as u8);
                        px += step_x;
                    }
                    py += step_y;
                }

                let cnt = a_arr.len();
                o_row[x] = if cnt > 0 {
                    let mid = cnt / 2;
                    a_arr.select_nth_unstable(mid);
                    r_arr.select_nth_unstable(mid);
                    g_arr.select_nth_unstable(mid);
                    b_arr.select_nth_unstable(mid);
                    ((a_arr[mid] as i32) << 24)
                        | ((r_arr[mid] as i32) << 16)
                        | ((g_arr[mid] as i32) << 8)
                        | (b_arr[mid] as i32)
                } else {
                    src[start_y.min(src_h - 1) * src_w + start_x.min(src_w - 1)]
                };
            }
        }
    };

    if dst_h >= 32 && num_threads > 1 {
        let rows_per_chunk = (dst_h + num_threads - 1) / num_threads;
        thread::scope(|scope| {
            for (ci, chunk) in dst.chunks_mut(rows_per_chunk * dst_w).enumerate() {
                let y_start = ci * rows_per_chunk;
                scope.spawn(move || process_rows(chunk, y_start));
            }
        });
    } else {
        process_rows(&mut dst, 0);
    }
    dst
}

// ============================================================================
// 5. Lanczos-2 分離可能リサンプリング（並列・事前重み計算）
// ============================================================================

#[inline]
fn lanczos_kernel(x: f64, a: f64) -> f64 {
    let ax = x.abs();
    if ax < 1e-7 {
        return 1.0;
    }
    if ax >= a {
        return 0.0;
    }
    let px = std::f64::consts::PI * x;
    (px.sin() / px) * ((px / a).sin() / (px / a))
}

struct AxisTap {
    start: usize,
    weights: Vec<f32>,
}

fn build_lanczos_taps(src_len: usize, dst_len: usize, radius: f64) -> Vec<AxisTap> {
    let scale = src_len as f64 / dst_len as f64;
    let support = radius.max(radius * scale);
    let filter_scale = scale.max(1.0);
    let mut taps = Vec::with_capacity(dst_len);
    for i in 0..dst_len {
        let center = (i as f64 + 0.5) * scale - 0.5;
        let left = (center - support).floor().max(0.0) as usize;
        let right = (center + support).ceil().min((src_len - 1) as f64) as usize;
        let len = right - left + 1;
        let mut w_f64 = Vec::with_capacity(len);
        let mut w_sum = 0.0;
        for k in 0..len {
            let w = lanczos_kernel(((left + k) as f64 - center) / filter_scale, radius);
            w_f64.push(w);
            w_sum += w;
        }
        let inv = if w_sum.abs() < 1e-9 { 1.0 } else { 1.0 / w_sum };
        let weights = w_f64.into_iter().map(|w| (w * inv) as f32).collect();
        taps.push(AxisTap { start: left, weights });
    }
    taps
}

fn lanczos_scale_impl(src: &[i32], src_w: usize, src_h: usize, dst_w: usize, dst_h: usize) -> Vec<i32> {
    if src.is_empty() || src_w == 0 || src_h == 0 || dst_w == 0 || dst_h == 0 || src.len() < src_w * src_h {
        return Vec::new();
    }
    let radius = 2.0;
    let x_taps = build_lanczos_taps(src_w, dst_w, radius);
    let y_taps = build_lanczos_taps(src_h, dst_h, radius);
    let num_threads = worker_count();

    // 水平パス (src_w x src_h -> dst_w x src_h) — 行並列
    let mut temp = vec![0i32; dst_w * src_h];
    let x_ref = &x_taps;
    let h_pass = |out_chunk: &mut [i32], y_start: usize| {
        let y_count = out_chunk.len() / dst_w;
        for ly in 0..y_count {
            let s_row = &src[(y_start + ly) * src_w..(y_start + ly + 1) * src_w];
            let o_row = &mut out_chunk[ly * dst_w..(ly + 1) * dst_w];
            for (x, tap) in x_ref.iter().enumerate() {
                let mut a = 0.0f32;
                let mut r = 0.0f32;
                let mut g = 0.0f32;
                let mut b = 0.0f32;
                for (i, &w) in tap.weights.iter().enumerate() {
                    let p = s_row[tap.start + i] as u32;
                    a += ((p >> 24) & 0xFF) as f32 * w;
                    r += ((p >> 16) & 0xFF) as f32 * w;
                    g += ((p >> 8) & 0xFF) as f32 * w;
                    b += (p & 0xFF) as f32 * w;
                }
                let ia = a.round().clamp(0.0, 255.0) as i32;
                let ir = r.round().clamp(0.0, 255.0) as i32;
                let ig = g.round().clamp(0.0, 255.0) as i32;
                let ib = b.round().clamp(0.0, 255.0) as i32;
                o_row[x] = (ia << 24) | (ir << 16) | (ig << 8) | ib;
            }
        }
    };
    if src_h >= 64 && num_threads > 1 {
        let rows_per_chunk = (src_h + num_threads - 1) / num_threads;
        thread::scope(|scope| {
            for (ci, chunk) in temp.chunks_mut(rows_per_chunk * dst_w).enumerate() {
                let y_start = ci * rows_per_chunk;
                scope.spawn(move || h_pass(chunk, y_start));
            }
        });
    } else {
        h_pass(&mut temp, 0);
    }

    // 垂直パス (dst_w x src_h -> dst_w x dst_h) — 行並列・バッファ蓄積
    let mut dst = vec![0i32; dst_w * dst_h];
    let temp_ref = &temp;
    let y_ref = &y_taps;
    let v_pass = |out_chunk: &mut [i32], y_start: usize| {
        let y_count = out_chunk.len() / dst_w;
        let mut acc_a = vec![0.0f32; dst_w];
        let mut acc_r = vec![0.0f32; dst_w];
        let mut acc_g = vec![0.0f32; dst_w];
        let mut acc_b = vec![0.0f32; dst_w];

        for ly in 0..y_count {
            let tap = &y_ref[y_start + ly];
            acc_a.fill(0.0);
            acc_r.fill(0.0);
            acc_g.fill(0.0);
            acc_b.fill(0.0);
            for (i, &w) in tap.weights.iter().enumerate() {
                let t_row = &temp_ref[(tap.start + i) * dst_w..(tap.start + i + 1) * dst_w];
                for x in 0..dst_w {
                    let p = t_row[x] as u32;
                    acc_a[x] += ((p >> 24) & 0xFF) as f32 * w;
                    acc_r[x] += ((p >> 16) & 0xFF) as f32 * w;
                    acc_g[x] += ((p >> 8) & 0xFF) as f32 * w;
                    acc_b[x] += (p & 0xFF) as f32 * w;
                }
            }
            let o_row = &mut out_chunk[ly * dst_w..(ly + 1) * dst_w];
            for x in 0..dst_w {
                let ia = acc_a[x].round().clamp(0.0, 255.0) as i32;
                let ir = acc_r[x].round().clamp(0.0, 255.0) as i32;
                let ig = acc_g[x].round().clamp(0.0, 255.0) as i32;
                let ib = acc_b[x].round().clamp(0.0, 255.0) as i32;
                o_row[x] = (ia << 24) | (ir << 16) | (ig << 8) | ib;
            }
        }
    };
    if dst_h >= 64 && num_threads > 1 {
        let rows_per_chunk = (dst_h + num_threads - 1) / num_threads;
        thread::scope(|scope| {
            for (ci, chunk) in dst.chunks_mut(rows_per_chunk * dst_w).enumerate() {
                let y_start = ci * rows_per_chunk;
                scope.spawn(move || v_pass(chunk, y_start));
            }
        });
    } else {
        v_pass(&mut dst, 0);
    }
    dst
}

// ============================================================================
// 6. エッジ保持ノイズ除去（3x3 簡易バイラテラル・LUT＋並列）
// ============================================================================

fn denoise_impl(src: &[i32], width: usize, height: usize, strength: f64) -> Vec<i32> {
    let total = width * height;
    if src.is_empty() || width == 0 || height == 0 || src.len() < total {
        return Vec::new();
    }
    let sigma = 18.0 + strength * 55.0;
    let inv_two_sigma_sq = 1.0 / (2.0 * sigma * sigma);
    // dr^2 + dg^2 + db^2 の最大値は 3 * 255^2 = 195075 → 64刻みLUTで exp() を完全排除
    const LUT_SIZE: usize = 3049;
    let mut lut = [0.0f32; LUT_SIZE];
    for i in 0..LUT_SIZE {
        let dist_sq = (i * 64) as f64;
        lut[i] = ((-dist_sq * inv_two_sigma_sq).exp() * strength) as f32;
    }

    let mut dst = vec![0i32; total];
    let num_threads = worker_count();
    let lut_ref = &lut;

    let process_rows = |out_chunk: &mut [i32], y_start: usize| {
        let y_count = out_chunk.len() / width;
        for ly in 0..y_count {
            let y = y_start + ly;
            let row = y * width;
            let o_row = &mut out_chunk[ly * width..(ly + 1) * width];
            let y0 = y.saturating_sub(1);
            let y1 = (y + 1).min(height - 1);
            for x in 0..width {
                let center = src[row + x] as u32;
                let ca = (center >> 24) & 0xFF;
                if ca == 0 {
                    o_row[x] = 0;
                    continue;
                }
                let cr = ((center >> 16) & 0xFF) as i32;
                let cg = ((center >> 8) & 0xFF) as i32;
                let cb = (center & 0xFF) as i32;
                let mut sum_r = cr as f32;
                let mut sum_g = cg as f32;
                let mut sum_b = cb as f32;
                let mut w_sum = 1.0f32;

                let x0 = x.saturating_sub(1);
                let x1 = (x + 1).min(width - 1);
                for ny in y0..=y1 {
                    let n_row = ny * width;
                    for nx in x0..=x1 {
                        if nx == x && ny == y {
                            continue;
                        }
                        let np = src[n_row + nx] as u32;
                        if ((np >> 24) & 0xFF) < 10 {
                            continue;
                        }
                        let nr = ((np >> 16) & 0xFF) as i32;
                        let ng = ((np >> 8) & 0xFF) as i32;
                        let nb = (np & 0xFF) as i32;
                        let dr = nr - cr;
                        let dg = ng - cg;
                        let db = nb - cb;
                        let idx = ((dr * dr + dg * dg + db * db) as usize >> 6).min(LUT_SIZE - 1);
                        let w = lut_ref[idx];
                        sum_r += nr as f32 * w;
                        sum_g += ng as f32 * w;
                        sum_b += nb as f32 * w;
                        w_sum += w;
                    }
                }
                let inv = 1.0 / w_sum;
                let rr = (sum_r * inv).round().clamp(0.0, 255.0) as i32;
                let rg = (sum_g * inv).round().clamp(0.0, 255.0) as i32;
                let rb = (sum_b * inv).round().clamp(0.0, 255.0) as i32;
                o_row[x] = ((ca as i32) << 24) | (rr << 16) | (rg << 8) | rb;
            }
        }
    };

    if height >= 64 && num_threads > 1 {
        let rows_per_chunk = (height + num_threads - 1) / num_threads;
        thread::scope(|scope| {
            for (ci, chunk) in dst.chunks_mut(rows_per_chunk * width).enumerate() {
                let y_start = ci * rows_per_chunk;
                scope.spawn(move || process_rows(chunk, y_start));
            }
        });
    } else {
        process_rows(&mut dst, 0);
    }
    dst
}

// ============================================================================
// 7. 減色 & Floyd-Steinberg 誤差拡散ディザリング
// ============================================================================

fn parse_palette(palette: &[i32]) -> Vec<[i64; 3]> {
    palette
        .iter()
        .map(|&c| {
            let u = c as u32;
            [
                ((u >> 16) & 0xFF) as i64,
                ((u >> 8) & 0xFF) as i64,
                (u & 0xFF) as i64,
            ]
        })
        .collect()
}

fn simple_quantize_impl(src: &[i32], palette: &[i32]) -> Vec<i32> {
    if src.is_empty() || palette.is_empty() {
        return src.to_vec();
    }
    let pal = parse_palette(palette);
    let mut dst = vec![0i32; src.len()];
    let num_threads = worker_count();

    let run = |in_chunk: &[i32], out_chunk: &mut [i32]| {
        for (&p, o) in in_chunk.iter().zip(out_chunk.iter_mut()) {
            let u = p as u32;
            let a = (u >> 24) & 0xFF;
            if a < 10 {
                *o = 0;
                continue;
            }
            let r = ((u >> 16) & 0xFF) as i64;
            let g = ((u >> 8) & 0xFF) as i64;
            let b = (u & 0xFF) as i64;
            let best = closest_palette_rgb(r, g, b, &pal);
            *o = ((a as i32) << 24) | ((best[0] as i32) << 16) | ((best[1] as i32) << 8) | (best[2] as i32);
        }
    };

    if src.len() >= 16_000 && num_threads > 1 {
        let chunk_size = (src.len() + num_threads - 1) / num_threads;
        thread::scope(|scope| {
            for (ic, oc) in src.chunks(chunk_size).zip(dst.chunks_mut(chunk_size)) {
                scope.spawn(move || run(ic, oc));
            }
        });
    } else {
        run(src, &mut dst);
    }
    dst
}

fn floyd_steinberg_impl(src: &[i32], width: usize, height: usize, palette: &[i32], strength: f32) -> Vec<i32> {
    let total = width * height;
    if src.is_empty() || palette.is_empty() || width == 0 || height == 0 || src.len() < total {
        return Vec::new();
    }
    let pal = parse_palette(palette);
    let mut buf_r = vec![0.0f32; total];
    let mut buf_g = vec![0.0f32; total];
    let mut buf_b = vec![0.0f32; total];
    let mut buf_a = vec![0u8; total];

    for i in 0..total {
        let u = src[i] as u32;
        buf_a[i] = ((u >> 24) & 0xFF) as u8;
        buf_r[i] = ((u >> 16) & 0xFF) as f32;
        buf_g[i] = ((u >> 8) & 0xFF) as f32;
        buf_b[i] = (u & 0xFF) as f32;
    }

    let mut dst = vec![0i32; total];
    let k7 = 7.0 / 16.0;
    let k3 = 3.0 / 16.0;
    let k5 = 5.0 / 16.0;
    let k1 = 1.0 / 16.0;

    for y in 0..height {
        let row = y * width;
        let has_next_row = y + 1 < height;
        let next_row = row + width;
        for x in 0..width {
            let idx = row + x;
            let a = buf_a[idx];
            if a < 10 {
                dst[idx] = 0;
                continue;
            }
            let r = buf_r[idx].round().clamp(0.0, 255.0) as i64;
            let g = buf_g[idx].round().clamp(0.0, 255.0) as i64;
            let b = buf_b[idx].round().clamp(0.0, 255.0) as i64;

            let best = closest_palette_rgb(r, g, b, &pal);
            dst[idx] = ((a as i32) << 24) | ((best[0] as i32) << 16) | ((best[1] as i32) << 8) | (best[2] as i32);

            let er = (r - best[0]) as f32 * strength;
            let eg = (g - best[1]) as f32 * strength;
            let eb = (b - best[2]) as f32 * strength;

            if x + 1 < width {
                buf_r[idx + 1] += er * k7;
                buf_g[idx + 1] += eg * k7;
                buf_b[idx + 1] += eb * k7;
            }
            if has_next_row {
                if x > 0 {
                    buf_r[next_row + x - 1] += er * k3;
                    buf_g[next_row + x - 1] += eg * k3;
                    buf_b[next_row + x - 1] += eb * k3;
                }
                buf_r[next_row + x] += er * k5;
                buf_g[next_row + x] += eg * k5;
                buf_b[next_row + x] += eb * k5;
                if x + 1 < width {
                    buf_r[next_row + x + 1] += er * k1;
                    buf_g[next_row + x + 1] += eg * k1;
                    buf_b[next_row + x + 1] += eb * k1;
                }
            }
        }
    }
    dst
}

// ============================================================================
// JNI エクスポート関数群
// ============================================================================

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_kmeansExtractPalette(
    env: JNIEnv, _class: JClass, pixels_arr: JIntArray, width: JInt, height: JInt, k_colors: JInt,
) -> JIntArray {
    if width <= 0 || height <= 0 || k_colors <= 0 { return ptr::null_mut(); }
    let Some(argb) = read_jint_array(env, pixels_arr) else { return ptr::null_mut(); };
    let palette = kmeans_extract_impl(&argb, width as usize, height as usize, k_colors as usize);
    make_jint_array(env, &palette)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_boxBlurArgb(
    env: JNIEnv, _class: JClass, src_arr: JIntArray, width: JInt, height: JInt, radius: JInt,
) -> JIntArray {
    if width <= 0 || height <= 0 || radius < 0 { return ptr::null_mut(); }
    let Some(src) = read_jint_array(env, src_arr) else { return ptr::null_mut(); };
    let out = box_blur_argb_impl(&src, width as usize, height as usize, radius as usize);
    make_jint_array(env, &out)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_areaAverageScale(
    env: JNIEnv, _class: JClass, src_arr: JIntArray, src_w: JInt, src_h: JInt, dst_w: JInt, dst_h: JInt,
) -> JIntArray {
    if src_w <= 0 || src_h <= 0 || dst_w <= 0 || dst_h <= 0 { return ptr::null_mut(); }
    let Some(src) = read_jint_array(env, src_arr) else { return ptr::null_mut(); };
    let out = area_average_impl(&src, src_w as usize, src_h as usize, dst_w as usize, dst_h as usize);
    make_jint_array(env, &out)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_medianScale(
    env: JNIEnv, _class: JClass, src_arr: JIntArray, src_w: JInt, src_h: JInt, dst_w: JInt, dst_h: JInt,
) -> JIntArray {
    if src_w <= 0 || src_h <= 0 || dst_w <= 0 || dst_h <= 0 { return ptr::null_mut(); }
    let Some(src) = read_jint_array(env, src_arr) else { return ptr::null_mut(); };
    let out = median_scale_impl(&src, src_w as usize, src_h as usize, dst_w as usize, dst_h as usize);
    make_jint_array(env, &out)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_lanczosScale(
    env: JNIEnv, _class: JClass, src_arr: JIntArray, src_w: JInt, src_h: JInt, dst_w: JInt, dst_h: JInt,
) -> JIntArray {
    if src_w <= 0 || src_h <= 0 || dst_w <= 0 || dst_h <= 0 { return ptr::null_mut(); }
    let Some(src) = read_jint_array(env, src_arr) else { return ptr::null_mut(); };
    let out = lanczos_scale_impl(&src, src_w as usize, src_h as usize, dst_w as usize, dst_h as usize);
    make_jint_array(env, &out)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_edgePreservingDenoise(
    env: JNIEnv, _class: JClass, src_arr: JIntArray, width: JInt, height: JInt, strength: JDouble,
) -> JIntArray {
    if width <= 0 || height <= 0 { return ptr::null_mut(); }
    let Some(src) = read_jint_array(env, src_arr) else { return ptr::null_mut(); };
    let out = denoise_impl(&src, width as usize, height as usize, strength);
    make_jint_array(env, &out)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_simpleQuantize(
    env: JNIEnv, _class: JClass, src_arr: JIntArray, palette_arr: JIntArray,
) -> JIntArray {
    let Some(src) = read_jint_array(env, src_arr) else { return ptr::null_mut(); };
    let Some(pal) = read_jint_array(env, palette_arr) else { return ptr::null_mut(); };
    let out = simple_quantize_impl(&src, &pal);
    make_jint_array(env, &out)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_floydSteinbergDither(
    env: JNIEnv, _class: JClass, src_arr: JIntArray, width: JInt, height: JInt, palette_arr: JIntArray, strength: JFloat,
) -> JIntArray {
    if width <= 0 || height <= 0 { return ptr::null_mut(); }
    let Some(src) = read_jint_array(env, src_arr) else { return ptr::null_mut(); };
    let Some(pal) = read_jint_array(env, palette_arr) else { return ptr::null_mut(); };
    let out = floyd_steinberg_impl(&src, width as usize, height as usize, &pal, strength);
    make_jint_array(env, &out)
}
