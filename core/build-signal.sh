#!/usr/bin/env bash
# Builds Signal's own library (libsignal, AGPL-3.0) for arm64 Android into the folder given as $1.
# Needs: ANDROID_NDK_HOME, rustup, protoc, cmake, clang. The version has to be the one mautrix-signal was made for.
set -euo pipefail
version=v0.109.3
out=$(mkdir -p "$1" && cd "$1" && pwd)
if [ ! -f "$out/libsignal_ffi.a" ]; then
  src=${LIBSIGNAL_SRC:-$(mktemp -d)/libsignal}
  [ -d "$src" ] || GIT_LFS_SKIP_SMUDGE=1 git clone -q --depth 1 --branch "$version" https://github.com/signalapp/libsignal "$src"
  cd "$src"
  rustup target add aarch64-linux-android
  t=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64
  export ANDROID_NDK_ROOT=$ANDROID_NDK_HOME ANDROID_NDK=$ANDROID_NDK_HOME
  export CC_aarch64_linux_android=$t/bin/aarch64-linux-android26-clang CXX_aarch64_linux_android=$t/bin/aarch64-linux-android26-clang++ AR_aarch64_linux_android=$t/bin/llvm-ar
  export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$CC_aarch64_linux_android
  # the headers of NDK 30 want the Android version in the target
  export BINDGEN_EXTRA_CLANG_ARGS_aarch64_linux_android="--target=aarch64-linux-android26 --sysroot=$t/sysroot"
  export CARGO_PROFILE_RELEASE_DEBUG=false CARGO_PROFILE_RELEASE_OPT_LEVEL=s CARGO_PROFILE_RELEASE_LTO=thin CARGO_PROFILE_RELEASE_CODEGEN_UNITS=1
  cargo build -p libsignal-ffi --release --target aarch64-linux-android
  cp target/aarch64-linux-android/release/libsignal_ffi.a "$out/"
fi
# the C++ runtime goes into the core itself: the app does not carry libc++_shared.so
echo 'INPUT(-lc++_static -lc++abi)' > "$out/libc++.so"
