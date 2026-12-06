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
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.List;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewBillingTeleplanGroupReport2Action;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewGenTeleplanGroupReport2Action;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BcTeleplanAccessValidator}, {@link ViewBillingTeleplanGroupReport2Action},
 * and {@link ViewGenTeleplanGroupReport2Action}.
 *
 * @since 2026-12-06
 */
@DisplayName("BC Teleplan access validation and scoping")
@Tag("unit")
@Tag("billing")
@Tag("security")
class BcTeleplanAccessValidatorUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private ProviderDataDao providerDataDao;
    private LegacyBcTeleplanExportService exportService;
    private LoggedInInfo login;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        providerDataDao = createAndRegisterMock(ProviderDataDao.class);
        exportService = createAndRegisterMock(LegacyBcTeleplanExportService.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("100001");
        ProviderData ownProvider = provider("100001", "11111");
        when(providerDataDao.findByProviderNo("100001")).thenReturn(ownProvider);
        when(providerDataDao.findByProviderNo("200002")).thenReturn(provider("200002", "22222"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"_report", "_admin.reporting", "_admin"})
    @DisplayName("should refuse ViewBillingTeleplanGroupReport when caller only has reporting or generic admin read")
    void shouldRefuseGroupReportView_whenCallerLacksBillingRead(String grantedObject) {
        when(security.hasPrivilege(login, grantedObject, "r", null)).thenReturn(true);
        var request = new MockHttpServletRequest("GET", "/billing/CA/BC/ViewBillingTeleplanGroupReport");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);

            assertThatThrownBy(() -> new ViewBillingTeleplanGroupReport2Action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_admin.billing");
        }
    }

    @Test
    @DisplayName("should grant scoped access to ViewBillingTeleplanGroupReport for plain _billing r")
    void shouldScopeGroupReportView_whenCallerHasBillingReadWithoutAdminBilling() throws Exception {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        var request = new MockHttpServletRequest("GET", "/billing/CA/BC/ViewBillingTeleplanGroupReport");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);

            assertThat(new ViewBillingTeleplanGroupReport2Action().execute()).isEqualTo("success");
        }

        var scope = (BcTeleplanAccessValidator.Scope) request.getAttribute(ViewBillingTeleplanGroupReport2Action.SCOPE_ATTRIBUTE);
        assertThat(scope.unrestricted()).isFalse();
        assertThat(scope.permitsOhipNo("11111")).isTrue();
        assertThat(scope.permitsOhipNo("22222")).isFalse();
        assertThat(request.getAttribute(ViewBillingTeleplanGroupReport2Action.CAN_GENERATE_ALL_ATTRIBUTE)).isEqualTo(false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"all", "22222,00|0000"})
    @DisplayName("should refuse ViewGenTeleplanGroupReport for all or another provider without _admin.billing w")
    void shouldRefuseCrossProviderGeneration_whenCallerOnlyHasBillingWrite(String providersParam) {
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/ViewGenTeleplanGroupReport");
        request.setParameter("providers", providersParam);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThatThrownBy(() -> new ViewGenTeleplanGroupReport2Action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
            verifyNoInteractions(exportService);
        }
    }

    @Test
    @DisplayName("should permit ViewGenTeleplanGroupReport for caller's own provider with _billing w")
    void shouldPermitOwnProviderGeneration_whenCallerHasBillingWrite() throws Exception {
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/ViewGenTeleplanGroupReport");
        request.setParameter("providers", "11111,00|0000");
        request.setParameter("monthCode", "A");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            assertThat(new ViewGenTeleplanGroupReport2Action().execute()).isEqualTo("success");
            verify(exportService).generate(any(), eq("100001"));
        }
    }

    @Test
    @DisplayName("should bind downloads to report type and reject shared multi-provider files outside scope")
    void shouldEnforceReportTypeAndMultiProviderScope_whenValidatingDownload() {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(security, login, providerDataDao);

        BillActivity ownBatch = batch("HA0001.001", "HA11111_001.htm", "11111", "100001");
        BillActivity otherBatch = batch("HA0001.001", "HA22222_001.htm", "22222", "200002");

        // Own HTML report allowed for HTML and ANY, rejected for MSP type mismatch.
        assertThat(BcTeleplanAccessValidator.permitsDownload("HA11111_001.htm", List.of(ownBatch),
                BcTeleplanAccessValidator.ReportType.HTML, scope)).isTrue();
        assertThat(BcTeleplanAccessValidator.permitsDownload("HA11111_001.htm", List.of(ownBatch),
                BcTeleplanAccessValidator.ReportType.MSP, scope)).isFalse();

        // Shared group MSP file containing another provider's claims must be denied to a single provider.
        assertThat(BcTeleplanAccessValidator.permitsDownload("HA0001.001", List.of(ownBatch, otherBatch),
                BcTeleplanAccessValidator.ReportType.MSP, scope)).isFalse();
    }

    @Test
    @DisplayName("should enforce site restriction even for _admin.billing holders when multisite privacy is enabled")
    void shouldEnforceSiteScope_whenMultisitePrivacyRestrictsBillingAdmin() {
        when(security.hasPrivilege(login, "_admin.billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_site_access_privacy", "r", null)).thenReturn(true);
        when(providerDataDao.findByProviderSite("100001")).thenReturn(List.of(provider("100001", "11111")));

        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(security, login, providerDataDao);
            assertThat(scope.unrestricted()).isFalse();
            assertThat(scope.permitsOhipNo("11111")).isTrue();
            assertThat(scope.permitsOhipNo("22222")).isFalse();
        }
    }

    @Test
    @DisplayName("should never widen non-admin _billing scope to another site provider when _site_access_privacy is set")
    void shouldKeepOwnProviderOnly_whenNonAdminBillingUserHasSiteAccessPrivacy() {
        when(security.hasPrivilege(login, "_billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_billing", "w", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_site_access_privacy", "r", null)).thenReturn(true);
        when(providerDataDao.findByProviderSite("100001"))
                .thenReturn(List.of(provider("100001", "11111"), provider("200002", "22222")));

        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(security, login, providerDataDao);
            assertThat(scope.unrestricted()).isFalse();
            assertThat(scope.permitsOhipNo("11111")).isTrue();
            assertThat(scope.permitsOhipNo("22222")).isFalse();

            assertThatThrownBy(() -> BcTeleplanAccessValidator.requireGeneratePrivilege(
                    security, login, "22222,00|0000", providerDataDao))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
        }
    }

    @Test
    @DisplayName("should enforce canGenerateAll only for unrestricted _admin.billing w holders")
    void shouldAllowGenerateAll_whenCallerHasUnrestrictedAdminBillingWrite() {
        assertThat(BcTeleplanAccessValidator.canGenerateAll(null, login)).isFalse();
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, null)).isFalse();
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isFalse();

        when(security.hasPrivilege(login, "_admin.billing", "w", null)).thenReturn(true);
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isTrue();

        when(security.hasPrivilege(login, "_team_access_privacy", "r", null)).thenReturn(true);
        assertThat(BcTeleplanAccessValidator.canGenerateAll(security, login)).isFalse();
    }

    @Test
    @DisplayName("should parse valid report types and reject unknown values")
    void shouldParseReportType_whenParameterProvided() {
        assertThat(BcTeleplanAccessValidator.parseReportType(null)).contains(BcTeleplanAccessValidator.ReportType.ANY);
        assertThat(BcTeleplanAccessValidator.parseReportType("msp")).contains(BcTeleplanAccessValidator.ReportType.MSP);
        assertThat(BcTeleplanAccessValidator.parseReportType("HTML")).contains(BcTeleplanAccessValidator.ReportType.HTML);
        assertThat(BcTeleplanAccessValidator.parseReportType("pdf")).isEmpty();
    }

    private static ProviderData provider(String providerNo, String ohipNo) {
        ProviderData pd = new ProviderData();
        pd.set(providerNo);
        pd.setOhipNo(ohipNo);
        return pd;
    }

    private static BillActivity batch(String ohipFile, String htmlFile, String ohipNo, String creator) {
        BillActivity ba = new BillActivity();
        ba.setOhipFilename(ohipFile);
        ba.setHtmlFilename(htmlFile);
        ba.setProviderOhipNo(ohipNo);
        ba.setCreator(creator);
        return ba;
    }
}
