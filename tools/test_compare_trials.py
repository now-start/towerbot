import unittest
from compare_trials import match_history, pairs, parse, rate


def logs(i, trial=False, **changes):
    identity = dict(id=i, strategy="B" if trial else "A", tier=1, trial=str(trial).lower(), context=777)
    start = dict(identity, clean="true", stage="BLENDER", champion="A", candidate="B", method="SIM+Q-learning",
                 pairs=0, controls=int(trial), controlRun=i - 1 if trial else "null")
    end = dict(identity, metric="CPH", explore="false", counted="true", aligned="true",
               complete="true", score=120 if trial else 100, wave=55, coins=120 if trial else 100, minutes=60)
    end.update(changes)
    return [event + " " + " ".join(f"{k}={v}" for k, v in fields.items())
            for event, fields in (("Policy start", start), ("Run summary", end))]


class TestCompareTrials(unittest.TestCase):
    def test_only_one_pair_despite_duplicate_logs(self):
        stream = logs(1) + logs(2, True)
        rows = list(parse(stream * 2))
        self.assertEqual(len(list(pairs(rows))), 1)
        self.assertEqual(rate(rows), 110)
        match_history(rows, [dict(tier="1", wave="55", coins="120", game_cph="121")])
        self.assertNotIn("game_cph", rows[0])
        self.assertEqual(rows[1]["game_cph"], 121)

    def test_do_not_pair_across_contexts_or_guess_at_missing_rows(self):
        for update in (dict(context=778), dict(counted="false"), dict(explore="true"), dict(score="NaN"),
                       dict(coins=130), dict(complete="false"), dict(aligned="false")):
            self.assertFalse(list(pairs(parse(logs(1) + logs(2, True, **update)))))
        for field in ("tier", "context", "stage", "candidate", "champion"):
            a, b = parse(logs(1) + logs(2, True))
            self.assertFalse(list(pairs([a, dict(b, **{field: "other"})])))

    def test_missing_controls_and_dropped_pairs_cannot_substitute_older_baselines(self):
        a, b = parse(logs(1) + logs(2, True))
        self.assertFalse(list(pairs([a, dict(b, pairs="1", controls="2")])))
        self.assertFalse(list(pairs([a, dict(b, controlRun="unseen")])))
        self.assertFalse(list(pairs([a, dict(b, pairs="?")])))
        self.assertFalse(list(pairs([a, {k: v for k, v in b.items() if k != "controls"}])))
        self.assertTrue(list(pairs([dict(a, controls="1"), b])))

    def test_ambiguous_game_rows_do_not_count(self):
        rows = list(parse(logs(1) + logs(2)))
        match_history(rows, [dict(tier="1", wave="55", coins="100", game_cph="110")])
        self.assertFalse(any("game_cph" in row for row in rows))


if __name__ == "__main__":
    unittest.main()
