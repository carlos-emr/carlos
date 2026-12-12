/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(() => {
    'use strict';

    const shortcuts = document.getElementById('recordShortcuts');
    shortcuts.hidden = false;
    shortcuts.addEventListener('click', () => {
        shortcuts.setAttribute('aria-expanded', String(shortcuts.getAttribute('aria-expanded') !== 'true'));
    });

    const search = document.getElementById('masterRecordSearch');
    const searchRow = document.getElementById('searchTable');
    search.addEventListener('click', () => {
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
