/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from billing/CA/BC/billingSVCTrayAssoc.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function openPopup(height, width, url, windowName) {
        const props = 'height=' + height + ',width=' + width
            + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
        const popup = window.open(url, windowName, props);
        if (popup) {
            if (popup.opener === null) {
                popup.opener = window.self;
            }
            popup.focus();
        }
    }

    function setAssociation(primary, secondary) {
        const frm = document.forms.supServiceCodeAssocActionForm;
        if (!frm) {
            return;
        }
        frm.primaryCode.value = primary || '';
        frm.secondaryCode.value = secondary || '';
    }

    carlosPage.on('click', {
        'billing.bc.trayAssoc.search': function (link, event) {
            event.preventDefault();
            const form = link.dataset.form || 'supServiceCodeAssocActionForm';
            const field = link.dataset.field || '';
            const baseUrl = link.dataset.searchUrl || '';
            const frm = document.forms[form];
            const str = frm && frm.elements[field] ? frm.elements[field].value : '';
            const url = baseUrl
                + '?form=' + encodeURIComponent(form)
                + '&field=' + encodeURIComponent(field)
                + '&searchStr=' + encodeURIComponent(str);
            openPopup(400, 575, url, field);
        },
        'billing.bc.trayAssoc.edit': function (link, event) {
            event.preventDefault();
            setAssociation(link.dataset.primary, link.dataset.secondary);
        },
        'billing.bc.trayAssoc.clear': function () {
            setAssociation('', '');
        },
        'billing.bc.trayAssoc.delete': function (link, event) {
            event.preventDefault();
            const frm = document.forms.supServiceCodeAssocActionForm;
            if (!frm || !link.dataset.deleteAction) {
                return;
            }
            if (window.confirm('Do you really want to delete this entry?')) {
                frm.action = link.dataset.deleteAction;
                frm.id.value = link.dataset.id || '';
                frm.submit();
            }
        }
    });
}());
