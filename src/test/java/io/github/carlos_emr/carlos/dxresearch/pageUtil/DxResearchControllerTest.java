/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.IchppccodeDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.Ichppccode;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Disease registry: adding diagnoses")
@Tag("unit")
@Tag("dxresearch")
class DxResearchControllerTest extends CarlosUnitTestBase {

    private static final String ADD = "/oscarResearch/oscarDxResearch/dxResearch";
    private static final String ADD_FROM_QUICK_CODE_LIST = "/oscarResearch/oscarDxResearch/dxResearchAddFromQuickCodeList";
    private static final String PAGE = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearch.jsp";

    private SecurityInfoManager rights;
    private DxresearchDAO registry;
    private Icd9Dao icd9;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        registry = createAndRegisterMock(DxresearchDAO.class);
        icd9 = createAndRegisterMock(Icd9Dao.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(icd9.findByCode("401")).thenReturn(new Icd9());
        when(icd9.findByCode("250")).thenReturn(new Icd9());
        pages = PageServletFixture.withRegisteredMocks(DxResearchController.class);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    /** What the registry page of patient 12345 sends for up to five typed ICD-9 codes. */
    private MockHttpServletRequest typed(String... codes) {
        MockHttpServletRequest request = pages.signedIn("POST", ADD);
        request.setParameter("demographicNo", "12345");
        request.setParameter("providerNo", "999998");
        request.setParameter("selectedCodingSystem", "icd9");
        request.setParameter("forward", "");
        for (int i = 0; i < 5; i++) {
            request.setParameter("xml_research" + (i + 1), i < codes.length ? codes[i] : "");
        }
        return request;
    }

    /** What the Ontario billing review of patient 12345 sends. */
    private MockHttpServletRequest ticked(String... diagnoses) {
        MockHttpServletRequest request = pages.signedIn("POST", ADD_FROM_QUICK_CODE_LIST);
        request.setParameter("demographicNo", "12345");
        request.setParameter("xml_research", diagnoses);
        return request;
    }

    private List<Dxresearch> added() {
        ArgumentCaptor<Dxresearch> diagnoses = ArgumentCaptor.forClass(Dxresearch.class);
        verify(registry, atLeastOnce()).persist(diagnoses.capture());
        return diagnoses.getAllValues();
    }

    @ParameterizedTest
    @ValueSource(strings = {ADD, ADD_FROM_QUICK_CODE_LIST})
    @DisplayName("should send 405 on GET")
    void shouldSend405_onGet(String address) throws Exception {
        MockHttpServletRequest request = typed("401");
        request.setMethod("GET");
        request.setServletPath(address);
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + address);

        assertThat(pages.send(request).getStatus()).isEqualTo(405);
        verifyNoInteractions(registry);
    }

    /** A registry selection sends one intact system/code pair per checked box and no numbered fields. */
    private MockHttpServletRequest checked(String... entries) {
        MockHttpServletRequest request = pages.signedIn("POST", ADD);
        request.setParameter("demographicNo", "12345");
        request.setParameter("providerNo", "101");
        request.setParameter("selectedCodingSystem", "icd9");
        request.setParameter("forward", "");
        request.setParameter("xml_research", entries);
        return request;
    }

    @Test
    void shouldAddEveryCheckedDiagnosisAndReturnToTheRegistry_whenNumberedFieldsAreAbsent() throws Exception {
        doAnswer(saved -> {
            Dxresearch entry = saved.getArgument(0);
            entry.setDxresearchNo("401".equals(entry.getDxresearchCode()) ? 501 : 502);
            return null;
        }).when(registry).persist(any());

        var response = pages.send(checked("icd9,401", "icd9,250"));

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/oscarResearch/dxresearch/setupDxResearch?demographicNo=12345&providerNo=101");
        assertThat(added()).extracting(Dxresearch::getDemographicNo, Dxresearch::getCodingSystem,
                        Dxresearch::getDxresearchCode, Dxresearch::getStatus, Dxresearch::getProviderNo)
                .containsExactly(tuple(12345, "icd9", "401", 'A', "999998"), tuple(12345, "icd9", "250", 'A', "999998"));
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.ADD, "DX", "501", "127.0.0.1", "12345"));
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.ADD, "DX", "502", "127.0.0.1", "12345"));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldKeepASingleCheckedPairTogether_andPreferItToTypedCodes() throws Exception {
        when(createAndRegisterMock(IchppccodeDao.class).findByCode("K86")).thenReturn(new Ichppccode());
        MockHttpServletRequest request = typed("401");
        request.setParameter("xml_research", "ichppccode,K86");

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        assertThat(added()).extracting(Dxresearch::getCodingSystem, Dxresearch::getDxresearchCode)
                .containsExactly(tuple("ichppccode", "K86"));
    }

    @Test
    void shouldUseOnlyTheClickedQuickListCode_whenCheckedEntriesAreAlsoPresent() throws Exception {
        MockHttpServletRequest request = checked("icd9,250");
        request.setParameter("forward", "401");

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        assertThat(added()).extracting(Dxresearch::getDxresearchCode).containsExactly("401");
    }

    @ParameterizedTest
    @ValueSource(strings = {"icd9,", "icd9", ",401", " ,401", "icd9,\t", "icd9,401,", "icd9,401,250", ",", "FAKE"})
    void shouldRejectAnIncompleteCheckedPair_beforeWritingAnyDiagnosis(String incomplete) throws Exception {
        for (MockHttpServletRequest request : List.of(checked("icd9,401", incomplete), ticked("icd9,401", incomplete))) {
            assertThat(pages.send(request).getStatus()).isEqualTo(400);
        }

        verifyNoInteractions(registry);
    }

    @Test
    void shouldIgnoreAnIncompleteCheckedPair_whenACodeWasClicked() throws Exception {
        MockHttpServletRequest request = checked("icd9,");
        request.setParameter("forward", "401");

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        assertThat(added()).extracting(Dxresearch::getDxresearchCode).containsExactly("401");
    }

    @Test
    void shouldAddNothing_withoutATickedDiagnosis() throws Exception {
        MockHttpServletRequest request = ticked("");
        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        request.removeParameter("xml_research");
        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(registry);
    }

    @Test
    void shouldReportAnUnknownCodingSystemAndKeepOtherValidSelections() throws Exception {
        MockHttpServletRequest request = checked("no-such-system,401", "icd9,250");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("actionErrors")).asInstanceOf(LIST)
                .containsExactly("401 is an invalid no-such-system code");
        assertThat(added()).extracting(Dxresearch::getCodingSystem, Dxresearch::getDxresearchCode)
                .containsExactly(tuple("icd9", "250"));
    }

    @Test
    void shouldAcceptASingleTypedCode_whenUnusedFieldsAreOmitted() throws Exception {
        MockHttpServletRequest request = typed("250");
        for (String omitted : List.of("forward", "xml_research2", "xml_research3", "xml_research4", "xml_research5")) {
            request.removeParameter(omitted);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        assertThat(added()).extracting(Dxresearch::getDxresearchCode).containsExactly("250");
    }

    @Test
    void shouldAddEveryTypedCode_forThePatientOfTheForm() throws Exception {
        MockHttpServletResponse response = pages.send(typed("401", "", "250"));

        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/oscarResearch/dxresearch/setupDxResearch?demographicNo=12345&providerNo=999998");
        assertThat(added()).extracting(Dxresearch::getDemographicNo, Dxresearch::getCodingSystem,
                        Dxresearch::getDxresearchCode, Dxresearch::getStatus, Dxresearch::getProviderNo)
                .containsExactly(tuple(12345, "icd9", "401", 'A', "999998"), tuple(12345, "icd9", "250", 'A', "999998"));
    }

    @Test
    void shouldAddOnlyTheClickedCode_fromTheQuickListOfTheRegistry() throws Exception {
        MockHttpServletRequest request = typed("250");
        request.setParameter("forward", "401");

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        assertThat(added()).extracting(Dxresearch::getDxresearchCode).containsExactly("401");
    }

    @Test
    void shouldAddEachTickedDiagnosisInItsOwnCodingSystem_fromTheQuickCodeList() throws Exception {
        when(createAndRegisterMock(IchppccodeDao.class).findByCode("K86")).thenReturn(new Ichppccode());

        MockHttpServletResponse response = pages.send(ticked("icd9,401", "ichppccode,K86"));

        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/oscarResearch/oscarDxResearch/ViewQuickCodeList?demographicNo=12345");
        assertThat(added()).extracting(Dxresearch::getCodingSystem, Dxresearch::getDxresearchCode)
                .containsExactly(tuple("icd9", "401"), tuple("ichppccode", "K86"));
    }

    @Test
    @DisplayName("should return failure and expose action errors when code validation fails")
    void shouldReturnFailureAndExposeActionErrors_whenCodeValidationFails() throws Exception {
        MockHttpServletRequest request = typed("NOT-A-REAL-CODE", "401");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("actionErrors")).asInstanceOf(LIST)
                .containsExactly("NOT-A-REAL-CODE is an invalid icd9 code");
        assertThat(added()).extracting(Dxresearch::getDxresearchCode).containsExactly("401");
    }

    /** The patient's Audit Information page selects log rows by patient number. */
    @Test
    @DisplayName("should log an added diagnosis with the patient's number")
    void shouldLogThePatient_whenADiagnosisIsAdded() throws Exception {
        doAnswer(saved -> {
            saved.<Dxresearch>getArgument(0).setDxresearchNo(501);
            return null;
        }).when(registry).persist(any());

        pages.send(typed("250"));

        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.ADD, "DX", "501", "127.0.0.1", "12345"));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("should log a re-activated diagnosis with the patient's number")
    void shouldLogThePatient_whenADiagnosisIsReactivated() throws Exception {
        Dxresearch resolved = new Dxresearch();
        resolved.setDxresearchNo(502);
        resolved.setDemographicNo(12345);
        resolved.setStatus('C');
        when(registry.findByDemographicNoResearchCodeAndCodingSystem(12345, "250", "icd9")).thenReturn(List.of(resolved));

        pages.send(typed("250"));

        assertThat(resolved.getStatus()).isEqualTo('A');
        verify(registry).save(resolved);
        verify(registry, never()).persist(any());
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.UPDATE, "DX", "502", "127.0.0.1", "12345"));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldReRenderTheFormsOwnPatient_whenAnotherWindowOpenedARegistryLast() throws Exception {
        // The page with the message holds the hidden patient field that the next submission writes to (#4673).
        MockHttpServletRequest request = typed("NOT-A-REAL-CODE");
        request.getSession().setAttribute("demographicNo", "67890");
        request.getSession().setAttribute("allDiagnostics", "patient 67890's diagnoses");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("demographicNo")).isEqualTo("12345");
        assertThat(request.getAttribute("allDiagnostics")).isInstanceOf(dxResearchBeanHandler.class);
        assertThat(request.getAttribute("providerNo")).isEqualTo("999998");
        verify(registry, never()).persist(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "2147483647", "0000012345"})
    void shouldKeepAuthorizedPatient_whenValidIdentifierUsesTenDigits(String patient) throws Exception {
        String canonicalPatient = Integer.toString(Integer.parseInt(patient));
        MockHttpServletRequest request = typed("NOT-A-REAL-CODE");
        request.setParameter("demographicNo", patient);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        verify(rights).hasPrivilege(any(), eq("_dxresearch"), eq("w"), eq(canonicalPatient));
        verify(rights).hasPrivilege(any(), eq("_demographic"), eq("r"), eq(canonicalPatient));
        verify(registry).findByDemographicNoResearchCodeAndCodingSystem(Integer.valueOf(canonicalPatient), "NOT-A-REAL-CODE", "icd9");
        assertThat(request.getAttribute("demographicNo")).isEqualTo(canonicalPatient);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "2147483648", "99999999999", "-1", "1.0", "12345<script>"})
    void shouldRejectPatient_beforeRegistryAccessForInvalidIdentifier(String patient) throws Exception {
        for (MockHttpServletRequest request : List.of(typed("401"), ticked("icd9,401"))) {
            request.setParameter("demographicNo", patient);

            assertThat(pages.send(request).getStatus()).isEqualTo(400);
            assertThat(request.getAttribute("demographicNo")).isNull();
        }
        verifyNoInteractions(registry, icd9);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_dxresearch", "_demographic"})
    void shouldDenyMutation_whenPatientPrivilegeIsMissing(String object) throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq("_dxresearch".equals(object) ? "w" : "r"), eq("12345"))).thenReturn(false);

        assertRefused();
    }

    @Test
    void shouldDenyMutationWithSecurityRefusal_whenRegistryModuleWritePrivilegeIsMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_dxresearch"), eq("w"), (String) eq(null))).thenReturn(false);

        assertRefused();
    }

    @Test
    void shouldDenyMutation_whenPatientRecordIsRestricted() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(12345))).thenReturn(false);

        assertRefused();
    }

    /** The question whether the user may do this comes first, also for a form with a malformed pair. */
    private void assertRefused() throws Exception {
        MockHttpServletRequest nothingTicked = ticked("");
        nothingTicked.removeParameter("xml_research");
        for (MockHttpServletRequest request : List.of(typed("401"), ticked("icd9,401"), checked("icd9,"), ticked("icd9,"),
                nothingTicked)) {
            assertThat(pages.send(request).getStatus()).isEqualTo(403);
            assertThat(request.getAttribute("demographicNo")).isNull();
        }
        verifyNoInteractions(registry, icd9);
    }
}
