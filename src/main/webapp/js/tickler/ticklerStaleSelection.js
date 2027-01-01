/*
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

(function () {
    'use strict';

    carlosPage.start('tickler.staleSelection', function (input) {
        const form = input.form || document.forms.ticklerform;
        if (!form) {
            return;
        }
        const parameterName = input.name;
        form.submit = function () {
            const rendered = [];
            for (const box of form.elements) {
                if (box.name === 'checkbox' && box.checked && box.getAttribute('data-rendered-status')) {
                    rendered.push(box.value + ':' + box.getAttribute('data-rendered-status'));
                }
            }
            if (form.elements[parameterName]) {
                form.elements[parameterName].value = rendered.join(',');
            }
            return HTMLFormElement.prototype.submit.call(form);
        };
    });
}());
