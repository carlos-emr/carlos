/**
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
 * Modifications by CARLOS Contributors, 2026: derived from dxResearch.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let codeSearchUrl = '';
    let remote = null;
    let awnd = null;

    function openPopup(name, url, width, height, returnWindow) {
        const args = 'width=' + width + ',height=' + height
            + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        remote = window.open(url, name, args);
        if (remote !== null && remote.opener === null) {
            remote.opener = self;
        }
        return returnWindow ? remote : undefined;
    }

    function openCodeSearch() {
        const form = document.forms[0];
        if (!form) {
            return;
        }
        const t0 = encodeURIComponent(form.xml_research1.value);
        const t1 = encodeURIComponent(form.xml_research2.value);
        const t2 = encodeURIComponent(form.xml_research3.value);
        const t3 = encodeURIComponent(form.xml_research4.value);
        const t4 = encodeURIComponent(form.xml_research5.value);
        const codeType = encodeURIComponent(form.selectedCodingSystem.value);
        const demographicNo = encodeURIComponent(form.demographicNo.value);
        const url = codeSearchUrl
            + '?codeType=' + codeType
            + '&xml_research1=' + t0
            + '&xml_research2=' + t1
            + '&xml_research3=' + t2
            + '&xml_research4=' + t3
            + '&xml_research5=' + t4
            + '&demographicNo=' + demographicNo;
        awnd = openPopup('att', url, 600, 600, true);
        if (awnd) {
            awnd.focus();
        }
    }

    function submitDiagnosisForm(target, sysCode) {
        const form = document.forms[0];
        if (!form) {
            return;
        }
        form.forward.value = target;
        if (sysCode !== '') {
            form.selectedCodingSystem.value = sysCode;
        }
        form.submit();
    }

    function showDateBox(did) {
        const input = document.getElementById('startdatenew' + did);
        const label = document.getElementById('startdate1st' + did);
        if (input) {
            input.style.display = '';
        }
        if (label) {
            label.style.display = 'none';
        }
    }

    /** Submits a diagnosis research action via the hidden #dxResearchActionForm. */
    function submitDxAction(status, startdate, did, demoNo, provNo) {
        const form = document.getElementById('dxResearchActionForm');
        if (!form) {
            return;
        }
        form.elements.status.value = status;
        form.elements.startdate.value = startdate || '';
        form.elements.did.value = did;
        form.elements.demographicNo.value = demoNo;
        // Preserve providerNo verbatim as a string (leading zeros and alphanumeric IDs).
        form.elements.providerNo.value = provNo;
        form.submit();
    }

    function updateDate(did, demoNo, provNo) {
        const input = document.getElementById('startdatenew' + did);
        const startdate = input ? input.value : '';
        submitDxAction('', startdate, did, demoNo, provNo);
    }

    /** Navigates back to the opener window or browser history. */
    function handleBackNavigation() {
        const parentWin = carlosPage.opener();
        try {
            if (parentWin && parentWin === window.opener) {
                parentWin.location.reload();
                window.close();
            } else if (window.history.length > 1) {
                window.history.back();
            } else {
                window.close();
            }
        } catch {
            window.history.back();
        }
    }

    function processKey(event) {
        if (event.key === 'Enter' && event.target instanceof Element
            && event.target.tagName !== 'BUTTON' && !event.target.closest('dialog')) {
            openCodeSearch();
        }
    }

    carlosPage.start('dx-research', (wrapper) => {
        codeSearchUrl = wrapper.dataset.codeSearchUrl || '';
        document.addEventListener('keypress', processKey);
        document.addEventListener('carlos:dx-quicklist-add', (event) => {
            event.preventDefault();
            submitDiagnosisForm(event.detail.code, event.detail.type);
        });
    });

    carlosPage.on('click', {
        'dx-research.code-search': () => openCodeSearch(),
        'dx-research.add': () => submitDiagnosisForm('', ''),
        'dx-research.show-date-box': (control, event) => {
            if (event.target instanceof Element && event.target.closest('input')) {
                return;
            }
            event.preventDefault();
            showDateBox(control.dataset.did || '');
        },
        'dx-research.resolve': (control, event) => {
            event.preventDefault();
            submitDxAction('C', '', control.dataset.did || '',
                control.dataset.demographicNo || '', control.dataset.providerNo || '');
        },
        'dx-research.delete': (control, event) => {
            event.preventDefault();
            if (confirm(control.dataset.confirmText || '')) {
                submitDxAction('D', '', control.dataset.did || '',
                    control.dataset.demographicNo || '', control.dataset.providerNo || '');
            }
        },
        'dx-research.update-date': (control, event) => {
            event.preventDefault();
            updateDate(control.dataset.did || '',
                control.dataset.demographicNo || '', control.dataset.providerNo || '');
        },
        'dx-research.back': () => handleBackNavigation()
    });
}());
