/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    let settings = {
        contextPath: '',
        listUrl: '',
        editUrlPrefix: '',
        demographicUrlPrefix: '',
        noteGetUrl: '',
        noteSaveUrl: '',
        saveViewUrl: '',
        dataTablesLanguageUrl: '',
        flatpickrLocale: 'en',
        refreshChannelScope: 'all',
        multisitesEnabled: false,
        selectedAssignedTo: '',
        siteProviders: {},
        completeAction: 'CompleteTicklers',
        deleteAction: 'DeleteTicklers',
        messages: {}
    };
    let ticklerResultsTable = null;
    let ticklerComments = {};
    let ticklerFromPicker = null;
    let ticklerToPicker = null;
    let ticklerChannel = null;

    function msg(key) {
        return (settings.messages && settings.messages[key]) || '';
    }

    function escapeHtml(text) {
        if (!text) {
            return '';
        }
        return String(text)
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    function encodeUrlParam(value) {
        return encodeURIComponent(value).replace(/'/g, '%27');
    }

    function buildAttachmentLink(link, row) {
        if (link.restricted) {
            return ' <i class="fas fa-paperclip text-muted attachment-restricted" title="'
                + escapeHtml(msg('attachmentRestricted')) + '"></i>';
        }
        const ctx = settings.contextPath;
        const tableName = link.tableName;
        const encodedId = encodeUrlParam(link.tableId);
        let url = '';
        if (tableName === 'MDS') {
            url = ctx + '/oscarMDS/ViewSegmentDisplay?segmentID=' + encodedId;
        } else if (tableName === 'CML') {
            url = ctx + '/lab/CA/ON/ViewCMLDisplay?segmentID=' + encodedId;
        } else if (tableName === 'HL7') {
            url = ctx + '/lab/CA/ALL/ViewLabDisplay?segmentID=' + encodedId;
        } else if (tableName === 'DOC' || tableName === 'document') {
            url = ctx + '/documentManager/ManageDocumentDisplay?doc_no=' + encodedId;
        } else if (tableName === 'HRM') {
            url = ctx + '/hospitalReportManager/Display?id=' + encodedId + '&segmentID=' + encodedId;
        } else if (tableName === 'EFORM') {
            url = ctx + '/eform/efmshowform_data?fdid=' + encodedId;
        } else if (tableName === 'FORM') {
            if (!link.formName) {
                return ' <i class="fas fa-paperclip" title="' + escapeHtml(msg('tooltipViewAttachment')) + '"></i>';
            }
            url = ctx + '/form/forwardshortcutname?formname=' + encodeUrlParam(link.formName)
                + '&demographic_no=' + encodeUrlParam(row.demographicNo) + '&formId=' + encodedId;
        } else {
            url = ctx + '/lab/CA/BC/ViewLabDisplay?segmentID=' + encodedId;
        }
        return ' <a title="' + escapeHtml(msg('tooltipViewAttachment')) + '" href="' + escapeHtml(url)
            + '" data-on-click="open-window" data-window="labreport" data-window-size="960x660">'
            + '<i class="fas fa-paperclip"></i></a>';
    }

    function syncStatusActions(dtSettings) {
        const statusEl = document.getElementById('ticklerview');
        const status = (statusEl && statusEl.value) || 'A';
        const request = dtSettings && dtSettings.oAjaxData;
        const response = dtSettings && dtSettings.json;
        const ready = request && response && !response.error && !response.sError
            && Number(response.draw) === dtSettings.iDraw
            && Number(request.draw) === dtSettings.iDraw && request.status === status;
        document.querySelectorAll('.status-action-live').forEach(function (button) {
            button.hidden = !ready || status === 'D';
        });
    }

    function populateSiteProviders(selectEl) {
        if (!selectEl || !selectEl.form || !selectEl.form.assignedTo) {
            return;
        }
        const target = selectEl.form.assignedTo;
        target.replaceChildren();
        if (selectEl.value === 'none') {
            return;
        }
        const list = (settings.siteProviders && settings.siteProviders[selectEl.value]) || [];
        list.forEach(function (provider) {
            const option = document.createElement('option');
            option.value = provider.providerNo;
            option.textContent = provider.lastName + ', ' + provider.firstName;
            target.appendChild(option);
        });
    }

    function initDataTable() {
        const savedPageLength = localStorage.getItem('ticklerPageLength');
        const parsedPageLength = savedPageLength ? parseInt(savedPageLength, 10) : 50;
        const initialPageLength = [25, 50, 100].indexOf(parsedPageLength) !== -1 ? parsedPageLength : 50;

        ticklerResultsTable = jQuery('#ticklerResults').DataTable({
            serverSide: true,
            processing: true,
            searching: true,
            lengthMenu: [[25, 50, 100, -1], [25, 50, 100, msg('allLabs')]],
            pageLength: initialPageLength,
            order: [[4, 'desc']],
            language: {
                url: settings.dataTablesLanguageUrl
            },
            ajax: {
                url: settings.listUrl,
                type: 'GET',
                error: function (xhr, error, thrown) {
                    syncStatusActions();
                    console.error('[ticklerMain] DataTables AJAX error (HTTP ' + xhr.status + '):', error, thrown);
                    const alertBox = document.createElement('div');
                    alertBox.className = 'alert alert-danger alert-dismissible';
                    alertBox.textContent = msg('errorLoadFailed') + ' (HTTP ' + xhr.status + ')';
                    const wrapper = document.getElementById('ticklerResults_wrapper');
                    if (wrapper) {
                        wrapper.prepend(alertBox);
                    }
                },
                data: function (d) {
                    syncStatusActions();
                    d.status = document.getElementById('ticklerview').value || 'A';
                    d.provider = document.getElementById('providerview') ? document.getElementById('providerview').value : '';
                    d.assignee = document.getElementById('assignedTo') ? document.getElementById('assignedTo').value : '';
                    d.mrp = document.getElementById('mrpview') ? document.getElementById('mrpview').value : '';
                    d.startDate = document.getElementById('xml_vdate') ? document.getElementById('xml_vdate').value : '';
                    d.endDate = document.getElementById('xml_appointment_date') ? document.getElementById('xml_appointment_date').value : '';
                    d.demographicNo = (document.querySelector('input[name=demoview]') || {}).value || '';
                    if (d.provider === 'all') d.provider = '';
                    if (d.assignee === 'all') d.assignee = '';
                    if (d.mrp === 'all') d.mrp = '';
                    if (d.demographicNo === '0') d.demographicNo = '';
                },
                dataSrc: function (json) {
                    ticklerComments = json.comments || {};
                    return json.data;
                }
            },
            columns: [
                {
                    data: 'id',
                    orderable: false,
                    render: function (data, _type, row) {
                        return '<input type="checkbox" name="checkbox" value="' + escapeHtml(String(data))
                            + '" data-rendered-status="' + escapeHtml(String((row && row.status) || '')) + '" class="noprint">';
                    }
                },
                {
                    data: 'id',
                    orderable: false,
                    render: function (data) {
                        return '<button type="button" class="plain-button" title="' + escapeHtml(msg('tooltipEdit'))
                            + '" data-on-click="tickler.openEdit" data-tickler-no="' + escapeHtml(encodeURIComponent(data))
                            + '"><span class="fas fa-pencil-alt"></span></button>';
                    }
                },
                {
                    data: null,
                    orderable: false,
                    render: function (data) {
                        const name = escapeHtml(data.demographicName || 'N/A');
                        const url = settings.demographicUrlPrefix + encodeUrlParam(data.demographicNo);
                        return '<a class="nav-link" href="' + escapeHtml(url)
                            + '" data-on-click="open-window" data-window="attachment" data-window-size="800x600">'
                            + name + '</a>';
                    }
                },
                {
                    data: 'creatorName',
                    orderable: false,
                    render: function (data) {
                        return escapeHtml(data || 'N/A');
                    }
                },
                {
                    data: 'serviceDate',
                    render: function (data) {
                        return escapeHtml(data || '');
                    }
                },
                {
                    data: 'createDate',
                    orderable: false,
                    render: function (data) {
                        return escapeHtml(data || '');
                    }
                },
                {
                    data: 'priority',
                    render: function (data) {
                        return escapeHtml(data || 'Normal');
                    }
                },
                {
                    data: 'assigneeName',
                    orderable: false,
                    render: function (data) {
                        return escapeHtml(data || 'N/A');
                    }
                },
                {
                    data: 'statusDesc',
                    orderable: false,
                    render: function (data) {
                        return escapeHtml(data || '');
                    }
                },
                {
                    data: null,
                    orderable: false,
                    render: function (data) {
                        let html = '<span class="tickler-pre-wrap">' + escapeHtml(data.message || '') + '</span>';
                        if (data.links && data.links.length > 0) {
                            for (let i = 0; i < data.links.length; i++) {
                                html += buildAttachmentLink(data.links[i], data);
                            }
                        }
                        return html;
                    }
                },
                {
                    data: null,
                    orderable: false,
                    render: function (data) {
                        return '<button type="button" class="plain-button noteDialogLink noprint" '
                            + 'data-on-click="tickler.openNote" data-demographic-no="'
                            + escapeHtml(String(data.demographicNo)) + '" data-tickler-no="'
                            + escapeHtml(String(data.id)) + '" title="' + escapeHtml(msg('tooltipAddNote'))
                            + '"><span class="fas fa-comment"></span></button>';
                    }
                }
            ],
            createdRow: function (row, data) {
                if (data.warning) {
                    row.classList.add('error');
                }
            },
            drawCallback: function (dtSettings) {
                const api = this.api();
                const rows = api.rows({page: 'current'}).nodes();
                api.rows({page: 'current'}).data().each(function (data, i) {
                    const list = ticklerComments[String(data.id)];
                    if (!list) {
                        return;
                    }
                    let commentRows = '';
                    for (let c = 0; c < list.length; c++) {
                        const cm = list[c];
                        commentRows += '<tr class="comment-row">';
                        commentRows += '<td></td><td></td>';
                        commentRows += '<td>' + escapeHtml(data.demographicName || '') + '</td>';
                        commentRows += '<td>' + escapeHtml(cm.providerName || '') + '</td>';
                        commentRows += '<td>' + escapeHtml(data.serviceDate || '') + '</td>';
                        commentRows += '<td>' + escapeHtml(cm.updateDate || '') + '</td>';
                        commentRows += '<td>' + escapeHtml(data.priority || '') + '</td>';
                        commentRows += '<td></td><td></td>';
                        commentRows += '<td class="tickler-pre-wrap">' + escapeHtml(cm.message || '') + '</td>';
                        commentRows += '<td></td>';
                        commentRows += '</tr>';
                    }
                    jQuery(rows).eq(i).after(commentRows);
                });
                localStorage.setItem('ticklerPageLength', api.page.len());
                syncStatusActions(dtSettings);
            }
        });

        const statusSelect = document.getElementById('ticklerview');
        if (statusSelect) {
            statusSelect.addEventListener('change', function () {
                syncStatusActions();
                ticklerResultsTable.ajax.reload();
            });
        }
        syncStatusActions();
    }

    function initDatePickers() {
        const fromEl = document.getElementById('xml_vdate');
        const toEl = document.getElementById('xml_appointment_date');
        if (!fromEl || !toEl || !window.flatpickr) {
            return;
        }
        const fromOptions = {
            dateFormat: 'Y-m-d',
            allowInput: true,
            onChange: syncFrom,
            onClose: syncFrom
        };
        const toOptions = {
            dateFormat: 'Y-m-d',
            allowInput: true,
            onChange: syncTo,
            onClose: syncTo
        };
        if (settings.flatpickrLocale !== 'en' && window.flatpickr.l10ns && window.flatpickr.l10ns[settings.flatpickrLocale]) {
            fromOptions.locale = settings.flatpickrLocale;
            toOptions.locale = settings.flatpickrLocale;
        }
        ticklerFromPicker = window.flatpickr(fromEl, fromOptions);
        ticklerToPicker = window.flatpickr(toEl, toOptions);

        function syncFrom(_selectedDates, _dateStr, instance) {
            const fromDate = instance.selectedDates[0];
            const toDate = ticklerToPicker.selectedDates[0];
            if (fromDate) {
                ticklerToPicker.set('minDate', fromDate);
                if (toDate && toDate < fromDate) {
                    ticklerToPicker.setDate(fromDate, true);
                }
            } else {
                ticklerToPicker.set('minDate', null);
            }
        }

        function syncTo(_selectedDates, _dateStr, instance) {
            const toDate = instance.selectedDates[0];
            const fromDate = ticklerFromPicker.selectedDates[0];
            if (toDate) {
                ticklerFromPicker.set('maxDate', toDate);
                if (fromDate && fromDate > toDate) {
                    ticklerFromPicker.setDate(toDate, true);
                }
            } else {
                ticklerFromPicker.set('maxDate', null);
            }
        }
    }

    function reloadTicklerList() {
        if (ticklerResultsTable) {
            ticklerResultsTable.ajax.reload(null, false);
        } else {
            window.location.reload();
        }
    }

    function openTicklerChannel() {
        try {
            ticklerChannel = new BroadcastChannel('carlos_tickler_refresh_' + settings.refreshChannelScope);
            ticklerChannel.onmessage = function (event) {
                const data = event.data;
                if (data && (data === 'refresh' || data.action === 'refresh')) {
                    reloadTicklerList();
                }
            };
            ticklerChannel.onmessageerror = function (event) {
                console.error('[ticklerMain] BroadcastChannel message deserialization error:', event);
            };
        } catch (e) {
            console.warn('[ticklerMain] BroadcastChannel not available:', e);
        }
    }

    async function openNoteDialog(demographicNo, ticklerNo) {
        document.getElementById('tickler_note_demographicNo').value = demographicNo;
        document.getElementById('tickler_note_ticklerNo').value = ticklerNo;
        resetTicklerNoteFields();
        try {
            const url = settings.noteGetUrl + '?ticklerNo=' + encodeURIComponent(ticklerNo);
            const data = await (await carlosPage.get(url)).json();
            applyTicklerNoteFields(data, settings.contextPath);
            jQuery('#note-form').dialog('open');
        } catch (error) {
            console.error('[ticklerMain] Failed to load note for dialog (HTTP ' + (error.status || 0) + '):', error.message);
            alert(msg('errorNoteLoadFailed'));
        }
    }

    async function saveNoteDialog() {
        const showFailure = function () {
            alert(msg('errorNoteSaveFailed'));
        };
        try {
            await carlosPage.send(settings.noteSaveUrl, {
                noteId: document.getElementById('tickler_note_noteId').value,
                value: document.getElementById('tickler_note').value,
                demographicNo: document.getElementById('tickler_note_demographicNo').value,
                ticklerNo: document.getElementById('tickler_note_ticklerNo').value
            });
            jQuery('#note-form').dialog('close');
        } catch (error) {
            console.error('[ticklerMain] Failed to save note (HTTP ' + (error.status || 0) + '):', error.message);
            if (error && error.status === 409) {
                reloadTicklerNoteAfterConflict(settings.contextPath, showFailure);
            } else {
                showFailure();
            }
        }
    }

    async function saveView() {
        const button = document.getElementById('saveViewButton');
        try {
            await carlosPage.send(settings.saveViewUrl, {
                view_name: 'tickler',
                ticklerview: document.getElementById('ticklerview').value,
                providerview: document.getElementById('providerview').value,
                assignedTo: document.getElementById('assignedTo').value,
                mrpview: document.getElementById('mrpview').value
            });
            if (button) {
                button.classList.add('btn-success');
                button.classList.remove('btn-primary');
            }
        } catch (error) {
            console.error('[ticklerMain] saveView failed (HTTP ' + (error.status || 0) + '):', error.message);
            if (button) {
                button.classList.add('btn-danger');
                button.classList.remove('btn-primary');
                button.title = msg('errorSaveViewFailed');
            }
        }
    }

    function setAllBoxes(checked) {
        const form = document.ticklerform;
        if (!form) {
            return;
        }
        for (const el of form.elements) {
            if (el.name === 'checkbox') {
                el.checked = checked;
            }
        }
    }

    function confirmDeleteSelected() {
        const form = document.ticklerform;
        if (!form) {
            return true;
        }
        for (const el of form.elements) {
            if (el.name === 'checkbox' && el.checked) {
                return confirm(msg('confirmDelete'));
            }
        }
        return true;
    }

    function autoResizeNote(textarea) {
        textarea.style.height = '';
        textarea.style.height = textarea.scrollHeight + 'px';
    }

    carlosPage.start('tickler.main', function (root) {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        if (settings.multisitesEnabled && settings.selectedAssignedTo) {
            const siteEl = document.getElementById('site');
            const assignedEl = document.getElementById('assignedTo');
            if (siteEl && assignedEl) {
                populateSiteProviders(siteEl);
                assignedEl.value = settings.selectedAssignedTo;
            }
        }
        jQuery('#note-form').dialog({
            autoOpen: false,
            height: 200,
            width: 450,
            modal: true
        });
        initDatePickers();
        initDataTable();
        openTicklerChannel();
        window.addEventListener('pagehide', function () {
            if (ticklerChannel) {
                ticklerChannel.close();
                ticklerChannel = null;
            }
        });
        window.addEventListener('pageshow', function (event) {
            if (event.persisted && !ticklerChannel) {
                openTicklerChannel();
                reloadTicklerList();
            }
        });
    });

    carlosPage.on('click', {
        'tickler.allYear': function (link, event) {
            event.preventDefault();
            if (ticklerToPicker) {
                ticklerToPicker.setDate('8888-12-31', true);
            } else if (document.serviceform && document.serviceform.xml_appointment_date) {
                document.serviceform.xml_appointment_date.value = '8888-12-31';
            }
            if (ticklerFromPicker) {
                ticklerFromPicker.setDate('1900-01-01', true);
            } else if (document.serviceform && document.serviceform.xml_vdate) {
                document.serviceform.xml_vdate.value = '1900-01-01';
            }
        },
        'tickler.search': function (_button, event) {
            event.preventDefault();
            if (ticklerResultsTable) {
                ticklerResultsTable.ajax.reload();
            }
        },
        'tickler.saveView': function () {
            saveView();
        },
        'tickler.checkAll': function () {
            setAllBoxes(true);
        },
        'tickler.clearAll': function () {
            setAllBoxes(false);
        },
        'tickler.completeSelected': function () {
            const form = document.forms.ticklerform;
            form.action = settings.completeAction;
            form.submit();
        },
        'tickler.deleteSelected': function () {
            if (!confirmDeleteSelected()) {
                return;
            }
            const form = document.forms.ticklerform;
            form.action = settings.deleteAction;
            form.submit();
        },
        'tickler.openEdit': function (button) {
            window.open(settings.editUrlPrefix + button.dataset.ticklerNo, 'edit_tickler', 'width=800,height=650');
            const icon = button.querySelector('span');
            if (icon) {
                icon.classList.remove('fa-pencil-alt');
                icon.classList.add('fa-check', 'tickler-edit-opened');
            }
        },
        'tickler.openPopup': function (button) {
            const [width, height] = (button.dataset.windowSize || '800x500').split('x');
            const props = 'height=' + height + ',width=' + width
                + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes';
            const popup = window.open(button.dataset.url, 'attachment', props);
            if (popup && popup.opener == null) {
                popup.opener = window;
            }
        },
        'tickler.back': function () {
            try {
                const opener = carlosPage.opener();
                if (opener) {
                    opener.location.reload();
                    window.close();
                } else if (window.history.length > 1) {
                    window.history.back();
                } else {
                    window.close();
                }
            } catch (_e) {
                window.history.back();
            }
        },
        'tickler.openNote': function (button) {
            openNoteDialog(button.dataset.demographicNo, button.dataset.ticklerNo);
        },
        'tickler.saveNote': function () {
            saveNoteDialog();
        },
        'tickler.closeNote': function () {
            jQuery('#note-form').dialog('close');
        },
        'tickler.openNoteHistory': function (link, event) {
            event.preventDefault();
            const url = link.dataset.historyUrl;
            if (url) {
                window.open(url);
            }
        }
    });

    carlosPage.on('change', {
        'tickler.changeSite': function (select) {
            populateSiteProviders(select);
        }
    });

    carlosPage.on('submit', {
        'tickler.blockImplicitSubmit': function (_form, event) {
            event.preventDefault();
        }
    });

    carlosPage.on('input', {
        'tickler.autoResizeNote': autoResizeNote
    });

    carlosPage.on('focus', {
        'tickler.autoResizeNote': autoResizeNote
    });
}());
