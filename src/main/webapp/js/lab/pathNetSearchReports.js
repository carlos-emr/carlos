/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/**
 * Client-side interaction for lab/CA/BC/searchreports.jsp (PathNet report search).
 */
(function () {
    'use strict';

    carlosPage.on('click', {
        'lab.pathNetSearch.openReport': (link, event) => {
            event.preventDefault();
            const url = link.dataset.reportUrl;
            if (!url) return;
            const labReport = window.open(
                url,
                'LabSearchReport',
                'height=500,width=900,scrollbars=1,toolbar=0,status=1,menubar=0,location=0,directories=0,resizable=1'
            );
            if (labReport) {
                labReport.focus();
            }
        }
    });
}());
