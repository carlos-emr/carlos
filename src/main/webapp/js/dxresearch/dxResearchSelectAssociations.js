/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from dxResearchSelectAssociations.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = null;
    let statusOutput = null;

    function createCell(tag, text, colSpan) {
        const cell = document.createElement(tag);
        if (colSpan) {
            cell.colSpan = colSpan;
        }
        cell.textContent = text == null ? '' : String(text);
        return cell;
    }

    function showStatus(text) {
        if (statusOutput) {
            statusOutput.textContent = text || '';
        }
    }

    /** Fetches all associations via JSON and renders them in the #associations table. */
    async function populateListOfAssociations() {
        const table = document.getElementById('associations');
        if (!table || !settings) {
            return;
        }
        const thead = document.createElement('thead');
        const groupRow = document.createElement('tr');
        groupRow.append(
            createCell('th', settings.i18nIssueList, 3),
            createCell('th', settings.i18nDiseaseRegistry, 3)
        );
        const colRow = document.createElement('tr');
        colRow.append(
            createCell('th', settings.i18nCodeType),
            createCell('th', settings.i18nCode),
            createCell('th', settings.i18nDescription),
            createCell('th', settings.i18nCodeType),
            createCell('th', settings.i18nCode),
            createCell('th', settings.i18nDescription)
        );
        thead.append(groupRow, colRow);
        const tbody = document.createElement('tbody');
        table.replaceChildren(thead, tbody);

        try {
            showStatus('');
            const data = await (await carlosPage.get(settings.listUrl)).json();
            if (!Array.isArray(data)) {
                return;
            }
            for (const row of data) {
                const tr = document.createElement('tr');
                tr.append(
                    createCell('td', row.codeType),
                    createCell('td', row.code),
                    createCell('td', row.description),
                    createCell('td', row.dxCodeType),
                    createCell('td', row.dxCode),
                    createCell('td', row.dxDescription)
                );
                tbody.append(tr);
            }
        } catch {
            showStatus(settings.i18nLoadError);
        }
    }

    carlosPage.start('dx-associations', (container) => {
        settings = container.dataset;
        statusOutput = container.querySelector('output[role="status"]');
        window.focus();
        window.resizeTo(850, 650);
        populateListOfAssociations();
    });

    carlosPage.on('click', {
        'dx-associations.clear': async () => {
            if (!settings || !confirm(settings.i18nConfirmClear)) {
                return;
            }
            try {
                showStatus('');
                await carlosPage.send(settings.clearUrl, {});
                await populateListOfAssociations();
            } catch {
                showStatus(settings.i18nActionError);
            }
        },
        'dx-associations.export': () => {
            if (settings && settings.exportUrl) {
                window.open(settings.exportUrl);
            }
        },
        'dx-associations.automatch': async () => {
            if (!settings || !confirm(settings.i18nConfirmAutomatch)) {
                return;
            }
            try {
                showStatus('');
                const data = await (await carlosPage.send(settings.rebuildUrl, {})).json();
                alert(settings.i18nAutomatchResult + ' ' + data.recordsAdded + '.');
            } catch {
                showStatus(settings.i18nActionError);
            }
        }
    });
}());
