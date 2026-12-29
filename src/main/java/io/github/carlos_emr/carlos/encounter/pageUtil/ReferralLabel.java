/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.encounter.pageUtil;

/**
 * How the chart names a referral: the consultation panel of the eChart and the ChartSpace block show the same
 * label.
 *
 * @since 2026-12-29
 */
public final class ReferralLabel {

    /** Placeholder the consultation row builder emits when a consult has no specialist. */
    static final String NOT_APPLICABLE = "N/A";

    private ReferralLabel() {
    }

    /**
     * Builds the unencoded row label for a consultation as {@code "Service - Specialist"}.
     *
     * <p>Both parts are trimmed. A blank part, or a specialist equal to the
     * {@value #NOT_APPLICABLE} placeholder that {@code EctViewConsultationRequestsUtil} emits when
     * no specialist is linked, is omitted along with the separator, so the label never carries a
     * stray {@code " - "}.</p>
     *
     * @param service the consultation service description; may be {@code null}
     * @param specialist the specialist/referrer display name; may be {@code null}
     * @return the combined label, or an empty string when neither part is present
     */
    public static String buildReferralLabel(String service, String specialist) {
        String trimmedService = service == null ? "" : service.trim();
        String trimmedSpecialist = specialist == null ? "" : specialist.trim();
        boolean hasService = !trimmedService.isEmpty();
        boolean hasSpecialist = !trimmedSpecialist.isEmpty() && !NOT_APPLICABLE.equals(trimmedSpecialist);

        if (hasService && hasSpecialist) {
            return trimmedService + " - " + trimmedSpecialist;
        }
        if (hasSpecialist) {
            return trimmedSpecialist;
        }
        return hasService ? trimmedService : "";
    }
}
