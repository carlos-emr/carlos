/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(function () {
    'use strict';

    const EYE_FIELDS = ['iHyp', 'iDia', 'iOth', 'iRef'];
    const FOOT_FIELDS = ['FTEx', 'FTNe', 'FTIs', 'FTUl', 'FTIn', 'FTOt', 'FTRe'];
    const FOOT_SUB_FIELDS = ['FTNe', 'FTIs', 'FTUl', 'FTIn', 'FTOt', 'FTRe'];
    const FOOT_AUTO_NO_FIELDS = ['FTNe', 'FTIs', 'FTUl', 'FTIn', 'FTOt'];
    const SMK_FIELDS = ['SmkS', 'SmkH', 'SmkC'];

    function fieldsByName(form, name) {
        const result = [];
        for (const field of form.elements) {
            if (field.name === name) {
                result.push(field);
            }
        }
        return result;
    }

    function fieldByNameAndValue(form, name, value) {
        for (const field of form.elements) {
            if (field.name === name && field.value === value) {
                return field;
            }
        }
        return null;
    }

    function setFieldValue(form, name, value) {
        const fields = fieldsByName(form, name);
        if (fields.length > 0) {
            fields[0].value = value;
        }
    }

    function isChecked(form, name) {
        const fields = fieldsByName(form, name);
        return fields.length > 0 && fields[0].checked;
    }

    function showHideItem(id) {
        const element = document.getElementById(id);
        if (!element) {
            return;
        }
        element.style.display = element.style.display === 'none' ? 'block' : 'none';
    }

    function showItem(id) {
        const element = document.getElementById(id);
        if (element) {
            element.style.display = 'block';
        }
    }

    function hideItem(id) {
        const element = document.getElementById(id);
        if (element) {
            element.style.display = 'none';
        }
    }

    function showHideDetail() {
        const ids = [
            'subjective', 'showDetailTitle', 'hideDetailTitle', 'bigS',
            'historyLabel', 'detailHistory',
            'psychHead1', 'psychHead2', 'psychHead3', 'psychHead4',
            'medHead1', 'medHead2', 'medHead3', 'medHead4',
            'bigO', 'objective', 'vitalsLabel',
            'vitalHead1', 'vitalHead2', 'vitalHead3', 'detailVital',
            'examLabel', 'labsLabel', 'detailFT', 'detailEye',
            'bigA', 'assessment', 'bigP', 'plan', 'diagnosis', 'detailDiag',
            'CounsellingLabel', 'counselling', 'detailLab',
            'medications', 'medicationAllergies', 'medAllergiesLabel', 'medLabel'
        ];
        for (const id of ids) {
            showHideItem(id);
        }
    }

    function storeSMKSupportData(form) {
        const smkDate = document.getElementById('SmkDate');
        const smkComments = document.getElementById('SmkComments');
        for (const prefix of SMK_FIELDS) {
            if (smkDate) {
                setFieldValue(form, 'value(' + prefix + 'Date)', smkDate.value);
            }
            if (smkComments) {
                setFieldValue(form, 'value(' + prefix + 'Comments)', smkComments.value);
            }
        }
    }

    function storeFTExamSupportData(form) {
        const ftDate = document.getElementById('FTDate');
        const ftComments = form.FTComments;
        for (const prefix of FOOT_FIELDS) {
            if (ftDate) {
                setFieldValue(form, 'value(' + prefix + 'Date)', ftDate.value);
            }
            if (ftComments) {
                setFieldValue(form, 'value(' + prefix + 'Comments)', ftComments.value);
            }
        }
    }

    function storeEyeExamSupportData(form) {
        const eyeDate = form.iDate;
        const eyeComments = form.iComments;
        for (const prefix of EYE_FIELDS) {
            if (eyeDate) {
                setFieldValue(form, 'value(' + prefix + 'Date)', eyeDate.value);
            }
            if (eyeComments) {
                setFieldValue(form, 'value(' + prefix + 'Comments)', eyeComments.value);
            }
        }
    }

    function disableRadioGroup(form, prefixes, disabled) {
        for (const prefix of prefixes) {
            for (const radio of fieldsByName(form, 'value(' + prefix + 'Value)')) {
                radio.disabled = disabled;
            }
        }
    }

    function controlFTExam(form) {
        const noRadio = fieldByNameAndValue(form, 'value(FTExValue)', 'no');
        const ftExamNo = noRadio && noRadio.checked;
        if (!ftExamNo) {
            for (const prefix of FOOT_SUB_FIELDS) {
                const yesRadio = fieldByNameAndValue(form, 'value(' + prefix + 'Value)', 'yes');
                if (yesRadio) {
                    yesRadio.disabled = false;
                }
            }
            return;
        }
        for (const prefix of FOOT_SUB_FIELDS) {
            const yesRadio = fieldByNameAndValue(form, 'value(' + prefix + 'Value)', 'yes');
            if (yesRadio) {
                yesRadio.checked = false;
                yesRadio.disabled = true;
            }
        }
        for (const prefix of FOOT_AUTO_NO_FIELDS) {
            const subNoRadio = fieldByNameAndValue(form, 'value(' + prefix + 'Value)', 'no');
            if (subNoRadio) {
                subNoRadio.checked = true;
            }
        }
    }

    function setDisabledByName(form, name, disabled) {
        for (const field of fieldsByName(form, name)) {
            field.disabled = disabled;
        }
    }

    function dmCheck(form) {
        const hasDm = isChecked(form, 'value(DMValue)');
        const hasPvd = isChecked(form, 'value(PVDValue)');
        if (!hasDm && !hasPvd) {
            disableRadioGroup(form, FOOT_FIELDS, true);
            hideItem('examinationFoot');
        } else {
            disableRadioGroup(form, FOOT_FIELDS, false);
            showItem('examinationFoot');
        }
        const eyeDisabled = !hasDm;
        if (eyeDisabled) {
            hideItem('examinationEye');
        } else {
            showItem('examinationEye');
        }
        disableRadioGroup(form, EYE_FIELDS, eyeDisabled);
        for (const name of [
            'value(HbA1Value)', 'value(HbA1Date)', 'value(HbA1Comments)',
            'value(DiaCValue)', 'value(DiaCDate)', 'value(DiaCComments)'
        ]) {
            setDisabledByName(form, name, eyeDisabled);
        }
    }

    function restoreValues(form) {
        // Restore this request's values through DOM properties, never executable markup.
        document.querySelectorAll('#vt-form-values [data-field]').forEach(function (stored) {
            const name = 'value(' + stored.dataset.field + ')';
            const value = stored.dataset.value || '';
            for (const field of form.elements) {
                if (field.name !== name) {
                    continue;
                }
                if (field.type === 'checkbox') {
                    field.checked = ['yes', 'on', 'true', '1'].includes(value);
                } else if (field.type === 'radio') {
                    field.checked = field.value === value;
                } else {
                    field.value = value;
                }
            }
        });
    }

    function clearGroup(form, fieldName) {
        if (!form || !fieldName) {
            return;
        }
        for (const field of fieldsByName(form, fieldName)) {
            field.checked = false;
        }
    }

    function saveForm(form) {
        form.action = 'form/SubmitForm';
        storeSMKSupportData(form);
        storeFTExamSupportData(form);
        storeEyeExamSupportData(form);
    }

    function saveAndExitForm(form) {
        form.action = 'form/SubmitFormAndExit';
        storeSMKSupportData(form);
        storeFTExamSupportData(form);
        storeEyeExamSupportData(form);
        return window.confirm(form.dataset.msgSaveExit || '');
    }

    carlosPage.start('form.vt', function (form) {
        window.focus();
        if (typeof window.resizeTo === 'function') {
            window.resizeTo(680, 760);
        }
        restoreValues(form);
        dmCheck(form);
    });

    carlosPage.on('click', {
        'form.vt.save': function (control) {
            if (control.form) {
                saveForm(control.form);
            }
        },
        'form.vt.saveExit': function (control, event) {
            if (control.form && !saveAndExitForm(control.form)) {
                event.preventDefault();
            }
        },
        'form.vt.exit': function (_control, event) {
            event.preventDefault();
            if (typeof window.onExit === 'function') {
                window.onExit();
            }
        },
        'form.vt.toggleDetail': function (_control, event) {
            event.preventDefault();
            showHideDetail();
        },
        'form.vt.toggleItem': function (control, event) {
            event.preventDefault();
            const targets = (control.dataset.target || '').trim().split(/\s+/).filter(Boolean);
            for (const target of targets) {
                showHideItem(target);
            }
        },
        'form.vt.dmCheck': function (control) {
            if (control.form) {
                dmCheck(control.form);
            }
        },
        'form.vt.pvdCheck': function (control) {
            if (control.form) {
                dmCheck(control.form);
            }
        },
        'form.vt.controlFtExam': function (control) {
            if (control.form) {
                controlFTExam(control.form);
            }
        },
        'form.vt.clearGroup': function (control, event) {
            event.preventDefault();
            clearGroup(control.form || document.forms[0], control.dataset.field);
        }
    });
}());
