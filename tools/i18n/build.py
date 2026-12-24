#!/usr/bin/env python3
"""tools/i18n/app.tsv → app/src/main/assets/i18n/{en,ja}.json. 코드에 있는데 표에 없는 문구를 알려 준다."""
import json, os, re, sys
root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
def unesc(s):
    return re.sub(r'\\(.)', lambda m: {'n': '\n', 't': '\t', '\\': '\\'}.get(m.group(1), m.group(0)), s)
en, ja = {}, {}
for line in open(os.path.join(root, 'tools/i18n/app.tsv'), encoding='utf-8'):
    if line.startswith('#') or not line.strip():
        continue
    k, e, j = [unesc(x) for x in line.rstrip('\n').split('\t')]
    en[k], ja[k] = e, j
out = os.path.join(root, 'app/src/main/assets/i18n')
os.makedirs(out, exist_ok=True)
for name, d in (('en', en), ('ja', ja)):
    json.dump(d, open(os.path.join(out, name + '.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=0, sort_keys=True)
# 코드의 L.t("…") / L.f("…") 문구 중 표에 없는 것
src = os.path.join(root, 'app/src/main/java')
missing = set()
for d, _, files in os.walk(src):
    for f in files:
        if f.endswith(('.kt', '.java')):
            text = open(os.path.join(d, f), encoding='utf-8').read()
            for m in re.finditer(r'\b(?:L|Tr)\.[tf]\("((?:[^"\\]|\\.)*)"', text):
                s = m.group(1)
                s = re.sub(r'\\(.)', lambda x: {'n': '\n', 't': '\t', '"': '"', '\\': '\\', '$': '$'}.get(x.group(1), x.group(0)), s)
                if s not in en:
                    missing.add(s)
for s in sorted(missing):
    print('번역 없음:', json.dumps(s, ensure_ascii=False))
print(len(en), '문구,', len(missing), '빠짐', file=sys.stderr)
