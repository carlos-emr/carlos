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

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.dxresearch.service.DxQuickListService;
import io.github.carlos_emr.carlos.dxresearch.service.DxRegistryService;
import io.github.carlos_emr.carlos.dxresearch.service.DxRegistryService.Result;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Disease registry page")
@Tag("unit")
@Tag("dxresearch")
class DxResearchControllerTest extends CarlosUnitTestBase {

    private static final String SHOW = "/oscarResearch/oscarDxResearch/setupDxResearch";
    private static final String ADD = "/oscarResearch/oscarDxResearch/dxResearch";
    private static final String ADD_FROM_QUICK_CODE_LIST = "/oscarResearch/oscarDxResearch/dxResearchAddFromQuickCodeList";
    private static final String UPDATE = "/oscarResearch/oscarDxResearch/dxResearchUpdate";
    private static final String PAGE = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearch.jsp";
    private static final int PATIENT = 12345;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DxRegistryService registry = mock(DxRegistryService.class);
    private final DxQuickListService quickListService = mock(DxQuickListService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private QuickListDao quickLists;
    private DxResearchController controller;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(registry.add(any(), anyInt(), anyString(), anyString())).thenReturn(true);
        when(registry.change(any(), anyInt(), anyInt(), anyString(), anyString())).thenReturn(Result.SAVED);
        DxresearchDAO dxresearchDao = createAndRegisterMock(DxresearchDAO.class);
        quickLists = createAndRegisterMock(QuickListDao.class);
        DemographicManager demographicManager = createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(SecObjPrivilegeDao.class);
        DxResearchViewModelAssembler assembler = new DxResearchViewModelAssembler(
                dxresearchDao, quickLists, demographicManager, rights);
        controller = new DxResearchController(rights, registry, quickListService, quickLists, assembler);
        pages = PageServletFixture.with(rights, DxResearchController.class, () -> controller);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    /** What the pages send to an address for patient 12345: code 401 to add, or diagnosis 11 to resolve. */
    private MockHttpServletRequest request(String address) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setParameter("demographicNo", "12345");
        switch (address) {
            case ADD_FROM_QUICK_CODE_LIST -> request.setParameter("xml_research", "icd9,401");
            case ADD -> typed(request, "401");
            case UPDATE -> {
                request.setParameter("did", "11");
                request.setParameter("status", "C");
                request.setParameter("startdate", "");
            }
            default -> request.setMethod("GET");
        }
        return request;
    }

    /** The registry page has five fields for codes. */
    private static void typed(MockHttpServletRequest request, String... codes) {
        request.setParameter("selectedCodingSystem", "icd9");
        request.setParameter("forward", "");
        for (int i = 0; i < 5; i++) {
            request.setParameter("xml_research" + (i + 1), i < codes.length ? codes[i] : "");
        }
    }

    private void verifyAdded(String codingSystem, String code) {
        verify(registry).add(any(LoggedInInfo.class), eq(PATIENT), eq(codingSystem), eq(code));
    }

    /** A registry selection sends one intact system/code pair per checked box and no numbered fields. */
    private MockHttpServletRequest checked(String... entries) {
        MockHttpServletRequest request = request(ADD);
        for (int i = 1; i <= 5; i++) {
            request.removeParameter("xml_research" + i);
        }
        request.setParameter("providerNo", "101");
        request.setParameter("xml_research", entries);
        return request;
    }

    @Test
    void shouldAddEveryCheckedDiagnosisAndReturnToTheRegistry_whenNumberedFieldsAreAbsent() throws Exception {
        assertThat(pages.send(checked("icd9,401", "icd9,250")).getRedirectedUrl())
                .isEqualTo("/carlos/oscarResearch/dxresearch/setupDxResearch?demographicNo=12345&providerNo=101");

        verifyAdded("icd9", "401");
        verifyAdded("icd9", "250");
        verifyNoMoreInteractions(registry);
    }

    /** One value that holds a comma stays one pair, and does not become a list of a system and a code. */
    @Test
    void shouldKeepASingleCheckedPairTogether_andPreferItToTypedCodes() throws Exception {
        MockHttpServletRequest request = request(ADD);
        request.setParameter("xml_research", "ichppccode,K86");

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        verifyAdded("ichppccode", "K86");
        verifyNoMoreInteractions(registry);
    }

    @Test
    void shouldAddASingleTickedPair_fromTheQuickCodeList() throws Exception {
        assertThat(pages.send(request(ADD_FROM_QUICK_CODE_LIST)).getStatus()).isEqualTo(302);

        verifyAdded("icd9", "401");
        verifyNoMoreInteractions(registry);
    }

    @Test
    void shouldUseOnlyTheClickedQuickListCode_whenCheckedEntriesAreAlsoPresent() throws Exception {
        MockHttpServletRequest request = checked("icd9,250");
        request.setParameter("forward", "401");

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        verifyAdded("icd9", "401");
        verifyNoMoreInteractions(registry);
    }

    @ParameterizedTest
    @ValueSource(strings = {"icd9,", "icd9", ",401", " ,401", "icd9,\t", "icd9,401,", "icd9,401,250", ",", "FAKE", ""})
    void shouldRejectAnIncompleteCheckedPair_beforeWritingAnyDiagnosis(String incomplete) throws Exception {
        MockHttpServletRequest ticked = request(ADD_FROM_QUICK_CODE_LIST);
        ticked.setParameter("xml_research", "icd9,401", incomplete);
        for (MockHttpServletRequest request : List.of(checked("icd9,401", incomplete), ticked)) {
            assertThat(pages.send(request).getStatus()).as(incomplete).isEqualTo(400);
        }

        verifyNoInteractions(registry);
    }

    @Test
    void shouldIgnoreAnIncompleteCheckedPair_whenACodeWasClicked() throws Exception {
        MockHttpServletRequest request = checked("icd9,");
        request.setParameter("forward", "401");

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        verifyAdded("icd9", "401");
        verifyNoMoreInteractions(registry);
    }

    @Test
    void shouldRejectMissingOrEmptyTickedDiagnoses_fromTheQuickCodeList() throws Exception {
        MockHttpServletRequest empty = request(ADD_FROM_QUICK_CODE_LIST);
        empty.setParameter("xml_research", "");
        MockHttpServletRequest missing = request(ADD_FROM_QUICK_CODE_LIST);
        missing.removeParameter("xml_research");

        assertThat(pages.send(empty).getStatus()).isEqualTo(400);
        assertThat(pages.send(missing).getStatus()).isEqualTo(400);

        verifyNoInteractions(registry);
    }

    @Test
    void shouldReportAnUnknownCodingSystem_andKeepOtherValidSelections() throws Exception {
        when(registry.add(any(), anyInt(), eq("no-such-system"), eq("401"))).thenReturn(false);
        MockHttpServletRequest request = checked("no-such-system,401", "icd9,250");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(SHOW);

        assertThat(request.getAttribute("actionErrors")).asInstanceOf(LIST)
                .containsExactly("401 is an invalid no-such-system code");
        verifyAdded("icd9", "250");
    }

    @Test
    void shouldAddEveryTypedCode_forThePatientOfTheForm() throws Exception {
        MockHttpServletRequest request = request(ADD);
        request.setParameter("providerNo", "101");
        typed(request, "401", "", "250");

        assertThat(pages.send(request).getRedirectedUrl())
                .isEqualTo("/carlos/oscarResearch/dxresearch/setupDxResearch?demographicNo=12345&providerNo=101");
        verifyAdded("icd9", "401");
        verifyAdded("icd9", "250");
        verifyNoMoreInteractions(registry);
    }

    @Test
    void shouldAddTheTypedCode_whenTheEmptyFieldsAreNotSent() throws Exception {
        MockHttpServletRequest request = request(ADD);
        for (String empty : List.of("forward", "xml_research2", "xml_research3", "xml_research4", "xml_research5")) {
            request.removeParameter(empty);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        verifyAdded("icd9", "401");
        verifyNoMoreInteractions(registry);
    }

    @Test
    void shouldAddOnlyTheClickedCode_fromTheQuickListOfTheRegistry() throws Exception {
        MockHttpServletRequest request = request(ADD);
        typed(request, "250");
        request.setParameter("forward", "401");

        assertThat(pages.send(request).getStatus()).isEqualTo(302);

        verifyAdded("icd9", "401");
        verifyNoMoreInteractions(registry);
    }

    @Test
    void shouldAddEachTickedDiagnosisInItsOwnCodingSystem_fromTheQuickCodeList() throws Exception {
        MockHttpServletRequest request = request(ADD_FROM_QUICK_CODE_LIST);
        request.setParameter("xml_research", "icd9,401", "ichppccode,K86");

        assertThat(pages.send(request).getRedirectedUrl())
                .isEqualTo("/carlos/oscarResearch/oscarDxResearch/ViewQuickCodeList?demographicNo=12345");
        verifyAdded("icd9", "401");
        verifyAdded("ichppccode", "K86");
        verifyNoMoreInteractions(registry);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "2147483647", "0000012345"})
    void shouldAskForThePatientAndAdd_whenTheNumberHasTenDigits(String patient) throws Exception {
        int number = Integer.parseInt(patient);
        MockHttpServletRequest request = request(ADD);
        request.setParameter("demographicNo", patient);

        assertThat(pages.send(request).getRedirectedUrl()).endsWith("?demographicNo=" + number + "&providerNo=999998");

        verify(rights).hasPrivilege(any(), eq("_dxresearch"), eq("w"), eq(String.valueOf(number)));
        verify(rights).hasPrivilege(any(), eq("_demographic"), eq("r"), eq(String.valueOf(number)));
        verify(registry).add(any(LoggedInInfo.class), eq(number), eq("icd9"), eq("401"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "2147483647", "0000012345"})
    void shouldAskForThePatientAndShowTheRegistry_whenTheNumberHasTenDigits(String patient) throws Exception {
        int number = Integer.parseInt(patient);
        MockHttpServletRequest request = request(SHOW);
        request.setParameter("demographicNo", patient);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        verify(rights).hasPrivilege(any(), eq("_dxresearch"), eq("r"), eq(String.valueOf(number)));
        verify(rights).hasPrivilege(any(), eq("_demographic"), eq("r"), eq(String.valueOf(number)));
        assertThat(((DxResearchViewModel) request.getAttribute("page")).demographicNo()).isEqualTo(number);
    }

    @Test
    void shouldNameTheUnknownCodeAndAddTheOthers_whenACodeDoesNotExist() {
        when(registry.add(user, PATIENT, "icd9", "NO-SUCH-CODE")).thenReturn(false);
        PageMessages messages = PageRequests.messages();

        String answer = controller.add(new DxResearchForm(PATIENT, "101", "icd9", "NO-SUCH-CODE", "401", "", "", "", "", null),
                PageRequests.noProblems(), user, messages);

        assertThat(answer).isEqualTo("forward:" + SHOW);
        assertThat(messages.errors()).containsExactly("NO-SUCH-CODE is an invalid icd9 code");
        verify(registry).add(user, PATIENT, "icd9", "401");
    }

    @Test
    void shouldChangeTheDiagnosisOfTheForm_forItsPatient() throws Exception {
        assertThat(pages.send(request(UPDATE)).getRedirectedUrl())
                .isEqualTo("/carlos/oscarResearch/dxresearch/setupDxResearch?demographicNo=12345&providerNo=999998");

        verify(registry).change(any(LoggedInInfo.class), eq(PATIENT), eq(11), eq("C"), eq(""));
    }

    @Test
    void shouldAnswer404_whenThePatientHasNoSuchDiagnosis() throws Exception {
        when(registry.change(any(), eq(PATIENT), eq(11), anyString(), anyString())).thenReturn(Result.NOT_FOUND);

        assertThat(pages.send(request(UPDATE)).getStatus()).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt-BR"})
    void shouldNameTheRefusedDate_inEveryLanguage(String language) {
        when(registry.change(user, PATIENT, 11, "", " 15-06-2019")).thenReturn(Result.UNREADABLE_DATE);
        PageMessages messages = PageRequests.messages(Locale.forLanguageTag(language));

        String answer = controller.update(new DxResearchUpdateForm(11, PATIENT, "101", "", " 15-06-2019"),
                PageRequests.noProblems(), user, messages);

        assertThat(answer).isEqualTo("forward:" + SHOW);
        assertThat(messages.errors()).singleElement().asString().contains("15-06-2019").doesNotContain("{0}").doesNotContain("''");
    }

    @Test
    void shouldShowThePatientOfTheRequest_whenAnotherWindowOpenedARegistryLast() throws Exception {
        // The page holds the hidden patient field that the next submission writes to (#4673).
        MockHttpServletRequest request = request(SHOW);
        request.getSession().setAttribute("demographicNo", "67890");
        request.getSession().setAttribute("allDiagnostics", "patient 67890's diagnoses");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        DxResearchViewModel page = (DxResearchViewModel) request.getAttribute("page");
        assertThat(page.demographicNo()).isEqualTo(PATIENT);
        assertThat(page.diagnoses()).isEmpty();
        assertThat(page.providerNo()).as("without one the signed-in user").isEqualTo("999998");
    }

    @ParameterizedTest
    @CsvSource({"'', FAKE first list", "FAKE \"second\" & list, FAKE \"second\" & list"})
    void shouldOfferTheChosenQuickList_orElseTheFirstOfTheClinic(String chosen, String offered) throws Exception {
        QuickList first = new QuickList();
        first.setQuickListName("FAKE first list");
        when(quickLists.findByCodingSystem(null)).thenReturn(List.of(first));
        when(quickLists.findDistinct()).thenReturn(List.of("FAKE first list", "FAKE \"second\" & list"));
        when(quickLists.findResearchCodeAndCodingSystemDescriptionByCodingSystem("icd9", offered))
                .thenReturn(List.<Object[]>of(new Object[]{"250", "FAKE diabetes"}));
        MockHttpServletRequest request = request(SHOW);
        request.setParameter("quickList", chosen);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        DxResearchViewModel page = (DxResearchViewModel) request.getAttribute("page");
        assertThat(page.quickListItems())
                .extracting(DxResearchViewModel.QuickListItem::dxSearchCode).containsExactly("250");
        assertThat(page.selectedQuickList()).isEqualTo(offered);
        verify(quickListService).noteUse("999998", offered);
    }

    @Test
    void shouldAnswer404_forAQuickListThatDoesNotExist() throws Exception {
        MockHttpServletRequest request = request(SHOW);
        request.setParameter("quickList", "FAKE unknown list");

        assertThat(pages.send(request).getStatus()).isEqualTo(404);
        verifyNoInteractions(quickListService);
    }

    @Test
    void shouldShowTheRegistry_whenTheClinicHasNoQuickList() throws Exception {
        MockHttpServletRequest request = request(SHOW);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        DxResearchViewModel page = (DxResearchViewModel) request.getAttribute("page");
        assertThat(page.quickListItems()).isEmpty();
        assertThat(page.selectedQuickList()).isEmpty();
        verifyNoInteractions(quickListService);
    }

    @ParameterizedTest
    @ValueSource(strings = {SHOW, ADD, ADD_FROM_QUICK_CODE_LIST, UPDATE})
    void shouldAnswer400_forANumberThatIsNoPatient(String address) throws Exception {
        for (String number : List.of("", "0", "-1", "1.0", "2147483648", "99999999999", "12345<script>")) {
            MockHttpServletRequest request = request(address);
            request.setParameter("demographicNo", number);

            assertThat(pages.send(request).getStatus()).as(number).isEqualTo(400);
        }
        verifyNoInteractions(registry, quickLists);
    }

    @ParameterizedTest
    @ValueSource(strings = {SHOW, ADD, UPDATE})
    void shouldAnswer400_forANumberThatIsNoProvider(String address) throws Exception {
        for (String provider : List.of("<script>", "   ", "101\n")) {
            MockHttpServletRequest request = request(address);
            request.setParameter("providerNo", provider);

            assertThat(pages.send(request).getStatus()).as(provider).isEqualTo(400);
        }

        verifyNoInteractions(registry, quickLists);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "1.0", "2147483648", "11<script>"})
    void shouldAnswer400_forANumberThatIsNoDiagnosis(String diagnosis) throws Exception {
        MockHttpServletRequest request = request(UPDATE);
        request.setParameter("did", diagnosis);

        assertThat(pages.send(request).getStatus()).as(diagnosis).isEqualTo(400);

        verifyNoInteractions(registry);
    }

    @ParameterizedTest
    @CsvSource({SHOW + ", _dxresearch, r, 12345", SHOW + ", _demographic, r, 12345", SHOW + ", _dxresearch, r,",
            ADD + ", _dxresearch, w, 12345", ADD + ", _demographic, r, 12345", ADD + ", _dxresearch, w,",
            ADD_FROM_QUICK_CODE_LIST + ", _dxresearch, w, 12345", ADD_FROM_QUICK_CODE_LIST + ", _demographic, r, 12345",
            ADD_FROM_QUICK_CODE_LIST + ", _dxresearch, w,",
            UPDATE + ", _dxresearch, u, 12345", UPDATE + ", _dxresearch, u,"})
    void shouldRefuse_whenARightIsMissing(String address, String object, String right, String patient) throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq(right), eq(patient))).thenReturn(false);

        assertThat(pages.send(request(address)).getStatus()).isEqualTo(403);

        verifyNoInteractions(registry, quickLists);
    }

    @ParameterizedTest
    @CsvSource({SHOW + ", _dxresearch, r", SHOW + ", _demographic, r",
            ADD + ", _dxresearch, w", ADD + ", _demographic, r",
            ADD_FROM_QUICK_CODE_LIST + ", _dxresearch, w", ADD_FROM_QUICK_CODE_LIST + ", _demographic, r",
            UPDATE + ", _dxresearch, u"})
    void shouldRefuseBeforeValidation_whenPatientRightIsMissing(String address, String object, String right)
            throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq(right), eq(String.valueOf(PATIENT)))).thenReturn(false);

        assertMalformedAreRefusedWith403(address);
    }

    @ParameterizedTest
    @ValueSource(strings = {SHOW, ADD, ADD_FROM_QUICK_CODE_LIST, UPDATE})
    void shouldRefuse_whenThePatientRecordIsRestricted(String address) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);

        assertThat(pages.send(request(address)).getStatus()).isEqualTo(403);
        assertMalformedAreRefusedWith403(address);
    }

    private void assertMalformedAreRefusedWith403(String address) throws Exception {
        switch (address) {
            case SHOW -> {
                MockHttpServletRequest badProvider = request(SHOW);
                badProvider.setParameter("providerNo", "<script>");
                assertThat(pages.send(badProvider).getStatus()).isEqualTo(403);
            }
            case ADD -> {
                MockHttpServletRequest badProvider = request(ADD);
                badProvider.setParameter("providerNo", "<script>");
                assertThat(pages.send(checked("icd9,")).getStatus()).isEqualTo(403);
                assertThat(pages.send(badProvider).getStatus()).isEqualTo(403);
            }
            case ADD_FROM_QUICK_CODE_LIST -> {
                MockHttpServletRequest badPair = request(ADD_FROM_QUICK_CODE_LIST);
                badPair.setParameter("xml_research", "icd9,");
                MockHttpServletRequest missing = request(ADD_FROM_QUICK_CODE_LIST);
                missing.removeParameter("xml_research");
                assertThat(pages.send(badPair).getStatus()).isEqualTo(403);
                assertThat(pages.send(missing).getStatus()).isEqualTo(403);
            }
            case UPDATE -> {
                MockHttpServletRequest badDiagnosis = request(UPDATE);
                badDiagnosis.setParameter("did", "0");
                MockHttpServletRequest badDidText = request(UPDATE);
                badDidText.setParameter("did", "abc");
                MockHttpServletRequest badProvider = request(UPDATE);
                badProvider.setParameter("providerNo", "<script>");
                assertThat(pages.send(badDiagnosis).getStatus()).isEqualTo(403);
                assertThat(pages.send(badDidText).getStatus()).isEqualTo(403);
                assertThat(pages.send(badProvider).getStatus()).isEqualTo(403);
            }
            default -> throw new IllegalArgumentException(address);
        }
        verifyNoInteractions(registry, quickLists);
    }
}
