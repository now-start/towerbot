from contextlib import redirect_stdout
from io import StringIO
import unittest
from compare_trials import match_history, pairs, parse, rate, report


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


    def test_first_q_nomination_can_replace_only_an_untried_pending_candidate(self):
        old = logs(1)
        old[0] = old[0].replace("candidate=B", "candidate=C").replace(
            "method=SIM+Q-learning", "method=evolution").replace("controls=0", "controls=1")
        event = "D TowerBot: Candidate tier=1 method=SIM + Q-learning pool=6 evaluations=0"
        new = logs(2, True)
        stream = old + [event] + new
        matches = list(pairs(parse(stream * 2)))
        self.assertEqual([(a["candidate"], b["candidate"]) for a, b in matches], [("C", "B")])
        for invalid in ([], [event.replace("tier=1", "tier=2")], [event.replace("SIM + ", "")],
                        [event, "Trial deferred tier=1"], [event, "Candidate tier=1 method=SIM pool=5"]):
            self.assertFalse(list(pairs(parse(old + invalid + new))))
        a, b = parse(stream)
        for field in ("tier", "context", "stage", "champion", "controlRun", "strategy"):
            self.assertFalse(list(pairs([a, dict(b, **{field: "other"})])))
        self.assertFalse(list(pairs([dict(a, method="SIM+Q-learning"), b])))
        self.assertFalse(list(pairs([dict(a, pairs="1"), dict(b, pairs="1", controls="2")])))
        self.assertFalse(list(pairs([a, dict(b, controls="2")])))
        self.assertFalse(list(pairs([a, dict(a, id="2"), dict(b, id="3")])))
        self.assertEqual(len(list(pairs([a, b, dict(b, id="3")]))), 1)

    def test_history_disagreement_is_explicit_and_never_replaces_logged_coins(self):
        rows = list(parse(logs(1) + logs(2, True, wave=65)))
        history = [dict(tier="1", wave="55", coins="100", game_cph="999"),
                   dict(tier="1", wave="65", coins="120000", game_cph="121")]
        match_history(rows, history)
        self.assertEqual(rows[1]["coins"], 120)
        self.assertNotIn("game_cph", rows[1])
        out = StringIO()
        with redirect_stdout(out):
            report(rows)
        self.assertIn("coin mismatch", out.getvalue())
        self.assertIn("log coins 120.0 CSV coins [120000.0]", out.getvalue())
        self.assertNotIn("geometric paired gain", out.getvalue())
        self.assertNotIn("pooled CPH", out.getvalue())

    def test_only_exact_unique_pairs_enter_history_checked_summary(self):
        rows = list(parse(logs(1) + logs(2, True, wave=65) + logs(3, wave=75)
                          + logs(4, True, wave=85, coins=60, score=60)))
        history = [dict(tier="1", wave=str(w), coins=str(c), game_cph="777")
                   for w, c in ((55, 100), (65, 120), (75, 100), (85, 61))]
        for other in (history, history[:-1], history[:-1] + [dict(history[-1], coins="60")] * 2):
            match_history(rows, other)
            out = StringIO()
            with redirect_stdout(out):
                report(rows)
            self.assertIn("Pairs in summary: 1 of 2", out.getvalue())
            self.assertIn("geometric paired gain +20.00%, pooled CPH 100 -> 120", out.getvalue())


if __name__ == "__main__":
    unittest.main()
