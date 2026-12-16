/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.text.SimpleDateFormat;
import java.util.Date;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the diagnosis-registry update action ({@code oscarResearch/dxresearch/dxResearchUpdate}):
 * POST only, the {@code _dxresearch} update check, the digit-only parameters, which status values
 * and start dates are applied, the audit entry and the redirect.
 *
 * <p>The action reads two beans into static fields when it is first loaded, so this class binds
 * one set of mocks for the whole class (reset before each test) rather than one set per test.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("dxResearchUpdate2Action: method, privilege, validation, update and redirect")
class DxResearchUpdate2ActionUnitTest {

    private static final PartialDateDao PARTIAL_DATE_DAO = mock(PartialDateDao.class);
    private static final SecurityInfoManager SECURITY_INFO_MANAGER = mock(SecurityInfoManager.class);
    private static final DxresearchDAO DXRESEARCH_DAO = mock(DxresearchDAO.class);
    private static MockedStatic<SpringUtils> springUtils;

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private MockedStatic<ServletActionContext> servletContext;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    private MockedStatic<LogAction> logAction;

    @BeforeAll
    static void bindSpringBeans() {
        springUtils = mockStatic(SpringUtils.class);
        springUtils.when(() -> SpringUtils.getBean(PartialDateDao.class)).thenReturn(PARTIAL_DATE_DAO);
        springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(SECURITY_INFO_MANAGER);
        springUtils.when(() -> SpringUtils.getBean(DxresearchDAO.class)).thenReturn(DXRESEARCH_DAO);
    }

    @AfterAll
    static void releaseSpringBeans() {
        springUtils.close();
    }

    @BeforeEach
    void setUp() {
        reset(PARTIAL_DATE_DAO, SECURITY_INFO_MANAGER, DXRESEARCH_DAO);
        request.setMethod("POST");
        request.setContextPath("/carlos");
        request.setRemoteAddr("10.1.2.3");
        request.setParameter("did", "5");
        request.setParameter("demographicNo", "11");
        request.setParameter("providerNo", "22");
        servletContext = mockStatic(ServletActionContext.class);
        servletContext.when(ServletActionContext::getRequest).thenReturn(request);
        servletContext.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        logAction = mockStatic(LogAction.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(SECURITY_INFO_MANAGER.hasPrivilege(loggedInInfo, "_dxresearch", "u", null)).thenReturn(true);
        when(SECURITY_INFO_MANAGER.hasPrivilege(loggedInInfo, "_dxresearch", "u", "11")).thenReturn(true);
        when(SECURITY_INFO_MANAGER.isAllowedAccessToPatientRecord(loggedInInfo, 11)).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        logAction.close();
        loggedInInfoStatic.close();
        servletContext.close();
    }

    private static Dxresearch registryEntry(int id, char status) {
        Dxresearch entry = new Dxresearch();
        ReflectionTestUtils.setField(entry, "dxresearchNo", id);
        entry.setDemographicNo(11);
        entry.setStatus(status);
        return entry;
    }

    private static Date day(String isoDay) throws Exception {
        return new SimpleDateFormat("yyyy-MM-dd").parse(isoDay);
    }

    @ParameterizedTest(name = "a {0} request is answered 405 before anything is asked or changed")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should answer 405 and touch nothing when the request is not a POST")
    void shouldAnswer405_whenTheRequestIsNotAPost(String method) throws Exception {
        request.setMethod(method);

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(SECURITY_INFO_MANAGER, DXRESEARCH_DAO, PARTIAL_DATE_DAO);
    }

    @Test
    @DisplayName("should accept a lower-case post, because the method is compared ignoring case")
    void shouldAcceptALowerCasePost_asTheMethodIsComparedIgnoringCase() throws Exception {
        request.setMethod("post");
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(registryEntry(5, 'A'));

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getRedirectedUrl()).isNotNull();
    }

    @Test
    @DisplayName("should refuse naming _dxresearch u and change nothing when the update privilege is missing")
    void shouldRefuseNamingTheUpdatePrivilege_whenItIsMissing() {
        when(SECURITY_INFO_MANAGER.hasPrivilege(loggedInInfo, "_dxresearch", "u", null)).thenReturn(false);

        assertThatThrownBy(() -> new dxResearchUpdate2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_dxresearch u)");
        verifyNoInteractions(DXRESEARCH_DAO, PARTIAL_DATE_DAO);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest(name = "did=\"{0}\" is answered 400")
    @ValueSource(strings = {"", "abc", "1a", "-1", " 5", "5 ", "1.5"})
    @DisplayName("should answer 400 invalid did parameter when did is not all digits")
    void shouldAnswer400_whenDidIsNotAllDigits(String did) throws Exception {
        request.setParameter("did", did);

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage()).isEqualTo("invalid did parameter");
        verifyNoInteractions(DXRESEARCH_DAO, PARTIAL_DATE_DAO);
    }

    @Test
    @DisplayName("should answer 400 invalid did parameter when did is missing")
    void shouldAnswer400_whenDidIsMissing() throws Exception {
        request.removeParameter("did");

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage()).isEqualTo("invalid did parameter");
    }

    @ParameterizedTest(name = "demographicNo=\"{0}\" is answered 400")
    @ValueSource(strings = {"", "x", "1a", "-3", " 11"})
    @DisplayName("should answer 400 invalid demographicNo parameter when it is not all digits")
    void shouldAnswer400_whenDemographicNoIsNotAllDigits(String demographicNo) throws Exception {
        request.setParameter("demographicNo", demographicNo);

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage()).isEqualTo("invalid demographicNo parameter");
        verifyNoInteractions(DXRESEARCH_DAO, PARTIAL_DATE_DAO);
    }

    @Test
    @DisplayName("should answer 400 invalid demographicNo parameter when it is missing")
    void shouldAnswer400_whenDemographicNoIsMissing() throws Exception {
        request.removeParameter("demographicNo");

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getErrorMessage()).isEqualTo("invalid demographicNo parameter");
    }

    @ParameterizedTest(name = "providerNo=\"{0}\" is answered 400")
    @ValueSource(strings = {"", "p", "22x", "-2"})
    @DisplayName("should answer 400 invalid providerNo parameter when it is not all digits")
    void shouldAnswer400_whenProviderNoIsNotAllDigits(String providerNo) throws Exception {
        request.setParameter("providerNo", providerNo);

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage()).isEqualTo("invalid providerNo parameter");
        verifyNoInteractions(DXRESEARCH_DAO, PARTIAL_DATE_DAO);
    }

    @Test
    @DisplayName("should answer 400 invalid providerNo parameter when it is missing")
    void shouldAnswer400_whenProviderNoIsMissing() throws Exception {
        request.removeParameter("providerNo");

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getErrorMessage()).isEqualTo("invalid providerNo parameter");
    }

    @Test
    @DisplayName("should name the did first when all three identifiers are invalid")
    void shouldNameTheDidFirst_whenAllThreeIdentifiersAreInvalid() throws Exception {
        request.setParameter("did", "x");
        request.setParameter("demographicNo", "y");
        request.setParameter("providerNo", "z");

        new dxResearchUpdate2Action().execute();

        assertThat(response.getErrorMessage()).isEqualTo("invalid did parameter");
    }

    @ParameterizedTest(name = "status={0} is applied")
    @ValueSource(strings = {"C", "D"})
    @DisplayName("should set the status and merge once when the status is C or D")
    void shouldSetTheStatusAndMergeOnce_whenTheStatusIsCOrD(String status) throws Exception {
        Dxresearch entry = registryEntry(5, 'A');
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);
        request.setParameter("status", status);

        new dxResearchUpdate2Action().execute();

        assertThat(entry.getStatus()).isEqualTo(status.charAt(0));
        verify(DXRESEARCH_DAO).merge(entry);
    }

    @ParameterizedTest(name = "status=\"{0}\" leaves the status as it was")
    @ValueSource(strings = {"A", "X", "c", "d", "", "CD"})
    @DisplayName("should leave the status and still merge when the status is not exactly C or D")
    void shouldLeaveTheStatus_whenItIsNotExactlyCOrD(String status) throws Exception {
        Dxresearch entry = registryEntry(5, 'A');
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);
        request.setParameter("status", status);

        new dxResearchUpdate2Action().execute();

        assertThat(entry.getStatus()).isEqualTo('A');
        verify(DXRESEARCH_DAO).merge(entry);
    }

    @Test
    @DisplayName("should leave the status when none is sent")
    void shouldLeaveTheStatus_whenNoneIsSent() throws Exception {
        Dxresearch entry = registryEntry(5, 'C');
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);

        new dxResearchUpdate2Action().execute();

        assertThat(entry.getStatus()).isEqualTo('C');
    }

    @Test
    @DisplayName("should stamp the update date when the entry is merged")
    void shouldStampTheUpdateDate_whenTheEntryIsMerged() throws Exception {
        Dxresearch entry = registryEntry(5, 'A');
        Date before = new Date();
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);

        new dxResearchUpdate2Action().execute();

        assertThat(entry.getUpdateDate()).isNotNull().isAfterOrEqualTo(before);
    }

    @Test
    @DisplayName("should store the partial date for this entry's start date and apply the full date while the entry is active")
    void shouldApplyTheFullStartDate_whenTheEntryIsActive() throws Exception {
        Dxresearch entry = registryEntry(5, 'A');
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);
        request.setParameter("startdate", "2026-03");
        when(PARTIAL_DATE_DAO.getFullDate("2026-03")).thenReturn("2026-03-01");

        new dxResearchUpdate2Action().execute();

        verify(PARTIAL_DATE_DAO).setPartialDate("2026-03", PartialDate.DXRESEARCH, 5, PartialDate.DXRESEARCH_STARTDATE);
        assertThat(entry.getStartDate()).isEqualTo(day("2026-03-01"));
    }

    @ParameterizedTest(name = "status={0} leaves the start date alone")
    @ValueSource(strings = {"C", "D"})
    @DisplayName("should not change the start date when the status is set to C or D in the same request")
    void shouldNotChangeTheStartDate_whenTheStatusBecomesCOrD(String status) throws Exception {
        Dxresearch entry = registryEntry(5, 'A');
        Date original = day("2020-01-01");
        entry.setStartDate(original);
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);
        request.setParameter("status", status);
        request.setParameter("startdate", "2026-03");
        when(PARTIAL_DATE_DAO.getFullDate("2026-03")).thenReturn("2026-03-01");

        new dxResearchUpdate2Action().execute();

        assertThat(entry.getStartDate()).isEqualTo(original);
    }

    @Test
    @DisplayName("should not change the start date of an entry that is already not active")
    void shouldNotChangeTheStartDate_whenTheEntryIsAlreadyNotActive() throws Exception {
        Dxresearch entry = registryEntry(5, 'C');
        Date original = day("2020-01-01");
        entry.setStartDate(original);
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);
        request.setParameter("startdate", "2026-03");
        when(PARTIAL_DATE_DAO.getFullDate("2026-03")).thenReturn("2026-03-01");

        new dxResearchUpdate2Action().execute();

        assertThat(entry.getStartDate()).isEqualTo(original);
    }

    @Test
    @DisplayName("should keep the start date and still merge when the full date cannot be read")
    void shouldKeepTheStartDate_whenTheFullDateCannotBeRead() throws Exception {
        Dxresearch entry = registryEntry(5, 'A');
        Date original = day("2020-01-01");
        entry.setStartDate(original);
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);
        request.setParameter("startdate", "garbage");
        when(PARTIAL_DATE_DAO.getFullDate("garbage")).thenReturn("not a date");

        new dxResearchUpdate2Action().execute();

        assertThat(entry.getStartDate()).isEqualTo(original);
        verify(DXRESEARCH_DAO).merge(entry);
    }

    @Test
    @DisplayName("should keep the start date when the partial date resolves to nothing")
    void shouldKeepTheStartDate_whenThePartialDateResolvesToNothing() throws Exception {
        Dxresearch entry = registryEntry(5, 'A');
        Date original = day("2020-01-01");
        entry.setStartDate(original);
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);
        when(PARTIAL_DATE_DAO.getFullDate(any())).thenReturn(null);

        new dxResearchUpdate2Action().execute();

        assertThat(entry.getStartDate()).isEqualTo(original);
    }

    @Test
    @DisplayName("should call the partial-date store with an empty start date when only the status changes")
    void shouldCallThePartialDateStoreWithAnEmptyStartDate_whenOnlyTheStatusChanges() throws Exception {
        // Pins the call as it is: the Resolve and Delete links post an empty start date, and the action still
        // hands it to the partial-date store before it looks the entry up. With the real DAO an empty date has
        // no format, so a row that records a year-only or year-month precision is cleared. This class mocks the
        // DAO, so it pins the call, not that effect.
        Dxresearch entry = registryEntry(5, 'A');
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);
        request.setParameter("status", "C");
        request.setParameter("startdate", "");

        new dxResearchUpdate2Action().execute();

        verify(PARTIAL_DATE_DAO).setPartialDate("", PartialDate.DXRESEARCH, 5, PartialDate.DXRESEARCH_STARTDATE);
        assertThat(entry.getStatus()).isEqualTo('C');
    }

    @Test
    @DisplayName("should return 404 without merging when no entry has that did")
    void shouldReturnNotFoundWithoutMerging_whenNoEntryHasThatDid() throws Exception {
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(null);

        String result = new dxResearchUpdate2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        verify(DXRESEARCH_DAO, never()).merge(any(Dxresearch.class));
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    @DisplayName("should redirect to the registry page for the demographic and provider, with integers and an empty quickList")
    void shouldRedirectToTheRegistryPage_withIntegersAndAnEmptyQuickList() throws Exception {
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(registryEntry(5, 'A'));
        request.setParameter("demographicNo", "11");
        request.setParameter("providerNo", "0120");

        new dxResearchUpdate2Action().execute();

        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/oscarResearch/dxresearch/setupDxResearch?demographicNo=11&providerNo=120&quickList=");
    }

    @Test
    @DisplayName("should write one update audit entry for the entry's id with the caller's address")
    void shouldWriteOneAuditEntry_forTheEntrysIdWithTheCallersAddress() throws Exception {
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(registryEntry(5, 'A'));

        new dxResearchUpdate2Action().execute();

        // The last argument of this LogAction overload is the demographic number: the action passes an empty
        // one, so the audit row carries no patient. Pinned as it is.
        logAction.verify(() -> LogAction.addLog("999998", LogConst.UPDATE, "DX", "5", "10.1.2.3", ""));
        logAction.verify(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), anyString(), anyString()));
    }

    @Test
    @DisplayName("should audit the entry's own id, not the posted text, when the did has leading zeros")
    void shouldAuditTheEntrysOwnId_whenTheDidHasLeadingZeros() throws Exception {
        request.setParameter("did", "007");
        when(DXRESEARCH_DAO.find((Object) 7)).thenReturn(registryEntry(7, 'A'));

        new dxResearchUpdate2Action().execute();

        logAction.verify(() -> LogAction.addLog("999998", LogConst.UPDATE, "DX", "7", "10.1.2.3", ""));
    }

    @Test
    @DisplayName("should reject another patient's entry before recording an update")
    void shouldRefuseUpdate_whenEntryBelongsToAnotherPatient() throws Exception {
        Dxresearch entry = registryEntry(5, 'A');
        entry.setDemographicNo(12);
        when(DXRESEARCH_DAO.find((Object) 5)).thenReturn(entry);

        new dxResearchUpdate2Action().execute();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(DXRESEARCH_DAO, never()).merge(any(Dxresearch.class));
        verifyNoInteractions(PARTIAL_DATE_DAO);
        logAction.verifyNoInteractions();
    }
}
