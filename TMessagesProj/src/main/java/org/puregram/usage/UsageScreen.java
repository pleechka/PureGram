package org.puregram.usage;

import static org.puregram.core.PureStrings.get;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;
import org.puregram.core.PureStrings;
import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.text.NumberFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

public class UsageScreen extends PureScreen {

    private static final long REFRESH = 15_000;
    private static final int LONGEST = 8;
    private static final String IPHONES = "9,1=7;9,3=7;9,2=7 Plus;9,4=7 Plus;10,1=8;10,4=8;10,2=8 Plus;10,5=8 Plus;10,3=X;10,6=X;11,2=XS;11,4=XS Max;11,6=XS Max;11,8=XR;12,1=11;12,3=11 Pro;12,5=11 Pro Max;12,8=SE (2nd gen);13,2=12;13,1=12 mini;13,3=12 Pro;13,4=12 Pro Max;14,5=13;14,4=13 mini;14,2=13 Pro;14,3=13 Pro Max;14,6=SE (3rd gen);14,7=14;14,8=14 Plus;15,2=14 Pro;15,3=14 Pro Max;15,4=15;15,5=15 Plus;16,1=15 Pro;16,2=15 Pro Max;17,3=16;17,4=16 Plus;17,1=16 Pro;17,2=16 Pro Max;17,5=16e;18,3=17;18,1=17 Pro;18,2=17 Pro Max;18,4=Air;19,4=Duo;19,2=18 Pro;19,3=18 Pro Max;19,7=18 Pro Max";

    private final Runnable refresh = this::refresh;
    private final Locale locale = new Locale(PureStrings.currentLanguage());
    private boolean pairing;
    private boolean visible;
    private int error;
    private JSONObject report;
    private LinearLayout onlineView;
    private TextView onlineValue;
    private ChartView days;
    private ChartView hours;

    @Override
    public CharSequence getTitle() {
        return get("usage.menu.admin");
    }

    @Override
    public void onResume() {
        super.onResume();
        visible = true;
        refresh();
    }

    @Override
    public void onPause() {
        super.onPause();
        visible = false;
        AndroidUtilities.cancelRunOnUIThread(refresh);
    }

    private void refresh() {
        AndroidUtilities.cancelRunOnUIThread(refresh);
        if (!visible || !Usage.isPaired()) {
            return;
        }
        Usage.report((result, problem) -> {
            error = problem;
            if (result != null) {
                report = result;
            } else if (problem == Usage.NOT_PAIRED) {
                Usage.unpair();
                report = null;
            }
            update();
        });
        AndroidUtilities.runOnUIThread(refresh, REFRESH);
    }

    private void pair() {
        Prompt.show(this, get("usage.pair.header"), get("usage.pair.footer"), get("usage.pair.placeholder"), null, 20, false, code -> {
            if (code.trim().isEmpty() || pairing) {
                return;
            }
            pairing = true;
            error = 0;
            update();
            Usage.pair(code.trim(), problem -> {
                pairing = false;
                error = problem;
                update();
                refresh();
            });
        });
    }

    private static String problem(int error) {
        switch (error) {
            case Usage.WRONG_CODE:
                return get("usage.problem.wrongCode");
            case Usage.TOO_OFTEN:
                return get("usage.problem.tooOften");
            case Usage.NOT_PAIRED:
                return get("usage.problem.notPaired");
            default:
                return get("usage.problem.offline");
        }
    }

    @Override
    public void build(Rows rows) {
        final Context context = getParentActivity();
        if (context == null) {
            return;
        }
        if (!Usage.isPaired()) {
            rows.action(get(pairing ? "usage.pair.waiting" : "usage.pair.action"), null, this::pair).enabled(!pairing).icon(R.drawable.msg_permissions);
            rows.footer(get("usage.pair.footer"));
            if (error != 0) {
                rows.footer(problem(error));
            }
            return;
        }
        if (onlineView == null) {
            createViews(context);
        }
        onlineValue.setText(report == null ? "—" : number(report.optLong("online")));
        rows.view(onlineView);
        rows.footer(error != 0 ? problem(error) : report == null ? get("usage.online.loading") : get("usage.online.updated", "time", time(report.optDouble("time"))));
        if (report != null) {
            build(rows, report);
        }
        rows.action(get("usage.online.refresh"), null, this::refresh).icon(R.drawable.msg_retry);
        rows.action(get("usage.unpair.action"), null, () -> confirm(get("usage.unpair.title"), get("usage.unpair.text"), get("usage.unpair.action"), true, () -> {
            Usage.unpair();
            report = null;
            error = 0;
            update();
        })).red().icon(R.drawable.msg_delete);
    }

    private void build(Rows rows, JSONObject report) {
        rows.header(get("usage.people.header"));
        value(rows, get("usage.people.today"), count(report.optLong("today"), report.optInt("new_today")));
        value(rows, get("usage.people.week"), count(report.optLong("week"), report.optInt("new_week")));
        value(rows, get("usage.people.month"), number(report.optLong("month")));
        value(rows, get("usage.people.total"), number(report.optLong("total")));
        final JSONObject peak = report.optJSONObject("peak");
        if (peak != null) {
            value(rows, get("usage.people.peak"), number(peak.optLong("count")) + " · " + day(peak.optString("date")));
        }
        rows.footer(get("usage.people.footer"));

        chart(rows, days, get("usage.chart.days"), report.optJSONArray("days"), "active");
        chart(rows, hours, get("usage.chart.hours"), report.optJSONArray("hours"), "peak");
        for (String group : new String[]{"builds", "systems", "devices", "languages"}) {
            final JSONArray array = report.optJSONArray(group);
            if (array == null || array.length() == 0) {
                continue;
            }
            rows.header(get("usage.groups." + group));
            for (int i = 0; i < Math.min(LONGEST, array.length()); i++) {
                final JSONObject item = array.optJSONObject(i);
                if (item != null) {
                    value(rows, name(group, item.optString("platform"), item.optString("name")), number(item.optLong("count")));
                }
            }
            rows.gap();
        }
        final JSONObject server = report.optJSONObject("server");
        if (server != null) {
            rows.header(get("usage.server.header"));
            value(rows, get("usage.server.uptime"), duration(server.optLong("uptime")));
            value(rows, get("usage.server.size"), AndroidUtilities.formatFileSize(server.optLong("bytes")));
            rows.gap();
        }
    }

    private static void value(Rows rows, String title, String value) {
        rows.action(title, null, null).value(value);
    }

    private void chart(Rows rows, ChartView view, String title, JSONArray array, String key) {
        if (array == null || array.length() == 0) {
            return;
        }
        final ArrayList<ChartView.Bar> bars = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            final JSONObject item = array.optJSONObject(i);
            if (item != null) {
                bars.add(new ChartView.Bar(item.has("date") ? day(item.optString("date")) : time(item.optDouble("time")), item.optInt(key)));
            }
        }
        view.set(bars);
        rows.header(title);
        rows.view(view);
        rows.gap();
    }

    private void createViews(Context context) {
        onlineView = new LinearLayout(context);
        onlineView.setOrientation(LinearLayout.VERTICAL);
        onlineView.setPadding(0, AndroidUtilities.dp(12), 0, AndroidUtilities.dp(18));
        onlineValue = new TextView(context);
        onlineValue.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 48);
        onlineValue.setTypeface(AndroidUtilities.bold());
        onlineValue.setGravity(Gravity.CENTER);
        onlineValue.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, getResourceProvider()));
        onlineView.addView(onlineValue, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        final TextView title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, getResourceProvider()));
        title.setText(get("usage.online.title"));
        onlineView.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        days = new ChartView(context, getResourceProvider());
        hours = new ChartView(context, getResourceProvider());
    }

    private String number(long value) {
        return NumberFormat.getIntegerInstance(locale).format(value);
    }

    private String count(long value, int fresh) {
        return fresh == 0 ? number(value) : number(value) + " · " + get("usage.people.new", "count", fresh);
    }

    private String day(String text) {
        try {
            final Date date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(text);
            return date == null ? text : new SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMM"), locale).format(date);
        } catch (ParseException e) {
            return text;
        }
    }

    private String time(double seconds) {
        return new SimpleDateFormat("HH:mm", locale).format(new Date((long) (seconds * 1000)));
    }

    private static String duration(long seconds) {
        final int minutes = (int) (seconds / 60);
        if (minutes >= 24 * 60) {
            return LocaleController.formatPluralString("Days", minutes / (24 * 60)) + " " + LocaleController.formatPluralString("Hours", minutes / 60 % 24);
        }
        if (minutes >= 60) {
            return LocaleController.formatPluralString("Hours", minutes / 60) + " " + LocaleController.formatPluralString("Minutes", minutes % 60);
        }
        return LocaleController.formatPluralString("Minutes", minutes);
    }

    private String name(String group, String platform, String name) {
        final String system = "android".equals(platform) ? "Android" : "iOS";
        switch (group) {
            case "builds":
                return system + " · " + name;
            case "systems":
                return system + " " + name;
            case "devices":
                if (name.startsWith("iPhone")) {
                    for (String pair : IPHONES.split(";")) {
                        if (pair.startsWith(name.substring(6) + "=")) {
                            return "iPhone " + pair.substring(pair.indexOf('=') + 1);
                        }
                    }
                }
                return name;
            default: {
                final String language = new Locale(name).getDisplayLanguage(locale);
                return language.isEmpty() ? name : language.substring(0, 1).toUpperCase(locale) + language.substring(1);
            }
        }
    }
}
