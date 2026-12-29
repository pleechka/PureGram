package org.puregram.proxy;

import org.puregram.core.Setting;

import java.util.UUID;

public final class ProxyOptions {

    public static final Setting.Bool enabled = new Setting.Bool("vless.enabled", false);
    public static final Setting.Str selected = new Setting.Str("vless.selectedServer", "");
    public static final Setting.Bool sendHwid = new Setting.Bool("vless.sendHwid", false);
    public static final Setting.Bool bypassOnVpn = new Setting.Bool("networkSpoof.proxyBypassOnVpn", false);

    static final Setting.Str hwid = new Setting.Str("vless.hwid", "");
    static final Setting.Str user = new Setting.Str("vless.inboundUser", "");
    static final Setting.Str password = new Setting.Str("vless.inboundPassword", "");
    static final Setting.Int port = new Setting.Int("vless.localPort", 0);
    static final Setting.Bool previous = new Setting.Bool("vless.previousProxy", false);

    static {
        for (Setting<?> setting : new Setting<?>[]{hwid, user, password, port, previous}) {
            setting.exported = false;
        }
    }

    private ProxyOptions() {
    }

    static synchronized String installationId() {
        if (hwid.get().isEmpty()) {
            hwid.set(UUID.randomUUID().toString());
        }
        return hwid.get();
    }
}
