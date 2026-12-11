/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
'use strict';

// Generate inputs only. PhoneEntryGeneratedUnitTest records the Java reader's answers.
function generate() {
    let seed = 20261210;
    const pick = choices => {
        seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
        return choices[Math.floor(seed / 0x100000000 * choices.length)];
    };
    const areas = ['204', '250', '306', '403', '416', '514', '604', '613', '778', '902', '905'];
    const digits = '0123456789';
    const rows = [];
    for (let i = 0; i < 5000; i++) {
        const area = pick(areas);
        const local = '01' + pick(digits) + pick(digits);
        const number = area + '-555-' + local;
        const compact = area + '555' + local;
        const ext = pick(digits) + pick(digits);
        const kind = pick(['patient', 'phone', 'fax']);
        const label = pick(['x', 'ext', '#', 'xt', 'xtn', 'extn', 'extension', 'poste', 'ext.']);
        const entries = [
            [kind, compact], [kind, '(' + area + ') 555-' + local], [kind, '1 ' + number],
            [kind, number.replaceAll('-', '.')], [kind, '+1' + compact + ';ext=' + ext],
            [kind, number + ' ' + label + ext], [kind, number + ' loc'], ['patient', '*' + compact],
            [kind, area + pick(['=', '_', String.fromCharCode(96)]) + '555-' + local],
            [kind, number + ' (' + label + ext + ')'], [kind, number + '-' + ext],
            [kind, '001' + compact], [kind, '+44 0 20 7946 ' + local],
            [kind, (kind === 'fax' ? 'Fax: ' : 'T: ') + number], ['phone', '1-800-555-01' + pick(['AA', 'AB', 'AC'])],
            [kind, compact + '-' + ext], ['ext', label + ext], ['ext', '(x' + ext + ')'],
            ['ext', 'after 5pm'], ['ext', compact], [kind, '555-' + local],
            [kind, '905-' + number], [kind, '(250) ' + number], [kind, number + ' (mom)'],
            [kind, number + ' ' + compact], [kind, area + '-'], [kind, '(' + area + ')'],
            [kind, '000-000-0000'], [kind, pick(['n/a', 'none', 'unknown'])],
            [kind, '+44 20 7946 ' + local], [kind, '011 44 20 7946 ' + local],
            [kind, '00 44 20 7946 ' + local], [kind, 'F. ' + number],
            [kind, number + '=4'], [kind, '310-' + local], [kind, '905-011 44 20 7946 ' + local],
            [kind, number + ' x' + compact], [kind, area + '5-55-' + local],
            [kind, '905-' + '555-' + local], [kind, '905-+' + compact], [kind, number + ' ,'],
            ['patient', number + '*'], [kind, number + ' x007'], [kind, 'tel:+1' + compact]
        ];
        const [entryKind, value] = entries[i % entries.length];
        rows.push({kind: entryKind, value});
    }
    return rows;
}

if (require.main === module) process.stdout.write(JSON.stringify(generate()) + '\n');
module.exports = {generate};
