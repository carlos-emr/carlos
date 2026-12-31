/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
'use strict';
const assert = require('node:assert/strict');
const {createHash} = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {before, describe, it} = require('node:test');

const DIRECTORY = path.join(__dirname, '../src/main/webapp/js/native-form/');
const RESOURCES = path.join(__dirname, '../src/main/resources/');
const sources = () => fs.readdirSync(DIRECTORY).filter(name => name.endsWith('.js')).map(name => [name, fs.readFileSync(DIRECTORY + name, 'utf8')]);

let appearance;
let controls;
let messages;
let plot;
before(async () => {
    [appearance, controls, messages, plot] = await Promise.all(['appearance', 'controls', 'messages', 'plot'].map(name => import(DIRECTORY + name + '.js')));
});

describe('page data of an authoring directory', () => {
    const {pageData} = require('./native-form-browser/page-data.js');
    const made = files => {
        const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'native-form-'));
        try {
            for (const [name, content] of Object.entries(files)) fs.writeFileSync(path.join(directory, name), JSON.stringify(content));
            return pageData(directory);
        } finally {
            fs.rmSync(directory, {recursive: true});
        }
    };
    const words = node => typeof node === 'string' ? [node] : node.kind === 'text' ? [node.text] : (node.items ?? []).flatMap(words);
    const form = {id: 'fake-two-files', edition: 'FAKE', release: '1.0.0', title: 'FAKE form', language: 'en', pages: [
        {text: 'FAKE first', items: [{id: 'weight', type: 'decimal', text: 'FAKE weight'}, {id: 'plain', type: 'string'}]},
        {text: 'FAKE second', items: [{id: 'seen', type: 'boolean'}, {id: 'side', type: 'choice', options: [{code: 'l', display: 'FAKE left'}, {code: 'r', display: 'FAKE right'}]},
            {id: 'list', type: 'group', text: 'FAKE list', items: [{id: 'name', type: 'string', text: 'FAKE name'}]}]}
    ]};

    it('needs form.json only, and has a page for each of its pages', () => {
        const {layout: {pages}} = made({'form.json': form});
        assert.deepEqual(pages.map(({id, label}) => [id, label]), [['page-1', 'FAKE first'], ['page-2', 'FAKE second']]);
        assert.deepEqual(pages.map(({items}) => items.flatMap(words)), [['FAKE weight', 'plain'], ['seen', 'side', 'FAKE list', 'FAKE name']]);
    });

    it('takes the wording of a question without a text from its control, as the server does', () => {
        const message = name => ({message: name});
        const controls = {weight: {label: message('w')}, plain: {label: message('p')}, seen: {control: 'checkbox', label: message('s')}, side: {control: 'radio', label: message('d'), choices: {l: message('l')}}};
        const {layout: {pages}} = made({'form.json': form, 'layout.json': {pages: [{id: 'page-1', label: 'FAKE 1'}, {id: 'page-2', label: 'FAKE 2'}], controls}});
        assert.deepEqual(pages.map(({items}) => items.flatMap(words)), [['FAKE weight', message('p')], [' ', message('s'), message('d'), ' ', message('l'), ' FAKE right', 'FAKE list', 'FAKE name']]);
    });
});

describe('typed answers', () => {
    const ABSENT = {state: 'ABSENT', text: null};
    const typed = (question, text, base = ABSENT) => {
        const {state, text: result} = controls.typedAnswer({question: {id: 'q', options: [], control: {}, ...question}, base}, text);
        return state === 'VALUE' ? result : state;
    };

    it('reads a date in the order of its question', () => {
        for (const [order, text] of [['year-first', '2026-02-03'], ['day-first', '3/2/2026'], ['month-first', '02/03/2026']])
            assert.equal(typed({type: 'date', control: {date: {order}}}, text), '2026-02-03', order);
        assert.equal(typed({type: 'date'}, '2026-02-30'), 'INVALID');
        assert.equal(typed({type: 'date', control: {date: {minYear: 1900, maxYear: 2100}}}, '1899-12-31'), 'INVALID');
        assert.equal(typed({type: 'date'}, ''), 'NULL');
    });

    it('reads year, month and day with dashes in every order, because no order gives them another meaning', () => {
        const orders = {'year-first': '2026/02/14', 'day-first': '14/02/2026', 'month-first': '02/14/2026'};
        for (const [order, shown] of Object.entries(orders)) {
            const control = {date: {order, minYear: 1900}};
            assert.deepEqual([typed({type: 'date', control}, ' 2026-02-14 '), typed({type: 'string', control}, '2026-02-14')], ['2026-02-14', shown], order);
            const refused = ['2026-02-30', '2026-13-01', '1899-02-14', '30/02/2026', '05/2026', '26-02-14', ...Object.values(orders).filter(other => other !== shown)];
            if (order !== 'year-first') refused.push('2026-2-14', '2026.02.14');
            for (const text of refused) assert.equal(typed({type: 'date', control}, text), 'INVALID', order + ' ' + text);
        }
    });

    it('keeps a date of a text question in the format of the question', () => {
        const control = {date: {order: 'day-first', separator: '/'}};
        assert.equal(typed({type: 'string', control}, '3-2-2026'), '03/02/2026');
        assert.equal(typed({type: 'string', control}, 'soon'), 'INVALID');
        assert.equal(typed({type: 'string', control: {date: {...control.date, accept: 'text'}}}, 'soon'), 'soon');
        for (const [text, result] of [['2026', '2026'], ['2026-02', '2026-02'], ['2026/2', '2026/2'], ['2026-13', 'INVALID'], ['02', 'INVALID'], ['03/2024', 'INVALID']])
            assert.equal(typed({type: 'string', control: {date: {accept: 'partial'}}}, text), result, text);
    });

    it('checks numbers against every declared limit', () => {
        const number = {min: 0, max: 20, exclusiveMin: true, integerDigits: 2, fractionDigits: 1, signed: false};
        for (const [text, result] of [['1.5', '1.5'], ['20', '20'], ['0', 'INVALID'], ['-1', 'INVALID'], ['20.1', 'INVALID'], ['1.25', 'INVALID'], ['100', 'INVALID'], ['1,5', 'INVALID'], ['1e1', 'INVALID'], [' 7 ', '7'], ['0007', '7'], ['0010.5', '10.5'], ['00100', 'INVALID'], ['0.05', 'INVALID']])
            assert.equal(typed({type: 'decimal', control: {number}}, text), result, text);
        assert.equal(typed({type: 'string', control: {number: {accept: 'text'}}}, 'about 5'), 'about 5');
    });

    it('asks for a whole number where a number has no decimals', () => {
        const problem = fractionDigits => controls.typedAnswer({question: {id: 'q', type: 'decimal', options: [], control: {number: {fractionDigits}}}, base: ABSENT}, '7.25').problem;
        assert.deepEqual([problem(0), problem(1)], ['Enter a whole number.', 'Digits after the decimal point: at most 1.']);
    });

    it('does not count zeros at the end as decimals', () => {
        const digits = (fractionDigits, text) => typed({type: 'decimal', control: {number: {fractionDigits}}}, text);
        for (const [fractionDigits, text, result] of [[1, '83.40', '83.40'], [1, '82.500', '82.500'], [0, '7.0', '7.0'], [1, '83.45', 'INVALID'], [1, '83.050', 'INVALID'], [0, '7.01', 'INVALID']])
            assert.equal(digits(fractionDigits, text), result, text);
    });

    describe('and the limits that the server knows too', () => {
        const PROBLEMS = {fractionDigits: /whole number|after the decimal/, integerDigits: /before the decimal/, min: /more/, max: /less/, signed: /not negative/};
        const {cases} = JSON.parse(fs.readFileSync(path.join(__dirname, '../src/test/resources/native-forms/number-cases.json'), 'utf8'));
        for (const {typed: text, number, broken} of cases) it(text + ' for ' + JSON.stringify(number), () => {
            const {state, text: result, problem} = controls.typedAnswer({question: {id: 'q', type: 'decimal', options: [], control: {number}}, base: ABSENT}, text);
            assert.deepEqual([state, result], [broken ? 'INVALID' : 'VALUE', text]);
            if (broken) assert.match(problem, PROBLEMS[broken]);
        });
    });

    it('reads a comma as the decimal sign where people write it so, and never in English or in a text', () => {
        const number = (text, type = 'decimal') => typed({type, control: {number: {fractionDigits: 1}}}, text);
        try {
            for (const language of ['fr', 'fr-CA', 'es', 'pl', 'pt-BR']) {
                messages.useMessages({}, language);
                assert.deepEqual(['83,4', ' -0,5 ', '83.4', ',5', '1,000'].map(text => number(text)), ['83.4', '-0.5', '83.4', '0.5', '1.000'], language);
                assert.deepEqual(['1.234,5', '1,234.5', '1,2,3', '83,45', ',', '8,a'].map(text => number(text)), Array(6).fill('INVALID'), language);
                assert.equal(number('83,4', 'string'), '83.4', 'a numeric text question converts decimal comma');
                assert.equal(typed({type: 'string', control: {number: {accept: 'text'}}}, '83,4'), '83,4', 'accept text keeps comma as typed');
                assert.equal(typed({type: 'string'}, '83,4'), '83,4');
            }
            for (const language of ['en', 'en-CA', undefined]) {
                messages.useMessages({}, language);
                assert.deepEqual([number('1,000'), number('83,4')], ['INVALID', 'INVALID'], language);
            }
        } finally {
            messages.useMessages({}, 'en');
        }
    });

    it('sends a number in a text question as it was typed, unless the server knows it only in full', () => {
        for (const [text, result] of [['.5', '0.5'], ['5.', '5'], ['+.5', '0.5'], ['-.50', '-0.50'], ['07.50', '07.50'], ['+3', '+3'], ['.', 'INVALID']])
            assert.equal(typed({type: 'string', control: {number: {}}}, text), result, text);
    });

    it('finds the month that a text names, for the calendar', () => {
        const at = (...given) => { const day = controls.monthNamed(...given); return day && String(day); };
        assert.deepEqual([at('Mar 2001', 'MMM yyyy', 'en'), at('March 2001', 'MMM yyyy', 'en'), at('Mar 2001', 'MMMM yyyy', 'en'),
            at('mars 2001', 'MMMM yyyy', 'fr'), at('2001/03', undefined, 'en'), at('2001', 'yyyy/MM', 'en')],
            ['2001-03-01', '2001-03-01', '2001-03-01', '2001-03-01', '2001-03-01', '2001-01-01']);
        assert.deepEqual([at('spring 2001', 'MMM yyyy', 'en'), at('', 'yyyy', 'en'), at('0000', 'yyyy', 'en')], [null, null, null]);
    });

    it('treats empty canonical text as NULL on non-text types and enforces date bounds on canonicalAnswer', () => {
        const canonical = (question, text) => controls.canonicalAnswer({question: {id: 'q', options: [], control: {}, ...question}, base: ABSENT}, text);
        assert.equal(canonical({type: 'string'}, '').state, 'BLANK');
        assert.equal(canonical({type: 'text'}, '').state, 'BLANK');
        for (const type of ['decimal', 'date', 'boolean', 'choice']) assert.equal(canonical({type}, '').state, 'NULL', type);
        assert.equal(canonical({type: 'date', control: {date: {minYear: 1900, maxYear: 2100}}}, '1899-12-31').state, 'INVALID');
        assert.equal(canonical({type: 'date', control: {date: {minYear: 1900, maxYear: 2100}}}, '2026-02-03').text, '2026-02-03');
    });

    it('reads times with and without a colon and matches shared time-cases.json parity corpus', () => {
        const time = {compact: true};
        for (const [text, result] of [['0930', '09:30'], ['9:30', '09:30'], ['24:00', 'INVALID'], ['930', 'INVALID'], ['12:60', 'INVALID']])
            assert.equal(typed({type: 'string', control: {time}}, text), result, text);
        assert.equal(typed({type: 'string', control: {time: {seconds: true}}}, '9:30:05'), '09:30:05');

        const corpus = JSON.parse(fs.readFileSync(path.join(__dirname, '../src/test/resources/native-forms/time-cases.json'), 'utf8'));
        assert.ok(corpus.cases.length >= 20, 'expected shared time-cases corpus');
        for (const entry of corpus.cases) {
            const answer = controls.typedAnswer({question: {id: 'q', type: 'string', options: [], control: {time: entry.time}}, base: ABSENT}, entry.typed);
            if (entry.stored !== undefined) {
                assert.equal(answer.state, 'VALUE', `expected VALUE for ${JSON.stringify(entry)}`);
                assert.equal(answer.text, entry.stored, `expected stored time for ${JSON.stringify(entry)}`);
            } else {
                assert.equal(answer.state, 'INVALID', `expected INVALID for ${JSON.stringify(entry)}`);
                assert.equal(answer.problem, messages.say('problem.' + entry.broken), `expected problem message for ${JSON.stringify(entry)}`);
            }
        }
    });

    it('is one line where the question says so, and else keeps its lines', () => {
        for (const [text, result] of [['a\r\nb', 'a b'], ['a\n\nb', 'a  b'], ['a\rb\n', 'a b '], [' a  b\t', ' a  b\t']]) {
            assert.equal(typed({type: 'text', control: {newline: 'blank'}}, text), result);
            assert.equal(typed({type: 'text'}, text), text);
        }
        const base = {state: 'VALUE', text: 'one\r\ntwo'};
        assert.equal(controls.typedAnswer({question: {type: 'text', control: {newline: 'blank'}}, base}, 'one\ntwo'), base);
    });

    it('never refuses or rewrites what is already in the record', () => {
        const base = {state: 'VALUE', text: '1.250'};
        assert.equal(controls.typedAnswer({question: {type: 'decimal', control: {number: {fractionDigits: 1}}}, base}, '1.250'), base);
        const lines = {state: 'VALUE', text: 'one\r\ntwo'};
        assert.equal(controls.typedAnswer({question: {type: 'text', control: {}}, base: lines}, 'one\ntwo'), lines);
        const mixed = {state: 'VALUE', text: 'A\rB\nC\r\nD'};
        assert.equal(controls.typedAnswer({question: {type: 'text', control: {}}, base: mixed}, 'A\nB\nC\nD'), mixed);
        assert.equal(controls.typedAnswer({question: {type: 'string', control: {}}, base: mixed}, 'A\nB\nC\nD'), mixed);
    });
});

describe('appearance of a package', () => {
    it('keeps every selector inside the sheet', () => {
        const {scopedSelector} = appearance;
        assert.equal(scopedSelector('table td.a, .b > input[type=text]:focus'), '#native-form .nf-sheet table td.pk-a, #native-form .nf-sheet .pk-b>:is(input,:where(.nf-copy-input))[type="text"]:focus');
        // The text that stands for a long field on paper follows the rules of the field, and they win or lose as before.
        assert.equal(scopedSelector('textarea.a'), '#native-form .nf-sheet :is(textarea,:where(.nf-copy-textarea)).pk-a');
        assert.equal(scopedSelector('tr:not(.a, :first-child)'), '#native-form .nf-sheet tr:not(.pk-a,:first-child)');
        for (const wrong of ['', 'body', '*', 'td{', '#a', 'td::before', '[onclick]', 'td:not(', 'td)', '/* */ td', 'td,', ', td', 'td,,p', '~ p', 'td, + p', 'html td', ':root'])
            assert.throws(() => scopedSelector(wrong), /Unknown selector/, wrong);
    });

    it('refuses declarations that could leave the sheet or load something', () => {
        const target = {style: {setProperty() { }}};
        appearance.setStyle(target, {'background-color': 'rgba(0, 0, 0, 0.5)', 'position': 'absolute', 'width': 'calc((100% - 2em) / 3)', 'transform': 'translateX(2px) rotate(90deg)', 'height': 'round(up, 100ch, 1px)'});
        for (const [name, value] of [['background', 'url(x)'], ['position', 'fixed'], ['position', 'sticky'], ['color', 'red;top:0'], ['--x', '1'], ['width', 'expression(1)'], ['background-image', 'image-set("a")'], ['background', 'red Image-Set ("a")'], ['background', 'cross-fade(a)'], ['width', 'env(x)'], ['width', 'calc(1px + var(--x))'], ['color', '\\75rl(a)']])
            assert.throws(() => appearance.setStyle(target, {[name]: value}), /Unknown style/, name + ' ' + value);
    });

    it('refuses what would hide an answer without announcing it', () => {
        const element = {style: {setProperty() { }}, classList: {add() { }}, setAttribute() { }};
        const style = {'opacity': '0.65', 'width': '0.5em', 'height': '10px', 'transform': 'scale(0.9)', 'font-size': '10px'};
        appearance.dressControl(element, {style, attributes: {tabindex: '3', size: '4'}, classes: ['wide']});
        assert.throws(() => appearance.dressControl(element, {attributes: {type: 'hidden'}}), /Unknown attribute type/);
        for (const [name, value] of [['opacity', '0'], ['opacity', '.0'], ['opacity', '0%'], ['transform', 'scale(0)'], ['transform', 'rotate(1deg) scaleX( 0.0 )'], ['transform', 'scale(1, 0)']])
            assert.throws(() => appearance.setStyle(element, {[name]: value}), /Unknown style/, name + ' ' + value);
        for (const [name, value] of [['width', '0'], ['height', '0px'], ['max-height', '.0em'], ['font-size', '0'], ['display', 'none'], ['visibility', 'hidden']])
            assert.throws(() => appearance.dressControl(element, {style: {[name]: value}}), /Unknown style/, name + ' ' + value);
    });

    it('accepts and refuses the same styles as the compiler', () => {
        const {cases} = JSON.parse(fs.readFileSync(path.join(__dirname, '../src/test/resources/native-forms/style-cases.json'), 'utf8'));
        const element = () => ({style: {setProperty() { }}, classList: {add() { }}, setAttribute() { }});
        // A rule writes its declarations with the same function; its style sheet exists only in a browser.
        const use = {any: style => appearance.setStyle(element(), style), rule: style => appearance.setStyle(element(), style, true), question: style => appearance.dressControl(element(), {style})};
        for (const {where, name, value, accepted} of cases) {
            const check = () => use[where]({[name]: value});
            if (accepted) assert.doesNotThrow(check, [where, name, value].join(' '));
            else assert.throws(check, /Unknown style/, [where, name, value].join(' '));
        }
    });

    it('needs a unit for the same sizes as the schema', () => {
        const {properties} = JSON.parse(fs.readFileSync(RESOURCES + 'native-forms/spec/v1/layout.schema.json', 'utf8')).$defs.style;
        const target = {style: {setProperty() { }}};
        const refuses = (name, value) => { try { appearance.setStyle(target, {[name]: value}); return false; } catch { return true; } };
        assert.deepEqual([...appearance.SIZES].sort(), Object.keys(properties).sort());
        for (const name of appearance.SIZES) assert.deepEqual(['10', '1px 2', '0', '10px'].map(value => refuses(name, value)), [true, true, false, false], name);
        for (const name of ['line-height', 'font-weight', 'order', 'orphans', 'widows', 'z-index', 'zoom', 'tab-size', 'flex', 'flex-grow', 'flex-shrink', 'column-count', 'columns', 'grid-row', 'grid-column', 'font', 'border-image',
            'border-color', 'border-style', 'border-collapse', 'background-color', 'list-style']) assert.equal(refuses(name, '10'), false, name);
    });

    it('accepts and refuses the same style values as the schema', () => {
        const {pattern, not} = JSON.parse(fs.readFileSync(RESOURCES + 'native-forms/spec/v1/layout.schema.json', 'utf8')).$defs.style.additionalProperties;
        const [allowed, refused] = [new RegExp(pattern), new RegExp(not.pattern.replace('(?i:', '(?:'), 'i')];
        const target = {style: {setProperty() { }}};
        for (const name of ['rgb', 'RGBA', 'hsl', 'calc', 'min', 'max', 'clamp', 'round', 'minmax', 'repeat', 'fit-content', 'linear-gradient', 'repeating-radial-gradient',
            'translateX', 'scale', 'rotate', 'skewY', 'matrix', 'url', 'src', 'image', 'image-set', '-webkit-image-set', 'cross-fade', 'element', 'paint', 'var', 'env', 'attr', 'expression', 'xcalc', 'calc-x']) {
            for (const value of [name + '(1)', '1px ' + name + '(1)', 'calc(1px + ' + name + '(1))']) {
                let isAccepted = true;
                try { appearance.setStyle(target, {width: value}); } catch { isAccepted = false; }
                assert.equal(isAccepted, allowed.test(value) && !refused.test(value), value);
                assert.equal(isAccepted, !/url|src|image|cross|element|paint|var|env|attr|expression|xcalc|calc-x/.test(value), value);
            }
        }
    });
});

describe('the page of native forms', () => {
    it('names the digest of every file of the runtime, because the browser refuses one that has changed', () => {
        const webapp = path.join(__dirname, '../src/main/webapp/');
        const page = fs.readFileSync(webapp + 'WEB-INF/jsp/form/engine/form.jsp', 'utf8');
        const pinned = Object.fromEntries([...page.matchAll(/(?:src|href)="[^"]*?\}\/((?:js|css)\/native-form\/[\w.-]+)(?:\?[^"]*)?" integrity="([^"]*)"/g)].map(([, file, digest]) => [file, digest]));
        const files = ['js', 'css'].flatMap(type => fs.readdirSync(webapp + type + '/native-form').map(name => type + '/native-form/' + name)).filter(name => /\.(?:js|css)$/.test(name));
        assert.deepEqual(pinned, Object.fromEntries(files.map(file => [file, 'sha384-' + createHash('sha384').update(fs.readFileSync(webapp + file)).digest('base64')])));
    });
});

describe('plots', () => {
    it('places values on a linear axis and leaves the others out', () => {
        const axis = {min: 10, max: 20, from: 100, to: 300};
        assert.deepEqual([10, 15, 20, 9.9, 20.1].map(value => plot.position(axis, value)), [100, 200, 300, null, null]);
        assert.equal(plot.position({min: 0, max: 100, from: 240, to: 40}, 25), 190);
    });

    it('counts the edge of an area as inside', () => {
        const area = [[0, 0], [10, 0], [10, 10], [0, 10]];
        assert.deepEqual([[5, 5], [0, 5], [10, 10], [11, 5], [-1, -1]].map(point => plot.inside(point, area)), [true, true, true, false, false]);
    });

    it('handles dates before year 100 without mapping them into the 1900s', async () => {
        const {FormModel} = await import(DIRECTORY + 'model.js');
        const data = {form: {language: 'en'}, questions: {day: {type: 'date', text: 'Day', page: 'p', group: null, options: []}},
            groups: {}, layout: {controls: {}, pages: [{id: 'p'}]}, answers: {values: {day: ['VALUE', '0050-01-06']}, rows: {}},
            record: {isNew: false, isReadOnly: false}, clinic: {}, facts: {}, results: {}, parameters: {}, behaviour: {}};
        const model = new FormModel(data);
        const view = {model, wording: text => typeof text === 'string' ? text : '', textAt: (expr, where) => String(model.value(expr, where) ?? '')};
        const found = plot.pointsOf(view, {
            x: {type: 'date', min: '0050-01-01', max: '0050-01-11', from: 0, to: 100},
            y: {type: 'decimal', min: 0, max: 10, from: 100, to: 0},
            series: [{points: [{x: {item: 'day'}, y: 5}]}]
        }, {});
        assert.deepEqual(found[0].at, [50, 50]);
    });
});

describe('wording', () => {
    const PREFIX = 'form.engine.';
    const places = text => [...text.matchAll(/\{([A-Za-z]+)\}/g)].map(match => match[1]).sort();

    function bundle(language) {
        const entries = fs.readFileSync(RESOURCES + 'oscarResources_' + language + '.properties', 'latin1').split(/\r?\n/)
            .filter(line => line.startsWith(PREFIX)).map(line => [line.slice(PREFIX.length, line.indexOf('=')), line.slice(line.indexOf('=') + 1)]);
        return new Map(entries.map(([key, text]) => [key, text.replace(/\\u([0-9a-f]{4})/gi, (code, digits) => String.fromCharCode(parseInt(digits, 16)))]));
    }

    it('is in every language, with the same places for values', () => {
        for (const language of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
            const texts = bundle(language);
            for (const [key, english] of Object.entries(messages.ENGLISH)) {
                assert.ok(texts.get(key), language + ' ' + key);
                assert.deepEqual(places(texts.get(key)), places(english), language + ' ' + key);
                if (language === 'en') assert.equal(texts.get(key), english, key);
            }
        }
    });

    it('begins a refusal with the words that CARLOS uses itself, so that they are not said twice', () => {
        for (const language of ['en', 'es', 'fr', 'pl', 'pt_BR']) {
            const texts = bundle(language);
            const plain = key => texts.get(key).replaceAll('’', "'");
            for (const key of ['refusal.check', 'refusal.staleConfirm']) assert.ok(plain(key).startsWith(plain('save.refused').replace(/\.$/, '')), language + ' ' + key);
        }
    });

    it('is defined for every key that the runtime names', () => {
        for (const [name, text] of sources()) for (const [, key] of text.matchAll(/say\('([a-zA-Z.-]+[a-zA-Z])'[,)]/g)) assert.ok(Object.hasOwn(messages.ENGLISH, key), name + ' ' + key);
    });
});

describe('a window whose save has left a draft on the server', () => {
    const URLS = {save: '/carlos/form/nativeSave', draft: '/carlos/form/nativeDraft'};
    let Session;
    let FormModel;
    before(async () => { [{Session}, {FormModel}] = await Promise.all(['session', 'model'].map(name => import(DIRECTORY + name + '.js'))); });

    /**
     * Saves the note of a new form.
     *
     * @param later what the clinician enters while the save is on its way
     * @return the requests for drafts and what the page says then
     */
    const save = async (t, {hasDraft, later = {}, mode = 'draft'}) => {
        const question = type => ({type, text: 'FAKE', page: 'p', group: null, options: [], maxLength: null});
        const data = {view: 'edit', form: {language: 'en'}, urls: URLS, record: {id: null, isNew: true, isReadOnly: false}, editor: {token: 'one'}, groups: {}, parameters: {}, clinic: {}, facts: {}, results: {},
            questions: {note: question('string'), size: question('decimal')}, layout: {controls: {}, pages: [{id: 'p'}]}, answers: {values: {}, rows: {}}, behaviour: {lifecycle: {autosave: {mode}}}};
        const model = new FormModel(data);
        const enter = answers => model.edit(Object.entries(answers).map(([id, answer]) => [model.cell(id), answer]));
        const drafts = [];
        const given = {location: {href: 'http://localhost/carlos/form/native?form=f&formId=new'}, history: {state: null, replaceState() {}}, window: {refreshEncounterForms: () => true, opener: null},
            document: {querySelector: () => ({value: 'FAKE-CSRF'})}, fetch: async (url, {body}) => {
                const sent = JSON.parse(body);
                if (url === URLS.draft) drafts.push([sent.token, sent.action, sent.set]);
                else enter(later);
                return Response.json(url === URLS.draft ? {saved: null} : {record: {id: '5', isNew: false}, token: 'two', rowKeys: {}, waiting: {}, links: {}, hasDraft});
            }};
        const had = Object.fromEntries(Object.keys(given).map(name => [name, Object.getOwnPropertyDescriptor(globalThis, name)]));
        for (const [name, value] of Object.entries(given)) Object.defineProperty(globalThis, name, {value, configurable: true, writable: true});
        t.after(() => { for (const [name, own] of Object.entries(had)) if (own) Object.defineProperty(globalThis, name, own); else delete globalThis[name]; });
        const view = {main: {setAttribute() {}, removeAttribute() {}}, notices: {querySelectorAll: () => []}, state: {textContent: ''}, setState(text) { this.state.textContent = text; }, notice() {}, announce() {}, tellPaper() {}, clearIssues() {}, nameOf: ({id}) => id};
        const session = new Session(data, model, view);
        session.commands = {start() {}};
        enter({note: {state: 'VALUE', text: 'FAKE'}});
        assert.equal(await session.save('save'), true);
        return [drafts, view.state.textContent.replace(/\d.*(?=\.$)/, 'TIME')];
    };
    const VALUE = {size: {state: 'VALUE', text: '7'}};
    const UNFINISHED = {size: {state: 'INVALID', text: '7,', problem: 'FAKE'}};

    it('removes it when nothing is unsaved any more, and says that the form is saved', async t => {
        assert.deepEqual(await save(t, {hasDraft: true}), [[['two', 'discard', {}]], 'Saved at TIME.']);
        assert.deepEqual(await save(t, {hasDraft: true, mode: 'off'}), [[['two', 'discard', {}]], 'Saved at TIME.']);
    });

    it('puts what was entered later in its place', async t => {
        assert.deepEqual(await save(t, {hasDraft: true, later: VALUE}), [[['two', 'keep', {size: '7'}]], 'Unsaved answers kept privately at TIME.']);
    });

    it('removes it also when what was entered later is not finished, which no draft holds', async t => {
        assert.deepEqual(await save(t, {hasDraft: true, later: UNFINISHED}), [[['two', 'discard', {}]], 'Unsaved changes Not kept, because it is not finished: size.']);
    });

    it('sends nothing when no draft was left, or when the package has none for what was entered later', async t => {
        assert.deepEqual(await save(t, {hasDraft: false}), [[], 'Saved at TIME.']);
        assert.deepEqual(await save(t, {hasDraft: false, later: VALUE}), [[], 'Unsaved changes']);
        assert.deepEqual(await save(t, {hasDraft: true, later: VALUE, mode: 'off'}), [[], 'Unsaved changes']);
    });
});

describe('session notice URLs, carryOut token refresh, and serialized drafts', () => {
    const URLS = {save: '/carlos/form/nativeSave', draft: '/carlos/form/nativeDraft', invoke: '/carlos/form/nativeInvoke', form: '/carlos/form/native?form=f&formId=5'};
    let Session;
    let FormModel;
    before(async () => { [{Session}, {FormModel}] = await Promise.all(['session', 'model'].map(name => import(DIRECTORY + name + '.js'))); });

    function installGlobals(t, overrides) {
        const had = Object.fromEntries(Object.keys(overrides).map(name => [name, Object.getOwnPropertyDescriptor(globalThis, name)]));
        for (const [name, value] of Object.entries(overrides)) Object.defineProperty(globalThis, name, {value, configurable: true, writable: true});
        t.after(() => { for (const [name, own] of Object.entries(had)) if (own) Object.defineProperty(globalThis, name, own); else delete globalThis[name]; });
    }

    it('renders safe local notice.url action buttons and ignores unsafe URLs', t => {
        const notices = [];
        const opened = [];
        installGlobals(t, {
            open: (url, target) => opened.push([url, target]),
            location: {href: 'https://carlos.invalid/carlos/form/native', origin: 'https://carlos.invalid'},
            addEventListener() {},
            document: {addEventListener() {}, querySelector: () => ({value: 'FAKE-CSRF'})}
        });
        const data = {view: 'edit', form: {language: 'en'}, urls: URLS, record: {id: '5', isNew: false, isReadOnly: false}, editor: {token: 't1'}, groups: {}, parameters: {}, clinic: {}, facts: {}, results: {}, undisplayed: [],
            questions: {note: {type: 'string', text: 'Note', page: 'p', group: null, options: [], maxLength: null}}, layout: {controls: {}, pages: [{id: 'p'}]}, answers: {values: {}, rows: {}},
            behaviour: {lifecycle: {autosave: {mode: 'off'}}},
            notices: [
                {severity: 'warning', text: 'Newer exists', url: '/carlos/form/native?form=f&formId=9'},
                {severity: 'warning', text: 'Protocol relative', url: '//evil.invalid/x'},
                {severity: 'warning', text: 'Backslash', url: '/\\evil.invalid/x'},
                {severity: 'warning', text: 'Script', url: 'javascript:alert(1)'}
            ]};
        const model = new FormModel(data);
        const view = {notice(id, details) { notices.push([id, details]); }, setState() {}, announce() {}, tellPaper() {}, clearIssues() {}, withoutControl: () => ({answers: [], details: []}), nameOf: ({id}) => id, state: {textContent: ''}, sheet: {inert: false}, updateOffers() {}};
        const session = new Session(data, model, view);
        session.start();
        assert.equal(notices[0][1].actions.length, 1);
        assert.equal(notices[0][1].actions[0].run(), false);
        assert.deepEqual(opened, [['/carlos/form/native?form=f&formId=9', '_blank']]);
        for (const index of [1, 2, 3]) assert.deepEqual(notices[index][1].actions, [], 'unsafe notice url ' + index);
    });

    it('refreshes the editor token while preserving receipt on carryOut retries', async t => {
        const sent = [];
        let calls = 0;
        installGlobals(t, {
            location: {href: 'https://carlos.invalid/carlos/form/native', origin: 'https://carlos.invalid'},
            document: {querySelector: () => ({value: 'FAKE-CSRF'})},
            fetch: async (url, {body}) => {
                sent.push(JSON.parse(body));
                calls++;
                // sendSafely retries once automatically, so fail both attempts of the first carryOut.
                if (calls <= 2) throw new TypeError('network down');
                return Response.json({state: 'ok', rows: [], message: null});
            }
        });
        const data = {view: 'edit', form: {language: 'en'}, urls: URLS, record: {id: '5', isNew: false, isReadOnly: false}, editor: {token: 'tok-1'}, groups: {}, parameters: {}, clinic: {}, facts: {}, results: {}, undisplayed: [],
            questions: {note: {type: 'string', text: 'Note', page: 'p', group: null, options: [], maxLength: null}}, layout: {controls: {}, pages: [{id: 'p'}]}, answers: {values: {}, rows: {}}, behaviour: {}};
        const model = new FormModel(data);
        const view = {notice() {}, setState() {}, announce() {}, tellPaper() {}, clearIssues() {}, withoutControl: () => [], nameOf: ({id}) => id, sheet: {inert: false}, updateOffers() {}};
        const session = new Session(data, model, view);
        const first = await session.carryOut('chart.write', {x: 1});
        assert.equal(first.isDone, false);
        session.token = 'tok-2';
        const second = await session.carryOut('chart.write', {x: 1});
        assert.equal(second.isDone, true);
        assert.equal(sent.length, 3);
        assert.equal(sent[0].token, 'tok-1');
        assert.equal(sent[2].token, 'tok-2');
        assert.equal(sent[2].receipt, sent[0].receipt);
    });

    it('dispatches initial visibilitychange keepalive synchronously and skips overlapping ones', async t => {
        let resolveDraft;
        const calls = [];
        let visibilityHandler = null;
        installGlobals(t, {
            location: {href: 'https://carlos.invalid/carlos/form/native', origin: 'https://carlos.invalid'},
            setInterval: () => 0,
            clearInterval() {},
            addEventListener() {},
            document: {
                visibilityState: 'hidden',
                addEventListener(type, fn) { if (type === 'visibilitychange') visibilityHandler = fn; },
                querySelector: () => ({value: 'FAKE-CSRF'})
            },
            fetch: (url, opts) => {
                calls.push({url, keepalive: opts.keepalive, body: JSON.parse(opts.body)});
                return new Promise(resolve => { resolveDraft = () => resolve(Response.json({saved: '2026-01-01T00:00:00'})); });
            }
        });
        const data = {view: 'edit', form: {language: 'en'}, urls: URLS, record: {id: '5', isNew: false, isReadOnly: false}, editor: {token: 'tok-1'}, groups: {}, parameters: {}, clinic: {}, facts: {}, results: {}, undisplayed: [],
            questions: {note: {type: 'string', text: 'Note', page: 'p', group: null, options: [], maxLength: null}}, layout: {controls: {}, pages: [{id: 'p'}]}, answers: {values: {}, rows: {}},
            behaviour: {lifecycle: {autosave: {mode: 'draft', seconds: 3600}}}};
        const model = new FormModel(data);
        const view = {notice() {}, setState() {}, announce() {}, tellPaper() {}, clearIssues() {}, withoutControl: () => ({answers: [], details: []}), nameOf: ({id}) => id, state: {textContent: ''}, sheet: {inert: false}, updateOffers() {}};
        const session = new Session(data, model, view);
        session.start();
        model.edit([[model.cell('note'), {state: 'VALUE', text: 'FAKE'}]]);
        // First visibilitychange starts synchronously and arms #drafting so overlapping ones are skipped.
        visibilityHandler();
        visibilityHandler();
        await new Promise(resolve => setTimeout(resolve, 0));
        assert.equal(calls.length, 1);
        assert.equal(calls[0].keepalive, true);
        resolveDraft();
    });

    it('keeps recovery UI inert without calling location.replace after readOnlyAfterSave finish', async t => {
        let replaced = false;
        let updatedOffers = 0;
        const states = [];
        const appended = [];
        const makeEl = tag => ({tag, hidden: false, value: '', id: '', setAttribute(k, v) { if (k === 'id') this.id = v; }, toggleAttribute(k, v) { if (k === 'hidden') this.hidden = v; }, append(...kids) { this.children = kids; }, remove() {}});
        installGlobals(t, {
            window: {opener: null},
            location: {href: 'https://carlos.invalid/carlos/form/native', origin: 'https://carlos.invalid', replace() { replaced = true; }},
            history: {replaceState() {}},
            addEventListener() {},
            document: {
                createElement: makeEl,
                getElementById: id => id === 'encounterFormRecovery' ? appended.find(node => node.id === id) ?? null : null,
                querySelector: () => ({value: 'FAKE-CSRF'})
            },
            fetch: async () => Response.json({record: {id: '5', isNew: false, isReadOnly: true, isLatest: true}, token: null, readingToken: 'rt',
                rowKeys: {}, waiting: {}, outdated: [], notices: [], stored: {values: {}, rows: {}}, chartRefresh: [], undisplayed: []})
        });
        const data = {view: 'edit', form: {language: 'en'}, urls: URLS, record: {id: '5', isNew: false, isReadOnly: false}, editor: {token: 'tok-1'}, groups: {}, parameters: {}, clinic: {}, facts: {}, results: {}, undisplayed: [],
            questions: {note: {type: 'string', text: 'Note', page: 'p', group: null, options: [], maxLength: null}}, layout: {controls: {}, pages: [{id: 'p'}]}, answers: {values: {}, rows: {}},
            behaviour: {lifecycle: {autosave: {mode: 'off'}, readOnlyAfterSave: true, encounterText: 'Completed note'}}};
        const model = new FormModel(data);
        const view = {main: {setAttribute() {}, removeAttribute() {}}, notice() {}, notices: {append: node => appended.push(node), querySelectorAll: () => []}, setState: text => states.push(text), announce() {}, tellPaper() {}, clearIssues() {},
            withoutControl: () => ({answers: [], details: []}), nameOf: ({id}) => id, wording: text => text, state: {textContent: ''}, sheet: {inert: false}, isPrinting: false,
            updateOffers() { updatedOffers++; }};
        const session = new Session(data, model, view);
        model.edit([[model.cell('note'), {state: 'VALUE', text: 'FAKE'}]]);
        const saved = await session.save('saveExit');
        assert.equal(saved, true);
        session.allDone();
        assert.equal(replaced, false, 'must not wipe recovery UI with location.replace()');
        assert.equal(view.sheet.inert, true);
        assert.ok(updatedOffers >= 1);
        assert.equal(appended.some(node => node.id === 'encounterFormRecovery' && !node.hidden), true);
    });
});

describe('SavedFormRevision localized address warning', () => {
    it('reads data-address-warning from the form dataset and falls back to English', () => {
        const vm = require('node:vm');
        const source = fs.readFileSync(path.join(__dirname, '../src/main/webapp/share/javascript/forms/form-saved-revision.js'), 'utf8');
        const sandbox = {location: {origin: 'https://localhost'}, history: {replaceState() { throw new Error('blocked'); }}, URL};
        vm.runInNewContext(source + '\nthis.SavedFormRevision = SavedFormRevision;', sandbox);
        const localized = sandbox.SavedFormRevision.updateLocation({dataset: {addressWarning: 'Adresse non mise a jour.'}, elements: {namedItem: () => null}}, '/carlos/form/formname', '9');
        const fallback = sandbox.SavedFormRevision.updateLocation({dataset: {}, elements: {namedItem: () => null}}, '/carlos/form/formname', '9');
        assert.equal(localized, ' Adresse non mise a jour.');
        assert.equal(fallback, ' Reload could open an older revision. Reopen the saved form from the chart.');
    });
});

describe('sources of the runtime', () => {
    it('neither evaluate text, write markup, nor keep answers in the browser', () => {
        for (const [name, text] of sources()) {
            const code = text.replace(/\/\*[\s\S]*?\*\/|^\s*\/\/.*$/gm, '');
            assert.doesNotMatch(code, /\beval\(|new Function|innerHTML|outerHTML|insertAdjacentHTML|document\.write|localStorage|sessionStorage|indexedDB|document\.cookie/, name);
        }
    });
});

describe('saved page print addresses', () => {
    const print = {do: 'print', report: 'paper', selection: 'second', save: 'never'};
    async function open(page, changes = {}, extra = []) {
        const {Commands} = await import(DIRECTORY + 'commands.js');
        const button = {kind: 'button', command: 'copy'};
        const data = {record: {id: '73', page: 'two'}, behaviour: {commands: {
            copy: {readOnly: true, steps: [print]}, other: {readOnly: true, steps: [{...print, selection: 'first'}]},
        }}, layout: {pages: [{id: 'one', items: [{...button, command: 'other'}]},
            {id: 'two', items: [button, {kind: 'element', items: [button]}, ...extra]}]}};
        Object.assign(data.behaviour.commands.copy, changes);
        const commands = new Commands(data, {subscribe() {}}, {pages: {activePage: 'two'}}, {printReport: step => step});
        commands.printScreen = () => 'screen';
        return commands.printAddress(page);
    }

    it('uses only the explicit page’s single report, even with two copies of the button', async () => {
        assert.deepEqual(await open('two'), print);
        assert.equal(await open(null), 'screen');
        assert.equal(await open('one'), 'screen');
    });

    it('keeps screen printing when two reports are offered on one page', async () => {
        const other = {kind: 'button', command: 'other'};
        assert.equal(await open('two', {}, [other]), 'screen');
        assert.deepEqual(await open('two', {}, [{...other, enabledWhen: false}]), print);
    });

    it('never launches an editable, conditional or compound command', async () => {
        assert.equal(await open('two', {readOnly: false}), 'screen');
        assert.equal(await open('two', {steps: [{...print, when: false}]}), 'screen');
        assert.equal(await open('two', {steps: [print, {do: 'exit'}]}), 'screen');
    });
});
