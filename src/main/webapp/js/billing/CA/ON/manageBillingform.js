/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
 *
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/ON/manageBillingform.jsp,
 * manageBillingform_add.jspf, and manageBillingform_billtype.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let config = null;
    let activeSelection = null;

    function showManageType(show) {
        const el = document.getElementById('manage_type');
        if (!el) {
            return;
        }
        el.style.display = show ? 'block' : 'none';
    }

    function refresh() {
        const url = window.self.location.href;
        const viewIndex = url.lastIndexOf('view=1');
        if (viewIndex > 0) {
            window.self.location.href = url.substring(0, viewIndex) + 'view=0' + url.substring(viewIndex + 6);
        } else {
            window.history.go(0);
        }
    }

    function validateServiceType() {
        const form = document.forms.servicetypeform;
        if (!form || !config) {
            return false;
        }
        if (form.typeid.value === 'MFP') {
            window.alert(config.msgIdExists || '');
            return false;
        }
        if (form.typeid.value === '') {
            window.alert(config.msgRequiredField || '');
            return false;
        }
        return true;
    }

    function valid(form) {
        if (form && validateServiceType()) {
            form.action = config.addUrl;
            window.carlosSubmitForm(form);
        }
    }

    function manageType(stype, stypeName) {
        const panel = document.getElementById('manage_type');
        if (!panel || !config) {
            return;
        }
        const selection = {};
        activeSelection = selection;
        // The previous fragment's buttons still target its form until the fragment is removed.
        panel.textContent = '';
        panel.setAttribute('aria-busy', 'true');
        showManageType(true);
        const params = new URLSearchParams({ type_id: stype, type_name: stypeName });
        carlosPage.load(panel, config.billtypeUrl + '?' + params.toString())
            .catch(function () {
                if (activeSelection === selection) {
                    panel.textContent = config.msgLoadBillTypeFailed || '';
                }
            })
            .finally(function () {
                if (activeSelection === selection) {
                    panel.removeAttribute('aria-busy');
                }
            });
    }

    function postToPopup(action, params, winName, w, h) {
        // Open the popup inside the click handler (popup blockers), then
        // post into it. carlosPostForm attaches the CSRF token, which
        // CSRFGuard cannot inject into a runtime-built form in time (#4130).
        const popup = window.open('', winName, 'width=' + w + ',height=' + h);
        window.carlosPostForm(action, params, { target: winName, popup: popup });
    }

    function onUnbilled(servicetype) {
        if (!config) {
            return;
        }
        if (window.confirm(config.msgDeleteConfirm || '')) {
            postToPopup(config.deleteUrl, { servicetype: servicetype }, 'deletePopup', 700, 720);
        }
    }

    function manageBillType(id, oldType, newType) {
        if (!config) {
            return;
        }
        postToPopup(config.saveBilltypeUrl, {
            servicetype: id,
            billtype_old: oldType,
            billtype: newType
        }, 'billtypePopup', 700, 720);
    }

    window.refresh = refresh;

    carlosPage.start('billing.manageForm', function (root) {
        config = root.dataset;
        showManageType(false);
    });

    carlosPage.on('click', {
        'billing.manageForm.add': function (button) {
            valid(button.form);
        },
        'billing.manageForm.openType': function (link, event) {
            event.preventDefault();
            manageType(link.dataset.typeId || '', link.dataset.typeName || '');
        },
        'billing.manageForm.changeBillType': function () {
            const panel = document.getElementById('manage_type');
            if (!panel) {
                return;
            }
            const serviceType = panel.querySelector('[name="bill_servicetype"]');
            const oldType = panel.querySelector('[name="billtype_old"]');
            const newType = panel.querySelector('[name="billtype_new"]');
            if (!serviceType || !oldType || !newType) {
                return;
            }
            manageBillType(serviceType.value, oldType.value, newType.value);
        },
        'billing.manageForm.deleteForm': function (button) {
            onUnbilled(button.dataset.typeId || '');
        },
        'billing.manageForm.hideManageType': function () {
            showManageType(false);
        }
    });

    carlosPage.on('submit', {
        'billing.manageForm.submitAdd': function (_form, event) {
            if (!validateServiceType()) {
                event.preventDefault();
            }
        }
    });
}());
