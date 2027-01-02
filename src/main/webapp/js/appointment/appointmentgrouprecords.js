/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmentgrouprecords.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const NON_SUBMIT_INPUT = /^(submit|button|image|reset|file|color)$/;

    function unCheck(form, name) {
        for (const element of form.elements) {
            if (element.name === name) {
                element.checked = false;
            }
        }
    }

    function isCheck(form, name) {
        for (const element of form.elements) {
            if (element.name === name) {
                return Boolean(element.checked);
            }
        }
        return false;
    }

    function onCheck(control) {
        if (!control.checked || !control.form) {
            return;
        }
        const suffix = control.name.substring(3);
        const opposite = control.name.includes('one') ? 'two' + suffix : 'one' + suffix;
        unCheck(control.form, opposite);
    }

    function checkAll(control) {
        const form = control.form || document.forms.namedItem('groupappt');
        if (!form) {
            return;
        }
        const col = control.dataset.col || '';
        const shouldCheck = control.dataset.checked === 'true';
        const oppositePrefix = control.dataset.opposite || '';
        for (const element of form.elements) {
            if (!element.name || !element.name.includes(col)) {
                continue;
            }
            if (shouldCheck) {
                const opposite = oppositePrefix + element.name.substring(3);
                if (isCheck(form, opposite)) {
                    continue;
                }
                element.checked = true;
            } else {
                element.checked = false;
            }
        }
    }

    carlosPage.on('keydown', {
        'appointmentGroup.blockEnter': (_form, event) => {
            if (event.key === 'Enter' && event.target.tagName === 'INPUT' && !NON_SUBMIT_INPUT.test(event.target.type)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'appointmentGroup.toggleExclusive': (checkbox) => {
            onCheck(checkbox);
        },
        'appointmentGroup.checkAll': (button, event) => {
            event.preventDefault();
            checkAll(button);
        },
        'appointmentGroup.confirmDelete': (button, event) => {
            if (!window.confirm(button.dataset.confirmText || '')) {
                event.preventDefault();
            }
        }
    });
}());
