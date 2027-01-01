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
 * Modifications by CARLOS Contributors, 2026: derived from admin/labforwardingrules.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function rulesForm(element) {
        return element.form || document.getElementById('ForwardRulesForm');
    }

    carlosPage.start('admin.labForwardingRules', () => {
        document.title = 'Administration Panel | Lab Forwarding Rules';
        if (typeof registerFormSubmit === 'function') {
            registerFormSubmit('ForwardRulesForm', 'dynamic-content');
        }
    });

    carlosPage.on('click', {
        'admin.removeForwardingProvider': (button, event) => {
            const form = rulesForm(button);
            const answer = confirm((form.dataset.confirmRemovePrefix || '') + (button.dataset.providerName || ''));
            if (answer) {
                form.action = form.dataset.removeUrl;
                form.elements.remProviderNum.value = button.dataset.providerNo || '';
            } else {
                event.preventDefault();
            }
        },
        'admin.clearForwardingRules': (button, event) => {
            const form = rulesForm(button);
            if (confirm(form.dataset.confirmClear || '')) {
                form.action = form.dataset.clearUrl;
            } else {
                event.preventDefault();
            }
        },
        'admin.updateForwardingRules': (button, event) => {
            const form = rulesForm(button);
            // The panel stays after a refused request, with the address of the button that sent it.
            form.action = form.dataset.updateUrl;
            if (form.dataset.providerNo === '0') {
                alert(form.dataset.mustSelectProvider || '');
                event.preventDefault();
                return;
            }
            if (form.dataset.autoFileLabs === 'true') {
                if (!confirm(form.dataset.confirmUpdate || '')) {
                    event.preventDefault();
                }
                return;
            }
            const statusRadios = form.elements.status;
            const filedChecked = Boolean(statusRadios && statusRadios[1] && statusRadios[1].checked);
            const noRecipientSelected = !form.elements.providerNums || form.elements.providerNums.value === '';
            if (noRecipientSelected && filedChecked && form.dataset.hasForwardedProviders !== 'true') {
                alert(form.dataset.mustSelectForwardingProvider || '');
                event.preventDefault();
                return;
            }
            if (!confirm(form.dataset.confirmUpdate || '')) {
                event.preventDefault();
            }
        }
    });

    carlosPage.on('change', {
        'admin.selectForwardingProvider': (select, event) => {
            event.preventDefault();
            const form = rulesForm(select);
            const url = form.dataset.loadUrl + '?providerNo=' + encodeURIComponent(select.value);
            const panel = $('#dynamic-content');
            if (panel.length === 0) {
                // Opened as a stand-alone popup (admin.jsp): there is no administration panel to
                // inject into, so navigate the window itself.
                window.location.href = url;
                return;
            }
            // Only the latest provider's response may fill the panel: switching providers quickly
            // could otherwise let a slower, earlier response show another provider's rules. The
            // counter lives on window so it survives panel reloads.
            const request = window.labForwardingRulesRequest = (window.labForwardingRulesRequest || 0) + 1;
            $.ajax({url: url, dataType: 'html'})
                .done((html) => {
                    if (request === window.labForwardingRulesRequest) {
                        carlosPage.insert(panel[0], html);
                    }
                })
                .fail((xhr) => {
                    if (request === window.labForwardingRulesRequest) {
                        panel.text('Sorry but there was an error: ' + xhr.status + ' ' + xhr.statusText);
                    }
                });
        }
    });
}());
