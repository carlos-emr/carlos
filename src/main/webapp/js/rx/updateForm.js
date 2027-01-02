/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
(function () {
    'use strict';

    carlosPage.start('rx.updateForm', (root) => {
        if (root.dataset.updated === 'true' && window.opener && !window.opener.closed) {
            try {
                if (typeof window.opener.refresh === 'function') {
                    window.opener.refresh();
                }
            } catch {
                /* Saving succeeded; an inaccessible opener cannot undo it. */
            }
            window.close();
        }

        const formSelect = document.querySelector('select[name="drugForm"]');
        if (!formSelect) {
            return;
        }
        const storedForm = (root.dataset.storedForm || '').toLowerCase();
        formSelect.value = '';
        Array.from(formSelect.options).some((option) => {
            if (option.value.toLowerCase() === storedForm) {
                formSelect.value = option.value;
                return true;
            }
            return false;
        });
    });
}());
