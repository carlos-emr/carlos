/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * Modifications by CARLOS Contributors, 2026: extracted from TemplateFlowSheetPage.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = { baseFlowsheetUrl: '', demographicNo: '', canWriteFlowsheet: false };

    function isValidDate(dateString) {
        const regEx = /^\d{4}-\d{2}-\d{2}$/;
        if (!dateString.match(regEx)) {
            return false;
        }
        const d = new Date(dateString);
        const dNum = d.getTime();
        if (!dNum && dNum !== 0) {
            return false;
        }
        return d.toISOString().slice(0, 10) === dateString;
    }

    function loadDifferentElements() {
        const numEle = document.getElementById('numEle').value;
        const sdate = document.getElementById('flowsheetStartDate').value;
        const edate = document.getElementById('flowsheetEndDate').value;

        if (numEle.length > 0 && (isNaN(numEle) || parseInt(numEle, 10) <= 0)) {
            window.alert('# of Elements needs to be a number greater than 0');
            return;
        }
        if (sdate.length > 0 && !isValidDate(sdate)) {
            window.alert('Start Date must be a valid date in yyyy-mm-dd format');
            return;
        }
        if (edate.length > 0 && !isValidDate(edate)) {
            window.alert('End Date must be a valid date in yyyy-mm-dd format');
            return;
        }

        let selectedItemsStr = '';
        const elements = document.getElementsByName('selected_item');
        for (let i = 0; i < elements.length; i++) {
            if (elements[i].checked) {
                selectedItemsStr += '&selectedMeasurement=' + encodeURIComponent(elements[i].value);
            }
        }

        let url = settings.baseFlowsheetUrl;
        if (numEle.length > 0) {
            url += '&numEle=' + encodeURIComponent(numEle);
        }
        if (sdate.length > 0) {
            url += '&sdate=' + encodeURIComponent(sdate);
        }
        if (edate.length > 0) {
            url += '&edate=' + encodeURIComponent(edate);
        }
        url += selectedItemsStr;

        window.location = url;
    }

    function clearDifferentElements() {
        document.getElementById('numEle').value = '';
        document.getElementById('flowsheetStartDate').value = '';
        document.getElementById('flowsheetEndDate').value = '';
        loadDifferentElements();
    }

    function fsPopup(width, height, url, windowName, preventionLink) {
        if (!settings.canWriteFlowsheet) {
            return null;
        }
        const measurementPopup = window.popup(width, height, url, windowName);
        const opener = carlosPage.opener();
        if (measurementPopup != null && opener != null
                && typeof opener.registerNestedMeasurementWindow === 'function') {
            opener.registerNestedMeasurementWindow(window, measurementPopup);
            if (preventionLink && typeof opener.registerFlowsheetPrevention === 'function') {
                opener.registerFlowsheetPrevention(
                    measurementPopup,
                    settings.demographicNo,
                    preventionLink.dataset.preventionType,
                    preventionLink.textContent.trim()
                );
            }
        }
        return measurementPopup;
    }

    // Called by encounter/oscarMeasurements/close.jsp after saving from a popup window.
    window.refreshEncounter = function () {
        const opener = carlosPage.opener();
        if (opener) {
            opener.location.reload();
        }
    };

    carlosPage.start('templateFlowsheet', (root) => {
        settings = JSON.parse(root.dataset.settings || '{}');

        root.querySelectorAll('[data-top-html]').forEach((el) => {
            el.innerHTML = carlosPage.clean(el.dataset.topHtml);
            el.removeAttribute('data-top-html');
        });

        const addCustom = document.getElementById('add_custom');
        if (addCustom
                && document.getElementById('WT')
                && document.getElementById('HT')
                && document.getElementById('BMI')) {
            addCustom.style.display = 'block';
        }
    });

    carlosPage.on('click', {
        'templateFlowsheet.load': () => {
            loadDifferentElements();
        },
        'templateFlowsheet.clear': () => {
            clearDifferentElements();
        },
        'templateFlowsheet.toggle': (control, event) => {
            event.preventDefault();
            const targetId = control.dataset.targetId;
            if (!targetId) {
                return;
            }
            const el = document.getElementById(targetId);
            if (!el) {
                return;
            }
            el.style.display = window.getComputedStyle(el).display === 'block' ? 'none' : 'block';
        },
        'templateFlowsheet.popup': (control, event) => {
            event.preventDefault();
            const url = control.dataset.popupUrl || control.href;
            const width = parseInt(control.dataset.windowWidth || '760', 10);
            const height = parseInt(control.dataset.windowHeight || '670', 10);
            const windowName = control.dataset.windowName || 'addMeasurementData';
            const preventionLink = control.dataset.preventionType ? control : null;
            fsPopup(width, height, url, windowName, preventionLink);
        },
        'templateFlowsheet.popupTile': (tile, event) => {
            if (event.target.closest('a.source-lab')) {
                return;
            }
            const url = tile.dataset.popupUrl;
            if (!url) {
                return;
            }
            const width = parseInt(tile.dataset.windowWidth || '760', 10);
            const height = parseInt(tile.dataset.windowHeight || '670', 10);
            const windowName = tile.dataset.windowName || 'addMeasurementData';
            fsPopup(width, height, url, windowName, null);
        },
        'templateFlowsheet.openGraph': (button) => {
            const url = button.dataset.graphUrl;
            if (url) {
                window.open(url);
            }
        },
        'templateFlowsheet.submitLinkForm': (link, event) => {
            event.preventDefault();
            const form = link.closest('form');
            if (form) {
                form.submit();
            }
        }
    });
}());
