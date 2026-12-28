// SPDX-License-Identifier: GPL-3.0-or-later
// The editor owns this worker from the start, including while Tesseract loads its
// core and language data. Terminating it also stops its dedicated child worker.
import Tesseract from './vendor/tesseract.min.js';

const asset = (name) => new URL('vendor/' + name, import.meta.url).href;

async function recognize(image) {
    const worker = await Tesseract.createWorker('eng', 1, {
        workerPath: asset('worker.min.js'),
        corePath: asset('core.min.js'),
        langPath: asset(''),
        workerBlobURL: false,
        cacheMethod: 'none',
    });
    try {
        await worker.setParameters({ tessedit_pageseg_mode: '11' });
        const result = await worker.recognize(image, {}, { blocks: true });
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
        await worker.terminate();
    }
}

self.onmessage = async ({ data }) => {
    try {
        self.postMessage(await recognize(data));
    } catch {
        self.postMessage(null);
    }
};
