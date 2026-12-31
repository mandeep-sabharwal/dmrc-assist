#!/usr/bin/env python3
"""Tidies scraped files into assets/: python tools/clean.py site_platforms.txt site_info.txt"""
import collections, pathlib, re, sys

assets = pathlib.Path(__file__).resolve().parent.parent / 'app/src/main/assets'


def rows(path):
    # The site breaks some landmark names with a backslash at the end of a line.
    text = pathlib.Path(path).read_text(encoding='utf-8').replace('\r', '')
    text = re.sub(r'\\+\n?(?!(train|gate)\|)', ' ', text)
    return [[' '.join(c.split()) for c in l.split('|')] for l in text.split('\n') if l.strip()]


platforms = [r for r in rows(sys.argv[1]) if len(r) == 4]
# Two directions of a through station on one platform number is a mistake on the site: show neither.
per = collections.defaultdict(list)
for r in platforms:
    per[(r[0], r[1])].append(r[3])
suspect = {k for k, v in per.items() if len(v) == 2 and v[0] == v[1]}
(assets / 'site_platforms.txt').write_text(
    ''.join('|'.join(r) + '\n' for r in platforms if (r[0], r[1]) not in suspect), encoding='utf-8')

out, unknown = [], 0
for r in rows(sys.argv[2]):
    if r[0] == 'train' and len(r) == 6:
        first, last = ('-' if t in ('0:00', '00:00') else t for t in r[4:])
        # Believe only times that could be a first or last train.
        mins = lambda t: int(t.split(':')[0]) * 60 + int(t.split(':')[1])
        if first != '-' and not 4 * 60 <= mins(first) <= 9 * 60:
            first = '-'
        if last != '-' and not (mins(last) >= 21 * 60 or mins(last) < 2 * 60):
            last = '-'
        unknown += last == '-'
        if first != '-' or last != '-':
            out.append(r[:4] + [first, last])
    elif r[0] == 'gate' and len(r) == 4:
        r[3] = re.sub(r'\s*,\s*', ', ', r[3]).strip(' ,')
        if r[3]:
            out.append(r)
(assets / 'site_info.txt').write_text(''.join('|'.join(r) + '\n' for r in out), encoding='utf-8')
print(f'{len(platforms)} platforms read, {len(suspect)} stations dropped as contradictory: {sorted(s for s, _ in suspect)}')
print(f'{sum(r[0] == "train" for r in out)} timings ({unknown} without a last train), '
      f'{sum(r[0] == "gate" for r in out)} gates at {len({r[1] for r in out if r[0] == "gate"})} stations')
