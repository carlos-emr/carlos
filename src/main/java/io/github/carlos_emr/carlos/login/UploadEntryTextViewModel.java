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
package io.github.carlos_emr.carlos.login;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/admin/uploadEntryText.jsp}.
 *
 * @param durations     List&lt;String&gt; selectable duration counts ({@code "1"} through {@code "18"})
 * @param duration      String currently selected duration count
 * @param period        String currently selected duration unit ({@code year}, {@code month}, {@code weeks}, {@code days})
 * @param validForever  boolean {@code true} when {@code aua_valid_from} is active
 * @param fromDate      String stored {@code aua_valid_from} date string, or empty string
 * @param error         Boolean {@code true} after a failed upload, {@code false} after success, {@code null} otherwise
 * @param agreementHtml String sanitized agreement HTML from {@code AcceptableUseAgreementManager.getAUAHtml()}, or {@code null}
 * @since 2027-01-01
 */
public record UploadEntryTextViewModel(
        List<String> durations,
        String duration,
        String period,
        boolean validForever,
        String fromDate,
        Boolean error,
        String agreementHtml) {

    /** Defensively copies the duration list and coalesces nullable strings. */
    public UploadEntryTextViewModel {
        durations = durations == null ? List.of() : List.copyOf(durations);
        duration = duration == null ? "1" : duration;
        period = period == null ? "year" : period;
        fromDate = fromDate == null ? "" : fromDate;
    }
}
