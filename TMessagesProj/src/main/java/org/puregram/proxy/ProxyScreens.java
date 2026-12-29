package org.puregram.proxy;

import static org.puregram.core.PureStrings.get;
import static org.puregram.core.PureStrings.plural;

import android.text.TextUtils;

import org.puregram.ui.Prompt;
import org.puregram.ui.PureScreen;
import org.puregram.ui.Rows;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;

import java.util.ArrayList;
import java.util.List;

public final class ProxyScreens {

    private ProxyScreens() {
    }

    private static boolean canSwitch() {
        return ProxyOptions.enabled.get() || XrayCore.isBundled() && !ProxyOptions.selected.get().isEmpty();
    }

    private static String stateText() {
        final ProxyServer server = Proxies.shown;
        switch (Proxies.state) {
            case NOT_BUNDLED:
                return get("vless.status.notBundled");
            case NO_SERVER:
                return get("vless.status.noServer");
            case STARTING:
                return get("vless.status.starting");
            case RUNNING:
                return get("vless.status.running", "server", server == null ? "" : server.name);
            case UNREACHABLE:
                return get("vless.status.unreachable", "server", server == null ? "" : server.name);
            case LOAD_FAILED:
                return get("vless.status.loadFailed");
            case CONFIG_INVALID:
                return get("vless.status.configInvalid");
            case START_FAILED:
                return get("vless.status.startFailed");
            default:
                return get("vless.status.off");
        }
    }

    private static String errorText(String code) {
        if (code.startsWith("http:")) {
            return get("vless.error.http", "code", code.substring(5));
        }
        switch (code) {
            case "invalidURL":
            case "tooLarge":
            case "empty":
                return get("vless.error." + code);
            default:
                return get("vless.error.network");
        }
    }

    private static String date(long millis) {
        return LocaleController.formatDateTime(millis / 1000, true);
    }

    private static String info(Subscription subscription) {
        final ArrayList<String> lines = new ArrayList<>();
        lines.add(plural("vless.subscription.servers", subscription.servers.size()));
        if (subscription.used >= 0) {
            final String used = AndroidUtilities.formatFileSize(subscription.used);
            lines.add(subscription.total > 0 ? get("vless.servers.usage", "used", used, "total", AndroidUtilities.formatFileSize(subscription.total)) : get("vless.servers.usageUnlimited", "used", used));
        }
        if (subscription.expire > 0) {
            lines.add(get("vless.servers.expires", "date", date(subscription.expire * 1000)));
        }
        if (subscription.url.isEmpty()) {
            lines.add(get("vless.servers.manual"));
        } else if (!subscription.error.isEmpty()) {
            lines.add(get("vless.error.lastRefresh", "reason", errorText(subscription.error)));
        } else if (subscription.updatedAt > 0) {
            lines.add(get("vless.servers.updated", "date", date(subscription.updatedAt)));
        }
        return TextUtils.join("\n", lines);
    }

    private static String title(Subscription subscription) {
        return subscription.name.isEmpty() ? get("vless.subscription.title") : subscription.name;
    }

    private abstract static class Live extends PureScreen {

        private final Runnable changed = this::update;

        @Override
        public boolean onFragmentCreate() {
            Proxies.listen(changed);
            ProxyStore.listen(changed);
            return super.onFragmentCreate();
        }

        @Override
        public void onFragmentDestroy() {
            Proxies.unlisten(changed);
            ProxyStore.unlisten(changed);
            super.onFragmentDestroy();
        }
    }

    public static class Main extends Live {

        @Override
        public CharSequence getTitle() {
            return get("menu.tab.more.vpn");
        }

        @Override
        public void build(Rows rows) {
            final ProxyServer server = ProxyStore.server(ProxyOptions.selected.get());
            rows.toggle(ProxyOptions.enabled, get("vless.menu.enable"), get("vless.menu.enableInfo")).keywords(get("vless.menu.keywords")).enabled(canSwitch());
            rows.link(get("vless.menu.servers"), get("vless.menu.serversInfo"), Servers::new).keywords(get("vless.menu.keywords"))
                .value(server == null ? get("vless.menu.noServer") : server.name);
            rows.footer(stateText());
            rows.toggle(ProxyOptions.bypassOnVpn, get("vless.menu.bypass"), get("vless.menu.bypassInfo"));
            rows.toggle(ProxyOptions.sendHwid, get("vless.menu.hwid"), get("vless.menu.hwidInfo"));
            rows.footer(get("vless.menu.footer"));
        }
    }

    public static class Servers extends Live {

        private long up = -1;
        private long down = -1;
        private boolean visible;
        private final Runnable poll = this::poll;

        @Override
        public CharSequence getTitle() {
            return get("vless.servers.title");
        }

        @Override
        public void onResume() {
            super.onResume();
            visible = true;
            poll();
        }

        @Override
        public void onPause() {
            super.onPause();
            visible = false;
            AndroidUtilities.cancelRunOnUIThread(poll);
        }

        private void poll() {
            Proxies.traffic((sent, received) -> {
                if (sent != up || received != down) {
                    up = sent;
                    down = received;
                    update();
                }
                AndroidUtilities.cancelRunOnUIThread(poll);
                if (visible) {
                    AndroidUtilities.runOnUIThread(poll, 2000);
                }
            });
        }

        @Override
        public void build(Rows rows) {
            final List<Subscription> subscriptions = ProxyStore.all();
            final String selected = ProxyOptions.selected.get();
            rows.header(get("vless.status.title"));
            rows.toggle(ProxyOptions.enabled, get("vless.menu.enable"), null).enabled(canSwitch());
            final StringBuilder status = new StringBuilder(stateText());
            if (up >= 0 && ProxyOptions.enabled.get()) {
                status.append('\n').append(get("vless.status.traffic", "up", AndroidUtilities.formatFileSize(up), "down", AndroidUtilities.formatFileSize(down)));
            }
            if (Proxies.state == Proxies.State.RUNNING && Proxies.shown != null && ProxyStore.server(selected) == null) {
                status.append('\n').append(get("vless.servers.removed", "server", Proxies.shown.name));
            }
            rows.footer(status);

            rows.action(get("vless.servers.add"), null, this::add).icon(R.drawable.msg_add);
            boolean remote = false;
            for (Subscription subscription : subscriptions) {
                remote |= !subscription.url.isEmpty();
            }
            if (!subscriptions.isEmpty()) {
                rows.action(get("vless.servers.ping"), null, Proxies::pingAll).icon(R.drawable.msg_speed);
            }
            if (remote) {
                rows.action(get("vless.servers.refreshAll"), null, () -> {
                    for (Subscription subscription : ProxyStore.all()) {
                        Proxies.refresh(subscription.id, true);
                    }
                }).icon(R.drawable.msg_retry);
            }
            rows.footer(subscriptions.isEmpty() ? get("vless.servers.empty") : null);

            for (Subscription subscription : subscriptions) {
                rows.header(title(subscription));
                for (ProxyServer server : subscription.servers) {
                    final Integer ping = Proxies.pingOf(server.id);
                    final String label = ping == null ? server.title() : ping < 0 ? get("vless.servers.pingFailed") : get("vless.servers.pingMs", "ms", String.valueOf(ping));
                    rows.check(server.id.equals(selected), server.name, label, () -> ProxyOptions.selected.set(server.id));
                }
                rows.link(get("vless.servers.settings"), null, () -> new Edit(subscription.id));
                rows.footer(info(subscription));
            }
        }

        private void add() {
            Prompt.show(this, get("vless.add.title"), get("vless.add.linkFooter"), get("vless.add.linkPlaceholder"), null, 0, true, input -> {
                if (TextUtils.isEmpty(input.trim()) || getParentActivity() == null) {
                    return;
                }
                final AlertDialog progress = new AlertDialog(getParentActivity(), AlertDialog.ALERT_TYPE_SPINNER);
                progress.setCanCancel(false);
                progress.showDelayed(300);
                Proxies.add(input, (subscription, error) -> {
                    progress.dismiss();
                    if (subscription == null) {
                        toast(get("vless.add.failed", "reason", errorText(error)));
                    } else if (ProxyStore.server(ProxyOptions.selected.get()) == null) {
                        ProxyOptions.selected.set(subscription.servers.get(0).id);
                    }
                });
            });
        }
    }

    static final class Edit extends Live {

        private final String id;

        Edit(String id) {
            this.id = id;
        }

        @Override
        public CharSequence getTitle() {
            return get("vless.subscription.title");
        }

        @Override
        public void build(Rows rows) {
            final Subscription subscription = ProxyStore.find(id);
            if (subscription == null) {
                return;
            }
            rows.action(get("vless.subscription.nameHeader"), null, () -> edit(get("vless.subscription.nameHeader"), subscription.name, 64, name -> ProxyStore.edit(id, copy -> copy.name = name))).value(subscription.name);
            if (!subscription.url.isEmpty()) {
                rows.action(get("vless.subscription.urlHeader"), subscription.url, () -> edit(get("vless.subscription.urlHeader"), subscription.url, 0, url -> {
                    if (!url.isEmpty() && !url.equals(subscription.url)) {
                        ProxyStore.edit(id, copy -> {
                            copy.url = url;
                            copy.error = "";
                        });
                        Proxies.refresh(id, true);
                    }
                }));
            }
            rows.gap();
            if (!subscription.url.isEmpty()) {
                rows.header(get("vless.subscription.intervalHeader"));
                for (String interval : Subscription.INTERVALS) {
                    rows.check(interval.equals(subscription.interval), get("vless.subscription.interval." + interval), null, () -> ProxyStore.edit(id, copy -> copy.interval = interval));
                }
                rows.footer(get("vless.subscription.intervalFooter"));
                rows.action(get("vless.subscription.refresh"), null, () -> Proxies.refresh(id, true)).icon(R.drawable.msg_retry);
            }
            rows.action(get("vless.subscription.delete"), null, () -> confirm(get("vless.subscription.delete"), get("vless.subscription.deleteConfirm", "name", title(subscription)), get("vless.subscription.delete"), true, () -> {
                ProxyStore.remove(id);
                finishFragment();
            })).icon(R.drawable.msg_delete).red();
            rows.footer(info(subscription));
        }

        private void edit(String title, String value, int limit, Utilities.Callback<String> done) {
            Prompt.show(this, title, null, value, value, limit, false, text -> done.run(text.trim()));
        }
    }
}
