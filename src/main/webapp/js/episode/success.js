/*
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 * CARLOS EMR Project - https://github.com/carlos-emr/carlos
 */
(function () {
    'use strict';

    carlosPage.start('episode.success', (body) => {
        const parentAjaxId = body.dataset.parentAjaxId || '';
        const parent = carlosPage.opener();
        if (parent) {
            if (parentAjaxId !== '' && typeof parent.reloadNav === 'function') {
                parent.reloadNav(parentAjaxId);
            } else {
                parent.location.reload();
            }
        }
        window.close();
    });
}());
