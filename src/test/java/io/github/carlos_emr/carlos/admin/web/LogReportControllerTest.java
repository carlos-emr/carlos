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
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Vector;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link LogReportController}.
 *
 * @since 2026-04-19
 */
@DisplayName("LogReportController")
@Tag("unit")
@Tag("admin")
@Tag("security")
class LogReportControllerTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<IsPropertiesOn> features;

    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private ProviderDataDao providerDataDao;
    @Mock
    private OscarLogDao oscarLogDao;
    @Mock
    private LoggedInInfo loggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    private ProviderData createProvider(String providerNo, String firstName, String lastName) {
        ProviderData provider = new ProviderData();
        // ProviderData uses the legacy set(String) mutator for provider_no.
        provider.set(providerNo);
        provider.setFirstName(firstName);
        provider.setLastName(lastName);
        return provider;
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");
        request.setParameter("submit", "true");
        request.setParameter("startDate", "2026-04-01");
        request.setParameter("endDate", "2026-04-19");
        request.getSession().setAttribute("user", "site-user");

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ProviderDataDao.class, providerDataDao);
        registerMock(OscarLogDao.class, oscarLogDao);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);
        features = mockStatic(IsPropertiesOn.class);
        features.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        features.close();
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    void shouldListAndReportAllProviders_forSingleSiteReportingAdminWithSiteGrant() throws Exception {
        features.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        when(providerDataDao.findAllOrderByLastName()).thenReturn(
                new ArrayList<>(List.of(createProvider("prov-target", "Target", "Provider"))));
        request.setParameter("providerNo", "*");

        assertThat(newController(LogReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat((Properties) request.getAttribute("propName")).containsKey("prov-target");
        verify(oscarLogDao).findForReport(any(), any(), eq("%"), isNull(), isNull());
        verify(providerDataDao, never()).findByProviderSite(any());
    }

    @Test
    void shouldRequireAdminOrReportingRead_evenWhenSitePrivacyIsGranted() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(false);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        LogReportController action = newController(LogReportController.class);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(providerDataDao, oscarLogDao);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldSortProviderNamesIgnoringCase_withoutChangingSiteScopeOrNullOrdering(boolean siteRestricted) throws Exception {
        request.removeParameter("submit");
        var providers = new ArrayList<>(List.of(
                createProvider("alice-z", "alice", "Zebra"),
                createProvider("bob-a", "Bob", "Able"),
                createProvider("alice-a", "Alice", "able"),
                createProvider("bob-z", "bob", "zebra"),
                createProvider("alice-null", "ALICE", null),
                createProvider("null-both", null, null),
                createProvider("null-first", null, "Z"),
                createProvider("equal-name", "aLiCe", "ABLE")));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(siteRestricted);
        if (siteRestricted) when(providerDataDao.findByProviderSite("site-user")).thenReturn(providers);
        else when(providerDataDao.findAllOrderByLastName()).thenReturn(providers);

        assertThat(newController(LogReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        @SuppressWarnings("unchecked")
        Vector<Properties> choices = (Vector<Properties>) request.getAttribute("vecProvider");
        assertThat(choices).extracting(row -> row.getProperty("providerNo"))
                .containsExactly("null-both", "null-first", "alice-null", "alice-a", "equal-name", "alice-z", "bob-a", "bob-z");
        if (siteRestricted) {
            verify(providerDataDao).findByProviderSite("site-user");
            verify(providerDataDao, never()).findAllOrderByLastName();
        } else {
            verify(providerDataDao).findAllOrderByLastName();
            verify(providerDataDao, never()).findByProviderSite(any());
        }
        org.mockito.Mockito.verifyNoInteractions(oscarLogDao);
    }

    @Test
    @DisplayName("should return empty results when site-restricted user requests another provider")
    void shouldReturnEmptyResults_whenSiteRestrictedUserRequestsAnotherProvider() throws Exception {
        request.setParameter("providerNo", "prov-outside-site");
        request.setParameter("content", "admin");

        ProviderData allowedProvider = createProvider("prov-allowed", "Alice", "Smith");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        // The action sorts the returned list in place, so the DAO must return a mutable list.
        when(providerDataDao.findByProviderSite("site-user")).thenReturn(new ArrayList<>(List.of(allowedProvider)));

        String result = newController(LogReportController.class).execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        @SuppressWarnings("unchecked")
        Vector<Properties> vec = (Vector<Properties>) request.getAttribute("vec");
        assertThat(vec).isEmpty();
        verify(oscarLogDao, never()).findForReport(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("should query all allowed providers when site-restricted user requests all providers")
    void shouldQueryAllAllowedProviders_whenSiteRestrictedUserRequestsAllProviders() throws Exception {
        request.setParameter("providerNo", "*");
        request.setParameter("content", "admin");

        ProviderData allowed1 = createProvider("prov-a", "Alice", "Smith");
        ProviderData allowed2 = createProvider("prov-b", "Bob", "Jones");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(true);
        when(providerDataDao.findByProviderSite("site-user")).thenReturn(new ArrayList<>(List.of(allowed1, allowed2)));
        when(oscarLogDao.findForReport(any(), any(), any(), any(), any())).thenReturn(List.of());

        String result = newController(LogReportController.class).execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> siteProviderNosCaptor = ArgumentCaptor.forClass(List.class);
        verify(oscarLogDao).findForReport(any(), any(), eq("%"), isNull(), siteProviderNosCaptor.capture());
        assertThat(siteProviderNosCaptor.getValue()).containsExactlyInAnyOrder("prov-a", "prov-b");
    }

    @Test
    @DisplayName("should query specific provider without site filter when user is unrestricted")
    void shouldQuerySpecificProvider_whenUnrestrictedUserRequestsProvider() throws Exception {
        request.setParameter("providerNo", "prov-target");
        request.setParameter("content", "login");

        ProviderData target = createProvider("prov-target", "Target", "Provider");

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(false);
        when(providerDataDao.findAllOrderByLastName()).thenReturn(new ArrayList<>(List.of(target)));

        OscarLog sampleLog = new OscarLog();
        sampleLog.setAction("read");
        sampleLog.setContent("login");
        sampleLog.setContentId("42");
        sampleLog.setIp("10.0.0.1");
        sampleLog.setProviderNo("prov-target");
        sampleLog.setDemographicId(7);
        sampleLog.setData("line1\n<line2>");
        when(oscarLogDao.findForReport(any(), any(), any(), any(), any())).thenReturn(List.of(sampleLog));

        String result = newController(LogReportController.class).execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(oscarLogDao).findForReport(any(), any(), eq("login"), eq("prov-target"), isNull());

        @SuppressWarnings("unchecked")
        Vector<Properties> vec = (Vector<Properties>) request.getAttribute("vec");
        assertThat(vec).hasSize(1);
        Properties row = vec.get(0);
        assertThat(row.getProperty("action")).isEqualTo("read");
        assertThat(row.getProperty("content")).isEqualTo("login");
        assertThat(row.getProperty("provider_no")).isEqualTo("prov-target");
        assertThat(row.getProperty("demographic_no")).isEqualTo("7");
        assertThat(row.getProperty("data")).isEqualTo("line1\n<line2>");
    }

    @ParameterizedTest
    @CsvSource({"2004-02-29, 2004-02-29, 2004-03-01", "2003-12-31, 2004-01-01, 2004-01-02"})
    @DisplayName("should pass next midnight as the report's exclusive upper timestamp")
    void shouldPassExclusiveUpperBound_forInclusiveSelectedDates(String start, String end, String exclusiveEnd)
            throws Exception {
        request.setParameter("startDate", start);
        request.setParameter("endDate", end);
        request.setParameter("providerNo", "*");
        request.setParameter("content", "admin");
        when(providerDataDao.findAllOrderByLastName()).thenReturn(new ArrayList<>());
        when(oscarLogDao.findForReport(any(), any(), any(), any(), any())).thenReturn(List.of());

        assertThat(newController(LogReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        verify(oscarLogDao).findForReport(eq(java.sql.Date.valueOf(start)), eq(java.sql.Date.valueOf(exclusiveEnd)),
                eq("%"), isNull(), isNull());
    }

    @Test
    @DisplayName("should read the page's Admin choice as every content type, as OSCAR 19 did (#6940)")
    void shouldQueryEveryContentType_whenAdminContentIsChosen() throws Exception {
        // No log row has the content "admin"; matching it literally listed nothing,
        // so chart-access audit rows could not be listed from the page.
        request.setParameter("providerNo", "*");
        request.setParameter("content", "admin");
        when(providerDataDao.findAllOrderByLastName()).thenReturn(new ArrayList<>());
        OscarLog chartAccess = new OscarLog();
        chartAccess.setAction("read");
        chartAccess.setContent("eChart");
        chartAccess.setProviderNo("prov-target");
        when(oscarLogDao.findForReport(any(), any(), eq("%"), isNull(), isNull())).thenReturn(List.of(chartAccess));

        assertThat(newController(LogReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        verify(oscarLogDao).findForReport(any(), any(), eq("%"), isNull(), isNull());
        @SuppressWarnings("unchecked")
        Vector<Properties> vec = (Vector<Properties>) request.getAttribute("vec");
        assertThat(vec).singleElement()
                .satisfies(row -> assertThat(row.getProperty("content")).isEqualTo("eChart"));
    }

    @ParameterizedTest
    @CsvSource(value = {"login, login", "'', %", "'%', %", "other, %"}, nullValues = "NULL")
    @DisplayName("should pass only login through literally and read anything else as every content type")
    void shouldAllowlistContentParameter_forReportQuery(String posted, String expected) throws Exception {
        request.setParameter("providerNo", "*");
        request.setParameter("content", posted);
        when(providerDataDao.findAllOrderByLastName()).thenReturn(new ArrayList<>());
        when(oscarLogDao.findForReport(any(), any(), any(), any(), any())).thenReturn(List.of());

        assertThat(newController(LogReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        verify(oscarLogDao).findForReport(any(), any(), eq(expected), isNull(), isNull());
    }

    @Test
    @DisplayName("should say that the report failed instead of showing it as a period without activity")
    void shouldReportTheFailure_whenTheLogQueryFails() throws Exception {
        request.setParameter("providerNo", "*");
        when(providerDataDao.findAllOrderByLastName()).thenReturn(new ArrayList<>());
        when(oscarLogDao.findForReport(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("FAKE query cancelled"));

        assertThat(newController(LogReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute("reportFailed")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("vec")).isNull();
        assertThat(response.getStatus()).isEqualTo(500);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("should say that the report failed when the providers it may show cannot be read")
    void shouldReportTheFailure_whenTheProviderListFails(boolean siteRestricted) throws Exception {
        request.setParameter("providerNo", "*");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_site_access_privacy", "r", null)).thenReturn(siteRestricted);
        when(providerDataDao.findByProviderSite(any())).thenThrow(new IllegalStateException("FAKE connection lost"));
        when(providerDataDao.findAllOrderByLastName()).thenThrow(new IllegalStateException("FAKE connection lost"));

        assertThat(newController(LogReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute("reportFailed")).isEqualTo(Boolean.TRUE);
        assertThat(response.getStatus()).isEqualTo(500);
        verifyNoInteractions(oscarLogDao);
    }

    @Test
    @DisplayName("should not report a failure for a period without activity")
    void shouldNotReportAFailure_forAPeriodWithoutActivity() throws Exception {
        request.setParameter("providerNo", "*");
        when(providerDataDao.findAllOrderByLastName()).thenReturn(new ArrayList<>());
        when(oscarLogDao.findForReport(any(), any(), any(), any(), any())).thenReturn(List.of());

        assertThat(newController(LogReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        assertThat(request.getAttribute("reportFailed")).isNull();
        assertThat(request.getAttribute("vec")).isEqualTo(new Vector<Properties>());
        assertThat(response.getStatus()).isEqualTo(200);
    }
}
