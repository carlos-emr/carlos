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
 * Modifications by CARLOS Contributors, 2026: extracted from encounter/includes/*.jspf.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const DEFAULT_CONFIG = {
        ctx: '',
        demographicNo: '',
        chartContext: '',
        appointmentNo: '',
        patientSex: '',
        pAge: '',
        popUrl: null,
        i18n: {},
        images: {},
        urls: {
            navSections: {},
            leftNavbar: {}
        },
        calculators: [],
        templates: []
    };

    const RESIZE_ACTIONS = {
        reset: () => { if (typeof window.reset === 'function') window.reset(); },
        rowOneX: () => { if (typeof window.rowOneX === 'function') window.rowOneX(); },
        rowOneSmall: () => { if (typeof window.rowOneSmall === 'function') window.rowOneSmall(); },
        rowOneNormal: () => { if (typeof window.rowOneNormal === 'function') window.rowOneNormal(); },
        rowOneLarge: () => { if (typeof window.rowOneLarge === 'function') window.rowOneLarge(); },
        rowOneFull: () => { if (typeof window.rowOneFull === 'function') window.rowOneFull(); },
        rowTwoX: () => { if (typeof window.rowTwoX === 'function') window.rowTwoX(); },
        rowTwoSmall: () => { if (typeof window.rowTwoSmall === 'function') window.rowTwoSmall(); },
        rowTwoNormal: () => { if (typeof window.rowTwoNormal === 'function') window.rowTwoNormal(); },
        rowTwoLarge: () => { if (typeof window.rowTwoLarge === 'function') window.rowTwoLarge(); },
        rowTwoFull: () => { if (typeof window.rowTwoFull === 'function') window.rowTwoFull(); },
        rowThreeX: () => { if (typeof window.rowThreeX === 'function') window.rowThreeX(); },
        rowThreeSmall: () => { if (typeof window.rowThreeSmall === 'function') window.rowThreeSmall(); },
        rowThreeNormal: () => { if (typeof window.rowThreeNormal === 'function') window.rowThreeNormal(); },
        rowThreeMedium: () => { if (typeof window.rowThreeMedium === 'function') window.rowThreeMedium(); },
        rowThreeLarge: () => { if (typeof window.rowThreeLarge === 'function') window.rowThreeLarge(); },
        rowThreeFull: () => { if (typeof window.rowThreeFull === 'function') window.rowThreeFull(); },
        presBoxX: () => { if (typeof window.presBoxX === 'function') window.presBoxX(); },
        presBoxSmall: () => { if (typeof window.presBoxSmall === 'function') window.presBoxSmall(); },
        presBoxNormal: () => { if (typeof window.presBoxNormal === 'function') window.presBoxNormal(); },
        presBoxLarge: () => { if (typeof window.presBoxLarge === 'function') window.presBoxLarge(); },
        presBoxFull: () => { if (typeof window.presBoxFull === 'function') window.presBoxFull(); }
    };

    let configApplied = false;

    function parseConfig(raw) {
        if (!raw) {
            return null;
        }
        try {
            let parsed = JSON.parse(raw);
            if (typeof parsed === 'string') {
                parsed = JSON.parse(parsed);
            }
            return parsed && typeof parsed === 'object' ? parsed : null;
        } catch {
            return null;
        }
    }

    function applyConfig(element) {
        if (configApplied || !element) {
            return;
        }
        const parsed = parseConfig(element.dataset.settings);
        if (!parsed) {
            return;
        }
        window.encounterConfig = Object.assign({}, DEFAULT_CONFIG, parsed, {
            i18n: Object.assign({}, DEFAULT_CONFIG.i18n, parsed.i18n),
            images: Object.assign({}, DEFAULT_CONFIG.images, parsed.images),
            urls: Object.assign({}, DEFAULT_CONFIG.urls, parsed.urls)
        });
        configApplied = true;
    }

    function openConfiguredPopup(height, width, name, url) {
        if (typeof window.popupPage === 'function') {
            window.popupPage(height, width, name, url);
            return;
        }
        const safeName = (name || '_blank').replace(/\s+/g, '_');
        const props = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=600,screenY=200,top=0,left=0';
        const opened = window.open(url, safeName, props);
        if (opened) {
            opened.focus();
        }
    }

    function submitEncounterOnce(action) {
        const form = document.forms['encForm'];
        if (!form || form.dataset.submitted === 'true') {
            return;
        }
        form.dataset.submitted = 'true';
        form.btnPressed.value = action;
        form.submit();
    }

    // Ensure encounterConfig exists before deferred encounter.js executes initAutoComplete().
    window.encounterConfig = window.encounterConfig || Object.assign({}, DEFAULT_CONFIG);
    applyConfig(document.getElementById('encounterConfigData'));

    carlosPage.start('encounter.config-init', (element) => {
        applyConfig(element);
    });

    carlosPage.start('encounter.split-auto-submit', () => {
        const form = document.forms['encForm'];
        if (form) {
            form.btnPressed.value = 'Save';
            form.submit();
        }
    });

    carlosPage.on('click', {
        'encounter.open-popup': (link, event) => {
            if (event.defaultPrevented || event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
                return;
            }
            event.preventDefault();
            openConfiguredPopup(
                Number(link.dataset.popupHeight) || 700,
                Number(link.dataset.popupWidth) || 960,
                link.dataset.windowName || '_blank',
                link.href
            );
        },
        'encounter.search-submit': (control) => {
            const form = document.forms['ksearch'];
            if (!form || !form.channel || !form.keyword) {
                return;
            }
            const base = form.channel.options[form.channel.selectedIndex].value;
            const query = typeof window.urlencode === 'function'
                ? window.urlencode(form.keyword.value)
                : encodeURIComponent(form.keyword.value);
            openConfiguredPopup(600, 800, control.dataset.windowName || 'search', base + query);
        },
        'encounter.row-resize': (control) => {
            const action = control.dataset.action;
            if (action && Object.hasOwn(RESIZE_ACTIONS, action)) {
                RESIZE_ACTIONS[action]();
            }
        },
        'encounter.show-split-chart': (control) => {
            if (typeof window.showpic === 'function') {
                window.showpic(control.dataset.layer, control.dataset.anchor);
            }
        },
        'encounter.hide-layer': (control) => {
            if (typeof window.hidepic === 'function') {
                window.hidepic(control.dataset.layer);
            }
        },
        'encounter.open-split-chart-entry': (link, event) => {
            if (event.defaultPrevented || event.button || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
                return;
            }
            event.preventDefault();
            if (typeof window.hidepic === 'function') {
                window.hidepic(link.dataset.layer);
            }
            openConfiguredPopup(
                Number(link.dataset.popupHeight) || 600,
                Number(link.dataset.popupWidth) || 700,
                link.dataset.windowName || '_blank',
                link.href
            );
        },
        'encounter.split-chart': (_control, event) => {
            if (typeof window.onSplit === 'function' && !window.onSplit()) {
                event.preventDefault();
            }
        },
        'encounter.print-encounter': (control) => {
            const form = document.forms['encForm'];
            if (form && form.btnPressed) {
                form.btnPressed.value = 'Save';
            }
            openConfiguredPopup(700, 960, 'print', control.dataset.printUrl);
        },
        'encounter.submit-once': (control) => {
            if (control.dataset.action) {
                submitEncounterOnce(control.dataset.action);
            }
        },
        'encounter.exit': () => {
            if (typeof window.closeEncounterWindow === 'function' && window.closeEncounterWindow()) {
                submitEncounterOnce('Exit');
            }
        }
    });

    carlosPage.on('keypress', {
        'encounter.search-keypress': (_input, event) => {
            if (typeof window.grabEnter === 'function' && window.grabEnter(event) === false) {
                event.preventDefault();
            }
        },
        'encounter.template-keypress': (_input, event) => {
            if (typeof window.grabEnterGetTemplate === 'function' && window.grabEnterGetTemplate(event) === false) {
                event.preventDefault();
            }
        }
    });
}());
