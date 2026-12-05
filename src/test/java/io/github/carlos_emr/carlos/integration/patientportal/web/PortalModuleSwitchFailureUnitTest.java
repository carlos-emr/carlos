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
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import java.io.IOException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * What staff are told when the patient portal refuses a call because of its feature switches.
 *
 * <p>A clinic can turn a portal feature off in the portal. The portal then answers CARLOS's calls
 * for that feature {@code 409 module_disabled}: the clinic's decision, which staff must read as
 * such, not as "the account state has moved on". When the portal cannot read its switches it
 * answers {@code 503 module_switches_unavailable}: a passing fault, never reported as "off".
 */
@Tag("unit")
@Tag("patient-portal")
@DisplayName("Portal feature switch refusals")
class PortalModuleSwitchFailureUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The abstract class under test needs a concrete subclass; it contributes no behaviour. */
    private static final class TestAction extends PortalJsonAction {
        private static final long serialVersionUID = 1L;

        @Override
        protected String handleRequest() {
            return NONE;
        }
    }

    private static MockHttpServletResponse answer(PatientPortalException exception) throws IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new TestAction().portalFailure(response, exception);
        return response;
    }

    private static JsonNode body(MockHttpServletResponse response) throws IOException {
        return JSON.readTree(response.getContentAsString());
    }

    @Test
    @DisplayName("should tell staff the clinic turned the feature off, as a 409 with its own reason")
    void shouldSayTheClinicTurnedItOff_whenThePortalAnswersModuleDisabled() throws IOException {
        var refused = PatientPortalException.ofStatus(409, "/internal/carlos/patients/{id}/booking-prompts",
                PatientPortalException.MODULE_DISABLED_DETAIL);

        MockHttpServletResponse response = answer(refused);

        assertThat(refused.isModuleDisabled()).isTrue();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(body(response).get("reason").asText()).isEqualTo("module_disabled");
        // Only what the portal guarantees: it refused before acting. Never a claim about sending, since
        // a caller may be asking about an email that went out (confirming an invite did not arrive).
        assertThat(body(response).get("message").asText())
                .contains("turned this feature off in the patient portal", "made no change")
                .doesNotContainIgnoringCase("sent")
                .doesNotContain("account state has moved on");
    }

    @Test
    @DisplayName("should tell staff to try again, never that the feature is off, on a 503 switch fault")
    void shouldSayTryAgain_whenThePortalCannotReadItsSwitches() throws IOException {
        var refused = PatientPortalException.ofStatus(503, "/internal/carlos/patients/{id}/booking-prompts",
                PatientPortalException.MODULE_SWITCHES_UNAVAILABLE_DETAIL);

        MockHttpServletResponse response = answer(refused);

        assertThat(refused.isModuleSwitchesUnavailable()).isTrue();
        assertThat(refused.isModuleDisabled()).isFalse();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(body(response).get("reason").asText()).isEqualTo("module_switches_unavailable");
        assertThat(body(response).get("message").asText())
                .contains("try again")
                .doesNotContain("turned this feature off");
    }

    @Test
    @DisplayName("should keep an ordinary conflict an ordinary conflict")
    void shouldKeepTheConflictText_forAConflictWithoutTheModuleDetail() throws IOException {
        var conflict = PatientPortalException.ofStatus(409, "/x/{id}", null);

        MockHttpServletResponse response = answer(conflict);

        assertThat(conflict.isModuleDisabled()).isFalse();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(body(response).get("reason").asText()).isEqualTo("conflict");
        assertThat(body(response).get("message").asText()).contains("account state has moved on");
    }

    @Test
    @DisplayName("should read the module details only with their own status")
    void shouldNotMatchTheDetails_withAnotherStatus() {
        assertThat(PatientPortalException.ofStatus(503, "/x/{id}", PatientPortalException.MODULE_DISABLED_DETAIL)
                .isModuleDisabled()).isFalse();
        assertThat(PatientPortalException.ofStatus(409, "/x/{id}",
                PatientPortalException.MODULE_SWITCHES_UNAVAILABLE_DETAIL).isModuleSwitchesUnavailable())
                .isFalse();
        assertThat(PatientPortalException.ofStatus(500, "/x/{id}", null).isModuleSwitchesUnavailable()).isFalse();
    }
}
