/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.contactRegistry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.ProfessionalSpecialistsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** The specialist details behind the consultation request form. FAKE people only. */
@DisplayName("Specialist details for the consultation form")
@Tag("unit")
@Tag("consultation")
class ProfessionalSpecialistControllerUnitTest extends CarlosUnitTestBase {
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/getProfessionalSpecialist");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private SecurityInfoManager security;
    private ProfessionalSpecialistsManager specialists;

    @BeforeEach
    void signIn() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        specialists = createAndRegisterMock(ProfessionalSpecialistsManager.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("id", "9001");
    }

    @Test
    void shouldReturnInstructionsNameAndAddress_forConsultationReader() throws Exception {
        allow("_con");
        ProfessionalSpecialist consultant = new ProfessionalSpecialist(9001);
        consultant.setFirstName("FAKE-Carla");
        consultant.setLastName("FAKE-Heart");
        consultant.setStreetAddress("1 FAKE Street\nToronto");
        consultant.setAnnotation("FAKE: send an ECG first");
        consultant.setEformId(12);
        // The clinic's own record of the consultant, which the form never shows.
        consultant.setPrivatePhoneNumber("416-555-0111");
        consultant.setCellPhoneNumber("416-555-0112");
        consultant.setPagerNumber("416-555-0113");
        when(specialists.getProfessionalSpecialist(user, 9001)).thenReturn(consultant);

        call(ProfessionalSpecialistController::get);

        JsonNode details = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(details.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("firstName", "lastName", "streetAddress", "annotation", "eformId");
        assertThat(details.get("annotation").asText()).isEqualTo("FAKE: send an ECG first");
        assertThat(details.get("eformId").asInt()).isEqualTo(12);
        assertThat(details.get("firstName").asText()).isEqualTo("FAKE-Carla");
        assertThat(details.get("lastName").asText()).isEqualTo("FAKE-Heart");
        assertThat(details.get("streetAddress").asText()).isEqualTo("1 FAKE Street\nToronto");
        assertThat(response.getContentType()).startsWith("application/json");
    }

    @Test
    void shouldReturnNulls_forMissingInstructions() throws Exception {
        allow("_con");
        when(specialists.getProfessionalSpecialist(user, 9001)).thenReturn(new ProfessionalSpecialist(9001));

        call(ProfessionalSpecialistController::get);

        JsonNode details = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(details.get("annotation").isNull()).isTrue();
        assertThat(details.get("eformId").isNull()).isTrue();
    }

    @Test
    void shouldRefuseDetails_withoutConsultationRead() {
        allow("_admin");

        assertThatThrownBy(() -> call(ProfessionalSpecialistController::get)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");
        verifyNoInteractions(specialists);
    }

    @Test
    void shouldKeepTheDirectorySearch_forAdministratorsOnly() {
        allow("_con");
        request.setParameter("keyword", "FAKE");

        assertThatThrownBy(() -> call(ProfessionalSpecialistController::search)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(specialists);
    }

    private void allow(String securityObject) {
        when(security.hasPrivilege(eq(user), eq(securityObject), eq("r"), isNull())).thenReturn(true);
    }

    private void call(java.util.function.Consumer<ProfessionalSpecialistController> method) {
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            method.accept(newController(ProfessionalSpecialistController.class));
        }
    }
}
