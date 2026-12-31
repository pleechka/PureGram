package org.puregram.spy;

import static org.puregram.core.PureStrings.get;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.text.style.URLSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.puregram.core.Peers;
import org.puregram.core.Setting;
import org.puregram.ui.PureScreen;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleActionBarMenu;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatActionCell;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.SizeNotifierFrameLayout;
import org.telegram.ui.PhotoViewer;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FeedScreen extends BaseFragment implements Setting.Observer, NotificationCenter.NotificationCenterDelegate {

    private static final int PAGE = 80;
    private static final int FILTERS = 1;
    private static final Pattern DATE = Pattern.compile("(\\d{1,2})[./](\\d{1,2})(?:[./](\\d{2,4}))?");

    private static final class Item {
        MessageObject message;
        long dialogId;
        int date;
        int source;
    }

    private RecyclerListView listView;
    private LinearLayoutManager layoutManager;
    private LinearLayout emptyView;
    private TextView emptyTitle;
    private TextView emptyText;
    private final ListAdapter adapter = new ListAdapter();
    private final ArrayList<Item> items = new ArrayList<>();
    private Kept.Entry lastEntry;
    private int offset;
    private boolean loading;
    private boolean finished;
    private int generation;
    private String query = "";
    private boolean filtersChanged;

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public boolean onFragmentCreate() {
        Setting.observe(this);
        getNotificationCenter().addObserver(this, NotificationCenter.replyMessagesDidLoad);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        Setting.unobserve(this);
        getNotificationCenter().removeObserver(this, NotificationCenter.replyMessagesDidLoad);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        for (int i = 0; i < items.size(); i++) {
            final MessageObject message = items.get(i).message;
            if (message != null && message.replyMessageObject != null && items.get(i).dialogId == (Long) args[0]) {
                adapter.notifyItemChanged(i);
            }
        }
    }

    @Override
    public void onSettingChanged(Setting<?> setting) {
        filtersChanged = true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonDrawable(new BackDrawable(false));
        simpleActionBar.setTitle(get("antiDelete.feed.title"));
        final SimpleActionBarMenu menu = simpleActionBar.createMenu();
        final ActionBarMenuItem search = menu.addItem(0, R.drawable.outline_header_search).setIsSearchField(true).setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
            @Override
            public void onSearchCollapse() {
                find("");
            }

            @Override
            public void onTextChanged(EditText editText) {
                find(editText.getText().toString().trim());
            }
        });
        search.setSearchFieldHint(LocaleController.getString(R.string.Search));
        menu.addItem(FILTERS, R.drawable.msg_settings);
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == FILTERS) {
                    presentFragment(new SpyScreens.Filters());
                }
            }
        });

        final SizeNotifierFrameLayout layout = new SizeNotifierFrameLayout(context) {
            @Override
            protected boolean isActionBarVisible() {
                return false;
            }
        };
        layout.setOccupyStatusBar(false);
        layout.setBackgroundImage(Theme.getCachedWallpaper(), Theme.isWallpaperMotion());
        fragmentView = layout;

        listView = new RecyclerListView(context, resourceProvider);
        listView.setLayoutManager(layoutManager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, true));
        listView.setAdapter(adapter);
        listView.setOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                if (layoutManager.findLastVisibleItemPosition() > items.size() - 20) {
                    load();
                }
                updateVisibleParts();
            }
        });
        layout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        emptyView = new LinearLayout(context);
        emptyView.setOrientation(LinearLayout.VERTICAL);
        emptyView.setPadding(dp(18), dp(14), dp(18), dp(14));
        emptyView.setBackground(Theme.createRoundRectDrawable(dp(18), 0x66000000));
        emptyTitle = new TextView(context);
        emptyTitle.setTextColor(0xffffffff);
        emptyTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        emptyTitle.setTypeface(AndroidUtilities.bold());
        emptyTitle.setGravity(Gravity.CENTER);
        emptyView.addView(emptyTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        emptyText = new TextView(context);
        emptyText.setTextColor(0xffffffff);
        emptyText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        emptyText.setGravity(Gravity.CENTER);
        emptyView.addView(emptyText, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
        emptyView.setVisibility(View.GONE);
        layout.addView(emptyView, LayoutHelper.createFrame(280, LayoutHelper.WRAP_CONTENT, Gravity.CENTER));

        reload();
        return fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (filtersChanged) {
            filtersChanged = false;
            reload();
        }
    }

    private void find(String text) {
        if (!TextUtils.equals(query, text)) {
            query = text;
            reload();
        }
    }

    private void reload() {
        generation++;
        items.clear();
        offset = 0;
        lastEntry = null;
        loading = false;
        finished = false;
        adapter.notifyDataSetChanged();
        load();
    }

    private String where() {
        final int account = currentAccount;
        final StringBuilder where = new StringBuilder("1");
        final String sender = SpySettings.feedSender.get(account);
        if (!"everyone".equals(sender)) {
            where.append(" AND own = ").append("own".equals(sender) ? 1 : 0);
        }
        final String period = SpySettings.feedPeriod.get(account);
        final int days = "day".equals(period) ? 1 : "week".equals(period) ? 7 : "month".equals(period) ? 30 : 0;
        if (days != 0) {
            where.append(" AND deleted_date >= ").append(System.currentTimeMillis() / 1000 - days * 86400L);
        }
        final ArrayList<Integer> kinds = new ArrayList<>();
        for (int i = 0; i < SpySettings.feedKinds.length; i++) {
            if (SpySettings.feedKinds[i].get(account)) {
                kinds.add(i);
            }
        }
        if (kinds.size() != SpySettings.feedKinds.length) {
            where.append(" AND kind IN(").append(TextUtils.join(",", kinds)).append(")");
        }
        if (!query.isEmpty()) {
            final long[] day = day(query.toLowerCase(Locale.getDefault()));
            if (day != null) {
                where.append(" AND (date BETWEEN ").append(day[0]).append(" AND ").append(day[1]).append(" OR deleted_date BETWEEN ").append(day[0]).append(" AND ").append(day[1]).append(")");
            } else {
                for (String word : query.toLowerCase(Locale.getDefault()).split("\\s+")) {
                    where.append(" AND search LIKE ").append(android.database.DatabaseUtils.sqlEscapeString("%" + word + "%"));
                }
            }
        }
        return where.toString();
    }

    private static long[] day(String text) {
        final Calendar calendar = Calendar.getInstance();
        final Matcher matcher = DATE.matcher(text);
        if (text.equals(LocaleController.getString(R.string.Yesterday).toLowerCase(Locale.getDefault()))) {
            calendar.add(Calendar.DAY_OF_YEAR, -1);
        } else if (matcher.matches()) {
            final int day = Integer.parseInt(matcher.group(1));
            final int month = Integer.parseInt(matcher.group(2));
            if (day < 1 || day > 31 || month < 1 || month > 12) {
                return null;
            }
            final boolean hasYear = matcher.group(3) != null;
            int year = hasYear ? Integer.parseInt(matcher.group(3)) : calendar.get(Calendar.YEAR);
            if (year < 100) {
                year += 2000;
            }
            final long now = calendar.getTimeInMillis();
            calendar.set(year, month - 1, day);
            if (!hasYear && calendar.getTimeInMillis() > now + 86400000L) {
                calendar.add(Calendar.YEAR, -1);
            }
        } else {
            return null;
        }
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        final long from = calendar.getTimeInMillis() / 1000;
        return new long[]{from, from + 86399};
    }

    public static boolean shows(int account, long dialogId) {
        final long peer = Peers.base(account, dialogId);
        if (!SpySettings.feedOnly.get(account).isEmpty()) {
            return SpySettings.feedOnly.contains(account, dialogId) || SpySettings.feedOnly.contains(account, peer);
        }
        if (SpySettings.feedHidden.contains(account, dialogId) || SpySettings.feedHidden.contains(account, peer)) {
            return false;
        }
        final Setting.Bool kind;
        switch (Peers.kind(account, dialogId)) {
            case Peers.BOT:
                kind = SpySettings.feedBots;
                break;
            case Peers.GROUP:
                kind = SpySettings.feedGroups;
                break;
            case Peers.CHANNEL:
                kind = SpySettings.feedChannels;
                break;
            case Peers.SECRET:
                kind = SpySettings.feedSecret;
                break;
            case Peers.USER:
                kind = SpySettings.feedPrivate;
                break;
            default:
                kind = null;
                break;
        }
        if (kind != null && !kind.get(account)) {
            return false;
        }
        if (org.puregram.security.ChatLock.hides(account, dialogId)) {
            return false;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        if (!SpySettings.feedMuted.get(account) && controller.isDialogMuted(peer, 0)) {
            return false;
        }
        if (!SpySettings.feedArchived.get(account)) {
            final TLRPC.Dialog dialog = controller.dialogs_dict.get(dialogId);
            if (dialog != null && dialog.folder_id == 1) {
                return false;
            }
        }
        if (!SpySettings.feedNonContacts.get(account) && peer > 0 && !DialogObject.isEncryptedDialog(peer)) {
            final TLRPC.User user = controller.getUser(peer);
            return user == null || user.bot || user.self || ContactsController.getInstance(account).isContact(peer);
        }
        return true;
    }

    private void load() {
        if (loading || finished) {
            return;
        }
        loading = true;
        final int account = currentAccount;
        final int current = generation;
        final int from = offset;
        final String where = where();
        final String sort = SpySettings.feedSort.get(account);
        final String direction = SpySettings.feedNewestFirst.get(account) ? " DESC" : " ASC";
        final String order = "chat".equals(sort) ? "dialog_id, deleted_date" + direction + ", mid" + direction : ("sent".equals(sort) ? "date" : "deleted_date") + direction + ", mid" + direction;
        Utilities.globalQueue.postRunnable(() -> {
            final List<Kept.Entry> entries = Kept.query(account, where, order, PAGE, from, true);
            for (Kept.Entry entry : entries) {
                Peers.object(account, entry.dialogId);
                if (entry.media != null) {
                    SpyMedia.restore(account, entry);
                }
            }
            final ArrayList<TLRPC.Message> messages = new ArrayList<>();
            for (Kept.Entry entry : entries) {
                messages.add(entry.message);
            }
            Kept.addPeers(account, null, messages);
            AndroidUtilities.runOnUIThread(() -> {
                if (current != generation) {
                    return;
                }
                loading = false;
                offset += PAGE;
                finished = entries.isEmpty();
                append(account, entries);
            });
        });
    }

    private void append(int account, List<Kept.Entry> entries) {
        final int before = items.size();
        final LinkedHashMap<Long, ArrayList<MessageObject>> replies = new LinkedHashMap<>();
        for (Kept.Entry entry : entries) {
            if (!shows(account, entry.dialogId)) {
                continue;
            }
            if (lastEntry != null && lastEntry.dialogId != entry.dialogId) {
                addHeader(lastEntry);
            }
            final Item item = new Item();
            item.message = new MessageObject(account, entry.message, true, true);
            item.dialogId = entry.dialogId;
            item.date = entry.deletedDate;
            items.add(item);
            lastEntry = entry;
            if (item.message.isReply()) {
                ArrayList<MessageObject> list = replies.get(entry.dialogId);
                if (list == null) {
                    replies.put(entry.dialogId, list = new ArrayList<>());
                }
                list.add(item.message);
            }
        }
        if (finished && lastEntry != null) {
            addHeader(lastEntry);
            lastEntry = null;
        }
        if (items.size() != before) {
            adapter.notifyItemRangeInserted(before, items.size() - before);
        }
        for (Map.Entry<Long, ArrayList<MessageObject>> list : replies.entrySet()) {
            MediaDataController.getInstance(account).loadReplyMessagesForMessages(list.getValue(), list.getKey(), 0, 0, null, classGuid, null);
        }
        if (!finished && items.size() - before < PAGE / 2) {
            load();
        }
        final boolean empty = finished && items.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            final boolean has = Kept.total(account) > 0;
            emptyTitle.setText(get(!query.isEmpty() ? "antiDelete.feed.nothingFoundTitle" : has ? "antiDelete.feed.allHiddenTitle" : "antiDelete.feed.emptyTitle"));
            emptyText.setText(get(!query.isEmpty() ? "antiDelete.feed.nothingFoundText" : has ? "antiDelete.feed.allHiddenText" : SpySettings.enabled.get(account) ? "antiDelete.feed.emptyText" : "antiDelete.feed.emptyTextOff"));
        }
        AndroidUtilities.runOnUIThread(this::updateVisibleParts);
    }

    private void addHeader(Kept.Entry entry) {
        final Item item = new Item();
        item.dialogId = entry.dialogId;
        item.date = entry.deletedDate;
        items.add(item);
    }

    private void updateVisibleParts() {
        if (listView == null) {
            return;
        }
        final int height = listView.getMeasuredHeight();
        for (int i = 0; i < listView.getChildCount(); i++) {
            final View view = listView.getChildAt(i);
            if (view instanceof ChatMessageCell) {
                final int top = Math.max(0, -view.getTop());
                int bottom = view.getMeasuredHeight();
                if (bottom > height) {
                    bottom = top + height;
                }
                ((ChatMessageCell) view).setVisiblePart(top, bottom - top, height, 0, view.getY(), fragmentView.getMeasuredWidth(), fragmentView.getMeasuredHeight(), 0, 0, 0);
            } else if (view instanceof ChatActionCell) {
                ((ChatActionCell) view).setVisiblePart(view.getY(), fragmentView.getMeasuredHeight());
            }
        }
    }

    private void showMenu(View view, MessageObject message) {
        final int account = currentAccount;
        final long dialogId = message.getDialogId();
        final String text = message.messageOwner.message;
        ItemOptions.makeOptions(this, view)
            .add(R.drawable.msg_openin, get("antiDelete.history.openInChat"), () -> SpyUi.openChat(this, dialogId, message.getId()))
            .addIf(!TextUtils.isEmpty(text), R.drawable.msg_copy, LocaleController.getString(R.string.Copy), () -> {
                AndroidUtilities.addToClipboard(text);
                PureScreen.toast(this, LocaleController.getString(R.string.TextCopied));
            })
            .addIf(Edits.count(account, dialogId, message.getId()) > 0, R.drawable.msg_log, get("antiDelete.history.versions"), () -> presentFragment(new SpyScreens.Versions(dialogId, message.getId(), message)))
            .add(R.drawable.msg_archive, get("antiDelete.feed.hideChat"), () -> {
                SpySettings.feedHidden.put(account, Peers.base(account, dialogId), true);
                filtersChanged = false;
                reload();
            })
            .add(R.drawable.msg_delete, get("antiDelete.history.deleteForMe"), true, () -> {
                final ArrayList<Integer> ids = new ArrayList<>();
                ids.add(message.getId());
                Kept.removeCompletely(account, dialogId, ids);
                for (int i = 0; i < items.size(); i++) {
                    if (items.get(i).message == message) {
                        items.remove(i);
                        adapter.notifyItemRemoved(i);
                        break;
                    }
                }
            })
            .show();
    }

    private void openReply(MessageObject message) {
        final TLRPC.MessageReplyHeader reply = message.messageOwner.reply_to;
        final long dialogId = message.getDialogId();
        final boolean here = message.getReplyMsgId() > 0 && reply != null && !message.isReplyToStory() && reply.reply_from == null && (reply.reply_to_peer_id == null || DialogObject.getPeerDialogId(reply.reply_to_peer_id) == dialogId);
        SpyUi.openChat(this, dialogId, here ? message.getReplyMsgId() : message.getId());
    }

    private final class CellDelegate implements ChatMessageCell.ChatMessageCellDelegate {
        @Override
        public boolean canPerformActions() {
            return true;
        }

        @Override
        public void didLongPress(ChatMessageCell cell, float x, float y) {
            showMenu(cell, cell.getMessageObject());
        }

        @Override
        public void didPressOther(ChatMessageCell cell, float x, float y) {
            showMenu(cell, cell.getMessageObject());
        }

        @Override
        public void didPressReplyMessage(ChatMessageCell cell, int id, float x, float y, boolean longpress) {
            openReply(cell.getMessageObject());
        }

        @Override
        public void didPressUserAvatar(ChatMessageCell cell, TLRPC.User user, float touchX, float touchY, boolean asForward) {
            if (user != null && user.id != UserConfig.getInstance(currentAccount).getClientUserId()) {
                presentFragment(org.telegram.ui.ProfileActivity.of(user.id));
            }
        }

        @Override
        public void didPressUrl(ChatMessageCell cell, CharacterStyle url, boolean longPress) {
            if (url instanceof URLSpan) {
                Browser.openUrl(getParentActivity(), ((URLSpan) url).getURL());
            }
        }

        @Override
        public boolean needPlayMessage(ChatMessageCell cell, MessageObject message, boolean muted) {
            if (message.isVoice() || message.isRoundVideo()) {
                final boolean result = MediaController.getInstance().playMessage(message, muted);
                MediaController.getInstance().setVoiceMessagesPlaylist(null, false);
                return result;
            }
            if (message.isMusic()) {
                final ArrayList<MessageObject> list = new ArrayList<>();
                list.add(message);
                return MediaController.getInstance().setPlaylist(list, message, 0);
            }
            return false;
        }

        @Override
        public void didPressImage(ChatMessageCell cell, float x, float y, boolean fullPreview) {
            final MessageObject message = cell.getMessageObject();
            if (message.isPhoto() || message.isVideo() || message.isGif()) {
                PhotoViewer.getInstance().setParentActivity(FeedScreen.this);
                PhotoViewer.getInstance().openPhoto(message, null, 0, 0, 0, new PhotoViewer.EmptyPhotoViewerProvider());
            } else if (message.getDocument() != null && !message.isAnyKindOfSticker()) {
                AndroidUtilities.openForView(message, getParentActivity(), null, false);
            }
        }
    }

    private final class HeaderCell extends LinearLayout {
        private final BackupImageView avatarView;
        private final AvatarDrawable avatarDrawable = new AvatarDrawable();
        private final TextView nameView;
        private final TextView dateView;

        HeaderCell(Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER);
            setPadding(0, dp(10), 0, dp(4));
            final LinearLayout bubble = new LinearLayout(context);
            bubble.setOrientation(HORIZONTAL);
            bubble.setGravity(Gravity.CENTER_VERTICAL);
            bubble.setPadding(dp(4), dp(3), dp(12), dp(3));
            bubble.setBackground(Theme.createRoundRectDrawable(dp(17), 0x66000000));
            avatarView = new BackupImageView(context);
            avatarView.setRoundRadius(dp(14));
            bubble.addView(avatarView, LayoutHelper.createLinear(28, 28));
            final LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(VERTICAL);
            nameView = new TextView(context);
            nameView.setTextColor(0xffffffff);
            nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            nameView.setTypeface(AndroidUtilities.bold());
            nameView.setSingleLine(true);
            nameView.setEllipsize(TextUtils.TruncateAt.END);
            nameView.setMaxWidth(dp(240));
            texts.addView(nameView);
            dateView = new TextView(context);
            dateView.setTextColor(0xccffffff);
            dateView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            texts.addView(dateView);
            bubble.addView(texts, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 8, 0, 0, 0));
            addView(bubble, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        }

        void set(Item item) {
            final TLObject object = Peers.object(currentAccount, item.dialogId);
            avatarDrawable.setInfo(currentAccount, object);
            avatarView.setForUserOrChat(object, avatarDrawable);
            nameView.setText(Peers.name(currentAccount, item.dialogId));
            dateView.setText(get("android.antiDelete.deletedAt", "date", LocaleController.formatDateTime(item.date, true)));
        }
    }

    private final class ListAdapter extends RecyclerListView.SelectionAdapter {
        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return false;
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            final View view;
            if (viewType == 0) {
                view = new HeaderCell(parent.getContext());
                view.setOnClickListener(v -> {
                    final int position = listView.getChildAdapterPosition(v);
                    if (position >= 0 && position < items.size()) {
                        SpyUi.openChat(FeedScreen.this, items.get(position).dialogId, 0);
                    }
                });
            } else if (viewType == 1) {
                final ChatMessageCell cell = new ChatMessageCell(parent.getContext(), currentAccount);
                cell.setDelegate(new CellDelegate());
                cell.setFullyDraw(true);
                cell.pureSolid = true;
                view = cell;
            } else {
                final ChatActionCell cell = new ChatActionCell(parent.getContext());
                cell.setDelegate(new ChatActionCell.ChatActionCellDelegate() {
                    @Override
                    public boolean didLongPress(ChatActionCell actionCell, float x, float y) {
                        showMenu(actionCell, actionCell.getMessageObject());
                        return true;
                    }

                    @Override
                    public void didPressReplyMessage(ChatActionCell actionCell, int id) {
                        openReply(actionCell.getMessageObject());
                    }
                });
                view = cell;
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            final Item item = items.get(position);
            if (holder.itemView instanceof HeaderCell) {
                ((HeaderCell) holder.itemView).set(item);
            } else if (holder.itemView instanceof ChatMessageCell) {
                final ChatMessageCell cell = (ChatMessageCell) holder.itemView;
                cell.isChat = item.dialogId < 0;
                cell.setMessageObject(item.message, null, false, false, false);
            } else {
                ((ChatActionCell) holder.itemView).setMessageObject(item.message);
            }
        }

        @Override
        public int getItemViewType(int position) {
            final MessageObject message = items.get(position).message;
            return message == null ? 0 : message.contentType == 1 ? 2 : 1;
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
