#!/usr/bin/env python3
"""Reads a report of «Замер плавности».

read-report.py <report.json> [symbols.zip ...] [--top N] [--stacks N]

Prints how smooth each screen was, which functions the late frames were spent in and the longest hitches
with what the main thread was doing. Without the symbols of the build (the draft release's
«...-symbols.zip») the app's own functions stay numbers.
"""
import argparse, bisect, collections, gzip, json, zipfile

CARRIERS = ("libobjc", "libsystem", "libdispatch", "libswift", "libc++", "libdyld", "dyld")
MOTIONS = ["launch", "opening", "scroll", "finger", "settling", "idle"]


class Symbols:
    def __init__(self, archives):
        self.archives, self.tables, self.missing = [zipfile.ZipFile(path) for path in archives], {}, set()

    def table(self, uuid):
        if uuid not in self.tables:
            self.tables[uuid] = None
            for archive in self.archives:
                for name in archive.namelist():
                    if name.endswith(f"-{uuid}.txt.gz"):
                        offsets, names = [], []
                        for line in gzip.decompress(archive.read(name)).decode().splitlines()[1:]:
                            offset, _, symbol = line.partition(" ")
                            offsets.append(int(offset, 16))
                            names.append(symbol)
                        self.tables[uuid] = (offsets, names)
        return self.tables[uuid]

    def name(self, image, offset):
        table = self.table(image["uuid"])
        if not table:
            self.missing.add(f"{image['name']} {image['uuid']}")
            return None
        index = bisect.bisect_right(table[0], offset) - 1
        return table[1][index] if index >= 0 else None


class Recording:
    def __init__(self, data, symbols):
        self.data, self.symbols, self.cache = data, symbols, {}
        self.table = data["stacks"]

    def frame(self, index, innermost):
        """(library, function). A return address belongs to the call before it."""
        key = (index, innermost)
        if key not in self.cache:
            image, offset = self.table["frames"][index]
            if image < 0:
                self.cache[key] = ("?", hex(offset))
            else:
                image = self.table["images"][image]
                name = self.table["names"].get(str(index)) or self.symbols.name(image, offset if innermost else offset - 1)
                self.cache[key] = (image["name"], name or f"+{offset:#x}")
        return self.cache[key]

    def stack(self, index):
        return [self.frame(frame, position == 0) for position, frame in enumerate(self.table["stacks"][index])]


def is_app(library):
    return library in ("Telegram", "TelegramUIFramework", "TelegramCoreFramework", "WidgetRuntimeFramework") or library == APP


def table(rows, header):
    rows = [header] + [[str(cell) for cell in row] for row in rows]
    widths = [max(len(row[i]) for row in rows) for i in range(len(header))]
    for row in rows:
        print("  " + "  ".join(cell.ljust(width) if i == 0 else cell.rjust(width) for i, (cell, width) in enumerate(zip(row, widths))))


def merged_stats(recordings):
    result = {}
    for recording in recordings:
        for stats in recording.data["stats"]:
            target = result.setdefault((stats["screen"], stats["motion"]), collections.Counter())
            for key, value in stats.items():
                if isinstance(value, (int, float)):
                    target[key] = max(target[key], value) if key.startswith("worst") else target[key] + value
            for rate, time in stats["rates"].items():
                target["rate" + rate] += time
    return result


def main():
    global APP
    parser = argparse.ArgumentParser()
    parser.add_argument("report")
    parser.add_argument("symbols", nargs="*")
    parser.add_argument("--top", type=int, default=15)
    parser.add_argument("--stacks", type=int, default=12)
    parser.add_argument("--app", default="", help="name of the app's binary, when it is not Telegram's")
    options = parser.parse_args()
    APP = options.app
    report = json.load(open(options.report, encoding="utf-8"))
    symbols = Symbols(options.symbols)
    recordings = [Recording(data, symbols) for data in report["recordings"]]

    for recording in recordings:
        data, launch = recording.data, recording.data.get("launch")
        text = f"build {data['build']} · {data['device']} · iOS {data['system']} · {data['maximumRate']} Hz · {data['foreground']:.0f} s on the screen"
        if launch:
            text += f" · launch: modules {launch['toModules']:.0f}, root {launch.get('toRoot') or 0:.0f}, first frame {launch.get('toFrame') or 0:.0f} ms"
        print(text)

    print("\nBY SCREEN (hitch: ms late per second of motion; under 5 smooth, from 10 bad)")
    rows = []
    for (screen, motion), stats in sorted(merged_stats(recordings).items(), key=lambda item: -item[1]["late"]):
        time = stats["time"]
        rows.append([
            screen, motion, f"{time:.1f}", f"{stats['late'] * 1000 / time:.1f}" if time else "-", stats["hitches"], stats["visible"],
            f"{stats['worst'] * 1000:.0f}", f"{stats['mainCPU'] / time * 100:.0f}" if time else "-", f"{stats['processCPU'] / time * 100:.0f}" if time else "-",
            f"{stats['touchDelay'] / stats['touches'] * 1000:.1f}" if stats["touches"] else "-",
            " ".join(f"{key[4:]}:{value / time * 100:.0f}%" for key, value in sorted(stats.items(), key=lambda item: -item[1]) if key.startswith("rate") and time and value / time > 0.02)
        ])
    table(rows, ["screen", "motion", "sec", "hitch", "all", "visible", "worst ms", "main %", "app %", "touch ms", "rate"])

    # Every sample counts once for the innermost function of the app (whose work it is) and once for each
    # function above it (who asked for it).
    own, total, libraries = (collections.defaultdict(collections.Counter) for _ in range(3))
    for recording in recordings:
        for key, entries in recording.table["profile"].items():
            for index, count in entries:
                stack = recording.stack(index)
                library = next((library for library, _ in stack if not library.startswith(CARRIERS)), stack[0][0])
                libraries[key][library] += count
                names = [name for library, name in stack if is_app(library)]
                own[key][names[0] if names else f"[{library}] {stack[0][1]}"] += count
                for name in set(names):
                    total[key][name] += count
    for key in sorted(own, key=lambda key: -sum(own[key].values())):
        count = sum(own[key].values())
        print(f"\n{key}: {count} samples; " + ", ".join(f"{name} {value * 100 / count:.0f}%" for name, value in libraries[key].most_common(6)))
        print("  innermost function of the app")
        for name, value in own[key].most_common(options.top):
            print(f"  {value * 100 / count:5.1f}%  {name[:170]}")
        print("  with everything it calls")
        for name, value in total[key].most_common(options.top):
            print(f"  {value * 100 / count:5.1f}%  {name[:170]}")

    print("\nLONGEST")
    longest = sorted(((hitch, recording) for recording in recordings for hitch in recording.data["hitches"]), key=lambda item: -item[0]["length"])
    for hitch, recording in longest[:options.stacks]:
        origin = f" (from {hitch['from']})" if hitch.get("from") else ""
        waiting = f", waiting in {hitch['waiting']} of {hitch['samples']} samples" if hitch["samples"] else ""
        if hitch.get("busy") is not None:
            waiting += f", turns {hitch['busy']:.0f} ms"
        if hitch.get("clockPause") is not None:
            held = "the system held the picture" if hitch["clockPause"] > hitch["length"] * 0.6 else "only the main loop was late"
            waiting += f", second clock paused {hitch['clockPause']:.0f} ms: {held}"
        if hitch.get("layers"):
            waiting += ", " + " ".join(f"{key} {value}" for key, value in sorted(hitch["layers"].items()))
        print(f"\n  {hitch['length']:.0f} ms at {hitch['at']:.1f} s · {hitch['screen']}{origin} · {hitch['motion']} · main {hitch['mainCPU']:.0f} ms{waiting} · heat {hitch['thermal']}{' · low power' if hitch['lowPower'] else ''} · {hitch['memory']} MB")
        for index, count in hitch["stacks"][:2]:
            print(f"    {count}×")
            shown = 0
            for position, (library, name) in enumerate(recording.stack(index)):
                if position < 3 or is_app(library):
                    print(f"      {library}  {name[:150]}")
                    shown += 1
                if shown > 14:
                    break

    for metrics in report.get("metrics", []):
        print(f"\niOS, {metrics.get('timeStampBegin')} – {metrics.get('timeStampEnd')}")
        for key in ("animationMetrics", "applicationResponsivenessMetrics", "applicationLaunchMetrics", "gpuMetrics"):
            if key in metrics:
                print(f"  {key}: {json.dumps(metrics[key], ensure_ascii=False)[:700]}")
    if symbols.missing:
        print("\nno names for: " + ", ".join(sorted(symbols.missing)))


main()
