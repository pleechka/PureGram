package org.puregram.ui;

import android.text.TextUtils;

import org.puregram.core.Setting;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;

public final class Row {

    public static final int HEADER = 0;
    public static final int FOOTER = 1;
    public static final int TOGGLE = 2;
    public static final int LINK = 3;
    public static final int ACTION = 4;
    public static final int CHOICE = 5;
    public static final int SLIDER = 6;
    public static final int PEER = 7;
    public static final int CHECK = 8;
    public static final int VIEW = 9;

    public interface ScreenFactory {
        BaseFragment create();
    }

    public final int kind;
    public CharSequence title;
    public CharSequence info;
    public CharSequence value;
    public String keywords;
    public int icon;
    public android.graphics.drawable.Drawable picture;
    public boolean glyph;
    public int iconTop;
    public int iconBottom;
    public boolean red;
    public boolean checked;
    public boolean enabled = true;
    public Setting<?> setting;
    public ScreenFactory screen;
    public Runnable action;
    public Runnable longAction;
    public Utilities.Callback<Boolean> onToggle;

    public String[] options;
    public int selected;
    public Utilities.Callback<Integer> onSelect;

    public int min;
    public int max;
    public int step;
    public int number;
    public Utilities.CallbackReturn<Integer, CharSequence> format;

    public long dialogId;
    public android.view.View view;

    Row(int kind, CharSequence title, CharSequence info) {
        this.kind = kind;
        this.title = title;
        this.info = info;
    }

    public Row icon(int icon) {
        this.icon = icon;
        return this;
    }

    public Row icon(int icon, int top, int bottom) {
        this.icon = icon;
        this.iconTop = top;
        this.iconBottom = bottom;
        return this;
    }

    public Row glyph(android.graphics.drawable.Drawable picture) {
        this.picture = picture;
        this.glyph = true;
        return this;
    }

    boolean hasPicture() {
        return picture != null && !glyph;
    }

    public Row value(CharSequence value) {
        this.value = value;
        return this;
    }

    public Row keywords(String keywords) {
        this.keywords = keywords;
        return this;
    }

    public Row red() {
        this.red = true;
        return this;
    }

    public Row enabled(boolean enabled) {
        this.enabled = enabled;
        return this;
    }

    public Row longAction(Runnable longAction) {
        this.longAction = longAction;
        return this;
    }

    boolean sameRow(Row other) {
        return kind == other.kind && dialogId == other.dialogId && setting == other.setting && view == other.view && TextUtils.equals(title, other.title) && TextUtils.equals(keywords, other.keywords);
    }

    boolean sameContent(Row other) {
        return sameRow(other) && checked == other.checked && enabled == other.enabled && red == other.red && icon == other.icon && picture == other.picture
            && selected == other.selected && TextUtils.equals(info, other.info) && TextUtils.equals(value, other.value);
    }
}
