package org.puregram.profile;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;
import android.util.LongSparseArray;

import org.puregram.core.PureDb;
import org.puregram.core.Setting;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Date;

public final class RegDate {

    public static final Setting.Bool show = new Setting.Bool("regDate.show", true);

    private static final long DAY = 86400;
    private static final long SERVICE = 777000;

    private static final class Known {
        String month;
        long existed;
        boolean checked;
        boolean loaded;
        boolean asked;
    }

    private static final class Range {
        long from;
        long to;
        long point;
        boolean exact;

        Range(long from, long to, long point) {
            this.from = from;
            this.to = to;
            this.point = point;
        }
    }

    private static final LongSparseArray<Known>[] cache = new LongSparseArray[UserConfig.MAX_ACCOUNT_COUNT];

    private RegDate() {
    }

    public static String text(int account, TLRPC.User user, Runnable onChanged) {
        if (user == null || user.id <= 0 || user.id == SERVICE || user.id == 333000 || user.id == 489000 || user.id == 4244000) {
            return null;
        }
        LongSparseArray<Known> users = cache[account];
        if (users == null) {
            users = cache[account] = new LongSparseArray<>();
        }
        Known known = users.get(user.id);
        if (known == null) {
            users.put(user.id, known = new Known());
        }
        final Known current = known;
        if (!known.asked) {
            known.asked = true;
            load(account, user.id, current, onChanged);
        }
        if (known.loaded) {
            readProfile(account, user.id, known);
        }
        final long now = Math.max(System.currentTimeMillis() / 1000, RegDateAnchors.DATA_END);
        final Range range = range(user.id, known, now);
        return range == null ? null : date(range) + " · " + age(range, now);
    }

    private static void readProfile(int account, long userId, Known known) {
        boolean changed = false;
        final TLRPC.PeerSettings settings = MessagesController.getInstance(account).getPeerSettings(userId);
        if (settings != null) {
            if (!TextUtils.isEmpty(settings.registration_month) && !settings.registration_month.equals(known.month)) {
                known.month = settings.registration_month;
                changed = true;
            }
            changed |= note(known, settings.name_change_date);
            changed |= note(known, settings.photo_change_date);
        }
        final MessagesController.DialogPhotos photos = MessagesController.getInstance(account).getDialogPhotos(userId);
        if (photos != null) {
            for (TLRPC.Photo photo : photos.photos) {
                if (photo != null) {
                    changed |= note(known, photo.date);
                }
            }
        }
        if (changed) {
            save(account, userId, known);
        }
    }

    private static boolean note(Known known, long date) {
        if (date < RegDateAnchors.LAUNCH || date > System.currentTimeMillis() / 1000 || known.existed != 0 && known.existed <= date) {
            return false;
        }
        known.existed = date;
        return true;
    }

    private static void load(int account, long userId, Known known, Runnable onChanged) {
        final boolean own = userId == UserConfig.getInstance(account).getClientUserId();
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            long first = earliest(account, userId);
            if (own) {
                final long service = earliest(account, SERVICE);
                if (service != 0 && (first == 0 || service < first)) {
                    first = service;
                }
            }
            final long existed = first;
            Utilities.globalQueue.postRunnable(() -> {
                final Known stored = new Known();
                final PureDb pure = PureDb.of(account);
                if (pure != null) {
                    try (Cursor cursor = pure.getReadableDatabase().rawQuery("SELECT month, existed, checked FROM registered WHERE user_id = " + userId, null)) {
                        if (cursor.moveToNext()) {
                            stored.month = cursor.getString(0);
                            stored.existed = cursor.getLong(1);
                            stored.checked = cursor.getInt(2) != 0;
                        }
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                }
                AndroidUtilities.runOnUIThread(() -> {
                    known.month = stored.month;
                    known.existed = stored.existed;
                    known.checked = stored.checked;
                    known.loaded = true;
                    if (note(known, existed)) {
                        save(account, userId, known);
                    }
                    if (own && !known.checked) {
                        loadSessions(account, userId, known, onChanged);
                    }
                    if (onChanged != null) {
                        onChanged.run();
                    }
                });
            });
        });
    }

    private static long earliest(int account, long dialogId) {
        long result = 0;
        SQLiteCursor cursor = null;
        try {
            cursor = MessagesStorage.getInstance(account).getDatabase().queryFinalized("SELECT data, date FROM messages_v2 WHERE uid = " + dialogId + " AND mid > 0 ORDER BY mid ASC LIMIT 50");
            while (cursor.next()) {
                final int date = cursor.intValue(1);
                final NativeByteBuffer data = cursor.byteBufferValue(0);
                if (data == null) {
                    continue;
                }
                final TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                data.reuse();
                if (message == null || date <= 0 || message.fwd_from != null && message.fwd_from.imported) {
                    continue;
                }
                if (result == 0 || date < result) {
                    result = date;
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
        return result;
    }

    private static void loadSessions(int account, long userId, Known known, Runnable onChanged) {
        ConnectionsManager.getInstance(account).sendRequest(new TL_account.getAuthorizations(), (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (!(response instanceof TL_account.authorizations)) {
                return;
            }
            boolean changed = false;
            for (TLRPC.TL_authorization session : ((TL_account.authorizations) response).authorizations) {
                changed |= note(known, session.date_created);
            }
            known.checked = true;
            save(account, userId, known);
            if (changed && onChanged != null) {
                onChanged.run();
            }
        }));
    }

    private static void save(int account, long userId, Known known) {
        final ContentValues values = new ContentValues();
        values.put("user_id", userId);
        values.put("month", known.month);
        values.put("existed", known.existed);
        values.put("checked", known.checked ? 1 : 0);
        Utilities.globalQueue.postRunnable(() -> {
            final PureDb pure = PureDb.of(account);
            if (pure == null) {
                return;
            }
            try {
                pure.getWritableDatabase().insertWithOnConflict("registered", null, values, SQLiteDatabase.CONFLICT_REPLACE);
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }

    private static Range range(long userId, Known known, long now) {
        final Range month = month(known.month, now);
        if (month != null) {
            return month;
        }
        final Range range = estimate(userId, now);
        final long upper = known.existed;
        if (range != null && upper >= RegDateAnchors.LAUNCH && upper < range.to) {
            final long width = range.to - range.from;
            range.to = upper;
            if (upper < range.from) {
                range.from = Math.max(RegDateAnchors.LAUNCH, upper - width);
            }
            range.point = Math.max(range.from, Math.min(range.to, range.point));
        }
        return range;
    }

    private static Range month(String text, long now) {
        if (text == null || !text.trim().matches("\\d{1,2}\\.\\d{4}")) {
            return null;
        }
        final String[] parts = text.trim().split("\\.");
        final int month = Integer.parseInt(parts[0]);
        final int year = Integer.parseInt(parts[1]);
        if (month < 1 || month > 12 || year < 2013) {
            return null;
        }
        final YearMonth value = YearMonth.of(year, month);
        final long from = value.atDay(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond();
        if (from > now) {
            return null;
        }
        final long to = Math.min(value.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond() - 1, now);
        final Range range = new Range(from, to, from + (to - from) / 2);
        range.exact = true;
        return range;
    }

    static Range estimate(long userId, long now) {
        final long[] ids = RegDateAnchors.IDS;
        final int last = ids.length - 1;
        if (userId >= ids[last]) {
            final long lastPoint = RegDateAnchors.POINTS[last];
            final long lastLow = RegDateAnchors.LOWS[last];
            final long band = RegDateAnchors.HIGHS[last] - lastLow;
            final double offset = userId - ids[last];
            final long upper = Math.max(lastPoint, now);
            final long point = clamp(lastPoint + offset / RegDateAnchors.IDS_PER_SECOND, lastPoint, upper);
            final long cap = Math.min(point, Math.max(upper - band, lastLow));
            final long from = clamp(lastLow + offset / (RegDateAnchors.IDS_PER_SECOND * RegDateAnchors.MAX_RATE), lastLow, Math.max(lastLow, cap));
            return new Range(Math.max(RegDateAnchors.LAUNCH, from), upper, point);
        }
        int low = 0;
        int high = last;
        while (low < high) {
            final int middle = (low + high) / 2;
            if (ids[middle] <= userId) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        if (low == 0) {
            return null;
        }
        final double fraction = (userId - ids[low - 1]) / (double) (ids[low] - ids[low - 1]);
        long to = between(RegDateAnchors.HIGHS, low, fraction);
        long point = between(RegDateAnchors.POINTS, low, fraction);
        long from = between(RegDateAnchors.LOWS, low, fraction);
        final double distance = ids[last] - userId;
        if (distance < RegDateAnchors.FRONT_SPAN && now > RegDateAnchors.DATA_END) {
            to += Math.round((now - RegDateAnchors.DATA_END) * (1.0 - distance / RegDateAnchors.FRONT_SPAN));
        }
        to = Math.min(to, now);
        point = Math.min(point, to);
        from = Math.max(RegDateAnchors.LAUNCH, Math.min(from, point));
        return new Range(from, to, Math.max(from, point));
    }

    private static long between(int[] values, int index, double fraction) {
        return Math.round(values[index - 1] + ((double) values[index] - values[index - 1]) * fraction);
    }

    private static long clamp(double value, long lower, long upper) {
        return value <= lower ? lower : value >= upper ? upper : Math.round(value);
    }

    private static LocalDate day(long seconds) {
        return Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).toLocalDate();
    }

    private static String monthName(LocalDate date) {
        return LocaleController.formatYearMont(date.withDayOfMonth(15).atTime(12, 0).toEpochSecond(ZoneOffset.UTC), true);
    }

    private static String approximate(String text) {
        return get("regDate.profile.approximate", "date", text);
    }

    private static String date(Range range) {
        final LocalDate from = day(range.from);
        final LocalDate to = day(range.to);
        if (range.exact) {
            return monthName(from);
        }
        final long width = range.to - range.from;
        if (width <= 2 * DAY && from.equals(to)) {
            return approximate(LocaleController.getInstance().getFormatterYear().format(new Date(range.from * 1000)));
        }
        if (width <= 183 * DAY) {
            final int months = (to.getYear() - from.getYear()) * 12 + to.getMonthValue() - from.getMonthValue();
            return months == 0 ? approximate(monthName(from)) : get("regDate.profile.range", "from", monthName(from), "to", monthName(to));
        }
        return from.getYear() == to.getYear() ? approximate(String.valueOf(from.getYear())) : get("regDate.profile.range", "from", from.getYear(), "to", to.getYear());
    }

    private static String age(Range range, long now) {
        final Period period = Period.between(day(Math.min(range.point, now)), day(now));
        final int years = Math.max(0, period.getYears());
        final int months = Math.max(0, period.getMonths());
        final boolean yearsOnly = !range.exact && range.to - range.from > 183 * DAY && years > 0;
        final String text;
        if (years == 0 && months == 0) {
            text = get("regDate.age.lessThanMonth");
        } else if (years > 0 && months > 0 && !yearsOnly) {
            text = get("regDate.age.yearsMonths", "years", plural("regDate.age.years", years), "months", plural("regDate.age.months", months));
        } else {
            text = years > 0 ? plural("regDate.age.years", years) : plural("regDate.age.months", months);
        }
        return range.exact ? text : get("regDate.age.approximate", "age", text);
    }
}
