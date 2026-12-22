#!/usr/bin/env python3
"""Stage d8 inputs from /tmp/runtimecp.txt (d8 ritual v2 — ENV-SETUP.md).

- jars: staged as-is
- AARs: classes.jar extracted (resource-only AARs skipped)
- content-md5 dedup (resolved artifacts can repeat)
- + global_synthetics classes.dex
Writes /tmp/rtinputs.txt (one path per line, for `d8 @file`).
"""
import glob
import hashlib
import os
import shutil
import zipfile

STAGE = "/tmp/rtin"
SYNTHETICS = (
    "/var/tmp/earena-build/app/intermediates/global_synthetics_dex/debug/"
    "generateDebugGlobalSynthetics/classes.dex"
)

def main() -> None:
    os.makedirs(STAGE, exist_ok=True)
    for f in glob.glob(f"{STAGE}/*"):
        os.remove(f)
    idx = nojar = jars = aars = 0
    for line in open("/tmp/runtimecp.txt"):
        p = line.strip()
        if not p:
            continue
        idx += 1
        base = os.path.basename(p)
        if p.endswith(".jar"):
            shutil.copy(p, f"{STAGE}/{idx:03d}_{base}")
            jars += 1
        elif p.endswith(".aar"):
            try:
                data = zipfile.ZipFile(p).read("classes.jar")
            except KeyError:
                nojar += 1
                continue
            open(f"{STAGE}/{idx:03d}_{base[:-4]}.jar", "wb").write(data)
            aars += 1

    seen: set[str] = set()
    keep: list[str] = []
    for f in sorted(glob.glob(f"{STAGE}/*")):
        h = hashlib.md5(open(f, "rb").read()).hexdigest()
        if h in seen:
            continue
        seen.add(h)
        keep.append(os.path.abspath(f))
    keep.append(SYNTHETICS)
    open("/tmp/rtinputs.txt", "w").write("\n".join(keep) + "\n")
    print(f"staged={len(keep)} jars={jars} aar-classes={aars} resource-only-aars={nojar}")

if __name__ == "__main__":
    main()
