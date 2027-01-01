/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Shared client-side actions for lab/CA/BC/labDisplay.jsp and lab/CA/ON/CMLDisplay.jsp.
 */
(function () {
    'use strict';

    function openPopup(url, windowName, width, height) {
        if (!url) return;
        const props = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
        const popup = window.open(url, windowName || 'popup', props);
        if (popup) popup.focus();
    }

    carlosPage.on('click', {
        'lab.legacyDisplay.confirmAck': (button, event) => {
            const commentVal = window.prompt(button.dataset.promptMessage || '', '');
            if (commentVal === null) {
                event.preventDefault();
                return;
            }
            if (button.form && button.form.elements.comment) {
                button.form.elements.comment.value = commentVal;
            }
        },
        'lab.legacyDisplay.popup': (control, event) => {
            if (control.tagName === 'A') {
                event.preventDefault();
            }
            const url = control.dataset.url || control.getAttribute('href') || '';
            openPopup(url, control.dataset.window, control.dataset.width || '700', control.dataset.height || '500');
        },
        'lab.legacyDisplay.linkReq': (button) => {
            const url = button.dataset.url;
            if (!url) return;
            window.open(url, 'linkwin', 'width=500, height=200');
        }
    });
}());
