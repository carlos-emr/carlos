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
 * Client-side behavior for the Annual Health Review forms and print view.
 */
(function () {
    'use strict';

    var dtCh = '/';
    var minYear = 1900;
    var maxYear = 3100;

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

    function valDate(dateBox, invalidPrefix) {
        if (!dateBox) {
            return true;
        }
        try {
            var dateString = dateBox.value;
            if (dateString === '') {
                return true;
            }
            var dt = dateString.split('/');
            var orderString = dt[1] + '/' + dt[2] + '/' + dt[0];
            var pass = isDate(orderString);
            if (pass !== true) {
                window.alert('Invalid ' + pass + ' in field ' + dateBox.name);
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
        var prefix = form.dataset.msgInvalidDate || 'Invalid date in field ';
        var ok = true;
        if (valDate(form.formDate, prefix) === false) {
            ok = false;
        } else if (form.lmp && valDate(form.lmp, prefix) === false) {
            ok = false;
        }
        return ok;
    }

    function popupPage(vheight, vwidth, varpage) {
        var page = '' + varpage;
        var windowprops = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=5,left=5';
        window.open(page, 'aplan', windowprops);
    }

    function popupOscarCon(vheight, vwidth, varpage, title) {
        var windowprops = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        var popup = window.open(varpage, title || 'Consultation', windowprops);
        if (popup) {
            popup.focus();
        }
    }

    function formOf(control) {
        return control.closest('form') || document.forms[0];
    }

    window.carlosPage.start('annual', function () {
        window.focus();
    });

    window.carlosPage.on('click', {
        'annual.save': function (control, event) {
            var form = formOf(control);
            form.submit.value = 'save';
            form.action = "form/SaveForm";
            var ok = checkAllDates(form);
            if (ok) {
                ok = window.confirm(form.dataset.msgWannaSave || 'Are you sure you want to save this form?');
            }
            if (!ok) {
                event.preventDefault();
            }
        },
        'annual.save-exit': function (control, event) {
            var form = formOf(control);
            form.submit.value = 'exit';
            form.action = "form/SaveFormAndClose";
            var ok = checkAllDates(form);
            if (ok) {
                ok = window.confirm(form.dataset.msgSaveExit || 'Are you sure you wish to save and close this window?');
            }
            if (!ok) {
                event.preventDefault();
            }
        },
        'annual.exit': function (control, event) {
            if (!window.onExit()) {
                event.preventDefault();
            }
        },
        'annual.print': function (control, event) {
            var form = formOf(control);
            if (checkAllDates(form)) {
                window.print();
            } else {
                event.preventDefault();
            }
        },
        'annual.print-direct': function () {
            window.print();
        },
        'annual.close': function () {
            window.close();
        },
        'annual.print-page': function (control) {
            popupPage(700, 950, control.dataset.url);
        },
        'annual.consult': function (control) {
            popupOscarCon(700, 960, control.dataset.url, control.dataset.title);
        },
        'annual.popup': function (control, event) {
            event.preventDefault();
            popupPage(700, 950, control.dataset.url);
        }
    });
}());
