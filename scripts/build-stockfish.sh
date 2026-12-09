#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}
: "${sdk:?Укажите ANDROID_SDK_ROOT}"
ndk=${ANDROID_NDK_HOME:-"$sdk/ndk/28.2.13676358"}
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$toolchain/clang++"

version=sf_19
source_sha=519b653d0d1ffb96531d982ccbe5c6a19425e8388e0e3c2f70f34b424ab32d76
net=nn-1a298aa575a0.nnue
cache=${STOCKFISH_CACHE:-"$root/native/stockfish/build"}
out=${STOCKFISH_OUT:-"$root/app/build/stockfish/jniLibs"}
mkdir -p "$cache" "$out"
cache=$(cd "$cache" && pwd)
out=$(cd "$out" && pwd)
archive="$cache/$version.tar.gz"
if [[ ! -f $archive ]]; then
    curl -fsSL --retry 2 "https://codeload.github.com/official-stockfish/Stockfish/tar.gz/refs/tags/$version" -o "$archive.part"
    mv "$archive.part" "$archive"
fi
echo "$source_sha  $archive" | sha256sum --check
if [[ ! -f $cache/$net ]]; then
    if ! curl -fsSL --retry 2 "https://tests.stockfishchess.org/api/nn/$net" -o "$cache/$net.part"; then
        curl -fsSL --retry 2 "https://raw.githubusercontent.com/official-stockfish/networks/master/$net" -o "$cache/$net.part"
    fi
    mv "$cache/$net.part" "$cache/$net"
fi
echo "1a298aa575a085434d29027978dc36867fe9c5bcea9376654b7a8eba1e52dfc2  $cache/$net" | sha256sum --check
assets=${STOCKFISH_ASSETS:-"$root/app/build/stockfish/assets"}
mkdir -p "$assets"
install -m 644 "$cache/$net" "$assets/$net"

for abi in ${STOCKFISH_ABIS:-arm64-v8a armeabi-v7a x86_64}; do
    case "$abi" in
        arm64-v8a) arch=armv8; compiler=aarch64-linux-android26-clang++ ;;
        armeabi-v7a) arch=armv7-neon; compiler=armv7a-linux-androideabi26-clang++ ;;
        x86_64) arch=x86-64; compiler=x86_64-linux-android26-clang++ ;;
        *) echo "Неизвестная архитектура: $abi" >&2; exit 1 ;;
    esac
    work="$cache/$version-$abi"
    mkdir -p "$work" "$out/$abi"
    tar -xf "$archive" -C "$work" --strip-components=1
    ln -sf "$cache/$net" "$work/src/$net"
    PATH="$toolchain:$PATH" make -C "$work/src" objclean
    PATH="$toolchain:$PATH" make -C "$work/src" -j"${STOCKFISH_JOBS:-2}"         ARCH="$arch" COMP=ndk COMPCXX="$toolchain/$compiler"         EXTRACXXFLAGS="-DNNUE_EMBEDDING_OFF"         EXTRALDFLAGS="-Wl,-z,max-page-size=16384" build
    "$toolchain/llvm-strip" --strip-unneeded "$work/src/stockfish"
    install -m 755 "$work/src/stockfish" "$out/$abi/libstockfish.so"
done

sources="$cache/corresponding-stockfish"
mkdir -p "$sources"
cp "$archive" "$cache/$net" "$root/scripts/build-stockfish.sh" "$sources/"
cp "$root/native/stockfish/GPL-3.0.txt" "$root/native/stockfish/README.md" "$sources/"
tar -czf "$cache/chesscoach-stockfish-corresponding-source.tar.gz" -C "$sources" .
