#!/usr/bin/env python3
"""리컴파일 엔진(안드로이드 라이브러리)이 쓰는 Rust 라이브러리들의 이름·버전·라이선스와 라이선스 전문을 한 파일로.
사용: rust_licenses.py <engine 폴더> <패키지> <출력 파일>"""
import json, os, subprocess, sys

engine, package, out = sys.argv[1:4]
meta = json.loads(subprocess.check_output(
    ["cargo", "metadata", "--format-version", "1", "--filter-platform", "aarch64-linux-android"], cwd=engine))
packages = {p["id"]: p for p in meta["packages"]}
nodes = {n["id"]: n for n in meta["resolve"]["nodes"]}
root = next(p["id"] for p in meta["packages"] if p["name"] == package)
seen, todo = set(), [root]
while todo:
    at = todo.pop()
    if at in seen:
        continue
    seen.add(at)
    for dep in nodes[at]["deps"]:
        if any(kind["kind"] in (None, "normal") for kind in dep["dep_kinds"]):
            todo.append(dep["pkg"])
workspace = set(meta["workspace_members"])
texts, entries = {}, []
for pid in sorted(seen - workspace, key=lambda i: packages[i]["name"]):
    p = packages[pid]
    folder = os.path.dirname(p["manifest_path"])
    refs = []
    for name in sorted(os.listdir(folder)):
        path = os.path.join(folder, name)
        if name.upper().startswith(("LICENSE", "LICENCE", "COPYING", "UNLICENSE")) and os.path.isfile(path):
            text = open(path, encoding="utf-8", errors="replace").read().strip()
            # 같은 전문은 한 번만(Apache-2.0 등)
            key = " ".join(text.split())
            if key not in texts:
                texts[key] = (len(texts) + 1, text)
            refs.append(f"[{texts[key][0]}]")
    entries.append(f"{p['name']} {p['version']} — {p.get('license') or 'see text'} {' '.join(refs)}")
with open(out, "w") as f:
    f.write("Rust libraries in the recompile engine (Pocket Native)\n\n")
    f.write("\n".join(entries))
    f.write("\n\n")
    for number, text in sorted(texts.values()):
        f.write(f"==== [{number}] ====\n{text}\n\n")
print(out, len(entries), "crates,", len(texts), "texts")
