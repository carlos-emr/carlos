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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings;

    function popupScheduleWindow(height, width, url) {
        const props = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open(url, 'oscar_appt', props);
        if (popup !== null && popup.opener === null) {
            popup.opener = self;
        }
    }

    /**
     * Submits preference updates using the base URL with parameters solely in the POST body (DEF-008).
     */
    function postGroupPreference(groupNo) {
        const fields = [
            ['provider_no', settings.curUserNo],
            ['start_hour', String(settings.startHour)],
            ['end_hour', String(settings.endHour)],
            ['every_min', String(settings.everyMin)],
            ['color_template', 'deepblue'],
            ['mygroup_no', groupNo]
        ];
        for (const eformId of settings.eformIds || []) {
            fields.push(['eformId', eformId]);
        }
        for (const formName of settings.encounterFormNames || []) {
            fields.push(['encounterFormName', formName]);
        }
        const popup = window.open('', 'oscar_appt',
            'height=10,width=10,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0');
        carlosPostForm(settings.updatePreferenceUrl, fields, {target: 'oscar_appt', popup: popup});
    }

    function refreshTabAlerts(id) {
        const el = document.getElementById(id);
        if (!el || !settings) {
            return;
        }
        const url = settings.tabAlertsUrl + '?id=' + encodeURIComponent(id);
        carlosPage.get(url)
            .then((response) => response.text())
            .then((html) => carlosPage.insert(el, html))
            .catch(() => {
                // Hidden or temporarily unavailable tabs are ignored silently as before.
            });
    }

    function refreshAllTabAlerts() {
        refreshTabAlerts('oscar_new_lab');
        refreshTabAlerts('oscar_new_msg');
        refreshTabAlerts('oscar_new_tickler');
        refreshTabAlerts('oscar_scratch');
    }

    // Called by DisplayMessages.jsp, documentsInQueues.jsp, and scratch/index.jsp.
    window.callRefreshTabAlerts = function (id) {
        window.setTimeout(() => refreshTabAlerts(id), 10);
    };

    // Called by preferencesSaved.js after updating schedule preferences.
    window.refresh1 = function () {
        const u = self.location.href;
        if (u.lastIndexOf('&providerview=') > 0) {
            self.location.href = u.substring(0, u.lastIndexOf('&providerview='));
        }
        if (u.lastIndexOf('&mygroup_no=') > 0) {
            self.location.href = u.substring(0, u.lastIndexOf('&mygroup_no='));
        } else {
            history.go(0);
        }
    };

    function handleShortcut(event) {
        if (!settings || !settings.shortcuts) {
            return;
        }
        const s = settings.shortcuts;
        const code = event.keyCode || event.charCode;
        if (event.altKey) {
            switch (code) {
                case s.adminKey:
                    popupScheduleWindow(700, 687, s.adminUrl);
                    event.preventDefault();
                    break;
                case s.billingKey:
                    popupScheduleWindow(600, 1024, s.billingUrl);
                    event.preventDefault();
                    break;
                case s.calendarKey:
                    popupScheduleWindow(425, 430, s.calendarUrl);
                    event.preventDefault();
                    break;
                case s.edocKey:
                    popupScheduleWindow(700, 1024, s.edocUrl);
                    event.preventDefault();
                    break;
                case s.resourcesKey:
                    popupScheduleWindow(550, 687, s.resourcesUrl);
                    event.preventDefault();
                    break;
                case s.helpKey:
                    popupScheduleWindow(600, 750, s.helpUrl);
                    event.preventDefault();
                    break;
                case s.ticklerKey:
                    popupScheduleWindow(700, 1024, s.ticklerUrl);
                    event.preventDefault();
                    break;
                case s.labKey:
                    popupScheduleWindow(600, 1024, s.labUrl);
                    event.preventDefault();
                    break;
                case s.msgKey:
                    popupScheduleWindow(600, 1024, s.msgUrl);
                    event.preventDefault();
                    break;
                case s.monthKey:
                    window.open(s.monthUrl, '_self');
                    event.preventDefault();
                    break;
                case s.conKey:
                    popupScheduleWindow(625, 1024, s.conUrl);
                    event.preventDefault();
                    break;
                case s.reportKey:
                    popupScheduleWindow(650, 1024, s.reportUrl);
                    event.preventDefault();
                    break;
                case s.prefKey:
                    popupScheduleWindow(715, 680, s.prefUrl);
                    event.preventDefault();
                    break;
                case s.searchKey:
                    popupScheduleWindow(550, 687, s.searchUrl);
                    event.preventDefault();
                    break;
                case s.dayKey:
                    window.open(s.dayUrl, '_self');
                    event.preventDefault();
                    break;
                case s.viewKey:
                    if (typeof window.review === 'function') {
                        window.review(settings.viewAllToggleValue);
                    }
                    event.preventDefault();
                    break;
                case s.workflowKey:
                    popupScheduleWindow(700, 1024, s.workflowUrl);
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

    carlosPage.start('provider.appointmentMonth', (root) => {
        settings = JSON.parse(root.dataset.settings);
        refreshAllTabAlerts();
        document.addEventListener('keypress', handleShortcut);
    });

    carlosPage.on('change', {
        'month.selectSite': (select) => {
            const option = select.options[select.selectedIndex];
            select.style.backgroundColor = option.style.backgroundColor;
            const siteName = option.value;
            const groupNo = settings.myGroupNo || 'all';
            const providerView = settings.providerView || '';
            if (providerView.indexOf('_grp_') !== -1) {
                window.open(settings.siteBaseUrl + '&site=' + encodeURIComponent(siteName)
                    + '&mygroup_no=' + encodeURIComponent(groupNo), '_self');
            } else {
                window.open(settings.siteBaseUrl + '&site=' + encodeURIComponent(siteName)
                    + '&providerview=' + encodeURIComponent(providerView), '_self');
            }
        },
        'month.selectProvider': (select) => {
            const value = select.options[select.selectedIndex].value;
            if (value.indexOf('_grp_') !== -1) {
                postGroupPreference(value.substring(5));
            } else {
                const href = self.location.href;
                const cut = href.lastIndexOf('&providerview=');
                const base = cut > 0 ? href.substring(0, cut) : href;
                self.location.href = base + '&providerview=' + encodeURIComponent(value);
            }
        }
    });

    carlosPage.on('submit', {
        'month.jumpToDate': (form) => {
            const goField = form.elements.namedItem('Go');
            if (goField) {
                goField.value = 'GO';
            }
        }
    });
}());
