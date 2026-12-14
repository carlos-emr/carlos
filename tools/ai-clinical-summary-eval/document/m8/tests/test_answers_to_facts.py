#!/usr/bin/env python3
"""Tests of answers_to_facts.py on FAKE data only: no held-back text, no model.

Run: python3 -m unittest discover -s tools/ai-clinical-summary-eval/document/m8/tests -t tools/ai-clinical-summary-eval/document/m8"""
import contextlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import answers_to_facts as a  # noqa: E402

NOTES = [{"note": "901", "facts": [
    {"n": 1, "star": True, "fact": "FAKE patient was given 5mg of drugx daily.", "quote": "Started drugx 5mg once daily for the cough."},
    {"n": 2, "star": False, "fact": "Follow up in two weeks.", "quote": "Review in two weeks."},
    {"n": 3, "star": False, "fact": "A third thing.", "quote": ""}]},
    {"note": "902", "facts": [{"n": 1, "star": False, "fact": "Allergic to penicillin.", "quote": "Allergy: penicillin."}]}]
LABELS = ["NHSSYN901", "NHSSYN902", "NHSSYN903"]


def page(folder, notes=NOTES):
    path = Path(folder) / "page.html"
    path.write_text('<html><script id="facts" type="application/json">' + json.dumps(notes) + '</script></html>', encoding="utf-8")
    return path


def write(folder, collection, docs):
    d = Path(folder) / collection
    d.mkdir(parents=True, exist_ok=True)
    for name, doc in docs.items():
        (d / (name + ".json")).write_text(json.dumps(doc), encoding="utf-8")


class Convert(unittest.TestCase):
    def verdicts(self, **docs):
        base = {"901-1": {"verdict": "keep"}, "901-2": {"verdict": "fix", "fix": "Review in 2 weeks, sooner if worse."},
                "901-3": {"verdict": "drop"}, "902-1": {"verdict": "keep"}}
        base.update(docs)
        return base

    def test_keep_fix_drop_and_added_become_facts_in_the_sheets_shape(self):
        facts, summary = a.convert(NOTES, self.verdicts(), {"901-add": {"note": "901", "text": "A missed fact about 40mg.\n★ A critical miss.\n\n"}}, LABELS)
        first = facts["NHSSYN901"]
        self.assertEqual(["f1", "f2", "a1", "a2"], [e["id"] for e in first])   # f3 was dropped
        self.assertEqual("page", first[0]["source"])
        self.assertEqual("Started drugx 5mg once daily for the cough.", first[0]["quote"])
        self.assertTrue(first[0]["critical"])
        self.assertEqual("fixed", first[1]["source"])
        self.assertNotIn("quote", first[1])                 # the old quote described the old wording
        self.assertEqual("Review in 2 weeks, sooner if worse.", first[1]["statement"])
        self.assertEqual([False, True], [e["critical"] for e in first[2:]])
        self.assertEqual("A critical miss.", first[3]["statement"])
        self.assertEqual({"keep": 1, "fix": 1, "drop": 1, "pending": 0, "added": 2}, {k: summary[0][k] for k in ("keep", "fix", "drop", "pending", "added")})
        self.assertEqual(["f1"], [e["id"] for e in facts["NHSSYN902"]])
        self.assertNotIn("NHSSYN903", facts)

    def test_a_list_bullet_is_not_a_star_but_a_star_against_the_text_or_after_a_bullet_is(self):
        text = "* Bulleted fact one.\n- Bulleted fact two.\n• Bulleted fact three.\n*Starred fact.\n* ★ Bulleted starred fact.\n*\n"
        facts, summary = a.convert(NOTES, self.verdicts(), {"901-add": {"note": "901", "text": text}}, LABELS)
        added = [e for e in facts["NHSSYN901"] if e["source"] == "added"]
        self.assertEqual(["Bulleted fact one.", "Bulleted fact two.", "Bulleted fact three.", "Starred fact.", "Bulleted starred fact."],
                         [e["statement"] for e in added])
        self.assertEqual([False, False, False, True, True], [e["critical"] for e in added])
        self.assertEqual(5, summary[0]["added"])

    def test_a_fact_without_an_answer_is_pending_never_kept_and_refuses_the_run(self):
        answers = self.verdicts()
        del answers["901-2"]
        with self.assertRaisesRegex(ValueError, "no answer yet"):
            a.convert(NOTES, answers, {}, LABELS)
        facts, summary = a.convert(NOTES, answers, {}, LABELS, allow_pending=True)
        self.assertEqual(["f1"], [e["id"] for e in facts["NHSSYN901"]])
        self.assertEqual(1, summary[0]["pending"])
        facts2, _ = a.convert(NOTES, self.verdicts(**{"901-2": {"verdict": ""}}), {}, LABELS, allow_pending=True)
        self.assertNotIn("f2", [e["id"] for e in facts2["NHSSYN901"]])

    def test_refusals(self):
        for bad, pattern in ((self.verdicts(**{"901-2": {"verdict": "fix", "fix": "  "}}), "no new statement"),
                             (self.verdicts(**{"901-1": {"verdict": "maybe"}}), "not keep, fix or drop"),
                             (self.verdicts(**{"999-1": {"verdict": "keep"}}), "name no fact")):
            with self.assertRaisesRegex(ValueError, pattern):
                a.convert(NOTES, bad, {}, LABELS)
        with self.assertRaisesRegex(ValueError, "name no note"):
            a.convert(NOTES, self.verdicts(), {"777-add": {"text": "x"}}, LABELS)
        with self.assertRaisesRegex(ValueError, "exactly one"):
            a.convert(NOTES, self.verdicts(), {}, ["NHSSYN901"])            # note 902 has no document
        with self.assertRaisesRegex(ValueError, "exactly one"):
            a.convert(NOTES, self.verdicts(), {}, LABELS + ["other-901"])    # two documents for note 901

    def test_patterns_are_numbers_then_up_to_three_long_words_by_their_first_six_letters(self):
        groups = a.pattern_groups("Dose 5mg and 12.5 units given", "Administered paracetamol 500mg orally, tolerated, observed hourly")
        self.assertEqual([["5"], ["12.5"]], groups[:2])
        self.assertEqual(3, len(groups) - 2)
        self.assertTrue(all(len(w[0]) <= 6 for w in groups[2:]))
        self.assertEqual([], a.pattern_groups("It is so"))
        self.assertEqual([["admini"]], a.pattern_groups("Administered")[0:1])

    def test_the_groups_of_a_statement_are_found_in_a_paraphrase_that_keeps_its_numbers_and_stems(self):
        groups = a.pattern_groups("Started drugx 5 daily", "Started drugx 5 daily")
        self.assertEqual([["5"], ["starte"], ["drugx"], ["daily"]], groups)
        text = "he was started on drugx, 5 once daily"
        self.assertTrue(all(any(word in text for word in group) for group in groups))
        self.assertFalse(all(any(word in "no relevant words here at all" for word in group) for group in groups))


class Cli(unittest.TestCase):
    def run_cli(self, folder, answers, extra=()):
        freeze = Path(folder) / "freeze.json"
        freeze.write_text(json.dumps({"documents": {"holdout": [{"label": l} for l in LABELS]}}), encoding="utf-8")
        buffer = io.StringIO()
        with contextlib.redirect_stdout(buffer):
            code = a.main(["--page-html", str(page(folder)), "--answers", str(Path(folder) / "ans"), "--freeze", str(freeze),
                           "--out", str(Path(folder) / "facts.json"), *extra])
        return code, buffer.getvalue()

    def test_stdout_has_counts_only_and_the_files_are_private_with_a_sidecar_that_holds_no_text(self):
        with tempfile.TemporaryDirectory() as folder:
            write(Path(folder) / "ans", "verdicts", {"901-1": {"verdict": "keep"}, "901-2": {"verdict": "fix", "fix": "Review in 2 weeks"}})
            code, said = self.run_cli(folder, None, ("--allow-pending",))
            self.assertEqual(0, code)
            for secret in ("drugx", "Review in", "penicillin", "NHSSYN", "901"):
                self.assertNotIn(secret, said)
            out = Path(folder) / "facts.json"
            self.assertEqual(0o600, out.stat().st_mode & 0o777)
            sidecar = (Path(folder) / "facts.summary.json").read_text(encoding="utf-8")
            for secret in ("drugx", "Review in", "NHSSYN", "penicillin"):
                self.assertNotIn(secret, sidecar)
            self.assertEqual(2, json.loads(sidecar)["totals"]["pending"])   # 901-3 and 902-1 have no answer
            written = json.loads(out.read_text(encoding="utf-8"))
            self.assertEqual(["NHSSYN901", "NHSSYN902"], sorted(written))      # a note with nothing answered is an empty list
            self.assertEqual([], written["NHSSYN902"])

    def test_an_existing_output_is_never_overwritten_and_a_refusal_prints_one_line_without_text(self):
        with tempfile.TemporaryDirectory() as folder:
            write(Path(folder) / "ans", "verdicts", {"901-1": {"verdict": "keep"}})
            code, said = self.run_cli(folder, None)
            self.assertEqual(2, code)
            self.assertTrue(said.startswith("REFUSED: "))
            for secret in ("drugx", "penicillin"):
                self.assertNotIn(secret, said)
            self.assertFalse((Path(folder) / "facts.json").exists())


if __name__ == "__main__":
    unittest.main()
