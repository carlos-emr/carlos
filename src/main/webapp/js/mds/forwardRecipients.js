/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
/**
 * The choice of the providers to whom a lab or document is forwarded (oscarMDS/forwardRecipients.jsp): the Forward List and
 * the favourites, as a window of a lab page or in the Forward dialog of the Inbox.
 *
 * The lab pages (SegmentDisplay.jsp, lab/CA/BC/labDisplay.jsp, lab/CA/ON/CMLDisplay.jsp) and the lab list of a patient
 * (lab/DemographicLab.jsp) keep their selection in a form with the name reassignForm: one hidden flaggedLabs, or the
 * flaggedLabs boxes of the list. A box has the type of its lab in data-lab-type, otherwise the field labType has it. The
 * Forward button of the window posts to the action of that form what the dialog of the Inbox posts as well:
 *
 *   flaggedLabs        {"files": ["<id>:<TYPE>", ...]}
 *   selectedProviders  {"providers": [...]}
 *   selectedFavorites  {"favorites": [...]}   all that are shown, so a change of the list is kept
 */
(function () {
    'use strict';

    /** The lab page builds its address to come back to from these (ReportReassignController). */
    const FILTERS = ['providerNo', 'searchProviderNo', 'status', 'lname', 'fname', 'hnum'];

    const byId = (id) => document.getElementById(id);
    const valuesOf = (list) => [...list.options].map((option) => option.value);

    function add(list, text, providerNo) {
        const option = document.createElement('option');
        option.text = text;
        option.value = providerNo;
        option.id = providerNo;
        list.add(option);
    }

    carlosPage.start('mds.recipients', (form) => {
        window.initProviderAutocomplete('#autocompleteprov', form.dataset.contextPath, (providerNo, firstName, lastName) => {
            byId('autocompleteprov').value = '';
            add(byId('fwdProviders'), lastName + ', ' + firstName, providerNo);
        });
    });

    carlosPage.on('dblclick', {'mds.recipients.remove': (list) => list.remove(list.selectedIndex)});

    carlosPage.on('click', {
        'mds.recipients.copy': (button) => {
            const to = byId(button.dataset.to);
            for (const option of [...byId(button.dataset.from).options].filter((one) => one.selected)) {
                if (to.options.namedItem(option.id)) continue;
                option.selected = false;
                add(to, option.text, option.value);
            }
        },
        'mds.recipients.forward': forward
    });

    function forward(button) {
        // A form without an action has nowhere to post the selection.
        const source = carlosPage.opener()?.document.forms.reassignForm;
        if (!source?.getAttribute('action')) {
            alert(button.dataset.openerGone);
            return;
        }
        const files = selectedLabs(source);
        if (files.length === 0) {
            alert(button.dataset.selectOneLab);
            return;
        }
        const providers = valuesOf(byId('fwdProviders'));
        if (providers.length === 0) {
            byId('fwdProviders').classList.add('input-error');
            alert(button.dataset.chooseProvider);
            byId('autocompleteprov').focus();
            return;
        }
        const fields = {
            flaggedLabs: JSON.stringify({files}),
            selectedProviders: JSON.stringify({providers}),
            selectedFavorites: JSON.stringify({favorites: valuesOf(byId('favorites'))})
        };
        for (const name of FILTERS) {
            const value = source.elements[name]?.value;
            if (typeof value === 'string' && value !== '') fields[name] = value;
        }
        post(source, fields);
        window.close();
    }

    function selectedLabs(source) {
        const type = source.elements.labType?.value ?? '';
        return [...source.elements]
            .filter((field) => field.name === 'flaggedLabs' && field.value !== '' && (field.type !== 'checkbox' || field.checked))
            .map((field) => field.value + ':' + (field.dataset.labType || type));
    }

    /** The form belongs to the lab page. So CSRFGuard adds the token of that page, and the answer is shown there. */
    function post(source, fields) {
        const page = source.ownerDocument;
        const form = page.createElement('form');
        form.setAttribute('method', 'post');
        form.setAttribute('action', source.getAttribute('action'));
        form.style.display = 'none';
        for (const [name, value] of Object.entries(fields)) {
            const field = page.createElement('input');
            field.type = 'hidden';
            field.name = name;
            field.value = value;
            form.append(field);
        }
        page.body.append(form);
        form.submit();
    }
}());
