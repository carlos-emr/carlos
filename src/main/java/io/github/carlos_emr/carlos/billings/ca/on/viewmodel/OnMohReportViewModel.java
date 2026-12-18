/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

/**
 * Immutable view model for {@code WEB-INF/jsp/billing/CA/ON/billingLreport.jsp}.
 *
 * <p>Overrides {@link #toString()} so raw XML report contents (which may include patient
 * identifiers and billing details) are never emitted to logs or diagnostics.</p>
 *
 * @param filename String requested report filename
 * @param xslName String selected stylesheet base name ({@code "ES"} or {@code "OU"})
 * @param fileContents String decoded XML report content
 * @since 2026-12-18
 */
public record OnMohReportViewModel(String filename, String xslName, String fileContents) {

    public OnMohReportViewModel {
        filename = filename == null ? "" : filename;
        xslName = xslName == null ? "" : xslName;
        fileContents = fileContents == null ? "" : fileContents;
    }

    public String getFilename() {
        return filename;
    }

    public String getXslName() {
        return xslName;
    }

    public String getFileContents() {
        return fileContents;
    }

    @Override
    public String toString() {
        return "OnMohReportViewModel[filename=" + filename
                + ", xslName=" + xslName
                + ", contentLength=" + fileContents.length() + "]";
    }
}
