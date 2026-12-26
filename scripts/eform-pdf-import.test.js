// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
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
        Child1DOB: '',
        Dependent2PHN: '',
        EmergencyContact1dob: '',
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

test('PDF tooltips cannot hide the subject, card validity dates or separate DOB boxes', async () => {
    const { widgets, suggest, phraseFor } = await detector;
    const tags = new Set(['hin', 'hinversion', 'dobc2', 'dob_year', 'dob_month', 'dob_day']);
    const viewport = { width: 100, height: 100, convertToViewportPoint: (x, y) => [x, y] };
    for (const [fieldName, alternativeText, tag, type] of [
        ['Child1DOB', 'Date of Birth', '', 'date'],
        ['Dependent2PHN', 'Health Number', '', 'text'],
        ['Page1.EmergencyContact1DOB', 'DOB', '', 'text'],
        ['HealthCardExpiryDate', 'Health Card', '', 'text'],
        ['Patient.HealthCardExpiry1', 'PHN', '', 'text'],
        ['Patient.HealthCard.IssueDate', 'PHN', '', 'text'],
        ['Patient.Expiration.VersionCode', 'Version Code', '', 'text'],
        ['Patient.ValidUntil', 'Patient OHIP number', '', 'text'],
        ['Health Card Validity', 'Health Card', '', 'text'],
        ['HealthCard.MMDDYYYY', 'Health Card', '', 'text'],
        ['DOBDDMMYYYY', 'Date of Birth', '', 'text'],
        ['DOB_YYYYMM', 'Date of Birth', '', 'text'],
        ['Birth Year', undefined, 'dob_year', 'text'],
        ['Year of Birth', undefined, 'dob_year', 'text'],
        ['DOBYear', 'Date of Birth', 'dob_year', 'text'],
        ['DOBYear2', 'Date of Birth DD/MM/YYYY', 'dob_year', 'text'],
        ['DOBMM', 'Date of Birth', 'dob_month', 'text'],
        ['DOBDD', 'Date of Birth', 'dob_day', 'text'],
        ['DOBYear', 'Mother Date of Birth', '', 'text'],
        ['Patient.DOB.Month', undefined, 'dob_month', 'text'],
        ['Patient.DOB.Month', 'Date of Birth', 'dob_month', 'text'],
        ['DOBDay', 'Patient DOB', 'dob_day', 'text'],
        ['Guardian1.DOBMonth', 'Date of Birth', '', 'text'],
        ['DOB_YY', 'Date of Birth', '', 'text'],
        ['DOB_MM_DD', 'Date of Birth', '', 'text'],
        ['Text01', 'Date of Birth', 'dobc2', 'date'],
        ['Patient1PHN', 'Health Card', 'hin', 'text'],
        ['Patient.HealthCard.VersionCode', 'Health Card', 'hinversion', 'text'],
        ['Patient.HealthCard.VersionCode', 'PHN', 'hinversion', 'text'],
        ['Patient.HealthCard.Expiration.VersionCode', 'PHN', '', 'text'],
        ['Patient.HealthCard.VersionCode', 'Version Code', 'hinversion', 'text'],
    ]) {
        const [field] = widgets(
            [{ subtype: 'Widget', fieldType: 'Tx', rect: [1, 2, 40, 20], fieldName, alternativeText }],
            viewport
        );
        assert.equal(suggest(field.label, tags), tag, fieldName);
        assert.equal(suggest(phraseFor(field.label), tags), tag, fieldName + ' after normalization');
        assert.equal(field.type, type, fieldName);
        if (tag.startsWith('dob_')) assert.equal(suggest(field.label, new Set(['dobc2'])), '', fieldName);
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

const vendorDir = path.resolve(__dirname, '../src/main/webapp/library/eforms/pdf/vendor');
const manifest = JSON.parse(fs.readFileSync(path.join(vendorDir, 'manifest.json'), 'utf8'));

test('Liberation Sans stays on the upstream OFL release across pdfjs-dist refreshes', () => {
    const fonts = manifest.packages.find((pkg) => pkg.name === 'liberation-fonts');
    assert.ok(fonts);
    assert.equal(fonts.version, '2.1.5');
    assert.equal(fonts.license, 'OFL-1.1-RFN');
    assert.equal(fonts.purl, 'pkg:github/liberationfonts/liberation-fonts@' + fonts.version);
    assert.equal(
        fonts.sourceUrl,
        'https://github.com/liberationfonts/liberation-fonts/files/7261482/liberation-fonts-ttf-2.1.5.tar.gz'
    );
    assert.match(fonts.archiveSha256, /^[0-9a-f]{64}$/);
    const license = 'standard_fonts/LICENSE_LIBERATION';
    const faces = ['Bold', 'BoldItalic', 'Italic', 'Regular'].map(
        (style) => 'standard_fonts/LiberationSans-' + style + '.ttf'
    );
    assert.deepEqual(Object.keys(fonts.files).sort(), [license, ...faces]);
    assert.match(fs.readFileSync(path.join(vendorDir, license), 'utf8'), /SIL OPEN FONT LICENSE Version 1\.1/);
    // Check the embedded names too, in case a refresh recomputes digests for the old fonts.
    for (const face of faces) {
        const data = fs.readFileSync(path.join(vendorDir, face));
        assert.ok(data.includes('Version ' + fonts.version), face);
        assert.ok(data.includes('Licensed under the SIL Open Font License, Version 1.1'), face);
    }
});

test('vendored PDF and OCR assets match vendor/manifest.json SHA-256 digests with no untracked files', () => {
    const crypto = require('node:crypto');
    assert.equal(manifest.schemaVersion, 1);
    assert.ok(Array.isArray(manifest.packages) && manifest.packages.length >= 5);

    const declared = new Map();
    for (const pkg of manifest.packages) {
        if (pkg.name !== 'liberation-fonts') assert.match(pkg.purl, /^pkg:npm\/.+@.+$/);
        assert.ok(pkg.license && pkg.name && pkg.version);
        for (const [rel, expectedHash] of Object.entries(pkg.files)) {
            assert.ok(!declared.has(rel), 'duplicate manifest entry: ' + rel);
            assert.match(expectedHash, /^[0-9a-f]{64}$/);
            declared.set(rel, expectedHash);
        }
    }

    const actual = [];
    const walk = (dir) => {
        for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
            const full = path.join(dir, entry.name);
            if (entry.isDirectory()) walk(full);
            else if (entry.name !== 'manifest.json') actual.push(path.relative(vendorDir, full).replace(/\\/g, '/'));
        }
    };
    walk(vendorDir);
    assert.deepEqual(actual.sort(), Array.from(declared.keys()).sort());
    for (const [rel, expectedHash] of declared) {
        const digest = crypto.createHash('sha256').update(fs.readFileSync(path.join(vendorDir, rel))).digest('hex');
        assert.equal(digest, expectedHash, 'SHA-256 mismatch for ' + rel);
    }
});

test('initPdfEditor binds solely through the explicit host adapter and guards busy saves', async () => {
    const { pathToFileURL } = require('node:url');
    const { initPdfEditor } = await import(
        pathToFileURL(path.resolve(__dirname, '../src/main/webapp/library/eforms/pdf/editor.js')).href
    );

    const makeEl = (tag) => {
        const attrs = new Map();
        const el = {
            tagName: tag.toUpperCase(),
            children: [],
            options: [],
            dataset: {},
            style: {},
            disabled: false,
            hidden: false,
            open: false,
            value: '',
            textContent: '',
            classList: { add() {}, remove() {} },
            append(...nodes) {
                this.children.push(...nodes);
            },
            add(opt) {
                this.options.push(opt);
            },
            replaceChildren() {
                this.children = [];
            },
            setAttribute(k, v) {
                attrs.set(k, v);
                if (k === 'src') this.src = v;
            },
            removeAttribute(k) {
                attrs.delete(k);
            },
            hasAttribute(k) {
                return attrs.has(k);
            },
            addEventListener() {},
            showModal() {
                this.open = true;
            },
            close() {
                this.open = false;
            },
            querySelectorAll() {
                return [];
            },
            querySelector() {
                return null;
            },
        };
        return el;
    };

    const elements = new Map();
    for (const id of [
        'pdfReview',
        'pdfStatus',
        'pdfResults',
        'pdfScope',
        'pdfApply',
        'pdfUndo',
        'pdfMessages',
        'pdfAppend',
        'pdfCancel',
        'pdfImport',
        'pdfFile',
        'pdfDetect',
        'pdfTag',
        'pdfTools',
        'pdfMode',
        'inputForm',
        'oscarDbTagSelect',
    ]) {
        elements.set(id, makeEl('div'));
    }
    elements.get('pdfTools').hidden = true;
    elements.get('pdfMode').value = 'background';
    elements.get('inputForm').elements = [];
    for (const key of ['error', 'unsupported', 'limit', 'empty', 'unread', 'untagged', 'signature', 'missing', 'reading', 'name']) {
        const span = makeEl('span');
        span.dataset.key = key;
        span.textContent = key;
        elements.get('pdfMessages').children.push(span);
    }

    const fakePage = makeEl('div');
    const fakeImg = makeEl('img');
    fakeImg.id = 'img1';
    fakeImg.src = 'data:image/png;base64,QUJD';
    fakeImg.isConnected = true;
    elements.get('inputForm').querySelectorAll = (sel) => (sel === 'img.gen-layer1' ? [fakeImg] : []);
    const pageWrapper = {
        0: fakePage,
        width: () => 800,
        height: () => 1000,
        find: () => [],
        remove() {},
    };
    const imgWrapper = {
        0: fakeImg,
        css() {},
        remove() {},
    };
    const ctrlWrapper = {
        appendTo() {
            return this;
        },
        detach() {
            return this;
        },
        prependTo() {},
        remove() {},
    };

    let busy = true;
    const alerts = [];
    const savedImages = [];
    const host = {
        getFid: () => 0,
        isBusy: () => busy,
        getBusyAlert: () => 'busy-now',
        getDisplayImageSrc: () => '../eform/displayImage?imagefile=',
        getPageDate: () => '20261213',
        isDragEnabled: () => false,
        isXboxBordersVisible: () => true,
        isTextBordersVisible: () => true,
        nextWidgetId: () => 'w1',
        nextInputId: () => 'i1',
        createNewPage: () => pageWrapper,
        addBackgroundImage: (_, url) => {
            fakeImg.src = url;
            return imgWrapper;
        },
        createPageControlDiv: () => ctrlWrapper,
        createBasicDraggableDiv: () => ctrlWrapper,
        createInputOverrideDiv: () => makeEl('div'),
        cloneSignaturePad: () => ctrlWrapper,
        makeDraggable() {},
        makeResizable() {},
        setDragEnabled() {},
        setNoborderStyle() {},
        wrap: () => pageWrapper,
        firstPageControl: () => ctrlWrapper,
        pagesControlGroup: () => ctrlWrapper,
        registerSavedImage: (name) => savedImages.push(name),
        alert: (msg) => alerts.push(msg),
    };

    const doc = {
        getElementById: (id) => elements.get(id) || null,
        querySelectorAll: () => [],
        createElement: makeEl,
    };
    class FakeOption {
        constructor(text, value) {
            this.text = text;
            this.value = value;
        }
    }
    class FakeImage {}

    const api = initPdfEditor(host, {
        document: doc,
        Option: FakeOption,
        Image: FakeImage,
        MutationObserver: null,
        cssEscape: (v) => v,
        hex: () => 'a'.repeat(32),
        readPdf: async () => [{ url: 'data:image/png;base64,QUJD', width: 800, height: 1000, fields: [], unread: false }],
    });

    assert.equal(elements.get('pdfTools').hidden, false);
    // Busy host blocks starting an import before opening the modal.
    elements.get('pdfFile').onchange({ target: { files: [{}], value: 'a.pdf' } });
    assert.deepEqual(alerts, ['busy-now']);
    assert.equal(elements.get('pdfReview').open, false);

    // Once idle, importing and applying creates a date-prefixed pending PNG and serializes cleanly.
    busy = false;
    elements.get('pdfFile').onchange({ target: { files: [{}], value: 'a.pdf' } });
    await new Promise((r) => setTimeout(r, 0));
    assert.equal(elements.get('pdfReview').open, true);
    elements.get('pdfApply').onclick();
    assert.equal(elements.get('pdfReview').open, false);

    // Busy host also blocks undo while a save is in flight.
    busy = true;
    elements.get('pdfUndo').onclick();
    assert.deepEqual(alerts, ['busy-now', 'busy-now']);

    const clonedImg = makeEl('img');
    const root = {
        querySelectorAll: () => [fakeImg],
        cloneNode: () => ({
            querySelector: (sel) => (sel === '#img1' ? clonedImg : null),
            querySelectorAll: () => [],
            innerHTML: '<serialized/>',
        }),
        innerHTML: '<raw/>',
    };
    const payload = {};
    assert.equal(api.serialize(root, payload), '<serialized/>');
    assert.deepEqual(payload.names, ['pdf-20261213-' + 'a'.repeat(32) + '.png']);
    assert.equal(payload.pngs, 'QUJD');
    assert.equal(clonedImg.src, '../eform/displayImage?imagefile=pdf-20261213-' + 'a'.repeat(32) + '.png');

    api.saved(payload);
    assert.deepEqual(savedImages, ['pdf-20261213-' + 'a'.repeat(32) + '.png']);
    assert.equal(fakeImg.src, '../eform/displayImage?imagefile=pdf-20261213-' + 'a'.repeat(32) + '.png');
});
