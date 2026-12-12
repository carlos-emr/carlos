// SPDX-License-Identifier: GPL-2.0-or-later
// Run the real editor JS and local workers in Chromium with fixture REST responses.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright');

const web = path.resolve(__dirname, '../src/main/webapp');
const resources = fs.readFileSync(path.join(web, '../resources/oscarResources_en.properties'), 'utf8');
const labels = Object.fromEntries(
    resources.split('\n').map((line) => [line.split('=')[0], line.slice(line.indexOf('=') + 1)])
);
const editor = fs
    .readFileSync(path.join(web, 'WEB-INF/jsp/eform/visualEformEditor.jsp'), 'utf8')
    .replace(/<%= visualEditorInitialFid %>/g, '0')
    .replace(/<%[^]*?%>/g, '')
    .replace(/\$\{carlos:forJavaScript\(\w+\)\}/g, 'fixture')
    .replace(/\$\{carlos:forUri\(pageContext.request.contextPath\)\}/g, '')
    .replace(/\$\{pageContext.request.contextPath\}/g, '')
    .replace(/\$\{"\$"\}/g, '$')
    .replace(/<c:set [^]*?<\/c:set>/g, '')
    .replace(/<fmt:message key="([^"]+)"\/>/g, (_, key) => labels[key] || key);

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

async function run() {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH });
    try {
        const page = await browser.newPage({ viewport: { width: 1440, height: 1000 } });
        const errors = [],
            external = [];
        let saved;
        const updates = [];
        page.on('console', (m) => {
            if (['error', 'warning'].includes(m.type())) console.log(m.text().slice(0, 500));
        });
        page.on('pageerror', (err) => {
            errors.push(err.message);
            console.error(err);
        });
        await page.route('**/*', (route) => {
            const req = route.request(),
                url = new URL(req.url()),
                p = url.pathname;
            if (url.hostname !== 'editor.test') {
                external.push(url.hostname);
                return route.abort();
            }
            if (p === '/eform/visualEformEditor')
                return route.fulfill({ contentType: 'text/html', body: editor });
            if (p.startsWith('/ws/rs/')) {
                if (req.method() === 'POST') {
                    assert.ok(p.endsWith('/pdf-pages'));
                    saved = req.postDataJSON();
                }
                if (req.method() === 'PUT') {
                    updates.push({ path: p, ...req.postDataJSON() });
                    if (updates.length === 1)
                        return route.fulfill({ json: { status: 'ERROR', error: { message: 'Retry' } } });
                }
                const body = p.endsWith('databaseTags')
                    ? ['patient_name', 'hin', 'dobc2']
                    : p.endsWith('json') || p.endsWith('pdf-pages')
                      ? { id: 42 }
                      : [];
                return route.fulfill({ json: { status: 'SUCCESS', body } });
            }
            if (p === '/eform/displayImage' && saved?.pdfPages[url.searchParams.get('imagefile')])
                return route.fulfill({
                    contentType: 'image/png',
                    body: Buffer.from(saved.pdfPages[url.searchParams.get('imagefile')], 'base64'),
                });
            const file = path.resolve(web, '.' + p);
            if (file.startsWith(web + path.sep) && fs.existsSync(file) && fs.statSync(file).isFile())
                return route.fulfill({ path: file });
            return route.fulfill({ body: '' });
        });
        await page.goto('https://editor.test/eform/visualEformEditor');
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
        await page.evaluate(() => {
            window.custom_alert = () => {};
            eformName = 'Synthetic';
            saveToOscarEforms(false);
        });
        assert.equal(Object.keys(saved.pdfPages).length, 3);
        assert.doesNotMatch(saved.formHtml, /data:image\/png;base64,|pdfEditor|tesseract/);
        assert.equal(
            await page.evaluate(
                (html) => isVisualEditorAuthored(html) && loadEformData(html),
                saved.formHtml
            ),
            true
        );
        assert.equal(await page.locator('#inputForm [oscarDB=patient_name]').count(), 3);
        assert.equal(await page.inputValue('#inputForm .pdf-choice'), 'Two');
        await page.setInputFiles('#pdfFile', file);
        await page.click('#pdfCancel');
        assert.equal(await page.locator('#inputForm .page_container').count(), 3);
        await page.selectOption('#pdfMode', 'background');
        await page.setInputFiles('#pdfFile', file);
        await page.click('#pdfApply');
        await page.evaluate(() => saveToOscarEforms(false));
        assert.equal(await page.locator('#inputForm img[src^="data:"]').count(), 3);
        await page.evaluate(() => saveToOscarEforms(false));
        assert.equal(await page.locator('#inputForm img[src^="data:"]').count(), 0);
        assert.equal(updates[0].path, '/ws/rs/eform/42/pdf-pages');
        assert.equal(
            updates[0].baseFingerprint,
            await page.evaluate((html) => eformFingerprint(html), saved.formHtml)
        );
        assert.deepEqual(Object.keys(updates[0].pdfPages), Object.keys(updates[1].pdfPages));
        await page.evaluate(() => saveToOscarEforms(false));
        assert.equal(updates[2].path, '/ws/rs/eform/42/json');
        assert.equal(updates[2].pdfPages, undefined);
        assert.deepEqual(errors, []);
        assert.deepEqual(external, []);
        console.log('Import, detection, OCR, undo, serialization and reopen passed.');
    } finally {
        await browser.close();
    }
}
run().catch((error) => {
    console.error(error);
    process.exitCode = 1;
});
