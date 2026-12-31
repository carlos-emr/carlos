/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.utility;

import java.util.Set;

public final class CppUtils {
    private static final Set<String> CPP_CODES = Set.of("OMeds", "SocHistory", "MedHistory", "Concerns", "FamHistory",
            "Reminders", "RiskFactors", "OcularMedication", "TicklerNote", "ExternalNote", "CurrentHistory", "DiagnosticNotes",
            "PastOcularHistory");

    private CppUtils() {
    }

    /** Whether an issue with this code files notes under a section of the chart and is no problem of the patient. */
    public static boolean isCppCode(String issueCode) {
        return issueCode != null && CPP_CODES.contains(issueCode);
    }
}
