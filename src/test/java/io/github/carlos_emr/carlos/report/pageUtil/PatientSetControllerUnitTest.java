/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.service.PatientSetService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("report")
class PatientSetControllerUnitTest {

    private static final String CREATE = "/report/CreateDemographicSet";
    private static final String EDIT = "/report/DemographicSetEdit";
    private static final String NOT_ELIGIBLE = "/report/SetEligibility";
    private static final String REMOVE = "/report/DemographicSetRemovePatients";
    private static final String SETS_OF_PATIENT = "/demographic/ViewDemographicCohort";
    private static final String ADD_ON_PAGE = "/demographic/DemographicCohortAddPatient";
    private static final String ADD = "/demographic/ViewAddDemoToPatientSet";

    private final DemographicSetsDao sets = mock(DemographicSetsDao.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final SecurityInfoManager.PrivilegeSnapshot patientRights = mock(SecurityInfoManager.PrivilegeSnapshot.class);
    private final ReportCohortAccessResolver cohortAccessResolver = new ReportCohortAccessResolver(
            rights, mock(ProviderDataDao.class), mock(DemographicDao.class), mock(SiteDao.class), () -> false);
    private final PatientSetController controller = new PatientSetController(
            new PatientSetService(sets, patients), patients, rights, cohortAccessResolver);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(rights.readOnlySnapshot(any(), anyCollection())).thenReturn(patientRights);
        when(patientRights.isAllowedAccessToPatientRecord(anyInt())).thenReturn(true);
        when(patientRights.hasPrivilege(eq("_demographic"), eq("r"), any())).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE-Pat");
        patient.setLastName("FAKE-Smith");
        when(patients.getDemographic(any(), eq("41"))).thenReturn(patient);
        when(sets.findSetNames()).thenReturn(List.of("FAKE set", "FAKE other"));
        pages = PageServletFixture.with(rights, PatientSetController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"create,_report,w", "showMembers,_report,r", "markNotEligible,_report,w", "remove,_report,w",
            "showSetsOfPatient,_demographic,w", "addToSetOfPage,_demographic,w", "addToSet,_demographic,w"})
    void shouldNeedTheRight_ofItsPage(String handler, String object, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, object);
    }

    @ParameterizedTest
    @ValueSource(strings = {CREATE, NOT_ELIGIBLE, REMOVE, ADD_ON_PAGE, ADD})
    void shouldChangeNothing_forGet(String address) throws Exception {
        MockHttpServletResponse response = pages.send(sent("GET", address, "setName", "FAKE set", "patientSet", "FAKE set",
                "demoNo", "41", "demographic_no", "41"));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(sets);
    }

    @Test
    void shouldStoreThePatients_underTheName() throws Exception {
        MockHttpServletRequest request = sent("POST", CREATE, "setName", "FAKE set");
        request.setParameter("demoNo", "41", "43");
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getRedirectedUrl()).endsWith("/oscarReport/ViewReportDemographicReport");
        verify(sets).addActiveMembers("FAKE set", List.of(41, 43));
    }

    @Test
    void shouldRefuseMoreThanTenThousandPatients_forOneSet() throws Exception {
        MockHttpServletRequest request = sent("POST", CREATE, "setName", "FAKE set");
        request.setParameter("demoNo", Collections.nCopies(10_001, "41").toArray(String[]::new));

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(sets);

        request.setParameter("demoNo", Collections.nCopies(10_000, "41").toArray(String[]::new));
        assertThat(pages.send(request).getStatus()).isEqualTo(302);
    }

    @ParameterizedTest
    @ValueSource(strings = {"x", "", "41,42"})
    void shouldRefuseAPatient_thatIsNoNumber(String patient) throws Exception {
        assertThat(pages.send(sent("POST", CREATE, "setName", "FAKE set", "demoNo", patient)).getStatus()).isEqualTo(400);
        assertThat(pages.send(sent("POST", CREATE, "setName", "FAKE set")).getStatus()).isEqualTo(400);

        verifyNoInteractions(sets);
    }

    /** The column holds 20 characters. */
    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "FAKE set of 21 letter"})
    void shouldNotStoreASet_withoutAUsableName(String name) throws Exception {
        assertThat(pages.send(sent("POST", CREATE, "setName", name, "demoNo", "41")).getStatus()).isEqualTo(400);
        assertThat(pages.send(sent("POST", ADD, "patientSet", name, "demoNo", "41")).getStatus()).isEqualTo(400);

        verifyNoInteractions(sets);
    }

    @Test
    void shouldShowTheMembers_ofTheChosenSet() throws Exception {
        when(sets.findBySetName("FAKE set")).thenReturn(List.of(stored(41, null), stored(42, "1")));
        MockHttpServletRequest request = sent("POST", EDIT, "patientSet", "FAKE set");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/demographicSetEdit.jsp");

        assertThat(request.getAttribute("setNames")).isEqualTo(List.of("FAKE set", "FAKE other"));
        assertThat(request.getAttribute("members")).asInstanceOf(list(PatientSetService.Member.class))
                .extracting(PatientSetService.Member::demographicNo, PatientSetService.Member::eligible, member -> member.patient() == null)
                .containsExactly(tuple(41, true, false), tuple(42, false, true));
    }

    @Test
    void shouldMarkTheTickedPatients_asNotEligible() throws Exception {
        MockHttpServletRequest request = sent("POST", NOT_ELIGIBLE, "setName", "FAKE set");
        request.setParameter("demoNo", "41", "42");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/demographicSetEdit.jsp");

        verify(sets).markNotEligible("FAKE set", List.of(41, 42));
        verify(sets, never()).archiveMembers(any(), any());
        assertThat(request.getAttribute("members")).isNull();
    }

    @Test
    void shouldTakeTheTickedPatients_outOfTheSet() throws Exception {
        assertThat(pages.send(sent("POST", REMOVE, "setName", "FAKE set", "demoNo", "41")).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/oscarReport/demographicSetEdit.jsp");

        verify(sets).archiveMembers("FAKE set", List.of(41));
        verify(sets, never()).markNotEligible(any(), any());
    }

    /** The first patient is allowed: nothing may be stored for this one either. */
    @ParameterizedTest
    @ValueSource(strings = {NOT_ELIGIBLE, REMOVE})
    void shouldChangeNothing_whenTheRecordOfOnePatientIsClosed(String address) throws Exception {
        when(patientRights.isAllowedAccessToPatientRecord(42)).thenReturn(false);

        assertRefusedForTwoPatients(address);
    }

    @ParameterizedTest
    @ValueSource(strings = {NOT_ELIGIBLE, REMOVE})
    void shouldChangeNothing_whenTheUserMayNotReadOnePatient(String address) throws Exception {
        when(patientRights.hasPrivilege("_demographic", "r", "42")).thenReturn(false);

        assertRefusedForTwoPatients(address);
    }

    @ParameterizedTest
    @ValueSource(strings = {NOT_ELIGIBLE, REMOVE})
    void shouldChangeNothing_whenTheRightToReportsIsTakenAwayForOnePatient(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_report"), eq("w"), eq("42"))).thenReturn(false);

        assertRefusedForTwoPatients(address);
    }

    @ParameterizedTest
    @ValueSource(strings = {NOT_ELIGIBLE, REMOVE})
    void shouldChangeNothing_forANumberThatIsNoPatient(String address) throws Exception {
        assertThat(pages.send(sent("POST", address, "setName", "FAKE set", "demoNo", "0")).getStatus()).isEqualTo(403);
        assertThat(pages.send(sent("POST", address, "setName", "FAKE set", "demoNo", "x")).getStatus()).isEqualTo(400);

        verifyNoInteractions(sets);
    }

    private void assertRefusedForTwoPatients(String address) throws Exception {
        MockHttpServletRequest request = sent("POST", address, "setName", "FAKE set");
        request.setParameter("demoNo", "41", "42");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(sets);
    }

    @ParameterizedTest
    @ValueSource(strings = {NOT_ELIGIBLE, REMOVE})
    void shouldShowThePageAgain_whenNobodyIsTicked(String address) throws Exception {
        assertThat(pages.send(sent("POST", address, "setName", "FAKE set")).getStatus()).isEqualTo(200);

        verify(sets).findSetNames();
        verifyNoMoreInteractions(sets);
    }

    @Test
    void shouldShowTheSetsOfThePatient_andAllOthers() throws Exception {
        when(sets.findSetNamesByDemographicNo(41)).thenReturn(List.of("FAKE set"));
        MockHttpServletRequest request = sent("GET", SETS_OF_PATIENT, "demographic_no", "41");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/demographicCohort.jsp");

        assertThat(request.getAttribute("currentSets")).isEqualTo(List.of("FAKE set"));
        assertThat(request.getAttribute("setNames")).isEqualTo(List.of("FAKE set", "FAKE other"));
    }

    @ParameterizedTest
    @CsvSource({"demographic_no,x", "patient,41"})
    void shouldRefuseThePage_withoutThePatientNumber(String name, String value) throws Exception {
        assertThat(pages.send(sent("GET", SETS_OF_PATIENT, name, value)).getStatus()).isEqualTo(400);
    }

    @Test
    void shouldNotTakeTheNameOfASet_onTheAddressOfThePage() throws Exception {
        assertThat(pages.send(sent("GET", SETS_OF_PATIENT, "demographic_no", "41", "setName", "FAKE set")).getStatus()).isEqualTo(400);

        verifyNoInteractions(sets);
    }

    @Test
    void shouldSayWhoIsSaved_afterAddingThePatient() throws Exception {
        MockHttpServletRequest request = sent("POST", ADD_ON_PAGE, "demographic_no", "41", "setName", "FAKE set");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/demographic/demographicCohort.jsp");

        verify(sets).addActiveMembers("FAKE set", List.of(41));
        assertThat(request.getAttribute("savedSet")).isEqualTo("FAKE set");
        assertThat(request.getAttribute("savedPatient")).extracting("lastName").isEqualTo("FAKE-Smith");
    }

    @Test
    void shouldOnlyShowThePageAgain_withoutANewName() throws Exception {
        MockHttpServletRequest request = sent("POST", ADD_ON_PAGE, "demographic_no", "41", "setName", " ");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        assertThat(request.getAttribute("savedSet")).isNull();
        verify(sets).findSetNamesByDemographicNo(41);
        verify(sets).findSetNames();
        verifyNoMoreInteractions(sets);
    }

    @Test
    void shouldStoreNothing_forAPatientWhoDoesNotExist() throws Exception {
        assertThat(pages.send(sent("POST", ADD_ON_PAGE, "demographic_no", "404", "setName", "FAKE set")).getStatus()).isEqualTo(404);

        verifyNoInteractions(sets);
    }

    @Test
    void shouldCloseTheWindow_afterAddingThePatient() throws Exception {
        assertThat(pages.send(sent("POST", ADD, "demoNo", "41", "patientSet", "FAKE set")).getRedirectedUrl())
                .isEqualTo("/carlos/close.html");

        verify(sets).addActiveMembers("FAKE set", List.of(41));
    }

    private MockHttpServletRequest sent(String method, String address, String... fields) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int field = 0; field < fields.length; field += 2) {
            request.setParameter(fields[field], fields[field + 1]);
        }
        return request;
    }

    private static DemographicSets stored(int demographicNo, String eligibility) {
        DemographicSets member = new DemographicSets();
        member.setDemographicNo(demographicNo);
        member.setEligibility(eligibility);
        member.setArchive("0");
        return member;
    }
}
