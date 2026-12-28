#!/usr/bin/env python3
"""Names of the app's functions for the reports of «Замер плавности» (a Mac with Xcode).

make-symbols.py <folder with .dSYM> <.app from the .ipa> <output .zip>

Release binaries carry no names. This takes them from the debug symbols of the same build, one list for
each of the app's own binaries, named by the binary's UUID, which a report carries too.
"""
import gzip, pathlib, re, subprocess, sys, zipfile

BINARIES = ["Telegram", "TelegramUIFramework", "TelegramCoreFramework", "WidgetRuntimeFramework"]


def run(*command, **options):
    return subprocess.run(command, check=True, stdout=subprocess.PIPE, **options).stdout


def uuid(path):
    match = re.search(rb"UUID: ([0-9A-F-]{36}) \(arm64\)", run("xcrun", "dwarfdump", "--uuid", str(path)))
    return match.group(1).decode() if match else None


def text_address(path):
    lines = run("xcrun", "otool", "-l", str(path)).decode().split("segname __TEXT\n")
    return int(re.search(r"vmaddr (0x[0-9a-f]+)", lines[1]).group(1), 16)


def main():
    folder, app, output = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), pathlib.Path(sys.argv[3])
    shipped = {}
    for name in BINARIES:
        path = app / "Frameworks" / f"{name}.framework" / name
        path = path if path.exists() else app / name
        if path.exists():
            shipped[uuid(path)] = (name, path)
    found = set()
    with zipfile.ZipFile(output, "w", zipfile.ZIP_STORED) as archive:
        for path in sorted(folder.glob("**/*.dSYM/Contents/Resources/DWARF/*")):
            identifier = uuid(path)
            if identifier not in shipped or identifier in found:
                continue
            found.add(identifier)
            name, binary = shipped[identifier]
            base = text_address(binary)
            symbols = run("xcrun", "nm", "-n", "-arch", "arm64", str(path))
            symbols = run("xcrun", "swift-demangle", "--simplified", "--compact", input=symbols).decode("utf-8", "replace")
            lines = [f"# {name} {identifier}"]
            for line in symbols.splitlines():
                parts = line.split(" ", 2)
                # t, T: code. Addresses are written as offsets from the binary's start, as in a report.
                if len(parts) == 3 and parts[1] in "tT" and parts[0].strip():
                    lines.append(f"{int(parts[0], 16) - base:x} {parts[2]}")
            archive.writestr(f"{name}-{identifier}.txt.gz", gzip.compress("\n".join(lines).encode(), 6))
            print(f"{name} {identifier}: {len(lines) - 1} functions")
    missing = [shipped[identifier][0] for identifier in shipped if identifier not in found]
    if missing:
        sys.exit("no debug symbols for " + ", ".join(missing))


main()
