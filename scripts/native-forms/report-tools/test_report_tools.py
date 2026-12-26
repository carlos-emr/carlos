#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

from defusedxml.common import DefusedXmlException
from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_boxes
import check_scales
import convert_reports
import legacy_layouts
from legacy_layouts import Expression, Unreadable
from printed_columns import Paper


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
        path = self.file('a.txt', 'name : right, 10, 20, 90, BaseFont.HELVETICA;bold, 8\nbox : left, 1, 2, 0, BaseFont.ZAPFDINGBATS, 7, X\n'
                                  'fit : left, 1, 2, 0, BaseFont.COURIER, 7, _, 50\narea : center, 10, 90, 0, BaseFont.TIMES_ITALIC, 9, _, 110, 130, 10\n')
        _, stamps = legacy_layouts.placement(path, 792)
        self.assertEqual([
            {'key': 'name', 'x': 10, 'y': 20, 'align': 'right', 'rotate': 90, 'font': {'family': 'sans', 'bold': True, 'size': 8}},
            {'key': 'box', 'x': 1, 'y': 2, 'literal': 'X', 'font': {'family': 'symbol', 'size': 7}},
            {'key': 'fit', 'x': 1, 'y': 2, 'right': 50, 'font': {'family': 'mono', 'size': 7}},
            {'key': 'area', 'x': 10, 'y': 90, 'align': 'center', 'right': 110, 'bottom': 130, 'leading': 10, 'font': {'family': 'mono', 'size': 9}}], stamps)

    def test_a_font_that_the_old_program_did_not_know_is_its_fixed_font(self):
        names = ('HELVETICA', 'HELVETICA_OBLIQUE', 'HELVETICA_BOLD', 'TIMES_ROMAN', 'TIMES_ROMAN;bold', 'COURIER_BOLD')
        names = [f'BaseFont.{name}' for name in names] + ['BaseFone.HELVETICA']
        path = self.file('a.txt', ''.join(f'a{at} : left, 1, 2, 0, {name}, 8\n' for at, name in enumerate(names)))
        _, stamps = legacy_layouts.placement(path, 792)
        self.assertEqual([{'family': 'sans', 'size': 8}, {'family': 'sans', 'italic': True, 'size': 8}, {'family': 'mono', 'size': 8}, {'family': 'mono', 'size': 8},
                          {'family': 'mono', 'bold': True, 'size': 8}, {'family': 'mono', 'size': 8}, {'family': 'mono', 'size': 8}], [stamp['font'] for stamp in stamps])

    def test_lines_and_rectangles_are_measured_from_the_bottom(self):
        drawn, _ = legacy_layouts.placement(self.file('a.txt', '__$line1 : 10, 700, 60, 700, 0.5\n__$rectangle1 : 20, 100, 70, 130, 0\n'), 792)
        self.assertEqual([{'kind': 'box', 'x': 20, 'y': 662, 'width': 50, 'height': 30, 'fill': '#ffffff'},
                          {'kind': 'line', 'x': 10, 'y': 92, 'x2': 60, 'y2': 92, 'weight': 0.5}], drawn)

    def test_unknown_directives_are_refused(self):
        for line in ('a : left, 1, 2, 0, BaseFont.HELVETICA, 8, _, 1, 2', 'a : middle, 1, 2, 0, BaseFont.HELVETICA, 8', '__$line : 1, 2, 3'):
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


class TemplateFiles(Folder):
    BODY = '<jasperReport><pageHeader height="20"><element kind="line" x="1" y="2" width="30" height="1">%s</element></pageHeader></jasperReport>'

    def test_a_line_has_the_weight_of_its_pen(self):
        for pen, weight in (('', 1), ('<pen lineStyle="Solid"/>', 1), ('<pen lineWidth="0.5"/>', 0.5)):
            drawn, _ = legacy_layouts.template(self.file('a.jrxml', self.BODY % pen), 1)
            self.assertEqual([{'kind': 'line', 'x': 1, 'y': 2, 'x2': 31, 'y2': 2, 'weight': weight}], drawn)

    def test_a_document_type_is_refused(self):
        path = self.file('a.jrxml', '<!DOCTYPE jasperReport [<!ENTITY a "FAKE">]>' + self.BODY % '')
        with self.assertRaises(DefusedXmlException):
            legacy_layouts.template(path, 1)


class Conversions(Folder):
    QUESTIONS = {'pages': [{'items': [{'id': 'name', 'type': 'string'}, {'id': 'well', 'type': 'boolean'}, {'id': 'kind', 'type': 'choice', 'options': [{'code': '1', 'display': 'FAKE one'}, {'code': '2', 'display': 'FAKE two'}]},
                                      {'id': 'note', 'type': 'text'}, {'id': 'spare_1', 'type': 'string'}, {'id': 'age', 'type': 'decimal'}, {'id': 'height', 'type': 'string'}]}]}

    def convert(self, layout, plots=None, codes=None, **report):
        self.file('form.json', self.QUESTIONS)
        self.file('page.txt', layout)
        sheet = {'id': 'one', 'size': [612, 792], 'layout': {'format': 'placement', 'file': 'page.txt', 'height': 792}}
        profile = {'questions': ['form.json'], 'reports': {'print': {'title': 'FAKE', 'origin': 'top', 'sheets': [sheet], **report}}, **({'plots': plots} if plots else {}), **({'codes': codes} if codes else {})}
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

    def test_a_place_that_is_left_out_takes_no_room(self):
        layout = 'name : left, 120, 440, 0, BaseFont.HELVETICA, 8\nheight : left, 121, 441, 0, BaseFont.HELVETICA, 8\nage : left, 300, 440, 0, BaseFont.HELVETICA, 8\n'
        near = {'edge': 602, 'line': {'within': 4, 'gap': 5}}
        self.assertEqual(175, self.convert(layout, settings=near, rules=[{'match': 'height', 'omit': True}])['sheets'][0]['marks'][0]['width'], 'up to the age, less the gap')
        self.assertEqual([], self.conversion.findings)
        self.convert(layout, settings=near)
        self.assertIn('no room at 120,440', self.conversion.findings[0], 'a place that is printed still does')

    def test_nothing_is_lost_without_a_word(self):
        self.convert('gone : left, 1, 2, 0, BaseFont.HELVETICA, 8\npage : 2\n', rules=[{'match': 'other', 'omit': True}])
        self.assertEqual(['print/one: gone is no question', 'print/one: page is neither a place nor omitted', 'print/one: no place for the rule other'], self.conversion.findings)

    def test_a_question_with_a_place_is_not_listed_as_well(self):
        layout = 'name : left, 1, 2, 0, BaseFont.HELVETICA, 8\n'
        self.convert(layout, unplaced=[{'item': 'name'}])
        self.assertEqual(['print: name has a place and is listed as unplaced'], self.conversion.findings)
        self.convert(layout, unplaced=[{'item': 'name'}], rules=[{'match': 'name', 'when': {'item': 'well'}}])
        self.assertEqual([], self.conversion.findings, 'a conditional text may need the entry')

    def test_a_choice_prints_its_words_or_is_reported(self):
        layout = 'kind : left, 1, 2, 0, BaseFont.HELVETICA, 8\n'
        value = self.convert(layout)['sheets'][0]['marks'][0]['value']
        self.assertEqual({'item': 'kind'}, value)
        self.assertEqual(['print/one: kind prints the code of a choice'], self.conversion.findings)
        self.convert(layout, codes='kind')
        self.assertEqual([], self.conversion.findings, 'the paper shows the code on purpose')
        value = self.convert(layout, rules=[{'match': 'kind', 'words': True}])['sheets'][0]['marks'][0]['value']
        # An unknown code stays on the paper as it was stored.
        self.assertEqual({'map': [{'item': 'kind'}, {'1': 'FAKE one', '2': 'FAKE two'}, {'item': 'kind'}]}, value)
        self.assertEqual([], self.conversion.findings)

    def test_questions_without_a_place_belong_to_the_named_sheets(self):
        entries = self.convert('name : left, 1, 2, 0, BaseFont.HELVETICA, 8\n', unplacedSheets=['one'], unplaced=[{'item': 'age', 'print': 'omit', 'reason': 'FAKE'}, {'item': 'well', 'sheets': ['two']}])['unplaced']
        self.assertEqual({'age': None, 'well': ['two'], 'kind': ['one'], 'note': ['one'], 'spare_1': ['one'], 'height': ['one']}, {entry['item']: entry.get('sheets') for entry in entries})

    def test_an_axis_file_becomes_a_plot(self):
        self.file('graph.txt', '__origX : 100\n__origY : 700\n__nMaxPixX : 200\n__nMaxPixY : 100\n__fStartX : 0\n__fEndX : 20\n__fStartY : 0\n__fEndY : 50\n__className : any\nage : height\n')
        plot = self.convert('', plots={'p': {'graph': 'graph.txt', 'x': {'max': 10}, 'series': [{'points': {'x': '$x', 'y': '$y', 'label': '$xName'}}],
                                             'outside': [[[100, 700], [150, 700], [150, 650]]], 'notices': {'x': 72, 'y': 4, 'width': 500, 'height': 29}}})['p']
        self.assertEqual({'min': 0, 'max': 10, 'from': 100, 'to': 200}, plot['x'], 'half of the axis is half of its length')
        self.assertEqual({'min': 0, 'max': 50, 'from': 700, 'to': 600}, plot['y'])
        self.assertEqual([{'x': {'item': 'age'}, 'y': {'number': {'item': 'height'}}, 'label': 'age'}], plot['series'][0]['points'])
        self.assertEqual([{'area': [[0, 0], [5, 0], [5, 25]]}], plot['outside'])
        self.assertEqual({'x': 72, 'y': 4, 'width': 500, 'height': 29}, plot['notices'])

    def test_the_result_is_checked_against_the_schema(self):
        self.file('form.json', self.QUESTIONS)
        self.file('page.txt', 'name : left, 1, 2, 0, BaseFont.HELVETICA, 100\n')
        sheet = {'id': 'one', 'size': [612, 792], 'layout': {'format': 'placement', 'file': 'page.txt'}}
        profile = self.file('profile.json', {'questions': ['form.json'], 'reports': {'print': {'title': 'FAKE', 'sheets': [sheet]}}})
        with contextlib.redirect_stdout(io.StringIO()), self.assertRaises(convert_reports.schema_check.Refused):
            convert_reports.main(profile, self.root / 'out')


def ruled(file, scale=4, words=(), rows=(), sides=()):
    """A page of 200 by 100 points: upright lines at 50, 90 and 150 down to 40, and one at 120 that is only the frame of a small box at 10.
    words: (text, x, y) of letters that the art only draws, which begin at x on the base line y. rows: heights of ruled lines from 10 to 180.
    sides: places of upright lines from 20 to the end of the page."""
    image = Image.new('RGB', (200 * scale, 100 * scale), 'white')
    draw = ImageDraw.Draw(image)
    for x, bottom in ((50, 40), (90, 40), (150, 40), (120, 13)):
        draw.line([(x * scale, 0), (x * scale, bottom * scale)], fill='black', width=2)
    for text, x, y in words:
        draw.text((x * scale, y * scale), text, fill='black', anchor='ls', font=ImageFont.truetype('DejaVuSans.ttf', 6 * scale))
    for y in rows:
        draw.line([(10 * scale, y * scale), (180 * scale, y * scale)], fill='black', width=2)
    for x in sides:
        draw.line([(x * scale, 20 * scale), (x * scale, 100 * scale)], fill='black', width=2)
    image.save(file)


class Columns(Folder):
    def paper(self):
        ruled(self.root / 'page.png')
        return Paper(self.root / 'page.png', 1, 200, 100)

    def column(self, *place):
        return [round(at) for at in self.paper().column(*place)]

    def test_a_text_has_the_column_between_the_ruled_lines(self):
        self.assertEqual([51, 89], self.column(70, 30, 8))
        self.assertEqual([91, 149], self.column(100, 30, 8), 'a line beside another row does not end this one')
        self.assertEqual([91, 119], self.column(100, 10, 8))
        self.assertEqual([0, 200], self.column(100, 80, 8), 'the edges of the paper')

    def test_a_text_on_a_line_belongs_to_the_column_behind_it(self):
        self.assertEqual([51, 89], self.column(49.5, 30, 8))
        self.assertEqual([1, 49], [max(at, 1) for at in self.column(47, 30, 8)])
        self.assertEqual([51, 89], self.column(89.5, 30, 8, 'right'), 'and one that ends on a line to the column before it')
        self.assertEqual([51, 89], self.column(91, 30, 8, 'right'))

    def test_lines_and_white_boxes_of_the_report_are_part_of_the_paper(self):
        paper = self.paper()
        paper.draw([{'kind': 'box', 'x': 80, 'y': 0, 'width': 20, 'height': 40, 'fill': '#ffffff'}, {'kind': 'line', 'x': 60, 'y': 0, 'x2': 60, 'y2': 40},
                    {'kind': 'box', 'x': 140, 'y': 0, 'width': 20, 'height': 40, 'fill': '#ffffff', 'when': {'item': 'some'}}])
        self.assertEqual([61, 149], [round(at) for at in paper.column(70, 30, 8)])

    def test_letters_that_the_art_only_draws_end_a_column(self):
        art = self.root / 'page.png'
        ruled(art, words=[('cm', 74, 30), ('Name', 60, 24.5), ('Next', 60, 38)])
        paper = Paper(art, 1, 200, 100)
        self.assertEqual([51, 74], [round(at) for at in paper.column(54, 30, 8)], 'a word above and one below may touch the text')
        self.assertEqual([51, 89], [round(at) for at in paper.column(54, 30, 8, drawn=False)])
        self.assertEqual([83, 89], [round(at) for at in paper.column(86, 30, 8)])
        self.assertEqual([51, 89], [round(at) for at in paper.column(75, 30, 8)], 'a text on a word is not beside it')
        self.assertEqual([74, 83], [round(at) for at in paper.under(75, 30, 8)])
        paper.draw([{'kind': 'box', 'x': 72, 'y': 20, 'width': 14, 'height': 12, 'fill': '#ffffff'}])
        self.assertEqual([51, 89], [round(at) for at in paper.column(54, 30, 8)], 'the report hides the word')

    def test_what_is_ruled_is_no_letter(self):
        art = self.root / 'page.png'
        ruled(art, rows=[28], words=[('.' * 20, 52, 28)])
        self.assertEqual([], [at for at in Paper(art, 1, 200, 100).drawn(30, 8)])

    def test_a_column_ends_at_the_frame_of_the_form(self):
        art = self.root / 'page.png'
        ruled(art, rows=[50, 60, 70])
        paper = Paper(art, 1, 200, 100)
        self.assertEqual([11, 180], [round(at) for at in paper.column(100, 59, 8)])
        self.assertEqual([0, 200], [round(at) for at in paper.column(100, 90, 8)], 'below the form')
        self.assertEqual([0, 200], [round(at) for at in paper.column(185, 90, 8)], 'beside it')
        self.assertEqual([0, 180], [round(at) for at in paper.column(5, 59, 8)], 'the art shows only a part of the frame')
        ruled(art, rows=[50, 60])
        self.assertEqual([0, 200], [round(at) for at in Paper(art, 1, 200, 100).column(100, 59, 8)], 'two lines are no frame')

    def test_an_upright_line_beside_the_ruled_ones_is_the_frame(self):
        art = self.root / 'page.png'
        ruled(art, rows=[50, 60, 70, 95], sides=[5, 190])
        paper = Paper(art, 1, 200, 100)
        self.assertEqual([5, 190], [round(at) for at in paper.frame()[::2]])
        self.assertEqual([6, 189], [round(at) for at in paper.column(8, 90, 8)], 'the text may begin before the ruled lines')

    def test_a_cell_holds_the_lines_around_its_middle(self):
        folder = self.convert('name = left, 60, 30, 0, BaseFont.HELVETICA, 8', rules=[{'match': 'name', 'cell': {'left': 51, 'top': 20, 'right': 89, 'bottom': 38, 'leading': 8, 'align': 'center'}}])
        self.assertEqual({'x': 70, 'y': 29, 'width': 38, 'height': 18, 'leading': 8, 'wrap': True, 'align': 'center', 'anchor': 'middle'},
                         {key: value for key, value in folder[0].items() if key not in ('kind', 'value', 'font')})

    def width(self, layout, **settings):
        return [(mark['x'], round(mark['width'])) for mark in self.convert(layout, **settings)]

    def convert(self, layout, **settings):
        ruled(self.root / 'page.png')
        self.file('form.json', Conversions.QUESTIONS)
        self.file('page.txt', layout)
        sheet = {'id': 'one', 'size': [200, 100], 'background': {'asset': 'assets/page.png', 'from': 'page.png'}, 'layout': {'format': 'placement', 'file': 'page.txt', 'height': 100}}
        profile = self.file('profile.json', {'questions': ['form.json'], 'reports': {'print': {'title': 'FAKE', 'settings': {'columns': True, 'line': {'within': 5, 'gap': 1}, 'edge': 190}, 'sheets': [sheet], **settings}}})
        return convert_reports.Conversion(profile).result()['reports']['print']['sheets'][0]['marks']

    def test_a_box_is_as_wide_as_its_column(self):
        self.assertEqual([(52, 37)], self.width('name : left, 52, 30, 0, BaseFont.HELVETICA, 8\n'))
        self.assertEqual([(68, 34)], self.width('name : center, 68, 30, 0, BaseFont.HELVETICA, 8\n'), 'twice the way to the nearer line')
        self.assertEqual([(88, 37)], self.width('name : right, 88, 30, 0, BaseFont.HELVETICA, 8\n'))
        self.assertEqual([(152, 38)], self.width('name : left, 152, 30, 0, BaseFont.HELVETICA, 8\n'), 'the last column ends at the edge')

    def test_a_text_that_begins_in_front_of_its_own_box_moves_into_it(self):
        area = 'name : left, {}, 36, 0, BaseFont.HELVETICA, 8, _, 88, 10, 8\n'
        self.assertEqual([(51.2, 37)], self.width(area.format(42)), '0.7 behind the line, which ends at 50.5: it is the left one of the box')
        self.assertEqual([(6, 43)], self.width(area.format(6)), 'the greater part is in front of the line')

    def test_a_box_moves_with_its_text(self):
        for layout in 'name : left, 52, 20, 0, BaseFont.HELVETICA, 8, _, 88, 30, 8\n', 'name : left, 52, 30, 0, BaseFont.HELVETICA, 8\n':
            moved, there = (self.convert(layout, rules=rules)[0] for rules in ([{'match': 'name', 'dy': 2}], []))
            self.assertEqual({**there, 'y': there['y'] + 2}, moved)

    def test_another_text_counts_only_in_the_same_column(self):
        two = 'name : {}, 70, 30, 0, BaseFont.HELVETICA, 8\nspare_1 : {}, {}, 30, 0, BaseFont.HELVETICA, 8\n'
        self.assertEqual([(70, 38), (100, 49)], self.width(two.format('center', 'left', 100)), 'a line stands between them')
        self.assertEqual([(70, 9), (80, 9)], self.width(two.format('left', 'left', 80)))
        self.assertEqual([(70, 9), (80, 9)], self.width(two.format('center', 'center', 80)), 'each has half of the way')

    def test_a_width_of_the_profile_is_kept(self):
        layout = 'name : left, 52, 30, 0, BaseFont.HELVETICA, 8\n'
        self.assertEqual([(52, 60)], self.width(layout, rules=[{'match': 'name', 'width': 60}]))
        self.assertEqual([(52, 48)], self.width(layout, rules=[{'match': 'name', 'right': 100}]))


class Boxes(Folder):
    QUESTIONS = [{'id': 'weight', 'type': 'string', 'text': 'Baby 1: birth weight'}, {'id': 'kind', 'type': 'string', 'text': 'Kind'}, {'id': 'seen', 'type': 'date', 'text': 'Seen'},
                 {'id': 'choice', 'type': 'choice', 'text': 'Choice', 'options': [{'code': 'L', 'display': 'FAKE long words'}]}, {'id': 'other', 'type': 'string', 'text': 'Remark'}]

    def result(self, mark, *arguments, captions=(), art=None, report=None, **files):
        ruled(self.root / 'page.png', **(art or {}))
        self.file('form.json', {'pages': [{'items': self.QUESTIONS}]})
        for name, content in files.items():
            self.file(f'{name}.json', content)
        mark = {'kind': 'text', 'x': 52, 'y': 30, 'width': 20, 'minSize': 5.5, **mark}
        self.file('reports.json', {'reports': {'print': {**({'origin': 'top'} if report is None else report), 'font': {'size': 8}, 'sheets': [{'id': 'one', 'size': [200, 100], 'background': {'asset': 'page.png'}, 'marks': [mark, *captions]}]}}})
        with contextlib.redirect_stdout(io.StringIO()) as out:
            fine = check_boxes.main([*arguments, str(self.root)])
        return fine, out.getvalue()

    def test_a_box_takes_the_ordinary_answers_to_its_question(self):
        self.assertTrue(self.result({'value': {'item': 'weight'}, 'width': 24})[0])
        fine, words = self.result({'value': {'item': 'weight'}, 'width': 15})
        self.assertFalse(fine)
        self.assertIn('print/one weight at 52,30 width 15 does not take "3.500", "10.25", "7.5 lbs"; the paper is free from 51.', words)
        self.assertIn('only at 5.00 pt', self.result({'value': {'item': 'weight'}, 'width': 14.6, 'minSize': 5})[1], 'smaller is possible, and somebody has to want it')

    def test_every_word_that_a_question_offers_is_ordinary(self):
        self.assertIn('"2026-12-31"', self.result({'value': {'item': 'seen'}, 'width': 30})[1])
        self.assertIn('does not take "L"', self.result({'value': {'item': 'choice'}, 'width': 2})[1], 'without a map the code is printed')
        self.assertIn('"FAKE long words"', self.result({'value': {'map': [{'item': 'choice'}, {'L': 'FAKE long words'}]}})[1])
        choose = {'commands': {'pick': {'steps': [{'do': 'choose', 'options': ['ok', 'FAKE Forceps']}]}}, 'events': [{'on': 'doubleClick', 'command': {'name': 'pick', 'with': {'answer': 'kind'}}}]}
        self.assertIn('does not take "FAKE Forceps";', self.result({'value': {'item': 'kind'}}, behaviour=choose)[1])
        self.assertIn('"FAKE suggestion"', self.result({'value': {'item': 'kind'}}, behaviour={}, layout={'fields': {'kind': {'suggestions': [{'label': 'Other', 'value': ''}, 'FAKE suggestion']}}})[1])

    def test_wrapped_text_may_break_after_a_hyphen_but_not_inside_a_word(self):
        choice = lambda word: {'value': {'map': [{'item': 'choice'}, {'L': word}]}, 'wrap': True, 'height': 20, 'leading': 8}  # noqa: E731
        self.assertTrue(self.result({**choice('C-section'), 'width': 23})[0])
        self.assertFalse(self.result({**choice('Csection'), 'width': 23})[0])

    def test_a_box_that_reaches_over_a_line_is_reported(self):
        fine, words = self.result({'value': {'item': 'weight'}, 'width': 60})
        self.assertFalse(fine)
        self.assertIn('reaches 22.', words)
        self.assertIn('reaches', self.result({'value': {'item': 'weight'}, 'x': 80, 'width': 24, 'align': 'center'})[1])

    def test_every_line_of_a_box_is_compared_with_the_paper(self):
        for place in {'y': 16, 'height': 20, 'leading': 9}, {'y': 26, 'height': 30, 'leading': 9, 'anchor': 'middle'}, {'y': 30}, {'y': 34, 'height': 12, 'anchor': 'bottom'}:
            self.assertIn('column     print/one other', self.result({'value': {'item': 'other'}, 'width': 60, **place})[1], place)
        for report in {'origin': 'bottom'}, {}:
            self.assertIn('column     print/one other', self.result({'value': {'item': 'other'}, 'width': 60, 'y': 70}, report=report)[1], 'without an origin as in the engine')

    def test_letters_that_the_art_only_draws_are_reported(self):
        box, art = {'value': {'item': 'other'}, 'width': 30}, {'words': [('cm', 74, 30)]}
        fine, words = self.result(box, art=art)
        self.assertFalse(fine)
        self.assertRegex(words, r'ink        print/one other at 52,30 width 30 reaches 8\.\d pt over drawn letters or the frame; the paper is free from 51\.\d to 73\.\d')
        self.assertNotIn('column', words)
        self.assertTrue(self.result({**box, 'width': 21}, art=art)[0])
        self.assertIn('ink', self.result({**box, 'y': 21, 'height': 20, 'leading': 9}, art=art)[1], 'under the second line of the box')
        reasons = self.file('reasons.txt', {self.root.resolve().name: {'column': {'other': 'FAKE reason'}}})
        self.assertIn('ink', self.result(box, '--reasons', str(reasons), art=art)[1], 'a reason for a line is none for a word')

    def test_a_text_that_begins_on_something_printed_is_reported(self):
        box = {'value': {'item': 'other'}, 'width': 12}
        self.assertRegex(self.result({**box, 'x': 76}, art={'words': [('cm', 74, 30)]})[1], r'ink +print/one other at 76,30 width 12 stands on printed letters from 74\.\d to 82\.\d')
        self.assertIn('begins on the ruled line at 50.0', self.result({**box, 'x': 49.5})[1])
        self.assertIn('ends on the ruled line at 90.0', self.result({**box, 'x': 90.5, 'align': 'right'})[1])
        self.assertTrue(self.result({**box, 'x': 51})[0])

    def test_a_box_that_leaves_the_frame_is_reported(self):
        box = {'value': {'item': 'other'}, 'x': 150, 'y': 59}
        self.assertIn('ink        print/one other at 150,59 width 34 reaches', self.result({**box, 'width': 34}, art={'rows': [50, 60, 70]})[1])
        self.assertTrue(self.result({**box, 'width': 29}, art={'rows': [50, 60, 70]})[0])

    def test_an_answer_that_covers_a_caption_of_the_package_is_reported(self):
        box = {'value': {'item': 'weight'}, 'x': 56, 'width': 20}
        letter = lambda x, y=30: {'kind': 'caption', 'text': 'P', 'x': x, 'y': y, 'font': {'size': 5}}  # noqa: E731
        self.assertTrue(self.result(box, captions=[letter(52.5)])[0])
        self.assertTrue(self.result(box, captions=[letter(55, 40)])[0], 'the next row')
        fine, words = self.result(box, captions=[letter(55, 32)])
        self.assertFalse(fine)
        self.assertIn('weight at 56,30 width 20 reaches 2.0 pt over the words "P"', words)

    def test_a_box_that_reaches_into_the_next_answer_or_tick_is_reported(self):
        box = {'value': {'item': 'other'}, 'x': 52, 'width': 30}
        beside = lambda **mark: {'kind': 'text', 'value': {'item': 'kind'}, 'x': 80, 'y': 30, 'width': 5, 'minSize': 5.5, **mark}  # noqa: E731
        tick = lambda **mark: {'kind': 'mark', 'when': {'item': 'kind'}, 'x': 80, 'y': 30, 'size': 6, **mark}  # noqa: E731
        fine, words = self.result(box, captions=[beside()])
        self.assertFalse(fine)
        self.assertIn('neighbour  print/one other at 52,30 width 30 reaches 2.0 pt into the box of kind', words)
        self.assertNotIn('neighbour  print/one kind', words, 'one of the two is enough')
        self.assertIn('neighbour  print/one kind at 50,38 width 40 reaches 30.0 pt into the box of other', self.result({**box, 'height': 20}, captions=[beside(x=50, y=38, width=40)])[1], 'the second line of a box with several')
        self.assertIn('reaches 2.0 pt into the tick of kind', self.result(box, captions=[tick()])[1])
        self.assertIn('reaches 2.0 pt into the tick of kind', self.result(box, captions=[tick(kind='box', y=25, width=6, height=6)])[1])
        for elsewhere in beside(x=82), beside(y=40), beside(x=52), beside(value={'item': 'other'}), tick(x=82), tick(when={'item': 'other'}), tick(kind='box', y=25, width=60, height=60):
            self.assertNotIn('neighbour', self.result(box, captions=[elsewhere])[1], elsewhere)
        self.assertNotIn('neighbour', self.result({**box, 'value': {'map': [{'item': 'choice'}, {'L': 'ok'}]}}, captions=[beside()])[1], 'the form gives the only word')

    def test_the_boxes_of_a_table_are_looked_at_as_well(self):
        cell = lambda field, x: {'kind': 'text', 'value': {'var': 'row', 'field': field}, 'x': x, 'y': 50, 'width': 20}  # noqa: E731
        words = self.result({'value': {'item': 'weight'}, 'width': 24}, captions=[{'kind': 'rows', 'from': {'group': 'drugs'}, 'step': 9, 'marks': [cell('drug', 60), cell('dose', 77)]}])[1]
        self.assertIn('neighbour  print/one row.drug at 60,50 width 20 reaches 3.0 pt into the box of row.dose', words)

    def test_a_box_that_leaves_the_paper_is_reported(self):
        for place, words in ({'x': 170, 'width': 26}, 'ends 4.0 pt from the edge'), ({'x': 180, 'width': 26}, 'reaches 6.0 pt beyond the paper'), ({'x': 20, 'width': 16, 'align': 'right'}, 'ends 4.0 pt from'), \
                ({'y': 90, 'height': 20}, 'beyond the paper'):
            fine, said = self.result({'value': {'item': 'other'}, **place})
            self.assertFalse(fine)
            self.assertIn(words, said)
        self.assertNotIn('edge', self.result({'value': {'item': 'other'}, 'x': 170, 'width': 24})[1])

    def test_what_is_left_needs_a_reason_that_is_still_true(self):
        name = self.root.resolve().name
        reasons = self.file('reasons.txt', {name: {'size': {'wei.*': 'FAKE reason'}}})
        fine, words = self.result({'value': {'item': 'weight'}, 'width': 15}, '--reasons', str(reasons))
        self.assertTrue(fine, words)
        fine, words = self.result({'value': {'item': 'weight'}, 'width': 24}, '--reasons', str(reasons))
        self.assertFalse(fine)
        self.assertIn('nothing is wrong with wei.*', words)
        fine, words = self.result({'value': {'item': 'weight'}, 'width': 15}, '--reasons', str(reasons), captions=[{'kind': 'caption', 'text': 'P', 'x': 53, 'y': 30, 'font': {'size': 5}}])
        self.assertFalse(fine, 'a reason for small letters is none for letters over a word')
        self.assertIn('word       print/one weight', words)
        for wrong in {'wei.*': 'FAKE reason'}, {'size': {'wei.*': ' '}}, {'other': {'wei.*': 'FAKE reason'}}:
            with self.assertRaises(SystemExit):
                self.result({'value': {'item': 'weight'}}, '--reasons', str(self.file('reasons.txt', {name: wrong})))

    def test_a_reason_for_a_package_that_is_gone_is_reported(self):
        reasons = self.file('reasons.txt', {'FAKE-gone': {'size': {'some': 'FAKE reason'}}})
        self.assertTrue(self.result({'value': {'item': 'other'}}, '--reasons', str(reasons))[0], 'a run over one package')
        fine, words = self.result({'value': {'item': 'other'}}, str(self.root), '--reasons', str(reasons))
        self.assertFalse(fine)
        self.assertIn('FAKE-gone: has reasons, but it was not checked', words)

    def test_a_question_of_which_nothing_is_known_is_counted(self):
        fine, words = self.result({'value': {'item': 'other'}}, '--unknown')
        self.assertTrue(fine, words)
        self.assertIn('(Remark) has no ordinary answer', words)
        self.assertIn('1 without an ordinary answer', words)


class Scales(Folder):
    """A sheet of 600 by 800 points as an image of 1200 by 1600: a line for 0, 5 and 10 at 100, 200 and 300 across, for 0, 25 and 50 at 400, 300 and 200 down."""
    GOOD = {'x': {'min': 0, 'max': 10, 'from': 100, 'to': 300}, 'y': {'min': 0, 'max': 50, 'from': 400, 'to': 200}}

    def result(self, measured={'x': {'0': 100, '5': 200, '10': 300}, 'y': {'0': 400, '25': 300, '50': 200}}, size=(600, 800), **changed):
        image = Image.new('RGB', (1200, 1600), 'white')
        draw = ImageDraw.Draw(image)
        for x in (100, 200, 300):
            draw.line([(2 * x, 400), (2 * x, 800)], fill='black', width=2)
        for y in (200, 300, 400):
            draw.line([(200, 2 * y), (600, 2 * y)], fill='black', width=2)
        image.save(self.root / 'page.png')
        plot = {axis: {**own, **changed.get(axis, {})} for axis, own in self.GOOD.items()}
        self.file('reports.json', {'reports': {'a': {'sheets': [{'size': [300, 400], 'background': {'asset': 'page.png', 'size': list(size)}, 'marks': [{'kind': 'plot', 'plot': 'chart'}]}]}},
                                   'plots': {'chart': plot}})
        self.file('scales.json', {'chart': measured})
        with contextlib.redirect_stdout(io.StringIO()) as out:
            fine = check_scales.main(self.root)
        return fine, out.getvalue()

    def test_a_scale_that_belongs_to_the_paper_is_accepted(self):
        fine, words = self.result()
        self.assertTrue(fine, words)
        self.assertEqual(2, words.count('3 have a grid line'))
        self.assertFalse(self.result(size=(1200, 1600))[0], 'the places count in the size of the background')

    def test_a_scale_that_does_not_belong_to_the_paper_is_reported(self):
        # Four points to the left are a fifth of a unit. One wrong end leaves the other end where it was.
        for wrong in ({'x': {'from': 96, 'to': 296}}, {'x': {'to': 320}}, {'y': {'from': 396}}, {'y': {'max': 52}}):
            with self.subTest(wrong):
                fine, words = self.result(**wrong)
                self.assertFalse(fine)
                self.assertIn(f'chart {next(iter(wrong))}: 3 measured lines', words)
                self.assertEqual(1, words.count('DOES NOT FIT'))

    def test_a_measured_place_without_a_line_is_no_measurement(self):
        fine, words = self.result({'x': {'0': 100, '10': 306}, 'y': {'0': 400, '50': 200}}, x={'to': 306})
        self.assertFalse(fine)
        self.assertIn('not all of them are lines of the sheet', words)

    def test_an_axis_that_nobody_measured_is_not_accepted(self):
        fine, words = self.result({'x': {'0': 100, '10': 300}})
        self.assertFalse(fine)
        self.assertIn('chart y: no printed number', words)


if __name__ == '__main__':
    unittest.main()
