package com.zalo.client.ui;

import com.zalo.client.core.ClientCore;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Alert;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.scene.control.Button;

public final class SettingsDialog {
    private SettingsDialog() { }

    public static void show(Window owner, ClientCore core) {
        show(owner, core, () -> { });
    }

    public static void show(Window owner, ClientCore core, Runnable onAvatarChanged) {
        Dialog<Void> dialog = new Dialog<>();
        if (owner != null) dialog.initOwner(owner);
        dialog.setTitle("Cài đặt Zalo");
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().getStyleClass().add("settings-dialog");

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabs.getTabs().addAll(
                new Tab("Chung", buildGeneral(owner, core, onAvatarChanged)),
                new Tab("Thông báo", buildNotifications()),
                new Tab("Kết nối", buildConnection(core)),
                new Tab("Giới thiệu", buildAbout())
        );
        dialog.getDialogPane().setContent(tabs);
        dialog.getDialogPane().setPrefSize(680, 470);
        dialog.showAndWait();
    }

    private static Node buildGeneral(Window owner, ClientCore core, Runnable onAvatarChanged) {
        VBox page = page();
        page.getChildren().addAll(
                heading("Tài khoản"),
                accountCard(owner, core, onAvatarChanged),
                heading("Trải nghiệm ứng dụng"),
                note("Giao diện hiện tại sử dụng bố cục Zalo PC kết hợp các tiện ích trò chuyện của Messenger."),
                note("Các tùy chọn quyền riêng tư cần đồng bộ Server sẽ chỉ được bật khi có gói tin và xử lý tương ứng trong giao thức chung.")
        );
        return page;
    }

    private static Node accountCard(Window owner, ClientCore core, Runnable onAvatarChanged) {
        VBox card = new VBox(10);
        card.getStyleClass().add("settings-account-card");
        card.setPadding(new Insets(16));
        HBox row = new HBox(14);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getChildren().add(UiUtil.avatar(core.myName, core.myId, 25, AvatarStore.userPath(core.myId)));
        VBox details = new VBox(4);
        Label name = new Label(core.myName == null || core.myName.isBlank() ? "Người dùng Zalo" : core.myName);
        name.getStyleClass().add("settings-account-name");
        Label id = new Label("Mã người dùng: " + core.myId);
        id.getStyleClass().add("settings-muted");
        details.getChildren().addAll(name, id);
        row.getChildren().add(details);
        Button change = new Button("Đổi ảnh đại diện");
        change.setOnAction(e -> {
            try {
                String path = AvatarStore.chooseAndSave(owner, AvatarStore.userKey(core.myId));
                if (path != null) {
                    row.getChildren().set(0, UiUtil.avatar(core.myName, core.myId, 25, path));
                    if (onAvatarChanged != null) onAvatarChanged.run();
                }
            } catch (RuntimeException ex) {
                Alert alert = new Alert(Alert.AlertType.ERROR, ex.getMessage(), ButtonType.OK);
                alert.setTitle("Không đổi được ảnh");
                if (owner != null) alert.initOwner(owner);
                alert.showAndWait();
            }
        });
        card.getChildren().addAll(row, change, note("Ảnh đại diện này hiện được lưu và hiển thị trên máy bạn. Chưa đồng bộ tới tài khoản ở các thiết bị khác."));
        return card;
    }

    private static Node buildNotifications() {
        VBox page = page();
        page.getChildren().addAll(
                heading("Thông báo và âm thanh"),
                note("Các thay đổi được lưu trên máy này và áp dụng ngay lập tức."),
                new Separator(),
                preferenceRow("Thông báo trong ứng dụng", "Hiển thị thông báo nổi khi có tin nhắn mới.",
                        AppPreferences.inAppNotifications(), AppPreferences::setInAppNotifications),
                new Separator(),
                preferenceRow("Âm báo tin nhắn", "Phát âm thanh khi nhận được tin nhắn mới.",
                        AppPreferences.soundNotifications(), AppPreferences::setSoundNotifications),
                new Separator(),
                preferenceRow("Thông báo Windows", "Hiển thị thông báo hệ thống khi cửa sổ ứng dụng không được tập trung.",
                        AppPreferences.desktopNotifications(), AppPreferences::setDesktopNotifications)
        );
        return page;
    }

    private static Node buildConnection(ClientCore core) {
        VBox page = page();
        String host = core.cfg.get("server.host", "localhost");
        String port = core.cfg.get("server.port", "9000");
        String tls = core.cfg.get("tls.enabled", "false");
        page.getChildren().addAll(
                heading("Trạng thái kết nối"),
                valueRow("Trạng thái", core.isOnline() ? "Đang kết nối" : "Mất kết nối", core.isOnline()),
                valueRow("Máy chủ", host + ":" + port, false),
                valueRow("Mã hóa TLS", Boolean.parseBoolean(tls) ? "Đang bật theo cấu hình Client" : "Đang tắt theo cấu hình Client", Boolean.parseBoolean(tls)),
                new Separator(),
                note("Cài đặt máy chủ và chứng chỉ TLS được quản lý bằng file cấu hình client.properties. Không thay đổi cấu hình mạng trực tiếp tại cửa sổ này để tránh làm sai hợp đồng kết nối của nhóm.")
        );
        return page;
    }

    private static Node buildAbout() {
        VBox page = page();
        page.getChildren().addAll(
                heading("Zalo – Ứng dụng nhắn tin thời gian thực"),
                note("Đồ án môn học: Lập trình Ứng dụng Mạng."),
                note("Công nghệ: Java 25, JavaFX, TCP Socket, SSL/TLS và MySQL/MariaDB."),
                note("Kiến trúc truyền tải: Hybrid P2P và Client–Server."),
                new Separator(),
                note("Phiên bản giao diện: UI Draft 03.")
        );
        return page;
    }

    private static VBox page() {
        VBox page = new VBox(14);
        page.setPadding(new Insets(22));
        page.getStyleClass().add("settings-page");
        return page;
    }

    private static Label heading(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("settings-heading");
        return label;
    }

    private static Label note(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add("settings-muted");
        return label;
    }

    private static Node preferenceRow(String title, String description, boolean initial, java.util.function.Consumer<Boolean> save) {
        HBox row = new HBox(16);
        row.setAlignment(Pos.CENTER_LEFT);
        VBox labels = new VBox(4);
        Label name = new Label(title);
        name.getStyleClass().add("settings-row-title");
        Label detail = note(description);
        labels.getChildren().addAll(name, detail);
        HBox.setHgrow(labels, Priority.ALWAYS);
        CheckBox check = new CheckBox();
        check.setSelected(initial);
        check.setOnAction(e -> save.accept(check.isSelected()));
        row.getChildren().addAll(labels, check);
        return row;
    }

    private static Node valueRow(String title, String value, boolean good) {
        HBox row = new HBox(12);
        row.setAlignment(Pos.CENTER_LEFT);
        Label name = new Label(title);
        name.getStyleClass().add("settings-row-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label detail = new Label(value);
        detail.getStyleClass().add(good ? "settings-value-good" : "settings-muted");
        row.getChildren().addAll(name, spacer, detail);
        return row;
    }
}
