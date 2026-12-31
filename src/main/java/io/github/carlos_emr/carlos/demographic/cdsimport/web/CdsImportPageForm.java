/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsUploadException;

/**
 * One page of a list of the import: what it belongs to, the last entry the caller has, and how many it
 * wants. Each address accepts only the fields its own list uses.
 *
 * @param runId String the run, for its patients and its diagnostics
 * @param uploadId String the upload, for the receipts of its pieces
 * @param afterKey String the last key the caller has, empty for the first page
 * @param afterId Long the last number the caller has, zero for the first page
 * @param limit Integer the number of entries, 50 if the request names none
 * @since 2026-12-31
 */
public record CdsImportPageForm(String runId, String uploadId, String afterKey, Long afterId, Integer limit) {
    public CdsImportPageForm {
        afterKey = afterKey == null ? "" : afterKey;
        afterId = afterId == null ? 0L : afterId;
        limit = limit == null ? 50 : limit;
    }

    void requireBounds() {
        if (limit < 1 || limit > 100 || afterId < 0) {
            throw new CdsUploadException("IMPORT_PAGE_INVALID", 400);
        }
    }
}
