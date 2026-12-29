#!/bin/bash
# Builds libpgxray.so (Xray-core, MPL-2.0) for arm64: proxycore/build.sh <folder of the NDK>
# Without it the app works, and the screen «Внутренние PROXY» says that the core is not built in.
set -euo pipefail

cd "$(dirname "$0")"
bin="$(echo "$1"/toolchains/llvm/prebuilt/*/bin)"
out="$PWD/../TMessagesProj/src/main/jniLibs/arm64-v8a"
mkdir -p "$out"

CGO_ENABLED=1 GOOS=android GOARCH=arm64 CC="$bin/aarch64-linux-android23-clang" \
    go build -buildmode=c-shared -trimpath \
    -ldflags="-s -w -buildid= -checklinkname=0 -extldflags=-Wl,-z,max-page-size=16384" \
    -o "$out/libpgxray.so" .
rm -f "$out/libpgxray.h"

symbols="$("$bin/llvm-nm" -D --defined-only "$out/libpgxray.so")"
for name in version lastError test start stop isRunning uplink downlink; do
    grep -q " Java_org_puregram_proxy_XrayCore_$name\$" <<< "$symbols" || { echo "error: $name is not exported" >&2; exit 1; }
done
ls -l "$out/libpgxray.so"
