/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
/**
 * Client-side behavior for chart left/right navigation module fragments rendered by
 * WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp.
 */
(function () {
    'use strict';

    const UNSAFE_KEYS = new Set(['__proto__', 'constructor', 'prototype']);
    const ALLOWED_CALLBACKS = new Set(['measurementLoaded']);

    function isSafeLocalUrl(url) {
        if (typeof url !== 'string' || !url || /[\u0000-\u001f\u007f]/.test(url)) {
            return false;
        }
        if (url.startsWith('//') || url.includes('\\')) {
            return false;
        }
        try {
            return new URL(url, window.location.href).origin === window.location.origin;
        } catch {
            return false;
        }
    }

    function registerAutoComplete(element) {
        const raw = element.dataset.autocomplete;
        if (!raw) return;
        let payload;
        try {
            payload = JSON.parse(raw);
        } catch {
            return;
        }
        if (!payload || !Array.isArray(payload.items)) return;

        if (payload.forms && typeof window.replaceEncounterFormCompletions === 'function') {
            window.replaceEncounterFormCompletions(
                payload.items.map((item) => [item.key, item.jsExpression, item.bgColour])
            );
            return;
        }

        for (const item of payload.items) {
            if (!item || typeof item.key !== 'string' || UNSAFE_KEYS.has(item.key)) continue;
            if (window.itemColours && typeof window.itemColours === 'object') {
                window.itemColours[item.key] = item.bgColour;
            }
            if (Array.isArray(window.autoCompList) && window.autoCompList.indexOf(item.key) === -1) {
                window.autoCompList.push(item.key);
            }
            if (window.autoCompleted && typeof window.autoCompleted === 'object') {
                window.autoCompleted[item.key] = item.jsExpression;
            }
        }
    }

    function runNavAction(control, event) {
        const raw = control.dataset.navAction;
        if (!raw) return;
        let action;
        try {
            action = JSON.parse(raw);
        } catch {
            return;
        }
        if (!action || typeof action.kind !== 'string') return;

        switch (action.kind) {
            case 'POPUP': {
                if (event.type === 'click') event.preventDefault();
                if (!isSafeLocalUrl(action.url)) return;
                if (action.trackWindow && window.reloadWindows && action.windowName
                        && isSafeLocalUrl(action.trackReloadUrl)) {
                    window.reloadWindows[action.windowName] = action.trackReloadUrl;
                    window.reloadWindows[action.windowName + 'div'] = action.trackDivId || '';
                }
                const width = action.screenWidth ? window.screen.width : Number(action.width) || 0;
                const height = action.screenHeight ? window.screen.height : Number(action.height) || 0;
                if (typeof window.popupPage === 'function') {
                    window.popupPage(width, height, action.windowName || '', action.url);
                }
                if (ALLOWED_CALLBACKS.has(action.menuCallback) && action.menuCallback === 'measurementLoaded'
                        && typeof window.measurementLoaded === 'function') {
                    window.measurementLoaded(action.windowName || '');
                }
                break;
            }
            case 'SHOW_MENU': {
                if (event.type === 'click') event.preventDefault();
                if (typeof action.menuId === 'string' && /^[A-Za-z0-9_-]{1,32}$/.test(action.menuId)
                        && typeof window.showMenu === 'function') {
                    window.showMenu(action.menuId, event);
                }
                break;
            }
            case 'CLEAR_ISSUE_FILTER': {
                if (event.type === 'click') event.preventDefault();
                if (typeof window.clearIssueFilter === 'function') {
                    window.clearIssueFilter();
                }
                break;
            }
            case 'SET_ISSUE_FILTER': {
                if (event.type === 'click') event.preventDefault();
                if (typeof action.issueId === 'string' && /^\d+$/.test(action.issueId)) {
                    if (typeof window.setIssueCheckbox === 'function') {
                        window.setIssueCheckbox(action.issueId);
                    }
                    if (typeof window.filter === 'function') {
                        window.filter(false);
                    }
                }
                break;
            }
            case 'ALERT': {
                if (event.type === 'click') event.preventDefault();
                if (typeof action.message === 'string') {
                    window.alert(action.message);
                }
                break;
            }
            case 'OPEN_ENCOUNTER_FORM': {
                if (event.type === 'click') event.preventDefault();
                if (isSafeLocalUrl(action.url) && typeof window.openEncounterForm === 'function') {
                    window.openEncounterForm(action.url, action.windowName || '', action.formName || '');
                }
                break;
            }
            case 'NOOP':
            default: {
                if (event.type === 'click') event.preventDefault();
                break;
            }
        }
    }

    carlosPage.start('encounter.left-nav', registerAutoComplete);

    carlosPage.on('click', {
        'encounter.nav-action': runNavAction,
        'encounter.nav-prevent-default': (_control, event) => {
            event.preventDefault();
        },
        'encounter.nav-stop-propagation': (_control, event) => {
            event.stopPropagation();
        },
        'encounter.clear-issue-filter': (_control, event) => {
            event.preventDefault();
            if (typeof window.clearIssueFilter === 'function') {
                window.clearIssueFilter();
            }
        },
        'encounter.nav-collapse': (control, event) => {
            event.preventDefault();
            event.stopPropagation();
            const threshold = Number(control.dataset.threshold) || 6;
            if (control.dataset.navbarName && typeof window.listDisplay === 'function') {
                window.listDisplay(control.dataset.navbarName, threshold);
            }
        },
        'encounter.nav-expand': (control, event) => {
            event.preventDefault();
            event.stopPropagation();
            const reloadUrl = control.dataset.reloadUrl || '';
            if (control.dataset.navbarName && isSafeLocalUrl(reloadUrl) && typeof window.loadDiv === 'function') {
                window.loadDiv(control.dataset.navbarName, reloadUrl, 0);
            }
        },
        'encounter.nav-folder-toggle': (button) => {
            const listId = button.getAttribute('aria-controls');
            const list = listId ? document.getElementById(listId) : null;
            if (!list) return;
            const open = button.getAttribute('aria-expanded') !== 'true';
            button.setAttribute('aria-expanded', String(open));
            list.hidden = !open;
        }
    });

    carlosPage.on('mouseover', {
        'encounter.nav-action': runNavAction,
        'encounter.nav-menu-item-hover': (link) => {
            link.style.color = 'black';
        },
        'encounter.nav-link-hover': (link) => {
            link.className = 'linkhover';
        }
    });

    carlosPage.on('mouseout', {
        'encounter.nav-menu-item-unhover': (link) => {
            link.style.color = 'white';
        },
        'encounter.nav-link-unhover': (link) => {
            link.className = 'links';
        }
    });
}());
