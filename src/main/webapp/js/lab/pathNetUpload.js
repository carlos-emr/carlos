/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CA/BC/LabUpload.jsp (PathNet Lab Upload).
 */
(function () {
    'use strict';

    carlosPage.on('submit', {
        'lab.pathNetUpload': (form, event) => {
            const fileInput = form.elements.importFile;
            if (!fileInput || fileInput.value === '') {
                window.alert(form.dataset.missingFile || 'You must select a file to upload');
                event.preventDefault();
                return;
            }
            if (form.elements.Submit) {
                form.elements.Submit.disabled = true;
            }
            const waiting = document.getElementById('waitingMessage');
            if (waiting) {
                waiting.hidden = false;
            }
        }
    });
}());
