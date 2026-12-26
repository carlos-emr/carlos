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
"""Write reports.json and its page art from the print layouts of an earlier form.

convert_reports.py PROFILE.json OUTPUT_DIRECTORY

The profile names the layouts, the questions and every exception that the earlier program made; nothing about a form is known here.

questions   files with the questions of the form (form.json or questionnaire.json); extra: {"name": "type"} for other stored values
reports     as in reports.json. A sheet has instead of its marks a "layout": {"format", "file", "page"?, "height"?}, and a "background" may name
            the file to copy under "from". Beside it "settings" and "rules" apply to that sheet, and those of the report to all of its sheets.
settings    edge: greatest x of a line of text; columns: true: a text has the printed column of the paper (see printed_columns.py), and less when another text
            stands in the same column; line: {"within", "gap"}: which texts are on one line, and the space between two of them; minSize, overflow;
            offset: added to the number at the end of a name; page: number of the page of questions that the names of the sheet belong to: a question
            that another page has as well carries "_2" and so on behind its name
rules       {"match": regular expression, ...}, later rules win: omit, id, right, left, width, minSize, overflow, dx, dy, box, single, value, when, code, item, symbol, font,
            cell: {"left", "top", "right", "bottom", "leading", "align"?}: a ruled cell of the paper, with the lines of the text around its middle;
            words: print the words of the chosen option. A choice prints its code, so every other choice has to be named in "codes".
codes       regular expression of the choices whose code is what the paper shows, like the number of a score
labels      {"regular expression": "label" or {"label", "sheets", "print", "reason"}} for questions without a place; "$1" is a group of the expression
plots       as in reports.json, with "graph" (the axis file; without one, the plot is taken as it is), "points" as a template with "$x", "$y" and "$n", and "outside" in points of the page
"""
import collections
import json
import re
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from legacy_layouts import LINE, READERS, SYMBOLS, number, properties, read  # noqa: E402
from pack import pretty  # noqa: E402
from printed_columns import Paper  # noqa: E402
import schema_check  # noqa: E402

FONT = {'family': 'sans', 'bold': False, 'italic': False}


class Conversion:
    def __init__(self, profile):
        self.folder = profile.parent
        self.profile = read(profile)
        self.types = dict(self.profile.get('extra', {}))
        self.pages, self.words = {}, {}
        for file in self.profile['questions']:
            source = read(self.folder / file)
            for number, page in enumerate(source.get('pages') or source.get('item'), 1):
                self.collect([page], number)
        self.codes = re.compile(self.profile.get('codes', '(?!)'))
        self.folded = {name.lower(): name for name in self.types}
        self.copies, self.findings = {}, []

    def collect(self, items, page):
        for item in items:
            children = item.get('items') or item.get('item')
            if children:
                self.collect(children, page)
            elif item.get('type') != 'display' and (item.get('id') or item.get('linkId')):
                self.types[item.get('id') or item['linkId']] = item['type']
                if item['type'] == 'choice':
                    self.words[item.get('id') or item['linkId']] = {option['code']: option.get('display', option['code']) for option in item.get('options', [])}
                self.pages.setdefault(page, []).append(item.get('id') or item['linkId'])

    def result(self):
        reports = {name: self.report(name, report) for name, report in self.profile['reports'].items()}
        plots = {name: self.plot(plot) for name, plot in self.profile.get('plots', {}).items()}
        result = {'format': 1, 'reports': reports, **({'plots': plots} if plots else {})}
        used = set()
        items(result, used)
        for name in sorted(used - self.types.keys()):
            self.finding(f'{name} is used in the reports and no question')
        return result

    # ---- sheets

    def report(self, name, source):
        settings, rules = source.pop('settings', {}), source.pop('rules', [])
        labels = source.pop('labels', {})
        for sheet in source['sheets']:
            layout = sheet.pop('layout', None)
            own, extra = {**settings, **sheet.pop('settings', {})}, sheet.pop('marks', [])
            special = rules + sheet.pop('rules', [])
            art = None
            if 'background' in sheet:
                file = sheet['background'].pop('from', None)
                if file:
                    self.copies[sheet['background']['asset']] = art = self.folder / file
            if layout:
                drawn, stamps = READERS[layout['format']](self.folder / layout['file'], layout.get('height', layout.get('page', 1)))
                drawn = [self.named(f'{name}/{sheet["id"]}', mark, own) for mark in drawn]
                self.paper = None
                if own.get('columns') and art:
                    background, pixels = sheet['background'], source.get('unit') == 'px'
                    self.paper = Paper(art, background.get('page', 1), *background.get('size', (None, None) if pixels else sheet['size']), sheet['size'][0] if pixels else None)
                    self.paper.draw(drawn)
                sheet['marks'] = drawn + extra + list(self.marks(f'{name}/{sheet["id"]}', stamps, own, special))
            elif extra:
                sheet['marks'] = extra
        self.common_font(source)
        self.unplaced(name, source, labels, source.pop('unplacedSheets', None))
        order = ('title', 'file', 'shows', 'unit', 'origin', 'font', 'checks', 'sheets', 'selections', 'defaultSelection', 'continuation', 'unplaced', 'sampleMark')
        return {key: source[key] for key in order if key in source}

    def marks(self, place, stamps, settings, rules):
        used, kept = set(), []
        for stamp in stamps:
            rule = {}
            for index, entry in enumerate(rules):
                if stamp['key'] is not None and re.fullmatch(entry['match'], stamp['key']):
                    rule.update(entry)
                    used.add(index)
            if not (rule.get('omit') or 'setting' in stamp and 'omit' not in rule and stamp['setting'] == ''):
                kept.append((stamp, rule))
        # What is not printed takes no room from the text beside it.
        printed = [stamp for stamp, _ in kept if 'setting' not in stamp]
        for stamp, rule in kept:
            if 'setting' in stamp:
                self.findings.append(f'{place}: {stamp["key"]} is neither a place nor omitted')
                continue
            mark = self.mark(place, stamp, printed, settings, rule)
            if mark:
                yield mark
        for index, entry in enumerate(rules):
            if index not in used and entry.get('used', True):
                self.findings.append(f'{place}: no place for the rule {entry["match"]}')

    def question(self, name, settings):
        found = re.fullmatch(r'(.*?)(\d+)', name)
        if settings.get('offset') and found:
            name = f'{found[1]}{int(found[2]) + settings["offset"]}'
        own = self.pages[settings['page']] if 'page' in settings else ()
        if own and name not in own:
            same = [other for other in own if re.fullmatch(re.escape(name) + r'_\d', other)]
            name = same[0] if len(same) == 1 else name
        return name if name in self.types else self.folded.get(name.lower())

    def mark(self, place, stamp, stamps, settings, rule):
        key, literal = stamp['key'], stamp.get('literal')
        x, y = stamp['x'] + rule.get('dx', 0), stamp['y'] + rule.get('dy', 0)
        base = {name: stamp[name] for name in ('align', 'rotate', 'anchor') if name in stamp}
        font = {**stamp.get('font', {}), **rule.get('font', {})}
        if key is None and 'text' in stamp or key and key.startswith('__') and 'value' not in rule:
            text = stamp.get('text', literal)
            if 'when' in stamp:
                base.update(when=self.named(place, stamp['when'], settings), item=[])
                items(base['when'], shown := set())
                base['item'] = sorted(shown)
            if 'width' in stamp:
                return {'kind': 'text', 'value': text, 'x': x, 'y': y, **base, **{name: stamp[name] for name in ('width', 'height', 'leading')}, 'wrap': True, 'font': font}
            return {'kind': 'caption', 'text': text, 'x': x, 'y': y, **base, 'font': font}
        flags = [self.question(name, settings) for name in stamp['flags']] if 'flags' in stamp else None
        name = None if flags else rule.get('id') or key and self.question(key, settings)
        if flags and None in flags or key and not flags and not name and not rule.keys() & {'value', 'when'}:
            self.findings.append(f'{place}: {key} is no question')
            return None
        if 'fill' in stamp:
            test = {'item': name} if self.types[name] == 'boolean' else {'eq': [{'item': name}, stamp['code']]}
            return {'kind': 'box', 'when': rule.get('when', test), **{part: stamp[part] for part in ('x', 'y', 'width', 'height', 'fill')}}
        if literal is not None and 'value' not in rule:
            return self.tick(stamp, rule, name, flags, x, y, base, font)
        value = rule.get('value')
        if value is None:
            value = self.named(place, stamp['value'], settings) if 'value' in stamp else {'item': name}
        words = self.words.get(value.get('item')) if isinstance(value, dict) and isinstance(value.get('item'), str) else None
        if rule.get('words'):
            value = {'map': [value, words, value]}
        elif words and any(code != word for code, word in words.items()) and not self.codes.fullmatch(value['item']):
            self.finding(f'{place}: {value["item"]} prints the code of a choice')
        mark = {'kind': 'text', 'value': value, 'x': x, 'y': y, **base}
        if 'item' in rule:
            mark['item'] = rule['item']
        self.room(mark, stamp, stamps, settings, rule, font)
        for option in ('minSize', 'overflow'):
            chosen = rule.get(option, stamp.get(option, settings.get(option)))
            if chosen is not None and not (option == 'minSize' and chosen >= font['size']):
                mark[option] = chosen
        mark['font'] = font
        when = rule.get('when') or self.named(place, stamp.get('when'), settings)
        if when:
            mark['when'] = when
        return mark

    def named(self, place, value, settings):
        """An expression of the reader with the names of the questions. A yes/no question is its own test."""
        if isinstance(value, list):
            return [self.named(place, entry, settings) for entry in value]
        if not isinstance(value, dict):
            return value
        if isinstance(value.get('item'), str):
            name = self.question(value['item'], settings)
            if name is None:
                self.finding(f'{place}: {value["item"]} is no question')
            return {'item': name or value['item']}
        result = {key: self.named(place, entry, settings) for key, entry in value.items()}
        subject = result['eq'][0] if 'eq' in result else None
        return subject if isinstance(subject, dict) and self.types.get(subject.get('item')) == 'boolean' else result

    def finding(self, text):
        self.findings.append(text)

    def tick(self, stamp, rule, name, flags, x, y, base, font):
        code, plain = rule.get('code', stamp.get('code')), self.types.get(name) == 'boolean'
        when, items = rule.get('when'), rule.get('item')
        if when is None and flags:
            when = {'and': [{'item': flag} for flag in flags]} if len(flags) > 1 else {'item': flags[0]}
            items = items or (flags if len(flags) > 1 else None)
        elif when is None:
            when = {'item': name} if plain else {'eq': [{'item': name}, code]} if code is not None else {'answered': {'item': name}}
            items = items or (None if plain or code is not None else [name])
        elif items is None and name:
            items = [name]
        symbol = rule.get('symbol') or SYMBOLS.get(stamp['literal'])
        if symbol is None:
            return {'kind': 'text', 'value': stamp['literal'], 'item': items or [name], 'when': when, 'x': x, 'y': y, **base, 'font': font}
        mark = {'kind': 'mark', 'symbol': symbol, 'when': when, 'x': x, 'y': y, 'size': font.get('size'), **{key: value for key, value in base.items() if key != 'rotate'}}
        if items:
            mark['item'] = items
        if 'font' not in stamp:  # an image that fills its box
            size = min(stamp['width'], stamp['height'])
            mark.update(x=x + stamp['width'] / 2, y=y + stamp['height'] / 2, size=size, align='center', anchor='middle')
        return mark

    def room(self, mark, stamp, stamps, settings, rule, font):
        """Width and height in which the text has to stay. x becomes the point that the alignment needs."""
        if 'cell' in rule:
            cell = rule['cell']
            align = cell.get('align', mark.get('align', 'left'))
            mark.update(align=align, x={'left': cell['left'], 'center': (cell['left'] + cell['right']) / 2, 'right': cell['right']}[align], y=(cell['top'] + cell['bottom']) / 2, anchor='middle',
                        width=round(cell['right'] - cell['left'], 2), height=round(cell['bottom'] - cell['top'], 2), leading=cell['leading'], wrap=True)
            return
        if 'width' in stamp and 'box' not in rule:
            mark.update({name: stamp[name] for name in ('width', 'height', 'leading') if name in stamp}, wrap=True)
            return
        size, left, align = font['size'], mark['x'], mark.get('align', 'left')
        edge = settings.get('edge', float('inf'))
        if 'box' in rule:
            box = rule['box']
            stamp = {**stamp, 'y': mark['y'] - box.get('up', 0), 'bottom': box['bottom'], 'right': box['right'], 'leading': box['leading']}
        elif 'bottom' in stamp:
            stamp = {**stamp, 'y': mark['y'], 'bottom': stamp['bottom'] + rule.get('dy', 0)}
        right = min(rule.get('right', stamp.get('right', edge)), edge)
        if 'bottom' in stamp:
            top, bottom = sorted((stamp['y'], stamp['bottom']))
            leading, tall = stamp['leading'], bottom - top
            mark['x'] = {'left': left, 'center': (left + right) / 2, 'right': right}[align]
            width = right - left
            if self.paper and 'box' not in rule and 'rotate' not in mark:
                line = round(top + min(tall, max(leading, size)), 2)
                if align == 'left' and 'right' not in rule:
                    mark['x'] = self.paper.inside(left, line, size, width / 2)
                    width = right - mark['x']
                low, high = self.paper.column(mark['x'], line, size, align)
                width = min(width, {'left': rule.get('right', high) - mark['x'], 'center': 2 * min(mark['x'] - low, high - mark['x']), 'right': mark['x'] - low}[align])
            mark['width'] = round(rule.get('width', width), 2)
            if tall >= 2 * max(leading, size) and not rule.get('single'):
                mark.update(y=round(top + leading, 2), leading=leading, wrap=True, height=round((tall // leading - 1) * leading + LINE * size + 0.1, 2))
            else:
                mark['y'] = round(top + (leading if rule.get('single') else min(tall, max(leading, size))), 2)
            return
        first, point = rule.get('left', settings.get('left', 0)), left
        if self.paper and 'rotate' not in mark:
            low, high = self.paper.column(point, mark['y'], size, align)
            first, right = rule.get('left', max(first, low)), min(right, rule.get('right', high))
        for other in stamps if 'line' in settings else ():
            there = other.get('x', point)
            if 'right' in other and other.get('align') == 'center':
                there = (there + other['right']) / 2
            if other is stamp or abs(other.get('y', -1000) - stamp['y']) >= settings['line']['within'] or there == point or not first < there < right:
                continue
            # Where nothing is printed between two texts, a centred one gets half of the way to the other.
            middle, gap = (point + there) / 2, settings['line']['gap']
            if there > point:
                right = middle - gap / 2 if align == 'center' or other.get('align') == 'center' else there - gap
            elif align == 'center':
                first = middle + gap / 2
        width = {'left': right - point, 'center': 2 * min(point - first, right - point), 'right': point - first}[align]
        width = rule.get('width', width)
        if width != float('inf'):
            mark['width'] = round(width, 2)
            if width < size:
                self.finding(f'no room at {point:g},{mark["y"]:g} for {json.dumps(mark["value"])[:60]}: {width:.1f} wide')

    # ---- the whole report

    @staticmethod
    def common_font(report):
        """The most frequent font belongs to the report; a mark names only what differs."""
        fonts = [mark['font'] for sheet in report['sheets'] for mark in sheet.get('marks', []) if 'font' in mark]
        if not fonts or 'font' in report:
            return
        common = json.loads(collections.Counter(json.dumps(font, sort_keys=True) for font in fonts).most_common(1)[0][0])
        report['font'] = common
        for sheet in report['sheets']:
            for mark in sheet.get('marks', []):
                if 'font' in mark:
                    own = mark.pop('font')
                    differs = {name: own.get(name, FONT.get(name)) for name in {*own, *common} if own.get(name, FONT.get(name)) != common.get(name, FONT.get(name))}
                    if differs:
                        mark['font'] = {name: differs[name] for name in ('family', 'size', 'bold', 'italic') if name in differs}

    def unplaced(self, name, report, labels, sheets):
        """
        Lists every question that no sheet shows, so that the package says it and a reviewer sees it. With sheets, they are
        listed only when one of these is printed, not with a chart that has a print of its own. Sheets by pattern: the first
        pattern that fits the question gives them.
        """
        if any('marks' not in sheet for sheet in report['sheets']):
            return
        placed = set()
        for sheet in report['sheets']:
            items(sheet['marks'], placed)
        listed = {entry['item']: entry for entry in report.get('unplaced', [])}
        for question in self.types:
            if question in placed or question in listed or question in self.profile.get('extra', {}):
                continue
            entry = {'item': question}
            for pattern, label in labels.items():
                found = re.fullmatch(pattern, question)
                if found:
                    text = label if isinstance(label, str) else label.get('label')
                    entry.update({} if isinstance(label, str) else label)
                    if text:
                        entry['label'] = re.sub(r'\$(\d)', lambda group: found[int(group[1])], text)
            listed[question] = entry
        always = {mark['value']['item'] for sheet in report['sheets'] for mark in sheet['marks']
                  if isinstance(mark.get('value'), dict) and isinstance(mark['value'].get('item'), str) and 'when' not in mark}
        for question in always & set(listed):
            self.finding(f'{name}: {question} has a place and is listed as unplaced')
        for entry in listed.values() if sheets else ():
            own = sheets if isinstance(sheets, list) else next((sheets[pattern] for pattern in sheets if re.fullmatch(pattern, entry['item'])), None)
            if own and (entry.get('print', 'list') != 'omit' or 'when' in entry):
                entry.setdefault('sheets', own)
        if listed:
            report['unplaced'] = list(listed.values())

    # ---- plots

    def plot(self, source):
        if 'graph' not in source:  # the scale was measured on the picture
            return source
        graph = properties(self.folder / source.pop('graph'))
        value = lambda key: number(graph['__' + key].strip())  # noqa: E731
        axes = {'x': {'min': value('fStartX'), 'max': value('fEndX'), 'from': value('origX'), 'to': value('origX') + value('nMaxPixX')},
                'y': {'min': value('fStartY'), 'max': value('fEndY'), 'from': value('origY'), 'to': value('origY') - value('nMaxPixY')}}
        for name, axis in axes.items():
            own = source.get(name, {})
            for end, position in (('min', 'from'), ('max', 'to')):
                if end in own:
                    axis[position] = round(at(axis, own[end]), 4)
            source[name] = axes[name] = {**axis, **own}
        areas = source.pop('outside', [])
        if areas:
            unit = lambda axis, point: round(axis['min'] + (point - axis['from']) * (axis['max'] - axis['min']) / (axis['to'] - axis['from']), 4)  # noqa: E731
            source['outside'] = [{'area': [[unit(axes['x'], x), unit(axes['y'], y)] for x, y in area]} for area in areas]
        if 'background' in source and 'from' in source['background']:
            self.copies[source['background']['asset']] = self.folder / source['background'].pop('from')
        pairs = [(x, y) for x, y in ((key, text.strip()) for key, text in graph.items() if not key.startswith('__')) if y]
        for series in source['series']:
            wanted = series['points']
            if isinstance(wanted, dict) and 'from' not in wanted:
                found = [(x, y) for x, y in pairs if re.fullmatch(series.get('match', '.*'), y)]
                series['points'] = [filled(wanted, {'$x': self.reading(x), '$y': self.reading(y), '$n': re.sub(r'\D*', '', x.split('_')[-1]), '$xName': x, '$yName': y}) for x, y in found]
                if not found:
                    self.finding('a series without points')
            series.pop('match', None)
        order = ('title', 'background', 'x', 'y', 'notices', 'series', 'outside')
        return {key: source[key] for key in order if key in source}

    def reading(self, name):
        """The stored value as a number or a date."""
        found = self.question(name, {})
        if not found:
            self.finding(f'plot: {name} is no question')
            return {'item': name}
        return {'item': found} if self.types[found] in ('decimal', 'date') else {'number': {'item': found}}


def at(axis, value):
    return axis['from'] + (value - axis['min']) * (axis['to'] - axis['from']) / (axis['max'] - axis['min'])


def filled(template, values):
    if isinstance(template, dict):
        return {key: filled(value, values) for key, value in template.items()}
    if isinstance(template, list):
        return [filled(value, values) for value in template]
    if isinstance(template, str):
        if template in values:
            return values[template]
        for name in sorted(values, key=len, reverse=True):
            if isinstance(values[name], str):
                template = template.replace(name, values[name])
    return template


def items(node, found):
    if isinstance(node, dict):
        for key, value in node.items():
            if key in ('item', 'items') and isinstance(value, (str, list)):
                found.update([value] if isinstance(value, str) else [entry for entry in value if isinstance(entry, str)])
            items(value, found)
    elif isinstance(node, list):
        for value in node:
            items(value, found)


def main(profile, output):
    conversion = Conversion(Path(profile).resolve())
    result = conversion.result()
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    for asset, source in conversion.copies.items():
        (output / asset).parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, output / asset)
    (output / 'reports.json').write_text(pretty(result), encoding='utf-8')
    schema_check.Schemas().require('reports.schema.json', result, 'reports.json')
    for finding in conversion.findings:
        print('  ', finding)
    count = sum(len(sheet.get('marks', [])) for report in result['reports'].values() for sheet in report['sheets'])
    print(f'{output}: {len(result["reports"])} report(s), {count} marks, {len(conversion.copies)} assets, {len(conversion.findings)} findings')
    return not conversion.findings


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    sys.exit(0 if main(*sys.argv[1:]) else 1)
