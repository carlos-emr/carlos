/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.commn.dao.BatchEligibilityDao;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimsErrorReportImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingObecOutputApplyService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileImportException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnErrorReportService;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.context.annotation.Scope;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the security-critical surface of {@link BillingDocumentErrorReportUploadController}.
 * The silent-failure-hunter agent flagged that this action mutates patient
 * demographic records via the {@code R*} branch. The action must reject
 * GET requests before file IO or DB-backed import/apply work begins. The
 * privilege remains {@code _billing w} because MOH return-file reconciliation
 * is a billing-write workflow even when the broader upload gate page requires
 * {@code _admin.billing w}.
 */
@DisplayName("BillingDocumentErrorReportUploadController")
@Tag("unit")
@Tag("billing")
class BillingDocumentErrorReportUploadControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private BatchEligibilityDao mockBatchEligibilityDao;
    @Mock private DemographicCustDao mockDemographicCustDao;
    @Mock private ProviderDao mockProviderDao;
    @Mock private BillingOnErrorReportService mockErrorReportService;
    @Mock private BillingClaimsErrorReportImportService mockImportService;
    @Mock private BillingObecOutputApplyService mockApplyService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private BillingDocumentErrorReportUploadController newAction() {
        return new BillingDocumentErrorReportUploadController(mockDemographicManager, mockBatchEligibilityDao, mockDemographicCustDao,
                mockProviderDao, mockErrorReportService, mockImportService, mockApplyService);
    }

    @Test
    void shouldBeBuiltAnew_forEveryRequest() {
        assertThat(BillingDocumentErrorReportUploadController.class).hasAnnotation(PageController.class);
        Scope scope = AnnotatedElementUtils.findMergedAnnotation(
                BillingDocumentErrorReportUploadController.class, Scope.class);
        assertThat(scope).isNotNull();
        assertThat(scope.value()).isEqualTo("prototype");
    }

    @Test
    void shouldRejectPathNames_whenLegacyFilenameSetterIsCalled() {
        BillingDocumentErrorReportUploadController action = newAction();

        assertThatThrownBy(() -> action.setFilename("../Rreport.txt"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("must not include a path");
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("filename", "Bsomething.txt");

        assertThatThrownBy(() -> DeclaredRights.check(newAction(), "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");

        // No DAO interaction on a security failure — the gate must be the
        // first line of defense before any file IO or DB lookup.
        verifyNoInteractions(mockDemographicManager, mockBatchEligibilityDao,
                mockDemographicCustDao, mockProviderDao, mockErrorReportService);
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissingEvenWithBlankFilename() {
        // Even the upload branch (blank filename → falls into saveFile path)
        // must hit the security gate first.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        // filename intentionally absent → upload branch

        assertThatThrownBy(() -> DeclaredRights.check(newAction(), "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");

        verifyNoInteractions(mockDemographicManager, mockBatchEligibilityDao,
                mockDemographicCustDao, mockProviderDao, mockErrorReportService);
    }

    @Test
    void shouldReturnError_whenBlankFilenameAndNoUploadedFile() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        // filename intentionally absent and no UploadedFilesAware callback.

        BillingDocumentErrorReportUploadController action = newAction();

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("error");
        assertThat(action.getActionErrors()).isNotEmpty();
    }

    @Test
    void shouldRejectUploadBranch_whenRequestIsGet() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("GET");

        BillingDocumentErrorReportUploadController action = newAction();

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockDemographicManager, mockBatchEligibilityDao,
                mockDemographicCustDao, mockProviderDao, mockErrorReportService);
    }

    @Test
    void shouldRejectClaimsErrorImport_whenRequestIsGet() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("GET");
        mockRequest.setParameter("filename", "Eclaims.err");

        BillingDocumentErrorReportUploadController action = newAction();

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockImportService, never()).importStream(any(), any());
    }

    @Test
    void shouldRejectObecApply_whenRequestIsGet() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("GET");
        mockRequest.setParameter("filename", "Rvalid.txt");

        BillingDocumentErrorReportUploadController action = newAction();

        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockApplyService, never()).applyOutputSpec(any(LoggedInInfo.class), anyList());
    }

    @Test
    void shouldAllowReadOnlyOutsideReport_whenFilenameRequestIsGet() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("GET");
        mockRequest.setParameter("filename", "Loutside.txt");

        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(inbox.resolve("Loutside.txt"), "outside report");

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("ONEDT_INBOX")).thenReturn(inbox.toString());
        when(props.getProperty("ONEDT_ARCHIVE")).thenReturn(archive.toString());
        when(props.getProperty("isNewONbilling", "")).thenReturn("");

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            BillingDocumentErrorReportUploadController action = newAction();

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("outside");
            assertThat(mockResponse.getStatus()).isEqualTo(200);
        }
    }

    @Test
    void shouldShowConfigurationError_whenMohReportDirectoryMissing() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("filename", "B12345.txt");

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("ONEDT_INBOX")).thenReturn("");
        when(props.getProperty("ONEDT_ARCHIVE")).thenReturn(null);
        when(props.getProperty("isNewONbilling", "")).thenReturn("");

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            BillingDocumentErrorReportUploadController action = newAction();

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("error");
            assertThat(action.getActionErrors())
                    .anySatisfy(error -> assertThat(error).contains("directory is not configured"));
        }
    }

    @Test
    void shouldShowFileAccessError_whenMohReportMissingFromInboxAndArchive() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("filename", "Bmissing.txt");

        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("ONEDT_INBOX")).thenReturn(inbox.toString());
        when(props.getProperty("ONEDT_ARCHIVE")).thenReturn(archive.toString());
        when(props.getProperty("isNewONbilling", "")).thenReturn("");

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            BillingDocumentErrorReportUploadController action = newAction();

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("error");
            assertThat(action.getActionErrors())
                    .anySatisfy(error -> assertThat(error).contains("could not be read"));
        }
    }

    @Test
    void shouldShowImportError_whenClaimsErrorReportImportFails() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("filename", "Eclaims.err");

        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(inbox.resolve("Eclaims.err"), "E malformed fixed-width report");

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("ONEDT_INBOX")).thenReturn(inbox.toString());
        when(props.getProperty("ONEDT_ARCHIVE")).thenReturn(archive.toString());
        when(props.getProperty("isNewONbilling", "")).thenReturn("true");

        when(mockImportService.importStream(any(), eq("Eclaims.err")))
                .thenThrow(new BillingFileImportException("malformed Eclaims.err", new RuntimeException("bad row")));

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            BillingDocumentErrorReportUploadController action = newAction();

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("error");
            assertThat(action.getActionErrors())
                    .anySatisfy(error -> assertThat(error).contains("import failed"));
            assertThat(action.getActionErrors())
                    .noneSatisfy(error -> assertThat(error).contains("incorrect"));
        }
    }

    @Test
    void shouldNotApplyObecOutputSpec_whenRReportParseVerdictIsFalse() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockDemographicManager.searchByHealthCard(any(LoggedInInfo.class), any()))
                .thenReturn(java.util.List.of());
        mockRequest.setParameter("filename", "Rpartial.txt");

        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(archive.resolve("Rpartial.txt"), "1234567890AB05\n");
        Files.writeString(inbox.resolve("Rpartial.txt"),
                fixedWidthLine("1234567890", "AB", "05", "20261231", "Second") + "\n"
                        + "9999999999AB05too-short\n");

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("ONEDT_INBOX")).thenReturn(inbox.toString());
        when(props.getProperty("ONEDT_ARCHIVE")).thenReturn(archive.toString());
        when(props.getProperty("isNewONbilling", "")).thenReturn("");

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            BillingDocumentErrorReportUploadController action = newAction();

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("error");
            assertThat(action.getActionErrors()).containsExactly("Invalid record length at record 2. No records applied (2 read).");
            verify(mockApplyService, never()).applyOutputSpec(any(LoggedInInfo.class), anyList());
        }
    }

    @Test
    void shouldExposeObecApplyResult_whenApplyRollsBack() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockDemographicManager.searchByHealthCard(any(LoggedInInfo.class), any()))
                .thenReturn(java.util.List.of());
        mockRequest.setParameter("filename", "Rvalid.txt");

        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(inbox.resolve("Rvalid.txt"),
                fixedWidthLine("1234567890", "AB", "05", "20261231", "Second") + "\n");

        doThrow(new RuntimeException("db failed"))
                .when(mockApplyService).applyOutputSpec(any(LoggedInInfo.class), anyList());

        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("ONEDT_INBOX")).thenReturn(inbox.toString());
        when(props.getProperty("ONEDT_ARCHIVE")).thenReturn(archive.toString());
        when(props.getProperty("isNewONbilling", "")).thenReturn("");

        try (MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class)) {
            propsMock.when(CarlosProperties::getInstance).thenReturn(props);

            BillingDocumentErrorReportUploadController action = newAction();

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("error");
            assertThat(action.getActionErrors()).containsExactly(
                    "Output specification apply rolled back. No records applied (1 read).");
            Object result = mockRequest.getAttribute("obecApplyResult");
            assertThat(result).isInstanceOf(BillingObecOutputApplyService.ApplyResult.class);
            BillingObecOutputApplyService.ApplyResult applyResult =
                    (BillingObecOutputApplyService.ApplyResult) result;
            assertThat(applyResult.getAppliedCount()).isZero();
            assertThat(applyResult.getSkippedCount()).isEqualTo(1);
            assertThat(applyResult.getReasons()).anySatisfy(reason ->
                    assertThat(reason).contains("rolled back"));
        }
    }

    @Test
    void shouldRenderObecApplyResult_whenWholeFileRejectedWithoutAttemptedRows() throws Exception {
        String jsp = Files.readString(Path.of(
                "src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingEAreport.jsp"));

        assertThat(jsp).contains("not empty obecApplyResult");
        assertThat(jsp).contains("not empty obecApplyResult.reasons");
        assertThat(jsp)
                .doesNotContain("not empty obecApplyResult and obecApplyResult.skippedCount gt 0");
    }

    @Test
    void shouldStoreUnderNumberedName_whenDocumentDirHoldsADifferentFileWithTheUploadedName() throws Exception {
        grantBillingWrite();
        Files.writeString(documents().resolve("X1234.001"), "old bytes");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        }

        assertThat(documents().resolve("X1234.001")).hasContent("old bytes");
        assertThat(documents().resolve("X1234.001-2")).hasContent(xRecord("NEWFILE00001"));
        assertThat(inbox().resolve("X1234.001-2")).hasContent(xRecord("NEWFILE00001"));
        assertThat(inbox().resolve("X1234.001")).doesNotExist();
        @SuppressWarnings("unchecked")
        List<String> messages = (List<String>) mockRequest.getAttribute("messages");
        assertThat(messages).anySatisfy(message -> assertThat(message).contains("NEWFILE00001"));
        assertThat(mockRequest.getAttribute("reportInboxNameTaken")).isNull();
    }

    @Test
    void shouldReuseTheName_whenTheSameReportIsUploadedAgain() throws Exception {
        grantBillingWrite();
        Files.writeString(documents().resolve("X1234.001"), xRecord("NEWFILE00001"));
        Files.writeString(inbox().resolve("X1234.001"), xRecord("NEWFILE00001"));

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        }

        assertThat(documents().resolve("X1234.001-2")).doesNotExist();
        assertThat(inbox().resolve("X1234.001-2")).doesNotExist();
        assertThat(mockRequest.getAttribute("reportInboxNameTaken")).isNull();
    }

    @Test
    void shouldWarnAndStillShowReport_whenTheInboxHoldsADifferentFileUnderTheStoredName() throws Exception {
        grantBillingWrite();
        Files.writeString(inbox().resolve("X1234.001"), "other");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
            assertThat(action.getActionErrors()).isEmpty();
        }

        assertThat(mockRequest.getAttribute("reportInboxNameTaken")).isEqualTo("X1234.001");
        assertThat(inbox().resolve("X1234.001")).hasContent("other");
        assertThat(documents().resolve("X1234.001")).hasContent(xRecord("NEWFILE00001"));
        assertThat(mockRequest.getAttribute("ReportName")).isEqualTo("Claim File Rejection Report");
    }

    @Test
    void shouldRefuseOutsideUseReport_whenTheInboxHoldsADifferentFileUnderTheStoredName() throws Exception {
        grantBillingWrite();
        Files.writeString(inbox().resolve("L1234.001"), "another outside use report");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "L1234.001", "outside use report");

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors()).containsExactly(
                    "This outside use report was not opened: the MOH inbox already holds a different file named "
                            + "L1234.001. Nothing was overwritten.");
        }

        assertThat(inbox().resolve("L1234.001")).hasContent("another outside use report");
        assertThat(mockRequest.getAttribute("filename")).isNull();
    }

    @Test
    void shouldOpenTheStoredOutsideUseReport_whenTheUploadIsStoredUnderANumberedName() throws Exception {
        grantBillingWrite();
        Files.writeString(documents().resolve("L1234.001"), "an older outside use report");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "L1234.001", "outside use report");

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo("outside");
        }

        // The billingLreport chain reads the inbox by this name, so it must be the stored one.
        assertThat(mockRequest.getAttribute("filename")).isEqualTo("L1234.001-2");
        assertThat(inbox().resolve("L1234.001-2")).hasContent("outside use report");
        assertThat(documents().resolve("L1234.001")).hasContent("an older outside use report");
    }

    @Test
    void shouldWriteNothing_whenTheUploadedNameHasAnUnsupportedPrefix() throws Exception {
        grantBillingWrite();

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = spy(newAction());
            doReturn("The File format is incorrect! Report cannot be generated.")
                    .when(action).getText("errors.incorrectFileFormat");
            uploading(action, "Q1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors())
                    .containsExactly("The File format is incorrect! Report cannot be generated.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldWriteNothing_whenTheUploadedNamePrefixIsLowerCase() throws Exception {
        grantBillingWrite();

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = spy(newAction());
            doReturn("The File format is incorrect! Report cannot be generated.")
                    .when(action).getText("errors.incorrectFileFormat");
            uploading(action, "x1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors())
                    .containsExactly("The File format is incorrect! Report cannot be generated.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldWriteNothing_whenTheInboxIsNotConfigured() throws Exception {
        grantBillingWrite();

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), null)) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(documents()).isEmptyDirectory();
    }

    @Test
    void shouldWriteNothing_whenTheInboxFolderDoesNotExist() throws Exception {
        grantBillingWrite();

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), tempDir.resolve("no-such-inbox"))) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(tempDir.resolve("no-such-inbox")).doesNotExist();
    }

    @Test
    void shouldWriteNothing_whenTheInboxIsNotADirectory() throws Exception {
        grantBillingWrite();
        Path notADirectory = Files.writeString(tempDir.resolve("inbox-file"), "a regular file");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), notADirectory)) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(notADirectory).hasContent("a regular file");
    }

    @Test
    void shouldWriteNothing_whenTheDocumentDirIsNotConfigured() throws Exception {
        grantBillingWrite();

        try (MockedStatic<CarlosProperties> ignored = mohProperties(null, inbox())) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldWriteNothing_whenTheDocumentDirIsNotADirectory() throws Exception {
        grantBillingWrite();
        Path notADirectory = Files.writeString(tempDir.resolve("documents-file"), "a regular file");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(notADirectory, inbox())) {
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(inbox()).isEmptyDirectory();
        assertThat(notADirectory).hasContent("a regular file");
    }

    @Test
    void shouldWriteNothing_whenPathValidationRefusesTheUploadedName() throws Exception {
        grantBillingWrite();
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");
        UploadedFile uploaded = mock(UploadedFile.class);
        when(uploaded.getAbsolutePath()).thenReturn(upload.toString());
        // A blocked final extension: withUploadedFiles takes the browser's name without the setter's check.
        when(uploaded.getOriginalName()).thenReturn("X1234.jsp");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = newAction();
            action.withUploadedFiles(List.of(uploaded));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors()).containsExactly("MOH report file could not be read.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldShowFileAccessError_whenTheInboxCopyFails() throws Exception {
        grantBillingWrite();

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox());
             MockedStatic<MohFileStore> store = mockStatic(MohFileStore.class, Mockito.CALLS_REAL_METHODS)) {
            store.when(() -> MohFileStore.copyToInbox(any(Path.class), any(String.class), any(File.class)))
                    .thenReturn(MohFileStore.InboxCopy.FAILED);
            BillingDocumentErrorReportUploadController action = uploading(newAction(), "X1234.001", xRecord("NEWFILE00001"));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors()).containsExactly("MOH report file could not be read.");
        }

        assertThat(mockRequest.getAttribute("messages")).isNull();
    }

    @Test
    void shouldWriteNothing_whenTheUploadedNameHasNoFileNamePart() throws Exception {
        grantBillingWrite();
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");
        UploadedFile uploaded = mock(UploadedFile.class);
        when(uploaded.getAbsolutePath()).thenReturn(upload.toString());
        when(uploaded.getOriginalName()).thenReturn("reports/");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = spy(newAction());
            doReturn("The File format is incorrect! Report cannot be generated.")
                    .when(action).getText("errors.incorrectFileFormat");
            action.withUploadedFiles(List.of(uploaded));

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors())
                    .containsExactly("The File format is incorrect! Report cannot be generated.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldShowFormatError_whenTheStoredReportCannotBeRead() throws Exception {
        grantBillingWrite();

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            BillingDocumentErrorReportUploadController action = spy(newAction());
            doReturn("The File format is incorrect! Report cannot be generated.")
                    .when(action).getText("errors.incorrectFileFormat");
            // A record too short for its type-2 fields: the X report cannot be generated.
            uploading(action, "X1234.001", "HX2 short");

            assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.ERROR);
            assertThat(action.getActionErrors())
                    .containsExactly("The File format is incorrect! Report cannot be generated.");
        }

        // The file is stored before it is read; reading it is what failed.
        assertThat(documents().resolve("X1234.001")).hasContent("HX2 short");
    }

    @Test
    void shouldReportSaveFailure_whenTheUploadedFileIsGone() throws Exception {
        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            assertThat(BillingDocumentErrorReportUploadController.saveFile(
                    tempDir.resolve("missing.tmp").toFile(), "X1234.001")).isFalse();
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldReportSaveSuccess_whenTheUploadIsStoredAndCopied() throws Exception {
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");

        try (MockedStatic<CarlosProperties> ignored = mohProperties(documents(), inbox())) {
            assertThat(BillingDocumentErrorReportUploadController.saveFile(upload.toFile(), "B1234.001")).isTrue();
        }

        assertThat(documents().resolve("B1234.001")).hasContent("report");
        assertThat(inbox().resolve("B1234.001")).hasContent("report");
    }

    private void grantBillingWrite() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    private Path documents() throws Exception {
        Path documents = tempDir.resolve("documents");
        return Files.isDirectory(documents) ? documents : Files.createDirectory(documents);
    }

    private Path inbox() throws Exception {
        Path inbox = tempDir.resolve("inbox");
        return Files.isDirectory(inbox) ? inbox : Files.createDirectory(inbox);
    }

    /** CarlosProperties naming the two folders an upload is written to; {@code null} leaves one unset. */
    private static MockedStatic<CarlosProperties> mohProperties(Path documentDir, Path inboxDir) {
        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("DOCUMENT_DIR")).thenReturn(documentDir == null ? null : documentDir.toString());
        when(props.getProperty("ONEDT_INBOX")).thenReturn(inboxDir == null ? null : inboxDir.toString());
        when(props.getProperty("isNewONbilling", "")).thenReturn("");
        MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class);
        propsMock.when(CarlosProperties::getInstance).thenReturn(props);
        return propsMock;
    }

    /** Hands the action an upload: a temp file and the name the browser sent. */
    private BillingDocumentErrorReportUploadController uploading(BillingDocumentErrorReportUploadController action,
                                                              String name, String content) throws Exception {
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), content);
        action.setFile1(upload.toFile());
        action.setFile1FileName(name);
        return action;
    }

    /** One 60-character claim-file-rejection record of type 2, naming {@code mailFile} at 8-20. */
    private static String xRecord(String mailFile) {
        StringBuilder line = new StringBuilder(" ".repeat(60));
        replace(line, 0, "HX2");
        replace(line, 8, mailFile);
        replace(line, 25, "20261201");
        replace(line, 38, "101500");
        replace(line, 50, "20261202");
        return line.toString();
    }

    private static String fixedWidthLine(String hin, String version, String response,
                                         String expiry, String secondName) {
        StringBuilder line = new StringBuilder(" ".repeat(110));
        replace(line, 0, hin);
        replace(line, 10, version);
        replace(line, 12, response);
        replace(line, 27, expiry);
        replace(line, 85, String.format("%-20s", secondName));
        return line.toString();
    }

    private static void replace(StringBuilder target, int start, String value) {
        target.replace(start, start + value.length(), value);
    }
}
