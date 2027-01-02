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
 * Shared client behavior for the Part B clinical forms: Counsellor Assessment, MMSE,
 * Palliative Care, Peri-Menopausal, Reception Assessment, and Self Assessment.
 */
(function () {
    'use strict';

    var DT_CH = '/';
    var MIN_YEAR = 1900;
    var MAX_YEAR = 3100;

    function formOf(control) {
        return (control && control.closest && control.closest('form')) || document.forms[0] || null;
    }

    function splitNames(raw) {
        if (!raw) {
            return [];
        }
        return raw.split(',').map(function (name) {
            return name.trim();
        }).filter(function (name) {
            return name.length > 0;
        });
    }

    function isInteger(value) {
        for (var i = 0; i < value.length; i++) {
            var ch = value.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    function isCurrency(value) {
        for (var i = 0; i < value.length; i++) {
            var ch = value.charAt(i);
            if ((ch < '0' || ch > '9') && ch !== '.') {
                return false;
            }
        }
        return true;
    }

    function stripCharsInBag(value, bag) {
        var out = '';
        for (var i = 0; i < value.length; i++) {
            var ch = value.charAt(i);
            if (bag.indexOf(ch) === -1) {
                out += ch;
            }
        }
        return out;
    }

    function daysInFebruary(year) {
        return (year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0)) ? 29 : 28;
    }

    function daysInMonthMap() {
        var days = {};
        for (var i = 1; i <= 12; i++) {
            if (i === 4 || i === 6 || i === 9 || i === 11) {
                days[i] = 30;
            } else if (i === 2) {
                days[i] = 29;
            } else {
                days[i] = 31;
            }
        }
        return days;
    }

    function isDate(dtStr) {
        var daysInMonth = daysInMonthMap();
        var pos1 = dtStr.indexOf(DT_CH);
        var pos2 = dtStr.indexOf(DT_CH, pos1 + 1);
        if (pos1 === -1 || pos2 === -1) {
            return 'format';
        }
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
        if (month < 1 || month > 12) {
            return 'month';
        }
        if (day < 1 || day > 31 || (month === 2 && day > daysInFebruary(year)) || day > daysInMonth[month]) {
            return 'day';
        }
        if (strYear.length !== 4 || year === 0 || year < MIN_YEAR || year > MAX_YEAR) {
            return 'year';
        }
        if (dtStr.indexOf(DT_CH, pos2 + 1) !== -1 || !isInteger(stripCharsInBag(dtStr, DT_CH))) {
            return 'date';
        }
        return true;
    }

    function valDate(dateBox, invalidDatePrefix) {
        try {
            var dateString = dateBox.value;
            if (dateString === '') {
                return true;
            }
            var parts = dateString.split('/');
            var orderString = parts[1] + '/' + parts[2] + '/' + parts[0];
            var pass = isDate(orderString);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field ' + dateBox.name);
                dateBox.focus();
                return false;
            }
        } catch (ex) {
            window.alert(invalidDatePrefix + dateBox.name);
            dateBox.focus();
            return false;
        }
        return true;
    }

    function checkAllDates(form) {
        var names = splitNames(form.dataset.dateFields);
        var invalidDatePrefix = form.dataset.msgInvalidDatePrefix || 'Invalid date in field ';
        for (var i = 0; i < names.length; i++) {
            var field = form.elements[names[i]];
            if (field && !valDate(field, invalidDatePrefix)) {
                return false;
            }
        }
        return true;
    }

    function checkAllNumbers(form) {
        var intNames = splitNames(form.dataset.intFields);
        var numberMsg = form.dataset.msgNumber || 'You must type in a number in the field.';
        for (var i = 0; i < intNames.length; i++) {
            var intField = form.elements[intNames[i]];
            if (intField && !isInteger(intField.value)) {
                window.alert(numberMsg);
                intField.value = '';
                intField.focus();
                return false;
            }
        }
        var currencyNames = splitNames(form.dataset.currencyFields);
        var currencyMsg = form.dataset.msgCurrency || 'You must type in a currency amount in the field.';
        for (var j = 0; j < currencyNames.length; j++) {
            var currencyField = form.elements[currencyNames[j]];
            if (currencyField && !isCurrency(currencyField.value)) {
                window.alert(currencyMsg);
                currencyField.value = '';
                currencyField.focus();
                return false;
            }
        }
        return true;
    }

    function isSafePopupUrl(url) {
        if (!url || url.indexOf('//') === 0) {
            return false;
        }
        if (/^https?:\/\//i.test(url)) {
            return true;
        }
        return !/^[a-z][a-z0-9+.-]*:/i.test(url);
    }

    function saveAction(control, event, isExit) {
        var form = formOf(control);
        if (!form) {
            return;
        }
        if (form.elements.submit) {
            form.elements.submit.value = isExit ? 'exit' : 'save';
        }
        if (isExit) {
            form.action = "form/SaveFormAndClose";
        } else {
            form.action = "form/SaveForm";
        }
        var ok = checkAllDates(form) && checkAllNumbers(form);
        if (ok) {
            var promptText = isExit ? form.dataset.msgSaveExit : form.dataset.msgWannaSave;
            ok = window.confirm(promptText || 'Are you sure?');
        }
        if (!ok) {
            event.preventDefault();
        }
    }

    carlosPage.start('clinicalPartB', function (form) {
        if (form.dataset.focusOnLoad === 'true') {
            window.focus();
        }
        if (form.dataset.resize) {
            var dims = form.dataset.resize.split('x');
            if (dims.length === 2) {
                var w = parseInt(dims[0], 10);
                var h = parseInt(dims[1], 10);
                if (w > 0 && h > 0) {
                    window.resizeTo(w, h);
                }
            }
        }
    });

    carlosPage.on('click', {
        'clinicalPartB.save': function (control, event) {
            saveAction(control, event, false);
        },
        'clinicalPartB.saveExit': function (control, event) {
            saveAction(control, event, true);
        },
        'clinicalPartB.exit': function (control, event) {
            event.preventDefault();
            var form = formOf(control);
            var message = (form && form.dataset.msgNotSave)
                || 'Are you sure you wish to exit without saving your changes?';
            if (window.confirm(message)) {
                window.close();
            }
        },
        'clinicalPartB.print': function (control) {
            var form = formOf(control);
            if (form && form.dataset.validateOnPrint === 'true') {
                if (form.elements.submit) {
                    form.elements.submit.value = 'print';
                }
                if (!checkAllDates(form)) {
                    return;
                }
            }
            window.print();
        },
        'clinicalPartB.toggle': function (control) {
            var form = formOf(control);
            if (!form) {
                return;
            }
            var target = form.elements[control.dataset.target];
            if (!target) {
                return;
            }
            var field = control.dataset.index !== undefined
                ? target[Number(control.dataset.index)]
                : target;
            if (field) {
                field.checked = !field.checked;
            }
        },
        'clinicalPartB.popup': function (control, event) {
            event.preventDefault();
            var url = control.dataset.popupUrl || '';
            if (!isSafePopupUrl(url)) {
                return;
            }
            var windowprops = 'height=700,width=960,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=no,screenX=50,screenY=50,top=20,left=20';
            var popup = window.open(url, 'palliativeCare', windowprops);
            if (popup && popup.opener == null) {
                popup.opener = self;
            }
        }
    });
}());
