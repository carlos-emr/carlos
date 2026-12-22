#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, version 3 of the License.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
"""Tests of the report converter: python3 -m unittest discover -s scripts/native-forms/report-tools -p 'test_*.py'

Expected numbers are calculated by hand from the coordinates in the test. All layouts are invented.
"""
import contextlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import convert_reports
import legacy_layouts
from legacy_layouts import Expression, Unreadable


class Folder(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)

    def file(self, name, text):
        path = self.root / name
        path.write_text(text if isinstance(text, str) else json.dumps(text), encoding='latin-1')
        return path


class PlacementFiles(Folder):
    def test_java_properties_are_read_as_java_reads_them(self):
        path = self.file('a.txt', '# comment\n! comment\na : 1\nb=2\nc 3\nd = one \\\n   two\na : 4\ne\\ f=\\u00e9\\t.\n')
        self.assertEqual({'b': '2', 'c': '3', 'd': 'one two', 'a': '4', 'e f': '\u00e9\t.'}, legacy_layouts.properties(path))
        self.assertEqual('a', list(legacy_layouts.properties(path))[3], 'the last declaration also decides the order')

    def test_every_length_of_a_line_has_its_meaning(self):
        path = self.file('a.txt', 'name : right, 10, 20, 90, BaseFont.HELVETICA_BOLD, 8\nbox : left, 1, 2, 0, BaseFont.ZAPFDINGBATS, 7, X\n'
                                  'fit : left, 1, 2, 0, BaseFont.COURIER, 7, _, 50\narea : center, 10, 90, 0, BaseFont.TIMES_ITALIC, 9, _, 110, 130, 10\n')
        _, stamps = legacy_layouts.placement(path, 792)
        self.assertEqual([
            {'key': 'name', 'x': 10, 'y': 20, 'align': 'right', 'rotate': 90, 'font': {'family': 'sans', 'bold': True, 'size': 8}},
            {'key': 'box', 'x': 1, 'y': 2, 'literal': 'X', 'font': {'family': 'symbol', 'size': 7}},
            {'key': 'fit', 'x': 1, 'y': 2, 'right': 50, 'font': {'family': 'mono', 'size': 7}},
            {'key': 'area', 'x': 10, 'y': 90, 'align': 'center', 'right': 110, 'bottom': 130, 'leading': 10, 'font': {'family': 'serif', 'italic': True, 'size': 9}}], stamps)

    def test_lines_and_rectangles_are_measured_from_the_bottom(self):
        drawn, _ = legacy_layouts.placement(self.file('a.txt', '__$line1 : 10, 700, 60, 700, 0.5\n__$rectangle1 : 20, 100, 70, 130, 0\n'), 792)
        self.assertEqual([{'kind': 'box', 'x': 20, 'y': 662, 'width': 50, 'height': 30, 'fill': '#ffffff'},
                          {'kind': 'line', 'x': 10, 'y': 92, 'x2': 60, 'y2': 92, 'weight': 0.5}], drawn)

    def test_unknown_directives_are_refused(self):
        for line in ('a : left, 1, 2, 0, BaseFont.HELVETICA, 8, _, 1, 2', 'a : middle, 1, 2, 0, BaseFont.HELVETICA, 8', 'a : left, 1, 2, 0, Wingdings, 8', '__$line : 1, 2, 3'):
            with self.subTest(line), self.assertRaises(Unreadable):
                legacy_layouts.placement(self.file('a.txt', line + '\n'), 792)


class Templates(unittest.TestCase):
    def test_expressions_become_expressions_of_the_report(self):
        cases = {'$P{a}': {'item': 'a'},
                 '$P{a} + ", " + $P{b}': {'concat': [{'item': 'a'}, ', ', {'item': 'b'}]},
                 '$P{a}.equals("1") && StringUtils.isNotBlank($P{b})': {'and': [{'eq': [{'item': 'a'}, '1']}, {'answered': {'item': 'b'}}]},
                 '$P{a}.equals("1") ? "One" : $P{a}.equals("2") ? "Two" : $P{a}': {'map': [{'item': 'a'}, {'1': 'One', '2': 'Two'}, {'item': 'a'}]},
                 'StringUtils.isBlank($P{a}) ? "" : $P{a} + " kg"': {'if': [{'answered': {'item': 'a'}}, {'concat': [{'item': 'a'}, ' kg']}, None]}}
        for source, expected in cases.items():
            with self.subTest(source):
                self.assertEqual(expected, Expression.read(source))

    def test_other_java_is_refused(self):
        for source in ('$P{a}.trim()', 'new java.util.Date()', '$P{a} $P{b}', '$F{a}'):
            with self.subTest(source), self.assertRaises(Unreadable):
                Expression.read(source)


class Conversions(Folder):
    QUESTIONS = {'pages': [{'items': [{'id': 'name', 'type': 'string'}, {'id': 'well', 'type': 'boolean'}, {'id': 'kind', 'type': 'choice'},
                                      {'id': 'note', 'type': 'text'}, {'id': 'spare_1', 'type': 'string'}, {'id': 'age', 'type': 'decimal'}, {'id': 'height', 'type': 'string'}]}]}

    def convert(self, layout, plots=None, **report):
        self.file('form.json', self.QUESTIONS)
        self.file('page.txt', layout)
        sheet = {'id': 'one', 'size': [612, 792], 'layout': {'format': 'placement', 'file': 'page.txt', 'height': 792}}
        profile = {'questions': ['form.json'], 'reports': {'print': {'title': 'FAKE', 'origin': 'top', 'sheets': [sheet], **report}}, **({'plots': plots} if plots else {})}
        self.conversion = convert_reports.Conversion(self.file('profile.json', profile))
        result = self.conversion.result()
        return result['plots'] if plots else result['reports']['print']

    def test_marks_get_their_question_and_their_room(self):
        report = self.convert('NAME : left, 100, 50, 0, BaseFont.HELVETICA, 8\nwell : left, 10, 50, 0, BaseFont.HELVETICA, 8, X\nkind : left, 10, 60, 0, BaseFont.HELVETICA, 8, X\n'
                              'note : left, 10, 100, 0, BaseFont.HELVETICA, 8, _, 210, 130, 10\n__title : left, 1, 2, 0, BaseFont.HELVETICA, 8, FAKE title\n',
                              settings={'edge': 602, 'minSize': 6}, rules=[{'match': 'kind', 'code': '2'}], labels={'spare_(\\d)': 'Spare $1'})
        marks = report['sheets'][0]['marks']
        self.assertEqual({'kind': 'text', 'value': {'item': 'name'}, 'x': 100, 'y': 50, 'width': 502, 'minSize': 6}, marks[0], 'the name is found without case')
        self.assertEqual({'kind': 'mark', 'symbol': 'x', 'when': {'item': 'well'}, 'x': 10, 'y': 50, 'size': 8}, marks[1])
        self.assertEqual({'eq': [{'item': 'kind'}, '2']}, marks[2]['when'])
        # The area is 30 high with lines 10 apart: the first baseline at 110, three lines, 20 + 8 * 1.164 + 0.1 high.
        self.assertEqual((110, 200, 10, True, 29.41), tuple(marks[3][key] for key in ('y', 'width', 'leading', 'wrap', 'height')))
        self.assertEqual(('caption', 'FAKE title'), (marks[4]['kind'], marks[4]['text']))
        self.assertEqual({'family': 'sans', 'size': 8}, report['font'], 'the common font stands once')
        self.assertEqual([{'item': 'spare_1', 'label': 'Spare 1'}, {'item': 'age'}, {'item': 'height'}], report['unplaced'])
        self.assertEqual([], self.conversion.findings)

    def test_nothing_is_lost_without_a_word(self):
        self.convert('gone : left, 1, 2, 0, BaseFont.HELVETICA, 8\npage : 2\n', rules=[{'match': 'other', 'omit': True}])
        self.assertEqual(['print/one: gone is no question', 'print/one: page is neither a place nor omitted', 'print/one: no place for the rule other'], self.conversion.findings)

    def test_a_question_with_a_place_is_not_listed_as_well(self):
        layout = 'name : left, 1, 2, 0, BaseFont.HELVETICA, 8\n'
        self.convert(layout, unplaced=[{'item': 'name'}])
        self.assertEqual(['print: name has a place and is listed as unplaced'], self.conversion.findings)
        self.convert(layout, unplaced=[{'item': 'name'}], rules=[{'match': 'name', 'when': {'item': 'well'}}])
        self.assertEqual([], self.conversion.findings, 'a conditional text may need the entry')

    def test_an_axis_file_becomes_a_plot(self):
        self.file('graph.txt', '__origX : 100\n__origY : 700\n__nMaxPixX : 200\n__nMaxPixY : 100\n__fStartX : 0\n__fEndX : 20\n__fStartY : 0\n__fEndY : 50\n__className : any\nage : height\n')
        plot = self.convert('', plots={'p': {'graph': 'graph.txt', 'x': {'max': 10}, 'series': [{'points': {'x': '$x', 'y': '$y', 'label': '$xName'}}],
                                             'outside': [[[100, 700], [150, 700], [150, 650]]]}})['p']
        self.assertEqual({'min': 0, 'max': 10, 'from': 100, 'to': 200}, plot['x'], 'half of the axis is half of its length')
        self.assertEqual({'min': 0, 'max': 50, 'from': 700, 'to': 600}, plot['y'])
        self.assertEqual([{'x': {'item': 'age'}, 'y': {'number': {'item': 'height'}}, 'label': 'age'}], plot['series'][0]['points'])
        self.assertEqual([{'area': [[0, 0], [5, 0], [5, 25]]}], plot['outside'])

    def test_the_result_is_checked_against_the_schema(self):
        self.file('form.json', self.QUESTIONS)
        self.file('page.txt', 'name : left, 1, 2, 0, BaseFont.HELVETICA, 100\n')
        sheet = {'id': 'one', 'size': [612, 792], 'layout': {'format': 'placement', 'file': 'page.txt'}}
        profile = self.file('profile.json', {'questions': ['form.json'], 'reports': {'print': {'title': 'FAKE', 'sheets': [sheet]}}})
        with contextlib.redirect_stdout(io.StringIO()), self.assertRaises(convert_reports.schema_check.Refused):
            convert_reports.main(profile, self.root / 'out')


if __name__ == '__main__':
    unittest.main()
