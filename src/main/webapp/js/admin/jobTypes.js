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
 *
 * Modifications by CARLOS Contributors, 2026: derived from admin/jobTypes.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let contextPath = '';
    let jobTypesSaveLabel = '';
    let jobTypesCancelLabel = '';
    let jobTypesSaveErrorLabel = '';
    let jobTypesSaveUnconfirmedLabel = '';
    let jobTypesLoadErrorLabel = '';

    let jobTypeTable;
    let jobTypeRefreshGeneration = 0;
    let jobTypeSavePending = false;
    let jobTypeSaveEditorGeneration = 0;
    let jobTypeCreateUnconfirmed = false;
    let jobTypeEditorLoading = false;
    let jobTypeEditorLoadFailed = false;
    let jobTypeEditorGeneration = 0;

    function updateJobTypeEditorState() {
        // A save from a previous dialog must not lock a newly opened editor.
        var formBlocked = jobTypeEditorLoading || (jobTypeSavePending
            && jobTypeSaveEditorGeneration === jobTypeEditorGeneration);
        $('#jobTypeForm :input').prop('disabled', formBlocked);
        var blocked = jobTypeSavePending || jobTypeEditorLoading
            || jobTypeEditorLoadFailed
            || (jobTypeCreateUnconfirmed && $('#jobTypeId').val() === '0');
        $('#new-jobtype').dialog('widget').find('.job-types-save').button(blocked ? 'disable' : 'enable');
    }

    function editJobType(jobTypeId) {
        clearJobTypeEditor();
        jobTypeEditorLoading = true;
        jobTypeEditorLoadFailed = false;
        $('#new-jobtype').dialog('open');
        var editorGeneration = jobTypeEditorGeneration;
        updateJobTypeEditorState();
        jQuery.getJSON(contextPath + '/ws/rs/jobs/jobType/' + encodeURIComponent(jobTypeId), {},
            function (xml) {
                if (editorGeneration !== jobTypeEditorGeneration || !$('#new-jobtype').dialog('isOpen')) {
                    return;
                }
                if (xml.types) {
                    var job;
                    if (xml.types instanceof Array) {
                        job = xml.types[0];
                    } else {
                        job = xml.types;
                    }

                    $('#jobTypeName').val(job.name);
                    $('#jobTypeDescription').val(job.description);
                    $('#jobTypeClassName').val(job.className);
                    $('#jobTypeEnabled').prop('checked', job.enabled);
                    $('#jobTypeId').val(job.id);
                    jobTypeEditorLoading = false;
                    updateJobTypeEditorState();
                }
            }).fail(function () {
                if (editorGeneration === jobTypeEditorGeneration && $('#new-jobtype').dialog('isOpen')) {
                    jobTypeEditorLoading = false;
                    jobTypeEditorLoadFailed = true;
                    updateJobTypeEditorState();
                    window.alert(jobTypesLoadErrorLabel);
                }
            });
    }

    function clearJobTypeEditor() {
        $('#jobTypeId').val('0');
        $('#jobTypeName').val('');
        $('#jobTypeDescription').val('');
        $('#jobTypeClassName').val('');
        $('#jobTypeEnabled').prop('checked', false);
    }

    function addNewJobType() {
        jobTypeEditorLoading = false;
        jobTypeEditorLoadFailed = false;
        clearJobTypeEditor();
        $('#jobTypeEnabled').prop('checked', true);
        $('#new-jobtype').dialog('open');
    }

    function listJobs() {
        return getJobTypes();
    }

    function getJobTypes() {
        // A delayed earlier refresh must not replace rows from a later save.
        var refreshGeneration = ++jobTypeRefreshGeneration;
        return jQuery.getJSON(contextPath + '/ws/rs/jobs/types/all', {async: false},
            function (xml) {
                if (refreshGeneration !== jobTypeRefreshGeneration) {
                    return;
                }
                var arr = [];
                if (xml.types) {
                    if (xml.types instanceof Array) {
                        arr = xml.types;
                    } else {
                        arr[0] = xml.types;
                    }
                }

                var rows = [];
                for (var i = 0; i < arr.length; i++) {
                    var job = arr[i];
                    var $row = $('<tr>');
                    var $nameLink = $('<a>').attr('href', '#')
                        .text(job.name)
                        .on('click', (function (id) {
                            return function (event) {
                                event.preventDefault();
                                editJobType(id);
                            };
                        })(job.id));
                    $row.append($('<td>').append($('<u>').append($nameLink)));
                    $row.append($('<td>').text(job.description));
                    $row.append($('<td>').text(job.className));
                    $row.append($('<td>').text(job.currentlyValid));
                    $row.append($('<td>').text(job.enabled));
                    $row.append($('<td>').text(new Date(job.updated)));

                    rows.push($row[0]);
                }

                var table = initiate();
                table.clear();
                table.rows.add(rows);
                table.draw(false);
                var pageInfo = table.page.info();
                if (pageInfo.page > 0 && pageInfo.page >= pageInfo.pages) {
                    table.page(Math.max(0, pageInfo.pages - 1)).draw(false);
                }
            });
    }

    function initiate() {
        if (!jobTypeTable) {
            jobTypeTable = $('#jobTypeTable').DataTable({
                'order': []
            });
        }
        return jobTypeTable;
    }

    carlosPage.start('admin.jobTypes', (root) => {
        contextPath = root.dataset.contextPath || '';
        jobTypesSaveLabel = root.dataset.saveLabel || '';
        jobTypesCancelLabel = root.dataset.cancelLabel || '';
        jobTypesSaveErrorLabel = root.dataset.saveErrorLabel || '';
        jobTypesSaveUnconfirmedLabel = root.dataset.saveUnconfirmedLabel || '';
        jobTypesLoadErrorLabel = root.dataset.loadErrorLabel || '';

        listJobs();

        $('#new-jobtype').dialog({
            autoOpen: false,
            height: 525,
            width: 620,
            modal: true,
            open: function () {
                jobTypeEditorGeneration++;
                updateJobTypeEditorState();
            },
            buttons: {
                saveJobType: {
                    class: 'btn btn-primary job-types-save',
                    text: jobTypesSaveLabel,
                    click: function () {
                        if (jobTypeSavePending || jobTypeEditorLoading || jobTypeEditorLoadFailed) {
                            return;
                        }
                        if (jobTypeCreateUnconfirmed && $('#jobTypeId').val() === '0') {
                            window.alert(jobTypesSaveUnconfirmedLabel);
                            return;
                        }
                        var $dialog = $(this);
                        var editorGeneration = jobTypeEditorGeneration;
                        var creating = $('#jobTypeId').val() === '0';
                        var formData = $('#jobTypeForm').serialize();
                        function restoreSaveButton() {
                            jobTypeSavePending = false;
                            updateJobTypeEditorState();
                        }
                        jobTypeSaveEditorGeneration = editorGeneration;
                        jobTypeSavePending = true;
                        updateJobTypeEditorState();
                        var saveRequest;
                        try {
                            saveRequest = $.post(contextPath + '/ws/rs/jobs/saveJobType', formData);
                        } catch (error) {
                            restoreSaveButton();
                            window.alert(jobTypesSaveErrorLabel);
                            return;
                        }
                        saveRequest.always(restoreSaveButton)
                            .done(function () {
                                listJobs();
                                if (editorGeneration === jobTypeEditorGeneration) {
                                    $dialog.dialog("close");
                                }
                            })
                            .fail(function () {
                                if (creating) {
                                    // A failed response cannot prove the insert rolled back.
                                    // Never infer ownership from a matching name or retry id=0 here.
                                    jobTypeCreateUnconfirmed = true;
                                    updateJobTypeEditorState();
                                    listJobs();
                                    window.alert(jobTypesSaveUnconfirmedLabel);
                                } else {
                                    window.alert(jobTypesSaveErrorLabel);
                                }
                            });
                    }
                },
                cancel: {
                    class: 'btn',
                    text: jobTypesCancelLabel,
                    click: function () {
                        $(this).dialog("close");
                    }
                }
            },
            close: function () {
            }
        });
    });

    carlosPage.on('click', {
        'admin.addJobType': addNewJobType
    });
}());
