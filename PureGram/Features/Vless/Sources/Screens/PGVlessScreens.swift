import Foundation
import UIKit
import Display
import SwiftSignalKit
import TelegramCore
import TelegramPresentationData
import AccountContext
import AlertUI
import PresentationDataUtils
import PGCore
import PGFeaturesShared

// Screens of «VPN по подписке»: servers and subscriptions (status, choice, ping), a new
// subscription, a subscription's settings.

enum PGVlessText {
    static func status(_ status: PGVlessStatus) -> String {
        switch status {
        case .off:
            return PGStrings.Vless.Status.off
        case .notBundled:
            return PGStrings.Vless.Status.notBundled
        case .noServer:
            return PGStrings.Vless.Status.noServer
        case .starting:
            return PGStrings.Vless.Status.starting
        case let .running(serverName):
            return PGStrings.Vless.Status.running(server: serverName)
        case let .unreachable(serverName):
            return PGStrings.Vless.Status.unreachable(server: serverName)
        case let .failed(failure):
            switch failure {
            case .loadFailed:
                return PGStrings.Vless.Status.loadFailed
            case .configInvalid:
                return PGStrings.Vless.Status.configInvalid
            case .startFailed:
                return PGStrings.Vless.Status.startFailed
            }
        }
    }

    static func error(_ error: PGVlessFetchError) -> String {
        return PGVlessText.error(code: PGVlessController.errorCode(error))
    }

    static func error(code: String) -> String {
        if code.hasPrefix("http:") {
            return PGStrings.Vless.Error.http(code: String(code.dropFirst("http:".count)))
        }
        switch code {
        case "invalidURL":
            return PGStrings.Vless.Error.invalidURL
        case "tooLarge":
            return PGStrings.Vless.Error.tooLarge
        case "empty":
            return PGStrings.Vless.Error.empty
        default:
            return PGStrings.Vless.Error.network
        }
    }

    static func bytes(_ value: Int64) -> String {
        return ByteCountFormatter.string(fromByteCount: value, countStyle: .file)
    }

    static func date(_ timestamp: Double) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: PGLocalization.shared.languageCode)
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter.string(from: Date(timeIntervalSince1970: timestamp))
    }

    static func interval(_ interval: PGVlessUpdateInterval) -> String {
        switch interval {
        case .provider:
            return PGStrings.Vless.Subscription.Interval.provider
        case .hours6:
            return PGStrings.Vless.Subscription.Interval.hours6
        case .hours12:
            return PGStrings.Vless.Subscription.Interval.hours12
        case .hours24:
            return PGStrings.Vless.Subscription.Interval.hours24
        case .manual:
            return PGStrings.Vless.Subscription.Interval.manual
        }
    }

    /// Usage, expiry, last refresh or its error — one info block under a subscription's header.
    static func subscriptionInfo(_ subscription: PGVlessSubscription) -> String {
        var lines: [String] = [PGStrings.Vless.Subscription.servers(count: subscription.servers.count)]
        if let usage = subscription.usage {
            let used = usage.upload + usage.download
            if usage.total > 0 {
                lines.append(PGStrings.Vless.Servers.usage(used: PGVlessText.bytes(used), total: PGVlessText.bytes(usage.total)))
            } else {
                lines.append(PGStrings.Vless.Servers.usageUnlimited(used: PGVlessText.bytes(used)))
            }
            if usage.expire > 0 {
                lines.append(PGStrings.Vless.Servers.expires(date: PGVlessText.date(Double(usage.expire))))
            }
        }
        if subscription.url == nil {
            lines.append(PGStrings.Vless.Servers.manual)
        } else if let error = subscription.lastError {
            lines.append(PGStrings.Vless.Error.lastRefresh(reason: PGVlessText.error(code: error)))
        } else if subscription.updatedAt > 0 {
            lines.append(PGStrings.Vless.Servers.updated(date: PGVlessText.date(subscription.updatedAt)))
        }
        return lines.joined(separator: "\n")
    }
}

func pgVlessMakeServersController(context: AccountContext) -> ViewController {
    PGVlessController.shared.attach(context: context)
    weak var weakController: ViewController?
    let push: (ViewController) -> Void = { controller in
        (weakController?.navigationController as? NavigationController)?.pushViewController(controller)
    }

    let model = combineLatest(queue: .mainQueue(),
        PGVlessStore.shared.subscriptionsSignal,
        PGVlessController.shared.status,
        PGVlessController.shared.pingResults,
        PGVlessController.shared.traffic(),
        PGSettingsStore.shared.revision,
        PGLocalization.shared.languageCodeSignal
    )
    |> map { subscriptions, status, pings, traffic, _, _ -> PGVlessScreenModel in
        var model = PGVlessScreenModel(title: PGStrings.Vless.Servers.title)
        let selectedId = PGVlessSettings.selectedServer.value

        var statusRows: [PGVlessRow] = [PGVlessRow(id: "status.header", kind: .header(PGStrings.Vless.Status.title))]
        // The same switch as in the menu: this screen is also reached from Telegram's proxy screen.
        let enabled = PGVlessSettings.enabled.value
        let canSwitch = enabled || (PGXrayCore.isBundled && !selectedId.isEmpty)
        statusRows.append(PGVlessRow(id: "status.enabled", kind: .toggle(title: PGStrings.Vless.Menu.enable, value: enabled, enabled: canSwitch)))
        model.toggle["status.enabled"] = { value in
            PGVlessSettings.enabled.set(value)
        }
        var statusText = PGVlessText.status(status)
        if let traffic {
            statusText += "\n" + PGStrings.Vless.Status.traffic(up: PGVlessText.bytes(traffic.uplink), down: PGVlessText.bytes(traffic.downlink))
        }
        if !selectedId.isEmpty && PGVlessStore.shared.server(id: selectedId) == nil, case let .running(serverName) = status {
            statusText += "\n" + PGStrings.Vless.Servers.removed(server: serverName)
        }
        statusRows.append(PGVlessRow(id: "status.text", kind: .info(statusText)))
        model.sections.append(statusRows)

        var actions: [PGVlessRow] = [PGVlessRow(id: "action.add", kind: .action(title: PGStrings.Vless.Servers.add, destructive: false, enabled: true))]
        model.tap["action.add"] = {
            push(pgVlessMakeAddController(context: context))
        }
        if !subscriptions.isEmpty {
            actions.append(PGVlessRow(id: "action.ping", kind: .action(title: PGStrings.Vless.Servers.ping, destructive: false, enabled: true)))
            model.tap["action.ping"] = {
                PGVlessController.shared.pingAll()
            }
            if subscriptions.contains(where: { $0.url != nil }) {
                actions.append(PGVlessRow(id: "action.refresh", kind: .action(title: PGStrings.Vless.Servers.refreshAll, destructive: false, enabled: true)))
                model.tap["action.refresh"] = {
                    for subscription in PGVlessStore.shared.subscriptions where subscription.url != nil {
                        let _ = PGVlessController.shared.refresh(subscriptionId: subscription.id).start()
                    }
                }
            }
        } else {
            actions.append(PGVlessRow(id: "action.empty", kind: .footer(PGStrings.Vless.Servers.empty)))
        }
        model.sections.append(actions)

        for subscription in subscriptions {
            var rows: [PGVlessRow] = [PGVlessRow(id: "sub.\(subscription.id).header", kind: .header(subscription.name.isEmpty ? PGStrings.Vless.Subscription.title : subscription.name))]
            for server in subscription.servers {
                let rowId = "server.\(subscription.id).\(server.id)"
                var label = server.proto.title
                if let ping = pings[server.id] {
                    label = ping >= 0 ? PGStrings.Vless.Servers.pingMs(ms: String(ping)) : PGStrings.Vless.Servers.pingFailed
                }
                rows.append(PGVlessRow(id: rowId, kind: .check(title: server.name, label: label, checked: server.id == selectedId)))
                let serverId = server.id
                model.tap[rowId] = {
                    PGVlessSettings.selectedServer.set(serverId)
                }
            }
            let settingsId = "sub.\(subscription.id).settings"
            rows.append(PGVlessRow(id: settingsId, kind: .disclosure(title: PGStrings.Vless.Servers.settings, label: "")))
            let subscriptionId = subscription.id
            model.tap[settingsId] = {
                push(pgVlessMakeSubscriptionController(context: context, subscriptionId: subscriptionId))
            }
            rows.append(PGVlessRow(id: "sub.\(subscription.id).info", kind: .footer(PGVlessText.subscriptionInfo(subscription))))
            model.sections.append(rows)
        }
        return model
    }
    let controller = pgVlessMakeListController(context: context, model: model)
    weakController = controller
    return controller
}

func pgVlessMakeAddController(context: AccountContext) -> ViewController {
    weak var weakController: ViewController?
    struct State: Equatable {
        var link = ""
        var name = ""
        var loading = false
        var error: String?
    }
    let state = ValuePromise(State(), ignoreRepeated: true)
    let stateValue = Atomic(value: State())
    let update: ((inout State) -> Void) -> Void = { f in
        state.set(stateValue.modify { current in
            var current = current
            f(&current)
            return current
        })
    }
    let addDisposable = MetaDisposable()

    let model = combineLatest(queue: .mainQueue(), state.get(), PGLocalization.shared.languageCodeSignal)
    |> map { state, _ -> PGVlessScreenModel in
        var model = PGVlessScreenModel(title: PGStrings.Vless.Add.title)
        model.sections.append([
            PGVlessRow(id: "link.header", kind: .header(PGStrings.Vless.Add.linkHeader)),
            PGVlessRow(id: "link", kind: .multilineInput(text: state.link, placeholder: PGStrings.Vless.Add.linkPlaceholder)),
            PGVlessRow(id: "link.footer", kind: .footer(PGStrings.Vless.Add.linkFooter))
        ])
        model.sections.append([
            PGVlessRow(id: "name.header", kind: .header(PGStrings.Vless.Add.nameHeader)),
            PGVlessRow(id: "name", kind: .input(text: state.name, placeholder: PGStrings.Vless.Add.namePlaceholder))
        ])
        var actionRows: [PGVlessRow] = [PGVlessRow(id: "add", kind: .action(title: state.loading ? PGStrings.Vless.Add.adding : PGStrings.Vless.Add.add, destructive: false, enabled: !state.loading && !state.link.isEmpty))]
        if let error = state.error {
            actionRows.append(PGVlessRow(id: "error", kind: .footer(PGStrings.Vless.Add.failed(reason: error))))
        }
        model.sections.append(actionRows)
        model.text["link"] = { value in
            update { $0.link = value }
        }
        model.text["name"] = { value in
            update { $0.name = value }
        }
        model.tap["add"] = {
            let current = stateValue.with { $0 }
            if current.loading || current.link.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                return
            }
            update {
                $0.loading = true
                $0.error = nil
            }
            addDisposable.set((PGVlessController.shared.addSubscription(input: current.link, name: current.name)
            |> deliverOnMainQueue).start(next: { subscription in
                if PGVlessSettings.selectedServer.value.isEmpty, let first = subscription.servers.first {
                    PGVlessSettings.selectedServer.set(first.id)
                }
                weakController?.dismiss()
            }, error: { error in
                update {
                    $0.loading = false
                    $0.error = PGVlessText.error(error)
                }
            }))
        }
        return model
    }
    let controller = pgVlessMakeListController(context: context, model: model)
    controller.navigationPresentation = .modal
    weakController = controller
    return controller
}

func pgVlessMakeSubscriptionController(context: AccountContext, subscriptionId: String) -> ViewController {
    weak var weakController: ViewController?
    // Text edits stay in the screen until «Готово»: no write per keystroke.
    let draftName = Atomic<String?>(value: nil)
    let draftURL = Atomic<String?>(value: nil)
    let refreshDisposable = MetaDisposable()

    let model = combineLatest(queue: .mainQueue(), PGVlessStore.shared.subscriptionsSignal, PGLocalization.shared.languageCodeSignal)
    |> map { subscriptions, _ -> PGVlessScreenModel in
        var model = PGVlessScreenModel(title: PGStrings.Vless.Subscription.title)
        guard let subscription = subscriptions.first(where: { $0.id == subscriptionId }) else {
            return model
        }
        model.sections.append([
            PGVlessRow(id: "name.header", kind: .header(PGStrings.Vless.Subscription.nameHeader)),
            PGVlessRow(id: "name", kind: .input(text: draftName.with { $0 } ?? subscription.name, placeholder: PGStrings.Vless.Add.namePlaceholder))
        ])
        model.text["name"] = { value in
            let _ = draftName.swap(value)
        }
        if let url = subscription.url {
            model.sections.append([
                PGVlessRow(id: "url.header", kind: .header(PGStrings.Vless.Subscription.urlHeader)),
                PGVlessRow(id: "url", kind: .multilineInput(text: draftURL.with { $0 } ?? url, placeholder: PGStrings.Vless.Add.linkPlaceholder))
            ])
            model.text["url"] = { value in
                let _ = draftURL.swap(value)
            }
            var intervalRows: [PGVlessRow] = [PGVlessRow(id: "interval.header", kind: .header(PGStrings.Vless.Subscription.intervalHeader))]
            for interval in PGVlessUpdateInterval.allCases {
                let rowId = "interval.\(interval.rawValue)"
                intervalRows.append(PGVlessRow(id: rowId, kind: .check(title: PGVlessText.interval(interval), label: "", checked: subscription.updateInterval == interval)))
                model.tap[rowId] = {
                    PGVlessController.shared.updateSubscription(id: subscriptionId, { $0.updateInterval = interval })
                }
            }
            intervalRows.append(PGVlessRow(id: "interval.footer", kind: .footer(PGStrings.Vless.Subscription.intervalFooter)))
            model.sections.append(intervalRows)
            model.sections.append([PGVlessRow(id: "refresh", kind: .action(title: PGStrings.Vless.Subscription.refresh, destructive: false, enabled: true))])
            model.tap["refresh"] = {
                refreshDisposable.set(PGVlessController.shared.refresh(subscriptionId: subscriptionId).start())
            }
        }
        model.sections.append([
            PGVlessRow(id: "delete", kind: .action(title: PGStrings.Vless.Subscription.delete, destructive: true, enabled: true)),
            PGVlessRow(id: "info", kind: .footer(PGVlessText.subscriptionInfo(subscription)))
        ])
        let name = subscription.name
        model.tap["delete"] = {
            let presentationData = context.sharedContext.currentPresentationData.with { $0 }
            let alert = textAlertController(context: context, title: nil, text: PGStrings.Vless.Subscription.deleteConfirm(name: name), actions: [
                TextAlertAction(type: .genericAction, title: presentationData.strings.Common_Cancel, action: {}),
                TextAlertAction(type: .destructiveAction, title: PGStrings.Vless.Subscription.delete, action: {
                    PGVlessController.shared.removeSubscription(id: subscriptionId)
                    let _ = weakController?.navigationController?.popViewController(animated: true)
                })
            ])
            weakController?.present(alert, in: .window(.root))
        }
        model.rightButton = (PGStrings.Vless.Subscription.save, {
            let name = draftName.swap(nil)
            let url = draftURL.swap(nil)
            var urlChanged = false
            PGVlessController.shared.updateSubscription(id: subscriptionId, { subscription in
                if let name {
                    subscription.name = name.trimmingCharacters(in: .whitespacesAndNewlines)
                }
                if let url, subscription.url != nil {
                    let trimmed = url.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !trimmed.isEmpty && trimmed != subscription.url {
                        subscription.url = trimmed
                        subscription.lastError = nil
                        urlChanged = true
                    }
                }
            })
            if urlChanged {
                refreshDisposable.set(PGVlessController.shared.refresh(subscriptionId: subscriptionId).start())
            }
            let _ = weakController?.navigationController?.popViewController(animated: true)
        })
        return model
    }
    let controller = pgVlessMakeListController(context: context, model: model)
    weakController = controller
    return controller
}
