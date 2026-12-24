#!/usr/bin/env bash
# Builds proot from Termux's source with our patches (patches/proot), and talloc and libandroid-shmem
# from their release sources the way Termux builds them, placing them in core/src/main/jniLibs/arm64-v8a
# as lib*.so so Android extracts them into nativeLibraryDir, the only place an app targeting API 29+ may
# exec from. Also builds the fast lane library (patches/proot/fastpath), which the app copies into the guest.
# Needs the Android NDK (NDK_VERSION below, in the SDK at ANDROID_HOME or local.properties), bsdtar and
# python3 (talloc's waf).
# For benchmarking (scripts/proot-bench), PROOT_SRC builds an already patched source tree instead,
# and OUT puts the libraries elsewhere.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="${OUT:-$ROOT/core/src/main/jniLibs/arm64-v8a}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

# Pinned, so a build ships exactly the versions whose source the licenses screen links to
# (ui/LicensesScreen.kt): update a version, its SHA256 and the source links there together.
# The SHA256s are the ones termux-packages pins in packages/<name>/build.sh.
PROOT=5.1.107.105
TALLOC=2.6.0
SHMEM=0.7
# The NDK Termux builds proot with (its clang version string), and one GitHub's Ubuntu runners have.
# build-logic/src/main/kotlin/SharedAppPlugin.kt builds the apps' C with it too, and CI installs it from here.
NDK_VERSION=30.0.16248370

fetch() {
  local name=$1 url=$2 sha=$3
  echo "fetching $name source"
  curl -fsSL "$url" -o "$WORK/$name.archive"
  echo "$sha  $WORK/$name.archive" | shasum -a 256 -c --status || { echo "$name: SHA256 mismatch" >&2; exit 1; }
  (cd "$WORK" && bsdtar xf "$name.archive")
}

fetch talloc "https://www.samba.org/ftp/talloc/talloc-$TALLOC.tar.gz" \
  26e4cfaaf37ef924b453079fcc08ef5deb612caf6579b11fe29ebedd6f60d93d
fetch libandroid-shmem "https://github.com/termux/libandroid-shmem/archive/refs/tags/v$SHMEM.tar.gz" \
  1e5ff8459bc0a8c229dd8a94b27d119987e09ef3414331c2b5ebfff20b98e867

SRC="$WORK/proot-$PROOT"
if [ -n "${PROOT_SRC:-}" ]; then
  mkdir -p "$SRC" && (cd "$PROOT_SRC" && tar cf - --exclude .git .) | (cd "$SRC" && tar xf -)
else
  fetch proot "https://github.com/termux/proot/archive/v$PROOT.zip" \
    d41ccba799f2998b19f13b89cf1bcc756cdd1f264f8d74f41fbf6bcf77990971
  for p in "$ROOT"/patches/proot/*.patch; do
    echo "applying $(basename "$p")"
    patch -d "$SRC" -p1 --quiet < "$p"
  done
fi

SDK="${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' "$ROOT/local.properties" 2>/dev/null)}"
# Not ANDROID_NDK_HOME: CI runners point it at an older default NDK.
NDK="$SDK/ndk/$NDK_VERSION"
[ -d "$NDK" ] || { echo "no NDK at $NDK; install ndk;$NDK_VERSION with sdkmanager" >&2; exit 1; }
TC="$(echo "$NDK"/toolchains/llvm/prebuilt/*/bin)"

CFLAGS="-fstack-protector-strong -Oz"
LDFLAGS="-Wl,--as-needed -Wl,-z,relro,-z,now"
DEPS="$WORK/deps"
mkdir -p "$DEPS/lib" "$DEPS/include/sys"

echo "building talloc"
# talloc's waf can't run test programs for another architecture: these are Termux's answers
# (packages/libtalloc/build.sh).
cat >"$WORK/talloc-$TALLOC/cross-answers.txt" <<'EOF'
Checking uname sysname type: "Linux"
Checking uname machine type: "dontcare"
Checking uname release type: "dontcare"
Checking uname version type: "dontcare"
Checking simple C program: OK
building library support: OK
Checking for large file support: OK
Checking for -D_FILE_OFFSET_BITS=64: OK
Checking for WORDS_BIGENDIAN: OK
Checking for C99 vsnprintf: OK
Checking for HAVE_SECURE_MKSTEMP: OK
rpath library support: OK
-Wl,--version-script support: FAIL
Checking correct behavior of strtoll: OK
Checking correct behavior of strptime: OK
Checking for HAVE_IFACE_GETIFADDRS: OK
Checking for HAVE_IFACE_IFCONF: OK
Checking for HAVE_IFACE_IFREQ: OK
Checking getconf LFS_CFLAGS: OK
Checking for large file support without additional flags: OK
Checking for working strptime: OK
Checking for HAVE_SHARED_MMAP: OK
Checking for HAVE_MREMAP: OK
Checking for HAVE_INCOHERENT_MMAP: OK
Checking getconf large file support flags work: OK
EOF
(cd "$WORK/talloc-$TALLOC" &&
  CC="$TC/aarch64-linux-android29-clang" AR="$TC/llvm-ar" CFLAGS="$CFLAGS" LDFLAGS="$LDFLAGS" \
    ./configure --prefix=/unused --disable-rpath --disable-python --cross-compile --cross-answers=cross-answers.txt &&
  make -j"$(getconf _NPROCESSORS_ONLN)") >>"$WORK/build.log" 2>&1 || { tail -30 "$WORK/build.log" >&2; exit 1; }
cp "$WORK/talloc-$TALLOC/talloc.h" "$DEPS/include/"
cp -L "$WORK/talloc-$TALLOC/bin/default/libtalloc.so.2" "$DEPS/lib/libtalloc.so"

echo "building libandroid-shmem"
CC="$TC/aarch64-linux-android24-clang" CFLAGS="$CFLAGS -Wno-error=implicit-function-declaration -D_PATH_TMP='\"/data/data/com.termux/files/usr/tmp/\"'" \
  LDFLAGS="$LDFLAGS" make -C "$WORK/libandroid-shmem-$SHMEM" libandroid-shmem.so >>"$WORK/build.log" 2>&1 || { tail -30 "$WORK/build.log" >&2; exit 1; }
cp "$WORK/libandroid-shmem-$SHMEM/shm.h" "$DEPS/include/sys/"
cp "$WORK/libandroid-shmem-$SHMEM/libandroid-shmem.so" "$DEPS/lib/"

echo "building proot"
# Same flags as termux-packages (packages/proot/build.sh and the hardening in
# scripts/build/toolchain/termux_setup_toolchain_30.sh). The loader path compiled in is never used:
# the app always sets PROOT_LOADER (linux/Proot.kt). Newer clang makes implicit declarations an
# error, and ashmem_memfd.c leans on them.
build() {
  CFLAGS="$CFLAGS -Wno-error=implicit-function-declaration" \
    CPPFLAGS="-I$DEPS/include -DARG_MAX=131072 -DVERSION=\\\"$PROOT\\\"" \
    LDFLAGS="-L$DEPS/lib $LDFLAGS" \
    PROOT_UNBUNDLE_LOADER=/unused \
    make -C "$SRC/src" -j"$(getconf _NPROCESSORS_ONLN)" PROOT_WITH_LIBANDROID_SHMEM=true \
    CC="$TC/aarch64-linux-android29-clang" LD="$TC/aarch64-linux-android29-clang" \
    STRIP="$TC/llvm-strip" OBJCOPY="$TC/llvm-objcopy" OBJDUMP="$TC/llvm-objdump" \
    "$@" >>"$WORK/build.log" 2>&1 || { tail -30 "$WORK/build.log" >&2; exit 1; }
}
build loader/loader
# proot jumps into the loader at pokedata_workaround on kernels whose PTRACE_POKEDATA fails. The
# makefile finds the offset with the host's readelf and GNU awk (strtonum); without them it
# silently writes 0, so compute it with the NDK's readelf instead.
sym() { "$TC/llvm-readelf" -s "$SRC/src/loader/loader" | awk -v name="$1" '$8 == name { print $2 }'; }
OFFSET=$(( 0x$(sym pokedata_workaround) - 0x$(sym _start) ))
[ "$OFFSET" -gt 0 ] || { echo "can't find pokedata_workaround in the loader" >&2; exit 1; }
printf '#include <unistd.h>\nconst ssize_t offset_to_pokedata_workaround=%d;\n' "$OFFSET" >"$SRC/src/loader/loader-info.c"
build proot

mkdir -p "$OUT"
# The fast lane library is a guest library: built for glibc Linux, not Android, and without any
# libc of its own. It travels in jniLibs like the rest and linux/Proot.kt copies it into the rootfs.
# It must come from the same checkout as patch 0003 (FASTPATH_VERSION in both).
echo "building the fast lane library"
"$TC/clang" --target=aarch64-linux-gnu -O2 -fPIC -shared -nostdlib -ffreestanding -fvisibility=hidden \
  -mno-outline-atomics -fno-stack-protector -Wall -Wextra -Werror -fuse-ld=lld -Wl,-z,now -Wl,--build-id=none \
  -o "$OUT/libfastpath.so" "$ROOT/patches/proot/fastpath/fastpath.c"
cp "$SRC/src/proot" "$OUT/libproot.so"
cp "$SRC/src/loader/loader" "$OUT/libproot-loader.so"
"$TC/llvm-strip" "$OUT/libproot.so"
cp "$DEPS/lib/libtalloc.so" "$DEPS/lib/libandroid-shmem.so" "$OUT/"
"$TC/llvm-strip" "$OUT/libtalloc.so" "$OUT/libandroid-shmem.so"
# Android only extracts lib*.so from the APK, so rename the DT_NEEDED entry
# libtalloc.so.2 -> libtalloc.so (same length, NUL padded) instead of relying
# on a runtime symlink.
perl -pi -e 's/libtalloc\.so\.2\0/libtalloc.so\0\0\0/g' "$OUT/libproot.so" "$OUT/libtalloc.so"
chmod 755 "$OUT"/*.so
# What these libraries were built from: build-logic/src/main/kotlin/SharedAppPlugin.kt hashes the same files the same way and
# stops the build when they have changed since. Not for another source tree.
if [ -z "${PROOT_SRC:-}" ]; then
  (cd "$ROOT" && { echo scripts/fetch-proot.sh; find patches/proot -type f -not -name '.*' | LC_ALL=C sort; } |
    xargs cat | shasum -a 256 | cut -d' ' -f1) >"$OUT/.source"
fi
ls -la "$OUT"
