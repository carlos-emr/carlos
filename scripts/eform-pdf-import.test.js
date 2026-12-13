// SPDX-License-Identifier: GPL-2.0-or-later
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const src = fs.readFileSync(path.resolve(__dirname, '../src/main/webapp/library/eforms/pdf/detect.js'));
const detector = import('data:text/javascript;base64,' + src.toString('base64'));

test('tag suggestions use the installed catalogue and respect subject and date format', async () => {
    const { suggest } = await detector;
    const tags = new Set([
        'patient_name',
        'dobc2',
        'dobc3',
        'dobc',
        'phone',
        'hin',
        'doctor',
        'clinic_phone',
        'today',
        'current_user',
        'sin',
    ]);
    for (const [label, want] of Object.entries({
        'Patient Name': 'patient_name',
        'DOB DD/MM/YYYY': 'dobc',
        'DOB YYYY/MM/DD': 'dobc2',
        'DOB MM/DD/YYYY': 'dobc3',
        'Family Physician': 'doctor',
        'Clinic Phone': 'clinic_phone',
        'Health Card': 'hin',
        Name: '',
        'Referring Physician': '',
        Date: '',
        'Date signed': 'today',
        'Date of referral': 'today',
        'Previous referral date': '',
        'Date of injury': '',
        Signature: '',
        'Emergency Contact Phone': '',
        'Family Doctor Phone': '',
        'Social Insurance Number': '',
        'Office Use Only Name': '',
        'Patient Phone': 'phone',
        'Patient Email': '',
        'Dependent PHN': '',
        "Dependant's Date of Birth": '',
        'Policyholder DOB': '',
        'Subscriber Health Card': '',
        'Personal Health Number of Spouse': '',
        'Patient Health Card Expiration Date': '',
        'Patient PHN': 'hin',
    })) {
        assert.equal(suggest(label, tags), want, label);
    }
    assert.equal(suggest('Patient Name', tags, 'checkbox'), '');
    assert.equal(suggest('Patient Name', new Set()), '');
});

test('PDF paths preserve manual-only sections and relatives even with field tooltips', async () => {
    const { widgets, suggest } = await detector;
    const tags = new Set(['hin', 'dobc2']);
    const viewport = { width: 100, height: 100, convertToViewportPoint: (x, y) => [x, y] };
    for (const [fieldName, alternativeText, label, tag] of [
        ['Dependent2.PHN', 'Health Number', 'Dependent2 Health Number', ''],
        ['Guardian1.DOB', undefined, 'Guardian1 DOB', ''],
        ['Guardian1.PHN', undefined, 'Guardian1 PHN', ''],
        ['EmergencyContact1.DOB', undefined, 'EmergencyContact1 DOB', ''],
        ['EmergencyContact2.DOB', 'Date of Birth', 'EmergencyContact2 Date of Birth', ''],
        ['OfficeUseOnly.DOB', undefined, 'OfficeUseOnly DOB', ''],
        ['Page1.OfficeUseOnly.PHN', 'Health Number', 'OfficeUseOnly Health Number', ''],
        ['CopyTo.DOB', 'Date of Birth', 'CopyTo Date of Birth', ''],
        ['ReferredTo.PHN', undefined, 'ReferredTo PHN', ''],
        ['Patient.DOB', undefined, 'DOB', 'dobc2'],
        ['Patient.PHN', undefined, 'PHN', 'hin'],
    ]) {
        const [field] = widgets(
            [{ subtype: 'Widget', fieldType: 'Tx', rect: [1, 2, 40, 20], fieldName, alternativeText }],
            viewport
        );
        assert.equal(field.label, label, fieldName);
        assert.equal(suggest(field.label, tags), tag, fieldName);
    }
});

test('PDF widgets preserve groups and choices, ignore hidden fields, values and buttons and rotate to the raster', async () => {
    const { widgets } = await detector;
    const options = [{ displayValue: 'Yes', exportValue: 'Y' }];
    const result = widgets(
        [
            { fieldType: 'Tx', multiLine: true, fieldValue: 'discard' },
            { fieldType: 'Btn', radioButton: true, fieldName: 'choice', buttonValue: 'Option A' },
            { fieldType: 'Btn', radioButton: true, fieldName: 'choice', buttonValue: 'Option B' },
            { fieldType: 'Ch', options },
            { fieldType: 'Sig' },
            { fieldType: 'Tx', hidden: true },
            { fieldType: 'Btn', pushButton: true },
        ].map((a) => ({ subtype: 'Widget', rect: [1, 2, 31, 42], ...a })),
        { width: 100, height: 100, convertToViewportPoint: (x, y) => [100 - y, x] }
    );
    assert.deepEqual(
        result.map((f) => f.type),
        ['textarea', 'radio', 'radio', 'select', 'signature']
    );
    assert.equal(result[1].group, result[2].group);
    assert.equal(result[3].options, options);
    assert.deepEqual(result[0], { x: 58, y: 1, w: 40, h: 30, type: 'textarea', label: '' });
});

test('visual detection finds empty boxes and writing lines without OCR', async () => {
    const { visual, labelFields } = await detector;
    const width = 1200,
        height = 1600;
    const data = new Uint8ClampedArray(width * height * 4).fill(255);
    function line(x, y, w) {
        data.fill(0, 4 * (y * width + x), 4 * (y * width + x + w));
    }
    line(200, 80, 350);
    for (const [x, y, w, h] of [
        [40, 120, 20, 20],
        [90, 150, 450, 120],
    ]) {
        line(x, y, w);
        line(x, y + h, w);
        for (let i = 1; i < h; i++) {
            line(x, y + i, 1);
            line(x + w - 1, y + i, 1);
        }
    }
    const fields = visual({ data, width, height });
    assert.deepEqual(
        fields.map((f) => f.type),
        ['text', 'checkbox', 'textarea']
    );
    labelFields(fields, [{ x: 100, y: 60, w: 85, h: 18, text: 'Patient Name' }], width);
    assert.equal(fields[0].label, 'Patient Name');
});
