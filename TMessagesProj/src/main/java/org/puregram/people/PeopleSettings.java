package org.puregram.people;

import org.puregram.core.Setting;

public final class PeopleSettings {

    public static final Setting.Bool records = new Setting.Bool("people.recordsHistory", true);
    public static final Setting.Bool showsNote = new Setting.Bool("people.showsNote", true);

    public static final Setting.Bool away = new Setting.Bool("away.enabled", true);
    public static final Setting.Str awayMinimum = new Setting.Str("away.minimumMinutes", "60");
    public static final Setting.Bool awayDeleted = new Setting.Bool("away.showsDeleted", true);
    public static final Setting.Bool awayEdited = new Setting.Bool("away.showsEdited", true);
    public static final Setting.Bool awayPeople = new Setting.Bool("away.showsPeople", true);
    static final Setting.Int leftAt = new Setting.Int("away.leftAt", 0);
    static final Setting.Int lastFrom = new Setting.Int("away.lastFrom", 0, true);
    static final Setting.Int lastTo = new Setting.Int("away.lastTo", 0, true);

    static {
        leftAt.exported = false;
        lastFrom.exported = false;
        lastTo.exported = false;
    }

    private PeopleSettings() {
    }
}
