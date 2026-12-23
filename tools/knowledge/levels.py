"""Query base workshop levels or export a CSV archive. Never controls the game."""
import argparse
import csv
import hashlib
import io
import json
import sys
import urllib.request
import zipfile
from decimal import Decimal
from pathlib import Path

HERE = Path(__file__).resolve().parent
CATALOG = HERE.parents[1] / 'app/src/main/assets/knowledge/workshop.json'
COMMIT = '9a95672578fa064d71ddd54fad2ce5027a310b3a'
URL = f'https://raw.githubusercontent.com/TmRxJD/TheTowerSDK/{COMMIT}/src/data/workshop/table.json'
SHA256 = '13d376012b5fea0b86bada36d01326269a283579dd99d910e411e020f75cdf6d'
ALIASES = {'Defense %': 'Defense Percent', 'Thorn Damage': 'Thorns',
           'Super Critical Chance': 'Super Crit Chance', 'Super Critical Multi': 'Super Crit Mult'}


def load_table(path):
    if path:
        raw = path.read_bytes()
    else:
        with urllib.request.urlopen(URL, timeout=30) as response:
            raw = response.read(4_000_000)
    if hashlib.sha256(raw).hexdigest() != SHA256:
        raise ValueError('Unexpected data digest. Review upstream version and mapping before use.')
    return json.loads(raw, parse_float=Decimal, parse_int=Decimal)


def check_and_map(source):
    catalog = json.loads(CATALOG.read_text(encoding='utf-8'))['upgrades']
    out = {}
    for item in catalog:
        key, en, cap = item['id'], item['en'], item['maxLevel']
        series = source[ALIASES.get(en, en.replace('/', ' / '))]
        if set(series) != {str(n) for n in range(cap + 1)}:
            raise ValueError(f'{key}: missing or unexpected level')
        entries = [series[str(n)] for n in range(cap + 1)]
        if any(r['cash'] <= 0 or r['coins'] <= 0 for r in entries[:-1]):
            raise ValueError(f'{key}: invalid purchase cost')
        # Wiki totals are rounded. Compare before applying any player discounts.
        total = sum(r['coins'] for r in entries[:-1])
        estimate = item['approxTotalCoins']
        reference = Decimal(estimate[:-1]) * 1000 ** ('KMBTqQ'.index(estimate[-1]) + 1)
        check = 'within_1pct' if abs(total / reference - 1) <= Decimal('0.01') else 'conflict'
        if check == 'conflict':
            print(f'WARNING {key}: SDK coins {total}, wiki {estimate}', file=sys.stderr)
        out[key] = (entries, check)
    if len(out) != len(source):
        raise ValueError('Unmapped workshop series')
    return out


def records(mapped, selected=None, level=None):
    for key in ([selected] if selected else mapped):
        entries, check = mapped[key]
        if level is not None and not 0 <= level < len(entries):
            raise ValueError(f'{key}: level must be 0..{len(entries)-1}')
        for n in (range(len(entries)) if level is None else [level]):
            r = entries[n]
            cap = n == len(entries) - 1
            yield dict(id=key, level=n, rawValue=r['value'],
                       nextBaseCash=None if cap else r['cash'],
                       nextBaseCoins=None if cap else r['coins'], coinTotalCheck=check)


def export(target, mapped, selected):
    buffer = io.StringIO()
    writer = None
    count = 0
    for row in records(mapped, selected):
        if not writer:
            writer = csv.DictWriter(buffer, fieldnames=list(row))
            writer.writeheader()
        writer.writerow(row)
        count += 1
    with zipfile.ZipFile(target, 'x', compression=zipfile.ZIP_DEFLATED) as archive:
        archive.writestr('levels.csv', buffer.getvalue())
        archive.writestr('SOURCE.txt', URL + '\nSHA-256 ' + SHA256 +
                         '\nValues are raw and use different units. Costs are base estimates.\n'
                         'Check conflicts before use. Empty next costs denote the cap.\n')
        for name in ('LICENSE', 'NOTICE'):
            archive.write(HERE / 'upstream' / name, name)
    print(f'{count} rows -> {target}')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--input', type=Path, help='Offline copy of the pinned SDK table.json')
    parser.add_argument('--id', help='TowerBot enum key, e.g. SALUD')
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--level', type=int, help='Current workshop level, starting at 0')
    mode.add_argument('--export', type=Path, help='New ZIP path containing CSV, source, license and notices')
    mode.add_argument('--check', action='store_true', help='Validate all levels and compare totals')
    args = parser.parse_args()
    if args.level is not None and not args.id:
        parser.error('--level requires --id')
    try:
        mapped = check_and_map(load_table(args.input))
        if args.id and args.id not in mapped:
            parser.error('Unknown ID: ' + args.id)
        if args.export:
            export(args.export, mapped, args.id)
        elif args.check:
            print(f'{len(mapped)} series, {sum(len(v[0]) for v in mapped.values())} levels, '
                  f'{sum(v[1] == "conflict" for v in mapped.values())} conflicting totals')
        else:
            print(json.dumps(next(records(mapped, args.id, args.level)), default=str))
    except (ValueError, OSError, KeyError) as error:
        parser.error(str(error))


if __name__ == '__main__':
    main()
