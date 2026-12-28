/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
(function () {
    'use strict';
    const byId = id => document.getElementById(id);
    const frame = byId('preview');
    const note = byId('addToNote');
    const includeNote = () => Boolean(note && !note.disabled && note.checked);
    const fax = byId('faxButton');
    const signaturePad = byId('signatureFrame');
    const removePharmacy = byId('removePharmacy');
    const size = byId('printPageSize');

    if (window.parent === window) byId('standaloneTitle').hidden = false;

    // Scale the entire capture frame. Resizing its canvas would change the signature coordinates.
    if (signaturePad) {
        const holder = signaturePad.parentElement;
        new ResizeObserver(() => {
            const scale = Math.min(1, holder.clientWidth / signaturePad.offsetWidth);
            signaturePad.style.transform = 'scale(' + scale + ')';
            holder.style.height = Math.ceil(signaturePad.offsetHeight * scale) + 'px';
        }).observe(holder);
        const paperSignature = byId('paperSignature');
        if (paperSignature) {
            for (const choice of document.getElementsByName('signingMode')) {
                choice.addEventListener('change', () => { holder.hidden = paperSignature.checked; });
            }
        }
    }
    if (!frame) return;

    const observer = new ResizeObserver(entries => {
        frame.height = Math.ceil(entries[0].target.getBoundingClientRect().height) + 2;
    });
    const paperSizes = {
        'PageSize.A4': {css: 'A4', heightMm: 297},
        'PageSize.A6': {css: '105mm 148mm', heightMm: 148, compactWidthMm: 105},
        'PageSize.HALFLETTER': {css: '5.5in 8.5in', heightMm: 215.9, compactWidthMm: 139.7},
        'PageSize.Letter': {css: 'letter', heightMm: 279.4}
    };
    // A repeated signature on a sheet containing only contact details or notes
    // is unsafe. Measure the actual preview at the selected print width before
    // appending to the encounter or opening the browser print dialog.
    function fitsPaper(doc, paper) {
        const dimensions = paperSizes[paper];
        if (!dimensions) return true;
        const table = doc?.getElementById('pwTable');
        if (!table?.tHead || !table.tFoot) return false;
        const screen = doc.querySelector('link[media="screen"]');
        const print = doc.querySelectorAll('style[media="print"]');
        const width = table.style.width;
        // Match the @page margins. The standard layout keeps the stylesheet's fixed width.
        const {heightMm, compactWidthMm} = dimensions;
        const height = (heightMm - (compactWidthMm ? 16 : 20)) * 96 / 25.4;
        try {
            if (screen) screen.media = 'not all';
            for (const style of print) style.media = 'all';
            if (compactWidthMm) table.style.width = (compactWidthMm - 12) + 'mm';
            // Allow for the outer borders and rounding at printed page boundaries.
            const available = height - 4 - table.tHead.offsetHeight - table.tFoot.offsetHeight;
            const details = table.querySelector('.rxDetails');
            const extras = table.querySelector('.rxExtras');
            if (!details || !extras || !table.offsetHeight) return false;
            // Chromium does not repeat table headers or footers taller than a quarter page.
            if (table.offsetHeight > height && Math.max(table.tHead.offsetHeight, table.tFoot.offsetHeight) >= height / 4) {
                return false;
            }
            const rows = table.querySelectorAll(':scope > tbody:not(.rxDetails, .rxExtras) > tr');
            // The last medication, QR and notes move as one group. On a single-drug
            // script that group must fit on the first sheet alongside the contact details.
            return details.offsetHeight + (rows[0] || extras).offsetHeight <= available &&
                extras.offsetHeight <= available && Array.from(rows).every(row => row.offsetHeight <= available);
        } finally {
            table.style.width = width;
            for (const style of print) style.media = 'print';
            if (screen) screen.media = 'screen';
        }
    }

    function applyPaperSize() {
        const overflow = byId('paperOverflow');
        if (overflow) overflow.hidden = true;
        const style = frame.contentDocument?.getElementById('paperSize');
        if (!style || !paperSizes[size.value]) return;
        style.textContent = '@page { size: ' + paperSizes[size.value].css + '; }';
        // Chromium evaluates media queries against the printer default before applying @page size.
        const compact = frame.contentDocument.getElementById('compactPrint');
        compact.media = paperSizes[size.value].compactWidthMm
            ? 'print' : 'print and (max-height: 230mm)';
    }
    size.addEventListener('change', applyPaperSize);
    // The prescription QR contains the saved Additional Notes. Share the current
    // image request with Print, and discard a late result for an older edit or frame.
    let qrRequest;
    function prepareQr(image) {
        const digest = savedAdditionalNotesHash;
        if (qrRequest?.image === image && qrRequest.digest === digest) return qrRequest.ready;
        const request = qrRequest = {image, digest};
        const warning = byId('qrUnavailable');
        image.hidden = true;
        request.ready = (async () => {
            try {
                const result = await fetch(image.dataset.url, {cache: 'no-store', redirect: 'error',
                    headers: {'X-Carlos-Rx-Comment-Hash': digest}});
                if (!result.ok) throw new Error('QR unavailable');
                const data = await result.blob();
                if (request !== qrRequest) return false;
                const url = URL.createObjectURL(data);
                try {
                    image.src = url;
                    await image.decode();
                } finally {
                    URL.revokeObjectURL(url);
                }
                if (request !== qrRequest) return false;
                warning.hidden = true;
                image.hidden = false;
                return true;
            } catch {
                if (request === qrRequest) {
                    qrRequest = null;
                    warning.hidden = false;
                }
                return false;
            }
        })();
        return request.ready;
    }
    const editor = byId('additionalNotes');
    editor?.addEventListener('input', () => {
        qrRequest = null;
        const image = frame.contentDocument?.getElementById('prescriptionQr');
        if (image) image.hidden = true;
    });
    editor?.addEventListener('change', async () => {
        if (!await waitForNotes()) return;
        const image = frame.contentDocument?.getElementById('prescriptionQr');
        if (image) prepareQr(image);
    });
    function showPreview() {
        const form = frame.contentDocument?.getElementById('preview2Form');
        if (!form) {
            signaturePreviewReady = false;
            byId('printButton').disabled = true;
            if (fax) setFaxControlsDisabled(true);
            return;
        }
        observer.disconnect();
        observer.observe(form);
        if (!matchesFaxPreview(form)) {
            frame.hidden = true;
            byId('faxPreviewChanged').hidden = false;
            hasPreview = false;
            byId('printButton').disabled = true;
            if (fax) setFaxControlsDisabled(true);
            return;
        }
        if (fax && initialPharmacy?.fax && !faxQueued) checkFaxRecipient(form);
        addressSelect(false);
        setComment();
        refreshImage();
        applyPharmacyPreview();
        applyPaperSize();
        const image = frame.contentDocument.getElementById('prescriptionQr');
        if (image && notesAreConfirmed()) prepareQr(image);
        const disclaimer = form.querySelector('#faxDisclaimer');
        if (disclaimer) disclaimer.hidden = byId('asFax')?.getAttribute('aria-pressed') !== 'true';
    }
    frame.addEventListener('load', showPreview);
    showPreview();

    async function waitForNotes() {
        try {
            // A second edit while the first write is in flight must also be confirmed.
            let saving;
            do {
                saving = pendingNotesSave;
                await saving;
            } while (saving !== pendingNotesSave);
            return notesAreConfirmed();
        } catch {
            return false;
        }
    }

    // A loaded iframe (including its cached QR) can outlive a correction in another
    // window. Confirm the displayed rows, signature and notes before either side effect.
    async function currentForPrint(doc) {
        const form = doc?.getElementById('preview2Form');
        if (!matchesFaxPreview(form) || !form.dataset.printReview) return false;
        const signature = () => doc.getElementById('signature')?.dataset.signatureId || 'unsigned';
        const reviewedSignature = signature();
        const reviewedNotes = savedAdditionalNotesHash;
        try {
            const response = await window.fetch(frame.src, {
                cache: 'no-store', redirect: 'error', signal: AbortSignal.timeout(30000),
                headers: {
                    'X-Carlos-Rx-Print-Review': form.dataset.printReview,
                    'X-Carlos-Rx-Signature': reviewedSignature,
                    'X-Carlos-Rx-Comment-Hash': reviewedNotes
                }
            });
            return response.status === 204 && frame.contentDocument === doc
                && doc.getElementById('preview2Form') === form && matchesFaxPreview(form)
                && signature() === reviewedSignature && savedAdditionalNotesHash === reviewedNotes;
        } catch {
            return false;
        }
    }

    byId('printButton').addEventListener('click', async () => {
        if (printPending || faxSubmissionPending || faxPreviewReloading) return;
        const editor = byId('additionalNotes');
        const wasReadOnly = editor?.readOnly;
        const append = includeNote();
        // A new stroke after the encounter append starts would block its print callback,
        // leaving a chart entry without a print and risking a duplicate entry on retry.
        const pad = [signaturePad?.parentElement, byId('signatureChoices')].filter(el => el && !el.inert);
        const settings = ['addToNote', 'removePharmacy', 'addressSel', 'printPageSize', 'onPaper', 'asFax']
            .map(byId).filter(el => el && !el.disabled);
        printPending = true;
        try {
            for (const el of pad) el.inert = true;
            for (const el of settings) el.disabled = true;
            if (editor) editor.readOnly = true;
            updateSignatureAssociationControls();
            if (!await waitForNotes()) {
                byId('additionalNotesSaveError').hidden = false;
                return;
            }
            if (!signaturePreviewReady || signatureUnconfirmed() || !hasPreview) return;
            const doc = frame.contentDocument;
            const image = doc?.getElementById('prescriptionQr');
            if (image && (!await prepareQr(image) || frame.contentDocument !== doc
                    || !notesAreConfirmed() || !signaturePreviewReady || signatureUnconfirmed() || !hasPreview)) return;
            const overflow = byId('paperOverflow');
            const fits = fitsPaper(frame.contentDocument, size.value);
            if (overflow) overflow.hidden = fits;
            if (!fits) {
                const notice = byId('printNotice');
                if (notice) notice.hidden = true;
                return;
            }
            if (!await currentForPrint(doc)) {
                hasPreview = false;
                frame.hidden = true;
                byId('faxPreviewChanged').hidden = false;
                return;
            }
            if (!notesAreConfirmed() || !signaturePreviewReady || signatureUnconfirmed() || !hasPreview) return;
            if (append) {
                // Cancelling the print dialog cannot undo an encounter write. Only a
                // definite refusal leaves this choice selected for the next attempt.
                note.checked = false;
                const inserted = await printPaste2Parent(true, false, true);
                if (!inserted && faxPasteCanRetry) note.checked = true;
            } else {
                printIframe();
            }
        } finally {
            for (const el of pad) el.inert = false;
            for (const el of settings) el.disabled = false;
            if (editor) editor.readOnly = wasReadOnly || !hasPreview;
            printPending = false;
            updateSignatureAssociationControls();
        }
    });
    if (fax) {
        fax.addEventListener('click', () => {
            if (shouldDisableFaxControls()) return;
            if (isReprint && !window.confirm(fax.dataset.confirm)) return;
            sendFax(includeNote());
        });
    }
    if (removePharmacy) {
        removePharmacy.addEventListener('change', () => {
            if (removePharmacy.checked) reducePreview();
            else printPharmacy(initialPharmacy.id);
            if (fax) setFaxControlsDisabled(shouldDisableFaxControls());
        });
    }
    for (const button of document.querySelectorAll('.rx-switch button')) {
        button.addEventListener('click', () => {
            const disclaimer = frame.contentDocument?.getElementById('faxDisclaimer');
            if (!disclaimer) return;
            disclaimer.hidden = button.id !== 'asFax';
            byId('onPaper').setAttribute('aria-pressed', String(disclaimer.hidden));
            byId('asFax').setAttribute('aria-pressed', String(!disclaimer.hidden));
        });
    }
}());
