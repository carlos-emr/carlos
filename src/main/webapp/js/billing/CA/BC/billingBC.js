/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/billingBC.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {
        ctx: '',
        patientNo: '',
        apptNo: '',
        apptProviderNo: '',
        wcbQuery: '',
        newWcbClaim: false,
        showDxReference: false
    };
    let jsAssocCodes = [];
    let trayAssocCodes = [];
    let awnd = null;
    let objPopup = null;
    let shim = null;

    function parsePairs(raw) {
        if (!raw) {
            return [];
        }
        try {
            const parsed = JSON.parse(raw);
            return Array.isArray(parsed) ? parsed : [];
        } catch (_e) {
            return [];
        }
    }

    function codeEntered(svcCode) {
        const myform = document.forms[0];
        if (!myform) {
            return false;
        }
        // BillingCreateBillingController trims these codes before combining their units.
        return myform.xml_other1.value.trim() === svcCode
            || myform.xml_other2.value.trim() === svcCode
            || myform.xml_other3.value.trim() === svcCode;
    }

    // Units belong to the previous code. A blank quantity bills one unit for a newly selected service or tray.
    function setFavouriteCode(myform, row, code) {
        const field = myform['xml_other' + row];
        delete field.dataset.favouriteTray;
        field.dataset.favouriteCode = code;
        field.value = code;
        myform['xml_other' + row + '_unit'].value = '';
    }

    // clicked is the favourite checkbox the user changed; without it, the first matching box stands in.
    function addSvcCode(svcCode, clicked) {
        const myform = document.forms[0];
        if (!myform) {
            return;
        }
        const boxes = favouriteBoxes(myform, svcCode);
        const box = clicked || boxes[0];
        if (!box) {
            return;
        }
        if (box.checked) {
            if (codeEntered(svcCode)) {
                return;
            }
            if (myform.xml_other1.value === '') {
                setFavouriteCode(myform, 1, svcCode);
                myform.xml_diagnostic_detail1.value = getAssocCode(svcCode, jsAssocCodes);
            } else if (myform.xml_other2.value === '') {
                setFavouriteCode(myform, 2, svcCode);
                myform.xml_diagnostic_detail2.value = getAssocCode(svcCode, jsAssocCodes);
            } else if (myform.xml_other3.value === '') {
                setFavouriteCode(myform, 3, svcCode);
                myform.xml_diagnostic_detail3.value = getAssocCode(svcCode, jsAssocCodes);
            } else {
                window.alert('There are already three service codes entered');
                box.checked = false;
                return;
            }
        } else {
            for (let i = 0; i < boxes.length; i++) {
                if (boxes[i] !== box && boxes[i].checked) {
                    return;
                }
            }
            const row = favouriteRowToRemove(myform, svcCode);
            if (!row) {
                return;
            }
            setFavouriteCode(myform, row, '');
            myform['xml_diagnostic_detail' + row].value = '';
        }
        updateTrayCode(myform, svcCode, box.checked);
    }

    function favouriteRowToRemove(myform, svcCode) {
        let automaticRow = 0;
        let manualRow = 0;
        let matches = 0;
        let neededByService = false;
        for (let row = 1; row <= 3; row++) {
            const field = myform['xml_other' + row];
            const entered = field.value.trim();
            if (entered === svcCode) {
                matches++;
                if (field.dataset.favouriteTray === svcCode) {
                    automaticRow = row;
                } else if (field.dataset.favouriteCode === svcCode) {
                    return row;
                } else if (!manualRow) {
                    manualRow = row;
                }
            } else if (getAssocCode(entered, trayAssocCodes) === svcCode) {
                neededByService = true;
            }
        }
        return neededByService && matches === 1 ? 0 : manualRow || automaticRow;
    }

    function updateTrayCode(myform, svcCode, adding) {
        const trayCode = getAssocCode(svcCode, trayAssocCodes);
        if (trayCode === '') {
            return;
        }
        const fields = [myform.xml_other1, myform.xml_other2, myform.xml_other3];
        let automatic = -1;
        let spare = 0;
        for (let i = 0; i < fields.length; i++) {
            const entered = fields[i].value.trim();
            if (entered === trayCode) {
                if (fields[i].dataset.favouriteTray === trayCode) {
                    automatic = i;
                }
                spare++;
            } else if (getAssocCode(entered, trayAssocCodes) === trayCode) {
                spare--;
            }
        }
        const trayBoxes = favouriteBoxes(myform, trayCode);
        for (let j = 0; j < trayBoxes.length; j++) {
            if (trayBoxes[j].checked) {
                spare--;
                break;
            }
        }
        if (adding && spare < 0) {
            for (let row = 0; row < fields.length; row++) {
                if (fields[row].value === '') {
                    if (automatic >= 0) {
                        delete fields[automatic].dataset.favouriteTray;
                    }
                    setFavouriteCode(myform, row + 1, trayCode);
                    fields[row].dataset.favouriteTray = trayCode;
                    return;
                }
            }
            window.alert('There are already three service codes entered');
        } else if (!adding && spare > 0 && automatic >= 0) {
            setFavouriteCode(myform, automatic + 1, '');
        }
    }

    function favouriteBoxes(myform, svcCode) {
        const found = [];
        let all = myform.service;
        if (!all) {
            return found;
        }
        if (all.length === undefined) {
            all = [all];
        }
        for (let i = 0; i < all.length; i++) {
            if (all[i].value === svcCode) {
                found.push(all[i]);
            }
        }
        return found;
    }

    function getAssocCode(svcCode, assocCodes) {
        for (let i = 0; i < assocCodes.length; i++) {
            const row = assocCodes[i];
            if (row[0] === svcCode) {
                return row[1];
            }
        }
        return '';
    }

    function checkSelectedCodes() {
        const myform = document.forms[0];
        if (!myform || !myform.service) {
            return;
        }
        const services = myform.service.length === undefined ? [myform.service] : myform.service;
        for (let i = 0; i < services.length; i++) {
            if (services[i].checked && !codeEntered(services[i].value)) {
                services[i].checked = false;
            }
        }
    }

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

    function checkType() {
        const form = document.BillingCreateBillingForm;
        if (!form) {
            return;
        }
        if (form.xml_billtype.value === 'ICBC') {
            showElementById('ICBC');
            form.mva_claim_code.options[1].selected = true;
        } else {
            hideElementById('ICBC');
            form.mva_claim_code.options[0].selected = true;
        }
        toggleWCB();
    }

    function callReplacementWebService(url, id) {
        const target = document.getElementById(id);
        if (!target) {
            return;
        }
        const rand = Math.round(Math.random() * 1000000);
        const sep = url.indexOf('?') >= 0 ? '&' : '?';
        const fullUrl = url + sep + 'demographicNo=' + encodeURIComponent(config.patientNo) + '&wcb=&rand=' + rand;
        window.carlosPage.load(target, fullUrl).catch(function (failure) {
            console.error('Failed to load ' + id, failure);
        });
    }

    function toggleWCB() {
        const form = document.BillingCreateBillingForm;
        if (!form) {
            return;
        }
        if (!config.newWcbClaim) {
            form.fromBilling.value = form.xml_billtype.value === 'WCB' ? 'true' : 'false';
        }
        if (form.xml_billtype.value === 'WCB') {
            if (window.jQuery('#wcbForms').children().length === 0) {
                callReplacementWebService(config.ctx + '/billing/CA/BC/ViewWcbForms' + config.wcbQuery, 'wcbForms');
            }
        } else {
            window.jQuery('#wcbForms').empty();
        }
    }

    function replaceWCB(id) {
        if (typeof window.oscarLog === 'function') {
            window.oscarLog('In replaceWCB');
        }
        const url = config.ctx + '/billing/CA/BC/ViewWcbForms?wcbid=' + encodeURIComponent(id);
        callReplacementWebService(url, 'wcbForms');
        if (typeof window.oscarLog === 'function') {
            window.oscarLog('replaceWCB out == ' + url);
        }
    }

    function gotoPrivate() {
        const form = document.BillingCreateBillingForm;
        if (form && form.xml_billtype.value === 'Pri') {
            window.jQuery('#selectBillingForm').val('PRI').trigger('change');
        }
    }

    function correspondenceNote() {
        const form = document.BillingCreateBillingForm;
        if (!form) {
            return;
        }
        const value = form.correspondenceCode.value;
        if (value === '0' || value === 'C') {
            hideElementById('CORRESPONDENCENOTE');
        } else if (value === 'N' || value === 'B') {
            showElementById('CORRESPONDENCENOTE');
        }
    }

    function quickPickDiagnostic(diagnos) {
        const form = document.BillingCreateBillingForm;
        if (!form) {
            return;
        }
        if (form.xml_diagnostic_detail1.value === '') {
            form.xml_diagnostic_detail1.value = diagnos;
        } else if (form.xml_diagnostic_detail2.value === '') {
            form.xml_diagnostic_detail2.value = diagnos;
        } else if (form.xml_diagnostic_detail3.value === '') {
            form.xml_diagnostic_detail3.value = diagnos;
        } else {
            window.alert('All of the Diagnostic Coding Boxes are full');
        }
    }

    function checkTextLimit(textField, maximumlength) {
        if (!textField) {
            return;
        }
        if (textField.value.length > maximumlength + 1) {
            window.alert('Maximun ' + maximumlength + ' characters');
        }
        if (textField.value.length > maximumlength) {
            textField.value = textField.value.substring(0, maximumlength);
        }
    }

    function recordAttachments(files, file0, file1, file2) {
        if (document.serviceform) {
            document.serviceform.elements.File0Data.value = file0;
            document.serviceform.elements.File1Data.value = file1;
            document.serviceform.elements.File2Data.value = file2;
        }
        const atts = document.getElementById('Atts');
        if (atts) {
            atts.textContent = files;
        }
    }

    function rs(name, url, width, height, returnWindow) {
        const args = 'width=' + width + ',height=' + height + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        const remote = window.open(url, name, args);
        if (remote && remote.opener === null) {
            remote.opener = window.self;
        }
        return returnWindow === 1 ? remote : undefined;
    }

    function otherScriptAttach() {
        const form = document.BillingCreateBillingForm;
        const t0 = encodeURIComponent(form.xml_other1.value);
        const t1 = encodeURIComponent(form.xml_other2.value);
        const t2 = encodeURIComponent(form.xml_other3.value);
        awnd = rs('att', config.ctx + '/billing/CA/BC/ViewBillingCodeNewSearch?name=' + t0 + '&name1=' + t1 + '&name2=' + t2 + '&search=', 820, 740, 1);
        if (awnd) {
            awnd.focus();
        }
    }

    function referralScriptAttach(elementName) {
        const form = document.BillingCreateBillingForm;
        const t0 = encodeURIComponent(form.elements[elementName].value);
        const t1 = encodeURIComponent('');
        awnd = rs(
            'att',
            config.ctx + '/billing/CA/BC/ViewBillingReferCodeSearch?name=' + t0
                + '&name1=' + t1
                + '&name2=&search=&formElement=' + encodeURIComponent(elementName)
                + '&formName=BillingCreateBillingForm',
            600,
            600,
            1
        );
        if (awnd) {
            awnd.focus();
        }
    }

    function addCodeToList(myform, svcCode) {
        // WCB Populate also ticks this favourite, so unticking it must remove its own charge.
        for (let row = 1; row <= 3; row++) {
            if (myform['xml_other' + row].value === '') {
                setFavouriteCode(myform, row, svcCode);
                return true;
            }
        }
        return false;
    }

    function setCodeToChecked(svcCode) {
        const myform = document.forms[0];
        if (!myform) {
            return;
        }
        if (myform.service) {
            const services = myform.service.length === undefined ? [myform.service] : myform.service;
            for (let i = 0; i < services.length; i++) {
                if (services[i].value === svcCode) {
                    if (addCodeToList(myform, svcCode)) {
                        services[i].checked = true;
                    }
                    return;
                }
            }
        }
        if (!codeEntered(svcCode)) {
            if (myform.xml_other1.value === '') {
                myform.xml_other1.value = svcCode;
            } else if (myform.xml_other2.value === '') {
                myform.xml_other2.value = svcCode;
            } else if (myform.xml_other3.value === '') {
                myform.xml_other3.value = svcCode;
            }
        }
    }

    function checkifSet(icd9, feeitem, extrafeeitem) {
        const myform = document.forms[0];
        if (!myform) {
            return;
        }
        if (myform.xml_diagnostic_detail1.value === '') {
            myform.xml_diagnostic_detail1.value = icd9;
        }
        setCodeToChecked(feeitem);
        setCodeToChecked(extrafeeitem);
    }

    function copyServiceTime(time, hourId, minuteId) {
        const match = /^(\d{1,2}):(\d{2})$/.exec((time || '').trim());
        const hour = match ? (match[1].length === 1 ? '0' + match[1] : match[1]) : '';
        const minute = match ? match[2] : '';
        document.getElementById(hourId).value = hour;
        document.getElementById(minuteId).value = minute;
        return hour + minute;
    }

    function copyShownServiceTime(input) {
        if (input && input.id === 'serviceStartTime') {
            return copyServiceTime(input.value, 'xml_starttime_hr', 'xml_starttime_min');
        }
        if (input && input.id === 'serviceEndTime') {
            return copyServiceTime(input.value, 'xml_endtime_hr', 'xml_endtime_min');
        }
        return '';
    }

    function timeCompare(start, end) {
        if (!start || start > end) {
            window.alert('Warning: the start time is greater than the end time.');
        }
    }

    function getDxInformation() {
        if (!config.showDxReference) {
            return;
        }
        const target = document.getElementById('DX_REFERENCE');
        if (!target) {
            return;
        }
        const rand = Math.round(Math.random() * 1000000);
        const url = config.ctx + '/billing/CA/BC/ViewDxReference?demographicNo='
            + encodeURIComponent(config.patientNo) + '&rand=' + rand;
        window.carlosPage.load(target, url).catch(function (failure) {
            console.error('Failed to load DX_REFERENCE', failure);
        });
    }

    function loadServiceCodes(billingForm, billType, shown) {
        const table = window.jQuery('#billingFormTableWrapper');
        const url = config.ctx + '/billing?demographic_no=' + encodeURIComponent(config.patientNo)
            + '&appointment_no=' + encodeURIComponent(config.apptNo)
            + '&apptProvider_no=' + encodeURIComponent(config.apptProviderNo)
            + '&xml_provider=none&billRegion=BC&billForm=' + encodeURIComponent(billingForm)
            + '&billType=' + encodeURIComponent(billType)
            + '&appointment_date=' + encodeURIComponent(document.getElementById('xml_appointment_date').value);
        table.load(url + ' #billingFormTable', function () {
            shown(table);
            getDxInformation();
            if (typeof window.bindDxJSONEvents === 'function') {
                window.bindDxJSONEvents();
            }
        });
    }

    function initCalendars() {
        if (!window.Calendar) {
            return;
        }
        if (document.getElementById('xml_appointment_date') && document.getElementById('hlSDate')) {
            window.Calendar.setup({
                inputField: 'xml_appointment_date',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'hlSDate',
                singleClick: true,
                step: 1
            });
        }
        if (document.getElementById('xml_vdate') && document.getElementById('hlADate')) {
            window.Calendar.setup({
                inputField: 'xml_vdate',
                ifFormat: '%Y-%m-%d',
                showsTime: false,
                button: 'hlADate',
                singleClick: true,
                step: 1
            });
        }
        if (document.getElementById('service_to_date') && document.getElementById('serviceToDate')) {
            window.Calendar.setup({
                inputField: 'service_to_date',
                ifFormat: '%d',
                button: 'serviceToDate',
                align: 'Bl',
                singleClick: true
            });
        }
    }

    function initValidation($) {
        $('#bcBillingForm').validate({
            rules: {
                xml_appointment_date: {
                    required: function (element) {
                        return element.value.length === 0;
                    }
                },
                xml_provider: {
                    required: function (element) {
                        return element.value.length === 0;
                    }
                },
                xml_other1: {
                    required: true
                },
                xml_other1_unit: {
                    number: true
                },
                xml_other2_unit: {
                    number: true
                },
                xml_other3_unit: {
                    number: true
                },
                WCBid: {
                    required: function () {
                        return document.BillingCreateBillingForm.xml_billtype.value === 'WCB';
                    }
                },
                xml_diagnostic_detail1: {
                    required: function () {
                        return document.BillingCreateBillingForm.xml_billtype.value !== 'Pri';
                    },
                    remote: {
                        url: config.ctx + '/dxCodeValidateJSON',
                        type: 'post',
                        dataType: 'json',
                        data: {
                            keyword: function () {
                                return $("input[name='xml_diagnostic_detail1']").val();
                            },
                            codeSystem: function () {
                                return ($('#codingSystem option:selected, input#codingSystem').val() || '').toLowerCase();
                            }
                        },
                        dataFilter: function (response) {
                            const data = JSON.parse(response);
                            return data.dxvalid;
                        }
                    }
                },
                xml_diagnostic_detail2: {
                    required: false,
                    remote: {
                        url: config.ctx + '/dxCodeValidateJSON',
                        type: 'post',
                        dataType: 'json',
                        data: {
                            keyword: function () {
                                return $("input[name='xml_diagnostic_detail2']").val();
                            },
                            codeSystem: function () {
                                return ($('#codingSystem option:selected, input#codingSystem').val() || '').toLowerCase();
                            }
                        },
                        dataFilter: function (response) {
                            const data = JSON.parse(response);
                            return data.dxvalid;
                        }
                    }
                },
                xml_diagnostic_detail3: {
                    required: false,
                    remote: {
                        url: config.ctx + '/dxCodeValidateJSON',
                        type: 'post',
                        dataType: 'json',
                        data: {
                            keyword: function () {
                                return $("input[name='xml_diagnostic_detail3']").val();
                            },
                            codeSystem: function () {
                                return ($('#codingSystem option:selected, input#codingSystem').val() || '').toLowerCase();
                            }
                        },
                        dataFilter: function (response) {
                            const data = JSON.parse(response);
                            return data.dxvalid;
                        }
                    }
                }
            },
            messages: {
                xml_appointment_date: {
                    required: 'Service date is required'
                },
                xml_diagnostic_detail1: {
                    required: 'At least 1 diagnostic code is required',
                    remote: 'Invalid diagnostic code 1'
                },
                xml_diagnostic_detail2: {
                    remote: 'Invalid diagnostic code 2'
                },
                xml_diagnostic_detail3: {
                    remote: 'Invalid diagnostic code 3'
                },
                xml_other1_unit: 'Service code units must be numeric',
                xml_other2_unit: 'Service code units must be numeric',
                xml_other3_unit: 'Service code units must be numeric',
                xml_provider: 'Select a billing physician',
                xml_other1: 'At least 1 service code is required',
                WCBid: 'A WCB Form must be selected.'
            },
            highlight: function (element) {
                $(element).addClass('is-invalid');
            },
            unhighlight: function (element) {
                $(element).removeClass('is-invalid');
            },
            submitHandler: function (form) {
                copyShownServiceTime(document.getElementById('serviceStartTime'));
                copyShownServiceTime(document.getElementById('serviceEndTime'));
                toggleWCB();
                form.submit();
            },
            onkeyup: false,
            onfocusout: false,
            focusInvalid: true,
            errorElement: 'div',
            errorClass: 'alert alert-danger',
            errorLabelContainer: '#bcBillingError'
        });
    }

    // Cross-page callbacks preserved for dxReference.js, wcbForms.jsp, formwcb.jsp, and wcbClose.jsp.
    window.quickPickDiagnostic = quickPickDiagnostic;
    window.replaceWCB = replaceWCB;
    window.checkifSet = checkifSet;
    window.RecordAttachments = recordAttachments;
    window.getDxInformation = getDxInformation;
    window.formPopupHide = function formPopupHide() {
        if (objPopup) {
            objPopup.style.visibility = 'hidden';
            objPopup = null;
        }
        if (shim) {
            shim.style.visibility = 'hidden';
            shim = null;
        }
    };

    window.addEventListener('carlos:form-saved', function (event) {
        const detail = event.detail || {};
        const wcbForms = document.getElementById('wcbForms');
        if (detail.form === 'bc-wcb' && /^[1-9]\d*$/.test(detail.record)
            && String(detail.demographicNo) === config.patientNo
            && wcbForms && wcbForms.childElementCount) {
            replaceWCB(detail.record);
        }
    });

    carlosPage.on('click', {
        'billing.bc.noop': function (_el, event) {
            event.preventDefault();
        },
        'billing.bc.openPopup': function (button, event) {
            event.preventDefault();
            window.popup(Number(button.dataset.height || '700'), Number(button.dataset.width || '900'),
                button.dataset.url || '', button.dataset.window || '_blank');
        },
        'billing.bc.toggleService': function (box) {
            addSvcCode(box.value, box);
        },
        'billing.bc.setHalfUnit': function (button) {
            const target = document.getElementById(button.dataset.target || '');
            if (target) {
                target.value = '0.5';
            }
        },
        'billing.bc.referSearch': function (button) {
            referralScriptAttach(button.dataset.fieldName || 'xml_refer1');
        },
        'billing.bc.otherSearch': function () {
            otherScriptAttach();
        },
        'billing.bc.pickReferralDoctor': function (link, event) {
            event.preventDefault();
            const docNum = link.dataset.num || '';
            const docName = link.dataset.doc || '';
            const one = window.jQuery('[name="xml_refer1"]');
            const two = window.jQuery('[name="xml_refer2"]');
            if (one.val().length > 0) {
                two.val(docNum);
                two.attr('title', docName);
            } else {
                one.val(docNum);
                one.attr('title', docName);
            }
        }
    });

    carlosPage.on('input', {
        'billing.bc.clearFavouriteMeta': function (field) {
            delete field.dataset.favouriteTray;
            delete field.dataset.favouriteCode;
        }
    });

    carlosPage.on('blur', {
        'billing.bc.checkSelectedCodes': function () {
            checkSelectedCodes();
        }
    });

    carlosPage.on('keyup', {
        'billing.bc.checkTextLimit': function (field) {
            checkTextLimit(field, Number(field.dataset.max || '400'));
        }
    });

    carlosPage.on('keypress', {
        'billing.bc.referKeyPress': function (field, event) {
            if (event.key === 'Enter' || event.keyCode === 13) {
                event.preventDefault();
                referralScriptAttach(field.dataset.fieldName || field.name);
            }
        },
        'billing.bc.otherKeyPress': function (_field, event) {
            if (event.key === 'Enter' || event.keyCode === 13) {
                event.preventDefault();
                otherScriptAttach();
            }
        }
    });

    carlosPage.on('change', {
        'billing.bc.correspondenceChange': function () {
            correspondenceNote();
        }
    });

    carlosPage.start('billing.bc.form', function (root) {
        config = {
            ctx: root.dataset.ctx || '',
            patientNo: root.dataset.patientNo || '',
            apptNo: root.dataset.apptNo || '',
            apptProviderNo: root.dataset.apptProviderNo || '',
            wcbQuery: root.dataset.wcbQuery || '',
            newWcbClaim: root.dataset.newWcbClaim === 'true',
            showDxReference: root.dataset.showDxReference === 'true'
        };
        window.ctx = config.ctx;
        jsAssocCodes = parsePairs(root.dataset.assocCodes);
        trayAssocCodes = parsePairs(root.dataset.trayAssocCodes);

        const $ = window.jQuery;
        $('#bcBillingForm').attr('autocomplete', 'off');

        $(document).on('change', '#xml_billtype', function () {
            this.dataset.carry = 'true';
            checkType();
            gotoPrivate();
        });

        $(document).on('change', '#xml_provider', function () {
            const billTypeSelect = document.getElementById('xml_billtype');
            const carriedBillType = billTypeSelect && billTypeSelect.dataset.carry === 'true'
                ? '&billType=' + encodeURIComponent(billTypeSelect.value) : '';
            const url = config.ctx + '/billing?demographic_no=' + encodeURIComponent(config.patientNo)
                + '&appointment_no=' + encodeURIComponent(config.apptNo)
                + '&apptProvider_no=' + encodeURIComponent(config.apptProviderNo)
                + '&billRegion=BC&xml_provider=' + encodeURIComponent(this.value) + carriedBillType;
            $('#billingPatientInfoWrapper').load(url + ' #billingPatientInfo', function () {
                $('#selectBillingForm').trigger('change', ['physicianReload']);
                getDxInformation();
                if (typeof window.bindDxJSONEvents === 'function') {
                    window.bindDxJSONEvents();
                }
            });
        });

        $(document).on('change', '#selectBillingForm', function (_event, origin) {
            const selectedValue = this.value;
            const shownType = document.getElementById('xml_billtype').value;
            const billType = selectedValue === 'PRI' && origin !== 'physicianReload' ? 'Pri' : shownType;
            loadServiceCodes(selectedValue, billType, function () {
                if (selectedValue === 'PRI' && origin !== 'physicianReload') {
                    const billTypeSelect = document.getElementById('xml_billtype');
                    if (billTypeSelect && billTypeSelect.value !== 'Pri') {
                        billTypeSelect.value = 'Pri';
                        billTypeSelect.dataset.carry = 'false';
                    }
                }
            });
        });

        $(document).on('change', '#xml_billtype, #xml_appointment_date', function () {
            const billType = document.getElementById('xml_billtype').value;
            const table = document.getElementById('billingFormTable');
            if (!table) {
                return;
            }
            const shown = table.dataset;
            const sameDay = shown.day === document.getElementById('xml_appointment_date').value;
            if ((this.id === 'xml_billtype' && billType === 'Pri')
                || (sameDay && shown.privateBill === String(billType === 'Pri'))) {
                return;
            }
            const ticked = $('#billingFormTable input[name="service"]:checked').map(function (_idx, box) {
                return box.value;
            }).get();
            loadServiceCodes(document.getElementById('selectBillingForm').value, billType, function (table) {
                table.find('input[name="service"]').each(function (_idx, box) {
                    box.checked = ticked.includes(box.value);
                });
            });
        });

        $(document).on('change', '#serviceStartTime', function () {
            const start = copyServiceTime(this.value, 'xml_starttime_hr', 'xml_starttime_min');
            const end = $('#xml_endtime_hr').val() + $('#xml_endtime_min').val();
            if (start && end) {
                timeCompare(start, end);
            }
        });

        $(document).on('change', '#serviceEndTime', function () {
            const end = copyServiceTime(this.value, 'xml_endtime_hr', 'xml_endtime_min');
            if (end) {
                timeCompare($('#xml_starttime_hr').val() + $('#xml_starttime_min').val(), end);
            }
        });

        $(document).on('blur', '#serviceStartTime', function () {
            copyServiceTime(this.value, 'xml_starttime_hr', 'xml_starttime_min');
        });

        $(document).on('blur', '#serviceEndTime', function () {
            copyServiceTime(this.value, 'xml_endtime_hr', 'xml_endtime_min');
        });

        $(document).on('change', '#codingSystem', function () {
            $('#jsonDxSearchInput-1').val('');
            $('#jsonDxSearchInput-2').val('');
            $('#jsonDxSearchInput-3').val('');
        });

        if (typeof window.flatpickr === 'function') {
            window.flatpickr('.datetimepicker', {
                enableTime: true,
                noCalendar: true,
                dateFormat: 'H:i',
                time_24hr: true,
                allowInput: true,
                wrap: true,
                onValueUpdate: function (_selectedDates, _dateStr, instance) {
                    copyShownServiceTime(instance.input);
                }
            });
        }

        initCalendars();
        initValidation($);
        checkType();
        correspondenceNote();
        getDxInformation();
    });
}());
