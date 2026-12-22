/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Changes since it was moved out of mainMenu.jsp: Copyright (C) 2026 CARLOS Contributors.
 *
 * Behaviour of the shared top menu, WEB-INF/jsp/provider/mainMenu.jsp. It was the inline
 * <script> block and the inline onclick attributes of that page; it was moved here so the menu
 * runs under a Content-Security-Policy of "script-src 'self'; script-src-attr 'none'", which the
 * Schedule Workspace sends (issue #7452). It came from mainMenu.jsp, so it keeps that page's
 * copyright notice and its GPL-3.0-or-later licence.
 *
 * The menu markup says what each entry does with data- attributes, and nothing here builds
 * markup or script from them:
 *
 *   data-menu-url      where the entry goes: a path inside CARLOS, rendered by the server
 *   data-menu-popup    how it opens when it is not navigated in place:
 *                        page2  popupPage2(url[, window])
 *                        page   popupPage(height, width, url)
 *                        rx     popupOscarRx(height, width, url)
 *                        popup  popup(height, width, url, window)
 *                        window newWindow(url, window)
 *                        inbox  popupInboxManager(url, height)
 *   data-menu-size     "HEIGHTxWIDTH" (or just "HEIGHT") for those helpers
 *   data-menu-window   the window name, where the helper takes one
 *   data-menu-section  present when the entry follows the schedule navigation mode
 *                      (openScheduleMenuSection: in place in tab and focused mode, Alt-click
 *                      for a new tab, the popup otherwise)
 *   data-menu-action   an entry that is not a destination:
 *                        review     the Schedule tab while "view all" is on (data-review-key)
 *                        toggle     the mobile menu button (data-menu-target)
 *                        help-url   the clinic help address (data-help-url; http and https only)
 *                        help-show / help-hide   the clinic help panel
 *
 * The script tag says where the menu is: data-schedule-nav="true" on a section page opened inside
 * the schedule shell (?scheduleNav=1), data-schedule-root="true" on the schedule itself (the
 * Schedule Workspace), whose page sets the saved navigation mode through
 * applyScheduleNavigationPreference once its own scripts load.
 *
 * It is a classic script loaded at the end of the menu, exactly where the inline block used to
 * run. The globals it defines (contextPath, scheduleNavActive, openScheduleMenuSection,
 * applyScheduleNavigationPreference and the popup fallbacks) are the ones the including pages
 * already relied on, so they stay global on purpose.
 */

var mainMenuScript = document.currentScript;
var scheduleNavActive = !!(mainMenuScript && mainMenuScript.getAttribute('data-schedule-nav') === 'true');
// The schedule itself (the Schedule Workspace) rather than a section opened from it: its sections
// open as the legacy day page's openScheduleSection opens them, never in place in tab mode.
var scheduleMenuRoot = !!(mainMenuScript && mainMenuScript.getAttribute('data-schedule-root') === 'true');
var scheduleMenuRootMode = 'popup';
var contextPath = document.getElementById("contextPath").value;

function normalizeScheduleMenuNavigationMode(mode) {
    if (mode === 'tab' || mode === 'focused') {
        return mode;
    }
    return 'popup';
}

function applyScheduleMenuNavigationPreference(mode) {
    var normalizedMode = normalizeScheduleMenuNavigationMode(mode);
    if (scheduleMenuRoot) {
        scheduleMenuRootMode = normalizedMode;
        return;
    }
    scheduleNavActive = normalizedMode === 'tab' || normalizedMode === 'focused';
}

var existingApplyScheduleNavigationPreference = window.applyScheduleNavigationPreference;
window.applyScheduleNavigationPreference = function(mode) {
    applyScheduleMenuNavigationPreference(mode);
    if (typeof existingApplyScheduleNavigationPreference === 'function'
            && existingApplyScheduleNavigationPreference !== applyScheduleMenuNavigationPreference) {
        existingApplyScheduleNavigationPreference(mode);
    }
};

function handleScheduleMenuNavigationPreferenceMessage(message) {
    if (message && message.mode) {
        // Through the page's hook, so a page that keeps its own copy of the mode (the Schedule
        // Workspace's popup helpers) follows a change saved in another tab too.
        window.applyScheduleNavigationPreference(message.mode);
    }
}

try {
    var scheduleNavigationPreferenceChannel = new BroadcastChannel('carlos_schedule_navigation_mode');
    scheduleNavigationPreferenceChannel.onmessage = function(event) {
        handleScheduleMenuNavigationPreferenceMessage(event.data);
    };
} catch(e) { /* BroadcastChannel not supported */ }

try {
    window.addEventListener('storage', function(event) {
        if (event.key !== 'carlos_schedule_navigation_mode' || !event.newValue) {
            return;
        }
        try {
            handleScheduleMenuNavigationPreferenceMessage(JSON.parse(event.newValue));
        } catch(e) {}
    });
} catch(e) {}

/**
 * The schedule-shell address of a menu section: this page's own address with the entry's path,
 * query and fragment, and scheduleNav=1 added to the end of the query, as before. It is built on
 * this page's URL, so it can only be an address on this site whatever the entry holds.
 */
function scheduleMenuSectionAddress(url) {
    var address = new window.URL(window.location.href);
    var entry = new window.URL(url, address.href);
    address.pathname = entry.pathname;
    address.search = (entry.search ? entry.search + '&' : '?') + 'scheduleNav=1';
    address.hash = entry.hash;
    return address.toString();
}

/** A new tab without the schedule shell (Alt-click), with no handle on this page. */
function openScheduleMenuPlainTab(url) {
    if (typeof popupTab === 'function') {
        popupTab(url);
    } else {
        window.open(url, '_blank', 'noopener');
    }
}

/**
 * A section opened from the schedule itself, as the legacy day page's openScheduleSection does:
 * focused mode goes there in place inside the schedule shell (Alt-click: a plain tab), tab mode
 * hands the shell address to the page's helper (which opens a tab) and leaves the schedule where
 * it is, and popup mode opens the popup.
 */
function openScheduleRootSection(url, popupAction, clickEvent) {
    var altKey = !!(clickEvent && clickEvent.altKey);
    if (scheduleMenuRootMode === 'focused' && altKey) {
        openScheduleMenuPlainTab(url);
        return false;
    }
    if (scheduleMenuRootMode === 'focused') {
        // Only the shell address, built on this page's own URL, is ever navigated to here.
        window.location.href = scheduleMenuSectionAddress(url);
        return false;
    }
    if (typeof popupAction === 'function') {
        popupAction(scheduleMenuRootMode === 'popup' ? url : scheduleMenuSectionAddress(url));
    }
    return false;
}

function openScheduleMenuSection(url, popupAction, clickEvent) {
    if (scheduleMenuRoot) {
        return openScheduleRootSection(url, popupAction, clickEvent);
    }
    if (scheduleNavActive && !(clickEvent && clickEvent.altKey)) {
        window.location.href = scheduleMenuSectionAddress(url);
        return false;
    }
    if (scheduleNavActive && clickEvent && clickEvent.altKey) {
        // Alt-click intentionally escapes the schedule shell without changing the user's saved mode.
        openScheduleMenuPlainTab(url);
        return false;
    }
    if (typeof popupAction === 'function') {
        popupAction(url);
    }
    return false;
}

function fallbackMenuPopup(height, width, url, windowName) {
    var windowprops = "height=" + height + ",width=" + width
        + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=50,top=0,left=0";
    var opened = window.open(url, windowName, windowprops);
    if (opened) {
        opened.focus();
    }
    return opened;
}

function openMenuPopup(height, width, url, windowName) {
    if (typeof window.popup === 'function' && !window.popup.scheduleMenuFallback) {
        return window.popup(height, width, url, windowName);
    }
    return fallbackMenuPopup(height, width, url, windowName);
}
fallbackMenuPopup.scheduleMenuFallback = true;

if (typeof window.popup !== 'function') {
    // Some schedule-shell pages include this shared menu without the legacy popup helper.
    window.popup = fallbackMenuPopup;
}

if (typeof newWindow !== 'function') {
    window.newWindow = function(url, windowName) {
        return openMenuPopup(window.innerHeight || 700, window.innerWidth || 1024, url, windowName);
    };
}

if (typeof popupPage2 !== 'function') {
    window.popupPage2 = function(varpage, windowname, vheight, vwidth) {
        windowname = typeof windowname !== 'undefined' ? windowname : 'apptProviderSearch';
        vheight = typeof vheight !== 'undefined' ? vheight : 700;
        vwidth = typeof vwidth !== 'undefined' ? vwidth : 1024;
        return openMenuPopup(vheight, vwidth, varpage, windowname);
    };
}

if (typeof popupPage !== 'function') {
    window.popupPage = function(vheight, vwidth, varpage) {
        return openMenuPopup(vheight, vwidth, varpage, 'apptProviderSearch');
    };
}

if (typeof popupOscarRx !== 'function') {
    window.popupOscarRx = function(vheight, vwidth, varpage) {
        return openMenuPopup(vheight, vwidth, varpage, 'oscarRx_appt');
    };
}

if (typeof popupInboxManager !== 'function') {
    window.popupInboxManager = function(varpage, height, width) {
        return openMenuPopup(height || 700, width || 1215, varpage, 'apptProviderInbox');
    };
}

function openPreferences(providerNumber) {
    if (typeof jQuery !== 'function' || typeof jQuery.fn.dialog !== 'function') {
        // Some pages include this shared menu without jQuery UI. Use the same popup path instead of loading jQuery twice.
        popupPage(800, 1000, contextPath + "/provider/ViewProviderPreference?provider_no=" + encodeURIComponent(providerNumber));
        return;
    }
    const $div = jQuery('<div />').appendTo('body');
    const dialogContainer = $div.attr('id', 'preference-dialog');
    const data = {
        "provider_no": providerNumber
    };
    const url = contextPath + "/provider/ViewProviderPreference";
    const dialog = dialogContainer.load(url, data).dialog({
        modal: true,
        width: 685,
        height: 355,
        draggable: false,
        title: "Provider Preferences",
    }).dialog("open");
}

/**
 * Reads "HEIGHTxWIDTH" from data-menu-size. A missing part stays undefined, so each helper keeps
 * its own default exactly as when the inline handler left that argument out.
 */
function mainMenuSize(entry) {
    var parts = (entry.getAttribute('data-menu-size') || '').split('x');
    var height = parseInt(parts[0], 10);
    var width = parseInt(parts[1], 10);
    return {
        height: isNaN(height) ? undefined : height,
        width: isNaN(width) ? undefined : width
    };
}

/**
 * Opens a menu destination with the helper its data-menu-popup names. The helpers are looked up
 * on window when the entry is clicked, so a page that defines its own popupPage2, popupOscarRx
 * or newWindow after the menu still wins, as it did for the inline handlers.
 */
function openMainMenuEntry(entry, url) {
    var size = mainMenuSize(entry);
    var windowName = entry.getAttribute('data-menu-window');
    switch (entry.getAttribute('data-menu-popup')) {
        case 'page2':
            return windowName ? window.popupPage2(url, windowName) : window.popupPage2(url);
        case 'page':
            return window.popupPage(size.height, size.width, url);
        case 'rx':
            return window.popupOscarRx(size.height, size.width, url);
        case 'popup':
            return window.popup(size.height, size.width, url, windowName);
        case 'window':
            return window.newWindow(url, windowName);
        case 'inbox':
            return window.popupInboxManager(url, size.height);
        default:
            return null;
    }
}

/**
 * The Schedule tab while "view all" is on: the legacy day page defines review(key); the other
 * pages that include this menu never did, and the inline review('0') threw there. Without a
 * page-level review(), do what it meant: reload the current address with viewall set to the key.
 */
function reviewMainMenuSchedule(key) {
    if (typeof window.review === 'function') {
        window.review(key);
        return;
    }
    var address = new window.URL(window.location.href);
    address.searchParams.set('viewall', key);
    window.location.href = address.toString();
}

function toggleMainMenuItem(id) {
    if (typeof window.showHideItem === 'function') {
        window.showHideItem(id);
        return;
    }
    var item = document.getElementById(id);
    if (item) {
        item.style.display = item.style.display === 'none' ? '' : 'none';
    }
}

function openMainMenuHelpUrl(text) {
    if (!text || !text.trim()) {
        return;
    }
    try {
        var helpUrl = new window.URL(text, window.location.href);
        if (helpUrl.protocol === 'https:' || helpUrl.protocol === 'http:') {
            window.popupPage(600, 750, helpUrl.href);
        }
    } catch (invalidHelpUrl) { /* Invalid saved URLs cannot be opened. */ }
}

function showMainMenuHelp(visible) {
    var help = document.getElementById('helpHtml');
    if (!help) {
        return;
    }
    if (visible) {
        help.style.display = 'block';
        help.style.right = '0px';
    } else {
        help.style.right = '-280px';
        help.style.display = 'none';
    }
}

function runMainMenuAction(entry) {
    switch (entry.getAttribute('data-menu-action')) {
        case 'review':
            reviewMainMenuSchedule(entry.getAttribute('data-review-key') || '0');
            break;
        case 'toggle':
            toggleMainMenuItem(entry.getAttribute('data-menu-target'));
            break;
        case 'help-url':
            openMainMenuHelpUrl(entry.getAttribute('data-help-url'));
            break;
        case 'help-show':
            showMainMenuHelp(true);
            break;
        case 'help-hide':
            showMainMenuHelp(false);
            break;
        default:
            break;
    }
}

/**
 * The page this menu was drawn on, read once: every entry is resolved against it.
 */
var mainMenuPage = (function() {
    try {
        return new window.URL(window.location.href);
    } catch (unreadablePage) {
        return null;
    }
})();

/**
 * A menu entry's address as a path on this site, or null. mainMenu.jsp builds every
 * data-menu-url from the context path, so an address that leaves this origin or uses a scheme
 * other than http(s), such as javascript:, can only be a tampered entry: it is refused, never
 * followed or opened.
 *
 * The result always starts with exactly one '/'. A same-origin address can still have a path
 * that starts with '//' (for example '/.//other.example/'), and such a path, followed on its own,
 * is a protocol-relative address on another host.
 */
function mainMenuOwnPage(text) {
    if (!text || !mainMenuPage) {
        return null;
    }
    try {
        var address = new window.URL(text, mainMenuPage.href);
        if ((address.protocol === 'https:' || address.protocol === 'http:') && address.origin === mainMenuPage.origin) {
            return '/' + address.pathname.replace(/^\/+/, '') + address.search + address.hash;
        }
    } catch (unreadableEntry) { /* An entry whose address cannot be read is not opened. */ }
    return null;
}

function handleMainMenuClick(event) {
    var target = event.target;
    if (!target || typeof target.closest !== 'function') {
        return;
    }
    var entry = target.closest('[data-menu-url], [data-menu-action]');
    if (!entry || !this.contains(entry)) {
        return;
    }
    // Every entry used to end in "return false": the menu never follows its placeholder href.
    event.preventDefault();
    if (entry.hasAttribute('data-menu-action')) {
        runMainMenuAction(entry);
        return;
    }
    var url = mainMenuOwnPage(entry.getAttribute('data-menu-url'));
    if (!url) {
        return;
    }
    if (entry.hasAttribute('data-menu-section')) {
        openScheduleMenuSection(url, function(u) { openMainMenuEntry(entry, u); }, event);
    } else {
        openMainMenuEntry(entry, url);
    }
}

(function bindMainMenu() {
    var menu = document.querySelector('table[data-carlos-main-menu]');
    if (menu && !menu.hasAttribute('data-carlos-main-menu-bound')) {
        menu.setAttribute('data-carlos-main-menu-bound', 'true');
        menu.addEventListener('click', handleMainMenuClick);
    }
})();
