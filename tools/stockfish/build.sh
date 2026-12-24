#!/usr/bin/env bash
# Builds the Stockfish 11 chess engine for Chess, unmodified, from the source archive that ships in the app.
#
#   tools/stockfish/build.sh <ndk folder>      (built with NDK 28.2.13676358)
#
# Stockfish is GPL-3.0 (see app/src/main/assets/licenses/stockfish). The app runs it as a program of its
# own and talks to it over pipes; Android only allows that for files named lib*.so in jniLibs.
# Version 11 is the last one without a neural network, so it is small (under 1 MB) and quick on any phone.
set -euo pipefail
cd "$(dirname "$0")/../.."
ndk="${1:?usage: build.sh <ndk folder>}"
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
tar xzf app/src/main/assets/licenses/stockfish/stockfish-11-source.tgz -C "$work"
src="$work/Stockfish-sf_11/src"
flags="-std=c++11 -O3 -DNDEBUG -fno-exceptions -fno-rtti -flto -ffunction-sections -fdata-sections -fPIE -DUSE_PTHREADS -DNO_PREFETCH"
build() { # abi, compiler, extra flags
  out="app/src/main/jniLibs/$1/libstockfish.so"; mkdir -p "$(dirname "$out")"
  (cd "$src" && "$bin/$2" $flags $3 -c ./*.cpp syzygy/tbprobe.cpp && "$bin/$2" $flags $3 -pie -static-libstdc++ \
    -Wl,--gc-sections -Wl,-z,max-page-size=16384 ${EXTRA_LINK:-} -o sf ./*.o && rm ./*.o)
  "$bin/llvm-strip" "$src/sf"; mv "$src/sf" "$out"; ls -l "$out"
}
build arm64-v8a aarch64-linux-android26-clang++ "-DIS_64BIT -DUSE_POPCNT"
build armeabi-v7a armv7a-linux-androideabi26-clang++ "-mthumb -march=armv7-a -mfloat-abi=softfp"
