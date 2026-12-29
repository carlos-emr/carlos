/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
(() => {
    'use strict';

    const shortcuts = document.getElementById('recordShortcuts');
    shortcuts.hidden = false;
    shortcuts.addEventListener('click', () => {
        shortcuts.setAttribute('aria-expanded', String(shortcuts.getAttribute('aria-expanded') !== 'true'));
    });

    // A user without the right to search patients has neither the button nor the search.
    const search = document.getElementById('masterRecordSearch');
    const searchRow = document.getElementById('searchTable');
    search?.addEventListener('click', () => {
        const expanded = searchRow.classList.toggle('show-search');
        search.setAttribute('aria-expanded', String(expanded));
        if (expanded) {
            searchRow.querySelector('[name=keyword]')?.focus();
        }
    });

    // The legacy form also opens through the swipe and validation flows.
    for (const id of ['editBtn', 'closeBtn']) {
        document.getElementById(id)?.addEventListener('click', () => {
            window.showHideDetail();
            document.getElementById(id === 'editBtn' ? 'closeBtn' : 'editBtn').focus();
        });
    }

    // Retain the hover preview and expose the same rows in a keyboard-accessible
    // dialog. Render data as text, including values containing markup.
    const history = document.getElementById('recordHistory');
    const historyItems = document.getElementById('historyItems');
    let records;
    function showHistory() {
        historyItems.replaceChildren();
        if (!records) {
            const message = records === null ? 'historyUnavailable' : 'historyLoading';
            historyItems.textContent = document.getElementById(message).textContent;
            return;
        }
        const items = document.createElement('ul');
        for (const entry of records) {
            if (entry?.type !== history.dataset.type) continue;
            const item = document.createElement('li');
            item.textContent = [entry.dateSeen, entry.name].join(' — ');
            items.append(item);
        }
        if (items.children.length) historyItems.append(items);
        else historyItems.textContent = document.getElementById('historyEmpty').textContent;
    }
    document.addEventListener('record-history', event => {
        records = event.detail;
        if (history.open) showHistory();
    });
    history.querySelector('button').addEventListener('click', () => history.close());
    // The existing hover preview uses the same records as the keyboard/touch dialog.
    const previews = {
        address: () => window.addressHistory,
        phone: () => window.homePhoneHistory,
        phone2: () => window.workPhoneHistory,
        cell: () => window.cellPhoneHistory,
    };
    for (const link of document.querySelectorAll('[data-history]')) {
        link.addEventListener('mouseenter', () => {
            const preview = previews[link.dataset.history]();
            if (preview) window.nhpup.popup(preview);
        });
        link.setAttribute('aria-label', link.title);
        link.addEventListener('click', () => {
            history.dataset.type = link.dataset.history;
            document.getElementById('historyHeading').textContent = link.title;
            showHistory();
            history.showModal();
        });
    }

    // Collapse only plain empty values. A history link, control, or additional text
    // outside the value must remain available even when the current value is empty.
    const view = document.getElementById('viewDemographics2');
    for (const item of view.querySelectorAll('.demographicSection li')) {
        const label = item.querySelector(':scope > .label');
        if (item.querySelector('a, button, input, select, textarea, .popup, img')) continue;
        if (!label) {
            const customValue = item.closest('#special') && item.querySelector(':scope > strong');
            if (customValue && !customValue.textContent.trim()) item.classList.add('empty-field');
            continue;
        }
        const hasValue = Array.from(item.childNodes).some(node => node !== label && node.textContent.trim());
        if (!hasValue) item.classList.add('empty-field');
    }
    const toggle = document.getElementById('toggleEmptyFields');
    toggle.hidden = false;
    toggle.addEventListener('click', () => {
        const hide = view.classList.toggle('hide-empties');
        toggle.setAttribute('aria-expanded', String(!hide));
        toggle.querySelector('span').textContent = hide ? toggle.dataset.showText : toggle.dataset.hideText;
    });
})();
