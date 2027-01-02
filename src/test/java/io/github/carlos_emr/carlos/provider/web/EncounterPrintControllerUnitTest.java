/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.provider.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EncounterDao;
import io.github.carlos_emr.carlos.commn.model.Encounter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("One encounter of the older charts, and the ALPHA form for the printer")
class EncounterPrintControllerUnitTest {

    private static final int PATIENT = 101;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EncounterDao encounters = mock(EncounterDao.class);
    private final EncounterPrintViewModelAssembler assembler = mock(EncounterPrintViewModelAssembler.class);
    private final Encounter encounter = new Encounter();
    private final PageServletFixture pages = PageServletFixture.with(rights, EncounterPrintController.class,
            () -> new EncounterPrintController(encounters, rights, assembler));
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        encounter.setDemographicNo(PATIENT);
        when(encounters.find(41)).thenReturn(encounter);
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("r"), isNull())).thenReturn(true);
        when(assembler.assembleSingle(same(encounter), any(), any(), any(), any()))
                .thenReturn(mock(EncounterSingleViewModel.class));
        when(assembler.assemblePrint(same(encounter)))
                .thenReturn(mock(EncounterPrintViewModel.class));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private int ask(String address, String encounterNo) throws Exception {
        request = pages.signedIn("GET", address);
        if (encounterNo != null) {
            request.setParameter("encounter_no", encounterNo);
        }
        request.setParameter("demographic_no", "202");
        return pages.send(request).getStatus();
    }

    @ParameterizedTest
    @CsvSource({"/provider/ViewProviderEncounterSingle, providerencountersingle",
            "/provider/ViewProviderEncounterPrint, providerencounterprint"})
    void shouldShowTheEncounter_onlyToAReaderOfTheChartItIsStoredIn(String address, String page) throws Exception {
        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("101"))).thenReturn(true);
        assertThat(ask(address, "41")).isEqualTo(403);
        assertThat(request.getAttribute("authorizedEncounter")).isNull();
        assertThat(request.getAttribute("page")).isNull();

        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        assertThat(ask(address, "41")).isEqualTo(200);
        assertThat(request.getAttribute("authorizedEncounter")).isSameAs(encounter);
        assertThat(request.getAttribute("page")).isNotNull();
        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/" + page + ".jsp");
    }

    @ParameterizedTest
    @CsvSource({",400", "abc,400", "0,400", "-1,400", "42,404", "43,404"})
    void shouldRefuseTheRequest_withoutAnEncounterOfAPatient(String encounterNo, int status) throws Exception {
        when(encounters.find(43)).thenReturn(new Encounter());

        assertThat(ask("/provider/ViewProviderEncounterPrint", encounterNo)).isEqualTo(status);
        assertThat(ask("/provider/ViewProviderEncounterSingle", encounterNo)).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"/provider/ViewFormALPHAprint, formALPHAprint", "/provider/ViewFormALPHAprint1, formALPHAprint1"})
    void shouldShowTheEmptyForm_onlyWithTheRightToTheSchedule(String address, String page) throws Exception {
        assertThat(pages.send(pages.signedIn("GET", address)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/provider/" + page + ".jsp");

        when(rights.hasPrivilege(any(), eq("_appointment"), eq("r"), isNull())).thenReturn(false);
        assertThat(ask(address, null)).isEqualTo(403);
        verifyNoInteractions(encounters);
    }
}
