package com.zalo.client.ui;

import javafx.scene.image.Image;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.prefs.Preferences;

public final class AvatarStore {
    private static final Preferences PREFS = Preferences.userNodeForPackage(AvatarStore.class);
    private static final Path ROOT = Path.of(System.getProperty("user.home"), ".zalo-network-app", "avatars");

    private AvatarStore() { }

    public static String userKey(int userId) { return "avatar.user." + userId; }
    public static String groupKey(int conversationId) { return "avatar.group." + conversationId; }

    public static String userPath(int userId) { return get(userKey(userId)); }
    public static String groupPath(int conversationId) { return get(groupKey(conversationId)); }

    public static String chooseAndSave(Window owner, String key) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Chọn ảnh đại diện");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "Ảnh (PNG, JPG, JPEG, GIF, BMP)", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"));
        File selected = chooser.showOpenDialog(owner);
        if (selected == null) return null;
        Image test = new Image(selected.toURI().toString(), 64, 64, true, true, false);
        if (test.isError() || test.getWidth() <= 0 || test.getHeight() <= 0) {
            throw new IllegalArgumentException("Tệp được chọn không phải ảnh được hỗ trợ.");
        }
        String ext = extension(selected.getName());
        try {
            Files.createDirectories(ROOT);
            Path target = ROOT.resolve(key.replaceAll("[^A-Za-z0-9._-]", "_") + ext);
            Files.copy(selected.toPath(), target, StandardCopyOption.REPLACE_EXISTING);
            PREFS.put(key, target.toAbsolutePath().toString());
            return target.toAbsolutePath().toString();
        } catch (IOException e) {
            throw new IllegalStateException("Không lưu được ảnh đại diện: " + e.getMessage(), e);
        }
    }

    private static String get(String key) {
        String path = PREFS.get(key, "");
        return !path.isBlank() && Files.isRegularFile(Path.of(path)) ? path : null;
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0) return ".png";
        String ext = name.substring(dot).toLowerCase(Locale.ROOT);
        return switch (ext) {
            case ".png", ".jpg", ".jpeg", ".gif", ".bmp" -> ext;
            default -> ".png";
        };
    }
}
