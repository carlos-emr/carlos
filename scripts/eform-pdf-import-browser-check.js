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
    .replace(/\$\{pageContext.request.contextPath\}/g, '')
    .replace(/\$\{"\$"\}/g, '$')
    .replace(/<c:set [^]*?<\/c:set>/g, '')
    .replace(/<fmt:message key="([^"]+)"\/>/g, (_, key) => labels[key] || key);

function fixture(jpeg) {
    const stream = (s, dict = '') =>
        '<< ' + dict + ' /Length ' + s.length + ' >>\nstream\n' + s + '\nendstream';
    const objects = [
        '<< /Type /Catalog /Pages 2 0 R /AcroForm << /Fields [5 0 R 6 0 R] >> >>',
        '<< /Type /Pages /Count 3 /Kids [3 0 R 7 0 R 10 0 R] >>',
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Annots [5 0 R 6 0 R] /Contents 4 0 R >>',
        stream('120 700 200 20 re S 90 660 12 12 re S'),
        '<< /Type /Annot /Subtype /Widget /T (Patient Name) /Rect [120 700 320 720] /FT /Tx /F 4 >>',
        '<< /Type /Annot /Subtype /Widget /T (Consent) /Rect [90 660 102 672] /FT /Btn /F 4 >>',
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 800 600] /Resources << /Font << /F1 8 0 R >> >> /Contents 9 0 R >>',
        '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
        stream('BT /F1 12 Tf 40 500 Td (Patient Name) Tj ET 120 500 m 420 500 l S'),
        '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Resources << /XObject << /Scan 11 0 R >> >> /Contents 12 0 R >>',
        stream(
            jpeg,
            '/Type /XObject /Subtype /Image /Filter /DCTDecode /ColorSpace /DeviceRGB /Width 1200 /Height 1600 /BitsPerComponent 8'
        ),
        stream('q 600 0 0 800 0 0 cm /Scan Do Q'),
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
                if (req.method() === 'POST') saved = req.postDataJSON();
                const body = p.endsWith('databaseTags')
                    ? ['patient_name', 'hin', 'dobc2']
                    : p.endsWith('json')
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
        for (const fields of details) assert.ok(fields.some(([, tag]) => tag === 'patient_name'));
        if (process.env.PDF_SCREENSHOT) await page.screenshot({ path: process.env.PDF_SCREENSHOT });
        await page.click('#pdfApply');
        assert.equal(await page.locator('#inputForm .page_container').count(), 3);
        assert.equal(await page.locator('#inputForm .xBox').count(), 1);
        assert.equal(await page.locator('#inputForm [oscarDB=patient_name]').count(), 3);
        await page.click('#pdfUndo');
        assert.equal(await page.locator('#inputForm .gen-widget').count(), 0);
        await page.reload();
        await page.setInputFiles('#pdfFile', file);
        await page.click('#pdfApply');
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
