/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
/**
 * Page initialization and delegated handlers for BC Antenatal Record 2020 pages 1 to 5 and Attachments (page 6).
 */
(function () {
    'use strict';

    let activeSettings = {};

    const recheckForm = function () {
        window.jQuery('form').trigger('checkform.areYouSure');
    };
    window.recheckForm = recheckForm;

    function getClinicalData(kind, data, target) {
        const $ = window.jQuery;
        const field = target instanceof Element ? target : document.getElementById(String(target).replace(/^#/, ''));
        const expected = data.issueType || kind;
        const addresses = activeSettings.clinicalDataAddresses || {};
        const unavailable = function () {
            window.alert('Chart information could not be imported. Check your access and try again.');
        };
        $.ajax({
            method: 'POST',
            url: addresses[kind],
            data: data,
            dataType: 'JSON',
            timeout: 60000,
            error: unavailable,
            success: function (result) {
                if (!field || field.disabled || field.readOnly || !result || result.noteType !== expected
                        || typeof result.note !== 'string') {
                    return unavailable();
                }
                let note = result.note.replace(/\r\n?/g, '\n');
                if (!note.trim()) {
                    return window.alert('No matching chart information was found.');
                }
                if (data.issueType && document.getElementById('demographicNo').dataset.singleLine === 'true') {
                    note = note.replace(/[ \n]+/g, ' ').replace(/^ /, '');
                }
                const existing = field.value;
                const separator = existing && !existing.endsWith('\n') ? '\n' : '';
                const combined = existing + separator + note;
                // A standard form POST transmits textarea line breaks as CRLF.
                if (new TextEncoder().encode(combined.replace(/\n/g, '\r\n')).length > 65535) {
                    return window.alert('The chart text would exceed the field size. No changes were made.');
                }
                field.value = combined;
                $(field).trigger('change');
                field.scrollTop = field.scrollHeight;
                field.focus();
            }
        });
    }

    function importFromEnct(section, field) {
        const sections = {
            MedicalHistory: 'MEDHISTORY',
            ongoingConcerns: 'CONCERNS',
            FamilyHistory: 'FAMHISTORY',
            SocialHistory: 'SOCHISTORY',
            OtherMeds: 'OMEDS',
            Reminders: 'REMINDERS'
        };
        getClinicalData('IssueNote', {
            issueType: sections[section],
            demographicNo: document.getElementById('demographicNo').value
        }, field);
    }

    carlosPage.start('bcar2020', function (form) {
        const $ = window.jQuery;
        activeSettings = form.dataset.settings ? JSON.parse(form.dataset.settings) : {};
        const pageNo = Number(activeSettings.pageNo || form.dataset.pageNo);

        if (activeSettings.historyWarning
                && !window.confirm("Warning: older version.\n\nContents of this form will overwrite newer versions if saved.\n\nSelect 'OK' to continue.")) {
            window.close();
            return;
        }

        window.init(pageNo);

        if (activeSettings.selectValues) {
            Object.entries(activeSettings.selectValues).forEach(function ([name, value]) {
                $(form).find('select').filter(function () {
                    return this.name === name;
                }).val(value);
            });
        }

        if (pageNo === 6) {
            $('.clinicalData').on('click', function () {
                const parts = this.id.split('|');
                const data = { demographicNo: document.getElementById('demographicNo').value };
                // The id is "fetch", the kind of data, and the target field: fetchAllergies|mt_attAllergies
                getClinicalData(parts[0].slice('fetch'.length), data, parts[1]);
            });
        }

        const $form = $(form);
        $form.areYouSure({ addRemoveFieldsMarksDirty: true });

        const $save = $form.find('[data-bcar-button="save"]');
        const $saveExit = $form.find('[data-bcar-button="save-exit"]');
        const $exit = $form.find('[data-bcar-button="exit"]');

        $save.prop('disabled', true);
        $saveExit.prop('disabled', true);
        $exit.prop('disabled', false);

        $form.on('dirty.areYouSure', function () {
            $save.prop('disabled', false);
            $saveExit.prop('disabled', false);
            $exit.prop('disabled', true);
        });

        $form.on('clean.areYouSure', function () {
            $save.prop('disabled', true);
            $saveExit.prop('disabled', true);
            $exit.prop('disabled', false);
        });
    });

    carlosPage.on('click', {
        'bcar2020.save': function (control, event) {
            if (!window.onSave()) {
                event.preventDefault();
            }
        },
        'bcar2020.save-exit': function (control, event) {
            if (!window.onSaveExit()) {
                event.preventDefault();
            }
        },
        'bcar2020.exit': function (control, event) {
            event.preventDefault();
            window.close();
        },
        'bcar2020.print': function (control, event) {
            event.preventDefault();
            window.onPrint();
        },
        'bcar2020.page-change': function (control, event) {
            event.preventDefault();
            window.onPageChange(control.dataset.pageNo);
        },
        'bcar2020.print-select-all': function () {
            window.printSelectAll();
        },
        'bcar2020.import-enct': function (control, event) {
            event.preventDefault();
            importFromEnct(control.dataset.section, document.getElementById(control.dataset.target));
        }
    });

    carlosPage.on('dblclick', {
        'bcar2020.calc-age-at-edd': function (control) {
            window.calcAgeAtEDD(control.dataset.edd || '', document.forms[0].t_patientDOB.value, control);
        },
        'bcar2020.append-notify': function (control) {
            window.appendNotify(control);
        },
        'bcar2020.calc-by-lmp': function (control) {
            window.calculateByLMP(control);
        },
        'bcar2020.calc-ga': function (control) {
            window.getGAByFieldDate(control.dataset.result, control.dataset.edd, control.dataset.comparison);
        },
        'bcar2020.measurement-modal': function (control) {
            window.displayDemographicMeasurements(
                control.dataset.targetId,
                control.dataset.measurementType,
                control.dataset.demographicNo,
                control.dataset.dob || '',
                control.dataset.appointmentNo || ''
            );
        },
        'bcar2020.calc-bmi': function (control) {
            window.calculateBmi(control);
        },
        'bcar2020.wt-to-metric': function (control) {
            window.wtEnglish2Metric(control);
        }
    });
}());
