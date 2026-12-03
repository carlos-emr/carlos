#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The blinded sheet on paper and the typed verdicts back (review_print.py). SYNTHETIC rows only: no model, no network.

Run: python3 -m unittest discover -s tools/ai-clinical-summary-eval/document/m8/tests -t tools/ai-clinical-summary-eval/document/m8
"""
import csv
import io
import json
import sys
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path

M8 = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(M8))

import review_print  # noqa: E402
import review_sheet  # noqa: E402

SEP = review_sheet.SEPARATOR


def blind_row(number, text, evidence, **extra):
    row = {"review_id": f"{number:064x}", "document": f"document {number}", "text": text, "evidence": evidence,
           "flags": "", "negated_in_source": "-", "mentions_negated": "no", "facts": "", "verdict": "",
           "confirmed_facts": "", "reviewer": "", "date": "", "note": ""}
    row.update(extra)
    return row


ROWS = [
    blind_row(1, "Cough for three days.", "He has had a cough for three days."),
    blind_row(2, "Start drug A 1 mg daily.", "Start drug A 1 mg daily."),                       # the document's own words
    blind_row(3, "No chest pain.", "Denies chest pain." + SEP + "No fever.", flags="a negative on one side only",
              negated_in_source="chest+pain", mentions_negated="yes", facts="f1 f2"),
    blind_row(4, "Follow up in two weeks <b>x</b> & \"quoted\".", "Review in two weeks <script>alert(1)</script>."),
    blind_row(5, "Allergy: penicillin.", "Allergies: penicillin."),
]


def write_blind(folder, rows=ROWS):
    path = Path(folder) / "review.csv"
    with path.open("w", newline="", encoding="utf-8") as target:
        writer = csv.DictWriter(target, fieldnames=review_sheet.BLIND_FIELDS)
        writer.writeheader()
        writer.writerows(rows)
    return path


def write_typed(folder, lines, header=("row", "verdict", "comment", "facts")):
    path = Path(folder) / "typed.csv"
    with path.open("w", newline="", encoding="utf-8") as target:
        writer = csv.writer(target)
        writer.writerow(header)
        writer.writerows(lines)
    return path


class Fixture(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.folder = Path(self.tmp.name)
        self.sheet = write_blind(self.folder)
        self.code = review_print.sheet_code(ROWS)

    def fill(self, lines, **kw):
        typed = write_typed(self.folder, lines)
        out = self.folder / "filled.csv"
        args = dict(sheet=self.sheet, typed=typed, code=self.code, reviewer="Dr Reviewer", date="2026-12-03", out=out)
        args.update(kw)
        return review_print.run_import(**args), args["out"]


class Print(Fixture):
    def page(self, **kw):
        out = self.folder / "print.html"
        review_print.run_print(self.sheet, out, **kw)
        return out.read_text(encoding="utf-8")

    def test_every_row_has_its_number_statement_passage_five_boxes_and_a_comment_line(self):
        page = self.page()
        for number in range(1, 6):
            self.assertIn(f"Row {number} of 5", page)
        for label in ("Correct", "Wrong", "Not supported", "Misleading quote", "Shouldn&#x27;t be here"):
            self.assertEqual(5, page.count(f"</span>{label}</span>"), label)
        self.assertEqual(5, page.count("Comment: "))
        self.assertIn("He has had a cough for three days.", page)
        self.assertEqual(5, page.count('class="statement"'))

    def test_a_statement_that_is_the_documents_own_words_is_marked_and_the_others_are_not(self):
        page = self.page()
        self.assertEqual(1, page.count("This is the document's own words, copied"))
        before, after = page.split("Row 2 of 5")[0], page.split("Row 2 of 5")[1].split("Row 3 of 5")[0]
        self.assertNotIn("own words, copied", before)
        self.assertIn("own words, copied", after)

    def test_several_passages_are_shown_apart_and_nothing_is_truncated(self):
        page = self.page()
        self.assertIn('<div class="passage">Denies chest pain.</div>', page)
        self.assertIn('<div class="passage">No fever.</div>', page)
        long_text = "word " * 4000
        write_blind(self.folder, [blind_row(1, "A long one.", long_text.strip())])
        out = self.folder / "long.html"
        review_print.run_print(self.sheet, out)
        self.assertIn(long_text.strip(), out.read_text(encoding="utf-8"))

    def test_the_text_of_the_document_cannot_become_markup(self):
        page = self.page()
        self.assertNotIn("<script>alert(1)</script>", page)
        self.assertNotIn("<b>x</b>", page)
        self.assertIn("&lt;script&gt;alert(1)&lt;/script&gt;", page)

    def test_the_page_is_blinded_no_review_id_flag_negation_or_candidate_word_appears(self):
        page = self.page()
        for secret in [row["review_id"] for row in ROWS] + ["a negative on one side only", "chest+pain", "candidate", "baseline",
                                                            "added_negative", "own_words", "kind", "runs"]:
            self.assertNotIn(secret, page, secret)

    def test_hints_are_an_option_and_only_the_sheets_own_flags(self):
        page = self.page(hints=True)
        self.assertIn("a negative on one side only", page)
        self.assertIn("chest+pain", page)
        self.assertNotIn(ROWS[2]["review_id"], page)

    def test_a_row_with_facts_gets_a_facts_line_and_the_others_do_not(self):
        page = self.page()
        self.assertEqual(1, page.count("facts this statement confirms"))
        self.assertIn("Facts: f1 f2", page)

    def test_the_sheet_code_is_on_the_cover_and_every_row(self):
        page = self.page()
        self.assertEqual(1 + 1 + 5, page.count(self.code))  # the title, the cover and each of the five rows
        self.assertEqual(8, len(self.code))

    def test_the_cover_says_fake_and_not_established_and_an_empty_row_is_never_correct(self):
        page = self.page()
        self.assertIn("Clinical validity: not established", page)
        self.assertIn("FAKE", page)
        self.assertIn("never read as correct", page)

    def test_a_candidate_only_sheet_is_refused_because_it_names_what_each_row_is(self):
        path = self.folder / "unblinded.csv"
        with path.open("w", newline="", encoding="utf-8") as target:
            writer = csv.DictWriter(target, fieldnames=review_sheet.FIELDS)
            writer.writeheader()
        with self.assertRaisesRegex(ValueError, "BLINDED sheet"):
            review_print.run_print(path, self.folder / "x.html")
        with self.assertRaisesRegex(ValueError, "BLINDED sheet"):
            review_print.read_blind_sheet(path)

    def test_a_print_file_in_use_is_never_overwritten_and_an_empty_sheet_is_refused(self):
        out = self.folder / "print.html"
        review_print.run_print(self.sheet, out)
        with self.assertRaisesRegex(ValueError, "never overwritten"):
            review_print.run_print(self.sheet, out)
        write_blind(self.folder, [])
        with self.assertRaisesRegex(ValueError, "no rows"):
            review_print.run_print(self.sheet, self.folder / "empty.html")

    def test_the_code_follows_the_sheets_rows_not_its_verdicts(self):
        filled = [dict(row, verdict="correct", reviewer="x") for row in ROWS]
        self.assertEqual(review_print.sheet_code(ROWS), review_print.sheet_code(filled))
        self.assertNotEqual(review_print.sheet_code(ROWS), review_print.sheet_code(ROWS[:-1]))
        self.assertNotEqual(review_print.sheet_code(ROWS), review_print.sheet_code(list(reversed(ROWS))))


class Import(Fixture):
    def test_each_of_the_five_boxes_writes_its_blinded_verdict(self):
        result, out = self.fill([["1", "Correct", "", ""], ["2", "Wrong", "", ""], ["3", "Not supported", "", ""],
                                 ["4", "Misleading quote", "", ""], ["5", "Shouldn't be here", "", ""]])
        self.assertEqual({"rows": 5, "answered": 5, "pending": 0, "code": self.code}, result)
        rows = review_sheet.read_sheet(out, review_sheet.BLIND_FIELDS)
        self.assertEqual(["correct", "wrong", "unsupported", "misleading", "misleading"], [r["verdict"] for r in rows])
        self.assertEqual(["Dr Reviewer"] * 5, [r["reviewer"] for r in rows])
        self.assertEqual("[shouldn't be here]", rows[4]["note"])
        self.assertEqual("", rows[3]["note"])

    def test_the_filled_sheet_passes_the_same_check_as_any_blinded_sheet(self):
        _, out = self.fill([["1", "Correct", "ok", ""], ["3", "Wrong", "", "f1"]])
        verdicts = review_sheet.check_blind_sheet(review_sheet.read_sheet(out, review_sheet.BLIND_FIELDS), ROWS)
        self.assertEqual("correct", verdicts[ROWS[0]["review_id"]])
        self.assertEqual("wrong", verdicts[ROWS[2]["review_id"]])
        self.assertEqual("", verdicts[ROWS[1]["review_id"]])  # not typed: pending, never correct

    def test_the_locked_columns_of_every_row_come_back_exactly_as_generated(self):
        _, out = self.fill([["1", "Correct", "", ""]])
        filled = review_sheet.read_sheet(out, review_sheet.BLIND_FIELDS)
        for field in review_sheet.BLIND_LOCKED:
            self.assertEqual([r[field] for r in ROWS], [r[field] for r in filled], field)

    def test_letters_the_blinded_words_and_any_case_or_punctuation_are_read(self):
        _, out = self.fill([["1", "c", "", ""], ["2", " W ", "", ""], ["3", "N", "", ""], ["4", "MISLEADING", "", ""],
                            ["5", "shouldnt be here", "", ""]])
        rows = review_sheet.read_sheet(out, review_sheet.BLIND_FIELDS)
        self.assertEqual(["correct", "wrong", "unsupported", "misleading", "misleading"], [r["verdict"] for r in rows])
        self.assertIn("shouldn't be here", rows[4]["note"])
        _, out2 = self.fill([["1", "Should not be here", "", ""]], out=self.folder / "filled2.csv")
        self.assertIn("shouldn't be here", review_sheet.read_sheet(out2, review_sheet.BLIND_FIELDS)[0]["note"])

    def test_a_comment_and_facts_are_kept_and_a_comment_alone_leaves_the_row_pending(self):
        _, out = self.fill([["3", "Correct", "checked the chart", "f1 f2"], ["4", "", "unclear to me", ""]])
        rows = review_sheet.read_sheet(out, review_sheet.BLIND_FIELDS)
        self.assertEqual(("correct", "checked the chart", "f1 f2"), (rows[2]["verdict"], rows[2]["note"], rows[2]["confirmed_facts"]))
        self.assertEqual(("", "unclear to me"), (rows[3]["verdict"], rows[3]["note"]))

    def test_a_wrong_sheet_code_refuses_everything(self):
        for bad in ("00000000", "", self.code[:-1], "x" * 8):
            with self.assertRaisesRegex(ValueError, "another printout"):
                self.fill([["1", "Correct", "", ""]], code=bad)
        self.assertFalse((self.folder / "filled.csv").exists())

    def test_the_code_may_be_typed_in_capitals(self):
        result, _ = self.fill([["1", "Correct", "", ""]], code=self.code.upper())
        self.assertEqual(1, result["answered"])

    def test_a_row_that_is_not_on_the_sheet_is_refused(self):
        for bad in ("0", "6", "-1", "1.5", "one", "", "01 "):
            with self.assertRaisesRegex(ValueError, "not a row of this sheet"):
                self.fill([[bad, "Correct", "", ""]], out=self.folder / f"f{abs(hash(bad))}.csv")

    def test_a_row_typed_twice_is_refused_even_when_it_says_the_same(self):
        with self.assertRaisesRegex(ValueError, "typed twice"):
            self.fill([["2", "Correct", "", ""], ["2", "Correct", "", ""]])

    def test_a_verdict_that_is_not_one_of_the_five_boxes_or_names_two_is_refused(self):
        for bad in ("fine", "vague", "quote_ok", "wrong, unsupported", "correct/wrong", "yes", "0"):
            with self.assertRaisesRegex(ValueError, "one of the five boxes"):
                self.fill([["1", bad, "", ""]], out=self.folder / f"g{abs(hash(bad))}.csv")

    def test_a_fact_the_row_does_not_name_is_refused(self):
        with self.assertRaisesRegex(ValueError, "facts do not name"):
            self.fill([["1", "Correct", "", "f1"]])  # row 1 has no facts
        with self.assertRaisesRegex(ValueError, "facts do not name"):
            self.fill([["3", "Correct", "", "f1 f9"]])

    def test_a_reviewer_and_a_date_are_needed(self):
        for kw in ({"reviewer": ""}, {"reviewer": "  "}, {"date": ""}):
            with self.assertRaisesRegex(ValueError, "reviewer and a date"):
                self.fill([["1", "Correct", "", ""]], **kw)

    def test_the_typed_file_may_only_have_the_four_columns(self):
        for header in (("row", "verdict", "reviewer"), ("row",), ("verdict", "comment"), ("row", "row", "verdict")):
            typed = write_typed(self.folder, [], header=header)
            with self.assertRaisesRegex(ValueError, "columns"):
                review_print.read_typed(typed)
        typed = self.folder / "extra.csv"
        typed.write_text("row,verdict\n1,Correct,surplus\n", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "extra columns"):
            review_print.read_typed(typed)

    def test_an_unblinded_sheet_cannot_be_imported_into(self):
        path = self.folder / "unblinded.csv"
        with path.open("w", newline="", encoding="utf-8") as target:
            csv.DictWriter(target, fieldnames=review_sheet.FIELDS).writeheader()
        with self.assertRaisesRegex(ValueError, "BLINDED sheet"):
            review_print.run_import(path, write_typed(self.folder, []), self.code, "r", "d", self.folder / "o.csv")

    def test_a_filled_sheet_in_use_is_never_overwritten(self):
        self.fill([["1", "Correct", "", ""]])
        with self.assertRaisesRegex(ValueError, "never overwritten"):
            self.fill([["1", "Wrong", "", ""]])
        self.assertEqual("correct", review_sheet.read_sheet(self.folder / "filled.csv", review_sheet.BLIND_FIELDS)[0]["verdict"])

    def test_nothing_typed_gives_an_all_pending_sheet(self):
        result, out = self.fill([])
        self.assertEqual({"rows": 5, "answered": 0, "pending": 5, "code": self.code}, result)
        self.assertEqual({""}, {r["verdict"] for r in review_sheet.read_sheet(out, review_sheet.BLIND_FIELDS)})


class Command(Fixture):
    def run_cli(self, *argv):
        buffer = io.StringIO()
        with redirect_stdout(buffer):
            code = review_sheet.main(list(argv))
        return code, buffer.getvalue()

    def test_print_and_import_run_from_the_review_sheet_command(self):
        code, said = self.run_cli("print", "--sheet", str(self.sheet), "--out", str(self.folder / "p.html"))
        self.assertEqual(0, code)
        printed = json.loads(said)
        self.assertEqual((5, self.code), (printed["rows"], printed["code"]))
        typed = write_typed(self.folder, [["2", "Wrong", "", ""]])
        code, said = self.run_cli("import", "--sheet", str(self.sheet), "--typed", str(typed), "--code", self.code,
                                  "--reviewer", "Dr R", "--date", "2026-12-03", "--out", str(self.folder / "f.csv"))
        self.assertEqual(0, code)
        self.assertEqual({"answered": 1, "code": self.code, "pending": 4, "rows": 5}, json.loads(said))

    def test_a_refusal_prints_one_line_and_exits_2(self):
        typed = write_typed(self.folder, [["9", "Correct", "", ""]])
        code, said = self.run_cli("import", "--sheet", str(self.sheet), "--typed", str(typed), "--code", self.code,
                                  "--reviewer", "Dr R", "--date", "2026-12-03", "--out", str(self.folder / "f.csv"))
        self.assertEqual(2, code)
        self.assertTrue(said.startswith("REFUSED: "))
        self.assertFalse((self.folder / "f.csv").exists())


if __name__ == "__main__":
    unittest.main()
