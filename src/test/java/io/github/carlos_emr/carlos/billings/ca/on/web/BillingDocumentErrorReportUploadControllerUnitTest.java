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
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingClaimsErrorReportImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileImportException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingObecOutputApplyService;
import io.github.carlos_emr.carlos.billings.ca.on.service.MohReportImportService;
import io.github.carlos_emr.carlos.commn.dao.BatchEligibilityDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the security-critical surface of {@link BillingDocumentErrorReportUploadController}.
 * A report of the kind {@code R} changes health card versions of patients, so nothing here may answer a GET, and the
 * right is asked for before a file is read or anything is imported. It is {@code _billing w}, less than for the pages
 * that lead here, because those who bill reconcile with the return files.
 */
@DisplayName("BillingDocumentErrorReportUploadController")
@Tag("unit")
@Tag("billing")
class BillingDocumentErrorReportUploadControllerUnitTest extends CarlosUnitTestBase {

    private static final String REPORT = "billing/CA/ON/billingEAreport";
    private static final String FORM = "billing/CA/ON/billingOBECEA";
    private static final String OUTSIDE_USE_REPORT = "forward:/billing/CA/ON/billingLreport";

    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private BatchEligibilityDao mockBatchEligibilityDao;
    @Mock private ProviderDao mockProviderDao;
    @Mock private BillingClaimsErrorReportImportService mockImportService;
    @Mock private BillingObecOutputApplyService mockApplyService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private final Model model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messages();
    private BillingDocumentErrorReportUploadController controller;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        controller = new BillingDocumentErrorReportUploadController(new MohReportImportService(mockDemographicManager,
                mockBatchEligibilityDao, mockProviderDao, mockImportService, mockApplyService));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    /** Both ways can write, so none of them answers a GET, whatever kind of report it asks for. */
    @Test
    void shouldAnswerOnlyPosts_forUploadAndOpen() {
        for (String handler : List.of("upload", "open")) {
            assertThat(DeclaredMethods.of(BillingDocumentErrorReportUploadController.class, handler)).as(handler)
                    .containsExactly("POST");
        }
    }

    @Test
    void shouldThrowSecurityException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        for (String handler : List.of("upload", "open")) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            assertThatThrownBy(() -> DeclaredRights.check(controller, handler, mockSecurityInfoManager, request)).as(handler)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
        }
    }

    @Test
    void shouldReturnToTheForm_whenNoFileWasUploaded() {
        assertThat(controller.upload(null, mockLoggedInInfo, model, messages)).isEqualTo(FORM);
        assertThat(messages.errors()).containsExactly("No report file was uploaded.");
    }

    @Test
    void shouldReturnToTheFormWithTheReason_whenTheUploadedFileIsEmpty() {
        UploadRefusedException refused = new UploadRefusedException(
                List.of(new UploadRefusal("upload.refused.emptyFile", List.of("X1234.001"))));

        assertThat(controller.refused(refused, messages)).isEqualTo(FORM);
        assertThat(messages.errors()).containsExactly("The file \"X1234.001\" is empty.");
    }

    /** The page of the MOH files sends names from its list, which never have a folder. */
    @Test
    void shouldRefuseAPath_whenAStoredReportIsOpened() {
        assertThatThrownBy(() -> open("../Rreport.txt"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("must not include a path");
        verifyNoInteractions(mockDemographicManager, mockBatchEligibilityDao, mockProviderDao, mockImportService,
                mockApplyService);
    }

    @Test
    void shouldHandOverToTheOutsideUsePage_whenAStoredOutsideUseReportIsOpened() throws Exception {
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(archive.resolve("Loutside.txt"), "outside report");

        try (MockedStatic<CarlosProperties> _ = storedReports(inbox(), archive, "")) {
            assertThat(open("Loutside.txt")).isEqualTo(OUTSIDE_USE_REPORT);
        }

        assertThat(model.getAttribute("filename")).isEqualTo("Loutside.txt");
    }

    @Test
    void shouldShowConfigurationError_whenMohReportDirectoryMissing() throws Exception {
        try (MockedStatic<CarlosProperties> _ = storedReports(null, null, "")) {
            assertThat(open("B12345.txt")).isEqualTo(FORM);
            assertThat(messages.errors())
                    .anySatisfy(error -> assertThat(error).contains("directory is not configured"));
        }
    }

    @Test
    void shouldShowFileAccessError_whenMohReportMissingFromInboxAndArchive() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        try (MockedStatic<CarlosProperties> _ = storedReports(inbox, archive, "")) {
            assertThat(open("Bmissing.txt")).isEqualTo(FORM);
            assertThat(messages.errors())
                    .anySatisfy(error -> assertThat(error).contains("could not be read"));
        }
    }

    @Test
    void shouldShowImportError_whenClaimsErrorReportImportFails() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(inbox.resolve("Eclaims.err"), "E malformed fixed-width report");

        when(mockImportService.importStream(any(), eq("Eclaims.err")))
                .thenThrow(new BillingFileImportException("malformed Eclaims.err", new RuntimeException("bad row")));

        try (MockedStatic<CarlosProperties> _ = storedReports(inbox, archive, "true")) {
            assertThat(open("Eclaims.err")).isEqualTo(FORM);
            assertThat(messages.errors())
                    .anySatisfy(error -> assertThat(error).contains("import failed"));
            assertThat(messages.errors())
                    .noneSatisfy(error -> assertThat(error).contains("incorrect"));
        }
    }

    @Test
    void shouldNotFallBackToArchive_whenInboxClaimsErrorReportImportFails() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(inbox.resolve("Eboth.err"), "E malformed inbox report");
        Files.writeString(archive.resolve("Eboth.err"), "E archive report with same name");

        when(mockImportService.importStream(any(), eq("Eboth.err")))
                .thenThrow(new BillingFileImportException("malformed Eboth.err", new RuntimeException("bad row")));

        try (MockedStatic<CarlosProperties> _ = storedReports(inbox, archive, "true")) {
            assertThat(open("Eboth.err")).isEqualTo(FORM);
            assertThat(messages.errors())
                    .anySatisfy(error -> assertThat(error).contains("import failed"));
            verify(mockImportService, org.mockito.Mockito.times(1)).importStream(any(), eq("Eboth.err"));
        }
    }

    @Test
    void shouldNotApplyObecOutputSpec_whenRReportParseVerdictIsFalse() throws Exception {
        when(mockDemographicManager.searchByHealthCard(any(LoggedInInfo.class), any()))
                .thenReturn(java.util.List.of());

        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(archive.resolve("Rpartial.txt"), "1234567890AB05\n");
        Files.writeString(inbox.resolve("Rpartial.txt"),
                fixedWidthLine("1234567890", "AB", "05", "20261231", "Second") + "\n"
                        + "9999999999AB05too-short\n");

        try (MockedStatic<CarlosProperties> _ = storedReports(inbox, archive, "")) {
            assertThat(open("Rpartial.txt")).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly("Invalid record length at record 2. No records applied (2 read).");
            verify(mockApplyService, never()).applyOutputSpec(any(LoggedInInfo.class), anyList());
        }
    }

    @Test
    void shouldExposeObecApplyResult_whenApplyRollsBack() throws Exception {
        when(mockDemographicManager.searchByHealthCard(any(LoggedInInfo.class), any()))
                .thenReturn(java.util.List.of());

        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path archive = Files.createDirectory(tempDir.resolve("archive"));
        Files.writeString(inbox.resolve("Rvalid.txt"),
                fixedWidthLine("1234567890", "AB", "05", "20261231", "Second") + "\n");

        doThrow(new RuntimeException("db failed"))
                .when(mockApplyService).applyOutputSpec(any(LoggedInInfo.class), anyList());

        try (MockedStatic<CarlosProperties> _ = storedReports(inbox, archive, "")) {
            assertThat(open("Rvalid.txt")).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly(
                    "Output specification apply rolled back. No records applied (1 read).");
            Object result = model.getAttribute("obecApplyResult");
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
        Files.writeString(documents().resolve("X1234.001"), "old bytes");

        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(REPORT);
        }

        assertThat(documents().resolve("X1234.001")).hasContent("old bytes");
        assertThat(documents().resolve("X1234.001-2")).hasContent(xRecord("NEWFILE00001"));
        assertThat(inbox().resolve("X1234.001-2")).hasContent(xRecord("NEWFILE00001"));
        assertThat(inbox().resolve("X1234.001")).doesNotExist();
        @SuppressWarnings("unchecked")
        List<String> rejections = (List<String>) model.getAttribute("messages");
        assertThat(rejections).anySatisfy(message -> assertThat(message).contains("NEWFILE00001"));
        assertThat(model.getAttribute("reportInboxNameTaken")).isNull();
    }

    @Test
    void shouldShowTheRejectedRecordAsItIs_whenAClaimFileIsRejected() throws Exception {
        StringBuilder rejected = new StringBuilder(" ".repeat(76));
        replace(rejected, 0, "HX1");
        replace(rejected, 3, "INVALID RECORD");
        replace(rejected, 23, "00079");
        replace(rejected, 28, "VEH");
        replace(rejected, 39, "HEB V03D2026 1/2 + 50% & <FAKE>");

        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("X1234.001", rejected.toString())).isEqualTo(REPORT);
        }

        assertThat((List<?>) model.getAttribute("messages"))
                .anySatisfy(line -> assertThat((String) line).startsWith("M01 | INVALID RECORD").contains("HEB V03D2026 1/2 + 50% & <FAKE>"));
    }

    @Test
    void shouldReuseTheName_whenTheSameReportIsUploadedAgain() throws Exception {
        Files.writeString(documents().resolve("X1234.001"), xRecord("NEWFILE00001"));
        Files.writeString(inbox().resolve("X1234.001"), xRecord("NEWFILE00001"));

        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(REPORT);
        }

        assertThat(documents().resolve("X1234.001-2")).doesNotExist();
        assertThat(inbox().resolve("X1234.001-2")).doesNotExist();
        assertThat(model.getAttribute("reportInboxNameTaken")).isNull();
    }

    @Test
    void shouldWarnAndStillShowReport_whenTheInboxHoldsADifferentFileUnderTheStoredName() throws Exception {
        Files.writeString(inbox().resolve("X1234.001"), "other");

        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(REPORT);
            assertThat(messages.errors()).isEmpty();
        }

        assertThat(model.getAttribute("reportInboxNameTaken")).isEqualTo("X1234.001");
        assertThat(inbox().resolve("X1234.001")).hasContent("other");
        assertThat(documents().resolve("X1234.001")).hasContent(xRecord("NEWFILE00001"));
        assertThat(model.getAttribute("ReportName")).isEqualTo("Claim File Rejection Report");
    }

    @Test
    void shouldRefuseOutsideUseReport_whenTheInboxHoldsADifferentFileUnderTheStoredName() throws Exception {
        Files.writeString(inbox().resolve("L1234.001"), "another outside use report");

        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("L1234.001", "outside use report")).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly(
                    "This outside use report was not opened: the MOH inbox already holds a different file named "
                            + "L1234.001. Nothing was overwritten.");
        }

        assertThat(inbox().resolve("L1234.001")).hasContent("another outside use report");
        assertThat(model.getAttribute("filename")).isNull();
    }

    @Test
    void shouldOpenTheStoredOutsideUseReport_whenTheUploadIsStoredUnderANumberedName() throws Exception {
        Files.writeString(documents().resolve("L1234.001"), "an older outside use report");

        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("L1234.001", "outside use report")).isEqualTo(OUTSIDE_USE_REPORT);
        }

        // The billingLreport chain reads the inbox by this name, so it must be the stored one.
        assertThat(model.getAttribute("filename")).isEqualTo("L1234.001-2");
        assertThat(inbox().resolve("L1234.001-2")).hasContent("outside use report");
        assertThat(documents().resolve("L1234.001")).hasContent("an older outside use report");
    }

    @Test
    void shouldWriteNothing_whenTheUploadedNameHasAnUnsupportedPrefix() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("Q1234.001", xRecord("NEWFILE00001"))).isEqualTo(FORM);
            assertThat(messages.errors())
                    .containsExactly("The File format is incorrect! Report cannot be generated.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldWriteNothing_whenTheUploadedNamePrefixIsLowerCase() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("x1234.001", xRecord("NEWFILE00001"))).isEqualTo(FORM);
            assertThat(messages.errors())
                    .containsExactly("The File format is incorrect! Report cannot be generated.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldWriteNothing_whenTheInboxIsNotConfigured() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), null)) {
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(documents()).isEmptyDirectory();
    }

    @Test
    void shouldWriteNothing_whenTheInboxFolderDoesNotExist() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), tempDir.resolve("no-such-inbox"))) {
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(tempDir.resolve("no-such-inbox")).doesNotExist();
    }

    @Test
    void shouldWriteNothing_whenTheInboxIsNotADirectory() throws Exception {
        Path notADirectory = Files.writeString(tempDir.resolve("inbox-file"), "a regular file");

        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), notADirectory)) {
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(notADirectory).hasContent("a regular file");
    }

    @Test
    void shouldWriteNothing_whenTheDocumentDirIsNotConfigured() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(null, inbox())) {
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldWriteNothing_whenTheDocumentDirIsNotADirectory() throws Exception {
        Path notADirectory = Files.writeString(tempDir.resolve("documents-file"), "a regular file");

        try (MockedStatic<CarlosProperties> _ = mohProperties(notADirectory, inbox())) {
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly("MOH report directory is not configured.");
        }

        assertThat(inbox()).isEmptyDirectory();
        assertThat(notADirectory).hasContent("a regular file");
    }

    @Test
    void shouldWriteNothing_whenPathValidationRefusesTheUploadedName() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("X1234.jsp", "report")).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly("MOH report file could not be read.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldShowFileAccessError_whenTheInboxCopyFails() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox());
             MockedStatic<MohFileStore> store = mockStatic(MohFileStore.class, Mockito.CALLS_REAL_METHODS)) {
            store.when(() -> MohFileStore.copyToInbox(any(Path.class), any(String.class), any(File.class)))
                    .thenReturn(MohFileStore.InboxCopy.FAILED);
            assertThat(upload("X1234.001", xRecord("NEWFILE00001"))).isEqualTo(FORM);
            assertThat(messages.errors()).containsExactly("MOH report file could not be read.");
        }

        assertThat(model.getAttribute("messages")).isNull();
    }

    @Test
    void shouldWriteNothing_whenTheUploadedNameHasNoFileNamePart() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(upload("reports/", "report")).isEqualTo(FORM);
            assertThat(messages.errors())
                    .containsExactly("The File format is incorrect! Report cannot be generated.");
        }

        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldShowFormatError_whenTheStoredReportCannotBeRead() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            // A record too short for its type-2 fields: the X report cannot be generated.
            assertThat(upload("X1234.001", "HX2 short")).isEqualTo(FORM);
            assertThat(messages.errors())
                    .containsExactly("The File format is incorrect! Report cannot be generated.");
        }

        // The file is stored before it is read; reading it is what failed.
        assertThat(documents().resolve("X1234.001")).hasContent("HX2 short");
    }

    @Test
    void shouldShowFileAccessError_whenTheUploadedFileIsGone() throws Exception {
        MultipartFile report = spy(new MockMultipartFile("file1", "X1234.001", "text/plain", new byte[0]));
        doThrow(new NoSuchFileException("FAKE.tmp")).when(report).transferTo(any(Path.class));

        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            assertThat(controller.upload(report, mockLoggedInInfo, model, messages)).isEqualTo(FORM);
        }

        assertThat(messages.errors()).containsExactly("MOH report file could not be read.");
        assertThat(documents()).isEmptyDirectory();
        assertThat(inbox()).isEmptyDirectory();
    }

    @Test
    void shouldStoreAndCopyTheReport_forABatchAcknowledgement() throws Exception {
        try (MockedStatic<CarlosProperties> _ = mohProperties(documents(), inbox())) {
            upload("B1234.001", "report");
        }

        assertThat(documents().resolve("B1234.001")).hasContent("report");
        assertThat(inbox().resolve("B1234.001")).hasContent("report");
    }

    private String upload(String name, String content) {
        return controller.upload(
                new MockMultipartFile("file1", name, "text/plain", content.getBytes(StandardCharsets.UTF_8)),
                mockLoggedInInfo, model, messages);
    }

    private String open(String name) {
        return controller.open(name, mockLoggedInInfo, model, messages);
    }

    private Path documents() throws Exception {
        Path documents = tempDir.resolve("documents");
        return Files.isDirectory(documents) ? documents : Files.createDirectory(documents);
    }

    private Path inbox() throws Exception {
        Path inbox = tempDir.resolve("inbox");
        return Files.isDirectory(inbox) ? inbox : Files.createDirectory(inbox);
    }

    /** CarlosProperties naming the two folders a stored report is looked for in; {@code null} leaves one unset. */
    private static MockedStatic<CarlosProperties> storedReports(Path inboxDir, Path archiveDir, String newBilling) {
        CarlosProperties props = mock(CarlosProperties.class);
        when(props.getProperty("ONEDT_INBOX")).thenReturn(inboxDir == null ? "" : inboxDir.toString());
        when(props.getProperty("ONEDT_ARCHIVE")).thenReturn(archiveDir == null ? null : archiveDir.toString());
        when(props.getProperty("isNewONbilling", "")).thenReturn(newBilling);
        MockedStatic<CarlosProperties> propsMock = mockStatic(CarlosProperties.class);
        propsMock.when(CarlosProperties::getInstance).thenReturn(props);
        return propsMock;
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
