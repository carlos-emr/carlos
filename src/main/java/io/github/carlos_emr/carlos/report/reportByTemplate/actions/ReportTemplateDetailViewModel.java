/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.util.Objects;

import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObject;

/**
 * View model for {@code viewTemplate.jsp}, displaying a stored template's metadata and raw XML.
 *
 * @param templateId String template identifier
 * @param title String template title
 * @param description String template description
 * @param xml String stored template XML text
 * @since 2027-01-01
 */
public record ReportTemplateDetailViewModel(
        String templateId,
        String title,
        String description,
        String xml) {

    /**
     * Builds the detail view model from a loaded template header and XML body.
     *
     * @param templateId String requested template identifier
     * @param report ReportObject template header, may be {@code null}
     * @param xml String stored template XML, may be {@code null}
     * @return ReportTemplateDetailViewModel populated detail model
     */
    public static ReportTemplateDetailViewModel from(String templateId, ReportObject report, String xml) {
        return new ReportTemplateDetailViewModel(
                Objects.toString(templateId, ""),
                report == null ? "" : Objects.toString(report.getTitle(), ""),
                report == null ? "" : Objects.toString(report.getDescription(), ""),
                Objects.toString(xml, ""));
    }
}
