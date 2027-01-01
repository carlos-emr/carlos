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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.util.List;

/**
 * View model for {@code lab/CA/ALL/testUploader.jsp}.
 *
 * @param labTypes List of supported lab type enum names
 * @param uploadedFiles List of per-file upload outcomes to display after POST
 * @param settings Settings localized labels and texts consumed by {@code js/lab/testUploader.js}
 * @since 2027-01-01
 */
public record TestUploaderViewModel(
        List<String> labTypes,
        List<UploadedFileRow> uploadedFiles,
        Settings settings) {

    /** Creates an immutable view model. */
    public TestUploaderViewModel {
        labTypes = labTypes == null ? List.of() : List.copyOf(labTypes);
        uploadedFiles = uploadedFiles == null ? List.of() : List.copyOf(uploadedFiles);
    }

    /**
     * Serializable file upload result row.
     *
     * @param name String validated filename
     * @param status String outcome enum name
     * @param note String optional human-readable note
     */
    public record UploadedFileRow(String name, String status, String note) {
    }

    /**
     * Client-side script texts and initial uploaded file rows.
     *
     * @param notAppliedText String localized label for NOT_APPLIED outcomes
     * @param uploadedFiles List of initial uploaded files rendered when the page loads
     */
    public record Settings(String notAppliedText, List<UploadedFileRow> uploadedFiles) {

        /** Creates an immutable settings object. */
        public Settings {
            uploadedFiles = uploadedFiles == null ? List.of() : List.copyOf(uploadedFiles);
        }
    }
}
