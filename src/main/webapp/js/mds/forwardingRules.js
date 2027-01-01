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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Derived from WEB-INF/jsp/oscarMDS/ForwardingRules.jsp.
 */
(function () {
    'use strict';

    function rulesForm(control) {
        return control.form || document.forms.RULES;
    }

    carlosPage.on('click', {
        'mds.forwardingRules.remove': (button, event) => {
            const form = rulesForm(button);
            const providerName = button.dataset.providerName || '';
            const confirmPrefix = form.dataset.confirmRemovePrefix || 'Are you sure you would like to stop forwarding labs to ';
            if (window.confirm(confirmPrefix + providerName)) {
                form.action = form.dataset.removeUrl;
                form.elements.remProviderNum.value = button.dataset.providerNo || '';
            } else {
                event.preventDefault();
            }
        },
        'mds.forwardingRules.clear': (button, event) => {
            const form = rulesForm(button);
            if (window.confirm(form.dataset.confirmClear || 'Are you sure you would like to clear the forwarding rules?')) {
                form.action = form.dataset.clearUrl;
            } else {
                event.preventDefault();
            }
        },
        'mds.forwardingRules.update': (button, event) => {
            const form = rulesForm(button);
            form.action = form.dataset.updateUrl;
            const autoFileLabs = form.dataset.autoFileLabs === 'true';
            const hasForwarded = form.dataset.hasForwardedProviders === 'true';
            const statusRadios = form.elements.status;
            const filedChecked = Boolean(statusRadios && statusRadios[1] && statusRadios[1].checked);
            const noRecipientSelected = !form.elements.providerNums || form.elements.providerNums.value === '';
            if (!autoFileLabs && noRecipientSelected && filedChecked && !hasForwarded) {
                window.alert(form.dataset.mustSelectForwardingProvider
                    || 'You must select a physician to forward your incoming labs to if you wish to automatically file them');
                event.preventDefault();
                return;
            }
            if (!window.confirm(form.dataset.confirmUpdate || 'Are you sure you would like to update the forwarding rules?')) {
                event.preventDefault();
            }
        }
    });
}());
