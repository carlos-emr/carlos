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
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * What became of a change of a hospital report, as the page gets it in JSON. A value that a change does not have is
 * left out.
 *
 * @param httpStatus   int HTTP status code
 * @param success      boolean mutation success indicator
 * @param message      String non-empty fixed/localized status message
 * @param clearedCount Integer optional inbox rows cleared (present on {@code signOff} responses)
 * @param mrpRouted    Boolean optional MRP routing indicator (present on {@code assignDemographic})
 * @param providers    List of committed provider assignments (present on demographic link/unlink)
 * @param unknownRecipients Boolean whether the report still waits for a recipient CARLOS does not know (present
 *                          when a provider was assigned or removed)
 * @since 2026-12-19
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record HrmReportMutationOutcome(
        @JsonIgnore int httpStatus,
        boolean success,
        String message,
        Integer clearedCount,
        Boolean mrpRouted,
        List<AssignedProviderSummary> providers,
        Boolean unknownRecipients) {

    /**
     * Immutable JSON element for {@code providers} array on demographic link/unlink replies.
     *
     * @param id                 int routing row primary key
     * @param name               String formatted provider name
     * @param signedOff          boolean whether provider signed off
     * @param signedOffTimestamp String formatted sign-off timestamp or {@code ""}
     */
    public record AssignedProviderSummary(
            int id,
            String name,
            boolean signedOff,
            String signedOffTimestamp) {
    }

    public static HrmReportMutationOutcome ok() {
        return new HrmReportMutationOutcome(200, true, "Success", null, null, null, null);
    }

    public static HrmReportMutationOutcome okSignOff(int clearedCount) {
        return new HrmReportMutationOutcome(200, true, "Success", clearedCount, null, null, null);
    }

    public static HrmReportMutationOutcome okDemographicAssigned(
            boolean mrpRouted, List<AssignedProviderSummary> providers) {
        return new HrmReportMutationOutcome(200, true, "Success", null, mrpRouted,
                providers == null ? List.of() : List.copyOf(providers), null);
    }

    public static HrmReportMutationOutcome okDemographicRemoved(List<AssignedProviderSummary> providers) {
        return new HrmReportMutationOutcome(200, true, "Success", null, null,
                providers == null ? List.of() : List.copyOf(providers), null);
    }

    public static HrmReportMutationOutcome okProvidersUpdated(
            List<AssignedProviderSummary> providers, boolean unknownRecipients) {
        return new HrmReportMutationOutcome(200, true, "Success", null, null,
                providers == null ? List.of() : List.copyOf(providers), unknownRecipients);
    }

    public static HrmReportMutationOutcome fail(int httpStatus, String message) {
        return new HrmReportMutationOutcome(httpStatus, false, message, null, null, null, null);
    }

    public static HrmReportMutationOutcome failSignOff(int httpStatus, String message) {
        return new HrmReportMutationOutcome(httpStatus, false, message, 0, null, null, null);
    }
}
