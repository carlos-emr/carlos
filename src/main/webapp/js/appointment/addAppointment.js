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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/addappointment.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings = { messages: {} };
    let timers = [];
    let haveLock = false;
    let groupBookingRestricted = false;
    let submitting = false;

    function message(key) {
        return settings.messages?.[key] || '';
    }

    function updateTime() {
        const reTime = /^([0-1][0-9]|2[0-3]):[0-5][0-9]$/;
        const time = document.ADDAPPT.start_time.value;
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

    function onAdd(button) {
        // The other buttons go to the patient search and to the group list, which store nothing.
        if (button && button.id === 'addButton'
                && !CarlosAppointmentTextBounds.validate(document.ADDAPPT, showJSAlert)) return false;
        return calculateEndTime();
    }

    function setfocus() {
        window.focus();
        document.ADDAPPT.keyword.focus();
        document.ADDAPPT.keyword.select();
    }

    function moveAppt() {
        const determinator = localStorage.getItem('copyPaste');
        if (determinator === '1') {
            // Use the server-rendered restriction argument for automatic paste too.
            const pasteButton = document.getElementById('pasteButton');
            if (pasteButton) pasteButton.click();
            localStorage.setItem('copyPaste', '0');
        }
    }

    function showJSAlert(msg) {
        const el = document.getElementById('jsAlertBanner');
        if (!el) return;
        const text = el.querySelector('#jsAlertText');
        if (text) text.textContent = msg;
        el.style.display = '';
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

    function checkDateTypeIn(obj) {
        if (obj.value === '') {
            showJSAlert(message('dateEmpty'));
            return false;
        }
        obj.value = obj.value.replace(/\//g, '-');
        if (!check_date(obj.name)) return false;
        return true;
    }

    function calculateEndTime() {
        const stime = document.ADDAPPT.start_time.value;
        const vlen = stime.indexOf(':') === -1 ? 1 : 2;
        let shour = stime.substring(0, 2);
        let smin = stime.substring(stime.length - vlen);
        let duration = document.ADDAPPT.duration.value;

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
        document.ADDAPPT.end_time.value = shour + ':' + smin;

        if (Number(shour) > 23) {
            showJSAlert(message('checkDuration'));
            return false;
        }

        // no show
        if (document.ADDAPPT.keyword.value.substring(0, 1) === '.' && document.ADDAPPT.demographic_no.value === '') {
            document.ADDAPPT.status.value = 'N';
        }

        return true;
    }

    function onNotBook() {
        document.forms[0].keyword.value = settings.doNotBookValue || 'Do_Not_Book';
        // Assigning value fires no input/blur event, so drop the patient link
        // explicitly: Do Not Book is a deliberate non-patient booking.
        CarlosAppointmentPatientLink.unlink(document.forms[0].keyword);
    }

    function onButRepeat() {
        document.forms[0].action = settings.repeatActionUrl;
        // Settle the patient link BEFORE calculateEndTime(): its "." no-show rule
        // reads #demographic_no, and submitForm() would settle only afterwards,
        // leaving a stale link to suppress status N on a hand-edited name.
        CarlosAppointmentPatientLink.settle(document.forms[0]);
        if (calculateEndTime()) {
            submitting = true;
            CarlosAppointmentPatientLink.submitForm(document.forms[0]);
        }
    }

    function pasteAppt(multipleSameDayGroupAppt) {
        const apptObj = settings.pasteData;
        if (!apptObj) return;
        groupBookingRestricted = Boolean(multipleSameDayGroupAppt);

        const warnMsgId = document.getElementById('tooManySameDayGroupApptWarning');
        if (warnMsgId) {
            if (multipleSameDayGroupAppt) {
                warnMsgId.style.display = 'block';
                ['groupButton', 'addButton', 'pasteButton', 'apptRepeatButton'].forEach(function (id) {
                    const button = document.getElementById(id);
                    if (button) button.style.display = 'none';
                });
            } else {
                warnMsgId.style.display = 'none';
            }
        }

        const form = document.forms[0];
        form.duration.value = apptObj.duration || '';
        form.keyword.value = apptObj.name || '';
        form.demographic_no.value = apptObj.demographicNo || '';
        // The pasted name and link belong together; make them the new baseline. ApptData
        // carries no alert/status/MRP, so a different patient clears the MRP and hides
        // the previous patient's banners rather than leave them describing the wrong chart.
        CarlosAppointmentPatientLink.rebase(form.keyword);
        form.reason.value = apptObj.reason || '';
        form.reasonCode.value = apptObj.reasonCode || '';
        form.notes.value = apptObj.notes || '';
        form.resources.value = apptObj.resources || '';
        form.type.value = apptObj.type || '';
        form.type.dataset.previousReason = form.type.selectedOptions[0]?.dataset.reason || '';
        form.type.dataset.previousType = form.type.value;
        form.location.value = apptObj.location || '';
        if (apptObj.urgency === 'critical') {
            form.urgency.checked = true;
        }
        if (apptObj.pasteStatus) {
            form.status.value = apptObj.pasteStatus;
        }
        if (apptObj.pasteLocation) {
            form.location.value = apptObj.location || '';
        }
    }

    function setType(typeSel, reasonSel, locSel, durSel, notesSel, resSel) {
        const form = document.forms['ADDAPPT'];
        form.type.value = typeSel;
        form.type.dataset.previousReason = form.type.selectedOptions[0]?.dataset.reason || '';
        form.type.dataset.previousType = form.type.value;
        form.reason.value = reasonSel;
        // The blank entry, and a type kept because the list does not hold it, carry no settings:
        // choosing one leaves the duration, notes, resources and location as they are (#6921).
        if (durSel === undefined || durSel === '') {
            return;
        }
        form.duration.value = durSel;
        form.notes.value = notesSel;
        form.resources.value = resSel;
        const loc = form.location;
        if (loc.nodeName === 'SELECT') {
            for (let c = 0; c < loc.length; c++) {
                if (loc.options[c].innerHTML === locSel) {
                    loc.selectedIndex = c;
                    loc.style.backgroundColor = loc.options[loc.selectedIndex].style.backgroundColor;
                    break;
                }
            }
        } else if (loc.nodeName === 'INPUT') {
            loc.value = locSel;
        }
    }

    function checkPageLock() {
        if (!settings.timeoutEnabled) return;
        const searchBtn = document.getElementById('searchBtn');
        if (searchBtn) searchBtn.setAttribute('disabled', 'disabled');
        calculateEndTime();
        const endTime = document.forms[0].end_time.value;
        const startTime = document.forms[0].start_time.value;
        const apptDate = document.forms[0].appointment_date.value;
        updatePageLock(100, apptDate, startTime, endTime);
    }

    // A successful lock refresh must not undo a same-day group booking restriction.
    function updateBookingButtonVisibility(locked) {
        ['addButton', 'pasteButton', 'apptRepeatButton', 'groupButton'].forEach(function (id) {
            const button = document.getElementById(id);
            if (button) button.style.display = (locked && !haveLock) || groupBookingRestricted ? 'none' : '';
        });
    }

    function updatePageLock(timeout, apptDate, startTime, endTime) {
        if (!settings.timeoutEnabled) return;
        for (let i = 0; i < timers.length; i++) {
            clearTimeout(timers[i]);
        }
        timers = [];
        haveLock = false;

        const pageId = settings.pageLockProviderNo + '|' + apptDate + '|' + startTime + '|' + endTime;
        carlosPage.send(settings.pageLockUpdateUrl, {
            pageId: pageId,
            timeout: settings.timeoutSeconds
        })
            .then((response) => response.json())
            .then((data) => {
                let locked = false;
                let lockedProviderName = '';
                let providerNames = '';
                haveLock = false;
                data.forEach((val) => {
                    if (val.locked) {
                        locked = true;
                        lockedProviderName = val.providerName;
                    }
                    if (val.locked === true && val.self === true) {
                        haveLock = true;
                    }
                    if (providerNames.length > 0) {
                        providerNames += ',';
                    }
                    providerNames += val.providerName;
                });

                // Provider names come from the server: build the notice as text nodes and
                // attributes, never as HTML.
                const notice = document.getElementById('lock_notification');
                if (notice) {
                    const viewers = document.createElement('span');
                    viewers.setAttribute('title', providerNames);
                    viewers.textContent = 'Viewers:' + data.length;
                    if (locked) {
                        const lockedMark = document.createElement('span');
                        lockedMark.style.color = 'red';
                        lockedMark.setAttribute('title', lockedProviderName);
                        lockedMark.textContent = '\u00a0(locked)';
                        viewers.appendChild(lockedMark);
                    }
                    notice.replaceChildren(viewers);
                }

                updateBookingButtonVisibility(locked);
                const searchBtn = document.getElementById('searchBtn');
                if (searchBtn) searchBtn.removeAttribute('disabled');
            })
            .catch(() => {
                const searchBtn = document.getElementById('searchBtn');
                if (searchBtn) searchBtn.removeAttribute('disabled');
            });

        timers.push(setTimeout(function () {
            updatePageLock(5000, apptDate, startTime, endTime);
        }, timeout));
    }

    function cancelPageLock() {
        if (!settings.timeoutEnabled) return;
        calculateEndTime();
        const endTime = document.forms[0].end_time.value;
        const startTime = document.forms[0].start_time.value;
        const apptDate = document.forms[0].appointment_date.value;

        for (let i = 0; i < timers.length; i++) {
            clearTimeout(timers[i]);
        }
        timers = [];

        const pageId = settings.pageLockProviderNo + '|' + apptDate + '|' + startTime + '|' + endTime;
        carlosPage.send(settings.pageLockCancelUrl, { pageId: pageId }, { keepalive: true }).catch(() => {
            // Best-effort release while closing the popup.
        });
    }

    function parseSearch() {
        // sane defaults
        document.getElementById('search_mode').value = 'search_name';

        const keyObj = document.forms['ADDAPPT'].keyword;
        const keyVal = keyObj.value.trim();
        keyObj.value = keyVal;

        // start with the loosest pattern
        // address pattern 293 Meridian
        const reAddr = /^\d{1,9}[\s]\w*/;
        if (reAddr.exec(keyVal)) {
            document.getElementById('search_mode').value = 'search_address';
        }

        // hin OHIP 10 digits, MSP 9 digits, Regie 4 alpha + 8 digits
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
        const loc = document.forms['ADDAPPT'].location;
        if (loc && loc.nodeName.toUpperCase() === 'SELECT') {
            const selectedLocation = loc.options[loc.selectedIndex];
            // A provider may have no active site assignments; initialization must continue.
            if (selectedLocation) loc.style.backgroundColor = selectedLocation.style.backgroundColor;
        }
    }

    function initWidgets() {
        const searchDemoUrl = settings.searchDemoUrl;

        // Keeps #keyword and #demographic_no/#mrp in step and refreshes the patient
        // banners on every link (issue #3883). See js/appointmentPatientLink.js.
        var patientLink = CarlosAppointmentPatientLink.attach(document);

        jQuery('#keyword').autocomplete({
            source: function (req, res) {
                carlosPage.send(searchDemoUrl, { jqueryJSON: 'true', activeOnly: 'true', term: req.term })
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

        const typeEl = document.getElementById('type');
        if (typeEl) {
            typeEl.dataset.previousReason = jQuery('#type option:selected').attr('data-reason') || '';
            typeEl.dataset.previousType = jQuery('#type').val();
            jQuery('#type').myselectmenu({
                change: function (_event, data) {
                    const label = data.item.value;
                    const origReason = jQuery("textarea[name='reason']").val();
                    const rawReason = data.item.element.attr('data-reason');
                    const nextTypeReason = rawReason || '';
                    let reason;
                    try {
                        reason = appointmentTypeReason(origReason, this.dataset.previousReason || '', nextTypeReason);
                    } catch (error) {
                        if (!(error instanceof RangeError)) throw error;
                        jQuery(this).val(this.dataset.previousType).myselectmenu('refresh');
                        alert(message('typeReasonLengthError'));
                        return;
                    }
                    this.dataset.previousReason = nextTypeReason;
                    const loc = data.item.element.attr('data-loc');
                    const dur = data.item.element.attr('data-dur');
                    const notes = data.item.element.attr('data-notes');
                    const resources = data.item.element.attr('data-resources');
                    setType(label, reason, loc, dur, notes, resources);
                }
            });
        }
    }

    carlosPage.start('appointment.add', (part) => {
        settings = JSON.parse(part.dataset.settings || '{}');
        initWidgets();
        setfocus();
        moveAppt();
        locale();
        updateTime();

        if (settings.timeoutEnabled) {
            window.addEventListener('pagehide', () => {
                if (!submitting) {
                    cancelPageLock();
                }
            });
            calculateEndTime();
            const endTime = document.forms[0].end_time.value;
            const startTime = document.forms[0].start_time.value;
            const apptDate = document.forms[0].appointment_date.value;
            updatePageLock(100, apptDate, startTime, endTime);
        }
    });

    carlosPage.on('submit', {
        'appointment.onAdd': (_form, event) => {
            if (!onAdd(event.submitter)) {
                event.preventDefault();
                return;
            }
            submitting = true;
        }
    });

    carlosPage.on('change', {
        'appointment.dateChanged': (input) => {
            checkDateTypeIn(input);
            checkPageLock();
        },
        'appointment.startTimeChanged': (input) => {
            checkTimeTypeIn(input);
            checkPageLock();
            updateTime();
        },
        'appointment.durationChanged': () => {
            checkPageLock();
        },
        'appointment.endTimeChanged': (input) => {
            checkTimeTypeIn(input);
        },
        'appointment.locationChanged': () => {
            locale();
        },
        'appointment.statusChanged': (select) => {
            const option = select.options[select.selectedIndex];
            if (option) {
                select.style.backgroundColor = option.style.backgroundColor;
            }
        }
    });

    carlosPage.on('blur', {
        'appointment.recalculateEndTime': () => {
            calculateEndTime();
        }
    });

    carlosPage.on('click', {
        'appointment.dismissAlert': (button) => {
            const alertEl = button.closest('.alert');
            if (alertEl) alertEl.style.display = 'none';
        },
        'appointment.dismissGroupWarning': () => {
            const warnEl = document.getElementById('tooManySameDayGroupApptWarning');
            if (warnEl) warnEl.style.display = 'none';
        },
        'appointment.doNotBook': () => {
            onNotBook();
        },
        'appointment.parseSearch': (_button, event) => {
            if (!parseSearch()) {
                event.preventDefault();
            }
        },
        'appointment.paste': (button) => {
            pasteAppt(button.dataset.multipleSameDayGroupAppt === 'true');
        },
        'appointment.repeat': () => {
            onButRepeat();
        },
        'appointment.back': () => {
            cancelPageLock();
            if (window.opener) {
                window.close();
            } else {
                window.history.back();
            }
        }
    });
}());
