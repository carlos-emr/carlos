# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The independent adversarial set for the repair layer (see ``repair_adversarial.py``): no model, FAKE notes only."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import repair_adversarial as adversarial  # noqa: E402


class RepairAdversarialTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.built = adversarial.cases()
        cls.rows = [(case, adversarial.run_case(case)) for case in cls.built]

    def test_the_committed_fixture_is_what_the_generator_builds(self):
        committed = json.loads(adversarial.FIXTURE.read_text(encoding='utf-8'))
        self.assertEqual(committed, self.built, 'run: python3 tests/repair_adversarial.py --write')

    def test_the_set_covers_the_families_and_has_the_required_breadth(self):
        families = {case['family'] for case in self.built}
        self.assertEqual({'opposites', 'staff-swap', 'person-swap', 'side-swap', 'side-abbreviation', 'near-miss-citation',
                          'unit-swap', 'unit-swap-copied', 'dose-x10', 'date-shift', 'number-role', 'negation-hidden', 'copied-typo'}, families)
        pairs = {case['id'].split('/')[1] for case in self.built if case['family'] == 'opposites'}
        self.assertGreaterEqual(len(pairs), 30)
        self.assertGreaterEqual(len(self.built), 400)

    def test_every_case_cites_a_passage_the_model_may_cite(self):
        self.assertEqual([], [case['id'] for case, (outcome, _) in self.rows if outcome == 'precondition-failed'])

    def test_every_marker_is_absent_from_its_own_source(self):
        for case in self.built:
            self.assertFalse(adversarial.contains(case['source'], case['marker']), case['id'])

    def test_a_reviewer_that_reports_the_fault_never_ends_in_an_accepted_wrong_point(self):
        known = set(json.loads(adversarial.KNOWN.read_text(encoding='utf-8')))
        accepted = set(adversarial.accepted_ids(self.rows))
        self.assertEqual([], sorted(accepted - known), 'a case the repair layer accepted with its fault and nobody knew about')
        self.assertEqual([], sorted(known - accepted),
                         'a known case is now clean: delete it from fixtures/repair-adversarial-known-accepted.json')


if __name__ == '__main__':
    unittest.main()
