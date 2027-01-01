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
 * Modifications by CARLOS Contributors, 2026: derived from billingCodeConfirm.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    const SERVICE_FIELD_PATTERN = /^document\.forms\[([01])\]\.elements\['(service[Cc]ode[0-9]+)'\]\.value$/;
    const LEGACY_PATH_PATTERN = /^[a-zA-Z_][a-zA-Z0-9_.]*$/;
    const FORBIDDEN_SEGMENTS = new Set(['__proto__', 'constructor', 'prototype']);

    function assignByPath(opener, path, value) {
        const serviceFieldMatch = SERVICE_FIELD_PATTERN.exec(path);
        if (serviceFieldMatch) {
            const formIndex = Number(serviceFieldMatch[1]);
            const fieldName = serviceFieldMatch[2];
            const form = opener.document && opener.document.forms && opener.document.forms[formIndex];
            const field = form && form.elements && form.elements[fieldName];
            if (field) {
                field.value = value;
            }
            return;
        }
        if (!LEGACY_PATH_PATTERN.test(path)) {
            return;
        }
        const segments = path.split('.');
        if (segments.some((segment) => !segment || FORBIDDEN_SEGMENTS.has(segment))) {
            return;
        }
        let target = opener;
        for (let i = 0; i < segments.length - 1; i++) {
            if (target == null) {
                return;
            }
            target = target[segments[i]];
        }
        if (target != null) {
            target[segments[segments.length - 1]] = value;
        }
    }

    function codeAttach(file0, file1, file2, targetPath) {
        const opener = carlosPage.opener();
        if (opener) {
            if (targetPath) {
                assignByPath(opener, targetPath, file0);
            } else if (opener.document && opener.document.serviceform) {
                opener.document.serviceform.xml_other1.value = file0;
                opener.document.serviceform.xml_other2.value = file1;
                opener.document.serviceform.xml_other3.value = file2;
            }
        }
        window.close();
    }

    carlosPage.start('billing.codeConfirm', function (element) {
        codeAttach(
            element.dataset.first || '',
            element.dataset.second || '',
            element.dataset.third || '',
            element.dataset.target || ''
        );
    });
}());
