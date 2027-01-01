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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/editappointment.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = { messages: {} };
    let saveTemp = 0;

    function message(key) {
        return settings.messages?.[key] || '';
    }

    function updateTime() {
        const reTime = /^([0-1][0-9]|2[0-3]):[0-5][0-9]$/;
        const time = document.EDITAPPT.start_time.value;
        if (reTime.exec(time)) {
            const minute = Number(time.substring(3, 5));
            const minuteDeg = minute * 360 / 60;
            const hourDeg = (Number(time.substring(0, 2)) % 12 + (minute / 60)) * 360 / 12;
            const header = document.getElementById('header');
            if (header) {
                header.style.backgroundImage = `url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><circle cx='20' cy='20' r='18.5' fill='none' stroke='%23222' stroke-width='3' /><path d='M20,4 20,8 M4,20 8,20 M36,20 32,20 M20,36 20,32' stroke='%23bbb' stroke-width='1' /><circle cx='20' cy='20' r='2' fill='%23222' stroke='%23222' stroke-width='2' /></svg>"), url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><path d='M18.5,24.5 19.5,4 20.5,4 21.5,24.5 Z' fill='%23222' style='transform:rotate(` + minuteDeg + `deg); transform-origin: 50% 50%;' /></svg>"), url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='40' height='40'><path d='M18.5,24.5 19.5,8.5 20.5,8.5 21.5,24.5 Z' style='transform:rotate(` + hourDeg + `deg); transform-origin: 50% 50%;' /></svg>")`;
            }
        }
    }

    function demographicdetail() {
        const demoNo = document.forms['EDITAPPT'].demographic_no.value;
        if (demoNo === '') return;
        self.close();
        const page = settings.editDemographicUrl + '?demographic_no=' + encodeURIComponent(demoNo);
        window.open(page, 'demographic');
    }

    function onButRepeat() {
        if (calculateEndTime()) {
            document.forms[0].action = settings.repeatActionUrl;
            CarlosAppointmentPatientLink.submitForm(document.forms[0]);
        }
    }

    function setfocus() {
        window.focus();
        document.EDITAPPT.keyword.focus();
        document.EDITAPPT.keyword.select();
    }

    function showJSAlert(msg) {
        const el = document.getElementById('jsAlertBanner');
        if (!el) return;
        const text = el.querySelector('#jsAlertText');
        if (text) text.textContent = msg;
        el.style.display = '';
    }

    function onBlockFieldFocus(obj) {
        obj.blur();
        document.EDITAPPT.keyword.focus();
        document.EDITAPPT.keyword.select();
        showJSAlert(message('fillNameField'));
    }

    function onButDelete() {
        saveTemp = 1;
    }

    function onButUpdate() {
        saveTemp = 2;
    }

    function reserveAppointmentReceiptWindow() {
        const receiptWindow = popupFocusPage(350, 750, '', 'appointmentReceipt');
        if (receiptWindow != null) {
            const receiptDocument = receiptWindow.document;
            receiptDocument.title = message('receiptTitle');
            receiptDocument.body.textContent = message('receiptPending');
        }
    }

    function onButNoShow() {
        const form = document.EDITAPPT;
        if (form.status.value.indexOf('B') === 0 && !window.confirm(message('noShowBilledConfirmation'))) {
            return;
        }
        form.action = settings.noShowRecordUrl;
        CarlosAppointmentPatientLink.submitForm(form);
    }

    function onButCancel() {
        const aptStat = document.EDITAPPT.status.value;
        if (aptStat.indexOf('B') === 0 && !window.confirm(message('canceledBilledConfirmation'))) {
            return;
        }
        document.EDITAPPT.action = settings.cancelRecordUrl;
        CarlosAppointmentPatientLink.submitForm(document.EDITAPPT);
    }

    function onSub() {
        if (saveTemp === 1) {
            const aptStat = document.EDITAPPT.status.value;
            if (aptStat.indexOf('B') === 0) {
                return window.confirm(message('deleteBilledConfirmation'));
            }
            return window.confirm(message('deleteConfirmation'));
        }
        if (saveTemp === 2) {
            if (!CarlosAppointmentTextBounds.validate(document.EDITAPPT, showJSAlert)) {
                document.EDITAPPT.printReceipt.value = '';
                return false;
            }
            if (!calculateEndTime()) {
                document.EDITAPPT.printReceipt.value = '';
                return false;
            }
            if (document.EDITAPPT.printReceipt.value === '1') {
                reserveAppointmentReceiptWindow();
            }
        }
        return true;
    }

    function calculateEndTime() {
        let stime = document.EDITAPPT.start_time.value;
        const vlen = stime.indexOf(':') === -1 ? 1 : 2;

        if (vlen === 1 && stime.length === 4) {
            document.EDITAPPT.start_time.value = stime.substring(0, 2) + ':' + stime.substring(2);
            stime = document.EDITAPPT.start_time.value;
        }

        if (stime.length !== 5) {
            showJSAlert(message('invalidDateFormat'));
            return false;
        }

        let shour = stime.substring(0, 2);
        let smin = stime.substring(stime.length - vlen);
        let duration = document.EDITAPPT.duration.value;

        if (isNaN(duration)) {
            showJSAlert(message('fillTimeField'));
            return false;
        }

        if (parseInt(duration, 10) === 0) {
            duration = 1;
        }
        if (parseInt(duration, 10) < 0) {
            duration = Math.abs(parseInt(duration, 10));
        }

        const lmin = parseInt(smin, 10) + parseInt(duration, 10) - 1;
        const lhour = parseInt(lmin / 60, 10);

        if (lmin > 59) {
            shour = parseInt(shour, 10) + lhour;
            shour = shour < 10 ? ('0' + shour) : shour;
            smin = lmin - 60 * lhour;
        } else {
            smin = lmin;
        }
        smin = smin < 10 ? ('0' + smin) : smin;
        document.EDITAPPT.end_time.value = shour + ':' + smin;
        if (Number(shour) > 23) {
            showJSAlert(message('checkDuration'));
            return false;
        }
        return true;
    }

    function checkTypeNum(typeIn) {
        if (typeIn.length < 1) return false;
        for (let i = 0; i < typeIn.length; i++) {
            const ch = typeIn.substring(i, i + 1);
            if (ch === ':') continue;
            if (ch < '0' || ch > '9') return false;
        }
        return true;
    }

    function checkTimeTypeIn(obj) {
        let colonIdx;
        if (!checkTypeNum(obj.value)) {
            showJSAlert(message('fillTimeField'));
        } else {
            colonIdx = obj.value.indexOf(':');
            if (colonIdx === -1) {
                if (obj.value.length < 3) showJSAlert(message('fillValidTimeField'));
                obj.value = obj.value.substring(0, obj.value.length - 2) + ':' + obj.value.substring(obj.value.length - 2);
            }
        }

        let hours = '';
        let minutes = '';
        colonIdx = obj.value.indexOf(':');
        if (colonIdx < 1) hours = '00';
        else if (colonIdx === 1) hours = '0' + obj.value.substring(0, 1);
        else hours = obj.value.substring(0, 2);

        minutes = obj.value.substring(colonIdx + 1, colonIdx + 3);
        if (minutes.length === 0) minutes = '00';
        else if (minutes.length === 1) minutes = '0' + minutes;
        else if (Number(minutes) > 59) minutes = '00';

        obj.value = hours + ':' + minutes;
    }

    function pasteAppt(multipleSameDayGroupAppt) {
        const apptObj = settings.pasteData;
        if (!apptObj) return;

        const warnMsgId = document.getElementById('tooManySameDayGroupApptWarning');
        if (multipleSameDayGroupAppt && warnMsgId) {
            warnMsgId.style.display = 'block';
            ['updateButton', 'groupButton', 'deleteButton', 'cancelButton', 'noShowButton', 'labelButton', 'repeatButton']
                .forEach(function (name) {
                    const el = document.EDITAPPT[name];
                    if (el) el.style.display = 'none';
                });
        }

        document.EDITAPPT.status.value = apptObj.status || '';
        document.EDITAPPT.duration.value = apptObj.duration || '';
        document.EDITAPPT.keyword.value = apptObj.name || '';
        document.EDITAPPT.demographic_no.value = apptObj.demographicNo || '';
        // The pasted name and link belong together; make them the new baseline. ApptData
        // carries no alert/status/MRP, so a different patient clears the MRP and hides
        // the previous patient's banners rather than leave them describing the wrong chart.
        CarlosAppointmentPatientLink.rebase(document.EDITAPPT.keyword);
        // The clipboard carries its own chart number. Restore it after clearing stale details.
        document.EDITAPPT.chart_no.value = document.EDITAPPT.demographic_no.value
            && document.EDITAPPT.demographic_no.value !== '0'
            ? (apptObj.chartNo || '') : '';
        document.forms[0].reason.value = apptObj.reason || '';
        document.forms[0].notes.value = apptObj.notes || '';
        document.EDITAPPT.location.value = apptObj.location || '';
        document.EDITAPPT.resources.value = apptObj.resources || '';
        document.EDITAPPT.type.value = apptObj.type || '';
        if (apptObj.urgency === 'critical') {
            document.EDITAPPT.urgency.checked = true;
        }
    }

    function onCut() {
        CarlosAppointmentPatientLink.submitForm(document.EDITAPPT);
    }

    function setType(typeSel, reasonSel, locSel, durSel, notesSel, resSel) {
        const form = document.forms['EDITAPPT'];
        form.type.value = typeSel;
        // The blank entry, and a type kept because the list no longer holds it, carry no settings:
        // choosing one changes the type only (#6921).
        if (durSel === undefined || durSel === '') {
            return;
        }
        form.reason.value = reasonSel;
        form.duration.value = durSel;
        form.notes.value = notesSel;
        form.resources.value = resSel;
        const loc = form.location;
        if (loc.nodeName.toUpperCase() === 'SELECT') {
            for (let c = 0; c < loc.length; c++) {
                if (loc.options[c].innerHTML === locSel) {
                    loc.selectedIndex = c;
                    loc.style.backgroundColor = loc.options[loc.selectedIndex].style.backgroundColor;
                    break;
                }
            }
        } else if (loc.nodeName.toUpperCase() === 'INPUT') {
            loc.value = locSel;
        }
    }

    function parseSearch() {
        // sane defaults
        document.getElementById('search_mode').value = 'search_name';

        const keyObj = document.forms['EDITAPPT'].keyword;
        const keyVal = keyObj.value.trim();
        keyObj.value = keyVal;

        // start with the loosest pattern
        // address pattern 293 Meridian
        const reAddr = /^\d{1,9}[\s]\w*/;
        if (reAddr.exec(keyVal)) {
            document.getElementById('search_mode').value = 'search_address';
        }

        // Ontario hin 10 digits, MSP 9 digits, Regie 4 alpha + 8 digits
        const reHIN = /^\d{9,10}$/;
        if (reHIN.exec(keyVal)) {
            document.getElementById('search_mode').value = 'search_hin';
        }
        const reRegie = /^[A-Z]{4}\d{8}$/;
        if (reRegie.exec(keyVal)) {
            document.getElementById('search_mode').value = 'search_hin';
        }

        // Unseparated nine- and ten-digit terms are health numbers in this search.
        const phone = window.carlosPhoneInput?.searchTerm(keyVal);
        if (!reHIN.test(keyVal) && phone) {
            keyObj.value = phone;
            document.getElementById('search_mode').value = 'search_phone';
        }

        // Reject date-shaped invalid input before handing it to the picker.
        // Ordinary names and street addresses remain general searches.
        const dob = /^[0-9]{8}$/.test(keyVal)
            ? CarlosDobSearch.format(keyVal) : keyVal.replace(/[/. ]/g, '-');
        if (CarlosDobSearch.isValid(dob)) {
            keyObj.value = dob;
            document.getElementById('search_mode').value = 'search_dob';
        } else if (/^[0-9%./ -]+$/.test(keyVal)
                && (/^(?:[0-9]{4}|%)(?:[-/. ]|$)/.test(keyVal) || /^[0-9]{8}$/.test(keyVal))) {
            alert(message('dobFormat'));
            return false;
        }

        // swipe pattern
        if (/^%b610054[0-9]{10}/.test(keyVal)) {
            keyObj.value = keyVal.substring(8, 18);
            document.getElementById('search_mode').value = 'search_hin';
        }
        return true;
    }

    function locale() {
        // add style for multisites location
        const loc = document.forms['EDITAPPT']?.location;
        if (loc && loc.nodeName.toUpperCase() === 'SELECT') {
            const selectedLocation = loc.options[loc.selectedIndex];
            if (selectedLocation) loc.style.backgroundColor = selectedLocation.style.backgroundColor;
        }
    }

    function initWidgets() {
        const belowTbl = jQuery('#belowTbl');
        if (belowTbl.length > 0 && belowTbl.find('tr').length === 2) {
            jQuery(belowTbl.find('tr')[1]).remove();
        }

        const searchDemoUrl = settings.searchDemoUrl;

        // Keeps #keyword and #demographic_no/#mrp in step and refreshes the patient
        // banners on every link (issue #3883). See js/appointmentPatientLink.js.
        var patientLink = CarlosAppointmentPatientLink.attach(document);

        jQuery('#keyword').autocomplete({
            source: function (req, res) {
                carlosPage.send(searchDemoUrl, {
                    jqueryJSON: 'true',
                    activeOnly: 'true',
                    includeChartNo: 'true',
                    term: req.term
                })
                    .then((response) => response.json())
                    .then((data) => { res(data); })
                    .catch(() => { res([]); });
            },
            minLength: 2,

            focus: function (event, ui) {
                patientLink.highlight(ui.item);
                return false;
            },
            select: function (event, ui) {
                patientLink.commit(ui.item);
                return false;
            },
            close: function (event) {
                patientLink.menuClosed(event);
            }
        })
            .autocomplete('instance')._renderItem = function (ul, item) {
                const $b = jQuery('<b>').text(item.label || '');
                const $div = jQuery('<div>').append($b).append(jQuery('<br>')).append(document.createTextNode(item.provider || ''));
                return jQuery('<li>').append($div).appendTo(ul);
            };

        jQuery.widget('custom.myselectmenu', jQuery.ui.selectmenu, {
            _renderItem: function (ul, item) {
                const $div = jQuery('<div>');
                const $header = jQuery('<b>').text(item.label || '');
                $div.append($header);
                const dur = item.element.attr('data-dur');
                if (dur && dur.length > 0) {
                    $div.append(document.createTextNode('\u00a0' + dur + '\u00a0'));
                    $div.append(jQuery('<span>').text(message('min')));
                }
                const notesVal = item.element.attr('data-notes');
                if (notesVal && notesVal.length > 0) {
                    $div.append(document.createTextNode('\u00a0\u00a0'));
                    const $notesIcon = jQuery('<span>').css('color', 'gray').append(
                        jQuery('<i>').addClass('fa-solid fa-pencil').attr('title', message('notes') + ':\u00a0' + notesVal)
                    );
                    $div.append($notesIcon);
                }
                $div.append(jQuery('<br>'));
                const reasonVal = item.element.attr('data-reason');
                if (reasonVal && reasonVal.length > 0) {
                    const $reasonIcon = jQuery('<span>').css('color', 'gray').append(
                        jQuery('<i>').addClass('fa-solid fa-tags').attr('title', message('reason'))
                    );
                    $div.append($reasonIcon).append(document.createTextNode('\u00a0\u00a0')).append(document.createTextNode(reasonVal));
                }
                const resourcesVal = item.element.attr('data-resources');
                if (resourcesVal && resourcesVal.length > 0) {
                    $div.append(jQuery('<br>'));
                    const $resourcesIcon = jQuery('<span>').css('color', 'gray').append(
                        jQuery('<i>').addClass('fa-solid fa-gear').attr('title', message('resources'))
                    );
                    $div.append($resourcesIcon).append(document.createTextNode('\u00a0\u00a0')).append(document.createTextNode(resourcesVal));
                }
                const locVal = item.element.attr('data-loc');
                if (locVal && locVal.length > 1) {
                    $div.append(jQuery('<br>'));
                    const $locIcon = jQuery('<span>').css('color', 'gray').append(
                        jQuery('<i>').addClass('fa-solid fa-house').attr('title', message('location'))
                    );
                    $div.append($locIcon).append(document.createTextNode('\u00a0\u00a0')).append(document.createTextNode(locVal));
                }
                return jQuery('<li>').append($div).appendTo(ul);
            }
        });

        jQuery('#type').myselectmenu({
            change: function (_event, data) {
                const label = data.item.value;
                const origReason = jQuery("textarea[name='reason']").val();
                let reason = data.item.element.attr('data-reason') || '';
                if (origReason.length > 0) {
                    reason = reason.concat(' -- '.concat(origReason));
                }
                const loc = data.item.element.attr('data-loc');
                const dur = data.item.element.attr('data-dur');
                const notes = data.item.element.attr('data-notes');
                const resources = data.item.element.attr('data-resources');
                setType(label, reason, loc, dur, notes, resources);
            }
        });
    }

    carlosPage.start('appointment.edit', (part) => {
        settings = JSON.parse(part.dataset.settings || '{}');
        if (!document.EDITAPPT) return;
        if (document.getElementById('keyword')) {
            initWidgets();
            setfocus();
            updateTime();
            locale();
        }
    });

    carlosPage.on('submit', {
        'appointmentEdit.submit': (_form, event) => {
            if (!onSub()) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('focus', {
        'appointmentEdit.blockField': (input) => {
            onBlockFieldFocus(input);
        }
    });

    carlosPage.on('blur', {
        'appointmentEdit.recalculateEndTime': () => {
            calculateEndTime();
        }
    });

    carlosPage.on('change', {
        'appointmentEdit.startTimeChanged': (input) => {
            checkTimeTypeIn(input);
            updateTime();
        },
        'appointmentEdit.selectColorChanged': (select) => {
            const option = select.options[select.selectedIndex];
            if (option) {
                select.style.backgroundColor = option.style.backgroundColor;
            }
        }
    });

    carlosPage.on('click', {
        'appointmentEdit.dismissAlert': (button) => {
            const alertEl = button.closest('.alert');
            if (alertEl) alertEl.style.display = 'none';
        },
        'appointmentEdit.dismissGroupWarning': () => {
            const warnEl = document.getElementById('tooManySameDayGroupApptWarning');
            if (warnEl) warnEl.style.display = 'none';
        },
        'appointmentEdit.parseSearch': (_button, event) => {
            if (!parseSearch()) {
                event.preventDefault();
            }
        },
        'appointmentEdit.openDemographic': () => {
            demographicdetail();
        },
        'appointmentEdit.prepareUpdate': (button) => {
            document.forms['EDITAPPT'].printReceipt.value = button.dataset.printReceipt === '1' ? '1' : '';
            onButUpdate();
        },
        'appointmentEdit.prepareDelete': () => {
            onButDelete();
        },
        'appointmentEdit.cancel': () => {
            onButCancel();
        },
        'appointmentEdit.noShow': () => {
            onButNoShow();
        },
        'appointmentEdit.printCard': (_link, event) => {
            event.preventDefault();
            window.location = settings.viewCardUrl + '?appointment_no=' + encodeURIComponent(document.forms['EDITAPPT'].appointment_no.value);
        },
        'appointmentEdit.labelPrint': (_link, event) => {
            event.preventDefault();
            window.open(settings.labelPrintUrl + '?demographic_no=' + encodeURIComponent(document.EDITAPPT.demographic_no.value),
                'labelprint', 'height=850,width=1000,resizable=yes,location=no,scrollbars=yes,menubars=no,toolbars=no');
        },
        'appointmentEdit.cut': () => {
            localStorage.setItem('copyPaste', '0');
            document.forms['EDITAPPT'].action = settings.cutRecordUrl;
            onCut();
        },
        'appointmentEdit.copy': () => {
            localStorage.setItem('copyPaste', '0');
            document.forms['EDITAPPT'].action = settings.copyRecordUrl;
            CarlosAppointmentPatientLink.submitForm(document.forms['EDITAPPT']);
        },
        'appointmentEdit.repeat': () => {
            onButRepeat();
        },
        'appointmentEdit.exit': () => {
            self.close();
        },
        'appointmentEdit.paste': (button) => {
            pasteAppt(button.dataset.multipleSameDayGroupAppt === 'true');
        },
        'appointmentEdit.openInvoice': (button) => {
            popupPage(600, 800, settings.billingCorrectionUrl + '?billing_no=' + encodeURIComponent(button.dataset.billingNo || ''));
        }
    });
}());
