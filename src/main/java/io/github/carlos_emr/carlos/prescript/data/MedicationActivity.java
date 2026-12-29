/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.commn.model.Drug;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

/** Current medication policy shared by chart selection, prescribing checks and print views. */
final class MedicationActivity {
    private static final Set<String> STOPPED_STATUSES = Set.of(
            "SUSPENDED", "ABORTED", "COMPLETED", "OBSOLETE", "NULLIFIED");

    private MedicationActivity() {
    }

    /**
     * An archive takes effect immediately, even on the last day of a course.
     * Imported rows use their CDS status. An absent end date alone does not imply expiry.
     */
    static boolean isActive(Drug drug) {
        if (drug.isArchived() || drug.isCustomNote()) return false;
        if (drug.getCdsCurrentness() != null) return drug.isCurrent();
        return isActiveCourse(drug.isLongTerm(), drug.getStartDateUnknown() ? null : drug.getRxDate(),
                drug.getEndDate(), drug.isPastMed(), drug.getRxStatus());
    }

    /** Shared by stored drugs and their prescription views, including chart printouts. */
    static boolean isActiveCourse(boolean longTerm, Date startDate, Date endDate, boolean past, String status) {
        // An explicit stop overrides maintenance status and remaining days on the prescription.
        String state = StringUtils.trimToEmpty(status).toUpperCase(Locale.ROOT);
        if (STOPPED_STATUSES.contains(state)) return false;
        // Past medication can also mean an existing home treatment explicitly marked Active.
        boolean historical = past && !"ACTIVE".equals(state);
        if (endDate == null) {
            // Do not infer an open-ended course from a planned or historical entry.
            return !historical && !"NEW".equals(state)
                    && (startDate == null || DateUtils.truncatedCompareTo(startDate, new Date(), Calendar.DATE) <= 0);
        }
        if (longTerm && !historical) return true;
        // Compare calendar days, including the whole last day of the course.
        return !DateUtils.truncate(new Date(), Calendar.DATE).after(endDate);
    }
}
