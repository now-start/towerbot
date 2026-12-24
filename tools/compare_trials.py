"""Compare executed Q trials with their preceding controls using TowerBot logcat.

Optional game history is an independent cross-check. Never import it into scoring.
"""
import argparse
import csv
import math
import re
from pathlib import Path


def parse(log):
    starts = {}
    seen = set()
    for line in log:
        event = re.search(r"(Policy start|Run summary) (.+)$", line)
        if not event:
            continue
        fields = dict(re.findall(r"(\w+)=([^\s]+)", event[2]))
        key = fields.get("id")
        if not key or key in seen:
            continue
        if event[1] == "Policy start":
            starts[key] = fields
            continue
        start = starts.pop(key, None)
        if not start:
            continue
        seen.add(key)
        if any(fields.get(k) != start.get(k) for k in ("tier", "strategy", "trial", "context")):
            continue
        if (start.get("clean") != "true" or fields.get("explore") != "false"
                or fields.get("metric") != "CPH" or fields.get("counted") != "true"
                or fields.get("complete") != "true" or fields.get("aligned") != "true"):
            continue
        try:
            row = dict(start, **fields)
            for k in ("score", "coins", "minutes"):
                row[k] = float(fields[k])
            if not all(math.isfinite(row[k]) and row[k] > 0 for k in ("score", "coins", "minutes")):
                continue
            if not math.isclose(row["coins"] * 60 / row["minutes"], row["score"]):
                continue
        except (KeyError, ValueError):
            continue
        yield row


def pairs(rows):
    previous = {}
    for row in rows:
        key = tuple(row.get(k) for k in ("context", "tier", "stage", "champion", "candidate"))
        if not all(key) or "null" in (key[0], key[1], key[3], key[4]):
            continue
        if row["trial"] == "false" and row["strategy"] == row["champion"]:
            previous[key] = row
        else:
            control = previous.pop(key, None)
            if not control:
                continue
            try:
                index = int(control["pairs"])
                # Repeated controls replace only the unmatched slot. Fail closed on log gaps,
                # including gaps within a single pair when the last control is missing.
                if (index < 0 or int(control["controls"]) not in (index, index + 1)
                        or int(row["pairs"]) != index or int(row["controls"]) != index + 1
                        or row["controlRun"] != control["id"] or int(control["id"]) >= int(row["id"])):
                    continue
            except (KeyError, ValueError):
                continue
            if (row["trial"] == "true" and row["strategy"] == row["candidate"]
                    and "Q-learning" in row.get("method", "").split("+")):
                yield control, row


def match_history(rows, history):
    """Check rounded amounts only when the key is unique on both sides."""
    def identity(r):
        return r["tier"], r["wave"], float(r["coins"])
    base = [identity(r) for r in rows]
    keys = [identity(r) for r in history]
    for row, key in zip(rows, base):
        if base.count(key) == keys.count(key) == 1:
            row["game_cph"] = float(history[keys.index(key)]["game_cph"])


def rate(rows):
    return sum(r["coins"] for r in rows) * 60 / sum(r["minutes"] for r in rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("--history", type=Path, help="CSV with tier,wave,coins,game_cph in base units")
    args = parser.parse_args()
    rows = list(parse(args.log.read_text().splitlines()))
    if args.history:
        with args.history.open(encoding="utf-8-sig") as f:
            match_history(rows, list(csv.DictReader(f)))
    groups = {}
    for a, b in pairs(rows):
        key = tuple(b[k] for k in ("context", "tier", "stage", "champion", "candidate"))
        groups.setdefault(key, []).append((a, b))
    print("Eligible runs:", len(rows), "Matched Q pairs:", sum(map(len, groups.values())))
    for key, group in groups.items():
        print(*key)
        controls, trials = zip(*group)
        for a, b in group:
            print("pair", a["id"], b["id"], "CPH %.0f -> %.0f (%+.2f%%)" %
                  (a["score"], b["score"], 100 * (b["score"] / a["score"] - 1)),
                  "policy buys", b.get("policyBuys"), "changed", b.get("changed"),
                  "game CPH", a.get("game_cph"), b.get("game_cph"))
        gain = math.expm1(sum(math.log(b["score"] / a["score"]) for a, b in group) / len(group))
        print("geometric paired gain %+.2f%%, pooled CPH %.0f -> %.0f (%+.2f%%)" %
              (100 * gain, rate(controls), rate(trials), 100 * (rate(trials) / rate(controls) - 1)))


if __name__ == "__main__":
    main()
