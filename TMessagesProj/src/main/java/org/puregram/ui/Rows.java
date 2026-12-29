package org.puregram.ui;

import org.puregram.core.Setting;
import org.telegram.messenger.Utilities;

import java.util.ArrayList;

public final class Rows {

    public final int account;
    public final ArrayList<Row> list = new ArrayList<>();

    public Rows(int account) {
        this.account = account;
    }

    private Row add(Row row) {
        list.add(row);
        return row;
    }

    public void header(CharSequence text) {
        add(new Row(Row.HEADER, text, null));
    }

    public void footer(CharSequence text) {
        add(new Row(Row.FOOTER, text, null));
    }

    public void gap() {
        footer(null);
    }

    public Row toggle(Setting.Bool setting, CharSequence title, CharSequence info) {
        final Row row = toggle(setting.get(account), title, info, value -> setting.set(account, value));
        row.setting = setting;
        return row;
    }

    public Row toggle(boolean checked, CharSequence title, CharSequence info, Utilities.Callback<Boolean> onToggle) {
        final Row row = new Row(Row.TOGGLE, title, info);
        row.checked = checked;
        row.onToggle = onToggle;
        return add(row);
    }

    public Row check(boolean checked, CharSequence title, CharSequence info, Runnable action) {
        final Row row = new Row(Row.CHECK, title, info);
        row.checked = checked;
        row.action = action;
        return add(row);
    }

    public Row link(CharSequence title, CharSequence info, Row.ScreenFactory screen) {
        final Row row = new Row(Row.LINK, title, info);
        row.screen = screen;
        return add(row);
    }

    public Row action(CharSequence title, CharSequence info, Runnable action) {
        final Row row = new Row(Row.ACTION, title, info);
        row.action = action;
        return add(row);
    }

    public Row choice(CharSequence title, CharSequence info, String[] options, int selected, Utilities.Callback<Integer> onSelect) {
        final Row row = new Row(Row.CHOICE, title, info);
        row.options = options;
        row.selected = selected;
        row.onSelect = onSelect;
        row.value = selected >= 0 && selected < options.length ? options[selected] : null;
        return add(row);
    }

    public Row choice(Setting.Int setting, CharSequence title, CharSequence info, String... options) {
        final Row row = choice(title, info, options, setting.get(account), value -> setting.set(account, value));
        row.setting = setting;
        return row;
    }

    public Row choice(Setting.Str setting, CharSequence title, CharSequence info, String[] values, String[] options) {
        int selected = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(setting.get(account))) {
                selected = i;
            }
        }
        final Row row = choice(title, info, options, selected, value -> setting.set(account, values[value]));
        row.setting = setting;
        return row;
    }

    public Row slider(Setting.Int setting, CharSequence title, int min, int max, int step, Utilities.CallbackReturn<Integer, CharSequence> format) {
        final Row row = new Row(Row.SLIDER, title, null);
        row.setting = setting;
        row.min = min;
        row.max = max;
        row.step = step;
        row.number = setting.get(account);
        row.format = format;
        row.onSelect = value -> setting.set(account, value);
        return add(row);
    }

    public Row slider(Setting.Num setting, CharSequence title, double min, double max, double step, Utilities.CallbackReturn<Double, CharSequence> format) {
        final Row row = new Row(Row.SLIDER, title, null);
        row.setting = setting;
        row.min = (int) Math.round(min / step);
        row.max = (int) Math.round(max / step);
        row.step = 1;
        row.number = (int) Math.round(setting.get(account) / step);
        row.format = value -> format.run(value * step);
        row.onSelect = value -> setting.set(account, value * step);
        return add(row);
    }

    public Row slider(double value, CharSequence title, double min, double max, double step, Utilities.CallbackReturn<Double, CharSequence> format, Utilities.Callback<Double> onChange) {
        final Row row = new Row(Row.SLIDER, title, null);
        row.min = (int) Math.round(min / step);
        row.max = (int) Math.round(max / step);
        row.step = 1;
        row.number = (int) Math.round(value / step);
        row.format = number -> format.run(number * step);
        row.onSelect = number -> onChange.run(number * step);
        return add(row);
    }

    public Row peer(long dialogId, CharSequence info, Runnable action) {
        final Row row = new Row(Row.PEER, null, info);
        row.dialogId = dialogId;
        row.action = action;
        return add(row);
    }

    public Row view(android.view.View view) {
        final Row row = new Row(Row.VIEW, null, null);
        row.view = view;
        return add(row);
    }
}
