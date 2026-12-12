/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(() => {
    'use strict';

    // The add form uses Bootstrap columns. Edit still has label/control cell pairs.
    // Use the label actually rendered by the clinic, including configured custom fields.
    const form = document.getElementById('updatedelete') || document.getElementById('adddemographic');
    if (!form) return;

    let sequence = 0;
    function identify(element) {
        if (!element.id) {
            let id;
            do {
                id = 'record-field-' + (++sequence);
            } while (document.getElementById(id));
            element.id = id;
        }
        return element.id;
    }

    function fieldLabel(control) {
        const cell = control.closest('td, [class*="col-"]');
        const previous = cell?.previousElementSibling;
        if (!previous || previous.querySelector('input:not([type="hidden"]), select, textarea')) return null;
        return previous.querySelector('label, b, strong') || previous;
    }

    function qualifier(control) {
        switch (control.name) {
            case 'country':
            case 'residentialCountry': return 'country';
            case 'ver': return 'ver';
            case 'hPhoneExt':
            case 'wPhoneExt': return 'ext';
            case 'paper_chart_archived_date': return 'archive';
        }
        if (control.name.endsWith('_year')) return 'year';
        if (control.name.endsWith('_month')) return 'month';
        if (control.name.endsWith('_day') || (control.name.endsWith('_date') && control.maxLength === 2)) return 'day';
        return null;
    }

    function labelField(control) {
        if (['hidden', 'button', 'submit', 'reset', 'image'].includes(control.type)) return;
        if (control.hasAttribute('aria-labelledby') || control.hasAttribute('aria-label')) return;
        const extra = qualifier(control);
        if (control.labels?.length && !extra) return;
        const label = fieldLabel(control);
        if (!label?.textContent.trim()) return;

        if (extra) {
            control.setAttribute('aria-labelledby', identify(label) + ' record-' + extra);
        } else if (label.tagName === 'LABEL' && !label.htmlFor) {
            label.htmlFor = identify(control);
        } else {
            control.setAttribute('aria-labelledby', identify(label));
        }
    }

    for (const control of form.querySelectorAll('input, select, textarea')) {
        labelField(control);
    }

    // Calendar._doSetup owns Enter, Space and focus management for these triggers.
    // Supply only the localized, field-specific name.
    for (const image of form.querySelectorAll('img[id$="_cal"]')) {
        const field = image.parentElement.querySelector('input:not([type="hidden"])');
        const label = field && fieldLabel(field);
        image.setAttribute('aria-labelledby', label ? 'record-calendar ' + identify(label) : 'record-calendar');
    }
})();
