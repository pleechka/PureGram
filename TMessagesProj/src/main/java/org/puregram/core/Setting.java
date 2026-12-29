package org.puregram.core;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public abstract class Setting<T> {

    public interface Observer {
        void onSettingChanged(Setting<?> setting);
    }

    private static final Map<String, Setting<?>> all = Collections.synchronizedMap(new LinkedHashMap<>());
    private static final CopyOnWriteArrayList<Observer> observers = new CopyOnWriteArrayList<>();
    private static volatile SharedPreferences preferences;

    public final String key;
    public final T def;
    public final boolean perAccount;
    public boolean exported = true;

    private final ConcurrentHashMap<Long, T> cache = new ConcurrentHashMap<>();

    protected Setting(String key, T def, boolean perAccount) {
        this.key = key;
        this.def = def;
        this.perAccount = perAccount;
        all.put(key, this);
    }

    public static SharedPreferences prefs() {
        SharedPreferences result = preferences;
        if (result == null) {
            synchronized (Setting.class) {
                result = preferences;
                if (result == null) {
                    preferences = result = ApplicationLoader.applicationContext.getSharedPreferences("puregram", Context.MODE_PRIVATE);
                }
            }
        }
        return result;
    }

    public static Collection<Setting<?>> all() {
        synchronized (all) {
            return new java.util.ArrayList<>(all.values());
        }
    }

    public static Setting<?> find(String key) {
        return all.get(key);
    }

    public static void observe(Observer observer) {
        observers.addIfAbsent(observer);
    }

    public static void unobserve(Observer observer) {
        observers.remove(observer);
    }

    protected abstract T read(SharedPreferences prefs, String fullKey);

    protected abstract void write(SharedPreferences.Editor editor, String fullKey, T value);

    public abstract Object toJson(T value);

    public abstract T fromJson(Object value);

    private String fullKey(long userId) {
        return perAccount ? "u" + userId + "." + key : key;
    }

    public T getFor(long userId) {
        final long owner = perAccount ? userId : 0;
        T value = cache.get(owner);
        if (value == null) {
            final String fullKey = fullKey(owner);
            final SharedPreferences prefs = prefs();
            try {
                value = prefs.contains(fullKey) ? read(prefs, fullKey) : def;
            } catch (ClassCastException e) {
                value = def;
            }
            cache.put(owner, value);
        }
        return value;
    }

    public void setFor(long userId, T value) {
        final long owner = perAccount ? userId : 0;
        if (value == null || value.equals(getFor(owner))) {
            return;
        }
        cache.put(owner, value);
        final SharedPreferences.Editor editor = prefs().edit();
        if (value.equals(def)) {
            editor.remove(fullKey(owner));
        } else {
            write(editor, fullKey(owner), value);
        }
        editor.apply();
        for (Observer observer : observers) {
            observer.onSettingChanged(this);
        }
    }

    public T get(int account) {
        return getFor(perAccount ? UserConfig.getInstance(account).getClientUserId() : 0);
    }

    public T get() {
        return get(UserConfig.selectedAccount);
    }

    public void set(int account, T value) {
        setFor(perAccount ? UserConfig.getInstance(account).getClientUserId() : 0, value);
    }

    public void set(T value) {
        set(UserConfig.selectedAccount, value);
    }

    public boolean isChanged(int account) {
        return !get(account).equals(def);
    }

    public void resetFor(long userId) {
        setFor(userId, def);
    }

    public void reset(int account) {
        set(account, def);
    }

    static void forgetCached() {
        for (Setting<?> setting : all()) {
            setting.cache.clear();
        }
        for (Observer observer : observers) {
            observer.onSettingChanged(null);
        }
    }

    public static <T> boolean setJson(Setting<T> setting, long userId, Object value, boolean apply) {
        final T parsed = setting.fromJson(value);
        if (parsed == null || parsed.equals(setting.getFor(userId))) {
            return false;
        }
        if (apply) {
            setting.setFor(userId, parsed);
        }
        return true;
    }

    public Object jsonFor(long userId) {
        return toJson(getFor(userId));
    }

    public static final class Bool extends Setting<Boolean> {
        public Bool(String key, boolean def) {
            this(key, def, false);
        }

        public Bool(String key, boolean def, boolean perAccount) {
            super(key, def, perAccount);
        }

        public void toggle(int account) {
            set(account, !get(account));
        }

        @Override
        protected Boolean read(SharedPreferences prefs, String fullKey) {
            return prefs.getBoolean(fullKey, def);
        }

        @Override
        protected void write(SharedPreferences.Editor editor, String fullKey, Boolean value) {
            editor.putBoolean(fullKey, value);
        }

        @Override
        public Object toJson(Boolean value) {
            return value;
        }

        @Override
        public Boolean fromJson(Object value) {
            return value instanceof Boolean ? (Boolean) value : null;
        }
    }

    public static final class Int extends Setting<Integer> {
        public Int(String key, int def) {
            this(key, def, false);
        }

        public Int(String key, int def, boolean perAccount) {
            super(key, def, perAccount);
        }

        @Override
        protected Integer read(SharedPreferences prefs, String fullKey) {
            return prefs.getInt(fullKey, def);
        }

        @Override
        protected void write(SharedPreferences.Editor editor, String fullKey, Integer value) {
            editor.putInt(fullKey, value);
        }

        @Override
        public Object toJson(Integer value) {
            return value;
        }

        @Override
        public Integer fromJson(Object value) {
            return value instanceof Number ? ((Number) value).intValue() : null;
        }
    }

    public static final class Num extends Setting<Double> {
        public Num(String key, double def) {
            super(key, def, false);
        }

        public float value() {
            return get().floatValue();
        }

        @Override
        protected Double read(SharedPreferences prefs, String fullKey) {
            try {
                return Double.parseDouble(prefs.getString(fullKey, ""));
            } catch (NumberFormatException e) {
                return def;
            }
        }

        @Override
        protected void write(SharedPreferences.Editor editor, String fullKey, Double value) {
            editor.putString(fullKey, String.valueOf(value));
        }

        @Override
        public Object toJson(Double value) {
            return value;
        }

        @Override
        public Double fromJson(Object value) {
            return value instanceof Number ? ((Number) value).doubleValue() : null;
        }
    }

    public static final class Str extends Setting<String> {
        public Str(String key, String def) {
            this(key, def, false);
        }

        public Str(String key, String def, boolean perAccount) {
            super(key, def, perAccount);
        }

        @Override
        protected String read(SharedPreferences prefs, String fullKey) {
            return prefs.getString(fullKey, def);
        }

        @Override
        protected void write(SharedPreferences.Editor editor, String fullKey, String value) {
            editor.putString(fullKey, value);
        }

        @Override
        public Object toJson(String value) {
            return value;
        }

        @Override
        public String fromJson(Object value) {
            return value instanceof String ? (String) value : null;
        }
    }

    public static final class LongSet extends Setting<Set<Long>> {
        public LongSet(String key, boolean perAccount) {
            super(key, Collections.emptySet(), perAccount);
        }

        public boolean contains(int account, long value) {
            final Set<Long> set = get(account);
            return !set.isEmpty() && set.contains(value);
        }

        public void put(int account, long value, boolean present) {
            final Set<Long> set = new HashSet<>(get(account));
            if (present ? set.add(value) : set.remove(value)) {
                set(account, Collections.unmodifiableSet(set));
            }
        }

        @Override
        protected Set<Long> read(SharedPreferences prefs, String fullKey) {
            return parse(prefs.getString(fullKey, ""));
        }

        @Override
        protected void write(SharedPreferences.Editor editor, String fullKey, Set<Long> value) {
            editor.putString(fullKey, android.text.TextUtils.join(",", value));
        }

        private static Set<Long> parse(String text) {
            final Set<Long> set = new HashSet<>();
            for (String part : text.split(",")) {
                try {
                    if (!part.isEmpty()) {
                        set.add(Long.parseLong(part));
                    }
                } catch (NumberFormatException ignore) {
                }
            }
            return Collections.unmodifiableSet(set);
        }

        @Override
        public Object toJson(Set<Long> value) {
            return new org.json.JSONArray(value);
        }

        @Override
        public Set<Long> fromJson(Object value) {
            if (!(value instanceof org.json.JSONArray)) {
                return null;
            }
            final org.json.JSONArray array = (org.json.JSONArray) value;
            final Set<Long> set = new HashSet<>();
            for (int i = 0; i < array.length(); i++) {
                final long peer = array.opt(i) instanceof String ? Peers.fromKey(array.optString(i)) : array.optLong(i);
                if (peer != 0) {
                    set.add(peer);
                }
            }
            return Collections.unmodifiableSet(set);
        }
    }

    public static final class Json extends Setting<String> {
        public Json(String key, boolean perAccount) {
            super(key, "", perAccount);
        }

        public org.json.JSONArray array(int account) {
            try {
                return new org.json.JSONArray(get(account));
            } catch (org.json.JSONException e) {
                return new org.json.JSONArray();
            }
        }

        public org.json.JSONObject object(int account) {
            try {
                return new org.json.JSONObject(get(account));
            } catch (org.json.JSONException e) {
                return new org.json.JSONObject();
            }
        }

        public void put(int account, org.json.JSONArray value) {
            set(account, value.length() == 0 ? "" : value.toString());
        }

        public void put(int account, org.json.JSONObject value) {
            set(account, value.length() == 0 ? "" : value.toString());
        }

        @Override
        protected String read(SharedPreferences prefs, String fullKey) {
            return prefs.getString(fullKey, def);
        }

        @Override
        protected void write(SharedPreferences.Editor editor, String fullKey, String value) {
            editor.putString(fullKey, value);
        }

        @Override
        public Object toJson(String value) {
            try {
                return value.isEmpty() ? new org.json.JSONArray() : new org.json.JSONTokener(value).nextValue();
            } catch (org.json.JSONException e) {
                return new org.json.JSONArray();
            }
        }

        @Override
        public String fromJson(Object value) {
            if (value instanceof org.json.JSONArray) {
                return ((org.json.JSONArray) value).length() == 0 ? "" : value.toString();
            }
            return value instanceof org.json.JSONObject ? ((org.json.JSONObject) value).length() == 0 ? "" : value.toString() : null;
        }
    }
}
