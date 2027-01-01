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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/receptionistfindprovider.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = {};

    function selectProvider(p) {
        var csrfToken = document.getElementById('providerSelectionCsrfToken');
        if (!csrfToken || !csrfToken.value) {
            // Fail closed and tell the user: a silent no-op here looks like a dead link.
            console.error('Provider selection stopped because the CSRF token is unavailable.');
            alert(config.missingSecurityTokenMessage || '');
            return false;
        }

        var newGroupNo = p;
        var form = document.createElement('form');
        form.method = 'post';
        form.action = (config.contextPath || '') + '/provider/ViewProviderUpdatePreference';
        var fields = {
            provider_no: config.providerNo || '',
            start_hour: String(config.startHour),
            end_hour: String(config.endHour),
            every_min: String(config.everyMin),
            color_template: 'deepblue',
            default_servicetype: config.defaultServiceType || '',
            mygroup_no: newGroupNo
        };
        fields[csrfToken.name] = csrfToken.value;
        for (var key in fields) {
            if (!Object.hasOwn(fields, key)) {
                continue;
            }
            var input = document.createElement('input');
            input.type = 'hidden';
            input.name = key;
            input.value = fields[key];
            form.appendChild(input);
        }
        document.body.appendChild(form);
        form.submit();
        return false;
    }

    function selectProviderCaisi(p, pn) {
        opener.document.ticklerForm.elements['tickler.taskAssignedToName'].value = pn;
        opener.document.ticklerForm.elements['tickler.taskAssignedTo'].value = p;
        self.close();
    }

    function selectProviderCustom(p, pn) {
        if (!config.form || !config.elementName || !config.elementId) {
            alert(config.missingFormConfigMessage || '');
            return;
        }
        opener.document[config.form].elements[config.elementName].value = pn;
        opener.document[config.form].elements[config.elementId].value = p;
        self.close();
    }

    carlosPage.start('provider.findProvider', (root) => {
        config = JSON.parse(root.dataset.config || '{}');
        window.focus();

        if (config.autoSelect && config.autoSelect.id !== undefined && config.autoSelect.id !== null) {
            // Defer runs after parsing so appended logout listeners are loaded before submit or close.
            const id = String(config.autoSelect.id);
            if (config.caisi) {
                var nodes = document.getElementsByName(id + '_name');
                var name = nodes.length === 1 ? nodes[0].value : '';
                selectProviderCaisi(id, name);
            } else if (config.custom) {
                selectProviderCustom(id, config.autoSelect.displayName || '');
            } else {
                selectProvider(id);
            }
        }
    });

    carlosPage.on('click', {
        'provider.selectFound': (link, event) => {
            event.preventDefault();
            const id = link.dataset.providerId || '';
            const name = link.dataset.providerName || '';
            if (config.caisi) {
                selectProviderCaisi(id, name);
            } else if (config.custom) {
                selectProviderCustom(id, name);
            } else {
                selectProvider(id);
            }
        }
    });
}());
