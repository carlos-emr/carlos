/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prevention.web;

import java.sql.Date;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMedication;
import io.github.carlos_emr.carlos.commn.model.CVCMedicationLotNumber;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("fast")
@ExtendWith(MockInvocationReleaseExtension.class)
class VaccineCatalogueControllerUnitTest {
    private static final String VACCINES = "/prevention/FindVaccines";
    private static final String LOTS = "/prevention/FindVaccineLots";

    private final CanadianVaccineCatalogueManager catalogue = mock(CanadianVaccineCatalogueManager.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final VaccineCatalogueController controller = new VaccineCatalogueController(catalogue);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(security.hasPrivilege(any(), eq("_prevention"), eq(SecurityInfoManager.READ), any())).thenReturn(true);
        pages = PageServletFixture.with(security, VaccineCatalogueController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, String field, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        if (value != null) {
            request.setParameter(field, value);
        }
        return pages.send(request);
    }

    @Test
    void shouldReturnLotSearchContract_whenCatalogueMatches() throws Exception {
        CVCImmunization vaccine = new CVCImmunization();
        vaccine.setGeneric(false);
        vaccine.setDisplayName("Synthetic vaccine");
        vaccine.setSnomedConceptId("123456");
        vaccine.setParentConceptId("123450");
        CVCMedication medication = mock(CVCMedication.class);
        CVCMedicationLotNumber lot = mock(CVCMedicationLotNumber.class);
        when(lot.getMedication()).thenReturn(medication);
        when(medication.getSnomedCode()).thenReturn("123456");
        when(catalogue.findByLotNumber(any(), eq("DEMO123"))).thenReturn(lot);
        when(catalogue.query(eq("DEMO"), eq(true), eq(true), eq(true), eq(false), any())).thenAnswer(call -> {
            ((StringBuilder) call.getArgument(5)).append("DEMO123");
            return List.of(vaccine);
        });
        MockHttpServletResponse response = send("POST", VACCINES, "query", "DEMO");
        JsonNode result = new ObjectMapper().readTree(response.getContentAsString()).get("results").get(0);
        assertThat(result.get("name").asText()).isEqualTo("Synthetic vaccine");
        assertThat(result.get("lotNumber").asText()).isEqualTo("DEMO123");
        assertThat(result.get("snomedId").asText()).isEqualTo("123456");
        assertThat(result.get("genericSnomedId").asText()).isEqualTo("123450");
        assertThat(result.get("generic").asBoolean()).isFalse();
        assertThat(response.getContentType()).contains("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void shouldKeepLotBoundToItsVaccine_whenBrandAndLotSearchesOverlap() throws Exception {
        CVCImmunization brand = new CVCImmunization();
        brand.setGeneric(false);
        brand.setSnomedConceptId("111111");
        brand.setDisplayName("DEMO brand");
        CVCImmunization generic = new CVCImmunization();
        generic.setGeneric(true);
        generic.setSnomedConceptId("222222");
        generic.setDisplayName("DEMO generic");
        CVCMedication medication = mock(CVCMedication.class);
        CVCMedicationLotNumber lot = mock(CVCMedicationLotNumber.class);
        when(lot.getMedication()).thenReturn(medication);
        when(medication.getSnomedCode()).thenReturn("222222");
        when(catalogue.findByLotNumber(any(), eq("DEMO123"))).thenReturn(lot);
        when(catalogue.query(eq("DEMO"), eq(true), eq(true), eq(true), eq(false), any())).thenAnswer(call -> {
            ((StringBuilder) call.getArgument(5)).append("DEMO123");
            return List.of(brand, generic);
        });
        MockHttpServletResponse response = send("POST", VACCINES, "query", "DEMO");
        JsonNode results = new ObjectMapper().readTree(response.getContentAsString()).get("results");
        assertThat(results.size()).isEqualTo(2);
        assertThat(results.get(0).get("name").asText()).isEqualTo("DEMO brand");
        assertThat(results.get(0).get("lotNumber").asText()).isEmpty();
        assertThat(results.get(1).get("genericSnomedId").asText()).isEqualTo("222222");
        assertThat(results.get(1).get("lotNumber").asText()).isEqualTo("DEMO123");
    }

    @Test
    void shouldPreserveMissingExpiry_whenReturningVaccineLots() throws Exception {
        CVCMedication medication = mock(CVCMedication.class);
        Date expiry = Date.valueOf("2027-01-01");
        CVCMedicationLotNumber dated = new CVCMedicationLotNumber(null, "A-DATED", expiry);
        CVCMedicationLotNumber undated = new CVCMedicationLotNumber(null, "B-UNDATED", null);
        when(medication.getLotNumberList()).thenReturn(Set.of(undated, dated));
        when(catalogue.getMedicationBySnomedConceptId("123456")).thenReturn(medication);
        MockHttpServletResponse response = send("POST", LOTS, "snomedConceptId", "123456");
        JsonNode lots = new ObjectMapper().readTree(response.getContentAsString());
        assertThat(lots.size()).isEqualTo(2);
        assertThat(lots.get(0).get("expiryDate").get("time").asLong()).isEqualTo(expiry.getTime());
        assertThat(lots.get(0).get("expiryDate").get("date").asText()).isEqualTo("2027-01-01");
        assertThat(lots.get(1).get("expiryDate").isNull()).isTrue();
    }

    @Test
    void shouldReturnEmptyLots_whenVaccineIsNotInCatalogue() throws Exception {
        MockHttpServletResponse response = send("POST", LOTS, "snomedConceptId", "123456");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("[]");
    }

    @Test
    void shouldNeedTheRightToReadPreventions_always() {
        DeclaredRights.assertNeeds(controller, "findVaccines", SecurityInfoManager.READ, "_prevention");
        DeclaredRights.assertNeeds(controller, "findVaccineLots", SecurityInfoManager.READ, "_prevention");
    }

    @ParameterizedTest
    @ValueSource(strings = {VACCINES, LOTS})
    void shouldRejectLookup_whenRequestUsesGet(String address) throws Exception {
        MockHttpServletResponse response = send("GET", address, "query", "DEMO");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(catalogue);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"a", "  a  "})
    void shouldRejectUnboundedSearch_whenQueryIsTooShort(String query) throws Exception {
        assertRefused(send("POST", VACCINES, "query", query));
    }

    @Test
    void shouldRejectSearch_whenQueryIsTooLong() throws Exception {
        assertRefused(send("POST", VACCINES, "query", "a".repeat(101)));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "1 or 1", "1234567890123456789"})
    void shouldRejectLookup_whenTheConceptIsNoNumber(String concept) throws Exception {
        assertRefused(send("POST", LOTS, "snomedConceptId", concept));
    }

    private void assertRefused(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).contains("application/json");
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).get("error").asText()).isNotBlank();
        verifyNoInteractions(catalogue);
    }
}
