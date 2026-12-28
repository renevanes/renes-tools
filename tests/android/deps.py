#!/usr/bin/env python3
"""Robolectric en wat het nodig heeft (alleen voor tests, nooit in de app): vastgezet op versie en SHA-256.

  python3 tests/android/deps.py <map>     downloaden wat ontbreekt en alles controleren
"""
import hashlib
import pathlib
import subprocess
import sys

# De spiegel van Google eerst: Maven Central beperkt het aantal downloads van de grote Android-bestanden per adres (429)
BRONNEN = (
    "https://maven-central.storage-download.googleapis.com/maven2/",
    "https://repo1.maven.org/maven2/",
    "https://repo.maven.apache.org/maven2/",
)
FILES = {
    "org/robolectric/android-all-instrumented/16-robolectric-13921718-2-i7/android-all-instrumented-16-robolectric-13921718-2-i7.jar":
        "1dbb8f78966631f0483b7e625f279c3b33931de573660645fb2c41d130732a9b",
    "org/robolectric/annotations/4.18.1/annotations-4.18.1.jar":
        "1ed14d1d099dd083042a70e70babc0f03874fd56167094e3f430527dc6035773",
    "org/ow2/asm/asm/9.11.1/asm-9.11.1.jar":
        "ae4e6e10d59d0a1500317764b21881ad883f8550e33c66e6142f7032c6fb566c",
    "org/ow2/asm/asm-commons/9.11.1/asm-commons-9.11.1.jar":
        "6a5095ec53726156a78b2cd2efd45bc4e877754eca7c234f61224a53d6bfa661",
    "org/ow2/asm/asm-tree/9.11.1/asm-tree-9.11.1.jar":
        "2b15c3c1b288a9fad3bb2cd6d988ba9521554914ed1f2a2029141fa3f483154a",
    "org/bouncycastle/bcprov-jdk18on/1.86/bcprov-jdk18on-1.86.jar":
        "2af190b300cbb0b35e248ccf5f4a06b6072030aeb3da7a98ec73abe5b4cb371f",
    "org/conscrypt/conscrypt-openjdk-uber/2.8.0/conscrypt-openjdk-uber-2.8.0.jar":
        "4022024808c54211275c7d58ed81e4e13ed8ba170351588cba19f6b947478668",
    "com/google/guava/failureaccess/1.0.3/failureaccess-1.0.3.jar":
        "cbfc3906b19b8f55dd7cfd6dfe0aa4532e834250d7f080bd8d211a3e246b59cb",
    "com/google/guava/guava/33.7.2-jre/guava-33.7.2-jre.jar":
        "b530942257fb935f8b2cfaa5f8eb5bd59c555fd8e8d01b8ce98912e077ea606c",
    "org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar":
        "66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9",
    "com/ibm/icu/icu4j/79.1/icu4j-79.1.jar":
        "28b292e60d0d00c496bae88a15b2615f89f781be13670aeac9dc90f189570e07",
    "javax/annotation/javax.annotation-api/1.3.2/javax.annotation-api-1.3.2.jar":
        "e04ba5195bcd555dc95650f7cc614d151e4bcd52d29a10b8aa2197f3ab89ab9b",
    "javax/inject/javax.inject/1/javax.inject-1.jar":
        "91c77044a50c481636c32d916fd89c9118a72195390452c81065080f957de7ff",
    "junit/junit/4.13.2/junit-4.13.2.jar":
        "8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3",
    "org/robolectric/junit/4.18.1/junit-4.18.1.jar":
        "6a0914eee6f23c7eed95890c325a74ca79743f7abfa72f5b2051255158bbee0d",
    "org/robolectric/nativeruntime/4.18.1/nativeruntime-4.18.1.jar":
        "fc65221504669f0f3de0c646da026d0108b49689045763bfb71a26d9daa5ba6c",
    "org/robolectric/nativeruntime-dist-compat/1.0.20/nativeruntime-dist-compat-1.0.20.jar":
        "f25c88ce3a02c5f88cf2fb474c2e9c220ec5fa7ba3ac3deeef3d6d26d7861385",
    "org/robolectric/pluginapi/4.18.1/pluginapi-4.18.1.jar":
        "10b0c220c058458b52387d30f2790a66c597ad3e47e7bfbcff32993d5f3fa81c",
    "org/robolectric/resources/4.18.1/resources-4.18.1.jar":
        "7e89f0eb99c24ca0ecdd22e8930f71e7f133205f7fab8a33908fcaadd02997aa",
    "org/robolectric/robolectric/4.18.1/robolectric-4.18.1.jar":
        "218fcb25bc9629262c157ea44af196d33b963ef15966d28fc87513bcdd7fb8b4",
    "org/robolectric/sandbox/4.18.1/sandbox-4.18.1.jar":
        "5e883c877e04c48b155b2147ce1602e695c87be30b8e25d8687b9a3806f48bb5",
    "org/robolectric/shadowapi/4.18.1/shadowapi-4.18.1.jar":
        "80bb9d40a46676943718c59a2d66e6244b334259a051941c4e94c7ad98f6cab6",
    "org/robolectric/shadows-framework/4.18.1/shadows-framework-4.18.1.jar":
        "61ff68ef6a7d067538839cb0fb47fda18f3d7755312462ab33107bbc5c82ec33",
    "com/almworks/sqlite4java/sqlite4java/1.0.392/sqlite4java-1.0.392.jar":
        "243a64470fda0e86a6fddeb0af4c7aa9426ce84e68cbfe18d75ee5da4b7e0b92",
    "org/robolectric/utils/4.18.1/utils-4.18.1.jar":
        "88b0c34a5d1cd53fab538fd9c94208cf2361c960625a142726dfede05fea636b",
    "org/robolectric/utils-reflector/4.18.1/utils-reflector-4.18.1.jar":
        "f80de68e0f8538b6204576af42eeea9e6806426dcf313558d7df16d4cabc4f41",
}


def sha(p):
    h = hashlib.sha256()
    with p.open("rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def main():
    uit = pathlib.Path(sys.argv[1])
    uit.mkdir(parents=True, exist_ok=True)
    namen = {pathlib.PurePosixPath(p).name for p in FILES}
    for oud in uit.glob("*.jar"):  # van een vorige versie: anders staan er twee op het pad
        if oud.name not in namen:
            oud.unlink()
    for pad, verwacht in FILES.items():
        doel = uit / pathlib.PurePosixPath(pad).name
        if doel.is_file() and sha(doel) == verwacht:
            continue
        deel = doel.with_suffix(".part")
        for bron in BRONNEN:
            r = subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location", "--proto", "=https",
                                "--proto-redir", "=https", "--connect-timeout", "20", "--retry", "2", "--retry-max-time", "90",
                                "--max-time", "600", "--output", str(deel), bron + pad])
            if r.returncode == 0 and sha(deel) == verwacht:
                deel.replace(doel)
                break
            print(f"{doel.name}: {bron} lukte niet, de volgende bron", file=sys.stderr)
        else:
            deel.unlink(missing_ok=True)
            sys.exit(f"Robolectric: downloaden mislukt: {doel.name}")


if __name__ == "__main__":
    main()
