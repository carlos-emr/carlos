// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
// Run the real editor JS and local workers in Chromium with fixture REST responses.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const vm = require('node:vm');
const { chromium } = require('playwright');

const web = path.resolve(__dirname, '../src/main/webapp');
const resources = fs.readFileSync(path.join(web, '../resources/oscarResources_en.properties'), 'utf8');
const labels = Object.fromEntries(
    resources
        .split(/\r?\n/)
        .filter((line) => line && !line.startsWith('#') && line.includes('='))
        .map((line) => {
            const idx = line.indexOf('=');
            return [line.slice(0, idx), line.slice(idx + 1).replace(/\\([:=#!])/g, '$1')];
        })
);
const pageDate = new Date().toISOString().slice(0, 10).replace(/-/g, '');
const escapeHtmlAttr = (value) =>
    String(value)
        .replace(/&/g, '&amp;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;');
const editorSettings = {
    contextPath: '',
    measurementsUrl: '/encounter/oscarMeasurements/SetupDisplayMeasurementTypes',
    dbTagsUrl: '/eform/Eform_dbtags',
    initialFid: 0,
    i18n: {
        alertTitle: labels['eform.visual.editor.dialog.alertTitle'],
        noMessage: labels['eform.visual.editor.dialog.noMessage'],
        buttonOk: labels['eform.visual.editor.button.ok'],
        buttonCancel: labels['eform.visual.editor.button.cancel'],
        buttonClose: labels['eform.visual.editor.button.close'],
        buttonDelete: labels['eform.visual.editor.button.delete'],
        buttonClear: labels['eform.visual.editor.button.clear'],
        buttonAddPage: labels['eform.visual.editor.button.addPage'],
        buttonRemovePage: labels['eform.visual.editor.button.removePage'],
        buttonSubmit: labels['eform.visual.editor.button.submit'],
        buttonPrint: labels['eform.visual.editor.button.print'],
        buttonPrintAndSubmit: labels['eform.visual.editor.button.printAndSubmit'],
        buttonViewSource: labels['eform.visual.editor.button.viewEformSource'],
        buttonDownload: labels['eform.visual.editor.button.downloadAsFile'],
        buttonPrintPreview: labels['eform.visual.editor.button.printPreview'],
        buttonLoadEForm: labels['eform.visual.editor.button.loadSelectedEForm'],
        buttonAttachFunction: labels['eform.visual.editor.button.attachFunction'],
        buttonAllNo: labels['eform.visual.editor.button.allNo'],
        buttonGroupYellowRadios: labels['eform.visual.editor.button.groupYellowRadios'],
        buttonResetYellowRadios: labels['eform.visual.editor.button.resetYellowRadios'],
        buttonGroupNoRadios: labels['eform.visual.editor.button.groupNoRadioButtons'],
        buttonGroupCompleted: labels['eform.visual.editor.button.groupCompletedStartNew'],
        buttonLinkOrangeBoxes: labels['eform.visual.editor.button.linkOrangeBoxes'],
        buttonResetOrangeBoxes: labels['eform.visual.editor.button.resetOrangeBoxes'],
        labelSubject: labels['eform.visual.editor.label.subject'],
        labelSelectEForm: labels['eform.visual.editor.label.selectEForm'],
        labelSelectBgImage: labels['eform.visual.editor.label.selectBackgroundImage'],
        labelWidth: labels['eform.visual.editor.label.width'],
        labelHeight: labels['eform.visual.editor.label.height'],
        labelPageDimensions: labels['eform.visual.editor.label.pageDimensions'],
        labelCustomTitle: labels['eform.visual.editor.label.customTitle'],
        labelLinkTo: labels['eform.visual.editor.label.linkTo'],
        labelTemplateSize: labels['eform.visual.editor.label.templateSize'],
        labelTemplateWidth: labels['eform.visual.editor.label.templateWidth'],
        labelTemplateHeight: labels['eform.visual.editor.label.templateHeight'],
        labelPreCheck: labels['eform.visual.editor.label.preCheck'],
        labelAllNoFunction: labels['eform.visual.editor.label.allNoFunction'],
        labelPreCheckByGender: labels['eform.visual.editor.label.preCheckByGender'],
        labelCheckWhen: labels['eform.visual.editor.label.checkWhen'],
        labelAddFunction: labels['eform.visual.editor.label.addFunction'],
        labelAddSideBar: labels['eform.visual.editor.label.addSideBar'],
        labelShowRulerMarks: labels['eform.visual.editor.label.showRulerMarks'],
        labelEnableSnapGuides: labels['eform.visual.editor.label.enableSnapGuides'],
        labelTextBorders: labels['eform.visual.editor.label.textBorders'],
        labelXboxBorders: labels['eform.visual.editor.label.xboxBorders'],
        labelEformName: labels['eform.visual.editor.label.eformName'],
        labelIncludeFaxControls: labels['eform.visual.editor.label.includeFaxControls'],
        labelDefaultFaxNo: labels['eform.visual.editor.label.defaultFaxNo'],
        labelIncludeSetTickler: labels['eform.visual.editor.label.includeSetTickler'],
        labelStandAloneTesting: labels['eform.visual.editor.label.standAloneTesting'],
        labelTriggeringEvent: labels['eform.visual.editor.label.triggeringEventName'],
        labelFunctionParams: labels['eform.visual.editor.label.functionParameters'],
        headingLoadEForm: labels['eform.visual.editor.heading.loadExistingEForm'],
        headingPageSetup: labels['eform.visual.editor.heading.pageSetup'],
        headingFormBuilding: labels['eform.visual.editor.heading.formBuilding'],
        headingFormStylization: labels['eform.visual.editor.heading.formStylization'],
        headingFinalize: labels['eform.visual.editor.heading.finalize'],
        tabCheckbox: labels['eform.visual.editor.tab.checkbox'],
        tabTextBox: labels['eform.visual.editor.tab.textBox'],
        tabLabel: labels['eform.visual.editor.tab.label'],
        tabShapes: labels['eform.visual.editor.tab.shapes'],
        tabImages: labels['eform.visual.editor.tab.images'],
        tabSignature: labels['eform.visual.editor.tab.signature'],
        optPortrait: labels['eform.visual.editor.option.portrait'],
        optLandscape: labels['eform.visual.editor.option.landscape'],
        optCustom: labels['eform.visual.editor.option.custom'],
        optAlwaysVisible: labels['eform.visual.editor.option.alwaysVisible'],
        optInvisibleOnPrint: labels['eform.visual.editor.option.invisibleOnPrint'],
        optAlwaysInvisible: labels['eform.visual.editor.option.alwaysInvisible'],
        tooltipDragActivate: labels['eform.visual.editor.tooltip.dragActivate'],
        tooltipXBoxActivate: labels['eform.visual.editor.tooltip.xBoxActivate'],
        tooltipRadioBoxActivate: labels['eform.visual.editor.tooltip.radioBoxActivate'],
        tooltipButtonFrameActivate: labels['eform.visual.editor.tooltip.buttonFrameActivate'],
        tooltipNotInUse: labels['eform.visual.editor.tooltip.notInUse'],
        dialogAttachNewFunction: labels['eform.visual.editor.dialog.attachNewFunction'],
        dialogFunctionParticularsPrefix: labels['eform.visual.editor.dialog.functionParticularsPrefix'],
        dialogFunctionParticularsSuffix: labels['eform.visual.editor.dialog.functionParticularsSuffix'],
        dialogConfirmPageRemoval: labels['eform.visual.editor.dialog.confirmPageRemoval'],
        dialogConfirmPageRemovalMsg: labels['eform.visual.editor.dialog.confirmPageRemovalMessage'],
        dialogSaveAsNewEform: labels['eform.visual.editor.dialog.saveAsNewEform'],
        dialogUpdateEform: labels['eform.visual.editor.dialog.updateEform'],
        alertSaveSuccessful: labels['eform.visual.editor.alert.saveSuccessful'],
        alertSaveFailure: labels['eform.visual.editor.alert.saveFailure'],
        alertLoadFailure: labels['eform.visual.editor.alert.loadFailure'],
        alertConvertedForm: labels['eform.visual.editor.alert.convertedForm'],
        alertLoadPending: labels['eform.visual.editor.alert.loadPending'],
        alertOnlyOneMasterBox: labels['eform.visual.editor.alert.onlyOneMasterBox'],
        alertSelectMasterCheckbox: labels['eform.visual.editor.alert.selectMasterCheckbox'],
        alertWouldSubmitEform: labels['eform.visual.editor.alert.wouldSubmitEform'],
        alertActLikeCheckbox: labels['eform.visual.editor.alert.actLikeCheckbox'],
        alertBrowserNotSupported: labels['eform.visual.editor.alert.browserNotSupported'],
        confirmRadioboxGrouping: labels['eform.visual.editor.confirm.completedRadioboxGrouping'],
        confirmUnsavedChanges: labels['eform.visual.editor.confirm.unsavedChanges'],
        helpAltResize: labels['eform.visual.editor.help.altDraggableResize'],
        helpShiftAspectRatio: labels['eform.visual.editor.help.shiftAspectRatio'],
        helpCtrlCVCopy: labels['eform.visual.editor.help.ctrlCVCopy'],
        noteCustomScripts: labels['eform.visual.editor.note.customScriptsNotPreserved'],
        textTextBox: labels['eform.visual.editor.text.textBox'],
        textCheckbox: labels['eform.visual.editor.text.checkbox'],
        textTrash: labels['eform.visual.editor.text.trash'],
        textAddWetSignature: labels['eform.visual.editor.text.addWetSignature'],
        textControls: labels['eform.visual.editor.text.controls'],
        textGuideOptions: labels['eform.visual.editor.text.guideOptions'],
    },
};
const rawEditor = fs
    .readFileSync(path.join(web, 'WEB-INF/jsp/eform/visualEformEditor.jsp'), 'utf8')
    .replace(/<%--[\s\S]*?--%>/g, '')
    .replace(/<%@[\s\S]*?%>/g, '')
    .replace(/<fmt:setBundle[^>]*\/>/g, '')
    .replace(/<carlos:scriptPolicy\s*\/>/g, '')
    .replace(/<carlos:stylesheet\s+([^>]*?)\/>/g, (_, attrs) => `<link rel="stylesheet" ${attrs}>`)
    .replace(/<carlos:script\s+([^>]*?)\/>/g, (_, attrs) =>
        `<script ${attrs.replace(/\bdefer="defer"/g, 'defer')}></script>`
    )
    .replace(/<c:if test="\$\{page\.pdfImportEnabled\}">([\s\S]*?)<\/c:if>/g, '$1')
    .replace(/\$\{pageContext\.response\.locale\.language\}/g, 'en')
    .replace(/\$\{pageContext\.request\.contextPath\}/g, '')
    .replace(/\$\{carlos:forJsonAttribute\(page\.settings\)\}/g, () =>
        escapeHtmlAttr(JSON.stringify(editorSettings))
    )
    .replace(/\$\{carlos:forHtmlAttribute\(page\.pdfPageDate\)\}/g, pageDate)
    .replace(/<fmt:message key="([^"]+)"\/>/g, (_, key) => labels[key] || key);
assert.doesNotMatch(
    rawEditor.replace(/\$\{"\$"\}/g, ''),
    /<%|\$\{|<\/?(?:c|fmt|csrf|carlos):/,
    'Unrendered JSP in visualEformEditor fixture'
);
const editor = rawEditor.replace(/\$\{"\$"\}/g, '$');

const editorScript = fs.readFileSync(path.join(web, 'js/eform/visualEformEditor.js'), 'utf8');
function sliceEditorJs(startMarker, endMarker) {
    const start = editorScript.indexOf(startMarker);
    const end = editorScript.indexOf(endMarker, start);
    assert.ok(start >= 0 && end > start, `could not find ${startMarker}`);
    return editorScript.slice(start, end);
}
const editorHelpers = vm.createContext({});
vm.runInContext(
    `${sliceEditorJs('        var VISUAL_EDITOR_MARKER_NAME', '\n\n')}\n` +
        `${sliceEditorJs('        function eformFingerprint(text) {', '        /**\n         * Loads a stored template')}`,
    editorHelpers
);

const HEADING_LOAD = labels['eform.visual.editor.heading.loadExistingEForm'];
const HEADING_PAGE_SETUP = labels['eform.visual.editor.heading.pageSetup'];
const HEADING_FORM_BUILDING = labels['eform.visual.editor.heading.formBuilding'];
const HEADING_FINALIZE = labels['eform.visual.editor.heading.finalize'];

async function openSection(page, heading) {
    const header = page.locator('#control_menu_1 h3', { hasText: heading });
    if ((await header.getAttribute('aria-expanded')) !== 'true') {
        await header.click();
    }
}

async function dismissAlert(page) {
    const okButton = page.locator('.ui-dialog:visible .ui-dialog-buttonset button').first();
    if (await okButton.count()) {
        await okButton.click();
    }
}

async function setEformName(page, name) {
    await openSection(page, HEADING_FINALIZE);
    const input = page.locator('#eformNameInput');
    await input.fill(name);
    await input.dispatchEvent('change');
}

async function startSave(page, includeFax = false) {
    await openSection(page, HEADING_FINALIZE);
    const fax = page.locator('#toggleFaxControls');
    if ((await fax.isChecked()) !== includeFax) {
        await fax.setChecked(includeFax);
    }
    await page.click('#saveToOscarButton');
}

async function waitForSaveDone(page) {
    await page.waitForSelector('#saveToOscarButton:enabled');
    await dismissAlert(page);
}

async function saveForm(page, includeFax = false) {
    await startSave(page, includeFax);
    await waitForSaveDone(page);
}

async function loadFixtureForm(page, id, optionLabel) {
    await openSection(page, HEADING_LOAD);
    await page.waitForSelector('#eFormSelect-button');
    await page.click('#eFormSelect-button');
    await page.locator('#eFormSelect-menu .ui-menu-item-wrapper', { hasText: optionLabel }).click();
    const responsePromise = page.waitForResponse(
        (response) => new URL(response.url()).pathname === `/ws/rs/eform/${id}`
    );
    await page.locator('#control_menu_1-load button', { hasText: labels['eform.visual.editor.button.loadSelectedEForm'] }).click();
    await responsePromise;
    await page.evaluate(() => new Promise((resolve) => setTimeout(resolve, 0)));
}

function fixture(jpeg) {
    const stream = (s, dict = '') =>
        '<< ' + dict + ' /Length ' + s.length + ' >>\nstream\n' + s + '\nendstream';
    const objects = [
        '<< /Type /Catalog /Pages 2 0 R /AcroForm << /Fields [5 0 R 6 0 R 13 0 R] >> >>',
        '<< /Type /Pages /Count 3 /Kids [3 0 R 7 0 R 10 0 R] >>',
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Annots [5 0 R 6 0 R 13 0 R] /Contents 4 0 R >>',
        stream('120 700 200 20 re S 90 660 12 12 re S 140 400 m 410 400 l S'),
        '<< /Type /Annot /Subtype /Widget /T (Patient Name) /Rect [120 700 320 720] /FT /Tx /V (Discard) /AP << /N 14 0 R >> /F 4 >>',
        '<< /Type /Annot /Subtype /Widget /T (Consent) /Rect [90 660 102 672] /FT /Btn /F 4 >>',
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 800 600] /Resources << /Font << /F1 8 0 R >> >> /Contents 9 0 R >>',
        '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
        stream('BT /F1 12 Tf 40 500 Td (Patient Name) Tj ET 120 500 m 420 500 l S'),
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Resources << /Font << /F1 8 0 R >> /XObject << /Scan 11 0 R >> >> /Contents 12 0 R >>',
        stream(
            jpeg,
            '/Type /XObject /Subtype /Image /Filter /DCTDecode /ColorSpace /DeviceRGB /Width 1200 /Height 1600 /BitsPerComponent 8'
        ),
        stream('q 600 0 0 800 0 0 cm /Scan Do Q BT /F1 12 Tf 10 760 Td (Heading) Tj ET'),
        '<< /Type /Annot /Subtype /Widget /T (Answer) /Rect [110 560 260 580] /FT /Ch /Ff 131072 /Opt [(One) (Two)] /F 4 >>',
        stream('0 g 0 0 200 20 re f', '/Type /XObject /Subtype /Form /BBox [0 0 200 20]'),
    ];
    return pdf(objects);
}

function pdf(objects) {
    let text = '%PDF-1.7\n',
        refs = '0000000000 65535 f \n';
    objects.forEach((obj, i) => {
        refs += String(text.length).padStart(10, '0') + ' 00000 n \n';
        text += i + 1 + ' 0 obj\n' + obj + '\nendobj\n';
    });
    const count = objects.length + 1;
    return Buffer.from(
        text +
            'xref\n0 ' +
            count +
            '\n' +
            refs +
            'trailer\n<< /Size ' +
            count +
            ' /Root 1 0 R >>\nstartxref\n' +
            text.length +
            '\n%%EOF\n',
        'latin1'
    );
}

async function reopenSavedForm(page) {
    await page.waitForSelector('#saveToOscarButton:enabled');
    await dismissAlert(page);
    await loadFixtureForm(page, 42, 'Renamed in library');
    await page.waitForFunction(() => document.getElementById('eformNameInput')?.value === 'Renamed in library');
    assert.equal(await page.inputValue('#eformNameInput'), 'Renamed in library');
    await dismissAlert(page);
}

async function checkReviewCases(page) {
    const upload = (objects) =>
        page.setInputFiles('#pdfFile', {
            name: 'test.pdf',
            mimeType: 'application/pdf',
            buffer: pdf(objects),
        });
    const catalog = '<< /Type /Catalog /Pages 2 0 R /AcroForm 4 0 R >>';
    const pages = '<< /Type /Pages /Count 1 /Kids [3 0 R] >>';
    const sheet = '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800]';
    await upload([
        catalog,
        pages,
        sheet + ' >>',
        '<< /Fields [] /XFA 5 0 R >>',
        '<< /Length 6 >>\nstream\n<xfa/>\nendstream',
    ]);
    await page.waitForFunction(() => document.querySelector('#pdfStatus').textContent.includes('XFA'));
    assert.equal(await page.isDisabled('#pdfApply'), true);
    await page.click('#pdfCancel');
    const untaggedLabels = [
        'Partner DOB',
        'Mother Date of Birth',
        'Spouse PHN',
        "Wife's DOB",
        "Child's PHN",
        'Child2 DOB',
        'EmergencyContact1 DOB',
        'Aunt PHN',
        'Patient health card expiry date',
        'Dependent PHN',
        'DOB of dependant',
        'Policyholder DOB',
        'Personal Health Number of Spouse',
        'Personal Health Number of Child',
        'Patient Health Card Expiration Date',
        'Date of Birth DDMMYYYY',
    ];
    const labels = [
        ...untaggedLabels,
        'Patient Health Card',
        'Patient DOB year',
        'Patient DOB month',
        'Patient DOB day',
        'Date of Birth YYYY',
        'DOB MM',
        'Date of Birth DD',
        'Patient DOB M/D/YYYY',
        'Patient Date of Birth MM/DD/YYYY',
        'Patient Date of Birth YYYY/MM/DD',
        'Patient Date of Birth DD/MM/YYYY',
        'Patient Date of Birth DD/MM/YYYY',
    ];
    const fields = [
        ...labels.map((label, i) => ['Text' + i, label]),
        ['Child1DOB', 'Date of Birth'],
        ['Dependent2PHN', 'Health Number'],
        ['HealthCardExpiryDate', 'Health Card'],
        ['DOBYear', 'Date of Birth'],
        ['DOBMonth', 'Date of Birth'],
        ['DOBDay', 'Date of Birth'],
        ['Text98', 'Date of Birth'],
        ['Text99', 'Date of Birth'],
    ];
    const refs = fields.map((_, i) => i + 11 + ' 0 R').join(' ');
    await upload([
        catalog,
        pages,
        sheet + ' /Annots [6 0 R 7 0 R 9 0 R 10 0 R ' + refs + '] >>',
        '<< /Fields [5 0 R 8 0 R ' + refs + '] >>',
        '<< /T (Partner) /Kids [6 0 R 7 0 R] >>',
        '<< /Type /Annot /Subtype /Widget /Parent 5 0 R /T (DOB) /Rect [100 750 200 770] /FT /Tx /F 4 >>',
        '<< /Type /Annot /Subtype /Widget /Parent 5 0 R /T (PHN) /TU (Health Number) /Rect [250 750 350 770] /FT /Tx /F 4 >>',
        '<< /T (OfficeUseOnly) /Kids [9 0 R 10 0 R] >>',
        '<< /Type /Annot /Subtype /Widget /Parent 8 0 R /T (DOB) /Rect [360 750 460 770] /FT /Tx /F 4 >>',
        '<< /Type /Annot /Subtype /Widget /Parent 8 0 R /T (PHN) /TU (HIN) /Rect [470 750 570 770] /FT /Tx /F 4 >>',
        ...fields.map(
            ([name, label], i) =>
                '<< /Type /Annot /Subtype /Widget /T (' +
                name +
                ') /TU (' +
                label +
                ') /Rect [100 ' +
                (700 - 19 * i) +
                ' 350 ' +
                (718 - 19 * i) +
                '] /FT /Tx /F 4 >>'
        ),
    ]);
    await page.waitForSelector('#pdfResults select');
    const tags = await page.locator('#pdfResults select').evaluateAll((els) => els.map((e) => e.value));
    const untagged = Array(untaggedLabels.length + 4).fill(''); // Partner and OfficeUseOnly children.
    const dobParts = ['dob_year', 'dob_month', 'dob_day'];
    assert.deepEqual(tags, [
        ...untagged, 'hin', ...dobParts, ...dobParts, 'dobc3', 'dobc3', 'dobc2', 'dobc', 'dobc',
        '', '', '', ...dobParts, 'dobc2', 'dobc2',
    ]);
    const names = await page
        .locator('#pdfResults input:not([type=checkbox])')
        .evaluateAll((els) => els.map((e) => e.value));
    assert.equal(new Set(names).size, fields.length + 4);
    assert.ok(names.includes('pdf_office_use_only_dob'));
    assert.ok(names.includes('pdf_office_use_only_hin'));
    assert.ok(names.every((name) => name.length <= 30));
    assert.ok(names.includes('pdf_personal_health_number_of_'));
    assert.ok(names.includes('pdf_personal_health_number_o_2'));
    assert.ok(names[labels.length + 3].endsWith('_2'));
    assert.ok(names.some((n) => n.startsWith('pdf_child1_dob')));
    assert.ok(names.some((n) => n.startsWith('pdf_dependent2_phn')));
    assert.ok(names.some((n) => n.startsWith('pdf_health_card_expiry')));
    // Correct one generic date during import and another via Auto-tag on the canvas.
    const selections = page.locator('#pdfResults select');
    await selections.nth(-2).focus();
    await selections.nth(-2).selectOption('dob_year');
    await selections.last().selectOption('');
    const name = page.locator('#pdfResults input:not([type=checkbox])').first();
    assert.equal(await name.getAttribute('maxlength'), '30');
    await name.evaluate((e) => {
        e.value = 'pdf_' + 'x'.repeat(27);
    });
    await page.click('#pdfApply');
    assert.equal(await page.isVisible('#pdfReview'), true);
    await name.fill(names[0]);
    await page.click('#pdfApply');

    const genericDate = page.locator('#inputForm .TextBox').last();
    async function tagMonth() {
        await page.click('#pdfTag');
        await selections.last().focus();
        await selections.last().selectOption('dob_month');
        await page.click('#pdfApply');
        assert.equal(await genericDate.getAttribute('oscarDB'), 'dob_month');
        assert.equal(await genericDate.evaluate((el) => el.classList.contains('hasDatepicker')), false);
    }
    await tagMonth();
    await page.click('#pdfUndo');
    assert.equal(await genericDate.getAttribute('oscarDB'), null);
    assert.equal(await genericDate.evaluate((el) => el.classList.contains('hasDatepicker')), true);
    await tagMonth();

    async function radio(group) {
        const opts = ['Yes', 'No', 'Other'];
        await upload([
            catalog,
            pages,
            sheet + ' /Annots [6 0 R 7 0 R 8 0 R] >>',
            '<< /Fields [5 0 R] >>',
            '<< /T (' + group + ') /Kids [6 0 R 7 0 R 8 0 R] /FT /Btn /Ff 32768 >>',
            ...opts.map(
                (val, i) =>
                    '<< /Type /Annot /Subtype /Widget /Parent 5 0 R /Rect [100 ' +
                    (700 - 40 * i) +
                    ' 115 ' +
                    (715 - 40 * i) +
                    '] /F 4 /AP << /N << /Off 9 0 R /' +
                    val +
                    ' 9 0 R >> >> >>'
            ),
            '<< /Type /XObject /Subtype /Form /BBox [0 0 15 15] /Length 0 >>\nstream\n\nendstream',
        ]);
        await page.click('#pdfApply');
    }
    await radio('History');
    const radios = page.locator('#inputForm .cradio');
    assert.equal(await radios.count(), 3);
    await radios.first().evaluate((el) => el.closest('.gen-widget').remove());
    await radio('Consent');
    assert.equal(await radios.count(), 5);
    await setEformName(page, 'Radio');
    await saveForm(page, false);
    await reopenSavedForm(page);
    await openSection(page, HEADING_PAGE_SETUP);
    const imported = await page.locator('#inputForm .TextBox').evaluateAll((els) =>
        els.map((el) => [el.getAttribute('oscarDB') || '', el.classList.contains('hasDatepicker')])
    );
    assert.deepEqual(
        imported.map(([tag]) => tag),
        [...tags.slice(0, -2), 'dob_year', 'dob_month']
    );
    for (const [tag, picker] of imported) {
        if (dobParts.includes(tag)) assert.equal(picker, false, tag);
        if (tag === 'dobc') assert.equal(picker, true, tag);
    }
    assert.deepEqual(imported[names.indexOf('pdf_date_of_birth_ddmmyyyy')], ['', false]);
    await page.click('#pdfTag');
    const retry = await page.locator('#pdfResults select').evaluateAll((els) => els.map((e) => e.value));
    assert.deepEqual(retry, tags.filter((tag) => !tag));
    // Full-length names still allow an explicit choice. Accepting the other defaults
    // must not introduce a patient tag when the relationship no longer fits the name.
    const manual = page.locator('#pdfResults select').nth(names.indexOf('pdf_personal_health_number_of_'));
    await manual.focus();
    await manual.selectOption('hin');
    await manual.selectOption('');
    await page.click('#pdfApply');
    const spouse = page.locator('#inputForm [name=pdf_personal_health_number_of_]');
    assert.equal(await spouse.getAttribute('oscarDB'), null);
    // Simulate a template saved by the earlier importer. Re-saving without new PDF pages
    // must fix the serialized control while leaving the live canvas intact for retries.
    const legacy = await page.evaluate(() => {
        const field = document.querySelector('#inputForm [oscarDB="dob_day"]');
        field.classList.add('hasDatepicker');
        const payload = {};
        const markup = window.pdfEditor.serialize(document.getElementById('eform_container'), payload);
        const form = new DOMParser().parseFromString(markup, 'text/html');
        return {
            canvas: field.classList.contains('hasDatepicker'),
            saved: form.getElementById(field.id).classList.contains('hasDatepicker'),
            payload,
        };
    });
    assert.deepEqual(legacy, { canvas: true, saved: false, payload: {} });
    const answers = await radios.evaluateAll((els) => {
        const myupdate = new Function(document.getElementById('radio_script').textContent + '\nreturn myupdate;')();
        myupdate(els[0]);
        myupdate(els[2]);
        return els.map((e) => e.value);
    });
    assert.deepEqual(answers, ['X', '', 'X', '', '']);
}

// Load the generated patient form with synthetic apconfig.xml values and the real calendar.
async function checkSubmittedBirthDates(page, html) {
    const dates = {
        dobc: '23/07/1980', dobc2: '1980/07/23', dobc3: '07/23/1980',
        dob_year: '1980', dob_month: '07', dob_day: '23',
    };
    const body = html
        .replace(
            /oscardb="(dobc[23]?|dob_year|dob_month|dob_day)"/gi,
            (attr, tag) => attr + ' value="' + dates[tag] + '"'
        )
        .replaceAll('${oscar_image_path}', '../eform/displayImage?imagefile=');
    await page.route('**/eform/visualEformEditor', (route) => route.fulfill({ contentType: 'text/html', body }), {
        times: 1,
    });
    await page.reload();
    for (const [tag, value] of Object.entries(dates)) {
        const selector = tag.startsWith('dob_') ? '.TextBox' : '.hasDatepicker.flatpickr-input';
        const fields = await page.locator('#inputForm ' + selector + '[oscardb="' + tag + '"]').all();
        assert.ok(fields.length, tag);
        for (const field of fields) {
            assert.equal(await field.inputValue(), value, tag);
            await field.focus();
            await page.keyboard.press('Tab');
            assert.equal(await field.evaluate((el) => new FormData(el.form).get(el.name)), value, tag);
        }
    }
}

// The default fax number, the tickler option and the database tags belong to the template on the
// canvas. Whatever the editor keeps from the template before it is stored in the next form saved.
async function checkTemplateOptions(page, setFixtureTemplateHtml) {
    await page.reload();
    const setFax = async (fax) => {
        await openSection(page, HEADING_FINALIZE);
        await page.evaluate((fax) => $('#defaultFaxNo').val(fax).trigger('change'), fax);
    };
    const write = async () => {
        await openSection(page, HEADING_FINALIZE);
        const fax = page.locator('#toggleFaxControls');
        if (!(await fax.isChecked())) {
            await fax.setChecked(true);
        }
        const downloadPromise = page.waitForEvent('download');
        await page.click('#downloadSource');
        const download = await downloadPromise;
        return fs.readFileSync(await download.path(), 'utf8');
    };
    const load = async (html) => {
        setFixtureTemplateHtml(html);
        await loadFixtureForm(page, 99, 'Template fixture');
        const dialogText = (await page.locator('.ui-dialog:visible').allTextContents()).join('\n');
        await dismissAlert(page);
        return !dialogText.includes('unable to convert');
    };
    // What a save would store now: the options shown in the editor and those in the generated form.
    const options = async () => {
        const source = await write();
        return page.evaluate((source) => {
            const form = new DOMParser().parseFromString(source, 'text/html');
            return {
                shownFax: $('#defaultFaxNo').val(),
                savedFax: form.querySelector('[name=fax_no]')?.getAttribute('value') ?? '',
                fillsRecipient: form.body.getAttribute('onload').includes('setFaxNo();'),
                shownTickler: $('#setTickler').is(':checked'),
                savedTickler: form.querySelector('[name=tickler_send_to]') !== null,
            };
        }, source);
    };
    const expected = (fax, tickler) => ({
        shownFax: fax,
        savedFax: fax,
        fillsRecipient: fax !== '',
        shownTickler: tickler,
        savedTickler: tickler,
    });

    const plain = await write();
    await setFax('416-555-0100');
    await openSection(page, HEADING_FINALIZE);
    await page.evaluate(() => $('#setTickler').click());
    const referral = await write();
    const oldStyle = (body, script) =>
        '<html><head><title>Old style</title></head><body><form><div id="page1"><img id="BGImage1" src="page.png">' +
        body + '</div></form><script>' + script + '</script></body></html>';
    const oldFax = oldStyle('', 'document.getElementById("otherFaxInput").value="905-555-0133";');

    assert.equal(await load(referral), true);
    assert.deepEqual(await options(), expected('416-555-0100', true));
    // A refused template changes nothing on the page, so the open form keeps its own options.
    assert.equal(await load('<html><head><title>Letter</title></head><body><p>No pages</p></body></html>'), false);
    assert.deepEqual(await options(), expected('416-555-0100', true));
    assert.equal(await load(plain), true);
    assert.deepEqual(await options(), expected('', false), 'nothing may stay behind from the form before');
    assert.equal(await load(oldFax), true);
    assert.deepEqual(await options(), expected('905-555-0133', false));
    assert.equal(await load(plain), true);
    assert.deepEqual(await options(), expected('', false), 'nor from an old-style form');

    // The save reads the weeks and the hidden fields from the submitted form, so the sentence that
    // promises the tickler, its named weeks box and those fields must come and go with the option.
    const promise = async () => {
        const source = await write();
        return page.evaluate((source) => {
            const html = new DOMParser().parseFromString(source, 'text/html');
            const form = html.querySelector('#inputForm');
            return {
                ticked: $('#setTickler').is(':checked'),
                sentences: form.querySelectorAll('#tickle_dialog').length,
                sent: [...new FormData(form).keys()].filter((name) => name.startsWith('tickler')).sort(),
                weeks: new FormData(form).get('tickler_weeks'),
            };
        }, source);
    };
    const kept = {
        ticked: true,
        sentences: 1,
        sent: ['tickler_patient_id', 'tickler_send_to', 'tickler_weeks'],
        weeks: '5',
    };
    const none = { ticked: false, sentences: 0, sent: [], weeks: null };
    const toggle = async () => {
        await openSection(page, HEADING_FINALIZE);
        await page.evaluate(() => $('#setTickler').click());
    };
    await load(plain);
    assert.deepEqual(await promise(), none);
    await toggle();
    assert.deepEqual(await promise(), kept, 'ticked');
    await toggle();
    assert.deepEqual(await promise(), none, 'and unticked');
    // A converted old-style form has the fields but no sentence: the option is on, and the first
    // click turns it off.
    await load(oldStyle('<input type="hidden" name="tickler_send_to" id="tickler_send_to">', ''));
    await toggle();
    assert.equal((await promise()).sentences, 0, 'no promise without the option');
    await toggle();
    assert.deepEqual(await promise(), kept, 'ticked again');

    // The number shown in the editor is the one saved, also when the form already has another.
    await load(referral);
    for (const fax of ['905-555-0199', '(905) 555-0177', '', '416-555-0100']) {
        await setFax(fax);
        assert.deepEqual(await options(), expected(fax, true), 'changed to ' + fax);
        await load(await write());
        assert.deepEqual(await options(), expected(fax, true), 'reopened with ' + fax);
    }

    // The server reads an unquoted tag up to the next space or ">", so a conversion must keep all of it.
    const tags = ['patient_name', 'dobc2', 'm$BP#value', 'm$A1C#dateObserved', 'typh-o_immunization_date'];
    const inputs = tags.map((tag, i) => '<input type="text" name="u' + i + '" oscarDB=' + tag + '>');
    inputs.push('<input type="text" name="slash" oscarDB=dobc2/>', '<input oscarDB=\'m$WT#value\' type="text">');
    await load(oldStyle(inputs.join(''), ''));
    assert.deepEqual(
        await page.locator('#inputForm .gen_input').evaluateAll((els) => els.map((el) => el.getAttribute('oscarDB'))),
        [...tags, 'dobc2', 'm$WT#value']
    );
}

async function checkStalledOcr(page) {
    await page.clock.install();
    await page.reload();
    const drawing = '100 600 m 350 600 l S';
    const buffer = pdf([
        '<< /Type /Catalog /Pages 2 0 R >>',
        '<< /Type /Pages /Count 1 /Kids [3 0 R] >>',
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Contents 4 0 R >>',
        '<< /Length ' + drawing.length + ' >>\nstream\n' + drawing + '\nendstream',
    ]);
    async function interrupt(pending, timeout, expectedWorkers) {
        await page.setInputFiles('#pdfFile', { name: 'scan.pdf', mimeType: 'application/pdf', buffer });
        await pending;
        const workers = page.workers().filter((w) => /\/(ocr|worker\.min)\.js$/.test(w.url()));
        assert.equal(workers.length, expectedWorkers);
        await Promise.all([
            ...workers.map((worker) => worker.waitForEvent('close')),
            timeout ? page.clock.fastForward(60_001) : page.click('#pdfCancel'),
        ]);
        if (timeout) {
            await page.waitForSelector('#pdfApply:enabled');
            assert.ok((await page.innerText('#pdfStatus')).includes(labels['eform.visual.pdf.unread']));
            await page.click('#pdfCancel');
        }
        assert.equal(await page.isVisible('#pdfReview'), false);
    }

    // Stall the real language download before createWorker() returns a handle.
    const language = '**/vendor/eng.traineddata.gz';
    await page.route(language, () => {});
    for (const timeout of [false, true]) await interrupt(page.waitForRequest(language), timeout, 2);
    await page.unroute(language);

    await page.route('**/vendor/tesseract.min.js', (route) =>
        route.fulfill({
            contentType: 'text/javascript',
            body: `export default { createWorker: async () => ({
                setParameters() {},
                recognize() { console.log('Recognizing'); return new Promise(() => {}); },
                terminate() {}
            }) };`,
        })
    );
    for (const timeout of [false, true]) {
        const started = page.waitForEvent('console', (message) => message.text() === 'Recognizing');
        await interrupt(started, timeout, 1);
    }
}

async function run() {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH });
    // Chromium can load a nested worker script outside Playwright's request interception.
    const server = http.createServer((request, response) => {
        if (request.url !== '/library/eforms/pdf/vendor/worker.min.js') return response.writeHead(404).end();
        response.writeHead(200, { 'Content-Type': 'text/javascript' });
        fs.createReadStream(path.join(web, request.url)).pipe(response);
    });
    try {
        await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
        const host = '127.0.0.1:' + server.address().port;
        const page = await browser.newPage({ viewport: { width: 1440, height: 1000 } });
        const errors = [],
            external = [];
        let saved;
        let fixtureTemplateHtml = '';
        let probeBaseName = null;
        const creates = [];
        let holdSecondCreate = null;
        let secondCreateArrived = null;
        const updates = [];
        page.on('console', (m) => {
            if (['error', 'warning'].includes(m.type())) console.log(m.text().slice(0, 500));
        });
        page.on('pageerror', (err) => {
            errors.push(err.message);
            console.error(err);
        });
        await page.route('**/*', async (route) => {
            const req = route.request(),
                url = new URL(req.url()),
                p = url.pathname;
            if (url.host !== host) {
                external.push(url.hostname);
                return route.abort();
            }
            if (p === '/eform/visualEformEditor')
                return route.fulfill({ contentType: 'text/html', body: editor });
            if (p.startsWith('/ws/rs/')) {
                if (req.method() === 'GET' && p === '/ws/rs/eform/42') {
                    const body = { id: 42, formName: 'Renamed in library', formHtml: saved.formHtml };
                    return route.fulfill({ json: { status: 'SUCCESS', body } });
                }
                if (req.method() === 'GET' && p === '/ws/rs/eform/99') {
                    const body = { id: 99, formName: '', formHtml: fixtureTemplateHtml };
                    return route.fulfill({ json: { status: 'SUCCESS', body } });
                }
                if (req.method() === 'GET' && p === '/ws/rs/eforms/') {
                    const body = [
                        { id: 42, formName: 'Renamed in library' },
                        { id: 99, formName: 'Template fixture' },
                    ];
                    return route.fulfill({ json: { status: 'SUCCESS', body } });
                }
                if (req.method() === 'POST') {
                    assert.equal(p, '/ws/rs/eform/pdf-pages');
                    const payload = req.postDataJSON();
                    creates.push(payload);
                    if (creates.length === 1) {
                        return route.fulfill({ json: { status: 'ERROR', error: { message: 'Retry create' } } });
                    }
                    if (creates.length === 2 && holdSecondCreate) {
                        if (secondCreateArrived) secondCreateArrived();
                        await holdSecondCreate;
                    }
                    saved = payload;
                }
                if (req.method() === 'PUT') {
                    const payload = req.postDataJSON();
                    if (probeBaseName === 'pending') {
                        probeBaseName = payload.baseFormName;
                        return route.fulfill({ json: { status: 'ERROR', error: { message: 'Probe' } } });
                    }
                    updates.push({ path: p, ...payload });
                    if (updates.length === 1)
                        return route.fulfill({ json: { status: 'ERROR', error: { message: 'Retry' } } });
                }
                const body = p.endsWith('databaseTags')
                    ? ['patient_name', 'hin', 'dobc', 'dobc2', 'dobc3', 'dob_year', 'dob_month', 'dob_day']
                    : p.endsWith('json') || p.endsWith('pdf-pages')
                      ? { id: 42 }
                      : [];
                return route.fulfill({ json: { status: 'SUCCESS', body } });
            }
            if (p === '/eform/displayImage' && saved?.pdfPages?.names) {
                const idx = saved.pdfPages.names.indexOf(url.searchParams.get('imagefile'));
                if (idx >= 0) {
                    return route.fulfill({
                        contentType: 'image/png',
                        body: Buffer.from(saved.pdfPages.pngs.split(',')[idx], 'base64'),
                    });
                }
            }
            const file = path.resolve(web, '.' + p);
            if (file.startsWith(web + path.sep) && fs.existsSync(file) && fs.statSync(file).isFile())
                return route.fulfill({ path: file });
            return route.fulfill({ body: '' });
        });
        // nosemgrep: javascript.playwright.security.audit.playwright-goto-injection.playwright-goto-injection -- loopback-only ephemeral fixture server on 127.0.0.1
        await page.goto('http://' + host + '/eform/visualEformEditor');
        const data = await page.evaluate(() => {
            const c = document.createElement('canvas');
            c.width = 1200;
            c.height = 1600;
            const ctx = c.getContext('2d');
            ctx.fillStyle = 'white';
            ctx.fillRect(0, 0, c.width, c.height);
            ctx.fillStyle = 'black';
            ctx.font = '32px sans-serif';
            ctx.fillText('Patient Name', 50, 180);
            ctx.fillRect(280, 182, 500, 2);
            return c.toDataURL('image/jpeg').split(',')[1];
        });
        const file = {
            name: 'blank.pdf',
            mimeType: 'application/pdf',
            buffer: fixture(Buffer.from(data, 'base64').toString('latin1')),
        };
        // Simulate a host without any of pdf.js's local substitutes for non-embedded Helvetica.
        await page.evaluate(() => {
            const NativeFontFace = window.FontFace;
            window.FontFace = class extends NativeFontFace {
                constructor(family, source, descriptors) {
                    const fallback =
                        typeof source === 'string' && source.includes('/standard_fonts/LiberationSans-Regular.ttf');
                    super(family, fallback ? source.replace(/local\([^)]+\),\s*/g, '') : source, descriptors);
                    if (fallback) {
                        window.helveticaFallback = this;
                        window.FontFace = NativeFontFace;
                    }
                }
            };
        });
        await page.setInputFiles('#pdfFile', file);
        await page.waitForFunction(
            () =>
                !document.querySelector('#pdfApply').disabled ||
                /Cannot|Limit/.test(document.querySelector('#pdfStatus').textContent)
        );
        const details = await page
            .locator('#pdfResults section')
            .evaluateAll((els) =>
                els.map((e) =>
                    Array.from(e.querySelectorAll('select'), (s) => [
                        s.parentNode.querySelector('label').textContent,
                        s.value,
                    ])
                )
            );
        console.log(await page.innerText('#pdfStatus'), details);
        assert.equal(details.length, 3);
        assert.equal(details[0].length, 4, 'include the extra line without duplicating embedded fields');
        const pixel = await page
            .locator('#pdfResults img')
            .first()
            .evaluate((img) => {
                const ctx = document.createElement('canvas').getContext('2d');
                ctx.drawImage(img, 450, 200, 1, 1, 0, 0, 1, 1);
                return ctx.getImageData(0, 0, 1, 1).data[0];
            });
        assert.equal(pixel, 255, 'the filled widget appearance must be absent');
        assert.equal(await page.evaluate(() => window.helveticaFallback?.status), 'loaded');
        // On page two, "Patient Name" begins at (40, 500) in PDF points, before the line at x=120.
        const labelWidth = await page.locator('#pdfResults img').nth(1).evaluate(async (img) => {
            await img.decode();
            const scale = img.naturalWidth / 800;
            const ctx = document.createElement('canvas').getContext('2d');
            ctx.drawImage(img, -40 * scale, -(600 - 500 - 12) * scale);
            const { data, width } = ctx.getImageData(0, 0, 80 * scale, 14 * scale);
            let left = width,
                right = -1;
            for (let i = 0; i < data.length; i += 4) {
                if (data[i] >= 128) continue;
                const x = (i / 4) % width;
                left = Math.min(left, x);
                right = Math.max(right, x);
            }
            return (right - left + 1) / scale;
        });
        // The original label spans 71 points. Allow for rasterization differences across platforms.
        assert.ok(Math.abs(labelWidth - 71) < 2, 'Helvetica label width in PDF points: ' + labelWidth);
        for (const fields of details) assert.ok(fields.some(([, tag]) => tag === 'patient_name'));
        if (process.env.PDF_SCREENSHOT) await page.screenshot({ path: process.env.PDF_SCREENSHOT });
        await page.click('#pdfApply');
        assert.equal(await page.locator('#inputForm .page_container').count(), 3);
        assert.equal(await page.locator('#inputForm .xBox').count(), 1);
        assert.equal(await page.locator('#inputForm [oscarDB=patient_name]').count(), 3);
        const pos = await page
            .locator('#inputForm .page_container')
            .first()
            .locator('.gen-widget')
            .first()
            .evaluate((el) => [el.offsetLeft, el.offsetTop, el.offsetWidth, el.offsetHeight]);
        assert.deepEqual(pos, [150, 100, 250, 25]);
        await page.click('#pdfDetect');
        await page.waitForFunction(() =>
            document.querySelector('#pdfStatus').textContent.includes('No eligible')
        );
        await page.click('#pdfCancel');
        await page.click('#pdfUndo');
        assert.equal(await page.locator('#inputForm .gen-widget').count(), 0);
        assert.equal(await page.locator('#inputForm .page_container').count(), 1);
        assert.equal(await page.locator('#inputForm img.gen-layer1').count(), 0);
        await page.selectOption('#pdfMode', 'background');
        await page.setInputFiles('#pdfFile', file);
        await page.click('#pdfApply');
        assert.equal(await page.locator('#inputForm .page_container').count(), 3);
        await page.click('#pdfUndo');
        assert.equal(await page.locator('#inputForm .page_container').count(), 1);
        await page.reload();
        await page.setInputFiles('#pdfFile', file);
        await page.click('#pdfApply');
        // Re-scan one partially edited page without touching its other controls.
        await page.locator('#inputForm [name=pdf_text]').evaluate((el) => el.closest('.gen-widget').remove());
        await page.selectOption('#pdfScope', '1');
        await page.click('#pdfDetect');
        await page.click('#pdfApply');
        assert.equal(await page.locator('#inputForm .gen-widget').count(), 6);
        const first = page.locator('#inputForm [name=pdf_patient_name]');
        await first.evaluate((el) => el.removeAttribute('oscarDB'));
        await page.click('#pdfTag');
        await page.click('#pdfApply');
        assert.equal(await first.getAttribute('oscarDB'), 'patient_name');
        await page.click('#pdfUndo');
        assert.equal(await first.getAttribute('oscarDB'), null);
        await page.click('#pdfTag');
        await page.click('#pdfApply');
        await page.selectOption('#inputForm .pdf-choice', 'Two');
        // First POST fails to verify create retry preserves identical date-prefixed names and bytes.
        await setEformName(page, 'Synthetic');
        await page.evaluate(() => {
            const token = document.createElement('input');
            token.type = 'hidden';
            token.name = 'CSRF-TOKEN';
            token.value = 'synthetic-editor-token';
            document.getElementById('inputForm').appendChild(token);
        });
        await saveForm(page, false);
        assert.equal(creates.length, 1);
        assert.equal(await page.locator('#inputForm img[src^="data:"]').count(), 3);

        // Hold the retried POST to verify async save disables double-submit and snapshots savedName.
        let releaseCreate;
        holdSecondCreate = new Promise((resolve) => {
            releaseCreate = resolve;
        });
        const arrived = new Promise((resolve) => {
            secondCreateArrived = resolve;
        });
        await startSave(page, false);
        await arrived;
        assert.equal(await page.locator('#saveToOscarButton').isDisabled(), true);
        await page.evaluate(() => {
            document.getElementById('saveToOscarButton').click(); // ignored while disabled/in flight
            const input = document.getElementById('eformNameInput');
            input.value = 'Mutated mid-save';
            input.dispatchEvent(new Event('change', { bubbles: true }));
        });
        assert.equal(creates.length, 2);
        releaseCreate();
        await waitForSaveDone(page);
        assert.equal(await page.locator('#saveToOscarButton').isDisabled(), false);
        probeBaseName = 'pending';
        await saveForm(page, false);
        assert.equal(probeBaseName, 'Synthetic');
        for (const attempt of creates) {
            assert.doesNotMatch(attempt.formHtml, /CSRF-TOKEN|synthetic-editor-token/i);
        }
        assert.equal(await page.locator('#inputForm input[name="CSRF-TOKEN"]').inputValue(), 'synthetic-editor-token');
        assert.deepEqual(creates[0].pdfPages.names, creates[1].pdfPages.names);
        assert.equal(creates[0].pdfPages.pngs, creates[1].pdfPages.pngs);
        assert.deepEqual(Object.keys(saved.pdfPages).sort(), ['names', 'pngs']);
        assert.equal(saved.pdfPages.names.length, 3);
        for (const pageName of saved.pdfPages.names) {
            assert.match(pageName, new RegExp('^pdf-' + pageDate + '-[0-9a-f]{32}\\.png$'));
        }
        assert.equal(saved.pdfPages.pngs.split(',').length, 3);
        assert.doesNotMatch(saved.formHtml, /data:image\/png;base64,|pdfEditor|tesseract/);
        assert.equal(editorHelpers.isVisualEditorAuthored(saved.formHtml), true);
        await reopenSavedForm(page);
        assert.equal(await page.locator('#inputForm [oscarDB=patient_name]').count(), 3);
        assert.equal(await page.inputValue('#inputForm .pdf-choice'), 'Two');
        await openSection(page, HEADING_FORM_BUILDING);
        const select = page.locator('#inputForm .pdf-choice');
        const bounds = await select.boundingBox();
        const x = bounds.x + bounds.width / 2,
            y = bounds.y + bounds.height / 2;
        await page.mouse.move(x, y);
        await page.mouse.down();
        await page.mouse.move(x + 48, y + 48, { steps: 10 });
        await page.mouse.up();
        assert.ok((await select.boundingBox()).x > bounds.x + 20);
        await openSection(page, HEADING_PAGE_SETUP);
        await page.setInputFiles('#pdfFile', file);
        await page.click('#pdfCancel');
        assert.equal(await page.locator('#inputForm .page_container').count(), 3);
        await page.selectOption('#pdfMode', 'background');
        await page.setInputFiles('#pdfFile', file);
        await page.click('#pdfApply');
        await setEformName(page, 'Edited name');
        await page.evaluate(() => {
            // A reopened form may receive a fresh session token before a PDF update.
            const token = document.createElement('input');
            token.type = 'hidden';
            token.name = 'csrf-token';
            token.value = 'synthetic-update-token';
            document.getElementById('inputForm').appendChild(token);
        });
        await saveForm(page, false);
        assert.equal(await page.locator('#inputForm img[src^="data:"]').count(), 3);
        await saveForm(page, false);
        assert.equal(await page.locator('#inputForm img[src^="data:"]').count(), 0);
        assert.equal(updates[0].path, '/ws/rs/eform/42/pdf-pages');
        assert.equal(updates[0].formName, 'Edited name');
        assert.equal(updates[0].baseFormName, 'Renamed in library');
        assert.equal(updates[1].baseFormName, updates[0].baseFormName);
        assert.equal(
            updates[0].baseFingerprint,
            editorHelpers.eformFingerprint(saved.formHtml)
        );
        assert.deepEqual(updates[0].pdfPages.names, updates[1].pdfPages.names);
        assert.equal(updates[0].pdfPages.pngs, updates[1].pdfPages.pngs);
        await saveForm(page, false);
        assert.equal(updates[2].path, '/ws/rs/eform/42/json');
        assert.equal(updates[2].pdfPages, undefined);
        for (const attempt of updates) {
            assert.doesNotMatch(attempt.formHtml, /CSRF-TOKEN|synthetic-update-token/i);
        }
        assert.equal(await page.inputValue('#inputForm input[name="csrf-token"]'), 'synthetic-update-token');
        assert.equal(updates[2].baseFormName, 'Edited name');
        assert.equal(
            updates[2].baseFingerprint,
            editorHelpers.eformFingerprint(updates[1].formHtml)
        );
        await page.reload();
        await checkReviewCases(page);
        await checkSubmittedBirthDates(page, saved.formHtml);
        await checkTemplateOptions(page, (html) => {
            fixtureTemplateHtml = html;
        });
        await checkStalledOcr(page);
        assert.deepEqual(errors, []);
        assert.deepEqual(external, []);
        console.log('Import, detection, OCR, undo, serialization and reopen passed.');
    } finally {
        await browser.close();
        server.close();
    }
}
run().catch((error) => {
    console.error(error);
    process.exitCode = 1;
});
