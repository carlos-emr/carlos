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
 * Modifications by CARLOS Contributors, 2026: derived from eformReportTool.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let contextPath = '';
    let labels = {};

    function fetchEFormsAndOpenDialog() {
        jQuery.getJSON(contextPath + '/ws/rs/forms/allEForms', {}, function (xml) {
            const $select = $('#eformReportToolEformId');
            $select.empty();
            if (xml && Array.isArray(xml.content)) {
                for (let x = 0; x < xml.content.length; x++) {
                    const form = xml.content[x];
                    if (!form) {
                        continue;
                    }
                    $select.append(
                        $('<option>')
                            .val(form.id != null ? form.id : '')
                            .text(form.formName != null ? form.formName : '')
                    );
                }
            }
            $('#new-report').dialog('open');
        });
    }

    function populate(eftId) {
        $.ajax({
            url: contextPath + '/ws/rs/reporting/eformReportTool/populate',
            type: 'POST',
            data: JSON.stringify({id: eftId}),
            contentType: 'application/json; charset=utf-8',
            dataType: 'json',
            success: function () {
                listReports();
            },
            error: function (xhr, status, error) {
                alert('Error: ' + error + '\nHTTP Status: ' + xhr.status);
            }
        });
    }

    function markLatest(eftId) {
        $.ajax({
            url: contextPath + '/ws/rs/reporting/eformReportTool/markLatest',
            type: 'POST',
            data: JSON.stringify({id: eftId}),
            contentType: 'application/json; charset=utf-8',
            dataType: 'json',
            success: function () {
                listReports();
            },
            error: function (xhr, status, error) {
                alert('Error: ' + error + '\nHTTP Status: ' + xhr.status);
            }
        });
    }

    function removeItem(eftId) {
        if (confirm(labels.confirmDelete)) {
            $.ajax({
                url: contextPath + '/ws/rs/reporting/eformReportTool/remove',
                type: 'POST',
                data: JSON.stringify({id: eftId}),
                contentType: 'application/json; charset=utf-8',
                dataType: 'json',
                success: function () {
                    listReports();
                },
                error: function (xhr, status, error) {
                    alert('Error: ' + error + '\nHTTP Status: ' + xhr.status);
                }
            });
        }
    }

    function listReports() {
        $.ajax({
            url: contextPath + '/ws/rs/reporting/eformReportTool/list',
            type: 'GET',
            dataType: 'json',
            success: function (data) {
                const $tbody = $('#listTable tbody');
                $tbody.empty();
                const removeLabel = '(' + labels.remove + ')';
                const populateLabel = '(' + labels.populate + ')';
                const markLatestLabel = '(' + labels.markLatest + ')';

                if (data && Array.isArray(data.content)) {
                    for (let x = 0; x < data.content.length; x++) {
                        const e = data.content[x];
                        if (!e) {
                            continue;
                        }
                        const dateLastPopulated = e.dateLastPopulated != null ? String(new Date(e.dateLastPopulated)) : '';
                        const expiryDate = e.expiryDate != null ? String(new Date(e.expiryDate)) : '';
                        const dateCreated = e.dateCreated != null ? String(new Date(e.dateCreated)) : '';

                        const $tr = $('<tr>');
                        const $actionsTd = $('<td>');
                        $actionsTd.append(
                            $('<button>').attr('type', 'button').addClass('link-button')
                                .text(removeLabel)
                                .on('click', function () { removeItem(e.id); })
                        );
                        $actionsTd.append('\u00a0');
                        $actionsTd.append(
                            $('<button>').attr('type', 'button').addClass('link-button')
                                .text(populateLabel)
                                .on('click', function () { populate(e.id); })
                        );
                        $actionsTd.append('\u00a0');
                        $actionsTd.append(
                            $('<button>').attr('type', 'button').addClass('link-button')
                                .text(markLatestLabel)
                                .on('click', function () { markLatest(e.id); })
                        );
                        $tr.append($actionsTd);
                        $tr.append($('<td>').text(e.name != null ? e.name : ''));
                        $tr.append($('<td>').text(e.tableName != null ? e.tableName : ''));
                        $tr.append($('<td>').text(e.eformName != null ? e.eformName : ''));
                        $tr.append($('<td>').text(dateCreated));
                        $tr.append($('<td>').text(expiryDate));
                        $tr.append($('<td>').text(dateLastPopulated));
                        $tr.append($('<td>').text(e.latestMarked != null ? String(e.latestMarked) : ''));
                        $tr.append($('<td>').text(e.numRecordsInTable != null ? String(e.numRecordsInTable) : ''));
                        $tbody.append($tr);
                    }
                }
            },
            error: function (xhr, status, error) {
                alert('Error: ' + error + '\nHTTP Status: ' + xhr.status);
            }
        });
    }

    carlosPage.start('admin.eformReportTool', function (root) {
        contextPath = root.dataset.contextPath || '';
        labels = {
            remove: root.dataset.removeLabel || '',
            populate: root.dataset.populateLabel || '',
            markLatest: root.dataset.markLatestLabel || '',
            save: root.dataset.saveLabel || '',
            cancel: root.dataset.cancelLabel || '',
            confirmDelete: root.dataset.confirmDelete || ''
        };

        flatpickr('#eformExpiryDate', {dateFormat: 'Y-m-d', allowInput: true});
        listReports();

        $('#btnAdd').on('click', function () {
            fetchEFormsAndOpenDialog();
        });

        const dialogButtons = {};
        dialogButtons[labels.save] = {
            class: 'btn btn-primary',
            text: labels.save,
            click: function () {
                const payload = {
                    name: $('#eformReportToolName').val(),
                    eformId: $('#eformReportToolEformId').val()
                };
                const expiryVal = $('#eformExpiryDate').val();
                if (expiryVal != null && expiryVal.length > 0) {
                    payload.expiryDateString = expiryVal;
                }

                $.ajax({
                    url: contextPath + '/ws/rs/reporting/eformReportTool/add',
                    type: 'POST',
                    data: JSON.stringify(payload),
                    contentType: 'application/json; charset=utf-8',
                    dataType: 'json',
                    success: function () {
                        listReports();
                    },
                    error: function (xhr, status, error) {
                        alert('Error: ' + error + '\nHTTP Status: ' + xhr.status);
                    }
                });

                $(this).dialog('close');
            }
        };
        dialogButtons[labels.cancel] = {
            class: 'btn',
            text: labels.cancel,
            click: function () {
                $(this).dialog('close');
            }
        };

        $('#new-report').dialog({
            autoOpen: false,
            height: 450,
            width: 800,
            modal: true,
            buttons: dialogButtons,
            close: function () {
            }
        });
    });
}());
