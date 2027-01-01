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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicsearchresults.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let openEncounterInTab = false;
    let rxWindowName = 'carlosRxWindow';

    function showHideItem(id) {
        const element = document.getElementById(id);
        if (!element) {
            return;
        }
        element.style.display = element.style.display === 'inline' ? 'none' : 'inline';
    }

    function openPopup(vheight, vwidth, url, windowName) {
        if (openEncounterInTab && typeof window.popupTab === 'function') {
            return window.popupTab(url);
        }
        const props = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open(url, windowName, props);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    function openEChartPopup(vheight, vwidth, url) {
        if (openEncounterInTab && typeof window.popupTab === 'function') {
            return window.popupTab(url);
        }
        const props = 'height=' + vheight + ',width=' + vwidth
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=20,left=20';
        const popup = window.open(url, 'encounter', props);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    function selectForMessenger(keyword, demoNo) {
        try {
            const openerWindow = window.carlosPage.opener();
            if (openerWindow && !openerWindow.closed && openerWindow.document.forms[0]) {
                openerWindow.document.forms[0].demographic_no.value = demoNo;
                openerWindow.document.forms[0].selectedDemo.value = keyword;
                openerWindow.document.forms[0].keyword.value = keyword;
            }
        } catch (err) {
            // Cross-window access failed; popup will still close.
        }
        window.close();
    }

    window.carlosPage.start('demographic.search-results', function (container) {
        openEncounterInTab = container.dataset.openEncounterInTab === 'true';
        if (container.dataset.rxWindowName) {
            rxWindowName = container.dataset.rxWindowName;
        }
        const keyword = document.titlesearch && document.titlesearch.keyword;
        if (keyword) {
            keyword.focus();
            keyword.select();
        }
    });

    window.carlosPage.on('click', {
        'demographic.toggle-search': function (control, event) {
            event.preventDefault();
            showHideItem(control.dataset.target || 'demographicSearch');
        },
        'demographic.select-messenger': function (control, event) {
            event.preventDefault();
            selectForMessenger(control.dataset.patientName || '', control.dataset.demographicNo || '');
        },
        'demographic.open-popup': function (control, event) {
            event.preventDefault();
            openPopup(
                Number(control.dataset.height || 800),
                Number(control.dataset.width || 1200),
                control.dataset.url || '',
                rxWindowName
            );
        },
        'demographic.open-echart': function (control, event) {
            event.preventDefault();
            openEChartPopup(
                Number(control.dataset.height || 800),
                Number(control.dataset.width || 1200),
                control.dataset.url || ''
            );
        }
    });
})();
