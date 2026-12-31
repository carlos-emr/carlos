/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** The lists that the form of a consultation request loads. */
@Tag("unit")
@Tag("consultation")
class ConsultationLookupControllerUnitTest extends CarlosUnitTestBase {

    private final ConsultationServiceDao services = mock(ConsultationServiceDao.class);
    private final ServiceSpecialistsDao specialists = mock(ServiceSpecialistsDao.class);
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ConsultationLookupController controller = new ConsultationLookupController(services, specialists);

    @Test
    void shouldListTheServices_thatAreInUse() throws IOException {
        when(services.findActive()).thenReturn(List.of(service(52, "FAKE Cardiology"), service(53, "FAKE Neurology")));

        controller.listServices(response);

        assertThat(answer()).isEqualTo(json("""
                [{"serviceId": 52, "serviceDesc": "FAKE Cardiology"},
                 {"serviceId": 53, "serviceDesc": "FAKE Neurology"}]"""));
    }

    @Test
    void shouldListTheSpecialists_ofOneService() throws IOException {
        ProfessionalSpecialist specialist = specialist(7);
        specialist.setProfessionalLetters("MD");
        specialist.setPhoneNumber("604-555-0100");
        specialist.setFaxNumber("604-555-0101");
        specialist.setStreetAddress("1 FAKE Road");
        specialist.setAnnotation("FAKE note");
        when(specialists.findSpecialists(52)).thenReturn(rows(new Object[]{null, specialist}));

        controller.listSpecialists(response, 52);

        assertThat(answer()).isEqualTo(json("""
                [{"specId": 7, "name": "FAKE-Last7, FAKE-First MD", "phone": "604-555-0100", "fax": "604-555-0101",
                  "address": "1 FAKE Road", "annotation": "FAKE note"}]"""));
    }

    @Test
    void shouldSendEmptyTexts_forWhatTheDirectoryDoesNotHave() throws IOException {
        when(specialists.findSpecialists(52)).thenReturn(rows(new Object[]{null, specialist(7)}));

        controller.listSpecialists(response, 52);

        assertThat(answer()).isEqualTo(json("""
                [{"specId": 7, "name": "FAKE-Last7, FAKE-First", "phone": "", "fax": "", "address": "",
                  "annotation": ""}]"""));
    }

    @Test
    void shouldListASpecialistOnce_withAllServices() throws IOException {
        ProfessionalSpecialist both = specialist(7);
        when(specialists.findAllSpecialistsWithService(53)).thenReturn(rows(
                new Object[]{null, both, service(52, "FAKE Cardiology")},
                new Object[]{null, specialist(4), service(52, "FAKE Cardiology")},
                new Object[]{null, both, service(53, null)}));

        controller.listAllSpecialists(response, 53);

        JsonNode list = answer();
        assertThat(list.findValuesAsText("specId")).containsExactly("7", "4");
        assertThat(list.get(0)).isEqualTo(json("""
                {"specId": 7, "name": "FAKE-Last7, FAKE-First", "phone": "", "fax": "", "address": "", "annotation": "",
                 "serviceIds": [52, 53], "serviceNames": ["FAKE Cardiology", ""]}"""));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "FAKE"})
    void shouldAnswer400_whenTheRequestNamesNoService(String serviceId) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, ConsultationLookupController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/encounter/ConsultationLookupSpecialists");
            if (serviceId != null) {
                request.setParameter("serviceId", serviceId);
            }

            assertThat(pages.send(request).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(specialists);
    }

    private static ConsultationServices service(int id, String name) {
        ConsultationServices service = new ConsultationServices(name);
        ReflectionTestUtils.setField(service, "serviceId", id);
        return service;
    }

    private static ProfessionalSpecialist specialist(int id) {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(specialist, "id", id);
        specialist.setFirstName("FAKE-First");
        specialist.setLastName("FAKE-Last" + id);
        return specialist;
    }

    /** The first entry of a row, the link between the two others, is not needed. */
    private static List<Object[]> rows(Object[]... rows) {
        return List.of(rows);
    }

    private JsonNode answer() throws IOException {
        return json(response.getContentAsString());
    }

    private static JsonNode json(String text) throws IOException {
        return new ObjectMapper().readTree(text);
    }
}
