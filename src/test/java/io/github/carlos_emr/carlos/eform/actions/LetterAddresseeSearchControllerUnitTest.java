/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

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
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The consultant search behind the addressee box of a Rich Text Letter. FAKE people only. */
@DisplayName("Rich Text Letter addressee search")
@Tag("unit")
@Tag("eform")
class LetterAddresseeSearchControllerUnitTest extends CarlosUnitTestBase {
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/eform/searchLetterAddressee");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void signIn() {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        when(security.hasPrivilege(eq(user), eq("_con"), eq("r"), isNull())).thenReturn(true);
    }

    @Test
    void shouldReturnOnlyNameAndAddress_forConsultationReader() throws Exception {
        ProfessionalSpecialist consultant = specialist(9001, "FAKE-Heart", "Carla");
        consultant.setStreetAddress("1 FAKE Street\nToronto");
        consultant.setFaxNumber("416-555-0199");
        // What belongs to the clinic's own record of the consultant, and not in a letter.
        consultant.setPrivatePhoneNumber("416-555-0111");
        consultant.setCellPhoneNumber("416-555-0112");
        consultant.setAnnotation("FAKE referral instructions");
        consultant.setEmailAddress("fake@example.invalid");
        when(specialists.search("FAKE-He, C")).thenReturn(List.of(consultant));

        JsonNode found = search("  FAKE-He, C ");

        assertThat(found).hasSize(1);
        assertThat(found.get(0).fieldNames()).toIterable()
                .containsExactlyInAnyOrder("id", "firstName", "lastName", "streetAddress", "fax");
        assertThat(found.get(0).get("id").asInt()).isEqualTo(9001);
        assertThat(found.get(0).get("firstName").asText()).isEqualTo("Carla");
        assertThat(found.get(0).get("lastName").asText()).isEqualTo("FAKE-Heart");
        assertThat(found.get(0).get("streetAddress").asText()).isEqualTo("1 FAKE Street\nToronto");
        assertThat(found.get(0).get("fax").asText()).isEqualTo(consultant.getFaxNumber()).contains("0199");
        assertThat(response.getContentType()).startsWith("application/json");
    }

    @Test
    void shouldReturnEmptyText_forMissingParts() throws Exception {
        when(specialists.search("FAKE")).thenReturn(List.of(specialist(9002, "FAKE-Clinic", null)));

        JsonNode found = search("FAKE").get(0);

        assertThat(List.of(found.get("firstName"), found.get("streetAddress"), found.get("fax")))
                .allSatisfy(part -> {
                    assertThat(part.isTextual()).isTrue();
                    assertThat(part.asText()).isEmpty();
                });
    }

    @Test
    void shouldLeaveOut_specialistsHiddenFromView() throws Exception {
        ProfessionalSpecialist hidden = specialist(9003, "FAKE-Hidden", "Dan");
        hidden.setHideFromView(true);
        when(specialists.search("FAKE")).thenReturn(List.of(hidden, specialist(9004, "FAKE-Shown", "Eve")));

        assertThat(search("FAKE")).extracting(found -> found.get("lastName").asText()).containsExactly("FAKE-Shown");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "F", " F "})
    void shouldNotListTheDirectory_forShorterKeyword(String keyword) throws Exception {
        assertThat(search(keyword)).isEmpty();
        verifyNoInteractions(specialists);
    }

    @Test
    void shouldNotListTheDirectory_withoutKeyword() throws Exception {
        assertThat(search(null)).isEmpty();
        verifyNoInteractions(specialists);
    }

    @Test
    void shouldRefuseSearch_withoutConsultationRead() {
        when(security.hasPrivilege(eq(user), eq("_con"), eq("r"), isNull())).thenReturn(false);
        // The rights the old lookup asked for do not open this one.
        when(security.hasPrivilege(eq(user), eq("_admin"), eq("r"), isNull())).thenReturn(true);

        assertThatThrownBy(() -> search("FAKE")).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");
        verifyNoInteractions(specialists);
    }

    private JsonNode search(String keyword) throws Exception {
        if (keyword != null) request.setParameter("keyword", keyword);
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(new LetterAddresseeSearchController(security, specialists).execute()).isEqualTo(PageSupport.NONE);
        }
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    private static ProfessionalSpecialist specialist(int id, String lastName, String firstName) {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist(id);
        specialist.setLastName(lastName);
        specialist.setFirstName(firstName);
        return specialist;
    }
}
