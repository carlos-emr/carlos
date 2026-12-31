/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
/* global carlosPage, jQuery, inboxContextPath, filter, filterView, fetchInboxhubData, bootstrap */
'use strict';

// The sidebar follows the last submitted search, never the edits being typed in its form.
// Patient drill-down and list/preview switches do not change the set of sidebar categories.
globalThis.inboxhubPatients = (function () {
    let search;
    let page = 1;
    let dirty = true;
    let current = null;
    // The answer keeps these besides text and links, see carlosPage.clean.
    const KEPT = ['button', 'data-patient-page', 'data-patient', 'data-type', 'data-step',
        'data-bs-toggle', 'data-bs-target', 'data-bs-parent'];
    const element = id => document.getElementById(id);
    const categories = () => element('inboxPatientCategories');

    function selectFilter() {
        const selected = new URLSearchParams(filter);
        element('clearInboxhubPatient').hidden = !filter;
        for (const link of categories().querySelectorAll('a[data-patient]')) {
            const active = link.dataset.patient === selected.get('demographicFilter')
                && link.dataset.type === selected.get('typeFilter');
            link.classList.toggle('selected', active);
        }
    }

    function close() {
        const abandoned = current;
        current = null;
        if (abandoned) abandoned.abort();
        element('patientPageSpinner').hidden = true;
    }

    // Bootstrap keeps a registry of collapses outside the DOM. Finish any animation
    // before disposal so its callback cannot outlive the detached sidebar page.
    function disposeCollapses(parent) {
        for (const node of parent.querySelectorAll('.collapse, .collapsing')) {
            if (node.classList.contains('collapsing')) node.dispatchEvent(new Event('transitionend'));
            bootstrap.Collapse.getInstance(node)?.dispose();
        }
    }

    function open() {
        if (!dirty || current || search === undefined || element('inbox-sidebar').style.display === 'none') return;
        element('patientPageError').hidden = true;
        element('patientPageSpinner').hidden = false;
        const request = jQuery.ajax({
            url: inboxContextPath + '/web/inboxhub/Inboxhub?method=displayInboxPatients',
            method: 'POST',
            dataType: 'html',
            data: search + '&patientPage=' + page
        });
        current = request;
        request.done(html => {
            if (current !== request) return;
            const answer = document.createElement('template');
            answer.innerHTML = carlosPage.clean(html, KEPT);
            const next = answer.content.querySelector('#inboxPatientCategories');
            // An expired session or a privilege denial can also return HTTP 200.
            if (next?.dataset.patientPage !== String(page)) return;
            const previous = categories();
            const expanded = previous.querySelector('#collapseUnmatched.show');
            disposeCollapses(previous);
            previous.replaceWith(next);
            if (expanded && element('collapseUnmatched')) {
                bootstrap.Collapse.getOrCreateInstance(element('collapseUnmatched'), {toggle: false}).show();
            }
            selectFilter();
            dirty = false;
        }).always(() => {
            if (current !== request) return;
            current = null;
            element('patientPageSpinner').hidden = true;
            element('patientPageError').hidden = !dirty;
        });
    }

    function invalidate() {
        close();
        dirty = true;
        disposeCollapses(categories());
        categories().replaceChildren();
        delete categories().dataset.patientPage;
        open();
    }

    function sync(serialized) {
        const parameters = new URLSearchParams(serialized);
        parameters.delete('query.viewMode');
        const updated = parameters.toString();
        if (search === undefined) {
            search = updated;
            // The form already rendered the unmatched counts.
            dirty = parameters.get('query.unmatched') !== 'true';
            element('inboxhubPatientSidebar').addEventListener('click', onClick);
            element('inboxSearchForm').addEventListener('submit', event => {
                if (!event.defaultPrevented) close();
            });
            window.addEventListener('pagehide', close);
        } else if (search !== updated) {
            search = updated;
            page = 1;
            invalidate();
        }
        selectFilter();
        open();
    }

    function onClick(event) {
        const link = event.target.closest('a[data-patient]');
        if (link) {
            event.preventDefault();
            if (/^\d+$/.test(link.dataset.patient) && ['all', 'lab', 'doc', 'hrm'].includes(link.dataset.type)) {
                filterView(link.dataset.patient, link.dataset.type, link);
            }
        } else if (event.target.id === 'clearInboxhubPatient') {
            filter = '';
            fetchInboxhubData();
        } else if (event.target.id === 'retryPatientPage') {
            open();
        } else if (event.target.dataset.step && !current) {
            page = Math.max(1, Number(categories().dataset.patientPage) + Number(event.target.dataset.step));
            dirty = true;
            open();
        }
    }

    return {sync, open, close, invalidate};
}());
