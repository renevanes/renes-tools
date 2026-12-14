#!/usr/bin/env python3
"""Vastgezette JVM-bibliotheken voor KeePass; geen download tijdens gebruik."""
import hashlib
import pathlib
import subprocess
import sys
import tempfile

FILES = {
    "app/keemobile/kotpass/0.13.0/kotpass-0.13.0.jar": "3a010e5d24933ca01c130def73ac57b24ce77eef3d9d89caf1c497a6407f24ac",
    "com/squareup/okio/okio-jvm/3.15.0/okio-jvm-3.15.0.jar": "483dc383b1049d220892322a0d6a4308425f09bb05b48c43d4eaa9ff82b1cd16",
    "org/jetbrains/kotlin/kotlin-stdlib/2.1.21/kotlin-stdlib-2.1.21.jar": "263bdc679e1f62012db7b091796279b6d71cf36f4797a98ff1ace05835f201c8",
}
# Hetzelfde bestand op meer plekken (de SHA-256 hierboven beslist): Maven Central weigert de bouwmachines van GitHub
# soms (429 of 404), zoals bij tools/voorlezen/deps.json; dan de volgende.
BRONNEN = (
    "https://repo.maven.apache.org/maven2/",
    "https://repo1.maven.org/maven2/",
    "https://maven-central.storage-download.googleapis.com/maven2/",
)
out = pathlib.Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)
for path, expected in FILES.items():
    dest = out / pathlib.Path(path).name
    if dest.exists() and hashlib.sha256(dest.read_bytes()).hexdigest() == expected:
        continue
    with tempfile.NamedTemporaryFile(dir=out, suffix=".part") as f:
        for i, bron in enumerate(BRONNEN):
            laatste = i == len(BRONNEN) - 1
            # Niet lang opnieuw proberen (een 429 kan een lange Retry-After geven) als er nog een bron volgt
            r = subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location", "--proto", "=https",
                                "--proto-redir", "=https", "--retry", "2" if laatste else "1", "--retry-max-time", "60",
                                "--max-time", "75", "--output", f.name, bron + path])
            if r.returncode == 0:
                break
            if laatste:
                sys.exit(f"KeePass-bibliotheek: downloaden mislukt: {pathlib.Path(path).name}")
            print(f"KeePass-bibliotheek: {bron} lukte niet, de volgende bron", file=sys.stderr)
        if hashlib.sha256(pathlib.Path(f.name).read_bytes()).hexdigest() != expected:
            sys.exit(f"KeePass-bibliotheek: controlegetal klopt niet: {pathlib.Path(path).name}")
        temporary = dest.with_suffix(".jar.tmp")
        temporary.write_bytes(pathlib.Path(f.name).read_bytes())
        temporary.replace(dest)
