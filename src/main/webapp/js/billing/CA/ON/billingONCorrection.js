/**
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/billingONCorrection.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var contextPath = '';
    var awnd = null;
    var _providers = {};

    function setfocus() {
        if (document.form1 && document.form1.billing_no) {
            document.form1.billing_no.focus();
            document.form1.billing_no.select();
        }
    }

    function rs(n, u, w, h, x) {
        var args = 'width=' + w + ',height=' + h + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        var remote = window.open(u, n, args);
        if (remote != null) {
            if (remote.opener == null) {
                remote.opener = self;
            }
        }
        if (x === 1) {
            return remote;
        }
    }

    function ScriptAttach() {
        var f0 = encodeURIComponent(document.forms[1].xml_diagnostic_detail.value);
        var f1 = encodeURIComponent(document.forms[1].xml_dig_search1.value);
        awnd = rs('att', contextPath + '/billing/CA/ON/ViewBillingDigSearch?name=' + f0 + '&search=' + f1, 600, 600, 1);
        if (awnd) {
            awnd.focus();
        }
    }

    function referralScriptAttach2(elementName, name2) {
        var d = elementName;
        var t0 = encodeURIComponent("document.forms[1].elements['" + d + "'].value");
        var t1 = encodeURIComponent("document.forms[1].elements['" + name2 + "'].value");
        awnd = rs('att', contextPath + '/billing/CA/ON/ViewSearchRefDoc?param=' + t0 + '&param2=' + t1, 600, 600, 1);
        if (awnd) {
            awnd.focus();
        }
    }

    function scScriptAttach(nameF) {
        var f0 = encodeURIComponent(document.forms[1].elements[nameF].value);
        var f1 = encodeURIComponent("document.forms[1].elements['" + nameF + "'].value");
        awnd = rs('att', contextPath + '/billing/CA/ON/ViewBillingCodeSearch?name=' + f0 + '&search=&name1=&name2=&nameF=' + f1, 600, 600, 1);
        if (awnd) {
            awnd.focus();
        }
    }

    function search3rdParty(elementName) {
        var d = elementName;
        var t0 = encodeURIComponent("document.forms[1].elements['" + d + "'].value");
        popupPage('600', '700', contextPath + '/billing/CA/ON/ViewOnSearch3rdBillAddr?param=' + t0);
    }

    function validateNum(el) {
        var val = el.value;
        var tval = '' + val;

        if (isNaN(val)) {
            alert('Item value must be numeric.');
            el.select();
            el.focus();
            return false;
        }
        if (val > 999999.99) {
            alert('Item value must be below $1000000');
            el.select();
            el.focus();
            return false;
        }
        var decLen = tval.indexOf('.');
        if (decLen !== -1 && (tval.length - decLen) > 3) {
            alert('Item value has a maximum of 2 decimal places');
            el.select();
            el.focus();
            return false;
        }

        return true;
    }

    function validateAllItems() {
        var provider = document.getElementById('provider_no');
        if (provider.options[provider.selectedIndex].value === '') {
            alert('Billing providers must be set');
            return false;
        }

        var billamt;
        // The page renders max(items, 6) fee rows; look each id up on its own because a
        // prefix selector would also match the billingamounttmp* shadow inputs.
        for (var idx = 0; (billamt = document.getElementById('billingamount' + idx)) != null; ++idx) {
            if (!validateNum(billamt)) {
                return false;
            }
        }

        var statusOpts = document.getElementById('status');
        var status = statusOpts.options[statusOpts.selectedIndex].value;
        var payPrgrmOpts = document.getElementById('payProgram');
        var payPrgrm = payPrgrmOpts.options[payPrgrmOpts.selectedIndex].value;
        var is3rdParty = true;
        if (payPrgrm === 'HCP' || payPrgrm === 'RMB' || payPrgrm === 'WCB') {
            is3rdParty = false;
        }
        if (status === 'P' && !is3rdParty) {
            alert('Pay Program does not match bill status.');
            return false;
        }

        var billingDate = document.getElementById('xml_appointment_date').value;
        var billingDt = parseDate(billingDate);
        if (billingDt != null) {
            if (billingDt > new Date()) {
                alert('Billing date cannot be in the future');
                return false;
            }
        }

        return true;
    }

    function parseDate(str) {
        if (str.length !== 10) {
            return null;
        }

        var y = str.substr(0, 4);
        var m = str.substr(5, 2) - 1;
        var d = str.substr(8, 2);
        var D = new Date(y, m, d);
        return (D.getFullYear() == y && D.getMonth() == m && D.getDate() == d) ? D : null;
    }

    function popupPage(vheight, vwidth, varpage) {
        var page = '' + varpage;
        var windowprops = 'height=' + vheight + ',width=' + vwidth + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        var popup = window.open(page, 'billcorrection', windowprops);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    function sanityCheck(id, billNoErr) {
        if (id !== '' && !billNoErr) {
            window.location.href = contextPath + '/billing/CA/ON/ViewBillingON3rdInv?billingNo=' + encodeURIComponent(id);
        } else {
            alert('Please search a valid invoice number');
        }
        return false;
    }

    function checkPayProgram(payProgram) {
        // enable 3rd party elements
        if (payProgram === 'PAT' || payProgram === 'OCF' || payProgram === 'ODS' || payProgram === 'CPP' || payProgram === 'STD' || payProgram === 'IFH') {
            document.getElementById('thirdParty').style.display = 'inline';
            document.getElementById('thirdPartyPymnt').style.display = 'inline';
            document.getElementById('billTo').disabled = false;
        } else {
            document.getElementById('thirdParty').style.display = 'none';
            document.getElementById('thirdPartyPymnt').style.display = 'none';
            document.getElementById('billTo').disabled = true;
        }
    }

    // A third-party bill renders no payment/payDate/refund/oldPayment inputs.
    function setDisabledIfPresent(id, disabled) {
        var el = document.getElementById(id);
        if (el != null) {
            el.disabled = disabled;
        }
    }

    function checkSettle(status) {
        if (status === 'S') {
            var payElem = document.getElementById('payment');
            if (payElem != null) {
                payElem.value = document.getElementById('billTotal').value;
            }
        } else if (status === 'P') {
            document.getElementById('thirdParty').style.display = 'inline';

            setDisabledIfPresent('payment', false);
            setDisabledIfPresent('oldPayment', false);
            setDisabledIfPresent('payDate', false);
            setDisabledIfPresent('refund', false);
            setDisabledIfPresent('billTo', false);
        } else {
            document.getElementById('thirdParty').style.display = 'none';
            document.getElementById('thirdPartyPymnt').style.display = 'none';

            setDisabledIfPresent('payment', true);
            setDisabledIfPresent('oldPayment', true);
            setDisabledIfPresent('payDate', true);
            setDisabledIfPresent('refund', true);
            setDisabledIfPresent('billTo', true);
        }
    }

    function changeSite(sel) {
        var providerSelect = sel.form.provider_no;
        providerSelect.replaceChildren();
        if (sel.value !== 'none') {
            (_providers[sel.value] || []).forEach(function (provider) {
                var option = document.createElement('option');
                option.value = provider.value;
                option.textContent = provider.text;
                providerSelect.appendChild(option);
            });
        }
        if (sel.selectedIndex >= 0) {
            sel.style.backgroundColor = sel.options[sel.selectedIndex].style.backgroundColor;
        }
    }

    function display3rdPartyPayments(billingNo) {
        popupPage('800', '860', contextPath + '/billing/CA/ON/billingON3rdPayments?billingNo=' + encodeURIComponent(billingNo));
    }

    function loadMultisiteProviders(siteSelect, billProvider) {
        _providers = {};
        if (!siteSelect) {
            return;
        }
        var sites = [];
        try {
            sites = JSON.parse(siteSelect.dataset.sites || '[]');
        } catch (e) {
            sites = [];
        }
        sites.forEach(function (site) {
            _providers[site.name] = (site.providers || []).map(function (provider) {
                return {
                    value: provider.providerNo,
                    text: provider.lastName + ', ' + provider.firstName
                };
            });
        });
        changeSite(siteSelect);
        var providerSelect = document.getElementById('provider_no');
        if (providerSelect) {
            providerSelect.value = billProvider || '';
        }
    }

    carlosPage.start('billing.correction', function (container) {
        contextPath = container.dataset.contextPath || '';

        loadMultisiteProviders(document.getElementById('site'), container.dataset.billProvider || '');

        if (typeof flatpickr === 'function') {
            if (container.dataset.dueDateAvailable === 'true') {
                flatpickr('#invoiceDueDate', { dateFormat: 'Y-m-d', allowInput: true });
            }
            flatpickr('#xml_appointment_date', { dateFormat: 'Y-m-d', allowInput: true });
            flatpickr('#xml_vdate', { dateFormat: 'Y-m-d', allowInput: true });
        }

        window.setTimeout(function () {
            if (typeof window.$ === 'function') {
                window.$('#alert_message').fadeTo(500, 0).slideUp(500, function () {
                    window.$(this).remove();
                });
            }
        }, 5000);

        // The page is normally embedded two iframes deep inside the EMR
        // chrome; resizeIframe lives on the outer wrapper and tells it
        // how tall to grow. When the page is opened standalone (direct
        // URL, popup, etc.) parent.parent === window, so guard the
        // call so we don't throw a TypeError on every load.
        try {
            if (window.parent && window.parent.parent
                    && typeof window.parent.parent.resizeIframe === 'function') {
                window.parent.parent.resizeIframe(document.documentElement.scrollHeight);
            }
        } catch (e) {
            // Cross-origin or detached frame — nothing to size.
        }

        setfocus();
    });

    carlosPage.on('click', {
        'billing.correction.openInvoice': function (link, event) {
            event.preventDefault();
            sanityCheck(link.dataset.billingNo || '', link.dataset.billNoErr === 'true');
        },
        'billing.correction.searchReferral': function (link, event) {
            event.preventDefault();
            referralScriptAttach2(link.dataset.param, link.dataset.param2);
        },
        'billing.correction.searchCode': function (link, event) {
            event.preventDefault();
            scScriptAttach(link.dataset.field);
        },
        'billing.correction.searchDiagnosis': function (link, event) {
            event.preventDefault();
            ScriptAttach();
        },
        'billing.correction.validateSave': function (button, event) {
            if (!validateAllItems()) {
                event.preventDefault();
            }
        },
        'billing.correction.quickSave': function (link, event) {
            event.preventDefault();
            var statusSelect = document.querySelector("select[name='status']");
            if (statusSelect) {
                statusSelect.value = link.dataset.status || '';
            }
            var saveButton = document.getElementById('saveCorrection');
            if (saveButton) {
                saveButton.click();
            }
        },
        'billing.correction.searchThirdParty': function (link, event) {
            event.preventDefault();
            search3rdParty(link.dataset.field);
        },
        'billing.correction.paymentsList': function (link, event) {
            event.preventDefault();
            display3rdPartyPayments(link.dataset.billingNo || '');
        }
    });

    carlosPage.on('change', {
        'billing.correction.statusChange': function (select) {
            if (select.selectedIndex >= 0) {
                checkSettle(select.options[select.selectedIndex].value);
            }
        },
        'billing.correction.payProgramChange': function (select) {
            if (select.selectedIndex >= 0) {
                checkPayProgram(select.options[select.selectedIndex].value);
            }
        },
        'billing.correction.siteChange': function (select) {
            changeSite(select);
        },
        'billing.correction.validateFee': function (input) {
            validateNum(input);
        }
    });
}());
