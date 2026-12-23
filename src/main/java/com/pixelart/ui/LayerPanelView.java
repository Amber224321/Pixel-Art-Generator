package com.pixelart.ui;

import com.pixelart.model.DocumentModel;
import com.pixelart.model.ImageLayer;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * 右インスペクター「レイヤー」タブ：マルチレイヤー管理・ブレンドモード・不透明度。
 */
public class LayerPanelView extends VBox {

    private final DocumentModel documentModel;
    private Runnable onLayersChanged;
    private Runnable onActiveLayerChanged;
    private Runnable onAddImageLayerRequest;
    private Runnable onOpenGifExportRequest;
    private Consumer<ImageLayer> onExportSingleLayerRequest;
    private boolean syncing = false;

    private final ListView<ImageLayer> layerListView;
    private final ComboBox<ImageLayer.BlendMode> blendCombo;
    private final NumericSliderControl opacityCtrl;
    private final CheckBox pixelateLayerCheck;
    private final CheckBox lockCheck;
    private final CheckBox soloCheck;

    public LayerPanelView(DocumentModel documentModel) {
        this.documentModel = documentModel;
        setSpacing(10);
        setPadding(new Insets(11, 13, 14, 13));
        getStyleClass().add("inspector-content");

        // --- 上部操作カード ---
        VBox propsCard = new VBox(8);
        propsCard.getStyleClass().add("control-card");

        Label propsTitle = new Label("選択レイヤー設定");
        propsTitle.getStyleClass().add("section-header");

        HBox blendRow = new HBox(8);
        blendRow.setAlignment(Pos.CENTER_LEFT);
        Label blendLbl = new Label("ブレンド:");
        blendLbl.getStyleClass().add("field-label");
        blendLbl.setMinWidth(Region.USE_PREF_SIZE);
        blendCombo = new ComboBox<>();
        blendCombo.getItems().addAll(ImageLayer.BlendMode.values());
        blendCombo.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(blendCombo, Priority.ALWAYS);
        blendCombo.setOnAction(e -> {
            if (syncing) return;
            ImageLayer active = documentModel.getActiveLayer();
            if (active != null && blendCombo.getValue() != null) {
                active.setBlendMode(blendCombo.getValue());
                notifyChanged();
            }
        });
        blendRow.getChildren().addAll(blendLbl, blendCombo);

        opacityCtrl = NumericSliderControl.forInt("不透明度", 0, 100, 100, 100, "%", v -> {
            if (syncing) return;
            ImageLayer active = documentModel.getActiveLayer();
            if (active != null) {
                active.setOpacity(v / 100.0);
                notifyChanged();
            }
        });

        pixelateLayerCheck = new CheckBox("このレイヤーをピクセル化する");
        pixelateLayerCheck.setTooltip(new Tooltip("OFFにするとこのレイヤーはドット絵化されず元の高解像度のまま表示されます"));
        pixelateLayerCheck.setOnAction(e -> {
            if (syncing) return;
            ImageLayer active = documentModel.getActiveLayer();
            if (active != null) {
                active.setPixelateEnabled(pixelateLayerCheck.isSelected());
                refresh();
                if (onActiveLayerChanged != null) onActiveLayerChanged.run();
                notifyChanged();
            }
        });

        lockCheck = new CheckBox("このレイヤーの描画をロック");
        lockCheck.setOnAction(e -> {
            if (syncing) return;
            ImageLayer active = documentModel.getActiveLayer();
            if (active != null) {
                active.setLocked(lockCheck.isSelected());
                refresh();
            }
        });

        soloCheck = new CheckBox("選択中のレイヤーのみ表示 (GIFコマ編集用)");
        soloCheck.setTooltip(new Tooltip("ONにすると選択中の1レイヤーだけをキャンバスに表示します（GIFの各フレーム編集に便利）"));
        soloCheck.setOnAction(e -> {
            if (syncing) return;
            documentModel.setSoloActiveLayer(soloCheck.isSelected());
            notifyChanged();
        });

        propsCard.getChildren().addAll(propsTitle, blendRow, opacityCtrl, pixelateLayerCheck, lockCheck, soloCheck);

        // --- レイヤー一覧 ---
        layerListView = new ListView<>();
        layerListView.getStyleClass().add("layer-list-view");
        layerListView.setPlaceholder(new Label("画像を読み込むとレイヤーが表示されます"));
        VBox.setVgrow(layerListView, Priority.ALWAYS);
        layerListView.setCellFactory(lv -> new ListCell<>() {
            private final ContextMenu itemMenu = new ContextMenu();

            @Override
            protected void updateItem(ImageLayer item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    setOnContextMenuRequested(null);
                    itemMenu.hide();
                    return;
                }

                HBox card = new HBox(8);
                card.setAlignment(Pos.CENTER_LEFT);
                card.getStyleClass().add("layer-card");

                CheckBox vis = new CheckBox();
                vis.setSelected(item.isVisible());
                vis.setTooltip(new Tooltip("表示 / 非表示"));
                vis.setOnAction(e -> {
                    item.setVisible(vis.isSelected());
                    notifyChanged();
                });

                // ミニサムネイル（30x30 軽量キャッシュ）
                ImageView thumbIv = new ImageView(item.getThumbnailFx());
                thumbIv.setPreserveRatio(true);
                thumbIv.setSmooth(false);
                thumbIv.setFitWidth(28);
                thumbIv.setFitHeight(28);
                StackPane thumbBox = new StackPane(thumbIv);
                thumbBox.setPrefSize(30, 30);
                thumbBox.setMinSize(30, 30);
                thumbBox.setMaxSize(30, 30);
                thumbBox.getStyleClass().add("layer-thumb-box");

                VBox info = new VBox(1);
                info.getStyleClass().add("layer-cell-info");
                HBox.setHgrow(info, Priority.ALWAYS);
                Label nameLbl = new Label(item.getName() + (item.isLocked() ? " [ロック]" : ""));
                nameLbl.getStyleClass().add("layer-card-title");
                Label metaLbl = new Label(item.getPixelBadgeText() + " ・ " + item.getBlendMode().getDisplayName() + " ・ " + Math.round(item.getOpacity() * 100) + "%");
                metaLbl.getStyleClass().add("hint-label");
                info.getChildren().addAll(nameLbl, metaLbl);

                // 常時表示の3点ボタン（未押下3点 → 押下3点 → 未押下✕ → 押下✕ → 未押下3点）
                Button moreBtn = new Button();
                moreBtn.setGraphic(Icons.create(Icons.MORE_VERT, 14));
                moreBtn.getStyleClass().add("layer-more-btn");
                moreBtn.setTooltip(new Tooltip("レイヤーメニュー"));
                moreBtn.setFocusTraversable(false);

                final boolean[] closingViaButton = {false};

                itemMenu.showingProperty().addListener((obs, wasShowing, isShowing) -> {
                    if (isShowing) {
                        closingViaButton[0] = false;
                        moreBtn.setGraphic(Icons.create(Icons.CLOSE, 13));
                        moreBtn.setTooltip(new Tooltip("メニューを閉じる"));
                    } else {
                        boolean onButton = moreBtn.isHover();
                        if (!onButton) {
                            try {
                                java.awt.Point ptr = java.awt.MouseInfo.getPointerInfo().getLocation();
                                Bounds b = moreBtn.localToScreen(moreBtn.getBoundsInLocal());
                                if (ptr != null && b != null && b.contains(ptr.getX(), ptr.getY())) {
                                    onButton = true;
                                }
                            } catch (Exception ignored) {}
                        }
                        if (onButton) {
                            // ✕ボタン押下によりautoHideで閉じた：離すまで✕アイコンを維持して「押下✕」を見せる
                            closingViaButton[0] = true;
                        } else {
                            closingViaButton[0] = false;
                            moreBtn.setGraphic(Icons.create(Icons.MORE_VERT, 14));
                            moreBtn.setTooltip(new Tooltip("レイヤーメニュー"));
                        }
                    }
                });

                moreBtn.setOnMouseReleased(e -> {
                    if (closingViaButton[0]) {
                        // 離した後に3点アイコンへ戻す（onActionでの再オープンはclosingViaButton[0]で抑止）
                        javafx.application.Platform.runLater(() -> {
                            closingViaButton[0] = false;
                            if (!itemMenu.isShowing()) {
                                moreBtn.setGraphic(Icons.create(Icons.MORE_VERT, 14));
                                moreBtn.setTooltip(new Tooltip("レイヤーメニュー"));
                            }
                        });
                    }
                });

                moreBtn.setOnMouseExited(e -> {
                    if (!moreBtn.isPressed() && !itemMenu.isShowing()) {
                        closingViaButton[0] = false;
                        moreBtn.setGraphic(Icons.create(Icons.MORE_VERT, 14));
                        moreBtn.setTooltip(new Tooltip("レイヤーメニュー"));
                    }
                });

                moreBtn.setOnAction(e -> {
                    e.consume();
                    if (closingViaButton[0]) {
                        closingViaButton[0] = false;
                        moreBtn.setGraphic(Icons.create(Icons.MORE_VERT, 14));
                        moreBtn.setTooltip(new Tooltip("レイヤーメニュー"));
                        return;
                    }
                    if (itemMenu.isShowing()) {
                        itemMenu.hide();
                        return;
                    }
                    Bounds b = moreBtn.localToScreen(moreBtn.getBoundsInLocal());
                    if (b != null) {
                        openLayerContextMenu(moreBtn, itemMenu, item, b.getMinX(), b.getMaxY() + 2);
                    }
                });

                // カード上のどこを右クリックしても同じメニューを表示
                setOnContextMenuRequested(e -> {
                    e.consume();
                    openLayerContextMenu(moreBtn, itemMenu, item, e.getScreenX(), e.getScreenY());
                });

                card.getChildren().addAll(vis, thumbBox, info, moreBtn);
                setGraphic(card);
                setText(null);
            }
        });

        layerListView.getSelectionModel().selectedItemProperty().addListener((obs, oldL, newL) -> {
            if (syncing || newL == null) return;
            int idx = documentModel.getLayers().indexOf(newL);
            if (idx >= 0) {
                documentModel.setActiveLayerIndex(idx);
                syncActiveLayerControls();
                if (onActiveLayerChanged != null) onActiveLayerChanged.run();
                if (documentModel.isSoloActiveLayer()) {
                    notifyChanged();
                }
            }
        });

        // --- アクションボタン群 ---
        HBox row1 = new HBox(5);
        Button addBlankBtn = new Button("+ 新規");
        addBlankBtn.getStyleClass().add("toolbar-button");
        addBlankBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(addBlankBtn, Priority.ALWAYS);
        addBlankBtn.setOnAction(e -> {
            documentModel.addEmptyLayer("レイヤー " + (documentModel.getLayers().size() + 1));
            refresh();
            notifyChanged();
        });

        Button addImgBtn = new Button("+ 画像合成");
        addImgBtn.getStyleClass().add("toolbar-button");
        addImgBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(addImgBtn, Priority.ALWAYS);
        addImgBtn.setOnAction(e -> { if (onAddImageLayerRequest != null) onAddImageLayerRequest.run(); });

        Button dupBtn = new Button("複製");
        dupBtn.getStyleClass().add("toolbar-button");
        dupBtn.setOnAction(e -> {
            documentModel.duplicateActiveLayer();
            refresh();
            notifyChanged();
        });
        row1.getChildren().addAll(addBlankBtn, addImgBtn, dupBtn);

        HBox row2 = new HBox(5);
        Button upBtn = new Button("▲ 上へ");
        upBtn.getStyleClass().add("toolbar-button");
        upBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(upBtn, Priority.ALWAYS);
        upBtn.setOnAction(e -> {
            if (documentModel.moveActiveLayerUp()) {
                refresh();
                notifyChanged();
            }
        });

        Button downBtn = new Button("▼ 下へ");
        downBtn.getStyleClass().add("toolbar-button");
        downBtn.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(downBtn, Priority.ALWAYS);
        downBtn.setOnAction(e -> {
            if (documentModel.moveActiveLayerDown()) {
                refresh();
                notifyChanged();
            }
        });

        Button flattenBtn = new Button("統合");
        flattenBtn.getStyleClass().add("toolbar-button");
        flattenBtn.setTooltip(new Tooltip("すべてのレイヤーを1枚に統合"));
        flattenBtn.setOnAction(e -> {
            documentModel.flattenAllLayers();
            refresh();
            notifyChanged();
        });

        Button delBtn = new Button();
        delBtn.setGraphic(Icons.create(Icons.TRASH, 14));
        delBtn.getStyleClass().add("icon-button");
        delBtn.setTooltip(new Tooltip("選択中のレイヤーを削除"));
        delBtn.setOnAction(e -> {
            documentModel.deleteActiveLayer();
            refresh();
            notifyChanged();
        });

        row2.getChildren().addAll(upBtn, downBtn, flattenBtn, delBtn);

        Button gifExportBtn = new Button("GIF アニメーション書き出し...");
        gifExportBtn.setGraphic(Icons.create(Icons.FILM, 14));
        gifExportBtn.getStyleClass().add("primary-button");
        gifExportBtn.setMaxWidth(Double.MAX_VALUE);
        gifExportBtn.setTooltip(new Tooltip("レイヤーを使ってGIFアニメーションを作成・出力 (Ctrl+Shift+G)"));
        gifExportBtn.setOnAction(e -> { if (onOpenGifExportRequest != null) onOpenGifExportRequest.run(); });

        getChildren().addAll(propsCard, layerListView, row1, row2, gifExportBtn);
        refresh();
    }

    public void refresh() {
        syncing = true;
        List<ImageLayer> reversed = new ArrayList<>(documentModel.getLayers());
        Collections.reverse(reversed); // 最前面をリストの一番上に表示
        layerListView.getItems().setAll(reversed);

        ImageLayer active = documentModel.getActiveLayer();
        if (active != null) {
            layerListView.getSelectionModel().select(active);
        }
        syncActiveLayerControls();
        syncing = false;
    }

    private void syncActiveLayerControls() {
        ImageLayer active = documentModel.getActiveLayer();
        boolean disabled = (active == null);
        blendCombo.setDisable(disabled);
        opacityCtrl.setDisable(disabled);
        pixelateLayerCheck.setDisable(disabled);
        lockCheck.setDisable(disabled);
        soloCheck.setSelected(documentModel.isSoloActiveLayer());
        if (active != null) {
            blendCombo.setValue(active.getBlendMode());
            int pct = (int) Math.round(active.getOpacity() * 100);
            opacityCtrl.setValue(pct);
            pixelateLayerCheck.setSelected(active.isPixelateEnabled());
            lockCheck.setSelected(active.isLocked());
        }
    }

    private void openLayerContextMenu(Button anchor, ContextMenu menu, ImageLayer target, double screenX, double screenY) {
        menu.hide();
        menu.getItems().clear();

        List<ImageLayer> all = documentModel.getLayers();
        int idx = all.indexOf(target);
        boolean isTop = (idx == all.size() - 1);
        boolean isBottom = (idx == 0);
        boolean onlyOne = (all.size() <= 1);

        MenuItem renameItem = new MenuItem("名前を変更...");
        renameItem.setOnAction(e -> promptRenameLayer(target));

        MenuItem topItem = new MenuItem("一番上へ移動");
        topItem.setDisable(isTop);
        topItem.setOnAction(e -> {
            if (documentModel.moveLayerToTop(target)) {
                refresh();
                notifyChanged();
            }
        });

        MenuItem bottomItem = new MenuItem("一番下へ移動");
        bottomItem.setDisable(isBottom);
        bottomItem.setOnAction(e -> {
            if (documentModel.moveLayerToBottom(target)) {
                refresh();
                notifyChanged();
            }
        });

        MenuItem exportItem = new MenuItem("個別書き出し (PNG)...");
        exportItem.setOnAction(e -> {
            if (onExportSingleLayerRequest != null) {
                onExportSingleLayerRequest.accept(target);
            }
        });

        MenuItem deleteItem = new MenuItem("削除");
        deleteItem.setDisable(onlyOne);
        deleteItem.setOnAction(e -> {
            if (documentModel.deleteLayer(target)) {
                refresh();
                notifyChanged();
            }
        });

        MenuItem deleteOthersItem = new MenuItem("他を削除");
        deleteOthersItem.setDisable(onlyOne);
        deleteOthersItem.setOnAction(e -> {
            if (documentModel.deleteOtherLayers(target)) {
                refresh();
                notifyChanged();
            }
        });

        menu.getItems().addAll(
            renameItem,
            new SeparatorMenuItem(),
            topItem, bottomItem,
            new SeparatorMenuItem(),
            exportItem,
            new SeparatorMenuItem(),
            deleteItem, deleteOthersItem
        );

        if (anchor.getScene() != null && anchor.getScene().getWindow() != null) {
            menu.show(anchor.getScene().getWindow(), screenX, screenY);
        } else {
            menu.show(this, javafx.geometry.Side.BOTTOM, 0, 2);
        }
    }

    private void promptRenameLayer(ImageLayer target) {
        TextInputDialog dialog = new TextInputDialog(target.getName());
        dialog.setTitle("レイヤー名の変更");
        dialog.setHeaderText("新しいレイヤー名を入力してください");
        dialog.setContentText("レイヤー名:");
        dialog.showAndWait().ifPresent(newName -> {
            if (documentModel.renameLayer(target, newName)) {
                refresh();
                notifyChanged();
            }
        });
    }

    private void notifyChanged() {
        if (onLayersChanged != null) onLayersChanged.run();
    }

    public void setOnLayersChanged(Runnable r) { this.onLayersChanged = r; }
    public void setOnActiveLayerChanged(Runnable r) { this.onActiveLayerChanged = r; }
    public void setOnAddImageLayerRequest(Runnable r) { this.onAddImageLayerRequest = r; }
    public void setOnOpenGifExportRequest(Runnable r) { this.onOpenGifExportRequest = r; }
    public void setOnExportSingleLayerRequest(Consumer<ImageLayer> c) { this.onExportSingleLayerRequest = c; }
}
