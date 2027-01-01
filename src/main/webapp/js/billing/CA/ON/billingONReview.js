/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONReview.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        search3rdBillAddrUrl: '',
        addDxUrl: '',
        currentDxUrl: '',
        demographicNo: '',
        msgEnterNumbers: '',
        msgEnterValidFee: '',
        msgNothingSelected: '',
        msgConfirmAddDxRegistry: '',
        percJsHandlers: []
    };

    let bClick = false;

    function parseSettings(raw) {
        if (!raw) {
            return {};
        }
        try {
            return JSON.parse(raw);
        } catch (err) {
            return {};
        }
    }

    function updateElement(id, data) {
        const element = document.getElementById(id);
        if (element) {
            element.value = data;
        }
    }

    function popupPage(height, width, url) {
        const windowProps = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open('' + url, 'billcorrection', windowProps);
        if (popup !== null) {
            if (popup.opener === null) {
                popup.opener = window;
            }
            popup.focus();
        }
    }

    function checkTotal() {
        const totalField = document.getElementById('total');
        // Invalid/duplicate reviews offer only Back to Edit and no total field.
        if (!totalField) {
            return !bClick;
        }
        if (Number.isNaN(Number(totalField.value))) {
            window.alert(config.msgEnterValidFee);
            return false;
        }
        return true;
    }

    function showTotal() {
        const payMethodZero = document.getElementById('payMethod_0');
        if (payMethodZero !== null) {
            payMethodZero.checked = true;
        }
        const totalField = document.getElementById('total');
        if (!totalField) {
            return;
        }
        const stotalField = document.getElementById('stotal');
        if (stotalField !== null) {
            stotalField.value = totalField.value;
        }
    }

    function calculatePayment() {
        let payment = 0.00;
        document.querySelectorAll("input[id^='paid_']").forEach(function (el) {
            if (el !== null && el.value.length > 0) {
                payment = (parseFloat(payment) + parseFloat(el.value)).toFixed(2);
            }
        });
        const paymentEl = document.getElementById('payment');
        if (paymentEl !== null) {
            paymentEl.value = payment;
            updateElement('total_payment', payment);
        }
    }

    function calculateDiscount() {
        let discount = 0.00;
        document.querySelectorAll("input[id^='discount_']").forEach(function (el) {
            if (el !== null && el.value.length > 0) {
                discount = (parseFloat(discount) + parseFloat(el.value)).toFixed(2);
            }
        });
        updateElement('discount', discount);
        updateElement('total_discount', discount);
    }

    // Sums percentage premium values in exact ten-thousandths and rounds half-up to cents, as the
    // server's RoundingMode.HALF_UP does; binary floating point rounded "1.0050" down to 1.00.
    // Returns a "0.00"-style string, or null when a value does not parse.
    function percentSubtotal(values) {
        let sum = 0;
        for (let i = 0; i < values.length; i++) {
            const match = /^(-?)(\d+)(?:\.(\d{1,4}))?$/.exec(String(values[i]).trim());
            if (!match) {
                return null;
            }
            const tenThousandths = Number(match[2]) * 10000 + Number((match[3] || '').padEnd(4, '0'));
            sum += match[1] === '-' ? -tenThousandths : tenThousandths;
        }
        const cents = Math.sign(sum) * Math.floor((Math.abs(sum) + 50) / 100);
        return (cents / 100).toFixed(2);
    }

    function calculateTotal() {
        let total = 0.00;
        document.querySelectorAll("input[id^='percCodeSubtotal_']").forEach(function (el) {
            if (el !== null && el.value.length > 0) {
                total = (parseFloat(total) + parseFloat(el.value)).toFixed(2);
            }
        });
        updateElement('total', total);
        updateElement('gstBilledTotal', total);
        updateElement('stotal', total);
    }

    function initializeTotalField() {
        const form = document.forms.titlesearch;
        if (!form || !form.elements.total) {
            return;
        }
        let ntotal = 0.00;
        for (let i = 0; i < form.elements.length; i++) {
            const el = form.elements[i];
            if (el.name && el.name.indexOf('percCodeSubtotal') >= 0) {
                ntotal += el.value * 100;
            }
        }
        let stotal = (ntotal / 100) + '';
        if (stotal.indexOf('.') < 0) {
            stotal += '.00';
        } else if ((stotal.length - stotal.indexOf('.')) <= 2) {
            stotal += '00'.substring(0, (stotal.length - stotal.indexOf('.') - 1));
        }
        form.elements.total.value = Number(stotal).toFixed(2);
    }

    function onCheckMaster() {
        const form = document.forms.titlesearch;
        if (!form) {
            return;
        }
        for (const handler of config.percJsHandlers || []) {
            const nMin = Number(handler.min);
            const nMax = Number(handler.max);
            const checkControl = form.elements['percCode_' + handler.iCheckNo];
            const subtotalEl = form.elements['percCodeSubtotal_' + handler.iCheckNo];
            if (!checkControl || !subtotalEl) {
                continue;
            }
            const percValues = [];
            if (checkControl.length === undefined) {
                if (checkControl.checked) {
                    percValues.push(checkControl.value);
                }
            } else {
                for (let n = 0; n < checkControl.length; n++) {
                    if (checkControl[n].checked) {
                        percValues.push(checkControl[n].value);
                    }
                }
            }
            let subtotal = percentSubtotal(percValues);
            if (subtotal === null) {
                subtotal = '0.00';
            }
            subtotalEl.value = subtotal;
            if (nMin > Number(subtotalEl.value)) {
                subtotalEl.value = handler.min;
            } else if (nMax < Number(subtotalEl.value)) {
                subtotalEl.value = handler.max;
            }
        }
        calculateTotal();
    }

    function validatePaymentNumeric(idx) {
        const subtotalEl = document.getElementById('percCodeSubtotal_' + idx);
        const paidEl = document.getElementById('paid_' + idx);
        if (!subtotalEl || !paidEl) {
            return;
        }
        const regexNumeric = /^([1-9]\d{0,9}|0)(\.\d{1,2})?$/;
        if (!regexNumeric.test(paidEl.value)) {
            paidEl.value = subtotalEl.value;
            window.alert(config.msgEnterNumbers);
        }
    }

    function validateDiscountNumeric(idx) {
        const discountEl = document.getElementById('discount_' + idx);
        if (!discountEl) {
            return;
        }
        if (discountEl.value.length === 0) {
            discountEl.value = '0.00';
            return;
        }
        const regexNumeric = /^([1-9]\d{0,9}|0)(\.\d{1,2})?$/;
        if (!regexNumeric.test(discountEl.value)) {
            discountEl.value = '0.00';
            window.alert(config.msgEnterNumbers);
        }
    }

    function validateFeeNumeric(idx) {
        const feeEl = document.getElementById('percCodeSubtotal_' + idx);
        if (!feeEl) {
            return;
        }
        if (feeEl.value.length === 0) {
            feeEl.value = '0.00';
            return;
        }
        const regexNumeric = /^([1-9]\d{0,9}|0)(\.\d{1,2})?$/;
        if (!regexNumeric.test(feeEl.value)) {
            feeEl.value = '0.00';
            window.alert(config.msgEnterNumbers);
        }
    }

    function onTotalChanged() {
        const totalEl = document.getElementById('total');
        if (!totalEl) {
            return;
        }
        const regexNumeric = /^([1-9]\d{0,9}|0)(\.\d{1,2})?$/;
        if (!regexNumeric.test(totalEl.value)) {
            calculateTotal();
            window.alert(config.msgEnterNumbers);
            return;
        }
        const total = totalEl.value;
        updateElement('gstBilledTotal', total);
        updateElement('stotal', total);
    }

    function toggle(id) {
        const el = document.getElementById(id);
        if (!el) {
            return;
        }
        el.style.display = window.getComputedStyle(el).display === 'block' ? 'none' : 'block';
    }

    function validateItems() {
        let hasChecked = false;
        const dxChecks = document.getElementsByName('xml_research');
        for (let idx = 0; idx < dxChecks.length; ++idx) {
            if (dxChecks[idx].checked) {
                hasChecked = true;
                break;
            }
        }
        if (!hasChecked) {
            window.alert(config.msgNothingSelected);
            return false;
        }
        return window.confirm(config.msgConfirmAddDxRegistry);
    }

    async function getNewCurrentDxCodeList() {
        const target = document.getElementById('dxFullListing');
        if (!target) {
            return;
        }
        const rand = Math.round(Math.random() * 1000000);
        const url = config.currentDxUrl
            + '?demographicNo=' + encodeURIComponent(config.demographicNo)
            + '&rand=' + rand;
        try {
            await window.carlosPage.load(target, url);
        } catch (err) {
            window.alert(err.message || String(err));
        }
    }

    async function addToDiseaseRegistry() {
        if (!validateItems()) {
            return;
        }
        const dxForm = document.getElementById('dxForm');
        const dxListing = document.getElementById('dxListing');
        if (!dxForm || !dxListing) {
            return;
        }
        try {
            const response = await window.carlosPage.send(config.addDxUrl, new FormData(dxForm));
            const html = await response.text();
            await window.carlosPage.insert(dxListing, html);
            await getNewCurrentDxCodeList();
        } catch (err) {
            window.alert(err.message || String(err));
        }
    }

    window.carlosPage.start('billing.review', function (form) {
        config = {
            search3rdBillAddrUrl: form.dataset.searchAddrUrl || '',
            addDxUrl: form.dataset.addDxUrl || '',
            currentDxUrl: form.dataset.currentDxUrl || '',
            demographicNo: form.dataset.demographicNo || '',
            msgEnterNumbers: form.dataset.msgEnterNumbers || '',
            msgEnterValidFee: form.dataset.msgEnterValidFee || '',
            msgNothingSelected: form.dataset.msgNothingSelected || '',
            msgConfirmAddDxRegistry: form.dataset.msgConfirmAddDx || '',
            percJsHandlers: parseSettings(form.dataset.percHandlers)
        };
        if (!Array.isArray(config.percJsHandlers)) {
            config.percJsHandlers = [];
        }
        initializeTotalField();
        showTotal();
        calculatePayment();
    });

    window.carlosPage.on('submit', {
        'billing.review.save': function (_form, event) {
            const payee = document.getElementById('payee');
            if (payee) {
                updateElement('payeename', payee.value);
            }
            const ok = checkTotal();
            bClick = false;
            if (!ok) {
                event.preventDefault();
            }
        }
    });

    window.carlosPage.on('blur', {
        'billing.review.calculateTotal': function () {
            calculateTotal();
        },
        'billing.review.calculatePayment': function () {
            calculatePayment();
        },
        'billing.review.calculateDiscount': function () {
            calculateDiscount();
        }
    });

    window.carlosPage.on('change', {
        'billing.review.validateFee': function (input) {
            validateFeeNumeric(input.dataset.idx || '');
        },
        'billing.review.validatePayment': function (input) {
            validatePaymentNumeric(input.dataset.idx || '');
        },
        'billing.review.validateDiscount': function (input) {
            validateDiscountNumeric(input.dataset.idx || '');
        },
        'billing.review.totalChanged': function () {
            onTotalChanged();
        }
    });

    window.carlosPage.on('click', {
        'billing.review.clickSave': function () {
            bClick = true;
        },
        'billing.review.checkMaster': function () {
            onCheckMaster();
        },
        'billing.review.scriptAttach': function (button) {
            const target = button.dataset.target || '';
            popupPage('600', '700', config.search3rdBillAddrUrl + '?param=' + encodeURIComponent(target));
        },
        'billing.review.toggle': function (button) {
            toggle(button.dataset.target || '');
        },
        'billing.review.addToDiseaseRegistry': function () {
            addToDiseaseRegistry();
        }
    });

    window.carlosPage.on('dblclick', {
        'billing.review.settlePayment': function () {
            const form = document.forms.titlesearch;
            if (form && form.elements.payment && form.elements.total) {
                form.elements.payment.value = form.elements.total.value;
            }
        }
    });
}());
