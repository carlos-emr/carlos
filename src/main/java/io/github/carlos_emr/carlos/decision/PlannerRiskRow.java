/*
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
 * Modifications by CARLOS Contributors, 2026: derived from DesAnnualReviewPlannerRiskHandler.java and DesAntenatalPlannerRisksHandler_99_12.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

/**
 * A single display row parsed from an annual-review or antenatal risk configuration XML file.
 *
 * @param kind      row role in the risk panel
 * @param label     decoded label text (encoded by the JSP)
 * @param fieldName HTML input name and id (prefixed with {@code risk_}), or {@code null} for titles/headings
 * @param value     saved text value for {@link Kind#ENTRY}, or {@code null}
 * @param href      safe popup link target verified by {@link AntenatalRiskLink#isSafe(String)}, or {@code null}
 * @since 2027-01-01
 */
public record PlannerRiskRow(
        Kind kind,
        String label,
        String fieldName,
        String value,
        String href) {

    /** Row types present in planner risk XML files. */
    public enum Kind {
        SECTION_TITLE,
        SUBSECTION_TITLE,
        HEADING,
        RISK,
        ENTRY
    }
}
