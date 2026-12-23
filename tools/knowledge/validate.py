"""Offline consistency checks. Run with Python 3.10+ from any directory."""
import json
import re
from collections import Counter
from pathlib import Path
from xml.etree import ElementTree

MAIN = Path(__file__).resolve().parents[2] / 'app/src/main'
DATA = MAIN / 'assets/knowledge'


def check(ok, context):
    if not ok:
        raise ValueError(context)


def load(name):
    doc = json.loads((DATA / (name + '.json')).read_text(encoding='utf-8'))
    check(doc['schemaVersion'] == 1, name)
    return doc


def validate():
    check({p.name for p in DATA.glob("*.json")} == {
        "collections.json", "growth.json", "milestones.json", "workshop.json"
    }, "bundled knowledge file set")
    data = load('workshop')
    rows = data['upgrades']
    check(Counter(u['tab'] for u in rows) == {'ATTACK': 17, 'DEFENSE': 18, 'UTILITY': 13}, 'tab counts')
    by_id = {u['id']: u for u in rows}
    check(len(by_id) == len(rows), 'duplicate workshop id')
    enum_src = (MAIN / 'java/com/arisa/towerbot/core/Upgrade.kt').read_text(encoding='utf-8')
    enum = dict(re.findall(r'^\s*([A-Z_]+)\(.*?,\s*Tab\.(\w+)\)', enum_src, re.M))
    check(enum and not (enum.keys() - by_id.keys()), 'uncatalogued enum or empty enum')
    labels = {x.get('name'): x.text.strip('"') for x in ElementTree.parse(
        MAIN / 'res/values-ko/strings.xml').findall('string') if x.text}
    preset = json.loads((MAIN / 'assets/presets/ko-1200x1920.json').read_text(encoding='utf-8'))
    ids = {s['upgrade'] for s in preset['slots']}
    check(ids <= by_id.keys(), 'unknown preset upgrade')
    levels = load('milestones')['samples']
    check(levels.keys() == by_id.keys(), 'level sample coverage')
    for key, u in by_id.items():
        if key in enum:
            check(enum[key] == u['tab'] and labels['upgrade_' + key.lower()] == u['ko'], key)
        check((key in ids) == u['preset1200x1920'], key + ' preset flag')
        group = by_id[u['unlockGroup']]
        check(group['unlockGroup'] == group['id'] and group['tab'] == u['tab'] and
              group['unlockCoins'] == u['unlockCoins'] >= 0, key + ' unlock')
        check(all(u[k] for k in ('ko', 'en', 'effectKo', 'baseAtCap', 'approxTotalCoins')), key)
        check(all(u[k].startswith('https://') for k in ('source', 'unlockSource')), key)
        sequence = [n for n, _, _ in levels[key]]
        check(sequence == sorted(set(sequence)) and sequence[0] == 1 and
              sequence[-1] == u['maxLevel'], key + ' samples')
    docs = [data, load('milestones'), load('growth'), load('collections')]
    check(len({d['asOf'] for d in docs}) == 1, 'inconsistent survey dates')
    counts = dict(enhancements=18, weapons=10, bots=5, cards=32, modules=28,
                  subEffects=76, chips=6, perks=35, labs=230, relics=340, themes=141)
    for name, n in counts.items():
        entry = docs[2 if name not in ('relics', 'themes') else 3][name]
        check(entry['source'].startswith('https://'), name)
        items = entry['items']
        if isinstance(items, dict):
            check(sum(map(len, items.values())) == n, name)
        else:
            keys = [i['en'] if isinstance(i, dict) else i for i in items]
            check(len(set(keys)) == len(items) == n, name)
    print(f'Knowledge OK: {len(rows)} workshop, {len(enum)} enum, {len(ids)} tablet preset, '
          f'{sum(map(len, levels.values()))} level samples, {sum(counts.values())} related entries')


if __name__ == '__main__':
    validate()
