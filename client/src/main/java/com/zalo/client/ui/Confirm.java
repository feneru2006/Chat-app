package com.zalo.client.ui;

import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.stage.Window;

import java.util.Optional;

/** Hộp thoại xác nhận dùng chung cho MỌI hành động xóa / hủy / thoát. */
public final class Confirm {
    private Confirm() {}

    /**
     * @param okText chữ trên nút xác nhận (vd "Xóa", "Thu hồi", "Thoát")
     * @return true nếu người dùng bấm nút xác nhận
     */
    public static boolean ask(Window owner, String title, String message, String okText) {
        ButtonType ok = new ButtonType(okText, ButtonBar.ButtonData.OK_DONE);
        ButtonType no = new ButtonType("Hủy", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert a = new Alert(Alert.AlertType.NONE, message, ok, no);
        a.setTitle(title);
        a.setHeaderText(title);
        if (owner != null) a.initOwner(owner);
        a.getDialogPane().getStyleClass().add("confirm-dialog");
        Button okBtn = (Button) a.getDialogPane().lookupButton(ok);
        if (okBtn != null) okBtn.getStyleClass().add("danger");
        Button noBtn = (Button) a.getDialogPane().lookupButton(no);
        if (noBtn != null) noBtn.setDefaultButton(true);          // Enter mặc định = Hủy (an toàn)
        if (okBtn != null) okBtn.setDefaultButton(false);
        Optional<ButtonType> r = a.showAndWait();
        return r.isPresent() && r.get() == ok;
    }
}
