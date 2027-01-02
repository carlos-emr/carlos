/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function isValidDateText(rawDate) {
        const delimiter = rawDate.indexOf('/') === -1 ? '-' : '/';
        const parts = rawDate.split(delimiter);
        if (parts.length !== 3) {
            return false;
        }
        const year = Number(parts[0]);
        const month = Number(parts[1]) - 1;
        const day = Number(parts[2]);
        const candidate = new Date(year, month, day);
        return day === candidate.getDate()
            && month === candidate.getMonth()
            && year === candidate.getFullYear();
    }

    function validateDateFields(form) {
        const dateFields = form.querySelectorAll('.datefield');
        for (const field of dateFields) {
            if (!isValidDateText(field.value)) {
                field.focus();
                return false;
            }
        }
        return true;
    }

    window.carlosPage.start('rbt.config.calendar', (container) => {
        if (!window.Calendar || typeof window.Calendar.setup !== 'function') {
            return;
        }
        window.Calendar.setup({
            inputField: container.dataset.inputId,
            ifFormat: '%Y-%m-%d',
            showsTime: false,
            button: container.dataset.buttonId,
            singleClick: true,
            step: 1
        });
    });

    window.carlosPage.on('submit', {
        'rbt.config.validate': (form, event) => {
            if (!validateDateFields(form)) {
                event.preventDefault();
                window.alert('Invalid Date: Must be in the format YYYY/MM/DD');
            }
        }
    });

    window.carlosPage.on('click', {
        'rbt.config.check-all': (master) => {
            const cls = master.dataset.checkClass;
            if (!cls) {
                return;
            }
            const scope = master.closest('.mb-3') || document;
            scope.querySelectorAll('.' + CSS.escape(cls)).forEach((box) => {
                box.checked = master.checked;
            });
        },
        'rbt.config.delete': (link, event) => {
            event.preventDefault();
            const templateId = link.dataset.templateId;
            const deleteUrl = link.dataset.deleteUrl || 'deleteTemplate';
            if (window.confirm('Are you sure you want to delete this report template?')) {
                // carlosPostForm attaches the CSRF token, which CSRFGuard
                // cannot inject into a runtime-built form in time (#4130).
                window.carlosPostForm(deleteUrl, {templateid: templateId});
            }
        }
    });
}());
