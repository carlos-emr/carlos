/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 * Extracted from WEB-INF/jsp/common/rxAllergySubmit.jspf so the allergy
 * reaction form reads localized NKDA prompts from form.dataset without an
 * inline script block.
 */
(function (root) {
    'use strict';

    function doSubmit(form) {
        const nonDrug = form.elements.nonDrug;
        if (nonDrug && !nonDrug.value) {
            alert('Please choose value for non-drug');
            return false;
        }
        // A previous attempt may have chosen to replace NKDA. Re-evaluate
        // every submission in case the clinician changed the classification.
        const original = form.dataset.editId;
        const archive = form.elements.allergyToArchive;
        archive.value = original;
        const drug = nonDrug ? nonDrug.value === 'off' : Number(form.elements.type.value) > 0;
        const replaceNkda = drug && Number(form.dataset.nkdaCount) > 0;
        // An amendment can archive one row only. Never retarget an edit to NKDA.
        if (form.dataset.nkdaConflict === 'true'
                || (replaceNkda && (original || !Number(form.dataset.nkdaId)))) {
            alert(form.dataset.nkdaConflictMessage || '');
            return false;
        }
        if (replaceNkda) {
            if (!confirm(form.dataset.replaceNkdaMessage || '')) return false;
            archive.value = form.dataset.nkdaId;
        }
        return true;
    }

    root.doSubmit = doSubmit;
})(typeof window !== 'undefined' ? window : globalThis);
