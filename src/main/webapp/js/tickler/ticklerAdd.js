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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    let settings = {
        addUrl: '',
        writeAndAddUrl: '',
        broadcastDemoNo: '0',
        multisitesEnabled: false,
        hasSavedPreference: false,
        showPreferenceOption: false,
        taskTo: '',
        taskToNameBinValue: '',
        sites: [],
        messages: {}
    };
    const siteProviders = new Map();
    let currentLoadHandler = null;
    let currentErrorHandler = null;

    function msg(key) {
        return (settings.messages && settings.messages[key]) || '';
    }

    function parseLocalDate(str) {
        const parts = str.split('-').map(Number);
        return new Date(parts[0], parts[1] - 1, parts[2]);
    }

    function formatLocalDate(date) {
        const y = date.getFullYear();
        const m = String(date.getMonth() + 1).padStart(2, '0');
        const d = String(date.getDate()).padStart(2, '0');
        return y + '-' + m + '-' + d;
    }

    function addQuickPick() {
        const dateInput = document.querySelector('input[name="xml_appointment_date"]');
        const container = document.getElementById('quickPickDateOptions');
        if (!dateInput || !container) {
            return;
        }
        container.replaceChildren();

        const optionsByRow = [
            [
                {label: '1y', years: 1},
                {label: '2y', years: 2},
                {label: '3y', years: 3},
                {label: '5y', years: 5},
                {label: '10y', years: 10}
            ],
            [
                {label: '1m', months: 1},
                {label: '2m', months: 2},
                {label: '3m', months: 3},
                {label: '6m', months: 6}
            ],
            [
                {label: '1w', weeks: 1},
                {label: '2w', weeks: 2},
                {label: '3w', weeks: 3},
                {label: '1d', days: 1},
                {label: '2d', days: 2},
                {label: '3d', days: 3},
                {label: 'Clear', isClear: true}
            ]
        ];

        let totalYears = 0;
        let totalMonths = 0;
        let totalWeeks = 0;
        let totalDays = 0;

        const display = document.createElement('div');
        display.className = 'tickler-quick-pick-display';
        display.textContent = '\u00a0';
        container.parentNode.insertBefore(display, container);

        function parseDateInput() {
            const val = dateInput.value;
            if (!val) {
                return new Date();
            }
            const parsed = parseLocalDate(val);
            return Number.isNaN(parsed.getTime()) ? new Date() : parsed;
        }

        let baseDate = parseDateInput();

        function resetTotals() {
            totalYears = 0;
            totalMonths = 0;
            totalWeeks = 0;
            totalDays = 0;
        }

        function setDisplayText(prefix, strongText) {
            const strong = document.createElement('strong');
            strong.textContent = strongText;
            display.replaceChildren(document.createTextNode(prefix), strong);
        }

        function updateDisplayAndDate() {
            if (!baseDate) {
                return;
            }
            const date = CarlosTicklerCalendar.offset(baseDate, totalYears * 12 + totalMonths, 0);
            date.setDate(date.getDate() + totalWeeks * 7 + totalDays);
            dateInput.value = formatLocalDate(date);

            const parts = [];
            if (totalYears) parts.push(totalYears + 'y');
            if (totalMonths) parts.push(totalMonths + 'm');
            if (totalWeeks) parts.push(totalWeeks + 'w');
            if (totalDays) parts.push(totalDays + 'd');
            if (parts.length === 0) parts.push('0d');

            setDisplayText(msg('quickPickFrom') + ' ' + formatLocalDate(baseDate) + ':\u00a0\u00a0\u00a0\u00a0', parts.join(' '));
        }

        dateInput.addEventListener('change', function () {
            baseDate = parseDateInput();
            resetTotals();
            display.textContent = '\u00a0';
        });

        optionsByRow.forEach(function (rowOptions) {
            const row = document.createElement('div');
            rowOptions.forEach(function (opt) {
                const btn = document.createElement('button');
                btn.type = 'button';
                btn.textContent = opt.label;
                btn.title = msg('quickPickTooltip');

                function handleOffset(delta) {
                    if (baseDate === null) {
                        baseDate = parseDateInput();
                        resetTotals();
                    }
                    if (opt.isClear) {
                        const now = new Date();
                        const localDate = new Date(now.getFullYear(), now.getMonth(), now.getDate());
                        baseDate = localDate;
                        resetTotals();
                        dateInput.value = formatLocalDate(localDate);
                        setDisplayText(msg('quickPickReset') + ': ', '0d');
                        return;
                    }
                    const sign = delta < 0 ? -1 : 1;
                    if (opt.years) totalYears += sign * Math.abs(delta);
                    if (opt.months) totalMonths += sign * Math.abs(delta);
                    if (opt.weeks) totalWeeks += sign * Math.abs(delta);
                    if (opt.days) totalDays += sign * Math.abs(delta);
                    updateDisplayAndDate();
                }

                btn.addEventListener('click', function (e) {
                    e.preventDefault();
                    const delta = e.shiftKey ? -1 : 1;
                    const multiplier = opt.years || opt.months || opt.weeks || opt.days || 0;
                    handleOffset(delta * multiplier);
                });

                btn.addEventListener('contextmenu', function (e) {
                    e.preventDefault();
                    if (opt.isClear) {
                        baseDate = null;
                        resetTotals();
                        dateInput.value = formatLocalDate(new Date());
                        setDisplayText(msg('quickPickReset') + ': ', '0d');
                    } else {
                        const multiplier = opt.years || opt.months || opt.weeks || opt.days || 0;
                        handleOffset(-1 * multiplier);
                    }
                });

                row.appendChild(btn);
            });
            container.appendChild(row);
        });
    }

    function rememberTicklerRecipient(value) {
        const searchForm = document.forms.namedItem('ADDAPPT');
        if (searchForm && searchForm.elements.taskTo) {
            searchForm.elements.taskTo.disabled = false;
            searchForm.elements.taskTo.value = value;
        }
    }

    function populateSiteProviders(selectEl, userInitiated) {
        if (!selectEl || !selectEl.form || !selectEl.form.task_assigned_to) {
            return;
        }
        const target = selectEl.form.task_assigned_to;
        const blank = document.createElement('option');
        blank.value = '';
        target.replaceChildren(blank);

        if (selectEl.value !== 'none') {
            const list = siteProviders.get(selectEl.value) || [];
            list.forEach(function (provider) {
                const option = document.createElement('option');
                option.value = provider.providerNo;
                option.textContent = provider.label != null
                    ? provider.label
                    : provider.lastName + ', ' + provider.firstName;
                if (provider.selected) {
                    option.selected = true;
                }
                target.appendChild(option);
            });
        }
        if (selectEl.selectedIndex >= 0) {
            selectEl.style.backgroundColor = selectEl.options[selectEl.selectedIndex].style.backgroundColor;
        }
        // Initial rendering must leave an automatic MRP untransported.
        if (userInitiated) {
            rememberTicklerRecipient(target.value);
        }
    }

    function initMultisite() {
        const siteSelect = document.getElementById('site');
        if (!settings.multisitesEnabled || !siteSelect) {
            return;
        }
        siteProviders.clear();
        (settings.sites || []).forEach(function (site) {
            siteProviders.set(site.name, site.providers || []);
        });
        siteSelect.value = 'none';
        populateSiteProviders(siteSelect, false);

        if (settings.showPreferenceOption) {
            if (settings.hasSavedPreference) {
                const selectWrapper = document.getElementById('selectWrapper');
                const nameWrapper = document.getElementById('nameWrapper');
                const preferenceLink = document.getElementById('preferenceLink');
                if (selectWrapper) selectWrapper.style.display = 'none';
                if (nameWrapper) nameWrapper.style.display = 'block';
                if (preferenceLink) preferenceLink.style.display = 'inline-block';
            }
            const prefKey = '__pref__';
            const taskToBin = document.getElementById('taskToBin');
            const taskToNameBin = document.getElementById('taskToNameBin');
            const prefValue = taskToBin ? taskToBin.value : settings.taskTo;
            const prefName = taskToNameBin ? taskToNameBin.value : settings.taskToNameBinValue;
            siteProviders.set(prefKey, [{providerNo: prefValue, label: prefName, selected: true}]);

            const prefSiteOption = document.createElement('option');
            prefSiteOption.value = prefKey;
            prefSiteOption.textContent = msg('selectPreference');
            prefSiteOption.selected = true;
            siteSelect.appendChild(prefSiteOption);
            populateSiteProviders(siteSelect, false);
        }
    }

    function toggleWrappers() {
        const selectWrapper = document.getElementById('selectWrapper');
        const nameWrapper = document.getElementById('nameWrapper');
        if (!selectWrapper || !nameWrapper) {
            return;
        }
        if (selectWrapper.style.display === 'none') {
            selectWrapper.style.display = 'block';
            nameWrapper.style.display = 'none';
        } else {
            selectWrapper.style.display = 'none';
            nameWrapper.style.display = 'block';
        }
    }

    function prepareTicklerPatientSearch(searchForm) {
        const source = document.forms.namedItem('serviceform');
        const mappings = [
            ['ticklerMessage', 'ticklerMessage'],
            ['xml_appointment_date', 'ticklerDraftDate'],
            ['priority', 'ticklerDraftPriority']
        ];
        const controls = mappings.map(function (names) {
            return [
                source && source.elements.namedItem(names[0]),
                searchForm && searchForm.elements.namedItem(names[1])
            ];
        });
        if (controls.some(function (pair) {
            return pair.some(function (field) {
                return !field || typeof field.value !== 'string';
            });
        })) {
            CarlosTicklerValidation.show(msg('draftSearchUnavailable'));
            return false;
        }
        controls.forEach(function (pair) {
            pair[1].value = pair[0].value;
        });
        return true;
    }

    function resizeTextMessage() {
        const messageBox = document.getElementById('ticklerMessage');
        if (!messageBox) {
            return;
        }
        const newHeight = messageBox.offsetHeight + window.innerHeight - document.body.clientHeight - 20;
        if (newHeight > 50) {
            messageBox.style.height = newHeight + 'px';
        }
    }

    function isValidDate(value) {
        const dateWrapper = new Date(value);
        return !Number.isNaN(dateWrapper.getDate());
    }

    function validateDemoNo() {
        const form = document.serviceform;
        let valid = true;
        if (form.demographic_no.value === '') {
            CarlosTicklerValidation.show(msg('msgInvalidDemographic'));
            valid = false;
        }
        if (form.xml_appointment_date.value === '' || !isValidDate(form.xml_appointment_date.value)) {
            CarlosTicklerValidation.show(msg('msgMissingDate'));
            valid = false;
        }
        if (!form.task_assigned_to || form.task_assigned_to.options.length === 0 || form.task_assigned_to.value === '') {
            CarlosTicklerValidation.show(msg('msgMustAssignProvider'));
            valid = false;
        }
        return valid;
    }

    function enableSubmitButtons() {
        document.querySelectorAll('.action-bar-bottom .btn-primary, .action-bar-bottom .btn-secondary')
            .forEach(function (btn) {
                btn.disabled = false;
            });
    }

    function saveTickler(form, writeToEncounter) {
        CarlosTicklerValidation.reset();
        if (!validateDemoNo()) {
            return;
        }
        document.querySelectorAll('.action-bar-bottom .btn-primary, .action-bar-bottom .btn-secondary')
            .forEach(function (btn) {
                btn.disabled = true;
            });

        let submitTimeout;
        let iframe = document.getElementById('ticklerSubmitFrame');
        if (!iframe) {
            iframe = document.createElement('iframe');
            iframe.id = 'ticklerSubmitFrame';
            iframe.name = 'ticklerSubmitFrame';
            iframe.style.display = 'none';
            document.body.appendChild(iframe);
        }
        if (currentErrorHandler) {
            iframe.removeEventListener('error', currentErrorHandler);
        }
        currentErrorHandler = function () {
            console.error('[ticklerAdd] iframe network error during form submission');
            alert(msg('errorNetworkFailed'));
            enableSubmitButtons();
        };
        iframe.addEventListener('error', currentErrorHandler);

        if (currentLoadHandler) {
            iframe.removeEventListener('load', currentLoadHandler);
        }
        currentLoadHandler = function () {
            clearTimeout(submitTimeout);
            try {
                if (iframe.contentWindow.location.href === 'about:blank') {
                    return;
                }
            } catch (e) {
                console.error('[ticklerAdd] iframe cross-origin access blocked - possible session expiry:', e);
                alert(msg('errorSessionExpired'));
                enableSubmitButtons();
                return;
            }
            try {
                const doc = iframe.contentDocument;
                if (doc && doc.getElementById('tickler-recipient-refused')) {
                    CarlosTicklerValidation.show(msg('recipientRequired'));
                    enableSubmitButtons();
                    return;
                }
                if (!doc || !doc.getElementById('tickler-save-ok')) {
                    console.error('[ticklerAdd] Server did not confirm tickler save - possible server-side error');
                    alert(msg('errorSaveFailed'));
                    enableSubmitButtons();
                    return;
                }
                if (doc.getElementById('tickler-save-ok-link-failed')) {
                    alert(msg('warnLinkFailed'));
                }
                if (doc.getElementById('tickler-write-encounter-failed')) {
                    alert(msg('warnEncounterWriteFailed'));
                }
            } catch (e) {
                console.error('[ticklerAdd] Cannot read iframe response body - possible session expiry:', e);
                alert(msg('errorSessionExpired'));
                enableSubmitButtons();
                return;
            }

            const opener = carlosPage.opener();
            if (writeToEncounter) {
                try {
                    if (opener) {
                        let ref = opener.location.href;
                        if (ref.indexOf('updateParent') === -1) {
                            ref = ref + (ref.indexOf('?') > -1 ? '&' : '?') + 'updateParent=true';
                        }
                        opener.location = ref;
                    }
                } catch (e) {
                    console.error('[ticklerAdd] Failed to reload opener for write-to-encounter:', e);
                }
            } else {
                try {
                    if (opener && typeof opener.reloadNav === 'function') {
                        opener.reloadNav('tickler');
                    }
                } catch (e) {
                    console.error('[ticklerAdd] Failed to call opener.reloadNav:', e);
                }
            }

            try {
                ['all', settings.broadcastDemoNo].forEach(function (scope) {
                    const bc = new BroadcastChannel('carlos_tickler_refresh_' + scope);
                    bc.postMessage({action: 'refresh'});
                    bc.close();
                });
            } catch (e) {
                console.error('[ticklerAdd] BroadcastChannel broadcast failed:', e);
                try {
                    if (opener) {
                        opener.location.reload();
                    }
                } catch (fallbackErr) {
                    console.warn('[ticklerAdd] Could not reload opener - user may need to refresh manually:', fallbackErr);
                }
            }
            setTimeout(function () {
                window.close();
            }, 500);
        };
        iframe.addEventListener('load', currentLoadHandler);

        form.action = writeToEncounter ? settings.writeAndAddUrl : settings.addUrl;
        form.target = 'ticklerSubmitFrame';
        form.submit();
        submitTimeout = setTimeout(function () {
            console.error('[ticklerAdd] Form submission timed out after 30s');
            alert(msg('errorSaveFailed'));
            enableSubmitButtons();
        }, 30000);
    }

    // Called by appointmentEditConflict.jsp, appointmentaddrecordprint.jsp, and appointmenteditrepeatbooking.jsp.
    window.refresh = function () {
        const u = window.location.href;
        if (u.lastIndexOf('view=1') > 0) {
            window.location.href = u.substring(0, u.lastIndexOf('view=1')) + 'view=0' + u.substring(u.lastIndexOf('view=1') + 6);
        } else {
            window.location.reload();
        }
    };

    carlosPage.start('tickler.add', function (root) {
        if (root.dataset.settings) {
            settings = JSON.parse(root.dataset.settings);
        }
        const active = document.activeElement;
        const searchForm = document.forms.namedItem('ADDAPPT');
        if ((!active || active === document.body || active === document.documentElement)
                && searchForm && searchForm.keyword) {
            window.focus();
            searchForm.keyword.focus();
            searchForm.keyword.select();
        }
        addQuickPick();
        initMultisite();
        if (document.serviceform) {
            document.serviceform.addEventListener('change', function (event) {
                if (event.target.name === 'task_assigned_to') {
                    rememberTicklerRecipient(event.target.value);
                }
            });
        }
        window.addEventListener('resize', resizeTextMessage);
        resizeTextMessage();
    });

    carlosPage.on('submit', {
        'tickler.preparePatientSearch': function (form, event) {
            if (!prepareTicklerPatientSearch(form)) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('change', {
        'tickler.changeSite': function (select) {
            populateSiteProviders(select, true);
        },
        'tickler.pasteMessageText': function (select) {
            const target = document.getElementById('ticklerMessage');
            if (target && select.selectedIndex >= 0) {
                target.value = select.options[select.selectedIndex].text;
            }
        }
    });

    carlosPage.on('click', {
        'tickler.toggleWrappers': function (button, event) {
            event.preventDefault();
            toggleWrappers();
        },
        'tickler.save': function (button) {
            saveTickler(button.form, false);
        },
        'tickler.saveAndWrite': function (button) {
            saveTickler(button.form, true);
        }
    });
}());
