/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Modifications by CARLOS Contributors, 2026: derived from inline scripts in
 * WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp and antenatalplannerprint.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
(function () {
    'use strict';

    function restoreCheckedFields() {
        const dataEl = document.getElementById('checked_fields');
        if (!dataEl || !dataEl.dataset.checkedFields) {
            return;
        }
        let ids;
        try {
            ids = JSON.parse(dataEl.dataset.checkedFields);
        } catch {
            return;
        }
        if (!Array.isArray(ids)) {
            return;
        }
        for (let i = 0; i < ids.length; i++) {
            if (typeof ids[i] !== 'string') {
                continue;
            }
            const ele = document.getElementById(ids[i]);
            if (ele && ele.type === "checkbox") {
                ele.checked = true;
            }
        }
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', restoreCheckedFields);
    } else {
        restoreCheckedFields();
    }
}());
