/**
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
 * Modifications by CARLOS Contributors, 2026: extracted from billingCorrection.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function openPopup(name, url, width, height) {
        const args = 'width=' + width + ',height=' + height
            + ',resizable=yes,scrollbars=yes,status=0,top=60,left=30';
        const remote = window.open(url, name, args);
        if (remote !== null) {
            if (remote.opener === null) {
                remote.opener = window.self;
            }
            remote.focus();
        }
        return remote;
    }

    function validateNum(el) {
        const val = el.value;
        const tval = String(val);
        if (isNaN(val)) {
            window.alert('Item value must be numeric.');
            el.select();
            el.focus();
            return false;
        }
        if (Number(val) >= 99999.99) {
            window.alert('Item value must be below $100000');
            el.select();
            el.focus();
            return false;
        }
        const decLen = tval.indexOf('.');
        if (decLen !== -1 && (tval.length - decLen) > 3) {
            window.alert('Item value has a maximum of 2 decimal places');
            el.select();
            el.focus();
            return false;
        }
        return true;
    }

    carlosPage.on('click', {
        'billing.bc.correction.dxSearch': function (link, event) {
            event.preventDefault();
            const form = document.serviceform;
            if (!form || !link.dataset.searchUrl) {
                return;
            }
            const nameParam = encodeURIComponent(form.xml_diagnostic_detail.value || '');
            const searchParam = encodeURIComponent(form.xml_dig_search1.value || '');
            openPopup('att', link.dataset.searchUrl + '?name=' + nameParam + '&search=' + searchParam, 600, 600);
        }
    });

    carlosPage.on('change', {
        'billing.bc.correction.validateNum': function (input) {
            validateNum(input);
        }
    });
}());
