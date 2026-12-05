package com.zalo.client.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Tiện ích giao diện dùng chung (Time + Sender). */
public final class UiUtil {
    private UiUtil() {}

    private static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DMY_HM = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    /** Time: Server Unix ms (UTC) -> giờ Việt Nam. Hôm nay chỉ hiện HH:mm, ngày khác hiện kèm ngày/tháng. */
    public static String time(long ms) {
        ZonedDateTime z = Instant.ofEpochMilli(ms).atZone(VN);
        return z.toLocalDate().equals(LocalDate.now(VN)) ? HM.format(z) : DMY_HM.format(z);
    }

    /** Sender: màu tên ổn định theo user_id. */
    public static Color userColor(int userId) {
        return Color.hsb((userId * 47) % 360, 0.6, 0.7);
    }

    public static String css(Color c) {
        return String.format("#%02x%02x%02x", (int) (c.getRed() * 255), (int) (c.getGreen() * 255), (int) (c.getBlue() * 255));
    }

    /** Avatar tròn chữ cái đầu, tô màu theo user_id. */
    public static Node avatar(String name, int userId, double radius) {
        return avatar(name, userId, radius, null);
    }

    public static Node avatar(String name, int userId, double radius, String imagePath) {
        if (imagePath != null && !imagePath.isBlank()) {
            try {
                java.io.File file = new java.io.File(imagePath);
                if (file.isFile()) {
                    Image image = new Image(file.toURI().toString(), radius * 2, radius * 2, true, true, false);
                    if (!image.isError() && image.getWidth() > 0) {
                        ImageView view = new ImageView(image);
                        view.setFitWidth(radius * 2);
                        view.setFitHeight(radius * 2);
                        view.setPreserveRatio(false);
                        view.setSmooth(true);
                        view.setClip(new Circle(radius, radius, radius));
                        Circle border = new Circle(radius);
                        border.setFill(Color.TRANSPARENT);
                        border.setStroke(Color.web("#ffffff"));
                        border.setStrokeWidth(1.2);
                        StackPane photo = new StackPane(view, border);
                        photo.setAlignment(Pos.CENTER);
                        photo.setMinSize(radius * 2, radius * 2);
                        photo.setMaxSize(radius * 2, radius * 2);
                        return photo;
                    }
                }
            } catch (RuntimeException ignored) { }
        }
        Circle c = new Circle(radius, userColor(userId));
        String ch = name == null || name.isBlank() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase();
        Label l = new Label(ch);
        l.setStyle("-fx-text-fill:white;-fx-font-weight:bold;-fx-font-size:" + (int) (radius * 0.9) + "px;");
        StackPane sp = new StackPane(c, l);
        sp.setAlignment(Pos.CENTER);
        sp.setMinSize(radius * 2, radius * 2);
        sp.setMaxSize(radius * 2, radius * 2);
        return sp;
    }

    public static String size(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format("%.1f KB", b / 1024.0);
        if (b < 1024L * 1024 * 1024) return String.format("%.1f MB", b / 1048576.0);
        return String.format("%.2f GB", b / 1073741824.0);
    }

    /** "Hoạt động 5 phút trước" từ last_seen (Server Unix ms). */
    public static String ago(long ms) {
        if (ms <= 0) return "Ngoại tuyến";
        long s = Math.max(0, (System.currentTimeMillis() - ms) / 1000);
        if (s < 60) return "Vừa mới hoạt động";
        if (s < 3600) return "Hoạt động " + (s / 60) + " phút trước";
        if (s < 86400) return "Hoạt động " + (s / 3600) + " giờ trước";
        return "Hoạt động " + (s / 86400) + " ngày trước";
    }

    /** Nhãn thời gian ngắn cho danh sách hội thoại: "Vừa xong", "5 phút", "3 giờ", "2 ngày", hoặc dd/MM. */
    public static String shortAgo(long ms) {
        if (ms <= 0) return "";
        long s = Math.max(0, (System.currentTimeMillis() - ms) / 1000);
        if (s < 60) return "Vừa xong";
        if (s < 3600) return (s / 60) + " phút";
        if (s < 86400) return (s / 3600) + " giờ";
        if (s < 7 * 86400) return (s / 86400) + " ngày";
        return DateTimeFormatter.ofPattern("dd/MM").format(Instant.ofEpochMilli(ms).atZone(VN));
    }

    public static String duration(int sec) {
        return (sec / 60) + ":" + String.format("%02d", sec % 60);
    }
}
