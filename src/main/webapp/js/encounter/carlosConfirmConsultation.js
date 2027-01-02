/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: extracted from ConfirmConsultationRequest.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // Keep generated PDF blob URLs alive long enough for slower browsers to hand them to the download manager.
    const BLOB_URL_REVOKE_DELAY_MILLIS = 15000;
    const AUTO_CLOSE_SECONDS = 5;

    function rootElement() {
        return document.querySelector('[data-start="encounter.confirmConsultation"]');
    }

    function returnToConsultations(fallbackUrl) {
        if (window.history.length > 1 && document.referrer) {
            window.history.back();
            return;
        }
        if (fallbackUrl) {
            const resolved = new URL(fallbackUrl, window.location.href);
            if (resolved.origin === window.location.origin
                    && (resolved.protocol === 'http:' || resolved.protocol === 'https:')) {
                window.location.href = resolved.href;
            }
        }
    }

    function closeOrReturn(fallbackUrl) {
        if (window.opener && !window.opener.closed) {
            window.close();
            // Browser popup rules can refuse scripted close; navigate back if the window remains open.
            window.setTimeout(function () {
                returnToConsultations(fallbackUrl);
            }, 100);
            return;
        }
        returnToConsultations(fallbackUrl);
    }

    function downloadConsultForm(consultPDFName, consultPDF) {
        const binary = atob(consultPDF);
        const pdfData = new Uint8Array(binary.length);
        for (let i = 0; i < binary.length; i++) {
            pdfData[i] = binary.charCodeAt(i);
        }
        const pdfBlob = new Blob([pdfData], {type: 'application/pdf'});
        const downloadLink = document.createElement('a');
        const objectUrl = URL.createObjectURL(pdfBlob);
        downloadLink.href = objectUrl;
        downloadLink.download = consultPDFName;
        downloadLink.style.display = 'none';
        document.body.appendChild(downloadLink);
        downloadLink.click();
        document.body.removeChild(downloadLink);
        window.setTimeout(function () {
            URL.revokeObjectURL(objectUrl);
        }, BLOB_URL_REVOKE_DELAY_MILLIS);
    }

    function finishPage(root, secs) {
        const fallbackUrl = root.dataset.fallbackUrl || '';
        const downloadReady = root.dataset.downloadPreview === 'true';
        const consultPDFName = root.dataset.consultPdfName || '';
        const consultPDF = root.dataset.consultPdf || '';
        if (downloadReady && consultPDF && consultPDFName) {
            downloadConsultForm(consultPDFName, consultPDF);
            return;
        }
        // Issue #4693: keep the page open so the user reads which attached labs or items were omitted.
        if (document.getElementById('consultLabsNotIncluded')
                || document.getElementById('consultAttachmentsNotIncluded')) {
            return;
        }

        let remaining = secs;
        const countdownEl = document.getElementById('countdown');
        const timer = window.setInterval(function () {
            remaining--;
            if (countdownEl) {
                countdownEl.textContent = String(remaining);
            }
            if (remaining <= 0) {
                window.clearInterval(timer);
            }
        }, 1000);
        window.setTimeout(function () {
            closeOrReturn(fallbackUrl);
        }, secs * 1000);
    }

    carlosPage.on('click', {
        'encounter.confirmConsultation.close': function () {
            const root = rootElement();
            closeOrReturn(root ? root.dataset.fallbackUrl || '' : '');
        }
    });

    carlosPage.start('encounter.confirmConsultation', function (root) {
        finishPage(root, AUTO_CLOSE_SECONDS);
    });
}());
