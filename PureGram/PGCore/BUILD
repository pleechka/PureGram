load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library", "swift_test")

# PureGram core: settings registry and storage, canonical keys, foreground tasks, logger, network
# helper, shared inbox, hook point container, strings runtime + generated accessors. No UIKit, and
# nothing above SwiftSignalKit: TelegramCore and the extensions depend on it.
swift_library(
    name = "PGCore",
    module_name = "PGCore",
    srcs = glob([
        "Sources/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
    ],
    visibility = [
        "//visibility:public",
    ],
)

# The parts of PGCore that need TelegramCore / Postbox types (AccountRecordId.pg, PeerId.pgKey,
# MessageId.pgKey, the proxy and account bridges). Compiled INTO TelegramCore:
# submodules/TelegramCore/BUILD lists this label in its srcs (FOUNDATION_SPEC §1.2, done by W1-2).
filegroup(
    name = "TelegramCoreBridgeSources",
    srcs = glob([
        "Bridge/TelegramCore/**/*.swift",
    ]),
    visibility = [
        "//visibility:public",
    ],
)

# Host (macOS) tests, like //submodules/MetalEngine:MetalPipelineCacheTests: PGCore's own sources are
# compiled into the test module (internal API is reachable without @testable), only SwiftSignalKit
# besides. Run with
#   ./build-input/bazel-9.2.0-darwin-arm64 test //PureGram/PGCore:PGCoreTests
# The string tools have their own tests: python3 PureGram/Strings/tests/test_tools.py
swift_test(
    name = "PGCoreTests",
    srcs = glob([
        "Sources/**/*.swift",
        "Tests/**/*.swift",
    ]),
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//submodules/SSignalKit/SwiftSignalKit:SwiftSignalKit",
    ],
)
