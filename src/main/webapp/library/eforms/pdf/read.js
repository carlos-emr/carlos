// SPDX-License-Identifier: GPL-2.0-or-later
import { widgets, visual, labelFields, uncovered } from './detect.js';

const asset = (name) => new URL('vendor/' + name, import.meta.url).href;
const limit = 12 * 1024 * 1024;

async function readScan(canvas, signal) {
    const { default: Tesseract } = await import('./vendor/tesseract.min.js');
    signal.throwIfAborted();
    const worker = await Tesseract.createWorker('eng', 1, {
        workerPath: asset('worker.min.js'),
        corePath: asset('core.min.js'),
        langPath: asset(''),
        workerBlobURL: false,
        cacheMethod: 'none',
    });
    // A stalled recognition must still release its worker and allow manual review.
    let stop, timer;
    const cancelled = new Promise((_, reject) => {
        stop = () => reject(signal.reason);
        timer = setTimeout(() => reject(new DOMException('OCR timed out', 'TimeoutError')), 60_000);
    });
    signal.addEventListener('abort', stop, { once: true });
    try {
        signal.throwIfAborted();
        await Promise.race([worker.setParameters({ tessedit_pageseg_mode: '11' }), cancelled]);
        const result = await Promise.race([worker.recognize(canvas, {}, { blocks: true }), cancelled]);
        const words = [];
        for (const block of result.data.blocks || []) {
            for (const para of block.paragraphs) {
                for (const line of para.lines) {
                    for (const word of line.words) {
                        const { x0, y0, x1, y1 } = word.bbox;
                        if (word.confidence >= 55)
                            words.push({ text: word.text, x: x0, y: y0, w: x1 - x0, h: y1 - y0 });
                    }
                }
            }
        }
        return words;
    } finally {
        clearTimeout(timer);
        signal.removeEventListener('abort', stop);
        await worker.terminate();
    }
}

async function extractWords(pdf, page, viewport) {
    const content = await page.getTextContent();
    return content.items
        .filter((item) => item.str?.trim())
        .map((item) => {
            const [, , c, d, x, y] = pdf.Util.transform(viewport.transform, item.transform);
            const h = Math.hypot(c, d);
            return {
                text: item.str.replace(/_{2,}/g, '').trim(),
                x,
                y: y - h,
                w: item.width * viewport.scale,
                h,
            };
        });
}

async function readPage(pdf, page, mode, signal) {
    const base = page.getViewport({ scale: 1 });
    const viewport = page.getViewport({ scale: 1800 / Math.max(base.width, base.height) });
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(viewport.width);
    canvas.height = Math.round(viewport.height);
    if (!canvas.width || !canvas.height) throw new RangeError();
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    // Do not flatten filled-in form widget appearances into a shared template.
    await page.render({ canvasContext: ctx, viewport, annotationMode: pdf.AnnotationMode.DISABLE }).promise;
    signal.throwIfAborted();
    let fields = [];
    let unread = false;
    if (mode !== 'background') {
        if (mode !== 'visual') fields = widgets(await page.getAnnotations({ intent: 'display' }), viewport);
        const drawn = visual(ctx.getImageData(0, 0, canvas.width, canvas.height));
        fields.push(...uncovered(drawn, fields));
        if (fields.length > 500) throw new RangeError();
        labelFields(fields, await extractWords(pdf, page, viewport), canvas.width);
        // A single extractable heading does not imply that the scan has a text layer.
        if (fields.some((field) => !field.label)) {
            try {
                labelFields(fields, await readScan(canvas, signal), canvas.width);
            } catch {
                unread = true;
            }
        }
        signal.throwIfAborted();
    }
    return { url: canvas.toDataURL('image/png'), width: canvas.width, height: canvas.height, fields, unread };
}

export async function readPdf(file, mode, signal, progress) {
    if (!file.size || file.size > 20 * 1024 * 1024) throw new RangeError();
    const pdf = await import('./vendor/pdf.min.js');
    pdf.GlobalWorkerOptions.workerSrc = asset('pdf.worker.min.js');
    const data = await file.arrayBuffer();
    signal.throwIfAborted();
    const task = pdf.getDocument({
        data,
        standardFontDataUrl: asset('standard_fonts/'),
        wasmUrl: asset('wasm/'),
        maxImageSize: 16000000,
        isEvalSupported: false,
        stopAtErrors: true,
        enableXfa: false,
    });
    const cancel = () => void task.destroy().catch(() => {});
    signal.addEventListener('abort', cancel, { once: true });
    try {
        const doc = await task.promise;
        if (doc.numPages > 20) throw new RangeError();
        // With XFA rendering disabled, isPureXfa alone misses the placeholder page.
        const { info } = await doc.getMetadata();
        if (doc.isPureXfa || (info.IsXFAPresent && !info.IsAcroFormPresent)) {
            throw new DOMException('XFA', 'NotSupportedError');
        }
        const pages = [];
        let size = 0,
            count = 0;
        for (let i = 1; i <= doc.numPages; i++) {
            signal.throwIfAborted();
            progress(i, doc.numPages);
            const page = await doc.getPage(i);
            const result = await readPage(pdf, page, mode, signal);
            page.cleanup();
            size += result.url.length;
            count += result.fields.length;
            if (size > limit || count > 500) throw new RangeError();
            pages.push(result);
        }
        return pages;
    } finally {
        signal.removeEventListener('abort', cancel);
        if (!signal.aborted) await task.destroy();
    }
}

export async function scanImage(img, signal, existing) {
    await img.decode();
    const canvas = document.createElement('canvas');
    const scale = Math.min(1, 1800 / Math.max(img.naturalWidth, img.naturalHeight));
    canvas.width = Math.round(img.naturalWidth * scale);
    canvas.height = Math.round(img.naturalHeight * scale);
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = 'white';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
    const box = img.getBoundingClientRect();
    if (!box.width || !box.height) throw new RangeError();
    const occupied = Array.from(existing, (el) => {
        const rect = el.getBoundingClientRect();
        return {
            x: ((rect.left - box.left) * canvas.width) / box.width,
            y: ((rect.top - box.top) * canvas.height) / box.height,
            w: (rect.width * canvas.width) / box.width,
            h: (rect.height * canvas.height) / box.height,
        };
    });
    const fields = uncovered(visual(ctx.getImageData(0, 0, canvas.width, canvas.height)), occupied);
    if (fields.length > 500) throw new RangeError();
    let unread = false;
    try {
        if (fields.length) labelFields(fields, await readScan(canvas, signal), canvas.width);
    } catch {
        unread = true;
    }
    return { url: img.src, width: canvas.width, height: canvas.height, fields, unread };
}
