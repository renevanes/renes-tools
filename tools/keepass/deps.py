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
out = pathlib.Path(sys.argv[1])
out.mkdir(parents=True, exist_ok=True)
for path, expected in FILES.items():
    dest = out / pathlib.Path(path).name
    if dest.exists() and hashlib.sha256(dest.read_bytes()).hexdigest() == expected:
        continue
    with tempfile.NamedTemporaryFile(dir=out, suffix=".part") as f:
        subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location", "--proto", "=https",
                        "--proto-redir", "=https", "--retry", "2", "--max-time", "75", "--output",
                        f.name, "https://repo.maven.apache.org/maven2/" + path], check=True)
        if hashlib.sha256(pathlib.Path(f.name).read_bytes()).hexdigest() != expected:
            sys.exit("KeePass-bibliotheek: controlegetal klopt niet")
        temporary = dest.with_suffix(".jar.tmp")
        temporary.write_bytes(pathlib.Path(f.name).read_bytes())
        temporary.replace(dest)
