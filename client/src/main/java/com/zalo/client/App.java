package com.zalo.client;

import com.zalo.client.core.ClientCore;
import com.zalo.client.core.ConvModel;
import com.zalo.client.core.MsgModel;
import com.zalo.client.net.NetworkService;
import com.zalo.client.ui.LoginView;
import com.zalo.client.ui.MainView;
import com.zalo.common.Config;
import com.zalo.common.Packet;
import com.zalo.common.Protocol;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/**
 * Khung ứng dụng JavaFX + cầu nối ClientCore -> giao diện.
 * Chạy 2-3 Client trên cùng máy: mvn -pl client javafx:run   (mở terminal mới cho mỗi Client).
 */
public class App extends Application implements ClientCore.Ui {
    private Stage stage;
    private Config cfg;
    private ClientCore core;
    private LoginView login;
    private MainView main;
    private java.awt.TrayIcon tray;
    private int trayConvId = -1;

    @Override
    public void start(Stage s) {
        stage = s;
        // Áp stylesheet Zalo (bo tròn...) cho MỌI cửa sổ/menu/hộp thoại, kể cả cái mở sau này
        String css = App.class.getResource("/style.css").toExternalForm();
        javafx.stage.Window.getWindows().addListener((javafx.collections.ListChangeListener<javafx.stage.Window>) ch -> {
            while (ch.next()) {
                if (!ch.wasAdded()) continue;
                for (javafx.stage.Window w : ch.getAddedSubList()) {
                    Runnable add = () -> {
                        if (w.getScene() != null && !w.getScene().getStylesheets().contains(css)) w.getScene().getStylesheets().add(css);
                    };
                    add.run();
                    w.sceneProperty().addListener((o, a, b) -> add.run());
                }
            }
        });
        cfg = Config.load(System.getProperty("client.config", "client.properties"));
        core = new ClientCore(cfg, this);
        stage.setTitle("Zalo - Lập trình ứng dụng mạng");
        stage.focusedProperty().addListener((o, a, focused) -> {
            core.onFocusChanged(focused);
            updateTitle();
        });
        initTray();
        stage.setOnCloseRequest(e -> {
            if (main != null && !com.zalo.client.ui.Confirm.ask(stage, "Thoát ứng dụng", "Bạn có chắc chắn muốn thoát? Bạn sẽ ngừng nhận tin nhắn mới.", "Thoát")) {
                e.consume();
                return;
            }
            if (tray != null) java.awt.SystemTray.getSystemTray().remove(tray);
            core.shutdown();
            Platform.exit();
            System.exit(0);
        });
        showLogin(null);
        stage.show();
    }

    private void showLogin(String message) {
        main = null;
        login = new LoginView(this, cfg.get("server.host", "localhost"), cfg.get("server.port", "9000"), message);
        StackPane root = new StackPane(login);
        root.setAlignment(Pos.CENTER);
        stage.setScene(new Scene(root, 520, 460));
    }

    // ------------------------------------------------------------------ hành động từ LoginView
    public void doLogin(String host, String port, String user, String pass) {
        System.setProperty("server.host", host);                // Config.get() ưu tiên -D
        System.setProperty("server.port", port);
        try {
            core.login(user, pass);
        } catch (Exception e) {
            login.setBusy(false, "Lỗi khởi động: " + e.getMessage());
        }
    }

    public void doRegister(String host, String port, String user, String phone, String pass, String display) {
        System.setProperty("server.host", host);
        System.setProperty("server.port", port);
        login.setBusy(true, "Đang đăng ký...");
        ClientCore.registerAsync(cfg, user, phone, pass, display, r -> {
            if (r.boolVal("ok", false)) {
                login.setBusy(false, "");
                login.showOk("Đăng ký thành công! Hãy đăng nhập.");
            } else {
                String err = r.str("message") != null ? r.str("message") : r.str("error");
                login.setBusy(false, Protocol.ERR_USERNAME_TAKEN.equals(r.str("error")) ? "Tên đăng nhập hoặc SĐT đã tồn tại" : err);
            }
        });
    }

    // ------------------------------------------------------------------ ClientCore.Ui
    @Override
    public void onAuth(boolean ok, String error) {
        if (ok) {
            main = new MainView(core);
            stage.setScene(new Scene(main, 1360, 820));
            stage.setMinWidth(1120);
            stage.setMinHeight(700);
            stage.setTitle("Zalo - " + core.myName);
        } else {
            core.shutdown();
            String msg = Protocol.ERR_BAD_CREDENTIALS.equals(error) ? "Sai tên đăng nhập hoặc mật khẩu" : "Đăng nhập thất bại: " + error;
            login.setBusy(false, msg);
        }
    }

    @Override
    public void onConnState(NetworkService.State s, String detail) {
        if (main != null) main.setConnState(s, detail);
        else if (login != null && s == NetworkService.State.RECONNECTING) login.setBusy(true, "Không kết nối được Server, đang thử lại...");
    }

    @Override
    public void onForceLogout(String reason) {
        core.shutdown();
        Alert a = new Alert(Alert.AlertType.WARNING, reason, javafx.scene.control.ButtonType.OK);
        a.setHeaderText("Bị đăng xuất");
        showLogin(reason);
        a.show();
    }

    @Override public void onConvListChanged() {
        if (main != null) main.refreshList();
        updateTitle();
    }
    @Override public void onConvChanged(int id) { if (main != null) main.convChanged(id); }
    @Override public void onTyping(int id) { if (main != null) main.convChanged(id); }
    @Override public void onOpenConversation(int id) { if (main != null) main.openConversation(id); }
    @Override public void onSocial(Packet p) { if (main != null) main.onSocial(p); }
    @Override public void onPresence(int userId, boolean online, long lastSeen) {
        if (main != null) main.updatePresence(userId, online, lastSeen);
    }

    @Override
    public void onToast(String msg) {
        if (main != null) main.toast(msg);
    }

    // ------------------------------------------------------------------ Thông báo tin nhắn mới
    /** Tiêu đề cửa sổ hiện "(n)" = tổng số tin chưa đọc. */
    private void updateTitle() {
        if (main == null) return;
        int unread = 0;
        for (ConvModel c : core.convs.values()) unread += c.unread;
        stage.setTitle((unread > 0 ? "(" + unread + ") " : "") + "Zalo - " + core.myName);
    }

    private void initTray() {
        System.setProperty("java.awt.headless", "false");
        java.awt.EventQueue.invokeLater(() -> {
            try {
                if (!java.awt.SystemTray.isSupported()) return;
                java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                java.awt.Graphics2D g = img.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new java.awt.Color(0, 104, 255));
                g.fillOval(0, 0, 16, 16);
                g.setColor(java.awt.Color.WHITE);
                g.setFont(new java.awt.Font("SansSerif", java.awt.Font.BOLD, 11));
                g.drawString("Z", 4, 12);
                g.dispose();
                tray = new java.awt.TrayIcon(img, "Zalo");
                tray.setImageAutoSize(true);
                tray.addActionListener(e -> Platform.runLater(() -> {      // bấm vào thông báo: mở lại cửa sổ + hội thoại
                    stage.setIconified(false);
                    stage.show();
                    stage.toFront();
                    stage.requestFocus();
                    if (main != null && trayConvId > 0) main.openConversation(trayConvId);
                }));
                java.awt.SystemTray.getSystemTray().add(tray);
            } catch (Throwable t) {
                tray = null;                                               // không có khay hệ thống: vẫn có toast + tiếng bíp
            }
        });
    }

    /** Có tin mới mà người dùng chưa đang xem: toast trong app; nếu cửa sổ không focus thì thêm popup hệ thống + tiếng bíp. */
    @Override
    public void onIncoming(ConvModel c, MsgModel m) {
        String title = c.title(core.myId);
        String body = (c.isGroup() && m.senderName != null && !m.senderName.isEmpty() ? m.senderName + ": " : "") + m.preview();
        if (body.length() > 100) body = body.substring(0, 100) + "...";
        if (main != null && com.zalo.client.ui.AppPreferences.inAppNotifications()) main.toast("💬 " + title + ": " + body);
        if (com.zalo.client.ui.AppPreferences.soundNotifications()) {
            try { java.awt.Toolkit.getDefaultToolkit().beep(); } catch (Throwable ignored) { }
        }
        if (!stage.isFocused() && tray != null && com.zalo.client.ui.AppPreferences.desktopNotifications()) {
            trayConvId = c.id;
            final String b = body;
            java.awt.EventQueue.invokeLater(() -> tray.displayMessage(title, b, java.awt.TrayIcon.MessageType.NONE));
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
