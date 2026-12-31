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
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The specialist details behind the consultation request form. FAKE people only. */
@DisplayName("Specialist details for the consultation form")
@Tag("unit")
@Tag("consultation")
class ReferralSpecialistActionUnitTest extends CarlosUnitTestBase {
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/getProfessionalSpecialist");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private SecurityInfoManager security;
    private ReferralSpecialistService specialists;

    @BeforeEach
    void signIn() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        specialists = createAndRegisterMock(ReferralSpecialistService.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("id", "9001");
    }

    @Test
    void shouldReturnInstructionsNameAndAddress_forConsultationReader() throws Exception {
        allow("_con");
        when(specialists.find(user, 9001)).thenReturn(fakeConsultant());
        call(ReferralSpecialistAction::get);
        assertGolden("get");
    }

    private ProfessionalSpecialist fakeConsultant() {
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
        consultant.setLastUpdated(new java.util.Date(0));
        return consultant;
    }

    private void assertGolden(String name) throws Exception {
        var mapper = new ObjectMapper();
        try (var expected = getClass().getResourceAsStream("/referral-specialists/" + name + ".json")) {
            assertThat(expected).isNotNull();
            assertThat(mapper.readTree(response.getContentAsByteArray())).isEqualTo(mapper.readTree(expected));
        }
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
    }

    @Test
    void shouldReturnTheDirectoryRecord_whenSearchingAsAnAdministrator() throws Exception {
        allow("_admin");
        request.setMethod("GET");
        request.setParameter("keyword", "FAKE");
        when(specialists.search(user, "FAKE")).thenReturn(java.util.List.of(fakeConsultant()));
        call(ReferralSpecialistAction::search);
        assertGolden("search");
    }

    @Test
    void shouldReturnAnEmptyArray_whenSearchMatchesNothing() throws Exception {
        allow("_admin");
        request.setParameter("keyword", "FAKE");
        when(specialists.search(user, "FAKE")).thenReturn(java.util.List.of());
        call(ReferralSpecialistAction::search);
        assertThat(response.getContentAsString()).isEqualTo("[]");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    void shouldSkipBothLookups_whenParametersAreAbsentOrEmpty(String value) throws Exception {
        allow("_admin");
        allow("_con");
        request.removeParameter("id");
        if (value != null) {
            request.setParameter("id", value);
            request.setParameter("keyword", value);
        }
        call(ReferralSpecialistAction::get);
        call(ReferralSpecialistAction::search);
        verifyNoInteractions(specialists);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldReturnNoBody_whenSpecialistIsMissing() throws Exception {
        allow("_con");
        call(ReferralSpecialistAction::get);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"abc", "2147483648"})
    void shouldAnswerBadRequest_whenIdIsMalformed(String value) throws Exception {
        allow("_con");
        request.setParameter("id", value);
        call(ReferralSpecialistAction::get);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(specialists);
    }

    @Test
    void shouldReturnNulls_forMissingInstructions() throws Exception {
        allow("_con");
        when(specialists.find(user, 9001)).thenReturn(new ProfessionalSpecialist(9001));

        call(ReferralSpecialistAction::get);

        JsonNode details = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(details.get("annotation").isNull()).isTrue();
        assertThat(details.get("eformId").isNull()).isTrue();
    }

    @Test
    void shouldRefuseDetails_withoutConsultationRead() {
        allow("_admin");

        assertThatThrownBy(() -> call(ReferralSpecialistAction::get)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");
        verifyNoInteractions(specialists);
    }

    @Test
    void shouldKeepTheDirectorySearch_forAdministratorsOnly() {
        allow("_con");
        request.setParameter("keyword", "FAKE");

        assertThatThrownBy(() -> call(ReferralSpecialistAction::search)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(specialists);
    }

    @Test
    void shouldCreateAnActionPerRequest_whenStrutsLooksUpTheConfiguredBean() {
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.registerBean(SecurityInfoManager.class, () -> security);
            context.registerBean(ReferralSpecialistService.class, () -> specialists);
            context.register(ReferralSpecialistAction.class);
            context.refresh();
            var first = context.getBean("referralSpecialistAction", ReferralSpecialistAction.class);
            assertThat(context.getBean("referralSpecialistAction")).isNotSameAs(first);
        }
    }

    private void allow(String securityObject) {
        when(security.hasPrivilege(eq(user), eq(securityObject), eq("r"), isNull())).thenReturn(true);
    }

    @FunctionalInterface
    private interface Route {
        String invoke(ReferralSpecialistAction action) throws java.io.IOException;
    }

    private void call(Route method) throws java.io.IOException {
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(method.invoke(new ReferralSpecialistAction(specialists, security))).isEqualTo("none");
        }
    }
}
