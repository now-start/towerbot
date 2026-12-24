"""Compare executed Q trials with their preceding controls using TowerBot logcat.

Optional game history is an independent cross-check. Never import it into scoring.
"""
import argparse
from collections import Counter, defaultdict
import csv
import math
import re
from pathlib import Path


def parse(log):
    starts = {}
    seen = set()
    nomination = None
    for line in log:
        # Candidate lines lack an ID. Only bind one to the immediately following start.
        preceding = nomination
        nomination = re.search(r"\bCandidate tier=(\d+) method=([\w-]+(?:\s*\+\s*[\w-]+)*)\s+pool=", line)
        event = re.search(r"(Policy start|Run summary) (.+)$", line)
        if not event:
            continue
        fields = dict(re.findall(r"(\w+)=([^\s]+)", event[2]))
        key = fields.get("id")
        if not key or key in seen:
            continue
        if event[1] == "Policy start":
            method = fields.get("method", "")
            fields["q_nomination"] = bool(
                preceding and preceding[1] == fields.get("tier")
                and re.sub(r"\s+", "", preceding[2]) == method
                and {"SIM", "Q-learning"}.issubset(method.split("+"))
            )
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
        key = tuple(row.get(k) for k in ("context", "tier", "stage", "champion"))
        if not all(key) or "null" in (key[0], key[1], key[3]):
            continue
        # One pending control per champion. Never fall back to an older candidate's control.
        control = previous.pop(key, None)
        if row.get("candidate") in (None, "", "null"):
            continue
        if row["trial"] == "false" and row["strategy"] == row["champion"]:
            previous[key] = row
            continue
        if (not control or row["trial"] != "true" or row["strategy"] != row["candidate"]
                or "Q-learning" not in row.get("method", "").split("+")):
            continue
        try:
            index = int(control["pairs"])
            if (index < 0 or int(control["controls"]) not in (index, index + 1)
                    or int(row["pairs"]) != index or int(row["controls"]) != index + 1
                    or row["controlRun"] != control["id"] or int(control["id"]) >= int(row["id"])):
                continue
        except (KeyError, ValueError):
            continue
        if row["candidate"] != control["candidate"]:
            # SearchPolicy.refreshPending can replace only an untested, non-Q nomination.
            if (index != 0 or row.get("q_nomination") is not True or not control.get("method")
                    or "Q-learning" in control["method"].split("+")):
                continue
        yield control, row


def match_history(rows, history):
    """Use exact base units. A tier/wave collision alone cannot establish identity."""
    def identity(r):
        return r["tier"], r["wave"], float(r["coins"])
    base = Counter(map(identity, rows))
    exact = defaultdict(list)
    amounts = defaultdict(set)
    for entry in history:
        key = identity(entry)
        if not math.isfinite(key[2]) or key[2] < 0:
            raise ValueError("history coins must be a finite non-negative number in base units")
        exact[key].append(entry)
        amounts[key[:2]].add(key[2])
    for row in rows:
        row.pop("game_cph", None)
        key = identity(row)
        row["history_coins"] = sorted(amounts[key[:2]])
        if not row["history_coins"]:
            row["history_status"] = "missing"
        elif not exact[key]:
            row["history_status"] = "coin mismatch"
        elif base[key] != 1 or len(exact[key]) != 1:
            row["history_status"] = "ambiguous"
        else:
            row["history_status"] = "matched"
            row["game_cph"] = float(exact[key][0]["game_cph"])


def rate(rows):
    return sum(r["coins"] for r in rows) * 60 / sum(r["minutes"] for r in rows)


def report(rows):
    groups = defaultdict(list)
    for a, b in pairs(rows):
        key = tuple(b[k] for k in ("context", "tier", "stage", "champion", "candidate"))
        groups[key].append((a, b))
    print("Eligible runs:", len(rows), "Matched Q pairs:", sum(map(len, groups.values())))
    for key, group in groups.items():
        print(*key)
        verified = []
        for a, b in group:
            issues = [r for r in (a, b) if r.get("history_status", "matched") != "matched"]
            if issues:
                print("pair", a["id"], b["id"], "excluded from summary")
                for row in issues:
                    print("history", row["history_status"], "run", row["id"], "tier", row["tier"],
                          "wave", row["wave"], "log coins", row["coins"], "CSV coins", row["history_coins"])
                continue
            verified.append((a, b))
            print("pair", a["id"], b["id"], "CPH %.0f -> %.0f (%+.2f%%)" %
                  (a["score"], b["score"], 100 * (b["score"] / a["score"] - 1)),
                  "policy buys", b.get("policyBuys"), "changed", b.get("changed"),
                  "game CPH", a.get("game_cph"), b.get("game_cph"))
        print("Pairs in summary:", len(verified), "of", len(group))
        if not verified:
            continue
        controls, trials = zip(*verified)
        gain = math.expm1(sum(math.log(b["score"] / a["score"]) for a, b in verified) / len(verified))
        print("geometric paired gain %+.2f%%, pooled CPH %.0f -> %.0f (%+.2f%%)" %
              (100 * gain, rate(controls), rate(trials), 100 * (rate(trials) / rate(controls) - 1)))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    parser.add_argument("--history", type=Path, help="CSV with tier,wave,coins,game_cph in base units. "
                        "Summaries include only pairs with two unique exact matches.")
    args = parser.parse_args()
    rows = list(parse(args.log.read_text().splitlines()))
    if args.history:
        with args.history.open(encoding="utf-8-sig") as f:
            match_history(rows, list(csv.DictReader(f)))
    report(rows)


if __name__ == "__main__":
    main()
