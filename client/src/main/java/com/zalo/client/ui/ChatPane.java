package com.zalo.client.ui;

import com.zalo.client.core.ClientCore;
import com.zalo.client.core.ConvModel;
import com.zalo.client.core.MsgModel;
import com.zalo.client.media.AudioRecorder;
import com.zalo.common.MessageStateCalc.State;
import com.zalo.common.Protocol;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Slider;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.SnapshotParameters;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.shape.Rectangle;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Khung chat một hội thoại. Hiển thị: Sender (avatar + tên màu), Time, State (✓ / ✓✓ / Đã xem),
 * Image (thumbnail), Video, Sound, File, Emoji, Reaction, Thu hồi / Xóa phía tôi, "Đang soạn tin".
 */
public final class ChatPane extends BorderPane {
    private final ClientCore core;
    private final ConvModel conv;
    private final MainView main;
    private final ListView<MsgModel> list = new ListView<>();
    private final Label title = new Label();
    private final Label sub = new Label();
    private final StackPane headerAvatar = new StackPane();
    private final Button olderBtn = new Button("↑ Tải tin cũ hơn");
    private final TextField input = new TextField();
    private final EmojiPicker emoji;
    private final AudioRecorder recorder = new AudioRecorder();
    private boolean recording;
    private MsgModel replying;                                  // tin đang được trả lời (null = không)
    private final HBox replyBar = new HBox(8);
    private final Label replyLbl = new Label();
    private Stage activeVideoStage; 
    private static final Map<String, Image> VIDEO_THUMBS = new java.util.concurrent.ConcurrentHashMap<>();

    // Đang soạn tin: debounce 500ms mới báo "đang gõ", 3s không gõ thì báo "ngừng".
    private final PauseTransition debounce = new PauseTransition(Duration.millis(500));
    private final PauseTransition idle = new PauseTransition(Duration.seconds(3));
    private boolean typingSent;

    public ChatPane(ClientCore core, ConvModel conv, MainView main) {
        this.core = core;
        this.conv = conv;
        this.main = main;

        // ---- header
        title.setStyle("-fx-font-weight:bold;-fx-font-size:16px;");
        sub.setStyle("-fx-text-fill:#777;-fx-font-size:12px;");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        headerAvatar.getChildren().setAll(UiUtil.avatar(conv.title(core.myId), conv.isGroup() ? conv.id : conv.peer(core.myId).userId,
                20, conv.isGroup() ? AvatarStore.groupPath(conv.id) : AvatarStore.userPath(conv.peer(core.myId).userId)));
        HBox head = new HBox(10, headerAvatar, new VBox(2, title, sub), sp, olderBtn);
        head.setAlignment(Pos.CENTER_LEFT);
        head.setPadding(new Insets(10));
        head.setStyle("-fx-background-color:white;-fx-border-color:#e3e6ea;-fx-border-width:0 0 1 0;");
        if (conv.isGroup()) {
            Button info = new Button("⚙ Nhóm");
            info.setOnAction(e -> Dialogs.groupInfo(core, main, conv));
            head.getChildren().add(info);
        }
        Button clear = new Button();
        Emoji.apply(clear, "🗑", 18);
        clear.setTooltip(new javafx.scene.control.Tooltip("Xóa lịch sử trò chuyện (chỉ phía tôi)"));
        clear.setOnAction(e -> {
            if (Confirm.ask(getScene().getWindow(), "Xóa lịch sử trò chuyện", "Toàn bộ tin nhắn trong cuộc trò chuyện này sẽ bị xóa ở phía bạn (người khác vẫn còn). Bạn có chắc chắn?", "Xóa lịch sử"))
                core.clearHistory(conv.id);
        });
        head.getChildren().add(clear);
        olderBtn.setOnAction(e -> core.loadOlder(conv));
        setTop(head);

        // ---- danh sách tin
        list.setItems(conv.messages);
        list.setFocusTraversable(false);
        list.getStyleClass().add("chat-list");
        list.setCellFactory(v -> new MsgCell());
        list.skinProperty().addListener((o, a, b) -> Platform.runLater(this::hookScroll));
        setCenter(list);

        // ---- thanh nhập
        emoji = new EmojiPicker(e -> { input.appendText(e); input.requestFocus(); input.end(); });
        Button emojiBtn = new Button();
        Emoji.apply(emojiBtn, "😀", 20);
        emojiBtn.setOnAction(e -> emoji.toggle(emojiBtn));
        Button attach = new Button();
        Emoji.apply(attach, "📎", 20);
        attach.setOnAction(e -> pickFile());
        Button mic = new Button();
        Emoji.apply(mic, "🎤", 20);
        mic.setTooltip(new javafx.scene.control.Tooltip("Nhấn giữ để ghi âm, thả để gửi"));
        mic.setOnMousePressed(e -> startRecord(mic));
        mic.setOnMouseReleased(e -> stopRecord(mic));
        Button send = new Button("Gửi");
        send.getStyleClass().add("primary");
        send.setGraphic(Icons.node(Icons.SEND, "white", 14));
        send.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
        input.setPromptText("Nhập tin nhắn...");
        HBox.setHgrow(input, Priority.ALWAYS);
        input.setOnAction(e -> doSend());
        send.setOnAction(e -> doSend());
        HBox bar = new HBox(6, emojiBtn, attach, mic, input, send);
        bar.setPadding(new Insets(8));
        bar.setAlignment(Pos.CENTER);
        bar.setStyle("-fx-background-color:white;-fx-border-color:#e3e6ea;-fx-border-width:1 0 0 0;");
        Button cancelReply = new Button();
        cancelReply.getStyleClass().add("icon-btn");
        cancelReply.setGraphic(Icons.node(Icons.CLOSE, "#666", 12));
        cancelReply.setOnAction(e -> clearReply());
        Region rsp = new Region();
        HBox.setHgrow(rsp, Priority.ALWAYS);
        replyLbl.setMaxWidth(640);
        replyBar.getChildren().addAll(replyLbl, rsp, cancelReply);
        replyBar.setAlignment(Pos.CENTER_LEFT);
        replyBar.setPadding(new Insets(6, 10, 6, 10));
        replyBar.setStyle("-fx-background-color:#f2f7ff;-fx-border-color:#0068ff;-fx-border-width:0 0 0 3;");
        replyBar.setVisible(false);
        replyBar.setManaged(false);
        setBottom(new VBox(replyBar, bar));

        // ---- typing
        input.textProperty().addListener((o, a, text) -> {
            if (text == null || text.isEmpty()) return;
            debounce.playFromStart();
            idle.playFromStart();
        });
        debounce.setOnFinished(e -> {
            if (!typingSent) { typingSent = true; core.sendTyping(conv.id, true); }
        });
        idle.setOnFinished(e -> {
            if (typingSent) { typingSent = false; core.sendTyping(conv.id, false); }
        });

        updateHeader();
    }

    // ------------------------------------------------------------------ vòng đời hiển thị
    public void onOpened() {
        updateHeader();
        Platform.runLater(() -> {
            if (!conv.messages.isEmpty()) list.scrollTo(conv.messages.size() - 1);
            input.requestFocus();
        });
    }

    /** Gọi mỗi khi dữ liệu hội thoại đổi (tin mới, trạng thái, đang soạn, P2P...). */
    public void onChanged() {
        updateHeader();
        int n = conv.messages.size();
        switch (conv.changeKind) {
            case ConvModel.KIND_APPEND -> { list.refresh(); if (n > 0) list.scrollTo(n - 1); }
            case ConvModel.KIND_INITIAL -> { list.refresh(); Platform.runLater(() -> { if (n > 0) list.scrollTo(n - 1); }); }
            case ConvModel.KIND_PREPEND -> { list.refresh(); int added = conv.addedCount; Platform.runLater(() -> list.scrollTo(Math.max(0, added))); }
            default -> list.refresh();
        }
    }

    public void refreshPresence() {
        updateHeader();
    }

    public void refreshAvatar() {
        int avatarId = conv.isGroup() ? conv.id : conv.peer(core.myId).userId;
        String path = conv.isGroup() ? AvatarStore.groupPath(conv.id) : AvatarStore.userPath(avatarId);
        headerAvatar.getChildren().setAll(UiUtil.avatar(conv.title(core.myId), avatarId, 20, path));
        updateHeader();
    }

    private void updateHeader() {
        title.setText(conv.title(core.myId));
        String s;
        long now = System.currentTimeMillis();
        StringBuilder who = new StringBuilder();
        for (Map.Entry<Integer, Long> e : conv.typing.entrySet()) {
            if (e.getValue() > now) {
                ConvModel.Member m = conv.member(e.getKey());
                if (who.length() > 0) who.append(", ");
                who.append(m == null ? "?" : m.displayName);
            }
        }
        if (who.length() > 0) {
            s = who + " đang soạn tin...";
        } else if (conv.isGroup()) {
            s = conv.members.size() + " thành viên";
        } else {
            ConvModel.Member p = conv.peer(core.myId);
            s = p != null && p.online ? "Đang hoạt động • kênh: " + (core.p2pConnected(conv) ? "P2P trực tiếp" : "qua Server") : (p == null ? "Ngoại tuyến" : UiUtil.ago(p.lastSeen));
        }
        sub.setText(s);
        olderBtn.setVisible(conv.hasMore && conv.historyLoaded);
        olderBtn.setManaged(conv.hasMore && conv.historyLoaded);
    }

    /** Cuộn lên sát đầu danh sách => tự tải 30 tin cũ hơn (History / Pagination). */
    private void hookScroll() {
        for (Node n : list.lookupAll(".scroll-bar")) {
            if (n instanceof ScrollBar sb && sb.getOrientation() == Orientation.VERTICAL) {
                sb.valueProperty().addListener((o, a, v) -> {
                    if (v.doubleValue() <= 0.001 && conv.historyLoaded) core.loadOlder(conv);
                });
            }
        }
    }

    // ------------------------------------------------------------------ gửi
    private void doSend() {
        String t = input.getText();
        if (t == null || t.isBlank()) return;
        core.sendText(conv.id, t.trim(), replying == null ? 0 : replying.id);
        clearReply();
        input.clear();
        typingSent = false;
        debounce.stop();
        idle.stop();
    }

    private void pickFile() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Chọn ảnh / video (.mp4) / tệp");
        File f = fc.showOpenDialog(getScene().getWindow());
        if (f != null) {
            core.sendMedia(conv.id, f, ClientCore.typeOf(f), 0, replying == null ? 0 : replying.id);
            clearReply();
        }
    }

    private void startRecord(Button mic) {
        if (recording) return;
        try {
            recorder.start();
            recording = true;
            Emoji.apply(mic, "⏺", 20);
            mic.setStyle("-fx-background-color:#e53935;-fx-text-fill:white;");
        } catch (Exception ex) {
            main.toast("Không mở được micro: " + ex.getMessage());
        }
    }

    private void stopRecord(Button mic) {
        if (!recording) return;
        recording = false;
        Emoji.apply(mic, "🎤", 20);
        mic.setStyle("");
        try {
            File wav = new File(new File(core.cfg.get("download.dir", "downloads"), "voice"), "voice_" + System.currentTimeMillis() + ".wav");
            AudioRecorder.Result r = recorder.stop(wav);
            if (r == null) main.toast("Ghi âm quá ngắn (< 1 giây)");
            else {
                core.sendMedia(conv.id, r.wav(), Protocol.MSG_SOUND, r.durationSec(), replying == null ? 0 : replying.id);
                clearReply();
            }
        } catch (IOException ex) {
            main.toast("Lỗi ghi âm: " + ex.getMessage());
        }
    }

    // ================================================================== ô tin nhắn
    private final class MsgCell extends ListCell<MsgModel> {
        MsgCell() {
            setStyle("-fx-background-color:transparent;-fx-padding:2 8;");
        }

        @Override
        protected void updateItem(MsgModel m, boolean empty) {
            super.updateItem(m, empty);
            if (empty || m == null) {
                setGraphic(null);
                setContextMenu(null);
                return;
            }
            setGraphic(build(m, getIndex()));
            setContextMenu(menuFor(m));
            setPrefWidth(0);                                    // để ListView không sinh thanh cuộn ngang
        }
    }

    private Node build(MsgModel m, int idx) {
        if ("SYSTEM".equals(m.type)) {
            Label l = new Label(m.content);
            l.setStyle("-fx-text-fill:#777;-fx-font-size:12px;-fx-background-color:#f2f2f2;-fx-padding:2 10;-fx-background-radius:10;");
            HBox h = new HBox(l);
            h.setAlignment(Pos.CENTER);
            return h;
        }
        boolean mine = m.senderId == core.myId;
        MsgModel prev = idx > 0 && idx - 1 < conv.messages.size() ? conv.messages.get(idx - 1) : null;
        boolean newRun = prev == null || prev.senderId != m.senderId || "SYSTEM".equals(prev.type)
                || m.createdAt - prev.createdAt > 120_000;                     // gom tin cùng người trong 2 phút

        VBox col = new VBox(2);
        col.setMaxWidth(420);
        if (!mine && conv.isGroup() && newRun) {                               // Sender: tên màu theo user_id
            Label n = new Label(m.senderName);
            n.setStyle("-fx-font-weight:bold;-fx-font-size:12px;-fx-text-fill:" + UiUtil.css(UiUtil.userColor(m.senderId)) + ";");
            col.getChildren().add(n);
        }
        VBox bubble = new VBox(4, body(m));
        bubble.setPadding(new Insets(7, 11, 7, 11));
        bubble.setStyle("-fx-background-radius:16;-fx-background-color:" + (mine ? "#e5efff" : "white") + ";"
                + "-fx-effect:dropshadow(gaussian,rgba(0,0,0,0.10),4,0,0,1);");
        col.getChildren().add(bubble);

        // reactions
        if (!m.reactions.isEmpty()) {
            Map<String, Integer> cnt = new LinkedHashMap<>();
            m.reactions.values().forEach(r -> cnt.merge(r, 1, Integer::sum));
            StringBuilder sb = new StringBuilder();
            cnt.forEach((r, c) -> sb.append(reactionEmoji(r)).append(c > 1 ? c : "").append(' '));
            col.getChildren().add(Emoji.flow(sb.toString().trim(), 12, 300, null));
        }

        // meta: Time + kênh + State
        StringBuilder meta = new StringBuilder(UiUtil.time(m.createdAt));
        if (mine) {
            if (!conv.isGroup() && !m.isMedia()) meta.append(m.viaP2P ? " • P2P" : " • Server");
            State st = core.stateOf(conv, m);
            // Không dùng switch trên enum: javac sinh lớp phụ ChatPane$1, thiếu file này khi build dở => NoClassDefFoundError
            String stText;
            if (st == State.SENDING) stText = "🕓 Đang gửi";
            else if (st == State.SENT) stText = "✓ Đã gửi";
            else if (st == State.DELIVERED) stText = "✓✓ Đã nhận";
            else stText = "✓✓ Đã xem";
            meta.append("  ").append(stText);
        } else if (!conv.isGroup() && !m.isMedia() && m.viaP2P) {
            meta.append(" • P2P");
        }
        Label metaL = new Label(meta.toString());
        metaL.setStyle("-fx-text-fill:#999;-fx-font-size:10px;");
        HBox metaRow = new HBox(8, metaL);
        metaRow.setAlignment(Pos.CENTER_LEFT);
        if (!m.recalled && m.id > 0) {                                       // nút Trả lời / Tải về: hiện khi rê chuột vào tin
            HBox acts = new HBox(6);
            Button replyBtn = iconBtn(Icons.REPLY, "Trả lời");
            replyBtn.setOnAction(e -> startReply(m));
            Button moreBtn = iconBtn(Icons.MORE, "Thêm");
            moreBtn.setOnAction(e -> {                                   // "..." = bảng chức năng giống chuột phải
                ContextMenu cm = menuFor(m);
                if (cm != null) cm.show(moreBtn, Side.BOTTOM, 0, 4);
            });
            acts.getChildren().addAll(replyBtn, moreBtn);
            acts.setOpacity(0);
            col.hoverProperty().addListener((o, a, hov) -> acts.setOpacity(hov ? 1 : 0));
            metaRow.getChildren().add(acts);
        }
        col.getChildren().add(metaRow);

        // "Đã xem bởi ..." ở tin cuối cùng của mình
        if (mine && isLastOwn(m)) {
            var readers = core.readersOf(conv, m);
            if (!readers.isEmpty()) {
                Label r = new Label("Đã xem" + (conv.isGroup() ? " bởi " + String.join(", ", readers) : ""));
                r.setStyle("-fx-text-fill:#0068ff;-fx-font-size:10px;");
                col.getChildren().add(r);
            }
        }

        HBox row = new HBox(8);
        if (mine) {
            row.setAlignment(Pos.TOP_RIGHT);
            row.getChildren().add(col);
        } else {
            row.setAlignment(Pos.TOP_LEFT);
            Node av = newRun ? UiUtil.avatar(m.senderName, m.senderId, 16) : new Region();
            if (!newRun) ((Region) av).setMinWidth(32);
            row.getChildren().addAll(av, col);
        }
        return row;
    }

    private boolean isLastOwn(MsgModel m) {
        for (int i = conv.messages.size() - 1; i >= 0; i--) {
            MsgModel x = conv.messages.get(i);
            if (x.senderId == core.myId && x.id > 0) return x == m;
        }
        return false;
    }

    private static String reactionEmoji(String r) {
        return switch (r) {
            case "LIKE" -> "👍";
            case "HEART" -> "❤️";
            case "HAHA" -> "😆";
            case "SAD" -> "😢";
            case "ANGRY" -> "😡";
            default -> r;
        };
    }

    // ------------------------------------------------------------------ nội dung từng loại
    private Node body(MsgModel m) {
        if (m.recalled) {
            Label l = new Label("Tin nhắn đã bị thu hồi");
            l.setStyle("-fx-text-fill:#999;-fx-font-style:italic;");
            return l;
        }
        VBox box = new VBox(4);
        if (m.replyTo > 0) box.getChildren().add(quoteNode(m));
        switch (m.type) {
            case "IMAGE" -> box.getChildren().add(imageNode(m));
            case "VIDEO" -> box.getChildren().add(videoNode(m));
            case "SOUND" -> box.getChildren().add(soundNode(m));
            case "FILE" -> box.getChildren().add(fileNode(m));
            default -> {
                box.getChildren().add(Emoji.flow(m.content, 14, 390, null));    // emoji hiển thị MÀU
            }
        }
        if (m.progress >= 0) {                                   // đang upload / download
            ProgressBar pb = new ProgressBar(m.progress);
            pb.setPrefWidth(200);
            HBox h = new HBox(6, pb, new Label((int) (m.progress * 100) + "%"));
            h.setAlignment(Pos.CENTER_LEFT);
            if (m.senderId == core.myId && m.id <= 0) {
                Button cancel = new Button("Hủy");
                cancel.setOnAction(e -> {
                    if (Confirm.ask(getScene().getWindow(), "Hủy gửi tệp", "Bạn muốn hủy việc gửi tệp này?", "Hủy gửi")) core.cancelUpload(m);
                });
                h.getChildren().add(cancel);
            }
            box.getChildren().add(h);
        }
        if (m.failed) {
            Label f = new Label("⚠ Gửi thất bại");
            f.setStyle("-fx-text-fill:#d33;");
            box.getChildren().add(f);
        }
        return box;
    }

    /**
     * Image: hiện NGAY trong khung chat (không cần bấm tải): ảnh mình gửi dùng file gốc, ảnh nhận về tự tải
     * thumbnail (300x300 ~20KB) qua Kênh 2; nếu Server không có thumbnail thì tự tải ảnh gốc để xem trước.
     * Bấm vào ảnh để phóng to (tải bản gốc).
     */
    private Node imageNode(MsgModel m) {
        ImageView iv = new ImageView();
        iv.setPreserveRatio(true);
        iv.setFitWidth(220);
        iv.setFitHeight(260);
        iv.setSmooth(true);
        Label ph = new Label("Đang tải ảnh...");
        ph.setStyle("-fx-text-fill:#777;");
        StackPane sp = new StackPane(ph, iv);
        sp.setMinSize(120, 80);
        sp.setStyle("-fx-cursor:hand;");
        if (m.localFile != null && m.localFile.exists()) {
            iv.setImage(new Image(m.localFile.toURI().toString(), 440, 520, true, true, false));
            ph.setVisible(false);
        } else {
            final boolean[] sync = {true};
            core.fetch(m, m.hasThumb(), f -> {
                if (f != null) {
                    Image im = new Image(f.toURI().toString(), 440, 520, true, true, false);
                    if (im.isError()) { ph.setText("🖼 " + m.fileName() + " (không xem được)"); return; }
                    iv.setImage(im);
                    ph.setVisible(false);
                    if (!sync[0]) relayout(m);                  // ảnh về sau khi ô đã vẽ: tính lại chiều cao ô
                } else {
                    ph.setText("Không tải được ảnh");
                }
            });
            sync[0] = false;
        }
        sp.setOnMouseClicked(e -> core.fetch(m, false, f -> { if (f != null) openImageViewer(m, f); }));
        return sp;
    }

    /** Vẽ lại danh sách sau khi nội dung 1 ô đổi kích thước (ảnh/ảnh bìa video vừa tải xong). */
    private void relayout(MsgModel m) {
        Platform.runLater(() -> {
            list.refresh();
            int n = conv.messages.size();
            if (n > 0 && conv.messages.get(n - 1) == m) list.scrollTo(n - 1);
        });
    }

    /** Video không phát được bằng JavaFX (codec/profile lạ): nhớ lại để không thử lại và hiện nhãn ngay trên ảnh bìa. */
    private static final java.util.Set<String> UNPLAYABLE = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static String videoKey(MsgModel m) {
        return (m.localFile != null && m.localFile.exists()) ? m.localFile.getAbsolutePath() : "msg_" + m.id;
    }

    /**
     * Video: ảnh bìa (khung hình đầu, có Cache). CHỈ nút ▶ ở giữa mới bấm được (vùng còn lại của ảnh bìa không phản hồi).
     * Bấm ▶ => tải về nếu cần => kiểm tra ngầm có phát được không => mới mở cửa sổ phát.
     * Không phát được thì KHÔNG mở cửa sổ nào, không thông báo; ảnh bìa chuyển sang nhãn "không hỗ trợ".
     */
    private Node videoNode(MsgModel m) {
        ImageView thumbView = new ImageView();
        thumbView.setPreserveRatio(true);
        thumbView.setFitWidth(260);
        thumbView.setFitHeight(146);
        thumbView.setMouseTransparent(true);

        Region playIcon = Icons.node(Icons.PLAY, "white", 22);
        StackPane playBtn = new StackPane(playIcon);
        playBtn.setPrefSize(52, 52);
        playBtn.setMaxSize(52, 52);
        playBtn.setStyle("-fx-background-color:rgba(0,0,0,0.55);-fx-background-radius:26;-fx-cursor:hand;");
        playBtn.setOnMouseEntered(e -> playBtn.setStyle("-fx-background-color:rgba(0,104,255,0.85);-fx-background-radius:26;-fx-cursor:hand;"));
        playBtn.setOnMouseExited(e -> playBtn.setStyle("-fx-background-color:rgba(0,0,0,0.55);-fx-background-radius:26;-fx-cursor:hand;"));

        Label bad = new Label("Định dạng video này không phát được trong ứng dụng.\nHãy dùng nút ⋯ để tải về.");
        bad.setWrapText(true);
        bad.setMaxWidth(230);
        bad.setStyle("-fx-text-fill:white;-fx-font-size:11px;-fx-text-alignment:center;-fx-background-color:rgba(0,0,0,0.6);-fx-padding:6 10;-fx-background-radius:8;");
        bad.setMouseTransparent(true);
        bad.setVisible(false);

        Label name = new Label(m.fileName() + "  •  " + UiUtil.size(m.fileSize()));
        name.setStyle("-fx-text-fill:white;-fx-font-size:11px;-fx-background-color:rgba(0,0,0,0.55);-fx-padding:2 8;-fx-background-radius:8;");
        name.setMaxWidth(240);
        name.setMouseTransparent(true);
        StackPane.setAlignment(name, Pos.BOTTOM_LEFT);
        StackPane.setMargin(name, new Insets(0, 0, 8, 8));

        StackPane cover = new StackPane(thumbView, playBtn, bad, name);
        cover.setPrefSize(260, 146);
        cover.setMinSize(260, 146);
        cover.setMaxSize(260, 146);
        cover.setStyle("-fx-background-color:#1f1f1f;-fx-background-radius:12;");
        Rectangle round = new Rectangle(260, 146);
        round.setArcWidth(24);
        round.setArcHeight(24);
        cover.setClip(round);

        Runnable markBad = () -> { playBtn.setVisible(false); bad.setVisible(true); };
        if (UNPLAYABLE.contains(videoKey(m))) markBad.run();

        loadVideoThumb(m, thumbView);

        final boolean[] busy = {false};
        playBtn.setOnMouseClicked(e -> {
            e.consume();
            if (busy[0]) return;
            if (activeVideoStage != null && activeVideoStage.isShowing()) { activeVideoStage.toFront(); return; }
            busy[0] = true;
            core.fetch(m, false, f -> {
                if (f == null) { busy[0] = false; return; }
                String key = videoKey(m);
                if (thumbView.getImage() == null) grabFirstFrameJavaFX(key, f, thumbView);
                probeThenPlay(m, f, key, () -> { busy[0] = false; markBad.run(); }, () -> busy[0] = false);
            });
        });
        return cover;
    }

    /** Mở thử file bằng MediaPlayer ẩn; chỉ khi sẵn sàng mới mở cửa sổ phát (lỗi codec => im lặng, không mở gì). */
    private void probeThenPlay(MsgModel m, File f, String key, Runnable onBad, Runnable onOpened) {
        MediaPlayer mp;
        final boolean[] done = {false};
        try {
            Media media = new Media(f.toURI().toString());
            mp = new MediaPlayer(media);
            Runnable bad = () -> Platform.runLater(() -> {
                if (done[0]) return;
                done[0] = true;
                UNPLAYABLE.add(key);
                System.err.println("[video] không phát được " + f.getName());
                onBad.run();
            });
            media.setOnError(bad);
            mp.setOnError(bad);
            final MediaPlayer player = mp;
            mp.setOnReady(() -> {
                if (done[0]) return;
                done[0] = true;
                openVideoWindow(m, player);
                onOpened.run();
            });
        } catch (Exception ex) {
            UNPLAYABLE.add(key);
            onBad.run();
        }
    }

    /** Cửa sổ phát video (đã chắc chắn phát được): co giãn theo cửa sổ, toàn màn hình, tua, âm lượng, tải về. */
    private void openVideoWindow(MsgModel m, MediaPlayer mp) {
        MediaView mv = new MediaView(mp);
        mv.setPreserveRatio(true);

        Button btnPlay = new Button();
        btnPlay.getStyleClass().add("icon-btn-dark");
        btnPlay.setGraphic(Icons.node(Icons.PAUSE, "white", 16));
        Slider slider = new Slider(0, 100, 0);
        HBox.setHgrow(slider, Priority.ALWAYS);
        Label timeLbl = new Label("0:00 / 0:00");
        timeLbl.setStyle("-fx-text-fill:white;-fx-font-size:12px;");
        Slider vol = new Slider(0, 1, 0.8);
        vol.setPrefWidth(80);
        mp.volumeProperty().bind(vol.valueProperty());

        btnPlay.setOnAction(ev -> {
            if (mp.getStatus() == MediaPlayer.Status.PLAYING) {
                mp.pause();
                btnPlay.setGraphic(Icons.node(Icons.PLAY, "white", 16));
            } else {
                mp.play();
                btnPlay.setGraphic(Icons.node(Icons.PAUSE, "white", 16));
            }
        });
        mp.currentTimeProperty().addListener((obs, oldTime, newTime) -> {
            if (!slider.isValueChanging() && mp.getTotalDuration() != null && mp.getTotalDuration().toSeconds() > 0) {
                slider.setValue(newTime.toSeconds() / mp.getTotalDuration().toSeconds() * 100.0);
                timeLbl.setText(UiUtil.duration((int) newTime.toSeconds()) + " / " + UiUtil.duration((int) mp.getTotalDuration().toSeconds()));
            }
        });
        slider.setOnMouseReleased(ev -> {
            if (mp.getTotalDuration() != null) mp.seek(mp.getTotalDuration().multiply(slider.getValue() / 100.0));
        });
        mp.setOnEndOfMedia(() -> {
            mp.seek(Duration.ZERO);
            mp.pause();
            btnPlay.setGraphic(Icons.node(Icons.PLAY, "white", 16));
        });

        Button btnFull = new Button("⛶ Toàn màn hình");
        btnFull.getStyleClass().add("dark-btn");
        Button btnSave = new Button("Tải về");
        btnSave.getStyleClass().add("dark-btn");
        btnSave.setGraphic(Icons.node(Icons.DOWNLOAD, "white", 14));
        btnSave.setOnAction(ev -> saveAs(m));
        HBox controls = new HBox(10, btnPlay, slider, timeLbl, Icons.node(Icons.VOLUME, "white", 16), vol, btnFull, btnSave);
        controls.setAlignment(Pos.CENTER);
        controls.setPadding(new Insets(8, 12, 8, 12));
        controls.setStyle("-fx-background-color:#181818;");

        BorderPane root = new BorderPane();
        StackPane holder = new StackPane(mv);                    // video co giãn theo cửa sổ
        holder.setMinSize(0, 0);
        mv.fitWidthProperty().bind(holder.widthProperty());
        mv.fitHeightProperty().bind(holder.heightProperty());
        root.setCenter(holder);
        root.setBottom(controls);
        root.setStyle("-fx-background-color:black;");

        Stage st = new Stage();
        activeVideoStage = st;
        st.setTitle(m.fileName());
        Scene vs = new Scene(root, 900, 580);
        vs.setOnKeyPressed(ke -> { if (ke.getCode() == KeyCode.ESCAPE && !st.isFullScreen()) st.close(); });
        btnFull.setOnAction(ev -> st.setFullScreen(!st.isFullScreen()));
        holder.setOnMouseClicked(ev -> { if (ev.getClickCount() == 2) st.setFullScreen(!st.isFullScreen()); });
        mp.setOnError(st::close);                                // lỗi giữa chừng: đóng im lặng
        st.setScene(vs);
        st.setOnHidden(ev -> {
            mp.dispose();
            if (activeVideoStage == st) activeVideoStage = null;
        });
        st.show();
        mp.play();
    }

    // ------------------------------------------------------------------ Trả lời / Tải về
    private Button iconBtn(String path, String tip) {
        Button b = new Button();
        b.getStyleClass().add("icon-btn");
        b.setGraphic(Icons.node(path, "#4a5560", 13));
        b.setTooltip(new javafx.scene.control.Tooltip(tip));
        return b;
    }

    private void startReply(MsgModel m) {
        if (m.id <= 0) { main.toast("Tin nhắn chưa gửi xong, chưa thể trả lời"); return; }
        replying = m;
        replyLbl.setGraphic(null);
        replyLbl.setText("Trả lời " + (m.senderId == core.myId ? "chính mình" : m.senderName) + ": " + shorten(m.preview(), 60));
        replyBar.setVisible(true);
        replyBar.setManaged(true);
        input.requestFocus();
    }

    private void clearReply() {
        replying = null;
        replyBar.setVisible(false);
        replyBar.setManaged(false);
    }

    private static String shorten(String s, int n) {
        if (s == null) return "";
        s = s.replace('\n', ' ');
        return s.length() > n ? s.substring(0, n) + "..." : s;
    }

    /** Khối trích dẫn tin gốc phía trên nội dung tin trả lời; bấm vào để cuộn tới tin gốc. */
    private Node quoteNode(MsgModel m) {
        MsgModel orig = null;
        int at = -1;
        for (int i = 0; i < conv.messages.size(); i++) {
            if (conv.messages.get(i).id == m.replyTo) { orig = conv.messages.get(i); at = i; break; }
        }
        VBox q = new VBox(1);
        q.setStyle("-fx-border-color:#0068ff;-fx-border-width:0 0 0 3;-fx-padding:2 8;-fx-background-color:rgba(0,0,0,0.06);-fx-background-radius:4;");
        Label who = new Label(orig == null ? "Tin nhắn gốc" : (orig.senderId == core.myId ? "Bạn" : orig.senderName));
        who.setStyle("-fx-font-weight:bold;-fx-font-size:11px;-fx-text-fill:#0068ff;");
        q.getChildren().add(who);
        q.getChildren().add(Emoji.flow(orig == null ? "(chưa tải / đã xóa)" : shorten(orig.preview(), 80), 12, 340, "-fx-fill:#555;"));
        if (orig != null) {
            final int idx = at;
            q.setStyle(q.getStyle() + "-fx-cursor:hand;");
            q.setOnMouseClicked(e -> list.scrollTo(Math.max(0, idx - 1)));
        }
        return q;
    }

    /** Tải về: mở hộp thoại Lưu (File Explorer) để người dùng chọn vị trí và tên file. */
    private void saveAs(MsgModel m) {
        core.fetch(m, false, f -> {
            if (f == null) { main.toast("Không tải được tệp"); return; }
            FileChooser fc = new FileChooser();
            fc.setTitle("Lưu tệp về máy");
            fc.setInitialFileName(m.fileName());
            File dir = new File(core.cfg.get("download.dir", "downloads"));
            dir.mkdirs();
            if (dir.isDirectory()) fc.setInitialDirectory(dir.getAbsoluteFile());
            File dest = fc.showSaveDialog(getScene().getWindow());
            if (dest == null) return;                                   // người dùng hủy
            try {
                if (!f.getAbsoluteFile().equals(dest.getAbsoluteFile())) Files.copy(f.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
                main.toast("Đã lưu: " + dest.getAbsolutePath());
            } catch (IOException ex) {
                main.toast("Lỗi lưu file: " + ex.getMessage());
            }
        });
    }

    // ------------------------------------------------------------------ Trình xem ảnh (phóng to)
    /** Cửa sổ xem ảnh co giãn theo cửa sổ (phóng to/thu nhỏ/toàn màn hình); lăn chuột để zoom, kéo để di chuyển, bấm đúp để về 100%. */
    private void openImageViewer(MsgModel m, File f) {
        Image img = new Image(f.toURI().toString());
        if (img.isError()) { main.toast("Không mở được ảnh"); return; }
        ImageView iv = new ImageView(img);
        iv.setPreserveRatio(true);
        iv.setSmooth(true);
        StackPane holder = new StackPane(iv);
        holder.setMinSize(0, 0);
        holder.setStyle("-fx-background-color:#f4f4f4;");
        iv.fitWidthProperty().bind(holder.widthProperty());
        iv.fitHeightProperty().bind(holder.heightProperty());
        Rectangle clip = new Rectangle();
        clip.widthProperty().bind(holder.widthProperty());
        clip.heightProperty().bind(holder.heightProperty());
        holder.setClip(clip);

        Label zoomLbl = new Label("100%");
        zoomLbl.setStyle("-fx-text-fill:white;-fx-min-width:50;-fx-alignment:center;");
        final double[] z = {1};
        Runnable apply = () -> {
            iv.setScaleX(z[0]);
            iv.setScaleY(z[0]);
            if (z[0] <= 1.0001) { iv.setTranslateX(0); iv.setTranslateY(0); }
            zoomLbl.setText((int) Math.round(z[0] * 100) + "%");
        };
        java.util.function.DoubleConsumer zoomBy = k -> { z[0] = Math.max(0.25, Math.min(10, z[0] * k)); apply.run(); };
        holder.setOnScroll(e -> zoomBy.accept(e.getDeltaY() > 0 ? 1.15 : 1 / 1.15));
        final double[] drag = new double[2];
        holder.setOnMousePressed(e -> { drag[0] = e.getSceneX() - iv.getTranslateX(); drag[1] = e.getSceneY() - iv.getTranslateY(); });
        holder.setOnMouseDragged(e -> {
            if (e.getButton() != MouseButton.PRIMARY || z[0] <= 1.0001) return;
            iv.setTranslateX(e.getSceneX() - drag[0]);
            iv.setTranslateY(e.getSceneY() - drag[1]);
        });
        holder.setOnMouseClicked(e -> { if (e.getClickCount() == 2) { z[0] = 1; apply.run(); } });

        Button minus = new Button("−"), plus = new Button("+"), reset = new Button("100%"), full = new Button("⛶ Toàn màn hình"),
                save = new Button("Tải về");
        save.setGraphic(Icons.node(Icons.DOWNLOAD, "white", 14));
        for (Button b : new Button[]{minus, plus, reset, full, save}) b.getStyleClass().add("dark-btn");
        minus.setOnAction(e -> zoomBy.accept(1 / 1.25));
        plus.setOnAction(e -> zoomBy.accept(1.25));
        reset.setOnAction(e -> { z[0] = 1; apply.run(); });
        save.setOnAction(e -> saveAs(m));
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox bar = new HBox(8, minus, zoomLbl, plus, reset, gap, full, save);
        bar.setAlignment(Pos.CENTER);
        bar.setPadding(new Insets(8, 12, 8, 12));
        bar.setStyle("-fx-background-color:#181818;");

        BorderPane root = new BorderPane(holder);
        root.setBottom(bar);
        var vb = Screen.getPrimary().getVisualBounds();
        double w = Math.max(640, Math.min(img.getWidth() + 40, vb.getWidth() * 0.9));
        double h = Math.max(480, Math.min(img.getHeight() + 100, vb.getHeight() * 0.9));
        Stage st = new Stage();
        st.setTitle(m.fileName());
        Scene sc = new Scene(root, w, h);
        sc.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ESCAPE && !st.isFullScreen()) st.close(); });
        full.setOnAction(e -> st.setFullScreen(!st.isFullScreen()));
        st.setScene(sc);
        st.show();
    }

    /** Lấy ảnh bìa từ Cache trước; nếu chưa có mới giải mã 1 lần duy nhất và lưu vào Cache. */
    private void loadVideoThumb(MsgModel m, ImageView thumbView) {
        String key = (m.localFile != null && m.localFile.exists())
                ? m.localFile.getAbsolutePath()
                : "msg_" + m.id;

        Image cached = VIDEO_THUMBS.get(key);
        if (cached != null) {
            thumbView.setImage(cached);
            return;
        }

        if (m.localFile != null && m.localFile.exists()) {
            grabFirstFrameJavaFX(key, m.localFile, thumbView);
        } else if (m.hasThumb()) {
            core.fetch(m, true, f -> {
                if (f != null) {
                    Image img = new Image(f.toURI().toString());
                    VIDEO_THUMBS.put(key, img);
                    thumbView.setImage(img);
                }
            });
        } else if (m.id > 0 && m.fileSize() <= (30L << 20)) {      // video nhỏ mới tự tải để lấy khung hình bìa
            core.fetch(m, false, f -> {
                if (f != null) grabFirstFrameJavaFX(key, f, thumbView);
            });
        }
    }

    /** Chờ MediaPlayer thực sự chạy qua mốc 120ms (GPU đã vẽ xong frame) mới chụp snapshot và lưu Cache. */
    private void grabFirstFrameJavaFX(String cacheKey, File videoFile, ImageView target) {
        Image existing = VIDEO_THUMBS.get(cacheKey);
        if (existing != null) {
            target.setImage(existing);
            return;
        }
        try {
            MediaPlayer tmpPlayer = new MediaPlayer(new Media(videoFile.toURI().toString()));
            MediaView tmpView = new MediaView(tmpPlayer);
            tmpView.setFitWidth(240);
            tmpView.setPreserveRatio(true);
            tmpPlayer.setMute(true);

            final boolean[] captured = {false};
            tmpPlayer.currentTimeProperty().addListener((obs, oldT, newT) -> {
                if (!captured[0] && newT.toMillis() >= 120) {
                    captured[0] = true;
                    WritableImage snap = tmpView.snapshot(new SnapshotParameters(), null);
                    if (snap != null && snap.getWidth() > 0) {
                        VIDEO_THUMBS.put(cacheKey, snap);
                        target.setImage(snap);
                    }
                    tmpPlayer.stop();
                    tmpPlayer.dispose();
                }
            });

            tmpPlayer.setOnReady(tmpPlayer::play);
            tmpPlayer.setOnError(tmpPlayer::dispose);
        } catch (Exception ignored) { }
    }

    /** Sound: nút ▶/⏸ + thanh kéo tua tiến trình trực tiếp trên bong bóng chat + thời lượng. */
    private Node soundNode(MsgModel m) {
        Button play = new Button("▶");
        Slider slider = new Slider(0, 100, 0);
        slider.setPrefWidth(130);
        Label dur = new Label(UiUtil.duration(m.durationSec()));
        dur.setStyle("-fx-font-size:12px;");

        final MediaPlayer[] holder = new MediaPlayer[1];

        play.setOnAction(e -> {
            if (holder[0] != null) {
                if (holder[0].getStatus() == MediaPlayer.Status.PLAYING) {
                    holder[0].pause();
                    play.setText("▶");
                } else {
                    holder[0].play();
                    play.setText("⏸");
                }
                return;
            }
            core.fetch(m, false, f -> {
                if (f == null) return;
                MediaPlayer mp = new MediaPlayer(new Media(f.toURI().toString()));
                holder[0] = mp;

                mp.currentTimeProperty().addListener((obs, oldT, newT) -> {
                    if (!slider.isValueChanging() && mp.getTotalDuration() != null && mp.getTotalDuration().toSeconds() > 0) {
                        slider.setValue(newT.toSeconds() / mp.getTotalDuration().toSeconds() * 100.0);
                        dur.setText(UiUtil.duration((int) newT.toSeconds()) + " / " + UiUtil.duration(m.durationSec()));
                    }
                });

                slider.setOnMouseReleased(ev -> {
                    if (mp.getTotalDuration() != null) {
                        mp.seek(mp.getTotalDuration().multiply(slider.getValue() / 100.0));
                    }
                });

                mp.setOnEndOfMedia(() -> {
                    mp.seek(Duration.ZERO);
                    mp.pause();
                    play.setText("▶");
                    slider.setValue(0);
                    dur.setText(UiUtil.duration(m.durationSec()));
                });

                play.setText("⏸");
                mp.play();
            });
        });

        HBox h = new HBox(8, play, slider, dur);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    private Node fileNode(MsgModel m) {
        Label l = new Label("📎 " + m.fileName() + "  (" + UiUtil.size(m.fileSize()) + ")");
        Button dl = new Button("Tải về");
        dl.setOnAction(e -> saveAs(m));
        HBox h = new HBox(8, l, dl);
        h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    // ------------------------------------------------------------------ menu chuột phải
    private ContextMenu menuFor(MsgModel m) {
        ContextMenu cm = new ContextMenu();
        if (m.content != null && !m.recalled && "TEXT".equals(m.type)) {
            MenuItem copy = item("Sao chép", Icons.COPY, false);
            copy.setOnAction(e -> {
                ClipboardContent cc = new ClipboardContent();
                cc.putString(m.content);
                Clipboard.getSystemClipboard().setContent(cc);
            });
            cm.getItems().add(copy);
        }
        if (m.id > 0 && !m.recalled) {
            MenuItem rep = item("Trả lời", Icons.REPLY, false);
            rep.setOnAction(e -> startReply(m));
            cm.getItems().add(rep);
            if (m.isMedia()) {
                MenuItem sv = item("Tải về...", Icons.DOWNLOAD, false);
                sv.setOnAction(e -> saveAs(m));
                cm.getItems().add(sv);
            }
            Menu react = new Menu("Thả cảm xúc");
            react.setGraphic(Icons.node(Icons.EMOJI, "#4a5560", 15));
            for (String r : new String[]{"LIKE", "HEART", "HAHA", "SAD", "ANGRY"}) {
                MenuItem it = new MenuItem(r);
                it.setGraphic(Emoji.icon(reactionEmoji(r), 16));
                it.setOnAction(e -> core.react(m, r));
                react.getItems().add(it);
            }
            MenuItem none = item("Gỡ cảm xúc", Icons.UNDO, true);
            none.setOnAction(e -> {
                if (Confirm.ask(getScene().getWindow(), "Gỡ cảm xúc", "Bạn muốn gỡ cảm xúc đã thả vào tin nhắn này?", "Gỡ")) core.react(m, null);
            });
            react.getItems().add(none);
            cm.getItems().add(react);
        }
        if ((m.senderId == core.myId && m.id > 0 && !m.recalled) || m.id > 0) cm.getItems().add(new javafx.scene.control.SeparatorMenuItem());
        if (m.senderId == core.myId && m.id > 0 && !m.recalled) {
            MenuItem recall = item("Thu hồi (với mọi người)", Icons.UNDO, true);
            recall.setOnAction(e -> {
                if (Confirm.ask(getScene().getWindow(), "Thu hồi tin nhắn", "Tin nhắn sẽ bị thu hồi với MỌI NGƯỜI trong cuộc trò chuyện và không thể khôi phục. Bạn có chắc chắn?", "Thu hồi"))
                    core.recall(m);
            });
            cm.getItems().add(recall);
        }
        if (m.id > 0) {
            MenuItem del = item("Xóa ở phía tôi", Icons.DELETE, true);
            del.setOnAction(e -> {
                if (Confirm.ask(getScene().getWindow(), "Xóa tin nhắn", "Tin nhắn sẽ bị xóa ở phía bạn (người khác vẫn thấy). Bạn có chắc chắn?", "Xóa"))
                    core.deleteForMe(m);
            });
            cm.getItems().add(del);
        }
        return cm.getItems().isEmpty() ? null : cm;
    }

    private static MenuItem item(String text, String icon, boolean danger) {
        MenuItem it = new MenuItem(text);
        it.setGraphic(Icons.node(icon, danger ? "#d13438" : "#4a5560", 15));
        if (danger) it.getStyleClass().add("danger-item");
        return it;
    }
}
