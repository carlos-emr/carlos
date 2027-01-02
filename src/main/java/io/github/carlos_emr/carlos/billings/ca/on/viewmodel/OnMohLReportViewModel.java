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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

/**
 * Immutable view model for {@code /WEB-INF/jsp/billing/CA/ON/billingLreport.jsp}.
 *
 * <p>Overrides {@link #toString()} to emit only non-PHI metadata (filename, stylesheet base name,
 * and report XML length), never the raw XML payload.</p>
 *
 * @param fileName String validated Ontario MOH report filename
 * @param stylesheetName String selected XSLT stylesheet base name ({@code "ES"} or {@code "OU"})
 * @param reportXml String raw XML report payload, which the controller turns into HTML and the page never shows
 * @since 2026-12-19
 */
public record OnMohLReportViewModel(
        String fileName,
        String stylesheetName,
        String reportXml) {

    /**
     * Coalesces nullable components to empty strings (and empty stylesheet to {@code "ES"}).
     */
    public OnMohLReportViewModel {
        fileName = fileName == null ? "" : fileName;
        stylesheetName = (stylesheetName == null || stylesheetName.isBlank()) ? "ES" : stylesheetName;
        reportXml = reportXml == null ? "" : reportXml;
    }

    /**
     * Returns the validated report filename for JSP EL access.
     *
     * @return String non-null filename
     */
    public String getFileName() {
        return fileName;
    }

    /**
     * Returns the selected XSLT stylesheet base name ({@code "ES"} or {@code "OU"}) for JSP EL access.
     *
     * @return String non-null stylesheet base name
     */
    public String getStylesheetName() {
        return stylesheetName;
    }

    /**
     * Returns the report XML text for JSP EL access.
     *
     * @return String non-null report XML text
     */
    public String getReportXml() {
        return reportXml;
    }

    /**
     * Returns a PHI-redacted summary containing only filename, stylesheet name, and XML character length.
     *
     * @return String safe diagnostic representation without XML body content
     */
    @Override
    public String toString() {
        return "OnMohLReportViewModel[fileName=" + fileName
                + ", stylesheetName=" + stylesheetName
                + ", reportXmlLength=" + reportXml.length() + "]";
    }
}
