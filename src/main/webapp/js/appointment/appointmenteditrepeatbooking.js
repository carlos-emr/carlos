/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmenteditrepeatbooking.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const NON_SUBMIT_INPUT = /^(submit|button|image|reset|file|color)$/;

    carlosPage.start('appointmentRepeat.applied', () => {
        if (window.opener && !window.opener.closed && typeof window.opener.refresh === 'function') {
            window.opener.refresh();
        }
    });

    carlosPage.start('appointmentRepeat.form', () => {
        if (document.getElementById('endDate') && typeof Calendar !== 'undefined') {
            Calendar.setup({
                inputField: 'endDate',
                ifFormat: '%d/%m/%Y',
                showsTime: false,
                button: 'f_trigger_b',
                singleClick: true,
                step: 1
            });
        }
    });

    carlosPage.on('keydown', {
        'appointmentRepeat.blockEnter': (_form, event) => {
            if (event.key === 'Enter' && event.target.tagName === 'INPUT' && !NON_SUBMIT_INPUT.test(event.target.type)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'appointmentRepeat.selectUnit': (radio) => {
            const target = document.getElementById('everyUnit');
            if (radio.checked && target) {
                target.value = radio.dataset.unit || '';
            }
        },
        'appointmentRepeat.dismissAlert': (button) => {
            const alertEl = button.closest('.alert');
            if (alertEl) {
                alertEl.style.display = 'none';
            }
        },
        'appointmentRepeat.disableAfterClick': (button) => {
            setTimeout(() => {
                button.disabled = true;
            });
        },
        'appointmentRepeat.confirmDelete': (button, event) => {
            if (!window.confirm(button.dataset.confirmText || '')) {
                event.preventDefault();
            }
        },
        'appointmentRepeat.exit': (button) => {
            if (window.confirm(button.dataset.confirmText || '')) {
                window.close();
            }
        }
    });
}());
