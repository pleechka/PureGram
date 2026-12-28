load("@build_bazel_rules_swift//swift:swift.bzl", "swift_library")

swift_library(
    name = "ImageCompression",
    module_name = "ImageCompression",
    srcs = glob([
        "Sources/**/*.swift",
    ]) + [
        # PURE: outgoing photo size / quality / pixels (PGOutgoingImageHooks)
        "//PureGram/PGHooks:ImageCompressionHookSources",
    ],
    copts = [
        "-warnings-as-errors",
    ],
    deps = [
        "//submodules/MozjpegBinding:MozjpegBinding",
        # PURE: hook points
        "//PureGram/PGCore:PGCore",
    ],
    visibility = [
        "//visibility:public",
    ],
)
