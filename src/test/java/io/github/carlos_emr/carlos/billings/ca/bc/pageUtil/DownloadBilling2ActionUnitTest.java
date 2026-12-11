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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The Teleplan Activity List's MSP and HTML file links named {@code billing/CA/BC/DownloadBilling}, which nothing was
 * mapped to, so every link answered 404 (issue #4439 D5). The action serves a file only to a user with
 * {@code _admin.billing} or {@code _billing} read, only when a batch in billactivity names it within the caller's
 * provider/site scope and requested report type, and only from HOME_DIR.
 *
 * @since 2026-10-22
 */
@DisplayName("BC Teleplan batch file download")
@Tag("unit")
@Tag("billing")
@Tag("security")
class DownloadBilling2ActionUnitTest {

    private static final String MSP_FILE = "HJ261022_101500_001";
    private static final String HTML_FILE = "HJ261022_101500_001.html";
    private static final String MSP_TEXT = "VS1FAKE00001\r\nC02FAKE0000100100\r\n";

    @TempDir
    Path homeDir;

    private Object previousHome;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager security;
    private BillActivityDao billActivityDao;
    private ProviderDataDao providerDataDao;
    private SiteDao siteDao;
    private ProviderDao providerDao;
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LogAction> logAction;

    @BeforeEach
    void setUp() throws IOException {
        previousHome = CarlosProperties.getInstance().put("HOME_DIR", homeDir.toString());
        Files.writeString(homeDir.resolve(MSP_FILE), MSP_TEXT, StandardCharsets.ISO_8859_1);
        Files.writeString(homeDir.resolve(HTML_FILE), "<html>report</html>", StandardCharsets.ISO_8859_1);

        request = new MockHttpServletRequest("GET", "/carlos/billing/CA/BC/DownloadBilling");
        response = new MockHttpServletResponse();
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("100001");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(info, "_admin.billing", "r", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_billing", "r", null)).thenReturn(true);
        billActivityDao = mock(BillActivityDao.class);
        BillActivity batch = new BillActivity();
        batch.setOhipFilename(MSP_FILE);
        batch.setHtmlFilename(HTML_FILE);
        batch.setProviderOhipNo("11111");
        batch.recordTeleplanMspPractitioners(java.util.List.of("11111"));
        batch.recordTeleplanHtmlPractitioners(java.util.List.of("11111"));
        batch.setCreator("100001");
        when(billActivityDao.findCurrentByFilename(MSP_FILE)).thenReturn(List.of(batch));
        when(billActivityDao.findCurrentByFilename(HTML_FILE)).thenReturn(List.of(batch));
        providerDataDao = mock(ProviderDataDao.class);
        ProviderData ownProvider = new ProviderData();
        ownProvider.set("100001");
        ownProvider.setOhipNo("11111");
        when(providerDataDao.findByProviderNo("100001")).thenReturn(ownProvider);
        siteDao = mock(SiteDao.class);
        providerDao = mock(ProviderDao.class);
        Provider ownBillable = new Provider();
        ownBillable.setProviderNo("100001");
        ownBillable.setOhipNo("11111");
        when(providerDao.getBillableProvidersByOHIPNo("11111")).thenReturn(List.of(ownBillable));
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        logAction = mockStatic(LogAction.class);
    }

    @AfterEach
    void tearDown() {
        logAction.close();
        servlet.close();
        if (previousHome == null) {
            CarlosProperties.getInstance().remove("HOME_DIR");
        } else {
            CarlosProperties.getInstance().put("HOME_DIR", previousHome);
        }
    }

    private String download(String filename) throws IOException {
        if (filename != null) {
            request.addParameter("filename", filename);
        }
        return new DownloadBilling2Action(security, billActivityDao, providerDataDao, siteDao, providerDao).execute();
    }

    @Test
    void shouldStreamTheBatchFile_asAnAttachment() throws IOException {
        assertThat(download(MSP_FILE)).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentAsByteArray()).isEqualTo(MSP_TEXT.getBytes(StandardCharsets.ISO_8859_1));
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"" + MSP_FILE + "\"");
        assertThat(response.getContentLength()).isEqualTo(MSP_TEXT.length());
        logAction.verify(() -> LogAction.addLogStrict(eq("100001"), eq(LogConst.READ), eq(LogConst.CON_BILLING),
                eq(MSP_FILE), any(), nullable(String.class), nullable(String.class)));
    }

    @Test
    void shouldRefuseTheDownload_whenTheAuditRecordCannotBeWritten() throws IOException {
        logAction.when(() -> LogAction.addLogStrict(eq("100001"), eq(LogConst.READ), eq(LogConst.CON_BILLING),
                        eq(MSP_FILE), any(), nullable(String.class), nullable(String.class)))
                .thenThrow(new IllegalStateException("synthetic audit store failure"));

        assertThat(download(MSP_FILE)).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentType()).isNull();
    }

    @Test
    void shouldEnforceReportTypeBinding_whenTypeParameterIsProvided() throws IOException {
        request.setParameter("type", "msp");
        assertThat(download(MSP_FILE)).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);

        // Requesting the HTML file as type=msp must fail with 404.
        request = new MockHttpServletRequest("GET", "/carlos/billing/CA/BC/DownloadBilling");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        request.setParameter("type", "msp");
        response = new MockHttpServletResponse();
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        assertThat(download(HTML_FILE)).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getContentAsByteArray()).isEmpty();

        // Unknown type returns 400 before consulting persistence.
        request = new MockHttpServletRequest("GET", "/carlos/billing/CA/BC/DownloadBilling");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        request.setParameter("type", "invalid");
        response = new MockHttpServletResponse();
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        assertThat(download(MSP_FILE)).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldRefuseAnotherProvidersBatch_whenCallerOnlyHasBillingRead() throws IOException {
        when(security.hasPrivilege(info, "_admin.billing", "r", null)).thenReturn(false);
        BillActivity otherBatch = new BillActivity();
        otherBatch.setOhipFilename(MSP_FILE);
        otherBatch.setProviderOhipNo("22222");
        otherBatch.recordTeleplanMspPractitioners(java.util.List.of("22222"));
        otherBatch.recordTeleplanHtmlPractitioners(java.util.List.of("22222"));
        otherBatch.setCreator("200002");
        when(billActivityDao.findCurrentByFilename(MSP_FILE)).thenReturn(List.of(otherBatch));

        assertThat(download(MSP_FILE)).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldRefuseOutOfSiteBatch_whenMultisitePrivacyRestrictsBillingAdmin() throws IOException {
        when(security.hasPrivilege(info, "_site_access_privacy", "r", null)).thenReturn(true);
        ProviderData siteProvider = new ProviderData();
        siteProvider.set("100001");
        siteProvider.setOhipNo("11111");
        when(providerDataDao.findByProviderSite("100001")).thenReturn(List.of(siteProvider));
        BillActivity otherSiteBatch = new BillActivity();
        otherSiteBatch.setOhipFilename(MSP_FILE);
        otherSiteBatch.setProviderOhipNo("33333");
        otherSiteBatch.recordTeleplanMspPractitioners(java.util.List.of("33333"));
        otherSiteBatch.recordTeleplanHtmlPractitioners(java.util.List.of("33333"));
        otherSiteBatch.setCreator("300003");
        when(billActivityDao.findCurrentByFilename(MSP_FILE)).thenReturn(List.of(otherSiteBatch));

        try (MockedStatic<IsPropertiesOn> props = mockStatic(IsPropertiesOn.class)) {
            props.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);

            assertThat(download(MSP_FILE)).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldRefuse_withoutBillingRead() {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_admin.billing"), eq("r"), nullable(String.class))).thenReturn(false);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), nullable(String.class))).thenReturn(false);

        assertThatThrownBy(() -> download(MSP_FILE)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
        verifyNoInteractions(billActivityDao);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /** Anything but a single file name is refused before the batch list or the disk is consulted. */
    @ParameterizedTest
    @ValueSource(strings = {"", "../" + MSP_FILE, "sub/" + MSP_FILE, "..", ".hidden", "/etc/passwd", "a\\b"})
    void shouldAnswerBadRequest_forANameThatIsNotASingleFileName(String filename) throws IOException {
        assertThat(download(filename)).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(billActivityDao);
    }

    @Test
    void shouldAnswerBadRequest_whenNoFileIsNamed() throws IOException {
        assertThat(download(null)).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(billActivityDao);
    }

    /** HOME_DIR holds other billing output too; only a file a Teleplan batch names is served. */
    @Test
    void shouldAnswerNotFound_forAFileInHomeDirThatNoBatchNames() throws IOException {
        Files.writeString(homeDir.resolve("OTHER_FILE"), "FAKE other billing output", StandardCharsets.ISO_8859_1);

        assertThat(download("OTHER_FILE")).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldAnswerNotFound_whenTheBatchFileIsNotOnDisk() throws IOException {
        Files.delete(homeDir.resolve(MSP_FILE));

        assertThat(download(MSP_FILE)).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldAnswerNotFound_whenHomeDirIsNotConfigured() throws IOException {
        CarlosProperties.getInstance().remove("HOME_DIR");

        assertThat(download(MSP_FILE)).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldLinkEachBatchFile_toTheMappedDownloadWithItsNameEncoded() throws IOException {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/TeleplanSubmission.jsp"),
                StandardCharsets.UTF_8);
        assertThat(page)
                .contains("/billing/CA/BC/DownloadBilling?filename=${carlos:forUriComponent(billAct.ohipfilename)}")
                .contains("/billing/CA/BC/DownloadBilling?filename=${carlos:forUriComponent(billAct.htmlfilename)}")
                .doesNotContain("filename=${billAct.");
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-billing.xml"), StandardCharsets.UTF_8))
                .contains("<action name=\"billing/CA/BC/DownloadBilling\" "
                        + "class=\"io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.DownloadBilling2Action\"/>");
    }
}
