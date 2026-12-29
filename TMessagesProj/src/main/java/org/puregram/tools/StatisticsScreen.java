package org.puregram.tools;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import org.puregram.history.Kind;
import org.puregram.history.Walk;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ProfileActivity;

import java.text.DateFormat;
import java.text.DateFormatSymbols;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

class StatisticsScreen extends PureScreen {

    private static final int[] DAYS = {7, 30, 365, 0};
    private static final String[] PERIODS = {"periodWeek", "periodMonth", "periodYear", "periodAll"};

    private final long dialogId;
    private int period = 1;
    private int generation;
    private Walk walk;
    private Walk.State state = Walk.State.RUNNING;
    private Statistics shown = Statistics.empty();

    StatisticsScreen(long dialogId) {
        this.dialogId = dialogId;
    }

    @Override
    public boolean onFragmentCreate() {
        count();
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        generation++;
        walk.pause();
        super.onFragmentDestroy();
    }

    @Override
    public CharSequence getTitle() {
        return get("chatTools.statistics.title");
    }

    private void count() {
        final int number = ++generation;
        if (walk != null) {
            walk.pause();
        }
        shown = Statistics.empty();
        final Statistics statistics = Statistics.empty();
        final TimeZone zone = TimeZone.getDefault();
        final long[] published = {0};
        final int since = DAYS[period] == 0 ? 0 : (int) (System.currentTimeMillis() / 1000) - DAYS[period] * 86400;
        walk = new Walk(currentAccount, dialogId, since, false, (history, messages) -> {
            for (int i = 0; i < messages.size(); i++) {
                statistics.add(history, messages.get(i), zone);
            }
            final ArrayList<org.telegram.tgnet.TLRPC.User> users = new ArrayList<>();
            final ArrayList<org.telegram.tgnet.TLRPC.Chat> chats = new ArrayList<>();
            for (int i = 0; i < history.users.size(); i++) {
                users.add(history.users.valueAt(i));
            }
            for (int i = 0; i < history.chats.size(); i++) {
                chats.add(history.chats.valueAt(i));
            }
            final boolean fresh = System.currentTimeMillis() - published[0] > 400;
            final Statistics copy = statistics.copy();
            published[0] = fresh ? System.currentTimeMillis() : published[0];
            AndroidUtilities.runOnUIThread(() -> {
                if (generation == number) {
                    MessagesController.getInstance(currentAccount).putUsers(users, true);
                    MessagesController.getInstance(currentAccount).putChats(chats, true);
                    shown = copy;
                    if (fresh) {
                        update();
                    }
                }
            });
        }, value -> {
            if (generation == number) {
                state = value;
                update();
            }
        });
        walk.start();
    }

    @Override
    public void build(Rows rows) {
        final Locale locale = LocaleController.getInstance().getCurrentLocale();
        final NumberFormat numbers = NumberFormat.getInstance(locale);
        numbers.setMaximumFractionDigits(1);
        final Statistics statistics = shown;

        rows.header(get("chatTools.statistics.period"));
        for (int i = 0; i < PERIODS.length; i++) {
            final int index = i;
            rows.check(period == i, get("chatTools.statistics." + PERIODS[i]), null, () -> {
                period = index;
                count();
                update();
            });
        }
        rows.gap();
        switch (state) {
            case RUNNING:
                rows.action(get("chatTools.progress.pause"), null, walk::pause);
                rows.footer(plural("chatTools.progress.counting", statistics.total));
                break;
            case PAUSED:
            case FAILED:
                rows.action(get("chatTools.progress.resume"), null, walk::start);
                rows.footer(get(state == Walk.State.PAUSED ? "chatTools.progress.paused" : "chatTools.progress.failed"));
                break;
            default:
                if (statistics.total == 0) {
                    rows.footer(get("chatTools.statistics.empty"));
                }
        }
        if (statistics.total == 0) {
            return;
        }

        rows.header(get("chatTools.statistics.summary"));
        line(rows, "messages", numbers.format(statistics.total));
        line(rows, "average", numbers.format(statistics.average()));
        line(rows, "first", DateFormat.getDateInstance(DateFormat.LONG, locale).format(new Date(statistics.first * 1000L)));
        line(rows, "characters", numbers.format(statistics.characters));
        if (statistics.forwarded > 0) {
            line(rows, "forwarded", share(numbers, statistics.forwarded));
        }
        if (statistics.reactions > 0) {
            line(rows, "reactions", numbers.format(statistics.reactions));
        }
        if (statistics.voiceSeconds > 0) {
            line(rows, "voiceTime", AndroidUtilities.formatLongDuration((int) statistics.voiceSeconds));
        }
        if (statistics.roundSeconds > 0) {
            line(rows, "videoMessageTime", AndroidUtilities.formatLongDuration((int) statistics.roundSeconds));
        }
        if (statistics.bytes > 0) {
            line(rows, "mediaSize", AndroidUtilities.formatFileSize(statistics.bytes));
        }
        rows.gap();

        rows.header(get("chatTools.statistics.kinds"));
        for (Kind kind : statistics.sortedKinds()) {
            rows.action(title(kind), null, null).value(share(numbers, statistics.kinds[kind.ordinal()]));
        }
        rows.gap();

        final List<Map.Entry<Long, Integer>> authors = statistics.topAuthors(20);
        if (authors.size() > 1) {
            rows.header(get("chatTools.statistics.authors"));
            for (Map.Entry<Long, Integer> author : authors) {
                final long id = author.getKey();
                rows.peer(id, share(numbers, author.getValue()), id == UserConfig.getInstance(currentAccount).getClientUserId() ? null : () -> presentFragment(ProfileActivity.of(id)));
            }
            rows.gap();
        }

        rows.header(get("chatTools.statistics.times"));
        final int hour = Statistics.top(statistics.hours);
        line(rows, "busiestHour", String.format(Locale.US, "%02d:00–%02d:00", hour, (hour + 1) % 24));
        line(rows, "busiestWeekday", new DateFormatSymbols(locale).getWeekdays()[(Statistics.top(statistics.weekdays) + 1) % 7 + 1]);
        final int day = statistics.busiestDay();
        final DateFormat format = DateFormat.getDateInstance(DateFormat.MEDIUM, locale);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        final Integer count = statistics.days.get(day);
        line(rows, "busiestDay", format.format(new Date(day * 86400_000L)) + " · " + numbers.format(count == null ? 0 : count));
        line(rows, "night", share(numbers, statistics.between(0, 6)));
        line(rows, "morning", share(numbers, statistics.between(6, 12)));
        line(rows, "afternoon", share(numbers, statistics.between(12, 18)));
        line(rows, "evening", share(numbers, statistics.between(18, 24)));
    }

    private static void line(Rows rows, String key, CharSequence value) {
        rows.action(get("chatTools.statistics." + key), null, null).value(value);
    }

    private String share(NumberFormat numbers, int count) {
        return numbers.format(count) + " · " + Math.round(count * 100.0 / Math.max(1, shown.total)) + "%";
    }

    private static String title(Kind kind) {
        switch (kind) {
            case PHOTO:
                return get("chatTools.kind.photo");
            case VIDEO:
                return get("chatTools.kind.video");
            case ROUND:
                return get("chatTools.kind.videoMessage");
            case VOICE:
                return get("chatTools.kind.voiceMessage");
            case MUSIC:
                return get("chatTools.kind.music");
            case GIF:
                return "GIF";
            case STICKER:
                return get("chatTools.kind.sticker");
            case FILE:
                return get("chatTools.kind.file");
            case POLL:
                return get("chatTools.kind.poll");
            case LOCATION:
                return get("chatTools.kind.location");
            case OTHER:
                return get("chatTools.kind.other");
            default:
                return get("chatTools.kind.text");
        }
    }
}
