# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Offline tests of the model-free PDF text measure, on short SYNTHETIC texts."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import measure_pdf_text as m


class Locate(unittest.TestCase):
    def step(self, source, excerpt):
        place = m.locate(source, excerpt)
        return place and place[2]

    def test_a_plain_match_is_exact_and_a_blank_excerpt_is_never_found(self):
        self.assertEqual("exact", self.step("Take drug A 5 mg daily.", "drug A 5 mg"))
        self.assertIsNone(m.locate("Take drug A.", ""))
        self.assertIsNone(m.locate("Take drug A.", "drug B"))

    def test_a_word_broken_at_a_line_end_is_read_with_the_hyphen_and_break_dropped(self):
        source = "Review the Placehold-\ner results."
        place = m.locate(source, "Placeholder results")
        self.assertEqual("drop_hyphen", place[2])
        self.assertEqual("Placehold-\ner results", source[place[0]:place[1]])  # mapped back to the document's own text

    def test_a_compound_keeps_its_hyphen_when_only_the_break_is_dropped(self):
        source = "Start amoxicillin-\nclavulanate twice daily."
        self.assertEqual("drop_break", self.step(source, "amoxicillin-clavulanate twice"))
        self.assertEqual("drop_hyphen", self.step(source, "amoxicillinclavulanate twice"))
        self.assertIsNone(m.locate(source, "amoxicillin clavulanate"))

    def test_spaces_around_the_break_and_crlf_are_looked_past(self):
        self.assertEqual("drop_hyphen", self.step("Placehold- \t\r\n  er text", "Placeholder text"))
        self.assertEqual("drop_hyphen", self.step("Placehold‐\ner text", "Placeholder text"))

    def test_a_range_a_capital_a_blank_line_and_a_hyphen_inside_a_line_are_never_dropped(self):
        for source, excerpt in (("Potassium 3.5-\n5.0 mmol/L", "3.55.0"), ("Dr Smith-\nJones saw", "SmithJones"),
                                ("word-\n\nnext", "wordnext"), ("a well-known drug", "wellknown")):
            with self.subTest(source):
                self.assertIsNone(m.locate(source, excerpt))
        self.assertEqual("exact", self.step("Potassium 3.5-\n5.0 mmol/L", "3.5-\n5.0"))

    def test_a_soft_hyphen_is_skipped_wherever_it_is(self):
        self.assertEqual("drop_hyphen", self.step("A Plac­eholder here", "Placeholder"))
        self.assertEqual("drop_hyphen", self.step("A Placeholder­ here", "Placeholder here"))

    def test_the_document_is_never_changed_by_a_search(self):
        source = "Placehold-\ner"
        m.locate(source, "Placeholder")
        self.assertEqual("Placehold-\ner", source)

    def test_a_line_end_hyphen_before_a_uppercase_letter_is_not_a_split(self):
        self.assertEqual([], m.splits("Smith-\nJones"))
        self.assertEqual(1, len(m.splits("Placehold-\ner")))


class Measure(unittest.TestCase):
    NOTE = "Patient takes metformin 500 mg twice daily. Blood pressure was 128/82 mmHg.\nReview in 2 weeks."

    def test_an_unchanged_text_keeps_everything(self):
        row = m.measure_entry(self.NOTE, self.NOTE)
        self.assertEqual(1.0, row["char_ratio"])
        self.assertEqual((1.0, 1.0, 1.0), (row["sentences_exact"], row["sentences_after_helper"], row["numbers_kept"]))
        self.assertEqual((0, 0), (row["line_end_hyphen_breaks"], row["soft_hyphens"]))

    def test_a_hyphen_break_loses_a_sentence_exactly_but_the_helper_gets_it_back(self):
        pdf = "Patient takes metfor-\nmin 500 mg twice daily. Blood pressure was 128/82 mmHg.\nReview in 2 weeks."
        row = m.measure_entry(self.NOTE, pdf)
        self.assertLess(row["sentences_exact"], 1.0)
        self.assertEqual(1.0, row["sentences_after_helper"])
        self.assertEqual(1, row["line_end_hyphen_breaks"])
        self.assertEqual(1.0, row["numbers_kept"])

    def test_a_lost_number_is_counted_and_whitespace_differences_do_not_hide_a_kept_one(self):
        pdf = self.NOTE.replace("500 mg", "500 mg").replace("128/82", "128/8")
        row = m.measure_entry(self.NOTE, pdf)
        tokens = m.numbers(self.NOTE)
        self.assertIn("500 mg", tokens)
        self.assertLess(row["numbers_kept"], 1.0)
        self.assertGreater(row["numbers_kept"], 0.0)

    def test_soft_hyphens_are_counted(self):
        self.assertEqual(2, m.measure_entry(self.NOTE, "Pa­tient" + self.NOTE[7:] + "­")["soft_hyphens"])


def pdfs_of(mapping, layout="letter"):
    return [{"label": label, "layout": layout, "text": text} for label, text in mapping.items()]


class Replay(unittest.TestCase):
    def test_each_quote_is_sorted_by_how_it_is_found(self):
        notes = {"D1": "The plan is to start metformin today.", "D2": "Allergy: penicillin."}
        pdf = pdfs_of({"D1": "The plan is to start metfor-\nmin today.", "D2": "Allergy: penicillin."})
        records = [
            {"label": "D1", "accepted": True, "output": {"points": [{"text": "x", "evidence": ["The plan is to start"]},
                                                                      {"text": "y", "evidence": ["start metformin today."]}]}},
            {"label": "D2", "accepted": True, "output": {"points": [{"text": "z", "evidence": ["Allergy: penicillin."]}]}},
            {"label": "D3", "accepted": True, "output": {"points": [{"text": "w", "evidence": ["ignored: no PDF"]}]}},
            {"label": "D2", "accepted": False}]
        totals, by_layout = m.replay(records, notes, pdf)
        self.assertEqual((3, 2), (totals["quotes"], totals["documents"]))
        self.assertEqual(2, totals["in_pdf_exact"])
        self.assertEqual(1, totals["in_pdf_via_drop_hyphen"])
        self.assertEqual(0, totals["not_in_pdf"])
        self.assertEqual(3, totals["in_note"])  # every quote was copied from the clean note
        self.assertEqual({"letter"}, set(by_layout))

    def test_a_quote_the_pdf_text_lost_is_counted_as_not_found(self):
        totals, _ = m.replay([{"label": "D", "accepted": True, "output": {"points": [{"evidence": ["a lost passage"]}]}}],
                             {"D": "a lost passage"}, pdfs_of({"D": "something else entirely"}))
        self.assertEqual((1, 1, 0), (totals["not_in_pdf"], totals["in_note"], totals["in_pdf_exact"]))

    def test_a_plain_line_wrap_inside_a_quote_is_not_found_and_each_pdf_of_a_document_counts_under_its_layout(self):
        note = "Start metformin 500 mg twice daily after meals."
        record = {"label": "D", "accepted": True, "output": {"points": [{"evidence": [note]}]}}
        pdfs = [{"label": "D", "layout": "letter", "text": note},
                {"label": "D", "layout": "columns", "text": "Start metformin 500 mg\ntwice daily after meals."}]
        totals, by_layout = m.replay([record], {"D": note}, pdfs)
        self.assertEqual((1, 0), (by_layout["letter"]["in_pdf_exact"], by_layout["letter"]["not_in_pdf"]))
        self.assertEqual((0, 1), (by_layout["columns"]["in_pdf_exact"], by_layout["columns"]["not_in_pdf"]))
        self.assertEqual(2, totals["quotes"])


class Labels(unittest.TestCase):
    def test_a_name_maps_to_its_label_and_never_to_a_longer_one(self):
        labels = ["NHSSYN004", "NHSSYN0041", "NHSSYN001-case-a"]
        self.assertEqual("NHSSYN004", m.label_for("NHSSYN004.pdf", labels))
        self.assertEqual("NHSSYN004", m.label_for("NHSSYN004-clinic-letter.PDF", labels))
        self.assertEqual("NHSSYN0041", m.label_for("NHSSYN0041.pdf", labels))
        self.assertEqual("NHSSYN001-case-a", m.label_for("NHSSYN001-case-a.pdf", labels))
        self.assertIsNone(m.label_for("NHSSYN099.pdf", labels))
        self.assertIsNone(m.label_for("NHSSYN0040.pdf", labels))


class WholeRun(unittest.TestCase):
    def test_a_manifest_is_measured_for_development_entries_only_and_the_markdown_has_no_text(self):
        development = [{"label": "NHSSYN004", "fixture": "F4", "note_index": 0}]
        notes = {"NHSSYN004": "Patient takes metformin 500 mg twice daily. Review in 2 weeks."}
        manifest = {"entries": [
            {"name": "NHSSYN004.pdf", "text": "Patient takes metfor-\nmin 500 mg twice daily. Review in 2 weeks."},
            {"name": "NHSSYN034.pdf", "text": "A held-back note text that must never be measured or named."},
            {"name": "NHSSYN004-copy.pdf", "text": "second entry for the same note"}]}
        report = m.run(manifest, development, lambda entry: notes[entry["label"]], [], None)
        # Without a plan a name maps by label: NHSSYN004.pdf and NHSSYN004-copy.pdf are both development entries.
        self.assertEqual((2, 1), (report["entries_measured"], report["entries_ignored"]))
        markdown = m.render_markdown(report)
        self.assertIn("NHSSYN004", markdown)
        for text in ("NHSSYN034", "held-back", "metformin", "second entry"):
            self.assertNotIn(text, markdown)

    def plan_case(self):
        note = "Patient takes metformin 500 mg twice daily. Review in 2 weeks."
        development = [{"label": "NHSSYN004", "fixture": "F4", "note_index": 0, "document_sha256": m.sha(note)}]
        manifest = {"entries": [
            {"name": "NHSSYN004-letter.pdf", "text": note},
            {"name": "NHSSYN004-columns.pdf", "text": "Patient takes metformin 500 mg\ntwice daily. Review in 2 weeks."},
            {"name": "NHSSYN034.pdf", "text": "held-back text"},
            {"name": "NHSSYN004-changed-source.pdf", "text": note},
            {"name": "NOT-IN-THE-PLAN.pdf", "text": note}]}
        plan = [{"name": "NHSSYN004-letter.pdf", "label": "NHSSYN004", "fixture": "F4", "note_index": 0,
                 "layout": "letter", "source_sha256": m.sha(note), "pdf_sha256": "p1"},
                {"name": "NHSSYN004-columns.pdf", "label": "NHSSYN004", "fixture": "F4", "note_index": 0,
                 "layout": "columns", "source_sha256": m.sha(note), "pdf_sha256": "p2"},
                {"name": "NHSSYN034.pdf", "label": "NHSSYN034", "fixture": "F34", "note_index": 0,
                 "layout": "letter", "source_sha256": m.sha("held"), "pdf_sha256": "p3"},
                {"name": "NHSSYN004-changed-source.pdf", "label": "NHSSYN004", "fixture": "F4", "note_index": 0,
                 "layout": "letter", "source_sha256": m.sha("a different source"), "pdf_sha256": "p4"}]
        return development, manifest, plan, note

    def test_with_a_plan_entries_map_by_the_plan_and_are_reported_by_layout(self):
        development, manifest, plan, note = self.plan_case()
        report = m.run(manifest, development, lambda entry: note, [], None, plan)
        self.assertEqual((2, 3), (report["entries_measured"], report["entries_ignored"]))
        self.assertEqual({"letter", "columns"}, set(report["by_layout"]))
        self.assertEqual(1.0, report["by_layout"]["letter"]["sentences_exact"])
        self.assertLess(report["by_layout"]["columns"]["sentences_exact"], 1.0)
        markdown = m.render_markdown(report)
        self.assertIn("| columns | 1 |", markdown)
        for text in ("NHSSYN034", "held-back", "NOT-IN-THE-PLAN", "changed-source"):
            self.assertNotIn(text, markdown)

    def test_the_replay_is_reported_by_layout(self):
        development, manifest, plan, note = self.plan_case()
        records = [{"label": "NHSSYN004", "accepted": True,
                    "output": {"points": [{"evidence": ["Patient takes metformin 500 mg twice daily."]}]}}]
        report = m.run(manifest, development, lambda entry: note, ["dev.jsonl"], lambda path: records, plan)
        layouts = report["replay_by_layout"]["dev.jsonl"]
        self.assertEqual(1, layouts["letter"]["in_pdf_exact"])
        self.assertEqual(1, layouts["columns"]["not_in_pdf"])
        self.assertIn("## Replay of recorded answers: dev.jsonl", m.render_markdown(report))


if __name__ == "__main__":
    unittest.main()
