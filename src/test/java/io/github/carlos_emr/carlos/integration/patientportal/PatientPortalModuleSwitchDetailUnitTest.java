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
 * The portal's feature switch answers reach CARLOS through the allow-listed {@code detail}.
 *
 * <p>The portal answers a call to a feature the clinic turned off with
 * {@code 409 {"detail": "module_disabled", "error": "module_disabled", "module": ...}}, and a call
 * it cannot check because its switches are unreadable with
 * {@code 503 {"detail": "module_switches_unavailable", ...}}. CARLOS reads only {@code detail},
 * and only an allow-listed value, so both values must be on that list or every caller would see a
 * plain conflict or fault.
 */
@Tag("unit")
@Tag("patient-portal")
@DisplayName("Portal feature switch details")
class PatientPortalModuleSwitchDetailUnitTest {

    private static PatientPortalService answering(int status, String body) {
        PatientPortalSettings settings = PatientPortalSettings.fromProperties(Map.of(
                PatientPortalSettings.BASE_URL_KEY, "https://portal.clinic.example",
                PatientPortalSettings.CLINIC_ID_KEY, "clinic-a",
                PatientPortalSettings.SERVICE_TOKEN_KEY, "portal-service-token-value-000001",
                PatientPortalSettings.STAFF_ASSERTION_KEY, PortalTestKeys.PRIVATE_KEY,
                PatientPortalSettings.STAFF_ASSERTION_KEY_ID, "primary",
                PatientPortalSettings.CERTIFICATE_PINS_KEY, PortalTestKeys.UNUSED_TLS_PIN));
        return new PatientPortalService(settings, request -> new PatientPortalHttpResponse(status, body));
    }

    private static PatientPortalException refusal(int status, String body) {
        return catchThrowableOfType(PatientPortalException.class, () -> answering(status, body).findAccount(123,
                new PatientPortalStaffContext("999998", "Dr Example",
                        Set.of(PatientPortalStaffContext.PERMISSION_ACCOUNT_MANAGE))));
    }

    @Test
    @DisplayName("should read a 409 module_disabled as the clinic's decision")
    void shouldReadModuleDisabled_fromThePortalsConflictBody() {
        PatientPortalException failure = refusal(409,
                "{\"detail\":\"module_disabled\",\"error\":\"module_disabled\",\"module\":\"document_passwords\"}");

        assertThat(failure.kind()).isEqualTo(PatientPortalException.Kind.CONFLICT);
        assertThat(failure.detail()).isEqualTo(PatientPortalException.MODULE_DISABLED_DETAIL);
        assertThat(failure.isModuleDisabled()).isTrue();
        assertThat(failure.isModuleSwitchesUnavailable()).isFalse();
    }

    @Test
    @DisplayName("should read a 503 module_switches_unavailable as a passing fault")
    void shouldReadSwitchesUnavailable_fromThePortalsUnavailableBody() {
        PatientPortalException failure = refusal(503,
                "{\"detail\":\"module_switches_unavailable\",\"error\":\"module_switches_unavailable\"}");

        assertThat(failure.statusCode()).isEqualTo(503);
        assertThat(failure.detail()).isEqualTo(PatientPortalException.MODULE_SWITCHES_UNAVAILABLE_DETAIL);
        assertThat(failure.isModuleSwitchesUnavailable()).isTrue();
        assertThat(failure.isModuleDisabled()).isFalse();
    }

    @Test
    @DisplayName("should not take a body without the detail for a switched-off feature")
    void shouldNotReadModuleDisabled_fromTheErrorFieldAlone() {
        PatientPortalException failure = refusal(409, "{\"error\":\"module_disabled\",\"module\":\"self_booking\"}");

        assertThat(failure.detail()).isNull();
        assertThat(failure.isModuleDisabled()).isFalse();
    }
}
