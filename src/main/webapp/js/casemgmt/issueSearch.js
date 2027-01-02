/*
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'casemgmt.issueSearch.addIssue': (button) => {
            const form = button.form;
            if (!form) {
                return;
            }
            form.action = button.dataset.address;
            button.disabled = true;
            button.className = 'processing';
            form.submit();
        },
        'casemgmt.issueSearch.back': (button, event) => {
            event.preventDefault();
            if (button.dataset.backUrl) {
                window.location.href = button.dataset.backUrl;
            }
        }
    });
}());
