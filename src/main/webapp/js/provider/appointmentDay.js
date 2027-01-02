/*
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/appointmentprovideradminday.jsp
 * and WEB-INF/jsp/provider/appointmentFormsLinks.jspf.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings;

    function buildApptUrl(ctx, demographicNo, providerNo, startTime, endTime, duration, year, month, day) {
        const mm = String(month).padStart(2, '0');
        const dd = String(day).padStart(2, '0');
        return ctx + '/appointment/addappointment'
            + '?demographic_no=' + encodeURIComponent(demographicNo)
            + '&provider_no=' + encodeURIComponent(providerNo)
            + '&bFirstDisp=true'
            + '&year=' + encodeURIComponent(String(year))
            + '&month=' + encodeURIComponent(mm)
            + '&day=' + encodeURIComponent(dd)
            + '&start_time=' + encodeURIComponent(startTime)
            + '&end_time=' + encodeURIComponent(endTime)
            + '&duration=' + encodeURIComponent(String(duration));
    }

    function legacyViewSuffix() {
        return new URLSearchParams(window.location.search).get('scheduleView') === 'legacy'
            ? '&scheduleView=legacy' : '';
    }

    function goWeekView(providerNo) {
        self.location.href = settings.contextPath + '/provider/providercontrol?year=' + settings.year
            + '&month=' + settings.month + '&day=' + settings.day
            + '&view=0&displaymode=day&dboperation=searchappointmentday&viewall=1&weekView=true&provider_no='
            + encodeURIComponent(providerNo) + legacyViewSuffix();
    }

    function goZoomView(providerNo, providerName) {
        self.location.href = settings.contextPath + '/provider/providercontrol?year=' + settings.strYear
            + '&month=' + settings.strMonth + '&day=' + settings.strDay
            + '&view=1&curProvider=' + encodeURIComponent(providerNo)
            + '&curProviderName=' + encodeURIComponent(providerName)
            + '&displaymode=day&dboperation=searchappointmentday' + legacyViewSuffix();
    }

    function goFlipView(providerNo) {
        self.location.href = settings.contextPath + '/schedule/FlipView?originalpage='
            + settings.contextPath + '/provider/providercontrol&startDate='
            + settings.year + '-' + settings.month + '-' + settings.day
            + '&provider_no=' + encodeURIComponent(providerNo);
    }

    function goSearchView(providerNo) {
        popupPage(600, 650, settings.contextPath + '/appointment/appointmentsearch?provider_no='
            + encodeURIComponent(providerNo));
    }

    function review(key) {
        if (self.location.href.lastIndexOf('?') > 0) {
            const targetUrl = new URL(self.location.href);
            targetUrl.searchParams.set('viewall', key);
            self.location.href = targetUrl.toString();
            return;
        }
        const site = settings.selectedSite || 'none';
        const url = settings.contextPath + '/provider/providercontrol?year=' + settings.year
            + '&month=' + settings.month + '&day=' + settings.day
            + '&view=0&displaymode=day&dboperation=searchappointmentday&site=' + encodeURIComponent(site)
            + '&viewall=' + encodeURIComponent(key);
        self.location.href = url;
    }

    function findProvider(form) {
        const input = form.elements.namedItem('providername');
        const name = input ? input.value : '';
        popupPage(300, 400, settings.contextPath + '/provider/ViewReceptionistFindProvider?pyear='
            + settings.year + '&pmonth=' + settings.month + '&pday=' + settings.day
            + '&providername=' + encodeURIComponent(name));
    }

    function postPreferenceUpdate(extraParams) {
        const query = [
            'provider_no=' + encodeURIComponent(settings.loggedInProviderNo),
            'start_hour=' + encodeURIComponent(String(settings.startHour)),
            'end_hour=' + encodeURIComponent(String(settings.endHour)),
            'every_min=' + encodeURIComponent(String(settings.everyMin)),
            'color_template=deepblue'
        ].concat(extraParams);
        postViaForm(settings.updatePreferenceUrl + '?' + query.join('&'), 'attachment');
    }

    function changeGroup(select) {
        let groupNo = select.options[select.selectedIndex].value;
        if (groupNo.indexOf('_grp_') !== -1) {
            groupNo = groupNo.substring(5);
        }
        const params = [
            'default_servicetype=' + encodeURIComponent(settings.defaultServiceType || ''),
            'prescriptionQrCodes=' + encodeURIComponent(String(Boolean(settings.prescriptionQrCodes))),
            'mygroup_no=' + encodeURIComponent(groupNo),
            'programId_oscarView=0'
        ];
        for (const eformId of settings.eformIds || []) {
            params.push('eformId=' + encodeURIComponent(eformId));
        }
        for (const formName of settings.encounterFormNames || []) {
            params.push('encounterFormName=' + encodeURIComponent(formName));
        }
        postPreferenceUpdate(params);
    }

    function changeSite(select) {
        const option = select.options[select.selectedIndex];
        select.style.backgroundColor = option.style.backgroundColor;
        const siteName = option.value;
        const groupNo = settings.myGroupNo || '.default';
        postPreferenceUpdate([
            'mygroup_no=' + encodeURIComponent(groupNo),
            'site=' + encodeURIComponent(siteName)
        ]);
    }

    function initBirthdayCakes() {
        const cakes = document.getElementsByClassName('birthday-cake');
        for (let i = 0; i < cakes.length; i++) {
            const cake = cakes[i];
            if (cake.dataset && cake.dataset.month === cake.dataset.bday) {
                cake.style.display = 'inline';
            }
        }
    }

    function initDateMultiplier() {
        const input = document.getElementById('dateMultiplier');
        if (!input) {
            return;
        }
        try {
            const saved = localStorage.getItem('dateMultiplier');
            if (saved) {
                const numeric = parseInt(saved, 10);
                if (!isNaN(numeric) && numeric >= 1 && numeric <= 99) {
                    input.value = numeric;
                }
            }
        } catch {
            // localStorage unavailable.
        }
        input.addEventListener('input', function () {
            try {
                localStorage.setItem('dateMultiplier', this.value);
            } catch {
                // localStorage unavailable.
            }
        });
    }

    function initTooltips() {
        if (typeof bootstrap === 'undefined' || !bootstrap.Tooltip) {
            return;
        }
        document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach((el) => {
            el.setAttribute('title', el.getAttribute('data-title-full') || '');
            new bootstrap.Tooltip(el, {html: true});
        });
    }

    function initAutoRefresh() {
        const seconds = Number(settings.refreshSeconds);
        if (!(seconds > 0) || !settings.heartbeatUrl) {
            return;
        }
        // DEF-279: probe SessionHeartbeat before reloading so a restarting server never replaces the schedule with a 504.
        window.setInterval(() => {
            if (document.hidden) {
                return;
            }
            fetch(settings.heartbeatUrl, {credentials: 'same-origin', cache: 'no-store'})
                .then((response) => {
                    if (response.ok && !response.redirected) {
                        window.location.reload();
                    }
                })
                .catch(() => {
                    // Server unreachable during restart; retry on the next tick.
                });
        }, seconds * 1000);
    }

    function initClinicMessages() {
        try {
            const items = document.querySelectorAll('#clinic_messages_banner .clinic-message-item');
            items.forEach((item) => {
                const key = item.getAttribute('data-dismiss-key');
                if (key && sessionStorage.getItem(key) === '1') {
                    item.style.display = 'none';
                }
            });
        } catch {
            // sessionStorage unavailable.
        }
    }

    function handleShortcut(event) {
        if (!settings || !settings.shortcuts) {
            return;
        }
        const s = settings.shortcuts;
        const code = event.keyCode || event.charCode;
        if (event.altKey) {
            switch (code) {
                case s.adminKey:
                    newWindow(s.adminUrl, 'admin');
                    event.preventDefault();
                    break;
                case s.calendarKey:
                    popupOscarRx(425, 430, s.calendarUrl);
                    event.preventDefault();
                    break;
                case s.edocKey:
                    popupOscarRx('800', '1200', s.edocUrl, 'edocView');
                    event.preventDefault();
                    break;
                case s.resourcesKey:
                    popupOscarRx(550, 687, s.resourcesUrl);
                    event.preventDefault();
                    break;
                case s.helpKey:
                    popupOscarRx(600, 750, s.helpUrl);
                    event.preventDefault();
                    break;
                case s.ticklerKey:
                    popupOscarRx(800, 1200, s.ticklerUrl, s.ticklerTitle);
                    event.preventDefault();
                    break;
                case s.labKey:
                    popupOscarRx(800, 1200, s.labUrl, s.labTitle);
                    event.preventDefault();
                    break;
                case s.msgKey:
                    popupOscarRx(800, 1200, s.msgUrl);
                    event.preventDefault();
                    break;
                case s.monthKey:
                    window.open(s.monthUrl, '_self');
                    event.preventDefault();
                    break;
                case s.conKey:
                    popupOscarRx(800, 1200, s.conUrl);
                    event.preventDefault();
                    break;
                case s.reportKey:
                    popupOscarRx(800, 1200, s.reportUrl, 'reportPage');
                    event.preventDefault();
                    break;
                case s.prefKey:
                    popupOscarRx(715, 680, s.prefUrl);
                    event.preventDefault();
                    break;
                case s.searchKey:
                    popupOscarRx(550, 687, s.searchUrl);
                    event.preventDefault();
                    break;
                case s.dayKey:
                    window.open(s.dayUrl, '_self');
                    event.preventDefault();
                    break;
                case s.viewKey:
                    review(settings.viewAllToggleValue);
                    event.preventDefault();
                    break;
                case s.workflowKey:
                    popupOscarRx(800, 1200, s.workflowUrl, s.workflowTitle);
                    event.preventDefault();
                    break;
                default:
                    break;
            }
        } else if (event.ctrlKey && code === s.logoutKey) {
            window.open(s.logoutUrl, '_self');
            event.preventDefault();
        }
    }

    function detectSearchType(query) {
        if (query.indexOf(',') !== -1) return 'name';
        if (/^\d{8}$/.test(query)) return 'dob';
        if (/^(?:[A-Za-z]{2}[\s\-]*)?(?:\d[\s\-().+]*){9}\d[\s\-]*[A-Za-z]{0,2}$/.test(query)) return 'hinOrPhone';
        if (/^[\d\s\-().+]+$/.test(query)) return 'phone';
        if (/^[A-Za-z]{2,4}\d{4,}/i.test(query)) return 'hin';
        if (/^\d+\s+[A-Za-z]/i.test(query)) return 'address';
        return 'name';
    }

    function initQuickSearch() {
        const input = document.getElementById('quickSearch');
        const clearBtn = document.getElementById('quickSearchClear');
        const dropdown = document.getElementById('quickSearchDropdown');
        const wrapper = document.getElementById('quickSearchWrapper');
        if (!input || !dropdown || !wrapper) {
            return;
        }
        const ctx = document.getElementById('contextPath').value;
        const scheduleProviderNo = document.getElementById('scheduleLoggedInProviderNo').value;
        const scheduleCurrentDate = document.getElementById('scheduleCurrentDate').value;
        const scheduleViewAll = document.getElementById('scheduleViewAll').value;
        const scheduleView = document.getElementById('scheduleView').value;
        const msgs = settings.quickSearchMessages;

        let abortController = null;
        let debounceTimer = null;
        let activeIndex = -1;

        function showDropdown() {
            dropdown.style.display = 'block';
            dropdown.setAttribute('aria-hidden', 'false');
            input.setAttribute('aria-expanded', 'true');
        }

        function hideDropdown() {
            dropdown.style.display = 'none';
            dropdown.setAttribute('aria-hidden', 'true');
            input.setAttribute('aria-expanded', 'false');
            activeIndex = -1;
        }

        function makeBadge(label, cssClass, title, clickHandler) {
            const a = document.createElement('a');
            a.href = '#';
            a.className = 'qs-badge ' + cssClass;
            a.title = title;
            a.textContent = label;
            a.addEventListener('click', (event) => {
                event.preventDefault();
                clickHandler(event);
            });
            return a;
        }

        function appendIconAndText(parent, iconClass, text) {
            const icon = document.createElement('i');
            icon.className = iconClass;
            parent.appendChild(icon);
            parent.appendChild(document.createTextNode('\u00a0' + text));
        }

        function openNextAvailableAppt(item, badgeEl) {
            const mrpProviderNo = item.providerNo;
            if (!mrpProviderNo || !mrpProviderNo.trim()) {
                window.alert(msgs.noMrpAlert);
                return;
            }
            const origText = badgeEl.textContent;
            badgeEl.textContent = '...';
            badgeEl.style.opacity = '0.6';
            badgeEl.style.pointerEvents = 'none';
            fetch(ctx + '/demographic/FindNextAvailableSlot?providerNos=' + encodeURIComponent(mrpProviderNo),
                {credentials: 'same-origin'})
                .then((response) => {
                    if (!response.ok) throw new Error('HTTP ' + response.status);
                    return response.json();
                })
                .then((slot) => {
                    if (!slot.found) {
                        badgeEl.textContent = origText;
                        badgeEl.style.opacity = '';
                        badgeEl.style.pointerEvents = '';
                        window.alert(msgs.noSlotsAlert.replace('{0}', slot.lookaheadDays || 90));
                        return;
                    }
                    const startParts = slot.startTime.split(':');
                    const startMins = parseInt(startParts[0], 10) * 60 + parseInt(startParts[1], 10);
                    const endMins = startMins + slot.duration - 1;
                    const endHH = Math.floor(endMins / 60) % 24;
                    const endMM = endMins % 60;
                    const endTime = (endHH < 10 ? '0' : '') + endHH + ':' + (endMM < 10 ? '0' : '') + endMM;
                    try {
                        sessionStorage.setItem('carlosPendingAppt', JSON.stringify({
                            demographicNo: item.demographicNo,
                            providerNo: slot.providerNo,
                            startTime: slot.startTime,
                            endTime: endTime,
                            duration: slot.duration,
                            year: slot.year,
                            month: slot.month,
                            day: slot.day
                        }));
                    } catch {
                        popupPage(600, 860, buildApptUrl(ctx, item.demographicNo, slot.providerNo,
                            slot.startTime, endTime, slot.duration, slot.year, slot.month, slot.day));
                        hideDropdown();
                        return;
                    }
                    let navUrl = ctx + '/provider/providercontrol'
                        + '?year=' + encodeURIComponent(String(slot.year))
                        + '&month=' + encodeURIComponent(String(slot.month))
                        + '&day=' + encodeURIComponent(String(slot.day))
                        + '&view=' + encodeURIComponent(scheduleView)
                        + '&displaymode=day'
                        + '&dboperation=searchappointmentday'
                        + '&viewall=' + encodeURIComponent(scheduleViewAll)
                        + '&provider_no=' + encodeURIComponent(slot.providerNo);
                    if (scheduleView === '1') {
                        navUrl += '&curProvider=' + encodeURIComponent(slot.providerNo) + '&scheduleView=legacy';
                    }
                    window.location.href = navUrl;
                })
                .catch((err) => {
                    badgeEl.textContent = origText;
                    badgeEl.style.opacity = '';
                    badgeEl.style.pointerEvents = '';
                    console.error('FindNextAvailableSlot error:', err);
                    window.alert(msgs.slotErrorAlert);
                });
            hideDropdown();
        }

        function buildResultRow(item, idx) {
            const row = document.createElement('div');
            row.className = 'qs-result-row' + (idx % 2 === 1 ? ' qs-alt' : '');
            row.setAttribute('role', 'option');
            row.setAttribute('aria-selected', 'false');
            row.addEventListener('click', (event) => {
                if (event.target.closest && event.target.closest('.qs-badge')) return;
                if (item.demographicNo) {
                    popupPage(800, 1200, ctx + '/encounter/IncomingEncounter'
                        + '?demographicNo=' + encodeURIComponent(item.demographicNo)
                        + '&providerNo=' + encodeURIComponent(scheduleProviderNo)
                        + '&curProviderNo=' + encodeURIComponent(scheduleProviderNo)
                        + '&curDate=' + encodeURIComponent(scheduleCurrentDate)
                        + '&encType=&status=');
                    hideDropdown();
                }
            });

            const line1 = document.createElement('div');
            line1.className = 'qs-line1';
            const nameSpan = document.createElement('strong');
            nameSpan.className = 'qs-patient-name';
            nameSpan.textContent = item.formattedName || '';
            if (item.status) {
                const statusBadge = document.createElement('span');
                statusBadge.className = 'qs-status-label';
                statusBadge.textContent = ' (' + item.status + ')';
                nameSpan.appendChild(statusBadge);
            }
            line1.appendChild(nameSpan);

            const badgesDiv = document.createElement('div');
            badgesDiv.className = 'qs-badges';
            badgesDiv.appendChild(makeBadge('M', 'qs-badge-m', msgs.badgeMasterFile, (event) => {
                event.stopPropagation();
                popupPage(800, 1200, ctx + '/demographic/DemographicEdit?demographic_no='
                    + encodeURIComponent(item.demographicNo));
                hideDropdown();
            }));
            badgesDiv.appendChild(makeBadge('E', 'qs-badge-e', msgs.badgeEChart, (event) => {
                event.stopPropagation();
                popupPage(800, 1200, ctx + '/encounter/IncomingEncounter'
                    + '?demographicNo=' + encodeURIComponent(item.demographicNo)
                    + '&providerNo=' + encodeURIComponent(scheduleProviderNo)
                    + '&curProviderNo=' + encodeURIComponent(scheduleProviderNo)
                    + '&curDate=' + encodeURIComponent(scheduleCurrentDate)
                    + '&encType=&status=');
                hideDropdown();
            }));
            badgesDiv.appendChild(makeBadge('Rx', 'qs-badge-rx', msgs.badgePrescriptions, (event) => {
                event.stopPropagation();
                popupPage(800, 1200, ctx + settings.rxEntryPath
                    + '?providerNo=' + encodeURIComponent(scheduleProviderNo)
                    + '&demographicNo=' + encodeURIComponent(item.demographicNo));
                hideDropdown();
            }));
            line1.appendChild(badgesDiv);
            row.appendChild(line1);

            const line2 = document.createElement('div');
            line2.className = 'qs-line2 qs-muted';
            const dobHin = document.createElement('span');
            const dobStrong = document.createElement('strong');
            dobStrong.textContent = msgs.labelDob + ' ';
            dobHin.appendChild(dobStrong);
            dobHin.appendChild(document.createTextNode((item.formattedDob || '\u2014') + '\u00a0\u00a0'));
            const hinStrong = document.createElement('strong');
            hinStrong.textContent = msgs.labelHin + ' ';
            dobHin.appendChild(hinStrong);
            dobHin.appendChild(document.createTextNode(item.hin || '\u2014'));
            line2.appendChild(dobHin);

            const isPatientActive = !item.status || item.status === '' || item.status === 'AC';
            const hasMrp = item.providerNo && item.providerNo.trim();
            if (isPatientActive && hasMrp) {
                const apptBadge = makeBadge('Appt', 'qs-badge-appt', msgs.badgeApptTitle, (event) => {
                    event.stopPropagation();
                    openNextAvailableAppt(item, apptBadge);
                });
                line2.appendChild(apptBadge);
            }
            row.appendChild(line2);

            const line3 = document.createElement('div');
            line3.className = 'qs-line3 qs-muted';
            const hasCell = item.cellPhone && item.cellPhone.trim();
            const hasPhone = item.phone && item.phone.trim();
            const hasEmail = item.email && item.email.trim();
            if (hasCell) {
                appendIconAndText(line3, 'fa-solid fa-mobile-screen-button', item.cellPhone.trim());
            } else if (hasPhone) {
                appendIconAndText(line3, 'fa-solid fa-phone', item.phone.trim());
            }
            if (hasEmail) {
                if (hasCell || hasPhone) line3.appendChild(document.createTextNode('\u00a0\u00a0'));
                appendIconAndText(line3, 'fa-solid fa-envelope', item.email.trim());
            }
            if (!hasCell && !hasPhone && !hasEmail) {
                line3.appendChild(document.createTextNode('\u2014'));
            }
            row.appendChild(line3);

            const doctorName = item.providerName || item.provider || '';
            if (doctorName) {
                const line4 = document.createElement('div');
                line4.className = 'qs-line4 qs-muted';
                appendIconAndText(line4, 'fa-solid fa-user-doctor', doctorName);
                row.appendChild(line4);
            }
            return row;
        }

        function renderResults(data) {
            dropdown.replaceChildren();
            activeIndex = -1;
            if (!Array.isArray(data) || data.length === 0) {
                const noResult = document.createElement('div');
                noResult.className = 'qs-no-results';
                noResult.textContent = msgs.noPatientsFound;
                dropdown.appendChild(noResult);
            } else {
                data.forEach((item, idx) => dropdown.appendChild(buildResultRow(item, idx)));
            }
            const addDiv = document.createElement('div');
            addDiv.className = 'qs-add-link';
            const addA = document.createElement('a');
            addA.href = '#';
            addA.textContent = msgs.addNewPatient;
            addA.addEventListener('click', (event) => {
                event.preventDefault();
                event.stopPropagation();
                popupPage2(ctx + '/demographic/ViewDemographicAddARecordHtm');
                hideDropdown();
            });
            addDiv.appendChild(addA);
            dropdown.appendChild(addDiv);
            showDropdown();
        }

        function doSearch(query) {
            if (query.length < 2) {
                if (abortController) {
                    try { abortController.abort(); } catch { /* ignore */ }
                    abortController = null;
                }
                hideDropdown();
                return;
            }
            const csrfToken = (document.querySelector('input[name="CSRF-TOKEN"]') || {value: ''}).value;
            const body = 'jqueryJSON=true&term=' + encodeURIComponent(query)
                + '&searchType=' + encodeURIComponent(detectSearchType(query));
            if (abortController) {
                try { abortController.abort(); } catch { /* ignore */ }
            }
            abortController = typeof AbortController !== 'undefined' ? new AbortController() : null;
            const opts = {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    'X-Requested-With': 'XMLHttpRequest',
                    'CSRF-TOKEN': csrfToken
                },
                body: body,
                credentials: 'same-origin'
            };
            if (abortController) opts.signal = abortController.signal;
            fetch(ctx + '/demographic/SearchDemographic', opts)
                .then((response) => {
                    if (!response.ok) throw new Error('HTTP ' + response.status);
                    return response.json();
                })
                .then(renderResults)
                .catch((err) => {
                    if (!err || err.name !== 'AbortError') {
                        console.error('Quick search error:', err);
                    }
                });
        }

        function updateActive(rows) {
            rows.forEach((row, idx) => {
                const isActive = idx === activeIndex;
                row.classList.toggle('qs-active', isActive);
                row.setAttribute('aria-selected', isActive ? 'true' : 'false');
                if (isActive) row.scrollIntoView({block: 'nearest'});
            });
        }

        input.addEventListener('input', function () {
            const query = this.value.trim();
            clearBtn.style.display = query ? 'flex' : 'none';
            window.clearTimeout(debounceTimer);
            debounceTimer = window.setTimeout(() => doSearch(query), 300);
        });

        clearBtn.addEventListener('click', () => {
            input.value = '';
            clearBtn.style.display = 'none';
            hideDropdown();
            input.focus();
        });

        input.addEventListener('keydown', (event) => {
            const rows = dropdown.querySelectorAll('.qs-result-row');
            if (event.key === 'ArrowDown') {
                event.preventDefault();
                activeIndex = Math.min(activeIndex + 1, rows.length - 1);
                updateActive(rows);
            } else if (event.key === 'ArrowUp') {
                event.preventDefault();
                activeIndex = Math.max(activeIndex - 1, -1);
                updateActive(rows);
            } else if (event.key === 'Escape' || event.key === 'Tab') {
                hideDropdown();
            } else if (event.key === 'Enter' && activeIndex >= 0 && rows[activeIndex]) {
                rows[activeIndex].click();
            }
        });

        document.addEventListener('click', (event) => {
            if (!wrapper.contains(event.target)) {
                hideDropdown();
            }
        });
    }

    function openPendingApptOnLoad() {
        let pending;
        try {
            const raw = sessionStorage.getItem('carlosPendingAppt');
            if (!raw) return;
            pending = JSON.parse(raw);
            sessionStorage.removeItem('carlosPendingAppt');
        } catch {
            return;
        }
        if (!pending || !pending.startTime) return;
        const ctx = document.getElementById('contextPath').value;
        const popupUrl = buildApptUrl(ctx, pending.demographicNo, pending.providerNo,
            pending.startTime, pending.endTime || '', pending.duration,
            pending.year, pending.month, pending.day);
        window.addEventListener('load', () => {
            popupPage(600, 860, popupUrl);
        });
    }

    carlosPage.start('provider.appointmentDay', (root) => {
        settings = JSON.parse(root.dataset.settings);
        initBirthdayCakes();
        initDateMultiplier();
        initClinicMessages();
        initQuickSearch();
        openPendingApptOnLoad();
        initAutoRefresh();
        showPasswordExpiryWarning();
        scrollOnLoad();
        initTooltips();
        document.addEventListener('keydown', handleShortcut);
    });

    carlosPage.on('click', {
        'schedule.review': (control, event) => {
            event.preventDefault();
            review(control.dataset.viewall);
        },
        'schedule.popupPage': (control, event) => {
            event.preventDefault();
            popupPage(Number(control.dataset.height || 600), Number(control.dataset.width || 860), control.dataset.url);
        },
        'schedule.popupPage2': (control, event) => {
            event.preventDefault();
            popupPage2(control.dataset.url, control.dataset.windowName);
        },
        'schedule.popup': (control, event) => {
            event.preventDefault();
            popup(Number(control.dataset.height || 800), Number(control.dataset.width || 1200),
                control.dataset.url, control.dataset.windowName);
        },
        'schedule.popupWithApptNo': (control, event) => {
            event.preventDefault();
            popupWithApptNo(Number(control.dataset.height || 800), Number(control.dataset.width || 1200),
                control.dataset.url, control.dataset.windowName, control.dataset.apptNo);
        },
        'schedule.newWindow': (control, event) => {
            event.preventDefault();
            newWindow(control.dataset.url, control.dataset.windowName);
        },
        'schedule.openSection': (control, event) => {
            const opener = control.dataset.opener;
            const url = control.dataset.url;
            const windowName = control.dataset.windowName;
            const height = Number(control.dataset.height || 800);
            const width = Number(control.dataset.width || 1200);
            const handled = openScheduleSection(url, (targetUrl) => {
                if (opener === 'popupInboxManager') popupInboxManager(targetUrl, height);
                else if (opener === 'popupOscarRx') popupOscarRx(height, width, targetUrl);
                else if (opener === 'popupPage2') popupPage2(targetUrl, windowName);
                else if (opener === 'newWindow') newWindow(targetUrl, windowName);
                else popup(height, width, targetUrl, windowName);
            }, event);
            if (!handled) event.preventDefault();
        },
        'schedule.quickJump': (control) => {
            const factor = control.dataset.useMultiplier === 'true'
                ? document.getElementById('dateMultiplier').value
                : Number(control.dataset.factor || 1);
            getLocation(control.dataset.direction, factor);
        },
        'schedule.toggleCancelled': (control, event) => {
            event.preventDefault();
            toggleCancelled();
        },
        'schedule.toggleMobileMenu': () => {
            showHideItem('navlistcontents');
        },
        'schedule.dismissClinicMessage': (control) => {
            const item = control.closest('.clinic-message-item');
            if (!item) return;
            const key = item.getAttribute('data-dismiss-key');
            try {
                if (key) sessionStorage.setItem(key, '1');
            } catch {
                // ignore
            }
            item.style.display = 'none';
        },
        'schedule.goWeekView': (control) => {
            goWeekView(control.dataset.providerNo);
        },
        'schedule.goDaySheet': (control) => {
            const y = settings.paramYear;
            const m = settings.paramMonth;
            const d = settings.paramDay;
            const dateStr = y + '-' + m + '-' + d;
            popupPage(600, 750, settings.contextPath + '/report/ViewReportdaysheet?dsmode=all&provider_no='
                + encodeURIComponent(control.dataset.providerNo)
                + '&sdate=' + dateStr + '&edate=' + dateStr + '&sTime=8&eTime=20');
        },
        'schedule.goSearchView': (control) => {
            goSearchView(control.dataset.providerNo);
        },
        'schedule.goFlipView': (control) => {
            goFlipView(control.dataset.providerNo);
        },
        'schedule.goZoomView': (control, event) => {
            event.preventDefault();
            goZoomView(control.dataset.providerNo, control.dataset.providerName);
        },
        'schedule.toggleReason': (control, event) => {
            toggleReason(event, control.dataset.provider);
        },
        'schedule.confirmPopupPage': (control, event) => {
            event.preventDefault();
            confirmPopupPage(600, 860, control.dataset.url, control.dataset.confirm,
                control.dataset.allowDay, control.dataset.allowWeek);
        },
        'schedule.updateApptStatus': (control, event) => {
            event.preventDefault();
            updateApptStatus(control.dataset.url);
        },
        'schedule.onUpdatebill': (control, event) => {
            event.preventDefault();
            onUpdatebill(control.dataset.url);
        },
        'schedule.onUnbilled': (control, event) => {
            event.preventDefault();
            onUnbilled(control.dataset.url);
        },
        'schedule.noop': (control, event) => {
            event.preventDefault();
        }
    });

    carlosPage.on('dblclick', {
        'schedule.goFlipView': (control) => {
            goFlipView(control.dataset.providerNo);
        }
    });

    carlosPage.on('change', {
        'schedule.goWeekView': (select) => {
            goWeekView(select.options[select.selectedIndex].value);
        },
        'schedule.changeSite': (select) => {
            changeSite(select);
        },
        'schedule.changeGroup': (select) => {
            changeGroup(select);
        }
    });

    carlosPage.on('submit', {
        'schedule.findProvider': (form, event) => {
            event.preventDefault();
            findProvider(form);
        }
    });

    carlosPage.on('keydown', {
        'schedule.blockedQuickLinkKey': (control, event) => {
            if (event.key === 'Enter' || event.key === ' ') {
                event.preventDefault();
                event.stopPropagation();
            }
        }
    });
}());
