package com.zalo.client.ui;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.GridPane;
import javafx.stage.Popup;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Bảng chọn Emoji (tiêu chí Emoji). Hiển thị emoji MÀU (ảnh PNG, xem Emoji.java) và cuộn được.
 * Chuỗi gửi đi vẫn là ký tự Unicode (UTF-8 4-byte) nên đi qua Socket/MySQL utf8mb4 nguyên vẹn.
 */
public final class EmojiPicker {
    // Các dải code point hay dùng (mặt cười, cử chỉ, tim, vật dụng, thiên nhiên, đồ ăn, phương tiện...)
    private static final int[][] RANGES = {
            {0x1F600, 0x1F64F}, {0x1F44B, 0x1F450}, {0x1F4AA, 0x1F4AA}, {0x1F64F, 0x1F64F},
            {0x2764, 0x2764}, {0x1F493, 0x1F49F}, {0x1F90D, 0x1F90F}, {0x1F44D, 0x1F44E}, {0x1F525, 0x1F525},
            {0x1F389, 0x1F38A}, {0x1F4AF, 0x1F4AF}, {0x2705, 0x2705}, {0x274C, 0x274C}, {0x2B50, 0x2B50},
            {0x1F436, 0x1F43F}, {0x1F330, 0x1F33F}, {0x1F340, 0x1F37F}, {0x1F380, 0x1F393},
            {0x26BD, 0x26BE}, {0x1F680, 0x1F6A5}, {0x1F4A1, 0x1F4A9}, {0x1F9E0, 0x1F9FF}};

    private final Popup popup = new Popup();

    public EmojiPicker(Consumer<String> onPick) {
        List<Integer> all = new ArrayList<>();
        for (int[] r : RANGES) {
            for (int cp = r[0]; cp <= r[1]; cp++) {
                if (Emoji.has(cp) && !all.contains(cp)) all.add(cp);
            }
        }
        GridPane g = new GridPane();
        g.setHgap(2);
        g.setVgap(2);
        g.setStyle("-fx-padding:6;");
        int cols = 9;
        for (int i = 0; i < all.size(); i++) {
            String e = new String(Character.toChars(all.get(i)));
            Button b = new Button();
            b.setGraphic(Emoji.icon(e, 24));
            b.setStyle("-fx-background-color:transparent;-fx-padding:3;-fx-cursor:hand;");
            b.setOnMouseEntered(ev -> b.setStyle("-fx-background-color:#e8f0fe;-fx-padding:3;-fx-cursor:hand;"));
            b.setOnMouseExited(ev -> b.setStyle("-fx-background-color:transparent;-fx-padding:3;-fx-cursor:hand;"));
            b.setOnAction(ev -> onPick.accept(e));
            g.add(b, i % cols, i / cols);
        }
        ScrollPane sp = new ScrollPane(g);
        sp.setPrefSize(9 * 36 + 28, 260);
        sp.setFitToWidth(true);
        sp.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        sp.setStyle("-fx-background-color:white;-fx-border-color:#bbb;");
        popup.getContent().add(sp);
        popup.setAutoHide(true);
    }

    public void toggle(Node anchor) {
        if (popup.isShowing()) {
            popup.hide();
            return;
        }
        var b = anchor.localToScreen(anchor.getBoundsInLocal());
        popup.show(anchor.getScene().getWindow(), b.getMinX() - 20, b.getMinY() - 266);
    }
}
