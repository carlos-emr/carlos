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
 * Modifications by CARLOS Contributors, 2027: derived from billing/CA/BC/adjustBill.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        contextPath: '',
        demoNo: '',
        billingCode: '',
        gst: 0,
        wcbBill: false,
        wcbId: '',
        curYear: '',
        curMonth: '',
        closeOnLoad: false,
        msgMaxCharacters: 'Maximum {0} characters',
        msgNumeric: 'Item value must be numeric.',
        msgBelowMax: 'Item value must be below $100000',
        msgDecimals: 'Item value has a maximum of 2 decimal places',
        msgSelectWcb: 'Please select a WCB form',
        msgValidUnit: 'You must enter a valid billing unit/quantity.',
        msgValidDate: 'Enter the billing date as year, month and day, for example 20260131.'
    };
    let formSavedBound = false;

    function hideElementById(id) {
        const el = document.getElementById(id);
        if (el) {
            el.style.display = 'none';
        }
    }

    function showElementById(id) {
        const el = document.getElementById(id);
        if (el) {
            el.style.display = '';
        }
    }

    function checkTextLimit(textField, maximumLength) {
        if (!textField) {
            return;
        }
        if (textField.value.length > maximumLength + 1) {
            window.alert(config.msgMaxCharacters.replace('{0}', String(maximumLength)));
        }
        if (textField.value.length > maximumLength) {
            textField.value = textField.value.substring(0, maximumLength);
        }
    }

    function correspondenceNote() {
        const form = document.forms.reprocessBilling;
        if (!form || !form.correspondenceCode) {
            return;
        }
        const value = form.correspondenceCode.value;
        if (value === '0' || value === 'C') {
            hideElementById('CORRESPONDENCENOTE');
        } else {
            showElementById('CORRESPONDENCENOTE');
        }
    }

    function checkDebitRequest() {
        const form = document.forms.reprocessBilling;
        if (!form || !form.submissionCode) {
            return;
        }
        const debit = form.submissionCode.value === 'E';
        // The Enter key presses the first button of a form, also a hidden one. A disabled one does nothing.
        const resubmit = document.getElementById('submitButton');
        if (resubmit) {
            resubmit.disabled = !debit;
        }
        if (debit) {
            showElementById('DEBITREQUEST');
            showElementById('submitButton');
        } else {
            hideElementById('DEBITREQUEST');
            hideElementById('submitButton');
        }
    }

    function showRecord() {
        const section = document.getElementById('SENDRECORD');
        if (!section) {
            return;
        }
        if (section.style.display === 'none' || section.classList.contains('bc-adjust-hidden')) {
            section.classList.remove('bc-adjust-hidden');
            showElementById('SENDRECORD');
        } else {
            hideElementById('SENDRECORD');
        }
    }

    function rs(name, url, width, height, returnWindow) {
        const args = 'width=' + width + ',height=' + height + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        const remote = window.open(url, name, args);
        if (remote != null && remote.opener == null) {
            remote.opener = window.self;
        }
        if (returnWindow === 1) {
            return remote;
        }
        return null;
    }

    function popup(height, width, url, windowName) {
        const windowProps = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const opened = window.open(url, windowName, windowProps);
        if (opened != null) {
            if (opened.opener == null) {
                opened.opener = window.self;
            }
            opened.focus();
        }
        return false;
    }

    function attachDx(elementName) {
        const form = document.forms.reprocessBilling;
        if (!form || !form.elements[elementName]) {
            return;
        }
        const t0 = encodeURIComponent(form.elements[elementName].value);
        const url = config.contextPath + '/billing/CA/BC/ViewBillingDigNewSearch?name=' + t0
            + '&name1=&name2=&search=&formElement=' + encodeURIComponent(elementName)
            + '&formName=reprocessBilling';
        const opened = rs('att', url, 820, 660, 1);
        if (opened) {
            opened.focus();
        }
    }

    function attachReferral(elementName) {
        const form = document.forms.reprocessBilling;
        if (!form || !form.elements[elementName]) {
            return;
        }
        const t0 = encodeURIComponent(form.elements[elementName].value);
        const url = config.contextPath + '/billing/CA/BC/ViewBillingReferCodeSearch?name=' + t0
            + '&name1=&name2=&search=&formElement=' + encodeURIComponent(elementName)
            + '&formName=reprocessBilling';
        const opened = rs('att', url, 600, 600, 1);
        if (opened) {
            opened.focus();
        }
    }

    function popFeeItemList(formName, field) {
        const serviceDate = document.getElementById('serviceDate').value;
        const searchStr = document.forms[formName].elements[field].value;
        const providerNo = document.getElementById('providerNo').value;
        const url = config.contextPath + '/billing/CA/BC/support/BillingFeeItem'
            + '?form=' + encodeURIComponent(formName)
            + '&field=' + encodeURIComponent(field)
            + '&feeField=billingAmount&corrections=1'
            + '&searchStr=' + encodeURIComponent(searchStr)
            + '&serviceDate=' + encodeURIComponent(serviceDate)
            + '&providerNo=' + encodeURIComponent(providerNo);
        popup(400, 575, url, field);
    }

    function validateNum(el) {
        const val = el.value;
        const tval = '' + val;
        if (Number.isNaN(Number(val))) {
            window.alert(config.msgNumeric);
            el.select();
            el.focus();
            return false;
        }
        if (Number(val) >= 99999.99) {
            window.alert(config.msgBelowMax);
            el.select();
            el.focus();
            return false;
        }
        const decLen = tval.indexOf('.');
        if (decLen !== -1 && (tval.length - decLen) > 3) {
            window.alert(config.msgDecimals);
            el.select();
            el.focus();
            return false;
        }
        return true;
    }

    function isNumeric(value) {
        return !Number.isNaN(parseFloat(value)) && Number.isFinite(Number(value));
    }

    // Year, month and day in that order, together or with one kind of separator.
    function namesOneDay(typed) {
        const parts = /^(\d{4})([-\/.])(\d{1,2})\2(\d{1,2})$/.exec(typed) || /^(\d{4})()(\d{2})(\d{2})$/.exec(typed);
        if (!parts || parts[1] === '0000') {
            return false;
        }
        const day = new Date(0);
        day.setUTCFullYear(Number(parts[1]), Number(parts[3]) - 1, Number(parts[4]));
        return day.getUTCMonth() === Number(parts[3]) - 1 && day.getUTCDate() === Number(parts[4]);
    }

    function checkSubmitType() {
        const statusEl = document.getElementById('status');
        const billType = statusEl ? statusEl.value : '';
        if (billType === 'W') {
            const firstForm = document.forms[0];
            if (!firstForm || firstForm.WCBid == null || firstForm.WCBid.value === '') {
                window.alert(config.msgSelectWcb);
                return false;
            }
        }
        // Simple validation to prevent billing unit being invalid.
        const billingUnit = document.getElementById('billingUnit').value;
        if (!isNumeric(billingUnit)) {
            window.alert(config.msgValidUnit);
            return false;
        }
        // The server refuses the same dates. An old bill can keep a text that nobody changes.
        const serviceDate = document.getElementById('serviceDate');
        if (serviceDate.value !== serviceDate.defaultValue && !namesOneDay(serviceDate.value.trim())) {
            window.alert(config.msgValidDate);
            return false;
        }
        return true;
    }

    function calculateFee() {
        const billValue = document.getElementById('billValue').value;
        const billUnit = document.getElementById('billingUnit').value;
        const withGst = document.getElementById('isGst').value === 'true';
        const gst = config.gst;
        let subTotal = billValue * billUnit;
        if (withGst && gst > 0) {
            const gstVal = gst / 100;
            const gstTotal = gstVal * subTotal;
            document.getElementById('gstTotal').value = (Math.round(gstTotal * 100) / 100).toFixed(2);
            subTotal += gstTotal;
        } else {
            document.getElementById('gstTotal').value = '0.00';
        }
        const roundedValue = Math.round(subTotal * 100) / 100;
        document.getElementById('billingAmount').value = roundedValue.toFixed(2);
    }

    function calculateGst() {
        const billAmount = document.getElementById('billingAmount').value;
        const withGst = document.getElementById('isGst').value === 'true';
        const gst = config.gst;
        if (withGst && gst > 0) {
            const gstTotal = (gst / (100 + gst)) * billAmount;
            document.getElementById('gstTotal').value = (Math.round(gstTotal * 100) / 100).toFixed(2);
        } else {
            document.getElementById('gstTotal').value = '0.00';
        }
    }

    function callReplacementWebService(url, id) {
        const randNum = Math.round(Math.random() * 1000000);
        const params = 'demographicNo=' + encodeURIComponent(config.demoNo)
            + '&wcb=&billingcode=' + encodeURIComponent(config.billingCode)
            + '&rand=' + randNum;
        if (window.CarlosAjax && typeof window.CarlosAjax.updater === 'function') {
            window.CarlosAjax.updater(id, url, {method: 'get', parameters: params});
        }
    }

    function replaceWCB(id) {
        const url = config.contextPath + '/billing/CA/BC/ViewWcbForms?wcbid=' + encodeURIComponent(String(id));
        callReplacementWebService(url, 'wcbForms');
    }

    function toggleWCB() {
        const statusType = document.getElementById('status');
        const target = document.getElementById('wcbForms');
        if (!statusType || !target) {
            return;
        }
        if (statusType.value === 'W') {
            replaceWCB('0');
        } else {
            target.innerHTML = '';
        }
    }

    function handleFormSaved(event) {
        const detail = event.detail || {};
        const wcbForms = document.getElementById('wcbForms');
        if (detail.form === 'bc-wcb'
                && /^[1-9]\d*$/.test(detail.record)
                && String(detail.demographicNo) === config.demoNo
                && wcbForms && wcbForms.childElementCount) {
            replaceWCB(detail.record);
        }
    }

    // Exported for billTypeFrag.js and WCB popup interactions.
    window.replaceWCB = replaceWCB;
    window.toggleWCB = toggleWCB;

    carlosPage.start('billing.bc.adjustBill.init', function (el) {
        config = {
            contextPath: el.dataset.contextPath || '',
            demoNo: el.dataset.demoNo || '',
            billingCode: el.dataset.billingCode || '',
            gst: Number(el.dataset.gst || '0') || 0,
            wcbBill: el.dataset.wcbBill === 'true',
            wcbId: el.dataset.wcbId || '',
            curYear: el.dataset.curYear || '',
            curMonth: el.dataset.curMonth || '',
            closeOnLoad: el.dataset.closeOnLoad === 'true',
            msgMaxCharacters: el.dataset.msgMaxCharacters || config.msgMaxCharacters,
            msgNumeric: el.dataset.msgNumeric || config.msgNumeric,
            msgBelowMax: el.dataset.msgBelowMax || config.msgBelowMax,
            msgDecimals: el.dataset.msgDecimals || config.msgDecimals,
            msgSelectWcb: el.dataset.msgSelectWcb || config.msgSelectWcb,
            msgValidUnit: el.dataset.msgValidUnit || config.msgValidUnit,
            msgValidDate: el.dataset.msgValidDate || config.msgValidDate
        };

        if (config.closeOnLoad) {
            window.close();
        }
        window.focus();
        checkDebitRequest();
        correspondenceNote();
        if (config.wcbBill) {
            replaceWCB(config.wcbId);
        }
        if (!formSavedBound) {
            formSavedBound = true;
            window.addEventListener('carlos:form-saved', handleFormSaved);
        }
        if (typeof window.Calendar === 'object' && window.Calendar && typeof window.Calendar.setup === 'function') {
            window.Calendar.setup({
                inputField: 'serviceDate',
                ifFormat: '%Y%m%d',
                showsTime: false,
                button: 'hlSDate',
                singleClick: true,
                step: 1
            });
            window.Calendar.setup({
                inputField: 'debitRequestDate',
                ifFormat: '%Y%m%d',
                showsTime: false,
                button: 'hlADate',
                singleClick: true,
                step: 1
            });
        }
    });

    carlosPage.on('submit', {
        'billing.bc.adjustBill.checkSubmit': function (_form, event) {
            if (checkSubmitType() === false) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('click', {
        'billing.bc.adjustBill.searchFeeItem': function (_control, event) {
            event.preventDefault();
            popFeeItemList('reprocessBilling', 'service_code');
        },
        'billing.bc.adjustBill.recalculate': function () {
            calculateFee();
        },
        'billing.bc.adjustBill.attachDx': function (control, event) {
            event.preventDefault();
            attachDx(control.dataset.field);
        },
        'billing.bc.adjustBill.attachReferral': function (control, event) {
            event.preventDefault();
            attachReferral(control.dataset.field);
        },
        'billing.bc.adjustBill.checkSubmitClick': function () {
            checkSubmitType();
        },
        'billing.bc.adjustBill.showRecord': function (control, event) {
            event.preventDefault();
            showRecord();
        },
        'billing.bc.adjustBill.calendarPopup': function (_control, event) {
            event.preventDefault();
            const url = config.contextPath + '/billing/CA/BC/ViewBillingCalendarPopup?year='
                + encodeURIComponent(config.curYear) + '&month=' + encodeURIComponent(config.curMonth)
                + '&type=&returnForm=serviceform&returnItem=xml_vdate';
            rs('billingcalendar', url, 380, 300, 0);
        }
    });

    carlosPage.on('change', {
        'billing.bc.adjustBill.validateAndGst': function (control) {
            validateNum(control);
            calculateGst();
        },
        'billing.bc.adjustBill.checkDebitRequest': function () {
            checkDebitRequest();
        },
        'billing.bc.adjustBill.correspondenceNote': function () {
            correspondenceNote();
        }
    });

    carlosPage.on('keyup', {
        'billing.bc.adjustBill.checkTextLimit': function (control) {
            const max = Number(control.dataset.maxLength || '400');
            checkTextLimit(control, max);
        }
    });
}());
