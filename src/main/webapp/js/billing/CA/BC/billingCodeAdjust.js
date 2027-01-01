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
 * Modifications by CARLOS Contributors, 2026: extracted from billingCodeAdjust.jsp and billingPrivateCodeAdjust.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function deletePrivateCode(code, deleteUrl) {
        if (!code || !deleteUrl) {
            return;
        }
        const form = document.createElement('form');
        form.method = 'post';
        form.action = deleteUrl;
        const input = document.createElement('input');
        input.type = 'hidden';
        input.name = 'code';
        input.value = code;
        form.appendChild(input);
        document.body.appendChild(form);
        // carlosSubmitForm attaches the CSRF token, which CSRFGuard cannot inject
        // into a runtime-built form in time (#4130).
        window.carlosSubmitForm(form);
    }

    carlosPage.on('click', {
        'billing.bc.fee.delete': function (link, event) {
            event.preventDefault();
            deletePrivateCode(link.dataset.codeId, link.dataset.deleteUrl);
        }
    });
}());
