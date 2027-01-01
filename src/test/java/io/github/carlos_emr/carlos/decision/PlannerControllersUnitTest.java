/*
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
package io.github.carlos_emr.carlos.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DesAnnualReviewPlanDao;
import io.github.carlos_emr.carlos.commn.dao.DesapriskDao;
import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Who may open, save and print a plan, and who may change the lists that the whole clinic uses. */
@Tag("unit")
@Tag("decision")
@DisplayName("Controllers of the planners")
class PlannerControllersUnitTest {

    private static final String ANNUAL = "/decision/annualreview/";
    private static final String ANTENATAL = "/decision/antenatal/";
    private static final String CHECKLIST_EDITOR = ANTENATAL + "obarchecklistedit_99_12";
    private static final String RISK_EDITOR = ANTENATAL + "obarriskedit_99_12";
    private static final String XML = "<riskFactors/>";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DesAnnualReviewPlanDao annualPlans = mock(DesAnnualReviewPlanDao.class);
    private final DesapriskDao antenatalPlans = mock(DesapriskDao.class);
    private final AntenatalChecklistConfigService checklists = mock(AntenatalChecklistConfigService.class);
    private final AntenatalRiskConfigService riskLists = mock(AntenatalRiskConfigService.class);
    private final AnnualReviewViewModelAssembler annualViewModels = mock(AnnualReviewViewModelAssembler.class);
    private final AntenatalPlannerViewModelAssembler antenatalViewModels = mock(AntenatalPlannerViewModelAssembler.class);
    private final PlannerPlanPersister plans = new PlannerPlanPersister(antenatalPlans, annualPlans);
    private PageServletFixture annual;
    private PageServletFixture antenatal;
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void startServlets() throws Exception {
        when(annualViewModels.assemble(anyInt(), anyInt(), anyBoolean(), any()))
                .thenReturn(new AnnualReviewViewModel("4711", "9", "FAKE Patient", "F", "76",
                        List.of(), List.of(), null, List.of(), null));
        when(antenatalViewModels.assemble(anyInt(), anyInt(), anyBoolean(), any()))
                .thenReturn(new AntenatalPlannerViewModel("4711", "9", "FAKE Patient", "2026-10-08", true,
                        "[]", List.of(), null, List.of(), null));
        annual = PageServletFixture.with(rights, AnnualReviewController.class,
                () -> new AnnualReviewController(rights, plans, annualViewModels));
        antenatal = PageServletFixture.with(rights, AntenatalPlannerController.class,
                () -> new AntenatalPlannerController(rights, plans, checklists, riskLists, antenatalViewModels));
        audit = mockStatic(LogAction.class);
        grant("_form", "r", null);
        grant("_form", "w", null);
        grant("_form", "r", "4711");
        grant("_form", "w", "4711");
        when(rights.isAllowedAccessToPatientRecord(any(), eq(4711))).thenReturn(true);
    }

    @AfterEach
    void stopServlets() {
        audit.close();
        annual.close();
        antenatal.close();
    }

    private void grant(String object, String right, String patient) {
        when(rights.hasPrivilege(any(), eq(object), eq(right), patient == null ? isNull() : eq(patient))).thenReturn(true);
    }

    private void withdraw(String object, String right, String patient) {
        when(rights.hasPrivilege(any(), eq(object), eq(right), patient == null ? isNull() : eq(patient))).thenReturn(false);
    }

    private PageServletFixture pages(String address) {
        return address.startsWith(ANNUAL) ? annual : antenatal;
    }

    private MockHttpServletRequest signedIn(String method, String address) {
        MockHttpServletRequest request = pages(address).signedIn(method, address);
        request.setParameter("demographic_no", "4711");
        request.setParameter("formId", "9");
        return request;
    }

    private MockHttpServletResponse send(MockHttpServletRequest request) throws Exception {
        return pages(request.getServletPath()).send(request);
    }

    private void assertNothingStored() {
        verifyNoInteractions(annualPlans, antenatalPlans, checklists, riskLists);
        audit.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {ANNUAL + "annualreviewplanner", ANNUAL + "annualreviewplannerprint",
            ANTENATAL + "antenatalplanner", ANTENATAL + "antenatalplannerprint"})
    void shouldOpenThePlanOfThePatient_withTheRightToReadForms(String address) throws Exception {
        withdraw("_form", "w", null);
        withdraw("_form", "w", "4711");
        MockHttpServletRequest request = signedIn("GET", address);

        MockHttpServletResponse response = send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp" + address + ".jsp");
        assertThat(request.getAttribute("demographicNo")).isEqualTo(4711);
        assertThat(request.getAttribute("formId")).isEqualTo(9);
        assertThat(request.getAttribute("page")).isNotNull();
    }

    @ParameterizedTest
    @CsvSource({"GET, annualreview/annualreviewplanner", "GET, annualreview/annualreviewplannerprint",
            "POST, annualreview/annualreviewplannerSave", "POST, annualreview/annualreviewplannerSaveAndExit",
            "GET, antenatal/antenatalplanner", "GET, antenatal/antenatalplannerprint",
            "POST, antenatal/antenatalplannerSave", "POST, antenatal/antenatalplannerSaveAndExit"})
    void shouldRefuse_whenTheUserMayNotOpenThisPatient(String method, String page) throws Exception {
        MockHttpServletRequest closedRecord = signedIn(method, "/decision/" + page);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(4711))).thenReturn(false);
        assertThat(send(closedRecord).getStatus()).isEqualTo(403);

        when(rights.isAllowedAccessToPatientRecord(any(), eq(4711))).thenReturn(true);
        withdraw("_form", method.equals("GET") ? "r" : "w", "4711");
        MockHttpServletRequest noRight = signedIn(method, "/decision/" + page);
        assertThat(send(noRight).getStatus()).isEqualTo(403);
        assertNothingStored();
    }

    @ParameterizedTest
    @CsvSource({"GET, annualreview/annualreviewplanner", "POST, annualreview/annualreviewplannerSave",
            "GET, antenatal/antenatalplannerprint", "POST, antenatal/antenatalplannerSaveAndExit"})
    void shouldRefuse_withoutThePatientOrWithAnotherText(String method, String page) throws Exception {
        MockHttpServletRequest noPatient = signedIn(method, "/decision/" + page);
        noPatient.removeParameter("demographic_no");
        assertThat(send(noPatient).getStatus()).isEqualTo(400);

        MockHttpServletRequest text = signedIn(method, "/decision/" + page);
        text.setParameter("formId", "9 or 1");
        assertThat(send(text).getStatus()).isEqualTo(400);
        assertNothingStored();
    }

    @ParameterizedTest
    @CsvSource({"annualreview/annualreviewplanner, ' Save '", "annualreview/annualreviewplanner, Save and Exit",
            "antenatal/antenatalplanner, ' Save '", "antenatal/obarchecklistedit_99_12, ' Save '"})
    void shouldStoreNothing_atTheAddressOfThePage(String page, String submit) throws Exception {
        for (String method : new String[] {"GET", "POST"}) {
            MockHttpServletRequest request = signedIn(method, "/decision/" + page);
            request.setParameter("submit", submit);
            request.setParameter("checklist", XML);
            assertThat(send(request).getStatus()).as(method).isIn(400, 405);
        }
        assertNothingStored();
    }

    @ParameterizedTest
    @ValueSource(strings = {ANNUAL + "annualreviewplannerSave", ANNUAL + "annualreviewplannerSaveAndExit",
            ANNUAL + "SaveAnnualReviewChecklist", ANNUAL + "SaveAnnualReviewRisk",
            ANTENATAL + "antenatalplannerSave", ANTENATAL + "antenatalplannerSaveAndExit",
            ANTENATAL + "SaveAntenatalChecklistConfig", ANTENATAL + "SaveAntenatalRiskConfig"})
    void shouldRefuseToSave_withoutPostOrWithTheRightToReadOnly(String address) throws Exception {
        MockHttpServletResponse get = send(signedIn("GET", address));
        assertThat(get.getStatus()).isEqualTo(405);
        assertThat(get.getHeader("Allow")).isEqualTo("POST");

        withdraw("_form", "w", null);
        MockHttpServletRequest post = signedIn("POST", address);
        post.setParameter("checklist", XML);
        assertThat(send(post).getStatus()).isEqualTo(403);
        assertNothingStored();
    }

    @ParameterizedTest
    @CsvSource({"GET, annualreview/checklistedit", "GET, annualreview/riskedit",
            "POST, annualreview/SaveAnnualReviewChecklist", "POST, annualreview/SaveAnnualReviewRisk",
            "POST, antenatal/SaveAntenatalChecklistConfig", "POST, antenatal/SaveAntenatalRiskConfig"})
    void shouldRefuseTheListsOfTheClinic_whenTheUserIsNoAdministrator(String method, String page) throws Exception {
        MockHttpServletRequest request = signedIn(method, "/decision/" + page);
        request.setParameter("checklist", XML);

        assertThat(send(request).getStatus()).isEqualTo(403);
        assertNothingStored();
    }

    @Test
    void shouldLetMiscellaneousAdministratorsChangeTheRisks_butNotTheChecklist() throws Exception {
        grant("_admin.misc", "w", null);

        MockHttpServletRequest risks = signedIn("POST", ANTENATAL + "SaveAntenatalRiskConfig");
        risks.setParameter("checklist", XML);
        assertThat(send(risks).getRedirectedUrl()).isEqualTo("/carlos" + RISK_EDITOR + "?saved=true");
        verify(riskLists).save(XML);

        MockHttpServletRequest checklist = signedIn("POST", ANTENATAL + "SaveAntenatalChecklistConfig");
        checklist.setParameter("checklist", XML);
        assertThat(send(checklist).getStatus()).isEqualTo(403);
        verifyNoInteractions(checklists);
    }

    @ParameterizedTest
    @CsvSource({"SaveAntenatalChecklistConfig, " + LogConst.CON_ANTENATAL_CHECKLIST_CONFIG,
            "SaveAntenatalRiskConfig, " + LogConst.CON_ANTENATAL_RISK_CONFIG})
    void shouldAuditTheChangedList_afterItWasStored(String address, String content) throws Exception {
        grant("_admin", "w", null);
        MockHttpServletRequest request = signedIn("POST", ANTENATAL + address);
        request.setParameter("checklist", XML);
        LoggedInInfo.getLoggedInInfoFromSession(request).setIp("10.0.0.7");

        assertThat(send(request).getStatus()).isEqualTo(302);

        audit.verify(() -> LogAction.addLogSynchronous(eq("999998"), eq(LogConst.UPDATE), eq(content), isNull(),
                eq("10.0.0.7")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SaveAntenatalChecklistConfig", "SaveAntenatalRiskConfig"})
    void shouldGiveTheTextBack_whenTheListIsNotStored(String address) throws Exception {
        grant("_admin", "w", null);
        for (Exception failure : new Exception[] {new InvalidConfigurationException("FAKE sentence."),
                new IOException("/secret/directory is full")}) {
            doThrow(failure).when(checklists).save(anyString());
            doThrow(failure).when(riskLists).save(anyString());
            MockHttpServletRequest request = signedIn("POST", ANTENATAL + address);
            request.setParameter("checklist", XML);

            MockHttpServletResponse response = send(request);

            assertThat(response.getForwardedUrl()).isIn("/WEB-INF/jsp" + CHECKLIST_EDITOR + ".jsp", "/WEB-INF/jsp" + RISK_EDITOR + ".jsp");
            assertThat(request.getAttribute("xml")).isEqualTo(XML);
            assertThat(request.getAttribute("refusal")).isEqualTo(failure instanceof IOException
                    ? "The list could not be saved; the existing configuration was not changed." : "FAKE sentence.");
        }
        audit.verifyNoInteractions();
    }

    @ParameterizedTest
    @CsvSource({"SaveAnnualReviewChecklist, checklistedit", "SaveAnnualReviewRisk, riskedit"})
    void shouldKeepTheListOfAnotherAdministrator_whenTheEditorIsOutdated(String address, String editor) throws Exception {
        grant("_admin", "w", null);
        MockHttpServletRequest request = signedIn("POST", ANNUAL + address);
        request.setParameter("checklist", XML);

        MockHttpServletResponse response = send(request);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp" + ANNUAL + editor + ".jsp");
        assertThat(request.getAttribute("annualReviewXml")).isEqualTo(XML);
        assertThat(request.getAttribute("page")).isInstanceOf(AnnualReviewEditorViewModel.class);
        audit.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {CHECKLIST_EDITOR, RISK_EDITOR})
    void shouldExplainUtf8Requirement_whenAntenatalListIsNotUtf8(String address) throws Exception {
        try (MockedStatic<AntenatalConfigLocation> location = mockStatic(AntenatalConfigLocation.class)) {
            location.when(() -> AntenatalConfigLocation.readOnlyReason(anyString())).thenReturn(null);
            location.when(() -> AntenatalConfigLocation.read(anyString(), any()))
                    .thenThrow(new MalformedInputException(1));

            MockHttpServletRequest request = signedIn("GET", address);
            MockHttpServletResponse response = send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp" + address + ".jsp");
            assertThat(String.valueOf(request.getAttribute("readOnlyReason"))).contains("UTF-8");
            assertThat(request.getAttribute("xml")).isNull();
        }
    }
}
