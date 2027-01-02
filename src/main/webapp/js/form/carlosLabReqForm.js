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
 * Client-side behavior for the Ontario laboratory requisition forms (LabReq, LabReq07, LabReq10).
 */
(function () {
    'use strict';

    var dtCh = '/';
    var minYear = 1900;
    var maxYear = 3100;
    var letterheadData = null;

    function isInteger(s) {
        for (var i = 0; i < s.length; i++) {
            var c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    function stripCharsInBag(s, bag) {
        var returnString = '';
        for (var i = 0; i < s.length; i++) {
            var c = s.charAt(i);
            if (bag.indexOf(c) === -1) {
                returnString += c;
            }
        }
        return returnString;
    }

    function daysInFebruary(year) {
        return (((year % 4 === 0) && ((!(year % 100 === 0)) || (year % 400 === 0))) ? 29 : 28);
    }

    function daysArray(n) {
        var arr = [];
        for (var i = 1; i <= n; i++) {
            arr[i] = 31;
            if (i === 4 || i === 6 || i === 9 || i === 11) {
                arr[i] = 30;
            }
            if (i === 2) {
                arr[i] = 29;
            }
        }
        return arr;
    }

    function isDate(dtStr) {
        var daysInMonth = daysArray(12);
        var pos1 = dtStr.indexOf(dtCh);
        var pos2 = dtStr.indexOf(dtCh, pos1 + 1);
        var strMonth = dtStr.substring(0, pos1);
        var strDay = dtStr.substring(pos1 + 1, pos2);
        var strYear = dtStr.substring(pos2 + 1);
        var strYr = strYear;
        if (strDay.charAt(0) === '0' && strDay.length > 1) {
            strDay = strDay.substring(1);
        }
        if (strMonth.charAt(0) === '0' && strMonth.length > 1) {
            strMonth = strMonth.substring(1);
        }
        for (var i = 1; i <= 3; i++) {
            if (strYr.charAt(0) === '0' && strYr.length > 1) {
                strYr = strYr.substring(1);
            }
        }
        var month = parseInt(strMonth, 10);
        var day = parseInt(strDay, 10);
        var year = parseInt(strYr, 10);
        if (pos1 === -1 || pos2 === -1) {
            return 'format';
        }
        if (month < 1 || month > 12) {
            return 'month';
        }
        if (day < 1 || day > 31 || (month === 2 && day > daysInFebruary(year)) || day > daysInMonth[month]) {
            return 'day';
        }
        if (strYear.length !== 4 || year === 0 || year < minYear || year > maxYear) {
            return 'year';
        }
        if (dtStr.indexOf(dtCh, pos2 + 1) !== -1 || isInteger(stripCharsInBag(dtStr, dtCh)) === false) {
            return 'date';
        }
        return true;
    }

    function valDate(dateBox, allowHyphen, alertOnInvalid, invalidPrefix) {
        if (!dateBox) {
            return true;
        }
        try {
            var dateString = dateBox.value;
            if (dateString === '') {
                return true;
            }
            var dt = dateString.split('/');
            if (allowHyphen && dt[1] == null) {
                dt = dateString.split('-');
            }
            var orderString = dt[1] + '/' + dt[2] + '/' + dt[0];
            var pass = isDate(orderString);
            if (pass !== true) {
                if (alertOnInvalid) {
                    window.alert('Invalid ' + pass + ' in field ' + dateBox.name.substring(3));
                }
                dateBox.focus();
                return false;
            }
        } catch (ex) {
            window.alert(invalidPrefix + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function checkAllDates(form) {
        var invalidPrefix = form.dataset.msgInvalidDate || 'Invalid date in field ';
        var edition = form.dataset.formEdition || 'LabReq';
        if (edition === 'LabReq') {
            return valDate(form.formDate, false, true, invalidPrefix);
        }
        var ok = true;
        if (valDate(form.b_dateSigned, true, false, invalidPrefix) === false) {
            window.alert("The 'Signature Date' field is not valid");
            ok = false;
        }
        if (valDate(form.o_specimenCollectionDate, true, false, invalidPrefix) === false) {
            window.alert("The 'Specimen Collection Date' field is not valid");
            ok = false;
        }
        return ok;
    }

    function checkLabCoverage() {
        var form = document.forms[0];
        if (!form) {
            return true;
        }
        var edition = form.dataset.formEdition || 'LabReq';
        if (edition === 'LabReq') {
            return true;
        }
        var conflicts = [];
        var first = null;
        if (form.psa_insured && form.psa_uninsured && form.psa_insured.checked && form.psa_uninsured.checked) {
            conflicts.push('PSA');
            first = form.psa_insured;
        }
        if (edition === 'LabReq10'
            && form.vitd_insured && form.vitd_uninsured && form.vitd_insured.checked && form.vitd_uninsured.checked) {
            conflicts.push('Vitamin D');
            if (first == null) {
                first = form.vitd_insured;
            }
        }
        if (conflicts.length > 0) {
            window.alert('Review ' + conflicts.join(' and ')
                + ' coverage. Choose only one payment option per test before saving or printing.');
            if (first != null) {
                first.focus();
            }
            return false;
        }
        return true;
    }

    function setField(form, name, value) {
        var field = form.elements[name];
        if (field) {
            field.value = value;
        }
    }

    function setText(id, value) {
        var element = document.getElementById(id);
        if (element) {
            element.textContent = value;
        }
    }

    function switchProvider(form, value) {
        if (!letterheadData || !form) {
            return;
        }
        var select = form.elements.letterhead;
        if (select) {
            select.value = value;
        }
        if (String(value) === '-1') {
            var clinic = letterheadData.clinic || {};
            var clinicName = clinic.name || '';
            var clinicAddress = clinic.address || '';
            var clinicCity = (clinic.city || '') + ' ' + (clinic.province || '');
            var clinicPostal = clinic.postal || '';
            setField(form, 'clinicName', clinicName);
            setField(form, 'clinicAddress', clinicAddress);
            setField(form, 'clinicCity', clinicCity);
            setField(form, 'clinicPC', clinicPostal);
            setText('clinicName', clinicName);
            setText('clinicAddress', clinicAddress);
            setText('clinicCity', clinicCity);
            setText('clinicPC', clinicPostal);
            return;
        }
        var entries = letterheadData.entries || {};
        var key = entries['prov_' + value] ? 'prov_' + value : value;
        var entry = entries[key];
        if (!entry) {
            return;
        }
        var entryCity = (entry.city || '') + (entry.province || '');
        var entryCityDisplay = (entry.city || '') + ' ' + (entry.province || '');
        setField(form, 'clinicName', '');
        setField(form, 'clinicAddress', entry.address || '');
        setField(form, 'clinicCity', entryCity);
        setField(form, 'clinicPC', entry.postal || '');
        setText('clinicName', '');
        setText('clinicAddress', entry.address || '');
        setText('clinicCity', entryCityDisplay);
        setText('clinicPC', entry.postal || '');
    }

    function formOf(control) {
        return control.closest('form') || document.forms[0];
    }

    window.carlosPage.start('labreq', function (form) {
        if (form.dataset.letterhead) {
            letterheadData = JSON.parse(form.dataset.letterhead);
            var select = form.elements.letterhead;
            if (select) {
                switchProvider(form, select.value);
            }
        }
    });

    window.carlosPage.on('change', {
        'labreq.letterhead': function (control) {
            switchProvider(formOf(control), control.value);
        }
    });

    window.carlosPage.on('click', {
        'labreq.save': function (control, event) {
            var form = formOf(control);
            var edition = form.dataset.formEdition || 'LabReq';
            form.action = "form/SaveForm";
            form.target = '_self';
            form.submit.value = 'save';
            var ok = checkAllDates(form) && checkLabCoverage();
            if (edition === 'LabReq' && ok) {
                ok = window.confirm(form.dataset.msgWannaSave || 'Are you sure you want to save this form?');
            }
            if (!ok) {
                event.preventDefault();
            }
        },
        'labreq.save-exit': function (control, event) {
            var form = formOf(control);
            form.action = "form/SaveFormAndClose";
            form.target = '_self';
            form.submit.value = 'exit';
            var ok = checkAllDates(form) && checkLabCoverage();
            if (ok) {
                ok = window.confirm(form.dataset.msgSaveExit || 'Are you sure you wish to save and close this window?');
            }
            if (!ok) {
                event.preventDefault();
            }
        },
        'labreq.exit': function (control, event) {
            if (!window.onExit()) {
                event.preventDefault();
            }
        },
        'labreq.print-pdf': function (control, event) {
            var form = formOf(control);
            var edition = form.dataset.formEdition || 'LabReq';
            var ok = checkAllDates(form) && checkLabCoverage();
            if (!ok) {
                event.preventDefault();
                return;
            }
            if (edition === 'LabReq07') {
                form.action = "form/SaveFormAndPrint?__title=Lab+Request&__cfgfile=labReqPrint07&__template=labReqForm07";
            } else if (edition === 'LabReq10') {
                form.action = "form/SaveFormAndPrint?__title=Lab+Request&__cfgfile=labReqPrintEncounterForm2010&__template=labReqForm2010";
            } else {
                form.action = "form/SaveFormAndPrint";
            }
            form.submit.value = 'printall';
            form.target = '_self';
        }
    });
}());
