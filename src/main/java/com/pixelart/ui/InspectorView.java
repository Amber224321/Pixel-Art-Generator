package com.pixelart.ui;

import com.pixelart.model.BrushSettings;
import com.pixelart.model.DocumentModel;
import com.pixelart.model.ImageEditConfig;
import com.pixelart.model.PixelConfig;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;

/**
 * 5タブ構成（編集 / ドット絵 / ペン / レイヤー / 情報）の統合右インスペクター。
 * 機能をタブで明確に分離することで、UIが縦長崩壊せず直感的に操作できます。
 */
public class InspectorView extends BorderPane {

    private final TabPane tabPane;
    private final ImageEditPanelView imageEditPanel;
    private final ControlPanelView pixelControlPanel;
    private final PenPanelView penPanel;
    private final LayerPanelView layerPanel;
    private final InfoPanelView infoPanel;

    public InspectorView(DocumentModel doc, ImageEditConfig editConfig, PixelConfig pixelConfig,
                         BrushSettings penBrushSettings, BrushSettings eraserBrushSettings) {
        getStyleClass().add("inspector-panel");
        setPrefWidth(356);
        setMinWidth(316);
        setMaxWidth(400);

        imageEditPanel = new ImageEditPanelView(editConfig);
        pixelControlPanel = new ControlPanelView(pixelConfig);
        // 親枠の重複ボーダーを抑えるため内部の固定幅を柔軟化
        pixelControlPanel.setMinWidth(0);
        pixelControlPanel.setPrefWidth(USE_COMPUTED_SIZE);
        pixelControlPanel.setMaxWidth(Double.MAX_VALUE);

        penPanel = new PenPanelView(penBrushSettings, eraserBrushSettings);
        layerPanel = new LayerPanelView(doc);
        infoPanel = new InfoPanelView();

        tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabPane.getStyleClass().add("inspector-tabs");

        Tab editTab = new Tab("編集", imageEditPanel);
        Tab pixelTab = new Tab("ドット絵", pixelControlPanel);
        Tab penTab = new Tab("ペン", penPanel);
        Tab layerTab = new Tab("レイヤー", layerPanel);
        Tab infoTab = new Tab("情報", infoPanel);

        tabPane.getTabs().addAll(editTab, pixelTab, penTab, layerTab, infoTab);
        // 初期表示は「ドット絵」タブ
        tabPane.getSelectionModel().select(pixelTab);

        setCenter(tabPane);
    }

    public void selectEditTab() { tabPane.getSelectionModel().select(0); }
    public void selectPixelTab() { tabPane.getSelectionModel().select(1); }
    public void selectPenTab() { tabPane.getSelectionModel().select(2); }
    public void selectLayerTab() { tabPane.getSelectionModel().select(3); }
    public void selectInfoTab() { tabPane.getSelectionModel().select(4); }
    public int getSelectedTabIndex() { return tabPane.getSelectionModel().getSelectedIndex(); }
    public void selectTabIndex(int idx) {
        if (idx >= 0 && idx < tabPane.getTabs().size()) {
            tabPane.getSelectionModel().select(idx);
        }
    }

    public ImageEditPanelView getImageEditPanel() { return imageEditPanel; }
    public ControlPanelView getPixelControlPanel() { return pixelControlPanel; }
    public PenPanelView getPenPanel() { return penPanel; }
    public LayerPanelView getLayerPanel() { return layerPanel; }
    public InfoPanelView getInfoPanel() { return infoPanel; }
}
