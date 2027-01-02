// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.fax.action;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.fax.core.FaxRecipientLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/** Exercises the fax recipient JSON endpoint, including its authorization and result cap.
 * @since 2026-09-20
 */
class FaxRecipientSearchControllerUnitTest extends CarlosUnitTestBase {
    private final ObjectMapper mapper = new ObjectMapper();
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private ServiceSpecialistsDao specialists;
    private PharmacyInfoDao pharmacies;
    private ProviderDao providers;
    private PageServletFixture pages;

    @BeforeEach
    void setUpEndpoint() {
        security = mock(SecurityInfoManager.class);
        specialists = mock(ServiceSpecialistsDao.class);
        pharmacies = mock(PharmacyInfoDao.class);
        providers = mock(ProviderDao.class);
        pages = PageServletFixture.with(FaxRecipientSearchController.class,
                () -> new FaxRecipientSearchController(security, new FaxRecipientLoader(specialists, providers, pharmacies)));
        request = pages.signedIn("GET", "/fax/SearchFaxRecipient");
        request.setParameter("term", "  clinic  ");
        when(security.hasPrivilege(signedIn(), eq("_fax"), eq("r"), isNull())).thenReturn(true);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    private static LoggedInInfo signedIn() {
        return argThat(user -> user != null && "999998".equals(user.getLoggedInProviderNo()));
    }

    @Test
    void shouldRejectMutationMethod_whenPostPrecedesPrivilegeCheck() throws Exception {
        request.setMethod("POST");

        execute();

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(security, specialists, pharmacies, providers);
    }

    @Test
    void shouldReturnForbiddenJson_whenFaxReadPrivilegeMissing() throws Exception {
        when(security.hasPrivilege(signedIn(), eq("_fax"), eq("r"), isNull())).thenReturn(false);

        execute();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(mapper.readTree(response.getContentAsString())).isEmpty();
        verifyNoInteractions(specialists, pharmacies, providers);
    }

    @Test
    void shouldSkipDirectoryQueries_whenTermTooShort() throws Exception {
        request.setParameter("term", " x ");

        execute();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(mapper.readTree(response.getContentAsString())).isEmpty();
        verifyNoInteractions(specialists, pharmacies, providers);
    }

    @Test
    void shouldSkipDirectoryQueries_whenTermMissing() throws Exception {
        request.removeParameter("term");

        execute();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(mapper.readTree(response.getContentAsString())).isEmpty();
        verifyNoInteractions(specialists, pharmacies, providers);
    }

    @Test
    void shouldSkipProviderAndPharmacyQueries_whenSpecialistsFillEverySlot() throws Exception {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            rows.add(new Object[]{specialist("Smith", "Person " + i, "416-555-1000"), "Cardiology"});
        }
        when(specialists.searchSpecialistsWithService("clinic", 20)).thenReturn(rows);

        execute();

        assertThat(mapper.readTree(response.getContentAsString())).hasSize(20);
        verifyNoInteractions(providers, pharmacies);
    }

    @Test
    void shouldRenderSpecialistAndPharmacyRows_whenTermMatches() throws Exception {
        ProfessionalSpecialist organisation = specialist(null, "Clinic One", "416-555-1000");
        ProfessionalSpecialist person = specialist("Smith", "Ava", "416-555-1001");
        ProfessionalSpecialist noFax = specialist("Hidden", "No Fax", null);
        when(specialists.searchSpecialistsWithService("clinic", 20)).thenReturn(List.of(
                new Object[]{organisation, "Cardiology"},
                new Object[]{person, ""},
                new Object[]{noFax, "Dermatology"}));
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setName("Main Pharmacy");
        pharmacy.setCity("Toronto");
        pharmacy.setFax("416-555-2000");
        when(pharmacies.searchFaxablePharmacies("clinic", "", 18)).thenReturn(List.of(pharmacy));

        execute();

        JsonNode rows = mapper.readTree(response.getContentAsString());
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).get("name").asText()).isEqualTo("Clinic One");
        assertThat(rows.get(0).get("badge").asText()).isEqualTo("Cardiology");
        assertThat(rows.get(0).get("type").asText()).isEqualTo("SPECIALIST");
        assertThat(rows.get(1).get("name").asText()).isEqualTo("Smith, Ava");
        assertThat(rows.get(1).get("badge").asText()).isEqualTo("Specialist");
        assertThat(rows.get(2).get("name").asText()).isEqualTo("Main Pharmacy (Toronto)");
        assertThat(rows.get(2).get("fax").asText()).isEqualTo("416-555-2000");
        assertThat(rows.get(2).get("type").asText()).isEqualTo("PHARMACY");
        assertThat(response.getContentType()).contains("application/json");
    }

    @Test
    void shouldCapCombinedResults_whenSpecialistsFillMostSlots() throws Exception {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < 19; i++) {
            rows.add(new Object[]{specialist("Smith", "Person " + i, "416-555-1000"), "Cardiology"});
        }
        when(specialists.searchSpecialistsWithService("clinic", 20)).thenReturn(rows);
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setName("Last Slot");
        pharmacy.setFax("416-555-2000");
        when(pharmacies.searchFaxablePharmacies("clinic", "", 1)).thenReturn(List.of(pharmacy));

        execute();

        assertThat(mapper.readTree(response.getContentAsString())).hasSize(20);
        verify(pharmacies).searchFaxablePharmacies("clinic", "", 1);
    }

    @Test
    void shouldDiscardPartialResults_whenPharmacyDirectoryFails() throws Exception {
        when(specialists.searchSpecialistsWithService("clinic", 20)).thenReturn(List.<Object[]>of(
                new Object[]{specialist("Smith", "Ava", "416-555-1000"), "Cardiology"}));
        when(pharmacies.searchFaxablePharmacies("clinic", "", 19))
                .thenThrow(new IllegalStateException("PRIVATE database detail"));

        try (LogCapture log = LogCapture.forLogger(FaxRecipientSearchController.class)) {
            execute();

            assertThat(log.messages()).singleElement().asString().contains("IllegalStateException").doesNotContain("PRIVATE");
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(mapper.readTree(response.getContentAsString())).isEmpty();
    }

    @Test
    void shouldIncludeProviderFax_whenProviderMatches() throws Exception {
        Provider provider = new Provider();
        provider.setLastName("Example");
        provider.setFirstName("Alex");
        when(providers.searchFaxRecipients("clinic", 20)).thenReturn(
                List.<Object[]>of(new Object[]{provider, " 416-555-0100 "}));

        execute();

        JsonNode rows = mapper.readTree(response.getContentAsString());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("name").asText()).isEqualTo("Example, Alex");
        assertThat(rows.get(0).get("fax").asText()).isEqualTo("416-555-0100");
        assertThat(rows.get(0).get("type").asText()).isEqualTo("PROVIDER");
        verify(pharmacies).searchFaxablePharmacies("clinic", "", 19);
    }

    /** The name is printed on the cover page. */
    @Test
    void shouldNameEverybody_whenTheDirectoryKeepsNoName() throws Exception {
        when(specialists.searchSpecialistsWithService("clinic", 20)).thenReturn(List.<Object[]>of(
                new Object[]{specialist("Smith", null, "416-555-1000"), null}));
        PharmacyInfo nameless = new PharmacyInfo();
        nameless.setFax("416-555-2000");
        when(pharmacies.searchFaxablePharmacies("clinic", "", 19)).thenReturn(List.of(nameless));

        execute();

        assertThat(mapper.readTree(response.getContentAsString())).isEqualTo(mapper.readTree("""
                [{"name": "Smith", "fax": "416-555-1000", "badge": "Specialist", "type": "SPECIALIST"},
                 {"name": "Unknown Pharmacy", "fax": "416-555-2000", "badge": "pharmacy", "type": "PHARMACY"}]"""));
    }

    @Test
    void shouldReturnUnavailable_whenProviderDirectoryFails() throws Exception {
        when(providers.searchFaxRecipients("clinic", 20)).thenThrow(new IllegalStateException());
        execute();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(mapper.readTree(response.getContentAsString())).isEmpty();
        verifyNoInteractions(pharmacies);
    }

    private void execute() throws Exception {
        response = pages.send(request);
    }

    private static ProfessionalSpecialist specialist(String lastName, String firstName, String fax) {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        specialist.setLastName(lastName);
        specialist.setFirstName(firstName);
        specialist.setFaxNumber(fax);
        return specialist;
    }
}
