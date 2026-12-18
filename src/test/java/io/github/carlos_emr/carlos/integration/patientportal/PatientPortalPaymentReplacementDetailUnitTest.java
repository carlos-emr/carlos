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
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The portal's {@code 409} for a settlement-job replacement that does not match the request it
 * replaces reaches CARLOS through the allow-listed {@code detail}.
 *
 * <p>The text is written out here, not read from the constant, so that a change on either side
 * fails: the portal's own tests pin the same words (carlos-portal, the settlement-job replacement
 * tests). Any other text still reaches CARLOS as no detail at all.
 */
@Tag("unit")
@Tag("patient-portal")
@DisplayName("Portal payment replacement refusal detail")
class PatientPortalPaymentReplacementDetailUnitTest {

    /** The portal's words, as its route sends them. */
    private static final String PORTAL_MISMATCH_TEXT = "the replacement does not match the request it replaces";

    private static PatientPortalException refusal(int status, String body) {
        PatientPortalSettings settings = PatientPortalSettings.fromProperties(Map.of(
                PatientPortalSettings.BASE_URL_KEY, "https://portal.clinic.example",
                PatientPortalSettings.CLINIC_ID_KEY, "clinic-a",
                PatientPortalSettings.SERVICE_TOKEN_KEY, "portal-service-token-value-000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY,
                PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "primary",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        PatientPortalService portal =
                new PatientPortalService(settings, request -> new PatientPortalHttpResponse(status, body));
        return catchThrowableOfType(PatientPortalException.class, () -> portal.findAccount(123,
                new PatientPortalStaffContext("999998", "Dr Example",
                        Set.of(PatientPortalStaffContext.PERMISSION_ACCOUNT_MANAGE))));
    }

    @Test
    @DisplayName("should keep the portal's replacement mismatch text as the refusal's detail")
    void shouldKeepTheMismatchText_fromThePortalsConflictBody() {
        PatientPortalException failure = refusal(409, "{\"detail\":\"" + PORTAL_MISMATCH_TEXT + "\"}");

        assertThat(failure.kind()).isEqualTo(PatientPortalException.Kind.CONFLICT);
        assertThat(failure.detail()).isEqualTo(PORTAL_MISMATCH_TEXT);
        assertThat(PatientPortalService.PAYMENT_REQUEST_REPLACEMENT_MISMATCH_DETAIL).isEqualTo(PORTAL_MISMATCH_TEXT);
    }

    @Test
    @DisplayName("should withhold a conflict text that is not on the list")
    void shouldWithholdTheDetail_forAnUnlistedConflictText() {
        PatientPortalException failure = refusal(409,
                "{\"detail\":\"the replacement asked 12000 cents for invoice FAKE-ref-1\"}");

        assertThat(failure.kind()).isEqualTo(PatientPortalException.Kind.CONFLICT);
        assertThat(failure.detail()).isNull();
    }
}
