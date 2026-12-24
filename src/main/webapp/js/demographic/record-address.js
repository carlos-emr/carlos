// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
(() => {
    'use strict';
    const form = document.getElementById('adddemographic') || document.getElementById('updatedelete');
    const template = document.getElementById('record-address-picker');
    if (!form || !template) return;
    const endpoint = document.currentScript.dataset.endpoint;
    const messages = Object.fromEntries(Array.from(document.querySelectorAll('#record-address-messages [data-key]'),
        node => [node.dataset.key, node.textContent]));
    const regions = new Set('AB BC MB NB NL NS NT NU ON PE QC SK YT'.split(' '));

    function attach(residential) {
        const field = name => form.elements.namedItem(residential ? 'residential' + name : name.toLowerCase());
        const [address, city, province, postal, country] = ['Address', 'City', 'Province', 'Postal', 'Country'].map(field);
        const fields = [address, city, province, postal];
        if (fields.some(input => !input || input.matches(':disabled') || input.readOnly)) return;

        // Unnamed controls never enter a demographic submission. Separate searches cannot change each other's fields.
        const [toggle, panel] = template.content.cloneNode(true).children;
        const heading = panel.querySelector('h2');
        const [query, unit] = panel.querySelectorAll('input');
        const [submit, close] = panel.querySelectorAll('button');
        const status = panel.querySelector('[role="status"]');
        const results = panel.querySelector('ul');
        const label = residential ? messages.residential : messages.mailing;
        panel.id = 'record-lookup-' + address.name;
        heading.id = panel.id + '-title';
        heading.textContent += ' · ' + label;
        panel.setAttribute('aria-labelledby', heading.id);
        toggle.setAttribute('aria-controls', panel.id);
        toggle.setAttribute('aria-label', toggle.textContent.trim() + ' · ' + heading.textContent);
        toggle.title = heading.textContent;
        const notice = document.createElement('span');
        notice.className = 'visually-hidden';
        notice.setAttribute('role', 'status');
        const line = document.createElement('div');
        line.className = 'record-address-line';
        address.before(line);
        line.append(address, toggle, notice);
        document.body.append(panel);
        let pending;
        const region = () => province.value.replace(/^CA-/, '');
        const eligible = () => (!country || country.value === 'CA') &&
            (!province.value || province.value === 'OT' || regions.has(region())) &&
            fields.every(input => !input.matches(':disabled') && !input.readOnly);

        function clear() {
            const previous = pending;
            pending = null;
            previous?.abort();
            status.textContent = '';
            results.replaceChildren();
        }

        function choose(row) {
            const selected = Array.from(province.options).find(option =>
                !option.disabled && (option.value === row.province || option.value === 'CA-' + row.province));
            const street = (unit.value.trim() ? unit.value.trim() + '-' : '') + row.address;
            const values = [street, row.city, selected?.value, row.postal];
            if (!eligible() || !selected || fields.some((input, i) => input.maxLength >= 0 && values[i].length > input.maxLength)) {
                status.textContent = messages.failed;
                return;
            }
            // Stage the complete selection before notifying the existing province and postal handlers.
            fields.forEach((input, i) => { input.value = values[i]; });
            fields.forEach(input => {
                input.dispatchEvent(new Event('input', { bubbles: true }));
                input.dispatchEvent(new Event('change', { bubbles: true }));
            });
            panel.close();
            address.focus();
            notice.textContent = messages.applied;
        }

        function render(rows) {
            if (!Array.isArray(rows) || rows.length > 12 || rows.some(row =>
                !regions.has(row?.province) || !/^[A-Z][0-9][A-Z] [0-9][A-Z][0-9]$/.test(row.postal)
                || ![row.address, row.city, row.postal].every(v => typeof v === 'string' && v.trim()))) {
                status.textContent = messages.failed;
                return;
            }
            status.textContent = rows.length ? rows.length + ' · ' + messages.choose : messages.empty;
            for (const row of rows) {
                const item = document.createElement('li');
                const button = document.createElement('button');
                button.type = 'button';
                button.textContent = [row.address, row.city, row.province, row.postal].join(', ');
                button.addEventListener('click', () => choose(row));
                item.append(button);
                results.append(item);
            }
        }

        function search() {
            clear();
            if (!eligible() || !query.value.trim()) {
                status.textContent = messages.invalid;
                return;
            }
            status.textContent = messages.searching;
            const request = jQuery.ajax({
                method: 'POST', url: endpoint, dataType: 'json', timeout: 10000,
                data: {term: query.value.trim(), region: region()}
            });
            pending = request;
            request.done(rows => {
                if (pending === request) render(rows);
            }).fail(xhr => {
                if (pending === request) status.textContent = xhr.status === 400 ? messages.invalid : messages.failed;
            }).always(() => {
                if (pending === request) pending = null;
            });
        }

        close.addEventListener('click', () => panel.close());
        panel.addEventListener('close', () => {
            if (panel.open) return; // A queued close can follow a rapid reopen.
            clear();
            query.value = '';
            unit.value = '';
        });
        toggle.addEventListener('click', () => {
            clear();
            notice.textContent = '';
            const match = address.value.trim().match(/^([A-Za-z0-9]+)-(?=\d)/);
            unit.value = match?.[1] || '';
            query.value = postal.value.trim() || address.value.trim().slice(match?.[0].length || 0);
            if (!eligible()) status.textContent = messages.invalid;
            panel.showModal();
            query.focus();
            query.select();
        });
        panel.addEventListener('keydown', event => {
            // A populated search input otherwise consumes the first Escape to clear its text.
            if (event.key === 'Escape' && !event.isComposing) {
                event.preventDefault();
                panel.close();
            } else if (event.key === 'Enter' && !event.isComposing && (event.target === query || event.target === unit)) {
                event.preventDefault();
                search();
            }
        });
        submit.addEventListener('click', search);
        query.addEventListener('input', clear);
        for (const input of [...fields, country]) {
            input?.addEventListener('input', clear);
            input?.addEventListener('change', () => {
                clear();
                if (!eligible() && panel.open) panel.close();
            });
        }
    }
    attach(false);
    attach(true);
})();
