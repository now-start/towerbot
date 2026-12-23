"""Compare a reviewed data directory with packaged data. No imports or writes to the project."""
import argparse
from collections import Counter
from datetime import date
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
DATA = ROOT / 'app/src/main/assets/knowledge'
ENUM = ROOT / 'app/src/main/java/com/arisa/towerbot/core/Upgrade.kt'
CORE = {'workshop.json', 'milestones.json', 'growth.json', 'collections.json'}


def unique(pairs):
    out = {}
    for key, value in pairs:
        if key in out:
            raise ValueError(f'duplicate JSON key {key}')
        out[key] = value
    return out


def reject(value):
    raise ValueError(f'invalid number {value}')


def inspect(folder):
    files = sorted(folder.glob('*.json'))
    if CORE != {p.name for p in files}:
        raise ValueError('incomplete or unexpected data directory')
    digest = hashlib.sha256()
    result = {}
    for path in files:
        if path.is_symlink() or path.stat().st_size > 4_000_000:
            raise ValueError(f'unsupported file {path.name}')
        raw = path.read_bytes()
        digest.update(f'{path.name}:{len(raw)}:'.encode())
        digest.update(raw)
        document = json.loads(raw.decode(), object_pairs_hook=unique, parse_constant=reject)
        if type(document.get('schemaVersion')) is not int or document['schemaVersion'] != 1:
            raise ValueError(f'{path.name} schema version')
        if path.name in CORE:
            date.fromisoformat(document['asOf'])
        result[path.name] = document
    if len({result[p]['asOf'] for p in CORE}) != 1:
        raise ValueError('mismatched survey dates')
    rows = result['workshop.json']['upgrades']
    ids = Counter(row['id'] for row in rows)
    if not ids or max(ids.values()) != 1:
        raise ValueError('empty or duplicate workshop IDs')
    levels = result['milestones.json']['samples']
    if ids.keys() != levels.keys():
        raise ValueError('mismatched workshop and sample IDs')
    for row in rows:
        name = row['id']
        if not re.fullmatch('[A-Z][A-Z_0-9]*', name) or row['tab'] not in {'ATTACK', 'DEFENSE', 'UTILITY'}:
            raise ValueError(f'bad name or tab {name}')
        for key in ('ko', 'en', 'effectKo', 'source', 'unlockSource'):
            if not isinstance(row[key], str) or not row[key].strip():
                raise ValueError(f'{name}: missing {key}')
        if not all(row[k].startswith('https://') for k in ('source', 'unlockSource')):
            raise ValueError(f'{name}: invalid source')
        nums = [n for n, _, _ in levels[name]]
        if not nums or nums != sorted(set(nums)) or nums[0] != 1 or nums[-1] != row['maxLevel']:
            raise ValueError(f'{name}: invalid level range')
    return digest.hexdigest(), result


def compare(baseline, candidate):
    old_hash, old = inspect(baseline)
    new_hash, new = inspect(candidate)
    before, after = ({r['id']: r for r in d['workshop.json']['upgrades']} for d in (old, new))
    enums = dict(re.findall(r'^\s*([A-Z_0-9]+)\(.*?,\s*Tab\.(\w+)\)', ENUM.read_text(encoding='utf8'), re.M))
    changed = {k: sorted(f for f in before[k].keys() | after[k].keys() if before[k].get(f) != after[k].get(f))
               for k in before.keys() & after.keys() if before[k] != after[k]}
    return {
        'from': old_hash, 'to': new_hash,
        'changedFiles': sorted(n for n in old.keys() | new.keys() if new.get(n) != old.get(n)),
        'added': sorted(after.keys() - before.keys()), 'removed': sorted(before.keys() - after.keys()),
        'changedFields': changed,
        'enumMismatch': sorted(k for k in enums.keys() | after.keys() if enums.get(k) != after.get(k, {}).get('tab')),
        'dateRegressed': old['workshop.json']['asOf'] > new['workshop.json']['asOf'],
    }


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('candidate', type=Path)
    cli.add_argument('--baseline', type=Path, default=DATA)
    args = cli.parse_args()
    try:
        report = compare(args.baseline, args.candidate)
    except (ValueError, KeyError, OSError, TypeError, AttributeError) as exc:
        cli.error(str(exc))
    print(json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True))
    if report['enumMismatch'] or report['dateRegressed'] or report['removed']:
        raise SystemExit(1)
