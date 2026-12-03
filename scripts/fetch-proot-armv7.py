import hashlib
import io
from pathlib import Path
import tarfile
from urllib.request import urlopen


BASE = "https://packages.termux.dev/apt/termux-main/pool/main"
PACKAGES = [
    ("p/proot/proot_5.1.107.104_arm.deb",
     "d5117623f77031659bc5c9c356a54a7e2fe14759428348b01655845bf7c44f5c",
     {"bin/proot": "libproot.so", "libexec/proot/loader": "libproot-loader.so"}),
    ("liba/libandroid-shmem/libandroid-shmem_0.7_arm.deb",
     "5832fd11dca9be2a288dd8fbc2b2799b289c812c7a8764f1f8234c425aa64ce5",
     {"lib/libandroid-shmem.so": "libandroid-shmem.so"}),
    ("libt/libtalloc/libtalloc_2.5.0_arm.deb",
     "98ace4f1fcbb04b75e859a12b689a9ae4ac91ff8fd34ab221e5359c95ba47f52",
     {"lib/libtalloc.so.2.5.0": "libtalloc.so"}),
]
PREFIX = "./data/data/com.termux/files/usr/"
OUT = Path(__file__).resolve().parents[1] / "app/src/main/jniLibs/armeabi-v7a"


def package_files(archive, files):
    if archive[:8] != b"!<arch>\n":
        raise ValueError("Invalid Debian package header")
    offset = 8
    while offset + 60 <= len(archive):
        header = archive[offset:offset + 60]
        size = int(header[48:58])
        offset += 60
        if header[:16].strip().rstrip(b"/") == b"data.tar.xz":
            with tarfile.open(fileobj=io.BytesIO(archive[offset:offset + size]), mode="r:xz") as tar:
                return {name: tar.extractfile(PREFIX + path).read() for path, name in files.items()}
        offset += size + size % 2
    raise ValueError("Debian package is missing data.tar.xz")


def main():
    libraries = {}
    for package, sha256, files in PACKAGES:
        with urlopen(f"{BASE}/{package}", timeout=45) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != sha256:
            raise ValueError(f"SHA-256 mismatch for {package}")
        libraries.update(package_files(data, files))
    old = b"libtalloc.so.2\0"
    new = b"libtalloc.so\0\0\0"
    for name in ("libproot.so", "libtalloc.so"):
        if old not in libraries[name]:
            raise ValueError(f"Missing libtalloc.so.2 reference in {name}")
        libraries[name] = libraries[name].replace(old, new)
    OUT.mkdir(parents=True, exist_ok=True)
    for name, data in libraries.items():
        (OUT / name).write_bytes(data)


if __name__ == "__main__":
    main()
