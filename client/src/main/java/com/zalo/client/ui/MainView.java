package com.zalo.client.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.zalo.client.core.ClientCore;
import com.zalo.client.core.ConvModel;
import com.zalo.client.core.MsgModel;
import com.zalo.client.net.NetworkService;
import com.zalo.common.Packet;
import com.zalo.common.Protocol;
import javafx.animation.PauseTransition;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.awt.Desktop;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class MainView extends BorderPane {
    private final ClientCore core;
    private final ListView<ConvModel> list = new ListView<>();
    private final ObservableList<ConvModel> items = FXCollections.observableArrayList();
    private final FilteredList<ConvModel> filtered = new FilteredList<>(items, c -> true);
    private final StackPane center = new StackPane();
    private final Map<Integer, ChatPane> panes = new LinkedHashMap<>();
    private final Label conn = new Label();
    private final Label toast = new Label();
    private final TextField search = new TextField();
    private final VBox onlineContent = new VBox(8);
    private final VBox infoContent = new VBox(12);
    private final Label onlineHeading = new Label("Đang hoạt động");
    private final Label infoHeading = new Label("Thông tin hội thoại");
    private final VBox sidebar = new VBox();
    private final StackPane navProfileAvatar = new StackPane();
    private final StackPane ownStoryAvatar = new StackPane();
    private final Button allTab = new Button("Tất cả");
    private final Button groupTab = new Button("Nhóm");
    private boolean suppress;
    private boolean friendsLoaded;
    private String activeFilter = "ALL";

    public Consumer<Packet> socialSink;
    public JsonArray friends = new JsonArray();

    public MainView(ClientCore core) {
        this.core = core;
        getStyleClass().add("main-shell");
        setMinSize(1120, 680);

        list.setItems(filtered);
        list.getStyleClass().add("conversation-list");
        list.setCellFactory(v -> new ConvCell());
        list.getSelectionModel().selectedItemProperty().addListener((o, oldValue, selected) -> {
            if (!suppress && selected != null) openConversation(selected.id);
        });

        Node rail = buildNavigationRail();
        buildSidebar();
        Node centerArea = buildCenterArea();
        Node detailArea = buildInfoPanel();

        HBox leftArea = new HBox(rail, sidebar);
        HBox.setHgrow(sidebar, Priority.NEVER);
        setLeft(leftArea);
        setCenter(centerArea);
        setRight(detailArea);

        search.textProperty().addListener((o, oldValue, value) -> applyFilter());
        conn.setText("● Đã kết nối");
        setConnState(NetworkService.State.ONLINE, null);
        refreshList();

        javafx.animation.Timeline tick = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(Duration.seconds(30), e -> {
                    list.refresh();
                    refreshOnlinePeople();
                    updateInfoPanel();
                    for (ChatPane pane : panes.values()) pane.refreshPresence();
                }));
        tick.setCycleCount(javafx.animation.Animation.INDEFINITE);
        tick.play();
    }

    private Node buildNavigationRail() {
        VBox rail = new VBox(10);
        rail.getStyleClass().add("nav-rail");
        rail.setAlignment(Pos.TOP_CENTER);
        rail.setPadding(new Insets(16, 8, 14, 8));
        rail.setPrefWidth(64);
        rail.setMinWidth(64);
        rail.setMaxWidth(64);

        navProfileAvatar.getChildren().setAll(UiUtil.avatar(core.myName, core.myId, 19, AvatarStore.userPath(core.myId)));
        navProfileAvatar.getStyleClass().add("rail-profile");
        navProfileAvatar.setOnMouseClicked(e -> openSettings());

        Button chats = navButton("💬", "Tin nhắn", true, () -> setActiveNav("CHAT"));
        Button contacts = navButton("👥", "Danh bạ", false, () -> Dialogs.contacts(core, this));
        Button groups = navButton("▦", "Tạo nhóm", false, () -> Dialogs.createGroup(core, this));
        Button files = navButton("📁", "Tệp đã gửi", false, () -> toast("Mục tệp sẽ được hoàn thiện sau."));
        Button settings = navButton("⚙", "Cài đặt", false, this::openSettings);

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        rail.getChildren().addAll(navProfileAvatar, new Separator(), chats, contacts, groups, files, spacer, settings);
        return rail;
    }

    private Button navButton(String symbol, String tooltip, boolean active, Runnable action) {
        Button b = new Button();
        Emoji.apply(b, symbol, 21);
        b.getStyleClass().add("rail-button");
        if (active) b.getStyleClass().add("rail-button-active");
        b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
        return b;
    }

    private void openSettings() {
        if (getScene() != null) SettingsDialog.show(getScene().getWindow(), core, this::refreshAvatarViews);
    }

    private void refreshAvatarViews() {
        navProfileAvatar.getChildren().setAll(UiUtil.avatar(core.myName, core.myId, 19, AvatarStore.userPath(core.myId)));
        ownStoryAvatar.getChildren().setAll(UiUtil.avatar(core.myName, core.myId, 23, AvatarStore.userPath(core.myId)));
        Label plus = new Label("+");
        plus.getStyleClass().add("story-add-badge");
        StackPane.setAlignment(plus, Pos.BOTTOM_RIGHT);
        ownStoryAvatar.getChildren().add(plus);
        list.refresh();
        refreshOnlinePeople();
        updateInfoPanel();
        for (ChatPane pane : panes.values()) pane.refreshAvatar();
    }

    private void setActiveNav(String key) {
        toast("Đang ở mục " + ("CHAT".equals(key) ? "Tin nhắn" : key));
    }

    private void buildSidebar() {
        sidebar.getStyleClass().add("side-panel");
        sidebar.setPrefWidth(352);
        sidebar.setMinWidth(320);
        sidebar.setMaxWidth(380);

        Label appTitle = new Label("Zalo");
        appTitle.getStyleClass().add("app-title");
        Label userName = new Label(core.myName);
        userName.getStyleClass().add("side-user-name");
        Region topSpacer = new Region();
        HBox.setHgrow(topSpacer, Priority.ALWAYS);
        Button addFriend = smallIconButton("＋", "Thêm bạn", () -> Dialogs.contacts(core, this));
        Button addGroup = smallIconButton("👥", "Tạo nhóm", () -> Dialogs.createGroup(core, this));
        HBox top = new HBox(8, new VBox(2, appTitle, userName, conn), topSpacer, addFriend, addGroup);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(15, 16, 10, 16));

        search.setPromptText("Tìm kiếm bạn bè, tin nhắn");
        search.getStyleClass().add("side-search");
        HBox searchRow = new HBox(8, new Label("⌕"), search);
        searchRow.getStyleClass().add("search-row");
        searchRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(search, Priority.ALWAYS);
        searchRow.setPadding(new Insets(0, 16, 10, 16));

        VBox stories = buildStoriesPanel();
        VBox online = buildOnlinePanel();

        allTab.getStyleClass().add("filter-tab");
        groupTab.getStyleClass().add("filter-tab");
        allTab.getStyleClass().add("filter-tab-active");
        allTab.setOnAction(e -> {
            activeFilter = "ALL";
            updateTabs();
            applyFilter();
        });
        groupTab.setOnAction(e -> {
            activeFilter = "GROUP";
            updateTabs();
            applyFilter();
        });
        Label listTitle = new Label("Tin nhắn");
        listTitle.getStyleClass().add("section-title");
        Region listSpacer = new Region();
        HBox.setHgrow(listSpacer, Priority.ALWAYS);
        Button more = smallIconButton("···", "Tùy chọn", () -> toast("Tùy chọn danh sách hội thoại"));
        HBox tabs = new HBox(6, allTab, groupTab, listSpacer, listTitle, more);
        tabs.setAlignment(Pos.CENTER_LEFT);
        tabs.setPadding(new Insets(9, 16, 8, 16));

        list.setPlaceholder(new Label("Chưa có hội thoại"));
        VBox.setVgrow(list, Priority.ALWAYS);
        sidebar.getChildren().addAll(top, searchRow, stories, online, new Separator(), tabs, list);
    }

    private VBox buildStoriesPanel() {
        VBox box = new VBox(8);
        box.getStyleClass().add("sidebar-section");
        HBox titleRow = new HBox(6);
        Label title = new Label("Tin");
        title.getStyleClass().add("section-title");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label note = new Label("Stories");
        note.getStyleClass().add("muted-caption");
        titleRow.getChildren().addAll(title, spacer, note);

        HBox storyRow = new HBox(12);
        storyRow.setAlignment(Pos.CENTER_LEFT);
        VBox ownStory = new VBox(5);
        ownStory.setAlignment(Pos.CENTER);
        ownStoryAvatar.getChildren().setAll(UiUtil.avatar(core.myName, core.myId, 23, AvatarStore.userPath(core.myId)));
        ownStoryAvatar.getStyleClass().add("story-ring-own");
        Label plus = new Label("+");
        plus.getStyleClass().add("story-add-badge");
        StackPane.setAlignment(plus, Pos.BOTTOM_RIGHT);
        ownStoryAvatar.getChildren().add(plus);
        Label ownLabel = new Label("Tin của bạn");
        ownLabel.getStyleClass().add("story-name");
        ownStory.getChildren().addAll(ownStoryAvatar, ownLabel);
        ownStory.setOnMouseClicked(e -> toast("Đăng tin sẽ được kết nối sau khi nhóm bổ sung Stories API."));
        ownStory.setCursor(javafx.scene.Cursor.HAND);

        VBox emptyStory = new VBox(5);
        emptyStory.setAlignment(Pos.CENTER);
        StackPane emptyAvatar = new StackPane();
        Circle ring = new Circle(23, Color.web("#f3f5f8"));
        ring.setStroke(Color.web("#d9dee7"));
        ring.setStrokeWidth(1.5);
        Label dots = new Label("···");
        dots.getStyleClass().add("story-empty-icon");
        emptyAvatar.getChildren().addAll(ring, dots);
        Label emptyLabel = new Label("Tin bạn bè");
        emptyLabel.getStyleClass().add("story-name");
        emptyStory.getChildren().addAll(emptyAvatar, emptyLabel);
        emptyStory.setOnMouseClicked(e -> toast("Chức năng xem Tin chưa có dữ liệu từ Server."));
        emptyStory.setCursor(javafx.scene.Cursor.HAND);

        
        storyRow.getChildren().addAll(ownStory, emptyStory);
        box.getChildren().addAll(titleRow, storyRow);
        box.setPadding(new Insets(5, 16, 10, 16));
        return box;
    }

    private VBox buildOnlinePanel() {
        VBox box = new VBox(8);
        box.getStyleClass().add("sidebar-section");
        HBox heading = new HBox(6, onlineHeading);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label messengerHint = new Label("Bạn bè");
        messengerHint.getStyleClass().add("muted-caption");
        heading.getChildren().addAll(spacer, messengerHint);
        onlineContent.setAlignment(Pos.CENTER_LEFT);
        ScrollPane scroll = new ScrollPane(onlineContent);
        scroll.setFitToHeight(true);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("online-scroll");
        scroll.setPrefHeight(88);
        scroll.setMinHeight(88);
        scroll.setMaxHeight(88);
        box.getChildren().addAll(heading, scroll);
        box.setPadding(new Insets(4, 16, 8, 16));
        refreshOnlinePeople();
        return box;
    }

    private Node buildCenterArea() {
        Label hint = new Label("Chọn một hội thoại để bắt đầu trò chuyện");
        hint.getStyleClass().add("empty-chat-hint");
        center.getChildren().setAll(hint);

        toast.getStyleClass().add("toast-message");
        toast.setVisible(false);
        StackPane centerWrap = new StackPane(center, toast);
        StackPane.setAlignment(toast, Pos.TOP_CENTER);
        StackPane.setMargin(toast, new Insets(12));
        centerWrap.getStyleClass().add("chat-area");
        return centerWrap;
    }

    private Node buildInfoPanel() {
        VBox panel = new VBox();
        panel.getStyleClass().add("info-panel");
        panel.setPrefWidth(278);
        panel.setMinWidth(248);
        panel.setMaxWidth(310);

        HBox header = new HBox(infoHeading);
        header.getStyleClass().add("info-panel-header");
        header.setAlignment(Pos.CENTER);
        header.setPadding(new Insets(18, 12, 18, 12));

        infoContent.setPadding(new Insets(16));
        ScrollPane scroll = new ScrollPane(infoContent);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("info-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        panel.getChildren().addAll(header, new Separator(), scroll);
        updateInfoPanel();
        return panel;
    }

    private Button smallIconButton(String symbol, String tooltip, Runnable action) {
        Button b = new Button(symbol);
        b.getStyleClass().add("small-action-button");
        b.setTooltip(new Tooltip(tooltip));
        b.setOnAction(e -> action.run());
        return b;
    }

    public void refreshList() {
        List<ConvModel> sorted = new ArrayList<>(core.convs.values());
        sorted.sort(Comparator.comparingLong((ConvModel c) -> c.updatedAt).reversed());
        suppress = true;
        items.setAll(sorted);
        ConvModel cur = core.convs.get(core.currentConv);
        if (cur != null) list.getSelectionModel().select(cur);
        suppress = false;
        list.refresh();
        refreshOnlinePeople();
        updateInfoPanel();
    }

    private void applyFilter() {
        String query = search.getText() == null ? "" : search.getText().trim().toLowerCase();
        filtered.setPredicate(c -> {
            if ("GROUP".equals(activeFilter) && !c.isGroup()) return false;
            if (query.isEmpty()) return true;
            String name = c.title(core.myId).toLowerCase();
            String preview = c.preview == null ? "" : c.preview.toLowerCase();
            return name.contains(query) || preview.contains(query);
        });
    }

    private void updateTabs() {
        allTab.getStyleClass().remove("filter-tab-active");
        groupTab.getStyleClass().remove("filter-tab-active");
        if ("GROUP".equals(activeFilter)) groupTab.getStyleClass().add("filter-tab-active");
        else allTab.getStyleClass().add("filter-tab-active");
    }

    public void openConversation(int convId) {
        core.openConversation(convId);
        ConvModel c = core.convs.get(convId);
        if (c == null) return;
        ChatPane pane = panes.computeIfAbsent(convId, id -> new ChatPane(core, c, this));
        center.getChildren().setAll(pane);
        pane.onOpened();
        suppress = true;
        list.getSelectionModel().select(c);
        suppress = false;
        updateInfoPanel();
    }

    public void convChanged(int convId) {
        ChatPane p = panes.get(convId);
        if (p != null) p.onChanged();
        list.refresh();
        refreshOnlinePeople();
        if (convId == core.currentConv) updateInfoPanel();
    }

    public void setConnState(NetworkService.State s, String detail) {
        switch (s) {
            case ONLINE -> {
                conn.setText("● Đã kết nối");
                conn.setStyle("-fx-text-fill:#16864a;");
            }
            case RECONNECTING, CONNECTING -> {
                conn.setText("○ Đang kết nối lại...");
                conn.setStyle("-fx-text-fill:#d97706;");
            }
            default -> {
                conn.setText("○ Mất kết nối");
                conn.setStyle("-fx-text-fill:#d33;");
            }
        }
    }

    public void toast(String msg) {
        toast.setText(msg);
        toast.setVisible(true);
        PauseTransition t = new PauseTransition(Duration.seconds(3));
        t.setOnFinished(e -> toast.setVisible(false));
        t.play();
    }

    public void onSocial(Packet p) {
        switch (p.type()) {
            case Protocol.FRIEND_LIST_RESULT -> {
                friends = p.array("friends") == null ? new JsonArray() : p.array("friends");
                friendsLoaded = true;
                refreshOnlinePeople();
            }
            case Protocol.FRIEND_REQUEST_IN -> {
                JsonObject from = p.object("from");
                toast((from == null ? "Một người dùng" : from.get("displayName").getAsString()) + " gửi lời mời kết bạn");
                core.friendList();
            }
            case Protocol.FRIEND_ACCEPTED -> {
                JsonObject user = p.object("user");
                toast((user == null ? "Người dùng" : user.get("displayName").getAsString()) + " đã là bạn bè");
                core.friendList();
            }
            default -> { }
        }
        if (socialSink != null) socialSink.accept(p);
    }

    public void updatePresence(int userId, boolean online, long lastSeen) {
        for (JsonElement e : friends) {
            if (!e.isJsonObject()) continue;
            JsonObject user = e.getAsJsonObject();
            if (user.has("userId") && user.get("userId").getAsInt() == userId) {
                user.addProperty("online", online);
                if (lastSeen > 0) user.addProperty("lastSeen", lastSeen);
            }
        }
        refreshOnlinePeople();
        list.refresh();
        updateInfoPanel();
    }

    private void refreshOnlinePeople() {
        if (onlineContent == null) return;
        onlineContent.getChildren().clear();
        List<JsonObject> onlineUsers = new ArrayList<>();
        for (JsonElement e : friends) {
            if (e != null && e.isJsonObject()) {
                JsonObject u = e.getAsJsonObject();
                if (u.has("online") && u.get("online").getAsBoolean()) onlineUsers.add(u);
            }
        }
        onlineUsers.sort(Comparator.comparing((JsonObject o) -> o.get("displayName").getAsString(), String.CASE_INSENSITIVE_ORDER));
        onlineHeading.setText("Đang hoạt động · " + onlineUsers.size());
        if (onlineUsers.isEmpty()) {
            Label empty = new Label(friendsLoaded ? "Chưa có bạn bè đang hoạt động" : "Đang tải trạng thái bạn bè...");
            empty.getStyleClass().add("muted-caption");
            onlineContent.getChildren().add(empty);
            return;
        }
        HBox row = new HBox(16);
        row.setAlignment(Pos.CENTER_LEFT);
        for (JsonObject u : onlineUsers) {
            int id = u.get("userId").getAsInt();
            String name = u.get("displayName").getAsString();
            VBox item = new VBox(4);
            item.setAlignment(Pos.CENTER);
            StackPane avatar = avatarWithStatus(name, id, 21, true);
            Label label = new Label(name.length() > 9 ? name.substring(0, 8) + "…" : name);
            label.getStyleClass().add("online-name");
            item.getChildren().addAll(avatar, label);
            item.setCursor(javafx.scene.Cursor.HAND);
            item.setOnMouseClicked(e -> openPrivateOrExisting(id));
            Tooltip.install(item, new Tooltip(name + " · Đang hoạt động"));
            row.getChildren().add(item);
        }
        onlineContent.getChildren().add(row);
    }

    private void openPrivateOrExisting(int userId) {
        for (ConvModel c : core.convs.values()) {
            if (!c.isGroup()) {
                ConvModel.Member peer = c.peer(core.myId);
                if (peer != null && peer.userId == userId) {
                    openConversation(c.id);
                    return;
                }
            }
        }
        core.openPrivate(userId);
    }

    private StackPane avatarWithStatus(String name, int id, double radius, boolean online) {
        StackPane avatar = new StackPane(UiUtil.avatar(name, id, radius, AvatarStore.userPath(id)));
        if (online) {
            Circle dot = new Circle(Math.max(4, radius * 0.24), Color.web("#18b968"));
            dot.setStroke(Color.WHITE);
            dot.setStrokeWidth(1.8);
            StackPane.setAlignment(dot, Pos.BOTTOM_RIGHT);
            avatar.getChildren().add(dot);
        }
        return avatar;
    }

    private void updateInfoPanel() {
        if (infoContent == null) return;
        infoContent.getChildren().clear();
        ConvModel c = core.convs.get(core.currentConv);
        if (c == null) {
            infoHeading.setText("Thông tin hội thoại");
            Label empty = new Label("Chọn một cuộc trò chuyện để xem thông tin");
            empty.getStyleClass().add("muted-caption");
            empty.setWrapText(true);
            infoContent.getChildren().add(empty);
            return;
        }

        infoHeading.setText(c.isGroup() ? "Thông tin nhóm" : "Thông tin cá nhân");
        String title = c.title(core.myId);
        int avatarId = c.isGroup() ? c.id : (c.peer(core.myId) == null ? 0 : c.peer(core.myId).userId);
        VBox identity = new VBox(7);
        identity.setAlignment(Pos.CENTER);
        String avatarPath = c.isGroup() ? AvatarStore.groupPath(c.id) : AvatarStore.userPath(avatarId);
        identity.getChildren().add(UiUtil.avatar(title, avatarId, 35, avatarPath));
        Label name = new Label(title);
        name.getStyleClass().add("info-name");
        Label status = new Label();
        status.getStyleClass().add("muted-caption");
        if (c.isGroup()) status.setText(c.members.size() + " thành viên");
        else {
            ConvModel.Member peer = c.peer(core.myId);
            status.setText(peer != null && peer.online ? "● Đang hoạt động" : peer == null ? "Ngoại tuyến" : UiUtil.ago(peer.lastSeen));
            if (peer != null && peer.online) status.setStyle("-fx-text-fill:#16864a;");
        }
        identity.getChildren().addAll(name, status);
        if (c.isGroup()) {
            Button changeGroupAvatar = new Button("Đổi ảnh nhóm");
            changeGroupAvatar.getStyleClass().add("avatar-change-button");
            changeGroupAvatar.setTooltip(new Tooltip("Đổi ảnh nhóm (chỉ hiển thị trên máy này)"));
            changeGroupAvatar.setOnAction(e -> {
                try {
                    String path = AvatarStore.chooseAndSave(getScene().getWindow(), AvatarStore.groupKey(c.id));
                    if (path != null) refreshAvatarViews();
                } catch (RuntimeException ex) {
                    toast(ex.getMessage());
                }
            });
            identity.getChildren().addAll(changeGroupAvatar, new Label("Ảnh nhóm hiện lưu cục bộ trên máy này."));
        }
        infoContent.getChildren().add(identity);

        HBox actions = new HBox(8);
        actions.setAlignment(Pos.CENTER);
        Button searchMessages = new Button("⌕\nTìm kiếm");
        searchMessages.getStyleClass().add("info-action");
        searchMessages.setOnAction(e -> {
            search.requestFocus();
            toast("Tìm kiếm hội thoại hiện hỗ trợ tên và tin nhắn gần nhất.");
        });
        Button groupManage = new Button(c.isGroup() ? "♙\nThành viên" : "♙\nDanh bạ");
        groupManage.getStyleClass().add("info-action");
        groupManage.setOnAction(e -> {
            if (c.isGroup()) Dialogs.groupInfo(core, this, c);
            else Dialogs.contacts(core, this);
        });
        actions.getChildren().addAll(searchMessages, groupManage);
        infoContent.getChildren().add(actions);
        infoContent.getChildren().add(new Separator());

        if (c.isGroup()) {
            Label membersTitle = new Label("Thành viên nhóm");
            membersTitle.getStyleClass().add("section-title");
            infoContent.getChildren().add(membersTitle);
            int shown = 0;
            for (ConvModel.Member member : c.members) {
                if (member.userId == core.myId) continue;
                HBox row = new HBox(8, avatarWithStatus(member.displayName, member.userId, 15, member.online));
                VBox details = new VBox(2);
                Label memberName = new Label(member.displayName);
                memberName.getStyleClass().add("member-name");
                Label memberStatus = new Label(member.online ? "Đang hoạt động" : UiUtil.ago(member.lastSeen));
                memberStatus.getStyleClass().add("muted-caption");
                details.getChildren().addAll(memberName, memberStatus);
                row.getChildren().add(details);
                row.setAlignment(Pos.CENTER_LEFT);
                infoContent.getChildren().add(row);
                shown++;
                if (shown >= 12) break;
            }
            if (c.members.size() > 13) {
                Label more = new Label("Và " + (c.members.size() - 13) + " thành viên khác");
                more.getStyleClass().add("muted-caption");
                infoContent.getChildren().add(more);
            }
        } else {
            ConvModel.Member peer = c.peer(core.myId);
            Label privacy = new Label("Thông tin cá nhân");
            privacy.getStyleClass().add("section-title");
            infoContent.getChildren().add(privacy);
            Label hint = new Label(peer == null ? "Không có thông tin người dùng." : "Trạng thái hoạt động được đồng bộ từ Server.");
            hint.setWrapText(true);
            hint.getStyleClass().add("muted-caption");
            infoContent.getChildren().add(hint);
        }

        infoContent.getChildren().add(new Separator());
        appendMediaPanel(c);
    }

    private void appendMediaPanel(ConvModel conversation) {
        List<MsgModel> visual = new ArrayList<>();
        List<MsgModel> documents = new ArrayList<>();
        List<MsgModel> voice = new ArrayList<>();
        for (int i = conversation.messages.size() - 1; i >= 0; i--) {
            MsgModel message = conversation.messages.get(i);
            if (message.recalled || !message.isMedia()) continue;
            if ("IMAGE".equals(message.type) || "VIDEO".equals(message.type)) visual.add(message);
            else if ("FILE".equals(message.type)) documents.add(message);
            else if ("SOUND".equals(message.type)) voice.add(message);
        }

        Label visualTitle = new Label("Ảnh/Video" + (visual.isEmpty() ? "" : " · " + visual.size()));
        visualTitle.getStyleClass().add("section-title");
        infoContent.getChildren().add(visualTitle);
        if (visual.isEmpty()) {
            infoContent.getChildren().add(mediaEmpty("Chưa có ảnh hoặc video trong phần lịch sử đã tải."));
        } else {
            FlowPane grid = new FlowPane(7, 7);
            grid.setPrefWrapLength(225);
            grid.setMaxWidth(Double.MAX_VALUE);
            int visibleVisual = Math.min(8, visual.size());
            for (int i = 0; i < visibleVisual; i++) grid.getChildren().add(mediaThumbnail(visual.get(i)));
            infoContent.getChildren().add(grid);
            if (visual.size() > visibleVisual) infoContent.getChildren().add(mediaEmpty("Còn " + (visual.size() - visibleVisual) + " ảnh/video khác trong phần lịch sử đã tải."));
        }

        Label fileTitle = new Label("File" + (documents.isEmpty() ? "" : " · " + documents.size()));
        fileTitle.getStyleClass().add("section-title");
        infoContent.getChildren().add(fileTitle);
        if (documents.isEmpty()) {
            infoContent.getChildren().add(mediaEmpty("Chưa có tệp trong phần lịch sử đã tải."));
        } else {
            VBox fileList = new VBox(6);
            int visibleFiles = Math.min(8, documents.size());
            for (int i = 0; i < visibleFiles; i++) fileList.getChildren().add(mediaFileRow(documents.get(i), false));
            infoContent.getChildren().add(fileList);
            if (documents.size() > visibleFiles) infoContent.getChildren().add(mediaEmpty("Còn " + (documents.size() - visibleFiles) + " tệp khác trong phần lịch sử đã tải."));
        }

        if (!voice.isEmpty()) {
            Label voiceTitle = new Label("Tin nhắn thoại · " + voice.size());
            voiceTitle.getStyleClass().add("section-title");
            infoContent.getChildren().add(voiceTitle);
            VBox voiceList = new VBox(6);
            int visibleVoice = Math.min(6, voice.size());
            for (int i = 0; i < visibleVoice; i++) voiceList.getChildren().add(mediaFileRow(voice.get(i), true));
            infoContent.getChildren().add(voiceList);
            if (voice.size() > visibleVoice) infoContent.getChildren().add(mediaEmpty("Còn " + (voice.size() - visibleVoice) + " tin nhắn thoại khác."));
        }

        Label scope = new Label("Danh sách lấy từ tin nhắn đã tải trong hội thoại. Cuộn lên để tải thêm lịch sử cũ.");
        scope.setWrapText(true);
        scope.getStyleClass().add("muted-caption");
        infoContent.getChildren().add(scope);
    }

    private Label mediaEmpty(String message) {
        Label label = new Label(message);
        label.setWrapText(true);
        label.getStyleClass().add("muted-caption");
        return label;
    }

    private Node mediaThumbnail(MsgModel message) {
        StackPane tile = new StackPane();
        tile.getStyleClass().add("media-thumbnail");
        tile.setPrefSize(70, 68);
        tile.setMinSize(70, 68);
        tile.setMaxSize(70, 68);
        Label icon = new Label("VIDEO".equals(message.type) ? "▶" : "▧");
        icon.getStyleClass().add("media-thumbnail-icon");
        Label type = new Label("VIDEO".equals(message.type) ? "VIDEO" : "ẢNH");
        type.getStyleClass().add("media-thumbnail-tag");
        StackPane.setAlignment(type, Pos.BOTTOM_LEFT);
        tile.getChildren().setAll(icon, type);
        tile.setCursor(javafx.scene.Cursor.HAND);
        Tooltip.install(tile, new Tooltip(message.fileName().isBlank() ? ("VIDEO".equals(message.type) ? "Mở video" : "Mở ảnh") : message.fileName()));

        File preview = previewFile(message);
        if (preview != null) showThumbnail(tile, message, preview);
        else if (message.hasThumb() && message.id > 0) {
            core.fetch(message, true, file -> {
                if (file != null && file.isFile()) showThumbnail(tile, message, file);
            });
        }
        tile.setOnMouseClicked(e -> openMediaFile(message));
        return tile;
    }

    private File previewFile(MsgModel message) {
        if ("IMAGE".equals(message.type) && message.localFile != null && message.localFile.isFile()) return message.localFile;
        if (message.id > 0 && message.hasThumb()) {
            File thumb = core.cacheFile(message, true);
            if (thumb.isFile()) return thumb;
        }
        return null;
    }

    private void showThumbnail(StackPane tile, MsgModel message, File file) {
        Image image = new Image(file.toURI().toString(), 70, 68, true, true, false);
        if (image.isError() || image.getWidth() <= 0) return;
        ImageView view = new ImageView(image);
        view.setFitWidth(70);
        view.setFitHeight(68);
        view.setPreserveRatio(false);
        Label type = new Label("VIDEO".equals(message.type) ? "VIDEO" : "ẢNH");
        type.getStyleClass().add("media-thumbnail-tag");
        StackPane.setAlignment(type, Pos.BOTTOM_LEFT);
        tile.getChildren().setAll(view, type);
    }

    private Node mediaFileRow(MsgModel message, boolean isVoice) {
        String iconText = isVoice ? "♫" : fileIcon(message.fileName());
        Label icon = new Label(iconText);
        icon.getStyleClass().add("media-file-icon");
        VBox details = new VBox(2);
        String fileName = message.fileName();
        Label name = new Label(isVoice ? "Tin nhắn thoại" : (fileName.isBlank() ? "Tệp đính kèm" : fileName));
        name.getStyleClass().add("media-file-name");
        name.setMaxWidth(150);
        name.setWrapText(true);
        Label meta = new Label(isVoice ? UiUtil.duration(message.durationSec()) : UiUtil.size(message.fileSize()));
        meta.getStyleClass().add("muted-caption");
        details.getChildren().addAll(name, meta);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label action = new Label("↓");
        action.getStyleClass().add("media-file-download");
        HBox row = new HBox(8, icon, details, spacer, action);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(7));
        row.getStyleClass().add("media-file-row");
        row.setCursor(javafx.scene.Cursor.HAND);
        row.setOnMouseClicked(e -> openMediaFile(message));
        Tooltip.install(row, new Tooltip("Tải hoặc mở " + (isVoice ? "tin nhắn thoại" : fileName)));
        return row;
    }

    private String fileIcon(String fileName) {
        String name = fileName == null ? "" : fileName.toLowerCase();
        if (name.endsWith(".pdf")) return "PDF";
        if (name.endsWith(".doc") || name.endsWith(".docx")) return "W";
        if (name.endsWith(".xls") || name.endsWith(".xlsx")) return "X";
        if (name.endsWith(".zip") || name.endsWith(".rar")) return "ZIP";
        return "📄";
    }

    private void openMediaFile(MsgModel message) {
        core.fetch(message, false, file -> {
            if (file == null || !file.isFile()) {
                toast("Không tải được tệp " + message.fileName());
                return;
            }
            try {
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(file);
                else toast("Tệp đã tải tại: " + file.getAbsolutePath());
            } catch (Exception ex) {
                toast("Không mở được tệp: " + ex.getMessage());
            }
        });
    }

    private final class ConvCell extends ListCell<ConvModel> {
        @Override
        protected void updateItem(ConvModel c, boolean empty) {
            super.updateItem(c, empty);
            if (empty || c == null) {
                setGraphic(null);
                return;
            }
            String title = c.title(core.myId);
            ConvModel.Member peer = c.isGroup() ? null : c.peer(core.myId);
            boolean online = peer != null && peer.online;
            String preview = c.preview == null ? "" : c.preview.replace('\n', ' ');
            if (preview.length() > 34) preview = preview.substring(0, 34) + "…";
            boolean unread = c.unread > 0;

            VBox text = new VBox(4);
            Label name = new Label(title);
            name.getStyleClass().add("conversation-name");
            if (unread) name.setStyle("-fx-font-weight: bold;");
            Label previewLabel = new Label(preview);
            previewLabel.getStyleClass().add("conversation-preview");
            if (unread) previewLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: #26364a;");
            text.getChildren().addAll(name, previewLabel);

            int avatarId = c.isGroup() ? c.id : peer == null ? 0 : peer.userId;
            String avatarPath = c.isGroup() ? AvatarStore.groupPath(c.id) : peer == null ? null : AvatarStore.userPath(peer.userId);
            StackPane avatar = new StackPane(UiUtil.avatar(title, avatarId, 21, avatarPath));
            if (online) {
                Circle dot = new Circle(5, Color.web("#18b968"));
                dot.setStroke(Color.WHITE);
                dot.setStrokeWidth(1.8);
                StackPane.setAlignment(dot, Pos.BOTTOM_RIGHT);
                avatar.getChildren().add(dot);
            }
            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            VBox right = new VBox(6);
            right.setAlignment(Pos.TOP_RIGHT);
            Label when = new Label(UiUtil.shortAgo(c.updatedAt));
            when.getStyleClass().add("conversation-time");
            right.getChildren().add(when);
            if (unread) {
                Label badge = new Label(c.unread > 99 ? "99+" : String.valueOf(c.unread));
                badge.getStyleClass().add("unread-badge");
                right.getChildren().add(badge);
            }

            HBox row = new HBox(10, avatar, text, spacer, right);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("conversation-row");
            setGraphic(row);
            setPrefWidth(0);
        }
    }
}
