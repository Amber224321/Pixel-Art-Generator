//! Pixel Art Generator — 高速 Rust JNI コア（外部クレート依存ゼロ）
//! 提供関数:
//!   - kmeansExtractPalette: Redmean色距離・マルチスレッド並列 K-Means 減色
//!   - boxBlurArgb: 高速セパラブル ARGB ボックスブラー

use std::ffi::c_void;
use std::ptr;
use std::thread;

type JInt = i32;
type JSize = i32;
type JBoolean = u8;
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
type GetIntArrayElementsFn = unsafe extern "system" fn(JNIEnv, JIntArray, *mut JBoolean) -> *mut JInt;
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

/// Java の ColorPalette.calculateRedmeanDistance と同順序の整数二乗距離（sqrt省略で高速化）
#[inline(always)]
fn redmean_dist_sq(r1: i64, g1: i64, b1: i64, r2: i64, g2: i64, b2: i64) -> i64 {
    let r_mean = (r1 + r2) >> 1;
    let dr = r1 - r2;
    let dg = g1 - g2;
    let db = b1 - b2;
    (((512 + r_mean) * dr * dr) >> 8) + 4 * dg * dg + (((767 - r_mean) * db * db) >> 8)
}

/// 決定的な軽量PRNG（Java Random と同様の拡散初期選択用 xorshift64）
#[inline(always)]
fn xorshift64(state: &mut u64) -> u64 {
    let mut x = *state;
    x ^= x << 13;
    x ^= x >> 7;
    x ^= x << 17;
    *state = x;
    x
}

fn kmeans_extract_impl(argb: &[i32], width: usize, height: usize, k_colors: usize) -> Vec<i32> {
    if argb.is_empty() || width == 0 || height == 0 || k_colors == 0 {
        return Vec::new();
    }
    let total = width * height;
    if argb.len() < total {
        return Vec::new();
    }

    // 最大50,000ピクセルを等間隔サンプリング（不透明のみ）
    let step = ((total as f64 / 50_000.0).sqrt() as usize).max(1);
    let mut samples: Vec<[u8; 3]> = Vec::with_capacity((total / (step * step)).min(60_000) + 1);
    let mut y = 0;
    while y < height {
        let row = y * width;
        let mut x = 0;
        while x < width {
            let p = argb[row + x] as u32;
            let a = (p >> 24) & 0xFF;
            if a >= 128 {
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
    let num_threads = thread::available_parallelism()
        .map(|v| v.get())
        .unwrap_or(1)
        .min(8)
        .max(1);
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
                let prev_chunks = prev_assignments.chunks_mut(chunk_size);
                let sample_chunks = samples.chunks(chunk_size);

                for (s_chunk, p_chunk) in sample_chunks.zip(prev_chunks) {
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

fn box_blur_argb_impl(src: &[i32], width: usize, height: usize, radius: usize) -> Vec<i32> {
    if src.is_empty() || width == 0 || height == 0 || src.len() < width * height {
        return Vec::new();
    }
    if radius == 0 {
        return src[..width * height].to_vec();
    }
    let total = width * height;
    let span = (radius * 2 + 1) as i32;
    let mut tmp = vec![0i32; total];
    let mut dst = vec![0i32; total];

    let num_threads = thread::available_parallelism()
        .map(|v| v.get())
        .unwrap_or(1)
        .min(8)
        .max(1);
    let r_i = radius as isize;
    let w_i = width as isize;
    let h_i = height as isize;

    // 横パス（行並列）
    if height >= 64 && num_threads > 1 {
        let rows_per_chunk = (height + num_threads - 1) / num_threads;
        thread::scope(|scope| {
            for (ci, out_chunk) in tmp.chunks_mut(rows_per_chunk * width).enumerate() {
                let y_start = ci * rows_per_chunk;
                let y_count = out_chunk.len() / width;
                scope.spawn(move || {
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
                            out_chunk[o_row + x] = ((sa / span) << 24)
                                | ((sr / span) << 16)
                                | ((sg / span) << 8)
                                | (sb / span);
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
                });
            }
        });
    } else {
        for y in 0..height {
            let row = y * width;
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
                tmp[row + x] =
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

    // 縦パス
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
            let p_out = tmp[y_out * width + x] as u32;
            let p_in = tmp[y_in * width + x] as u32;
            sa += (((p_in >> 24) & 0xFF) as i32) - (((p_out >> 24) & 0xFF) as i32);
            sr += (((p_in >> 16) & 0xFF) as i32) - (((p_out >> 16) & 0xFF) as i32);
            sg += (((p_in >> 8) & 0xFF) as i32) - (((p_out >> 8) & 0xFF) as i32);
            sb += ((p_in & 0xFF) as i32) - ((p_out & 0xFF) as i32);
        }
    }
    dst
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_kmeansExtractPalette(
    env: JNIEnv,
    _class: JClass,
    pixels_arr: JIntArray,
    width: JInt,
    height: JInt,
    k_colors: JInt,
) -> JIntArray {
    if width <= 0 || height <= 0 || k_colors <= 0 {
        return ptr::null_mut();
    }
    let Some(argb) = read_jint_array(env, pixels_arr) else {
        return ptr::null_mut();
    };
    let palette = kmeans_extract_impl(&argb, width as usize, height as usize, k_colors as usize);
    make_jint_array(env, &palette)
}

#[no_mangle]
pub unsafe extern "system" fn Java_com_pixelart_processor_NativeCore_boxBlurArgb(
    env: JNIEnv,
    _class: JClass,
    src_arr: JIntArray,
    width: JInt,
    height: JInt,
    radius: JInt,
) -> JIntArray {
    if width <= 0 || height <= 0 || radius < 0 {
        return ptr::null_mut();
    }
    let Some(src) = read_jint_array(env, src_arr) else {
        return ptr::null_mut();
    };
    let out = box_blur_argb_impl(&src, width as usize, height as usize, radius as usize);
    make_jint_array(env, &out)
}
