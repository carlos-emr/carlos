/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONStatus.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let providerOhipMap = {};
    let siteProviders = {};
    let selectedSite = '';
    let selectedProvider = '';
    let updateStatusUrl = '';
    let isChecked = false;
    let isFiltered = false;

    function parseJson(raw, fallback) {
        if (!raw) {
            return fallback;
        }
        try {
            return JSON.parse(raw);
        } catch (err) {
            return fallback;
        }
    }

    function navColourSwap(navId, num) {
        for (let i = 0; i < num; i++) {
            const nav = document.getElementById('A' + i);
            if (!nav) {
                continue;
            }
            nav.style.color = navId === nav.id ? 'red' : '#645FCD';
        }
    }

    function popupPage(height, width, url) {
        const windowProps = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open('' + url, 'billcorrection', windowProps);
        if (popup !== null) {
            if (popup.opener === null) {
                popup.opener = window;
            }
            popup.focus();
        }
        return popup;
    }

    function checkAllBillTypes(state) {
        const boxes = document.serviceform ? document.serviceform.billType : [];
        for (let x = 0; x < boxes.length; x++) {
            boxes[x].checked = state;
        }
    }

    function changeProvider(shouldSubmit) {
        const form = document.serviceform;
        if (!form || !form.providerview) {
            return;
        }
        const index = form.providerview.selectedIndex;
        if (index < 0) {
            return;
        }
        const providerNo = form.providerview[index].value;
        const ohip = Object.hasOwn(providerOhipMap, providerNo) ? providerOhipMap[providerNo] : null;
        if (ohip !== null && ohip !== undefined) {
            form.provider_ohipNo.value = ohip;
            if (shouldSubmit) {
                const start = document.getElementById('xml_vdate');
                const end = document.getElementById('xml_appointment_date');
                if (start && end && start.value.length > 0 && end.value.length > 0) {
                    form.submit();
                }
            }
            return;
        }
        form.provider_ohipNo.value = '';
        if (shouldSubmit) {
            form.submit();
        }
    }

    function changeSite(sel) {
        if (!sel || !sel.form || !sel.form.providerview) {
            return;
        }
        const providerSelect = sel.form.providerview;
        providerSelect.innerHTML = '';
        if (sel.value !== 'none') {
            const placeholder = document.createElement('option');
            placeholder.value = 'none';
            placeholder.textContent = '---select provider---';
            providerSelect.appendChild(placeholder);
            (Object.hasOwn(siteProviders, sel.value) ? siteProviders[sel.value] : []).forEach(function (provider) {
                const option = document.createElement('option');
                option.value = provider.value;
                option.textContent = provider.text;
                providerSelect.appendChild(option);
            });
        }
        if (sel.selectedIndex >= 0) {
            sel.style.backgroundColor = sel.options[sel.selectedIndex].style.backgroundColor;
        }
        if (sel.value === selectedSite && document.serviceform.provider_ohipNo.value !== '') {
            sel.form.providerview.value = selectedProvider;
        }
        changeProvider(false);
    }

    function submitForm() {
        // The address that answers with the PDF takes only POST, since each print stamps a
        // "Printed" note on the bill (#7154 F8), and at most data-max-invoices invoices; the
        // server refuses a longer list too (F6).
        const form = document.invoiceForm;
        const selected = form.querySelectorAll('input[name="invoiceAction"]:checked').length;
        if (selected > Number(form.dataset.maxInvoices)) {
            window.alert(form.dataset.tooManyMessage);
            return;
        }
        form.submit();
    }

    function checkAll(group) {
        // A one-invoice list gives a single element, not a collection, and an empty list gives none.
        const boxes = !group ? [] : (group.length === undefined ? [group] : group);
        for (let i = 0; i < boxes.length; i++) {
            boxes[i].checked = !isChecked;
        }
        isChecked = !isChecked;
    }

    function updateSort(name) {
        const sortNameEl = document.getElementById('sortName');
        const sortOrderEl = document.getElementById('sortOrder');
        let sortName = sortNameEl.value;
        let sortOrder = sortOrderEl.value;

        if (sortName !== name) {
            sortName = name;
            sortOrder = 'asc';
        } else if (sortOrder === 'asc') {
            sortOrder = 'desc';
        } else {
            sortOrder = 'asc';
        }

        sortNameEl.value = sortName;
        sortOrderEl.value = sortOrder;
        document.serviceform.submit();
    }

    function filterChecked() {
        isFiltered = !isFiltered;
        const rows = document.getElementsByName('BillingErrorRow');
        for (let i = 0; i < rows.length; i++) {
            const rowId = rows[i].id.split('_')[1];
            const statusBox = document.getElementById('status' + rowId);
            if (statusBox && statusBox.checked) {
                rows[i].style.display = isFiltered ? 'none' : '';
            }
        }
    }

    async function updateErStatus(idNum) {
        const box = document.getElementById('status' + idNum);
        if (!box || box.disabled) {
            return;
        }
        const checked = box.checked;
        box.disabled = true;

        function failed() {
            box.checked = !checked;
            box.disabled = false;
            window.alert('Could not confirm the status update. Reload the report to check the saved status.');
        }

        try {
            const answer = await window.carlosPage.send(updateStatusUrl, {
                id: idNum,
                val: checked ? 'Y' : 'N'
            });
            const body = await answer.text();
            if (body === (checked ? 'checked' : 'uncheck')) {
                box.disabled = false;
            } else {
                failed();
            }
        } catch (err) {
            failed();
        }
    }

    window.carlosPage.start('billing.status', function (root) {
        providerOhipMap = parseJson(root.dataset.providerOhipMap, {});
        siteProviders = parseJson(root.dataset.siteProvidersMap, {});
        selectedSite = root.dataset.selectedSite || '';
        selectedProvider = root.dataset.selectedProvider || '';
        updateStatusUrl = root.dataset.updateStatusUrl || '';
        const dtLanguageUrl = root.dataset.dtLanguageUrl || '';

        if (typeof window.flatpickr === 'function') {
            window.flatpickr('#xml_vdate', { dateFormat: 'Y-m-d', allowInput: true });
            window.flatpickr('#xml_appointment_date', { dateFormat: 'Y-m-d', allowInput: true });
            window.flatpickr('#paymentStartDate', { dateFormat: 'Y-m-d', allowInput: true });
            window.flatpickr('#paymentEndDate', { dateFormat: 'Y-m-d', allowInput: true });
        }

        const siteSelect = root.querySelector('#site');
        if (siteSelect && selectedProvider) {
            changeSite(siteSelect);
        }

        if (typeof window.jQuery === 'function') {
            const rejectTbl = root.querySelector('#rejectTbl');
            if (rejectTbl) {
                window.jQuery(rejectTbl).DataTable({
                    bPaginate: false,
                    order: [],
                    language: { url: dtLanguageUrl }
                });
            }
            const bListTable = root.querySelector('#bListTable');
            if (bListTable) {
                window.jQuery(bListTable).DataTable({
                    bPaginate: false,
                    order: [],
                    language: { url: dtLanguageUrl }
                });
            }
        }
    });

    window.carlosPage.on('submit', {
        'billing.status.showSpinner': function () {
            if (typeof window.ShowSpin === 'function') {
                window.ShowSpin(true);
            }
        }
    });

    window.carlosPage.on('change', {
        'billing.status.changeSite': function (select) {
            changeSite(select);
        },
        'billing.status.changeProvider': function (select) {
            changeProvider(select.dataset.autoSubmit === 'true');
        }
    });

    window.carlosPage.on('click', {
        'billing.status.changeStatus': function () {
            if (document.serviceform && document.serviceform.billTypeAll) {
                checkAllBillTypes(document.serviceform.billTypeAll.checked);
            }
        },
        'billing.status.fillEndDate': function (button) {
            if (document.serviceform && document.serviceform.xml_appointment_date) {
                document.serviceform.xml_appointment_date.value = button.dataset.date || '';
            }
        },
        'billing.status.filterChecked': function () {
            filterChecked();
        },
        'billing.status.updateErStatus': function (checkbox) {
            updateErStatus(checkbox.dataset.rowId || '');
        },
        'billing.status.updateSort': function (button) {
            updateSort(button.dataset.sort || '');
        },
        'billing.status.checkAll': function () {
            checkAll(document.invoiceForm ? document.invoiceForm.invoiceAction : undefined);
        },
        'billing.status.openReportLink': function (link, event) {
            if (event.button !== 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) {
                return;
            }
            const width = Number(link.dataset.width || '700');
            if (!popupPage(800, width, link.href)) {
                return;
            }
            event.preventDefault();
            if (link.dataset.rowCount !== undefined) {
                navColourSwap(link.id, Number(link.dataset.rowCount));
            }
        },
        'billing.status.submitPrint': function () {
            submitForm();
        },
        'billing.status.exportExcel': function (link, event) {
            if (!window.TableExport || !window.TableExport.excel(link, 'bListTable', 'CARLOS Invoices')) {
                event.preventDefault();
            }
        },
        'billing.status.exportCsv': function (link, event) {
            if (!window.TableExport || !window.TableExport.csv(link, 'bListTable')) {
                event.preventDefault();
            }
        }
    });
}());
