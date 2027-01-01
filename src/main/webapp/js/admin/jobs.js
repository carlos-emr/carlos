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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from admin/jobs.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const jobsRequestTimeout = 20000;
    const jobSaveState = {pending: false, createUnconfirmed: false};
    const scheduleSaveState = {pending: false};
    let contextPath = '';
    let currentProviderNo = '';
    let labels = {};
    let jobEditorGeneration = 0;
    let jobEditorLoading = false;
    let jobEditorLoadFailed = false;

    // Each schedule request gets a sequence number; only the latest one may fill the
    // dialog. Otherwise clicking job A then job B could show A's schedule under B's id,
    // and Save would write A's schedule onto B.
    let scheduleRequestSeq = 0;
    // False while the dialog shows a stored schedule it cannot represent exactly; Save is
    // then refused so opening and saving can never rewrite the job's real schedule.
    let scheduleEditable = true;

    function updateJobSaveButton() {
        $('#new-job').dialog('widget').find('.jobs-save').prop('disabled', jobSaveState.pending
            || jobEditorLoading || jobEditorLoadFailed || Boolean(jobSaveState.readback)
            || (jobSaveState.createUnconfirmed && $('#jobId').val() === '0'));
    }

    function clearJobSaveFeedback(dialog, state) {
        state.readback = null;
        dialog.find('.save-error, .saved-job-values').text('');
        dialog.find('.check-saved-job').off('click').prop({hidden: true, disabled: false});
    }

    function showJobReadback(dialog, state, id, schedule) {
        const readback = Symbol();
        state.readback = readback;
        const button = dialog.find('.check-saved-job');
        const output = dialog.find('.saved-job-values');
        button.prop('hidden', false).on('click', function () {
            button.prop('disabled', true);
            function unavailable() {
                if (state.readback !== readback) return;
                output.text(labels.savedValuesUnavailable);
                button.prop('disabled', false);
            }
            $.ajax({
                url: contextPath + '/ws/rs/jobs/job/' + encodeURIComponent(id),
                dataType: 'json',
                timeout: jobsRequestTimeout
            }).done(function (data) {
                if (state.readback !== readback) return;
                const saved = firstJob(data);
                if (!saved || String(saved.id) !== id) {
                    unavailable();
                    return;
                }
                if (schedule) {
                    output.text(saved.cronExpression || dialog.data('not-available'));
                } else {
                    const type = $('#jobType option').filter(function () {
                        return this.value === String(saved.oscarJobTypeId);
                    }).text() || saved.oscarJobTypeId;
                    const provider = $('#jobProvider option').filter(function () {
                        return this.value === String(saved.providerNo);
                    }).text() || saved.providerNo;
                    const fields = {
                        jobName: saved.name,
                        jobType: type,
                        jobDescription: saved.description,
                        jobProvider: provider
                    };
                    output.text(Object.entries(fields).map(function ([field, value]) {
                        return $('label[for="' + field + '"]').text().replace(/[:*]+$/, '') + ': ' + (value || '');
                    }).concat(saved.enabled ? dialog.data('enabled') : dialog.data('disabled')).join('\n'));
                }
                state.readback = null;
                button.off('click').prop({hidden: true, disabled: false});
                dialog.find('.save-error').text('');
                updateJobSaveButton();
                setScheduleEditable(scheduleEditable);
            }).fail(unavailable);
        });
        updateJobSaveButton();
        setScheduleEditable(scheduleEditable);
    }

    function saveJobDialog(dialog, form, endpoint, expectedId, state) {
        if (state.pending || state.readback) return;
        if (expectedId === '0' && state.createUnconfirmed) {
            dialog.find('.save-error').text(labels.saveUnconfirmed);
            return;
        }
        clearJobSaveFeedback(dialog, state);
        const schedule = state === scheduleSaveState;
        const serialized = form.serialize();
        const controls = form.find(':input').add(dialog.dialog('widget').find('button'));
        const disabled = controls.map(function () {
            return this.disabled;
        }).get();
        state.pending = true;
        controls.prop('disabled', true);
        dialog.find('.save-error').text('');
        function finish() {
            state.pending = false;
            controls.each(function (index) {
                this.disabled = disabled[index];
            });
            updateJobSaveButton();
        }
        function refused() {
            if (expectedId === '0') state.createUnconfirmed = true;
            finish();
            dialog.find('.save-error').text(expectedId === '0' ? labels.saveUnconfirmed : labels.saveError);
            if (expectedId !== '0') showJobReadback(dialog, state, expectedId, schedule);
        }
        try {
            $.ajax({url: endpoint, type: 'POST', data: serialized, dataType: 'json', timeout: jobsRequestTimeout})
                .done(function (data) {
                    const jobs = data && data.jobs;
                    const saved = Array.isArray(jobs) ? (jobs.length === 1 ? jobs[0] : null) : jobs;
                    if (!saved || !/^[1-9][0-9]*$/.test(String(saved.id))
                        || (expectedId !== '0' && String(saved.id) !== expectedId)
                        || (schedule && !['ACTIVE', 'DISABLED', 'FAILED'].includes(data.scheduleActivation))) {
                        refused();
                        return;
                    }
                    if (data.scheduleActivation === 'FAILED') {
                        if (!schedule && expectedId === '0') {
                            form.find('#jobId').val(String(saved.id));
                        }
                        finish();
                        dialog.find('.save-error').text(labels.scheduleActivationFailed);
                        return;
                    }
                    finish();
                    dialog.dialog('close');
                    listJobs();
                }).fail(refused);
        } catch (error) {
            refused();
        }
    }

    function cancelJob(jobId) {
        jQuery.post(contextPath + '/ws/rs/jobs/cancelJob', {jobId: jobId},
            function () {
                listJobs();
            }, 'json');
    }

    function updateJobStatus(jobId, status) {
        const action = status ? 'enableJob' : 'disableJob';
        jQuery.post(contextPath + '/ws/rs/jobs/' + action, {jobId: jobId},
            function () {
                listJobs();
            }, 'json');
    }

    function resetScheduleDialog() {
        clearJobSaveFeedback($('#scheduleDialog'), scheduleSaveState);
        ['minute', 'hour', 'day', 'month', 'weekday'].forEach(function (type) {
            $('input:radio[name=' + type + '_chooser]')[0].checked = true;
            $('#' + type + ' option:selected').prop('selected', false);
            $('#' + type).attr('disabled', 'disabled');
        });
        $('#scheduleDialog .validateTips').text('');
        setScheduleEditable(true);
    }

    function setScheduleEditable(editable) {
        scheduleEditable = editable;
        $('.ui-dialog:has(#scheduleDialog) .ui-dialog-buttonpane button.btn-primary')
            .prop('disabled', !editable || scheduleSaveState.pending || Boolean(scheduleSaveState.readback));
    }

    function scheduleJob(jobId) {
        if (scheduleSaveState.pending) return;
        const request = ++scheduleRequestSeq;
        // Do we already have an existing cronExpression?
        jQuery.getJSON(contextPath + '/ws/rs/jobs/job/' + encodeURIComponent(jobId), {},
            function (xml) {
                if (request !== scheduleRequestSeq) {
                    return;
                }
                // OscarJobResponse serialises "jobs" as an array (one element for
                // job/{id}); reading cronExpression off the array itself was always
                // undefined, so the dialog opened on "every minute" and Save then
                // overwrote the stored schedule with 0 * * * * *.
                const job = firstJob(xml);
                if (!job) {
                    return;
                }
                resetScheduleDialog();
                // Bound to the job whose schedule was loaded, not to the click.
                $('#scheduleJobId').val(job.id);
                const existingCron = job.cronExpression;
                if (existingCron != undefined && existingCron.length > 0) {
                    const parsed = parseCronExpression(existingCron);
                    if (parsed) {
                        ['minute', 'hour', 'day', 'month', 'weekday'].forEach(function (type) {
                            setCronPart(parsed[type], type);
                        });
                    } else {
                        setScheduleEditable(false);
                        $('#scheduleDialog .validateTips')
                            .text(labels.scheduleNotEditable + ' ' + existingCron);
                    }
                }
                $('#scheduleDialog').dialog('open');
                setScheduleEditable(scheduleEditable);
            });
    }

    /** The single job in a job/{id} response, whether "jobs" arrives as an array or an object. */
    function firstJob(xml) {
        if (!xml || !xml.jobs) {
            return null;
        }
        return Array.isArray(xml.jobs) ? xml.jobs[0] : xml.jobs;
    }

    // Parses a stored six-field cron expression (seconds minute hour day month weekday,
    // the only form saveCrontabExpression writes) into what the dialog's pickers show.
    // Each field becomes null ("every") or the exact list of option values it means.
    // Returns null when ANY field cannot be shown exactly, for example a five-field Unix
    // expression, seconds other than 0, names (MON-FRI, JAN), or Spring's W, L and #
    // forms, so the caller can refuse to save instead of silently rewriting the schedule.
    // Ranges (1-5) and steps (*/15, 0-30/10) are expanded; weekday 7 is Sunday (0).
    function parseCronExpression(expression) {
        const fields = String(expression).trim().split(/\s+/);
        if (fields.length !== 6 || fields[0] !== '0') {
            return null;
        }
        const parsed = {};
        const types = ['minute', 'hour', 'day', 'month', 'weekday'];
        for (let i = 0; i < types.length; i++) {
            const values = expandCronPart(fields[i + 1], types[i]);
            if (values === undefined) {
                return null;
            }
            parsed[types[i]] = values;
        }
        return parsed;
    }

    // One field: null for "every" (* or ?), an array of option values, or undefined
    // when the field cannot be represented exactly by the select.
    function expandCronPart(value, type) {
        if (value == '*' || value == '?') {
            return null;
        }
        const options = $('#' + type + ' option').map(function () {
            return parseInt(this.value, 10);
        }).get();
        const min = Math.min.apply(null, options);
        const max = Math.max.apply(null, options);
        // Spring accepts 0-7 for the weekday, 0 and 7 both being Sunday.
        const limit = (type == 'weekday') ? 7 : max;
        const number = function (text) {
            return /^\d+$/.test(text) ? parseInt(text, 10) : NaN;
        };
        const seen = {};
        const items = value.split(',');
        for (let i = 0; i < items.length; i++) {
            const match = /^(\*|\d+(?:-\d+)?)(?:\/(\d+))?$/.exec(items[i]);
            if (!match) {
                return undefined;
            }
            const step = match[2] === undefined ? 1 : number(match[2]);
            let from;
            let to;
            if (match[1] == '*') {
                from = min;
                to = max;
            } else if (match[1].indexOf('-') > 0) {
                from = number(match[1].substring(0, match[1].indexOf('-')));
                to = number(match[1].substring(match[1].indexOf('-') + 1));
            } else {
                from = number(match[1]);
                to = match[2] === undefined ? from : max;
            }
            if (isNaN(from) || isNaN(to) || isNaN(step) || step < 1 || from < min || to > limit || from > to) {
                return undefined;
            }
            for (let v = from; v <= to; v += step) {
                const option = (type == 'weekday' && v == 7) ? 0 : v;
                if (option < min || option > max) {
                    return undefined;
                }
                seen[option] = true;
            }
        }
        return Object.keys(seen).map(Number).sort(function (a, b) {
            return a - b;
        }).map(String);
    }

    function setCronPart(values, type) {
        if (values === null) {
            $('input:radio[name=' + type + '_chooser]')[0].checked = true;
        } else {
            $('input:radio[name=' + type + '_chooser]')[1].checked = true;
            $('#' + type).removeAttr('disabled');
            $('#' + type).val(values);
        }
    }

    function editJob(jobId) {
        if (jobSaveState.pending) return;
        clearJobSaveFeedback($('#new-job'), jobSaveState);
        const generation = ++jobEditorGeneration;
        jobEditorLoading = true;
        jobEditorLoadFailed = false;
        $('#jobId').val(String(jobId));
        $('#jobForm :input').prop('disabled', true);
        $('#new-job .save-error').text('');
        $('#new-job').dialog('open');
        updateJobSaveButton();
        function failedLoad() {
            if (generation !== jobEditorGeneration) return;
            jobEditorLoading = false;
            jobEditorLoadFailed = true;
            $('#new-job .save-error').text(labels.loadError);
            updateJobSaveButton();
        }
        jQuery.getJSON(contextPath + '/ws/rs/jobs/job/' + encodeURIComponent(jobId), {}, function (xml) {
            if (generation !== jobEditorGeneration) return;
            const job = firstJob(xml);
            if (!job || String(job.id) !== String(jobId)) {
                failedLoad();
                return;
            }
            $('#jobName').val(job.name);
            $('#jobType').val(job.oscarJobTypeId);
            $('#jobDescription').val(job.description);
            $('#jobEnabled').prop('checked', job.enabled);
            $('#jobProvider').val(job.providerNo);
            jobEditorLoading = false;
            $('#jobForm :input').prop('disabled', false);
            updateJobSaveButton();
        }).fail(failedLoad);
    }

    function addNewJob() {
        if (jobSaveState.pending) return;
        clearJobSaveFeedback($('#new-job'), jobSaveState);
        ++jobEditorGeneration;
        jobEditorLoading = false;
        jobEditorLoadFailed = false;
        $('#jobForm :input').prop('disabled', false);
        $('#new-job .save-error').text(jobSaveState.createUnconfirmed ? labels.saveUnconfirmed : '');
        $('#jobName').val('');
        $('#jobType').val('');
        $('#jobDescription').val('');
        $('#jobEnabled').prop('checked', true);
        $('#jobProvider').val(currentProviderNo);
        $('#jobId').val('0');
        $('#new-job').dialog('open');
        updateJobSaveButton();
    }

    function clearJobs() {
        $('#jobTable tbody tr').remove();
    }

    /** A control link: href="#" keeps it focusable, and the handler cancels the navigation. */
    function jobLink(label, handler) {
        return $('<a href="#"></a>').text(label).on('click', function (e) {
            e.preventDefault();
            handler();
        });
    }

    /**
     * Builds one job row with DOM APIs. The stored job name is set with text(), never
     * concatenated into HTML, so a name containing markup is shown literally. The
     * numeric id is coerced before it reaches a handler.
     */
    function jobRow(job) {
        const jobId = parseInt(job.id, 10);
        const scheduled = job.cronExpression != undefined && job.cronExpression != null;
        const row = $('<tr></tr>');

        const calendar = $('<i class="fa-solid fa-calendar"></i>').addClass(scheduled ? 'blue' : 'red');
        row.append($('<td></td>').append(jobLink('', function () {
            scheduleJob(jobId);
        }).attr('aria-label', labels.scheduleJob).append(calendar)));
        row.append($('<td></td>').append($('<u></u>').append(jobLink(job.name, function () {
            editJob(jobId);
        }))));
        row.append($('<td></td>').append(jobLink(labels.cancel, function () {
            cancelJob(jobId);
        })));

        const status = $('<td></td>');
        if (job.enabled == true) {
            status.append(document.createTextNode(labels.enabledStatus + ' ('))
                .append(jobLink(labels.disable, function () {
                    updateJobStatus(jobId, false);
                }))
                .append(document.createTextNode(')'));
        } else {
            status.append($('<span class="red"></span>').text(labels.disabledStatus))
                .append(document.createTextNode(' ('))
                .append(jobLink(labels.enable, function () {
                    updateJobStatus(jobId, true);
                }))
                .append(document.createTextNode(')'));
        }
        row.append(status);
        row.append($('<td></td>').text(labels.notAvailable));
        row.append($('<td></td>').text((job.nextPlannedExecutionDate == null)
            ? labels.notAvailable
            : String(new Date(job.nextPlannedExecutionDate))));
        return row;
    }

    function listJobs() {
        jQuery.getJSON(contextPath + '/ws/rs/jobs/all', {},
            function (xml) {
                clearJobs();

                if (xml.jobs) {
                    let arr = [];
                    if (xml.jobs instanceof Array) {
                        arr = xml.jobs;
                    } else {
                        arr[0] = xml.jobs;
                    }

                    for (let i = 0; i < arr.length; i++) {
                        jQuery('#jobTable tbody').append(jobRow(arr[i]));
                    }
                } else {
                    alert(labels.errorRetrievingJobs);
                }
            });
    }

    function getJobTypes() {
        jQuery.getJSON(contextPath + '/ws/rs/jobs/types/all', {async: false},
            function (xml) {
                if (xml.types) {
                    let arr = [];
                    if (xml.types instanceof Array) {
                        arr = xml.types;
                    } else {
                        arr[0] = xml.types;
                    }

                    for (let i = 0; i < arr.length; i++) {
                        $('#jobType').append($('<option>', {
                            value: arr[i].id,
                            text: arr[i].name + ((arr[i].currentlyValid == true) ? '' : ' (' + labels.notAvailable + ')')
                        }));
                    }
                }
            });
    }

    function getProviders() {
        jQuery.getJSON(contextPath + '/ws/rs/providerService/providers_json', {async: false},
            function (xml) {
                if (xml.content instanceof Array) {
                    for (let i = 0; i < xml.content.length; i++) {
                        $('#jobProvider').append($('<option>', {
                            value: xml.content[i].providerNo,
                            text: xml.content[i].lastName + ',' + xml.content[i].firstName
                        }));
                    }
                }
            });
    }

    function validateSaveJob() {
        let errorMsg = '';

        if ($('#jobName').val().length == 0) {
            errorMsg += labels.msgProvideName + '\n';
        }
        if ($('#jobType').val().length == 0 || $('#jobType').val() == '0') {
            errorMsg += labels.msgProvideType + '\n';
        }
        if ($('#jobProvider').val().length == 0 || $('#jobProvider').val() == '0') {
            errorMsg += labels.msgProvideProvider + '\n';
        }

        if (errorMsg.length > 0) {
            alert(errorMsg);
            return false;
        }
        return true;
    }

    carlosPage.start('admin.jobs', (root) => {
        contextPath = root.dataset.contextPath || '';
        currentProviderNo = root.dataset.currentProviderNo || '';
        labels = {
            saveError: root.dataset.saveError || '',
            saveUnconfirmed: root.dataset.saveUnconfirmed || '',
            loadError: root.dataset.loadError || '',
            savedValuesUnavailable: root.dataset.savedValuesUnavailable || '',
            scheduleActivationFailed: root.dataset.scheduleActivationFailed || '',
            scheduleNotEditable: root.dataset.scheduleNotEditable || '',
            scheduleJob: root.dataset.scheduleJob || '',
            saveJob: root.dataset.saveJob || '',
            save: root.dataset.save || '',
            cancel: root.dataset.cancel || '',
            enabledStatus: root.dataset.enabledStatus || '',
            disabledStatus: root.dataset.disabledStatus || '',
            disable: root.dataset.disable || '',
            enable: root.dataset.enable || '',
            notAvailable: root.dataset.notAvailable || '',
            errorRetrievingJobs: root.dataset.errorRetrievingJobs || '',
            msgProvideName: root.dataset.msgProvideName || '',
            msgProvideType: root.dataset.msgProvideType || '',
            msgProvideProvider: root.dataset.msgProvideProvider || ''
        };

        getJobTypes();
        getProviders();
        listJobs();

        const jobButtons = {};
        jobButtons[labels.saveJob] = {
            class: 'btn btn-primary jobs-save',
            text: labels.saveJob,
            click: function () {
                if (!jobEditorLoading && !jobEditorLoadFailed && validateSaveJob()) {
                    saveJobDialog($(this), $('#jobForm'), contextPath + '/ws/rs/jobs/saveJob',
                        $('#jobId').val(), jobSaveState);
                }
            }
        };
        jobButtons[labels.cancel] = {
            class: 'btn',
            text: labels.cancel,
            click: function () {
                $(this).dialog('close');
            }
        };

        $('#new-job').dialog({
            autoOpen: false,
            height: 560,
            width: 620,
            modal: true,
            buttons: jobButtons,
            beforeClose: function () {
                return !jobSaveState.pending;
            },
            close: function () {
                ++jobEditorGeneration;
            }
        });

        const scheduleButtons = {};
        scheduleButtons[labels.save] = {
            class: 'btn btn-primary',
            text: labels.save,
            click: function () {
                if (!scheduleEditable) {
                    return;
                }
                saveJobDialog($(this), $('#crontab-form'), contextPath + '/ws/rs/jobs/saveCrontabExpression',
                    $('#scheduleJobId').val(), scheduleSaveState);
            }
        };
        scheduleButtons[labels.cancel] = {
            class: 'btn',
            text: labels.cancel,
            click: function () {
                $(this).dialog('close');
            }
        };

        $('#scheduleDialog').dialog({
            autoOpen: false,
            height: 400,
            width: 780,
            modal: true,
            buttons: scheduleButtons,
            beforeClose: function () {
                return !scheduleSaveState.pending;
            },
            close: function () {
                ++scheduleRequestSeq;
            }
        });

        $(':radio').on('change', function () {
            const chooser = $(this).attr('name');
            const checked = $('input:radio[name=' + chooser + ']:checked').val();
            const rootName = chooser.substring(0, chooser.indexOf('_'));

            if (checked == 0) {
                $('#' + rootName).attr('disabled', 'disabled');
            } else {
                $('#' + rootName).removeAttr('disabled');
            }
        });
    });

    carlosPage.on('click', {
        'admin.addJob': addNewJob
    });
}());
