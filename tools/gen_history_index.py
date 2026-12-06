#!/usr/bin/env python3
"""扫描 app/src/main/assets/history/*.apk，生成历史版本索引。
用法：AAPT2=/path/to/aapt2 python3 tools/gen_history_index.py
"""
import hashlib, json, os, re, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HIST = os.path.join(ROOT, 'app/src/main/assets/history')
AAPT2 = os.environ.get('AAPT2') or os.path.expanduser('~/sdkdl/bt/android-14/aapt2')

def badging(path):
    try:
        out = subprocess.check_output([AAPT2, 'dump', 'badging', path], stderr=subprocess.DEVNULL,
                                      timeout=20).decode('utf-8', 'replace')
    except Exception as e:
        print('skip', os.path.basename(path), e, file=sys.stderr)
        return None
    m = re.search(r"package: name='([^']+)' versionCode='([^']+)' versionName='([^']*)'", out)
    if not m:
        return None
    return {'package': m.group(1), 'versionCode': int(m.group(2)), 'versionName': m.group(3)}

def natural(s):
    return [int(x) if x.isdigit() else x.lower() for x in re.split(r'([0-9]+)', s)]

items = []
for name in sorted(os.listdir(HIST)):
    if not name.lower().endswith('.apk'):
        continue
    path = os.path.join(HIST, name)
    info = badging(path)
    if not info:
        continue
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            h.update(chunk)
    items.append({
        'file': name,
        'version': info['versionName'],
        'code': info['versionCode'],
        'size': os.path.getsize(path),
        'sha256': h.hexdigest(),
        'package': info['package'],
    })
items.sort(key=lambda x: natural(x['version']), reverse=True)
out = os.path.join(HIST, 'index.json')
with open(out, 'w', encoding='utf-8') as f:
    json.dump(items, f, ensure_ascii=False, indent=2)
print('indexed', len(items), 'apks ->', out)
