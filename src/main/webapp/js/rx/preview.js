/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
/**
 * Client behaviour for rx/Preview2.jsp and carlosrx/Preview2.jsp without inline scripts
 * or event-handler attributes.
 */
(function () {
    'use strict';

    window.refreshImage = function refreshImage() {
        // The parent supplies a confirmed stored ID after the association POST.
        if (window.parent !== window && typeof window.parent.refreshImage === 'function') {
            window.parent.refreshImage();
        }
    };

    window.carlosPage.on('click', {
        'rx-preview.half-letter': function (button) {
            if (window.parent && typeof window.parent.printHalfLetter === 'function') {
                var scriptId = button.form && button.form.dataset ? button.form.dataset.scriptId : '';
                window.parent.printHalfLetter(button.dataset.method || 'print', scriptId);
            }
        },
        'rx-preview.remove-pharmacy': function (_control, event) {
            event.preventDefault();
            if (window.parent && typeof window.parent.reducePreview === 'function') {
                window.parent.reducePreview();
            }
        }
    });
}());
