package com.zalo.client.ui;

import javafx.scene.Node;
import javafx.scene.control.Labeled;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Emoji CÓ MÀU. JavaFX (Windows/Linux) chỉ vẽ emoji đơn sắc khi để trong Label/Text, nên ta thay từng emoji
 * bằng ảnh PNG màu (resources/emoji/<codepoint hex>.png, sinh từ font Noto Color Emoji).
 * Ký tự nào không có ảnh thì giữ nguyên là chữ (không mất dữ liệu).
 */
public final class Emoji {
    private Emoji() {}

    private static final Map<Integer, Optional<Image>> CACHE = new ConcurrentHashMap<>();

    /** @return ảnh emoji của code point, hoặc null nếu không có. */
    public static Image image(int cp) {
        return CACHE.computeIfAbsent(cp, c -> {
            try (InputStream in = Emoji.class.getResourceAsStream("/emoji/" + Integer.toHexString(c) + ".png")) {
                return in == null ? Optional.<Image>empty() : Optional.of(new Image(in));
            } catch (Exception e) {
                return Optional.<Image>empty();
            }
        }).orElse(null);
    }

    public static boolean has(int cp) { return image(cp) != null; }

    private static ImageView view(Image img, double size) {
        ImageView iv = new ImageView(img);
        iv.setFitWidth(size);
        iv.setFitHeight(size);
        iv.setPreserveRatio(true);
        iv.setSmooth(true);
        return iv;
    }

    /** Một emoji đơn lẻ (ví dụ "👍") thành ảnh màu; không có ảnh thì trả Text thường. */
    public static Node icon(String emoji, double size) {
        int cp = emoji.codePointAt(0);
        Image img = image(cp);
        return img == null ? new Text(emoji) : view(img, size);
    }

    /** Đặt emoji màu làm biểu tượng của Button / Label (thay cho chữ emoji đơn sắc). */
    public static void apply(Labeled target, String emoji, double size) {
        target.setText("");
        target.setGraphic(icon(emoji, size));
    }

    /**
     * Đoạn văn bản có emoji màu chèn giữa chữ (TextFlow tự xuống dòng).
     * @param maxWidth chiều rộng tối đa trước khi xuống dòng
     */
    public static TextFlow flow(String s, double fontSize, double maxWidth, String textStyle) {
        TextFlow tf = new TextFlow();
        tf.setMaxWidth(maxWidth);
        StringBuilder sb = new StringBuilder();
        String str = s == null ? "" : s;
        int i = 0;
        while (i < str.length()) {
            int cp = str.codePointAt(i);
            i += Character.charCount(cp);
            boolean joiner = cp == 0xFE0F || cp == 0x200D;                  // chọn kiểu emoji / nối ZWJ: bỏ qua
            if (joiner) continue;
            Image img = cp > 0x7F ? image(cp) : null;
            if (img != null) {
                if (sb.length() > 0) { tf.getChildren().add(text(sb.toString(), fontSize, textStyle)); sb.setLength(0); }
                tf.getChildren().add(view(img, fontSize * 1.35));
            } else {
                sb.appendCodePoint(cp);
            }
        }
        if (sb.length() > 0) tf.getChildren().add(text(sb.toString(), fontSize, textStyle));
        return tf;
    }

    private static Text text(String s, double size, String style) {
        Text t = new Text(s);
        t.setStyle("-fx-font-size:" + (int) size + "px;" + (style == null ? "" : style));
        return t;
    }
}
