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
 * Derived from WEB-INF/jsp/oscarMDS/SelectProviderAltView.jsp.
 */
(function () {
    'use strict';

    carlosPage.on('submit', {
        'mds.selectProviderAlt.forward': (form, event) => {
            event.preventDefault();
            const providerIds = Array.from(form.elements.selectedProviders.selectedOptions, (option) => option.value);
            if (providerIds.length === 0) {
                window.alert(form.dataset.msgChooseProvider || '');
                return;
            }
            const labId = form.dataset.docId || '';
            const opener = carlosPage.opener();
            const source = opener && opener.document.forms['reassignForm_' + labId];
            if (!source) {
                window.alert(form.dataset.msgOpenerGone || '');
                return;
            }
            const expected = labId + ':HL7';
            const data = new URLSearchParams(new FormData(source));
            data.set('flaggedLabs', JSON.stringify({files: [expected]}));
            data.set('selectedProviders', JSON.stringify({providers: providerIds}));
            data.set('ajax', 'yes');
            const submit = form.querySelector('[type="submit"]');
            if (submit && submit.disabled) {
                return;
            }
            if (submit) {
                submit.disabled = true;
            }
            const failed = () => {
                if (submit) {
                    submit.disabled = false;
                }
                window.alert(form.dataset.msgFailed || '');
            };
            carlosPage.send(form.dataset.reassignUrl, data)
                .then((response) => response.json())
                .then((receipt) => {
                    if (!receipt || receipt.success !== true || !Array.isArray(receipt.files)
                            || !receipt.files.includes(expected)) {
                        failed();
                        return;
                    }
                    window.close();
                })
                .catch(failed);
        }
    });
}());
