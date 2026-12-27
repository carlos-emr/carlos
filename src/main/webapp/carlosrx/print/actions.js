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
        'PageSize.A4': 'A4',
        'PageSize.A6': '105mm 148mm',
        'PageSize.HALFLETTER': '5.5in 8.5in',
        'PageSize.Letter': 'letter'
    };
    function applyPaperSize() {
        const style = frame.contentDocument?.getElementById('paperSize');
        if (!style || !paperSizes[size.value]) return;
        style.textContent = '@page { size: ' + paperSizes[size.value] + '; }';
        // Chromium evaluates media queries against the printer default before applying @page size.
        const compact = frame.contentDocument.getElementById('compactPrint');
        compact.media = size.value === 'PageSize.A6' || size.value === 'PageSize.HALFLETTER'
            ? 'print' : 'print and (max-height: 230mm)';
    }
    size.addEventListener('change', applyPaperSize);
    function showPreview() {
        const form = frame.contentDocument?.getElementById('preview2Form');
        if (!form) {
            signaturePreviewReady = false;
            byId('printButton').disabled = true;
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
        addressSelect(false);
        setComment();
        refreshImage();
        applyPharmacyPreview();
        applyPaperSize();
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

    byId('printButton').addEventListener('click', async () => {
        if (printPending || faxSubmissionPending || faxPreviewReloading) return;
        const editor = byId('additionalNotes');
        const wasReadOnly = editor?.readOnly;
        const append = includeNote();
        // Keep the preview stable until the encounter write and its print callback finish.
        printPending = true;
        try {
            if (editor) editor.readOnly = true;
            updateSignatureAssociationControls();
            if (!await waitForNotes()) {
                byId('additionalNotesSaveError').hidden = false;
                return;
            }
            if (!signaturePreviewReady || signatureAssociationPending || signatureAssociationFailed || !hasPreview) return;
            if (append) await printPaste2Parent(true, false, true);
            else printIframe();
        } finally {
            if (editor) editor.readOnly = wasReadOnly;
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
