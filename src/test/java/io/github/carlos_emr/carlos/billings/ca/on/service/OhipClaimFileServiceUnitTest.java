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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONDiskNameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFilenameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONHeaderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONDiskName;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFilename;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipSimulationViewModel;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao.ClaimDiskLink;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DateRange;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Pins the {@code BillingFileWriteException} contract on the
 * {@link OhipClaimFileService} write-path: {@code writeFile} and
 * {@code writeHtml} must surface I/O failures rather than swallow them. The
 * 590-line service had no test partner before this refactor, so any regression
 * that demoted these throws to a swallow would otherwise pass CI silently.
 *
 * <p>The write path also validates generated filenames with
 * {@code PathValidationUtils}; traversal attempts must fail before opening the
 * target stream.</p>
 */
@DisplayName("OhipClaimFileService write-path")
@Tag("unit")
@Tag("billing")
class OhipClaimFileServiceUnitTest {

    @TempDir
    Path tempDir;

    private OhipClaimFileService service;
    private BillingONHeaderDao headerDao;
    private DemographicManager demographicManager;
    private BillingONCHeader1Dao cheaderDao;
    private BillingONItemDao itemDao;
    private BillingServiceDao billingServiceDao;
    private BillingOnLookupService lookupService;
    private BillingONDiskNameDao diskNameDao;
    private BillingONFilenameDao filenameDao;
    private SiteDao siteDao;
    private Object homeDirBefore;

    @BeforeEach
    void setUp() {
        demographicManager = mock(DemographicManager.class);
        cheaderDao = mock(BillingONCHeader1Dao.class);
        headerDao = mock(BillingONHeaderDao.class);
        filenameDao = mock(BillingONFilenameDao.class);
        siteDao = mock(SiteDao.class);
        itemDao = mock(BillingONItemDao.class);
        billingServiceDao = mock(BillingServiceDao.class);
        diskNameDao = mock(BillingONDiskNameDao.class);
        lookupService = mock(BillingOnLookupService.class);

        // The constructor pre-caches site short names; an empty list keeps
        // the constructor work to a minimum without touching the database.
        when(siteDao.getAllSites()).thenReturn(Collections.emptyList());

        service = newWriter();

        // Point HOME_DIR at the temp dir; the service concats home_dir +
        // ohipFilename literally, so the path must end with a separator.
        homeDirBefore = CarlosProperties.getInstance().get("HOME_DIR");
        CarlosProperties.getInstance().setProperty(
                "HOME_DIR", tempDir.toString() + File.separator);
    }

    @AfterEach
    void tearDown() {
        if (homeDirBefore == null) {
            CarlosProperties.getInstance().remove("HOME_DIR");
        } else {
            CarlosProperties.getInstance().put("HOME_DIR", homeDirBefore);
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "HEB1\r\nHEE1\r", "HEB1\r\nHEE1\rHEB2\r\nHEE2\r"})
    void shouldPreserveBatchBoundariesAndTerminateOnlyNonemptyFiles_whenCreatingAndRegenerating(String body)
            throws IOException {
        service.setOhipFilename("HC123456.001");
        Path claim = tempDir.resolve("HC123456.001");
        byte[] expected = (body.isEmpty() ? "" : body + "\032").getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        try (var files = new BillingOutputFiles.NewFiles()) {
            service.writeNewFile(body, files);
        }
        assertThat(Files.readAllBytes(claim)).isEqualTo(expected);

        Files.writeString(claim, "old file");
        service.writeFile(body);
        assertThat(Files.readAllBytes(claim)).isEqualTo(expected);
    }

    @Test
    void shouldThrowBillingFileWriteException_whenWriteFileTargetIsADirectory() {
        // Concrete failure shape that exercises the catch block: pre-create
        // the target as a directory so FileOutputStream throws
        // FileNotFoundException, which the service must wrap and rethrow.
        File asDir = new File(tempDir.toFile(), "claim.000");
        assertThat(asDir.mkdir()).isTrue();
        service.setOhipFilename("claim.000");

        assertThatThrownBy(() -> service.writeFile("payload"))
                .isInstanceOf(BillingFileWriteException.class)
                .hasMessageContaining("OHIP claim file")
                .hasMessageContaining("claim.000");
    }

    @Test
    void shouldThrowBillingFileWriteException_andPreserveCauseWhenWriteFileFails() {
        File asDir = new File(tempDir.toFile(), "claim.001");
        assertThat(asDir.mkdir()).isTrue();
        service.setOhipFilename("claim.001");

        assertThatThrownBy(() -> service.writeFile("payload"))
                .isInstanceOf(BillingFileWriteException.class)
                .hasCauseInstanceOf(java.io.IOException.class);
    }

    @Test
    void shouldWriteHtml_andLeaveContentOnDisk() throws IOException {
        service.setHtmlFilename("HCPv03.html");

        service.writeHtml("<table><tr><td>HE B0001234</td></tr></table>");

        File written = new File(tempDir.toFile(), "HCPv03.html");
        assertThat(written).exists();
        assertThat(Files.readString(written.toPath())).contains("HE B0001234");
    }

    @Test
    void shouldDeleteGeneratedFilesQuietly_whenCleanupRequested() throws IOException {
        Path ohipFile = tempDir.resolve("claim.cleanup.txt");
        Path htmlFile = tempDir.resolve("claim.cleanup.html");
        service.setOhipFilename("claim.cleanup.txt");
        service.setHtmlFilename("claim.cleanup.html");
        try (var files = new BillingOutputFiles.NewFiles()) {
            service.writeNewFile("ohip", files);
            service.writeNewHtml("html", files);
            service.deleteOhipFileQuietly();
            service.deleteHtmlFileQuietly();
        }

        assertThat(ohipFile).doesNotExist();
        assertThat(htmlFile).doesNotExist();
    }

    @Test
    void shouldKeepPreexistingFiles_whenOnlyTheirNamesWereSet() throws IOException {
        service.setOhipFilename("prior.001");
        service.setHtmlFilename("prior.html");
        Path claim = Files.writeString(tempDir.resolve("prior.001"), "prior claim");
        Path html = Files.writeString(tempDir.resolve("prior.html"), "prior preview");
        service.deleteOhipFileQuietly();
        service.deleteHtmlFileQuietly();
        assertThat(claim).hasContent("prior claim");
        assertThat(html).hasContent("prior preview");
    }

    @Test
    void shouldKeepOriginalDownloadAvailable_whenPreparingRegeneration() throws IOException {
        Path original = tempDir.resolve("claim.preserved.txt");
        Files.writeString(original, "prior claim output");
        service.setOhipFilename("claim.preserved.txt");
        service.backupFileForRollback();
        assertThat(original).hasContent("prior claim output");
        service.writeFile("replacement");
        assertThat(original).hasContent("replacement\032");
        service.restoreRenamedFile();
        assertThat(original).hasContent("prior claim output");
        try (var files = Files.list(tempDir)) { assertThat(files.toList()).containsExactly(original); }
    }

    @Test
    void shouldPreserveExistingPermissions_whenReplacingDownload() throws IOException {
        Path original = tempDir.resolve("claim.permissions.txt");
        Files.writeString(original, "prior claim output");
        var permissions = java.nio.file.attribute.PosixFilePermissions.fromString("rw-r-----");
        Files.setPosixFilePermissions(original, permissions);
        service.setOhipFilename("claim.permissions.txt");
        service.writeFile("replacement");
        assertThat(original).hasContent("replacement\032");
        assertThat(Files.getPosixFilePermissions(original)).isEqualTo(permissions);
    }

    @Test
    void shouldPreservePreviousDownload_whenPartialWriteFails() throws Exception {
        Path original = tempDir.resolve("claim.partial.txt");
        Files.writeString(original, "prior claim output");
        service.setOhipFilename("claim.partial.txt");
        try (var _ = org.mockito.Mockito.mockConstruction(FileOutputStream.class, (stream, context) -> {
            // Inspect the published name while the replacement writer is active.
            org.mockito.Mockito.doAnswer(invocation -> {
                assertThat(original).hasContent("prior claim output");
                throw new IOException("simulated partial write");
            }).when(stream).write(org.mockito.ArgumentMatchers.any(byte[].class),
                    org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
        })) {
            assertThatThrownBy(() -> service.writeFile("replacement"))
                    .isInstanceOf(BillingFileWriteException.class).hasRootCauseMessage("simulated partial write");
        }
        assertThat(original).hasContent("prior claim output");
        try (var files = Files.list(tempDir)) { assertThat(files.toList()).containsExactly(original); }
    }

    @Test
    void shouldRestoreRenamedFileQuietly_whenRegenerationCleanupRequested() throws IOException {
        Path original = tempDir.resolve("claim.regen.txt");
        Files.writeString(original, "original file");
        service.setOhipFilename("claim.regen.txt");

        service.renameFile();
        assertThat(original).doesNotExist();

        service.restoreLastRenameQuietly();

        assertThat(original).exists();
        assertThat(Files.readString(original)).isEqualTo("original file");
    }

    @Test
    void shouldRestorePriorPreview_afterRegeneratedWriteFails() throws Exception {
        Path original = tempDir.resolve("prior.html");
        Files.writeString(original, "prior preview");
        service.setHtmlFilename("prior.html");
        service.backupHtmlForRollback();
        assertThatThrownBy(service::backupHtmlForRollback).isInstanceOf(IllegalStateException.class);
        service.writeHtml("replacement");
        service.restoreHtmlForRollback();
        service.restoreHtmlForRollback();
        assertThat(original).hasContent("prior preview");
        try (var files = Files.list(tempDir)) { assertThat(files.toList()).containsExactly(original); }
    }

    @Test
    void shouldDiscardPreviewBackup_afterSuccessfulReplacement() throws Exception {
        Path original = tempDir.resolve("prior.html");
        Files.writeString(original, "prior preview");
        service.setHtmlFilename("prior.html");
        service.backupHtmlForRollback();
        service.writeHtml("replacement");
        service.discardHtmlBackup();
        service.discardHtmlBackup();
        assertThat(Files.readString(original)).contains("replacement");
        try (var files = Files.list(tempDir)) { assertThat(files.toList()).containsExactly(original); }
    }

    @Test
    void shouldThrowBillingFileWriteException_whenWriteHtmlTargetIsADirectory() {
        File asDir = new File(tempDir.toFile(), "report.html");
        assertThat(asDir.mkdir()).isTrue();
        service.setHtmlFilename("report.html");

        assertThatThrownBy(() -> service.writeHtml("<html/>"))
                .isInstanceOf(BillingFileWriteException.class)
                .hasMessageContaining("HTML companion file")
                .hasMessageContaining("report.html");
    }

    @Test
    void shouldPropagateBillingFileWriteException_whenWriterCloseFails() throws Exception {
        // Pin the close-time IOException contract: round 6/7 swapped
        // PrintStream → BufferedWriter precisely so a failure during the
        // final flush at close() surfaces. Without this test, a regression
        // that re-introduced PrintStream (which swallows close-time
        // IOException silently) would still pass the open-time tests.
        //
        // Force a close-time IOException by writing to a path on a
        // filesystem we then make read-only after the FileOutputStream
        // is opened — buffered data sits in memory until close() flushes.
        // On Linux, removing write permission on the parent directory
        // does NOT affect already-open FDs, so we instead pre-fill the
        // disk... too brittle. Instead, mock the construction of
        // FileOutputStream so its close() throws.
        service.setOhipFilename("claim.close.txt");

        try (org.mockito.MockedConstruction<java.io.FileOutputStream> ignored =
                     org.mockito.Mockito.mockConstruction(java.io.FileOutputStream.class,
                             (mockFos, ctx) -> {
                                 // Allow writes; throw FRESH IOException on each close
                                 // (try-with-resources suppression rejects same-instance throws).
                                 org.mockito.Mockito.doAnswer(inv -> {
                                     throw new java.io.IOException("simulated close-time flush failure");
                                 }).when(mockFos).close();
                             })) {

            assertThatThrownBy(() -> service.writeFile("HE B0001234V03 ..."))
                    .isInstanceOf(BillingFileWriteException.class)
                    .hasCauseInstanceOf(java.io.IOException.class)
                    .hasRootCauseMessage("simulated close-time flush failure");
        }
    }

    @Test
    void shouldPropagateBillingFileWriteException_whenHtmlWriterCloseFails() throws Exception {
        // Same close-time IOException contract for the HTML companion file.
        service.setHtmlFilename("report.close.html");

        try (org.mockito.MockedConstruction<java.io.FileOutputStream> ignored =
                     org.mockito.Mockito.mockConstruction(java.io.FileOutputStream.class,
                             (mockFos, ctx) -> {
                                 org.mockito.Mockito.doAnswer(inv -> {
                                     throw new java.io.IOException("simulated close-time flush failure");
                                 }).when(mockFos).close();
                             })) {

            assertThatThrownBy(() -> service.writeHtml("<html/>"))
                    .isInstanceOf(BillingFileWriteException.class)
                    .hasCauseInstanceOf(java.io.IOException.class)
                    .hasRootCauseMessage("simulated close-time flush failure");
        }
    }

    @Test
    void shouldThrowBillingDataLoadException_whenBatchHeaderRowMissing() {
        // Pin the typed throw on getBatchHeaderObj so a future regression
        // that demotes it to NPE (or to BillingFileWriteException) is caught.
        // BillingDataLoadException routes to billingDataLoadError.jsp via the
        // global Struts mapping; BillingFileWriteException would misdirect
        // the operator to "check disk space" when the actual problem is a
        // missing DB row.
        when(headerDao.find(org.mockito.ArgumentMatchers.anyInt())).thenReturn(null);

        assertThatThrownBy(() -> service.getBatchHeaderObj("12345"))
                .isInstanceOf(BillingDataLoadException.class)
                .hasMessageContaining("batch_header bid=12345 not found")
                .satisfies(t -> {
                    BillingDataLoadException d = (BillingDataLoadException) t;
                    assertThat(d.phase())
                            .isEqualTo(BillingDataLoadException.Phase.BATCH_HEADER_LOOKUP);
                    assertThat(d.context()).containsEntry("bid", "12345");
                });
    }

    @Test
    void shouldCreateGoldenSimulation_forSingleHcpClaimOnSingleDayRange() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        DateRange serviceDay = new DateRange(
                BillingDates.parseIsoDate("2026-04-02"), BillingDates.parseIsoDate("2026-04-02"));
        BillingONCHeader1 header = hcpHeader();
        BillingONItem item = hcpItem();
        Demographic demographic = mock(Demographic.class);
        when(demographic.getRosterStatus()).thenReturn("RO");
        when(demographic.getBirthDayAsString()).thenReturn("1980-01-01");
        when(demographic.getSex()).thenReturn("F");
        when(demographicManager.getDemographic(loggedInInfo, "123")).thenReturn(demographic);
        when(lookupService.getPatientCurBillingDemo(loggedInInfo, "123"))
                .thenReturn(List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange("999998", List.of("O"), serviceDay))
                .thenReturn(List.of(header));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678)))
                .thenReturn(List.of(item));
        when(billingServiceDao.codeRequiresSLI("A001A")).thenReturn(false);

        service.setProviderNo("999998");
        service.setDateRange(serviceDay);
        service.setEFlag("0");
        service.setContextPath("");

        service.createBillingFileStr(loggedInInfo, "0", new String[] {"O"}, true, "P", false);

        assertThat(service.getValue())
                .contains("\nHEH1234567890AB1980010112345678HCPP")
                .contains("\nHETA001A  0012340120260402401");
        assertThat(service.getRecordCount()).isEqualTo(1);
        assertThat(service.getOhipClaim()).isEqualTo("1");
        assertThat(service.getOhipRecord()).isEqualTo("1");
        assertThat(service.getTotalAmount()).isEqualTo("12.34");
        assertThat(service.getBigTotal()).isEqualByComparingTo("12.34");
        assertThat(service.getHtmlValue()).contains("Pass").contains("A001A");
        verify(itemDao).findByCh1IdsExcludingDeletedAndSettled(List.of(12345678));
        verify(itemDao, never()).findByCh1Id(12345678);
    }


    @Test
    void shouldRejectFinalization_whenClaimHeaderDisappears() {
        assertThatThrownBy(() -> service.updateHeader1BilledBatchId("42", "12"))
                .isInstanceOf(BillingFileWriteException.class).hasMessageContaining("claim header no longer exists");
        verify(cheaderDao, never()).merge(any());
    }

    @Test
    void shouldRejectFinalization_whenDiskSummaryDisappears() {
        assertThatThrownBy(() -> service.updateDisknameSum(42))
                .isInstanceOf(BillingFileWriteException.class).hasMessageContaining("disk summary no longer exists");
    }

    @Test
    void shouldRejectFinalization_whenBatchHeaderDisappears() {
        var header = new io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto();
        header.setId("42");
        service.stageRegeneratedBatchHeader(header, () -> { });
        service.setProviderNo("999998");
        service.setEFlag("1");
        service.createBillingFileStr(mock(LoggedInInfo.class), "42", new String[]{"B"}, true, "4", false);
        assertThatThrownBy(service::finalizeGeneratedDisk)
                .isInstanceOf(BillingFileWriteException.class).hasMessageContaining("batch header no longer exists");
        verify(headerDao, never()).merge(any());
    }

    @Test
    void shouldKeepRegenerationMetadataUnchanged_untilClaimFinalization() {
        var header = new io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto();
        header.setId("42");
        header.setDiskId("12");
        header.setMohOffice("4");
        Runnable persist = mock(Runnable.class);
        service.stageRegeneratedBatchHeader(header, persist);
        service.setProviderNo("999998");
        service.setEFlag("1");
        service.createBillingFileStr(mock(LoggedInInfo.class), "42", new String[]{"B"}, true, "4", false);
        assertThat(service.getCurrentBatchHeader()).isSameAs(header);
        org.mockito.Mockito.verifyNoInteractions(persist);
        when(headerDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader());
        service.finalizeGeneratedDisk();
        service.finalizeGeneratedDisk();
        verify(persist).run();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldLeaveOutClaimFiledInLaterBatch_whenRegeneratingEarlierFile(boolean simulation) throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 a = billedClaim(12345678, 42);
        BillingONCHeader1 b = billedClaim(12345679, 99);
        BillingONItem itemB = hcpItem();
        itemB.setCh1Id(12345679);
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        writeFiledRecords("HJ999998.003", "1234567890AB19800101", "12345678", "12345679");
        stubRegeneratedClaims(List.of(a, b), List.of(hcpItem(), itemB));

        regenerateBatch42(loggedInInfo, simulation);

        assertThat(claimRecord(service.getValue(), "12345678")).isNotEmpty();
        assertThat(service.getValue()).doesNotContain("12345679");
        assertThat(service.getErrorMsg())
                .contains("The billing no:12345679 was sent again in a later claim file");
        assertThat(service.getErrorFatalMsg()).isEmpty();
        assertThat(service.getRecordCount()).isEqualTo(1);
        if (!simulation) {
            assertThat(service.getHtmlCode()).contains(
                    "<td colspan='11'><font color='red'>The billing no:12345679 was sent again in a later claim file");
        }

        when(cheaderDao.find(12345678)).thenReturn(a);
        when(headerDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader());
        service.finalizeGeneratedDisk();
        verify(cheaderDao, never()).find(12345679);
        assertThat(b.getHeaderId()).isEqualTo(99);
    }

    @ParameterizedTest
    @CsvSource({
        "999997, 42, B, 2026-04-15, true, false, false, false",
        "999996, 99, S, 2026-04-15, true, false, true, false",
        "999998, 99, B, 2026-05-01, true, false, true, false",
        "999998, 99, B, 2026-04-15, false, false, true, false",
        "999996, 99, S, 2026-04-15, true, true, true, false",
        "999996, 99, S, 2026-04-15, true, false, false, false",
        "999996, 99, S, 2026-04-15, true, true, false, false",
        "999998, 42, B, 2026-04-15, true, false, false, true"
    })
    void shouldPublishOnlyEligibleOriginalGroupClaims_whenTheFiledClaimsChange(
            String currentProvider, int currentBatch, String status, String serviceDate,
            boolean hasActiveItems, boolean hasSurvivingClaim, boolean destinationExists, boolean wcbCardChanged) throws Exception {
        String fileName = "HJ1234.003";
        String firstPreview = "HJ1234_123456_003.html";
        String secondPreview = "HJ1234_654321_003.html";
        BillingONCHeader1 moved = billedClaim(12345678, currentBatch);
        moved.setStatus(status);
        moved.setProviderNo(currentProvider);
        moved.setBillingDate(BillingDates.parseIsoDate(serviceDate));
        if (wcbCardChanged) moved.setPayProgram("WCB");
        BillingONCHeader1 surviving = billedClaim(12345679, 42);
        List<BillingONCHeader1> claims = hasSurvivingClaim ? List.of(moved, surviving) : List.of(moved);
        String[] originalIds = hasSurvivingClaim ? new String[] {"12345678", "12345679"} : new String[] {"12345678"};
        writeFiledRecords(fileName, "1234567890AB19800101", originalIds);
        if (wcbCardChanged) {
            Path claimFile = tempDir.resolve(fileName);
            Files.writeString(claimFile, Files.readString(claimFile).replace("12345678HCPP", "12345678WCBP"));
        }
        byte[] original = Files.readAllBytes(tempDir.resolve(fileName));
        Files.writeString(tempDir.resolve(firstPreview), "original first provider preview for 12345678");
        Files.writeString(tempDir.resolve(secondPreview), "original second provider preview");

        var login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        var request = new MockHttpServletRequest("POST", "/onregenreport");
        request.setParameter("diskId", "20");
        request.setParameter("billcenter", "P");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);

        BillingDiskCreationService creation = mock(BillingDiskCreationService.class);
        BillingOnDiskLoader disk = mock(BillingOnDiskLoader.class);
        when(disk.getDiskCreateDate("20")).thenReturn("2026-04-30");
        var first = new BillingProviderDto();
        first.setProviderNo("999998");
        first.setBillingGroupNo("1234");
        var second = new BillingProviderDto();
        second.setProviderNo("999997");
        second.setBillingGroupNo("1234");
        when(creation.getProvider("20")).thenReturn(List.of(first, second));
        when(creation.getOhipfilename(20)).thenReturn(fileName);
        when(creation.getHtmlfilename(20, "999998")).thenReturn(firstPreview);
        when(creation.getHtmlfilename(20, "999997")).thenReturn(secondPreview);
        var firstBatch = completeBatchHeader();
        firstBatch.setDiskId("20");
        firstBatch.setGroupNum("1234");
        var secondBatch = completeBatchHeader();
        secondBatch.setId("43");
        secondBatch.setDiskId("20");
        secondBatch.setGroupNum("1234");
        secondBatch.setProviderRegNum("654321");
        when(creation.prepareBatchHeader(eq(first), eq("20"), eq("P"), eq("1"), eq("999998")))
                .thenReturn(new BillingDiskCreationService.PreparedBatchHeader(firstBatch, firstBatch));
        when(creation.prepareBatchHeader(eq(second), eq("20"), eq("P"), eq("2"), eq("999998")))
                .thenReturn(new BillingDiskCreationService.PreparedBatchHeader(secondBatch, secondBatch));

        when(cheaderDao.findByProviderStatusAndDateRange(any(), eq(List.of("B")), any(DateRange.class)))
                .thenAnswer(invocation -> claims.stream()
                        .filter(claim -> invocation.<String>getArgument(0).equals(claim.getProviderNo()))
                        .filter(claim -> "B".equals(claim.getStatus()))
                        .filter(claim -> !claim.getBillingDate().after(invocation.<DateRange>getArgument(2).getTo()))
                        .toList());
        if (hasActiveItems) {
            when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678))).thenReturn(List.of(hcpItem()));
        }
        if (hasSurvivingClaim) {
            BillingONItem item = hcpItem();
            item.setCh1Id(12345679);
            when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345679))).thenReturn(List.of(item));
            when(cheaderDao.find(12345679)).thenReturn(surviving);
            stubPatient123(login, chartWithProvince("ON"));
        }
        if (wcbCardChanged) stubPatient123(login, chartWithProvince("BC"));
        boolean hasDifferentDisk = currentBatch == 99;
        boolean refiled = hasDifferentDisk && destinationExists;
        List<Integer> parsedIds = hasSurvivingClaim ? List.of(12345678, 12345679) : List.of(12345678);
        when(cheaderDao.findClaimLinksOutsideDisk(parsedIds, 20))
                .thenReturn(hasDifferentDisk ? List.of(new ClaimDiskLink(12345678, destinationExists)) : List.of());
        when(headerDao.find(42)).thenReturn(new BillingONHeader());
        when(headerDao.find(43)).thenReturn(new BillingONHeader());
        var diskRow = new BillingONDiskName();
        diskRow.setOhipFilename(fileName);
        when(diskNameDao.find(Integer.valueOf(20))).thenReturn(diskRow);
        when(filenameDao.findByDiskIdAndProvider(eq(20), any())).thenAnswer(invocation -> List.of(new BillingONFilename()));

        var other = newWriter();
        var writers = List.of(service, other).iterator();
        var diskService = new BillingOnDiskService(mock(ProviderDao.class), creation, disk, writers::next,
                new BillingOnDiskTransactionService(), mock(SecurityInfoManager.class), mock(BillingReviewLoader.class),
                mock(ProviderDataDao.class), mock(BillingOnFileAccessService.class));
        diskService.regenerateDisk(request);

        Path claimFile = tempDir.resolve(fileName);
        String warnings = String.valueOf(request.getAttribute(BillingOnDiskService.GENERATION_WARNINGS_ATTRIBUTE));
        if (refiled || hasSurvivingClaim || wcbCardChanged) {
            String replacement = Files.readString(claimFile);
            assertThat(replacement.lines().filter(line -> line.startsWith("HEH"))
                    .map(line -> line.substring(23, 31)).toList())
                    .containsExactlyElementsOf(hasSurvivingClaim ? List.of("12345679") : List.of());
            if (hasSurvivingClaim) {
                verify(cheaderDao).merge(surviving);
            } else {
                assertThat(replacement).isEmpty();
            }
            assertThat(Files.readString(tempDir.resolve(firstPreview))).doesNotContain("original first provider preview");
            if (refiled || wcbCardChanged) {
                assertThat(Files.readString(tempDir.resolve(secondPreview))).doesNotContain("original second provider preview");
            } else {
                assertThat(Files.readString(tempDir.resolve(secondPreview))).isEqualTo("original second provider preview");
            }
            if (refiled) {
                assertThat(warnings).contains("claims 12345678 were sent again on another disk");
            }
            if (wcbCardChanged) {
                String reason = "The billing no:12345678 is a WCB claim for a patient whose health card is not from Ontario";
                assertThat(Files.readString(tempDir.resolve(firstPreview))).contains(reason);
                assertThat(warnings).contains(reason, "The file was written. It contains no claim records.")
                        .doesNotContain("Proposed replacement", "The original file was kept", "ministry is likely to reject");
            }
        } else {
            assertThat(Files.readAllBytes(claimFile)).containsExactly(original);
            assertThat(Files.readString(tempDir.resolve(firstPreview))).isEqualTo("original first provider preview for 12345678");
            assertThat(Files.readString(tempDir.resolve(secondPreview))).isEqualTo("original second provider preview");
            assertThat(warnings).contains("No claim records were written during regeneration. The original file was kept.")
                    .doesNotContain("sent again", "The file was written.");
        }
        if (hasDifferentDisk && !destinationExists) {
            assertThat(warnings).contains("claims 12345678 link to a different batch whose disk record is missing",
                            hasSurvivingClaim ? "The replacement excluded these claims." : "The original file was kept.")
                    .doesNotContain("sent again");
        }
        assertThat(warnings).doesNotContain("999996");
        verify(cheaderDao).findClaimLinksOutsideDisk(parsedIds, 20);
        verify(cheaderDao, never()).find(12345678);
        verify(cheaderDao, never()).merge(moved);
        assertThat(moved.getHeaderId()).isEqualTo(currentBatch);
        assertThat(moved.getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldSkipLinkLookup_whenNoOriginalClaimNumbersWereRead(boolean missingFileWasRead) {
        if (missingFileWasRead) {
            service.setOhipFilename("HJ999998.003");
            service.readInBillingNo();
        }

        assertThat(service.findGroupClaimLinksOutsideDisk(20)).isEmpty();
        assertThat(service.originalFileHasOnlyOmittedClaims(java.util.Set.of(12345678))).isFalse();
        org.mockito.Mockito.verifyNoInteractions(cheaderDao);
    }

    @Test
    void shouldRequireEveryOriginalClaim_whenCheckingWhetherAnEmptyReplacementIsSafe() throws Exception {
        writeFiledRecords("HJ999998.003", "1234567890AB19800101", "12345678", "12345679");
        service.setOhipFilename("HJ999998.003");
        service.readInBillingNo();

        assertThat(service.originalFileHasOnlyOmittedClaims(java.util.Set.of(12345678))).isFalse();
        assertThat(service.originalFileHasOnlyOmittedClaims(java.util.Set.of(12345678, 12345679))).isTrue();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" "})
    void shouldIncludeTheFiledClaimInSimulation_whenThePreviewBatchIdIsMissing(String batchId) throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        var claim = billedClaim(12345678, 99);
        stubPatient123(loggedInInfo, chartWithProvince("ON"));
        writeFiledRecords("HJ999998.003", "1234567890AB19800101", "12345678");
        stubRegeneratedClaims(List.of(claim), List.of(hcpItem()));
        var preview = completeBatchHeader();
        preview.setId(batchId);
        service.setCurrentBatchHeader(preview);
        prepare(service);
        service.setOhipFilename("HJ999998.003");
        service.readInBillingNo();

        service.createBillingFileStr(loggedInInfo, "0", new String[]{"B"}, true, "P", false);

        assertThat(claimRecord(service.getValue(), "12345678")).isNotEmpty();
        assertThat(service.getRecordCount()).isEqualTo(1);
        assertThat(service.getErrorMsg()).doesNotContain("sent again in a later claim file");
        assertThat(claim.getHeaderId()).isEqualTo(99);
        verify(cheaderDao, never()).merge(any());
    }

    @Test
    void shouldRegenerateLegacyClaim_whenHeaderIdIsZero() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 a = billedClaim(12345678, 42);
        BillingONCHeader1 b = billedClaim(12345679, 0);
        BillingONItem itemB = hcpItem();
        itemB.setCh1Id(12345679);
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        writeFiledRecords("HJ999998.003", "1234567890AB19800101", "12345678", "12345679");
        stubRegeneratedClaims(List.of(a, b), List.of(hcpItem(), itemB));

        regenerateBatch42(loggedInInfo);

        assertThat(claimRecord(service.getValue(), "12345678")).isNotEmpty();
        assertThat(claimRecord(service.getValue(), "12345679")).isNotEmpty();
        assertThat(service.getErrorMsg()).doesNotContain("sent again");
    }

    @Test
    void shouldRegenerateClaim_whenHeaderIdIsNull() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 a = billedClaim(12345678, 42);
        a.setHeaderId(null);
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        writeFiledRecords("HJ999998.003", "1234567890AB19800101", "12345678");
        stubRegeneratedClaims(List.of(a), List.of(hcpItem()));

        regenerateBatch42(loggedInInfo);

        assertThat(claimRecord(service.getValue(), "12345678")).isNotEmpty();
        assertThat(service.getErrorMsg()).doesNotContain("sent again");
    }

    @Test
    void shouldRefuseFinalization_whenBilledClaimBelongsToAnotherBatch() throws Exception {
        BillingONCHeader1 claim = billedClaim(42, 7);
        when(cheaderDao.find(42)).thenReturn(claim);

        assertThatThrownBy(() -> service.updateHeader1BilledBatchId("42", "12"))
                .isInstanceOf(BillingFileWriteException.class).hasMessageContaining("filed in another batch");
        verify(cheaderDao, never()).merge(any());
        assertThat(claim.getHeaderId()).isEqualTo(7);
    }

    @Test
    void shouldMoveCorrectedClaimToNewBatch_whenClaimIsNotBilled() throws Exception {
        BillingONCHeader1 claim = billedClaim(42, 7);
        claim.setStatus("O");
        when(cheaderDao.find(42)).thenReturn(claim);

        service.updateHeader1BilledBatchId("42", "12");

        assertThat(claim.getHeaderId()).isEqualTo(12);
        assertThat(claim.getStatus()).isEqualTo("B");
        verify(cheaderDao).merge(claim);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 12})
    void shouldFinalizeBilledClaim_whenThePriorBatchIsMissingOrUnchanged(Integer priorBatch) throws Exception {
        BillingONCHeader1 claim = billedClaim(42, priorBatch);
        when(cheaderDao.find(42)).thenReturn(claim);

        service.updateHeader1BilledBatchId("42", "12");

        assertThat(claim.getHeaderId()).isEqualTo(12);
        assertThat(claim.getStatus()).isEqualTo("B");
        verify(cheaderDao).merge(claim);
    }

    private BillingONCHeader1 billedClaim(int id, Integer headerId) throws Exception {
        BillingONCHeader1 claim = hcpHeader();
        setEntityId(claim, id);
        claim.setStatus("B");
        claim.setHeaderId(headerId);
        return claim;
    }

    /** Regenerates the file of batch 42 the way the regeneration path stages it. */
    private void regenerateBatch42(LoggedInInfo loggedInInfo) {
        regenerateBatch42(loggedInInfo, true);
    }

    private void regenerateBatch42(LoggedInInfo loggedInInfo, boolean simulation) {
        var header = completeBatchHeader();
        header.setId("42");
        service.stageRegeneratedBatchHeader(header, () -> { });
        prepare(service);
        service.setOhipFilename("HJ999998.003");
        service.readInBillingNo();
        service.setEFlag("1");
        service.createBillingFileStr(loggedInInfo, "42", new String[] {"B"}, simulation, "P", false);
    }

    @Test
    void shouldExportZeroValueClaim_whenOptionalLegacyFieldsAreNull() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 header = hcpHeader();
        header.setRefNum(null);
        header.setFaciltyNum(null);
        header.setRefLabNum(null);
        header.setManReview(null);
        header.setLocation(null);
        BillingONItem item = hcpItem();
        item.setFee("0.00");
        Demographic demographic = mock(Demographic.class);
        when(demographic.getRosterStatus()).thenReturn("RO");
        when(demographic.getBirthDayAsString()).thenReturn("1980-01-01");
        when(demographic.getSex()).thenReturn("F");
        when(demographicManager.getDemographic(loggedInInfo, "123")).thenReturn(demographic);
        when(lookupService.getPatientCurBillingDemo(loggedInInfo, "123"))
                .thenReturn(List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(header));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678)))
                .thenReturn(List.of(item));
        when(billingServiceDao.codeRequiresSLI("A001A")).thenReturn(false);

        service.setProviderNo("999998");
        service.setDateRange(new DateRange(
                BillingDates.parseIsoDate("2026-04-01"),
                BillingDates.parseIsoDate("2026-04-30")));
        service.setEFlag("0");
        service.setContextPath("");

        service.createBillingFileStr(loggedInInfo, "0", new String[] {"O"}, true, "P", false);

        assertThat(service.getValue())
                .contains("\nHEH1234567890AB1980010112345678HCPP" + " ".repeat(44) + "\r")
                .contains("\nHETA001A  0000000120260402401");
        assertThat(service.getRecordCount()).isEqualTo(1);
        assertThat(service.getOhipClaim()).isEqualTo("1");
        assertThat(service.getOhipRecord()).isEqualTo("1");
        assertThat(service.getTotalAmount()).isEqualTo("0.00");
        assertThat(service.getBigTotal()).isEqualByComparingTo("0.00");
        assertThat(service.getHtmlValue()).contains("Pass").contains("A001A");
        verify(itemDao).findByCh1IdsExcludingDeletedAndSettled(List.of(12345678));
        verify(itemDao, never()).findByCh1Id(12345678);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL, 00", "1A, 1A"}, nullValues = "NULL")
    void shouldReportInvalidServiceQuantity_whenTheStoredCountIsMissingOrNonnumeric(String count,
                                                                                      String exportedCount) throws Exception {
        LoggedInInfo login = mock(LoggedInInfo.class);
        BillingONItem item = hcpItem();
        item.setServiceCount(count);
        stubPatient123(login, chartWithProvince("ON"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(hcpHeader()));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678))).thenReturn(List.of(item));
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);

        service.createBillingFileStr(login, "42", new String[] {"O"}, false, "P", false);

        String warning = "Item: Number of Services must be 01-99! - 12345678";
        assertThat(service.getErrorMsg()).contains(warning);
        assertThat(service.getHtmlCode()).contains(warning);
        assertThat(service.getErrorFatalMsg()).isEmpty();
        assertThat(service.getValue().lines().filter(line -> line.startsWith("HET")).toList())
                .singleElement().asString().hasSize(79).startsWith("HETA001A  001234" + exportedCount + "20260402");
    }

    @Test
    void shouldLeaveClaimOutOfTheFileAndUnbilled_whenItHasNoItemToSend() throws Exception {
        // The Ministry rejects the whole batch when a claim header record is followed by no item
        // record ("CLM HDR1 NOT AFTER REC TYPE B, OR T"). Every item of claim 12345679 is
        // deleted or settled, so the item query returns none for it.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 withoutItems = hcpHeader();
        setEntityId(withoutItems, 12345679);
        BillingONCHeader1 withItem = hcpHeader();
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(withoutItems, withItem));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345679, 12345678)))
                .thenReturn(List.of(hcpItem()));
        var batch = new io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto();
        batch.setId("42");
        service.stageRegeneratedBatchHeader(batch, () -> { });
        prepare(service);
        service.setEFlag("1");

        service.createBillingFileStr(loggedInInfo, "42", new String[] {"O"}, true, "P", false);

        assertThat(service.getValue())
                .doesNotContain("12345679")
                .contains("\nHEH1234567890AB1980010112345678HCPP")
                .contains("\nHEE0001000000001");
        assertThat(service.getOhipClaim()).isEqualTo("1");
        assertThat(service.getOhipRecord()).isEqualTo("1");
        assertThat(service.getErrorMsg()).contains("12345679").contains("left out of this file");

        when(cheaderDao.find(12345678)).thenReturn(withItem);
        when(headerDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader());
        service.finalizeGeneratedDisk();

        assertThat(withItem.getStatus()).isEqualTo("B");
        assertThat(withoutItems.getStatus()).isEqualTo("O");
        verify(cheaderDao, never()).find(12345679);
    }

    @Test
    void shouldLeaveClaimOutAndShowWhyInThePreview_whenARealFileHoldsAClaimWithNoItemToSend() throws Exception {
        // The same rule on the real (non-simulation) run, whose preview prints each claim's
        // problem in its own row instead of a summary at the end.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        stubClaimWithoutItemsBesideClaim12345678(loggedInInfo);
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);

        service.createBillingFileStr(loggedInInfo, "42", new String[] {"O"}, false, "P", false);

        assertThat(service.getValue())
                .doesNotContain("12345679")
                .contains("\nHEH1234567890AB1980010112345678HCPP")
                .contains("\nHEE0001000000001");
        assertThat(service.getOhipClaim()).isEqualTo("1");
        assertThat(service.getErrorMsg()).contains("12345679").contains("left out of this file");
        assertThat(service.getHtmlCode())
                .contains("<td colspan='11'><font color='red'>The billing no:12345679 has no service item");
    }

    @Test
    void shouldLeaveClaimOutOfTheSiteFile_whenItHasNoItemToSend() throws Exception {
        // The site-grouped file follows the same rule as the per-provider file.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        stubClaimWithoutItemsBesideClaim12345678(loggedInInfo);
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);

        service.createSiteBillingFileStr(loggedInInfo, "42", new String[] {"O"});

        assertThat(service.getValue())
                .doesNotContain("12345679")
                .contains("\nHEH1234567890AB1980010112345678HCPP")
                .contains("\nHEE0001000000001");
        assertThat(service.getOhipClaim()).isEqualTo("1");
        assertThat(service.getOhipRecord()).isEqualTo("1");
        assertThat(service.getErrorMsg()).contains("12345679").contains("left out of this file");
        assertThat(service.getHtmlCode())
                .contains("<td colspan='9'><font color='red'>The billing no:12345679 has no service item");
    }

    @Test
    void shouldStillWriteTheSiteFile_whenAClaimNamesASiteThatNoLongerExists() throws Exception {
        // A claim stores its site by name, and a site can be renamed afterwards. Such a claim
        // used to abort the whole site-grouped file with a NullPointerException.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 renamedSite = hcpHeader();
        renamedSite.setClinic("Former Site Name");
        BillingONCHeader1 knownSite = hcpHeader();
        setEntityId(knownSite, 12345679);
        knownSite.setClinic("Main");
        BillingONItem knownSiteItem = hcpItem();
        knownSiteItem.setCh1Id(12345679);
        Site main = new Site();
        main.setName("Main");
        main.setBgColor("#C0FFEE");
        when(siteDao.getByLocation("Former Site Name")).thenReturn(null);
        when(siteDao.getByLocation("Main")).thenReturn(main);
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(renamedSite, knownSite));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678, 12345679)))
                .thenReturn(List.of(hcpItem(), knownSiteItem));
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);

        service.createSiteBillingFileStr(loggedInInfo, "42", new String[] {"O"});

        assertThat(service.getValue())
                .contains("\nHEH1234567890AB1980010112345678HCPP")
                .contains("\nHEH1234567890AB1980010112345679HCPP");
        assertThat(service.getOhipClaim()).isEqualTo("2");
        assertThat(service.getHtmlCode())
                .contains("<td bgcolor='FFFFFF'>")
                .contains("<td bgcolor='#C0FFEE'>");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" ", "null"})
    void shouldRenderAnUnassignedClinicInTheSiteFile_whenTheStoredClinicIsMissing(String clinic) throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 claim = hcpHeader();
        claim.setClinic(clinic);
        stubPatient123(loggedInInfo, chartWithProvince("ON"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(claim));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678))).thenReturn(List.of(hcpItem()));
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);

        service.createSiteBillingFileStr(loggedInInfo, "42", new String[]{"O"});

        assertThat(claimRecord(service.getValue(), "12345678")).contains("12345678HCPP");
        assertThat(service.getOhipClaim()).isEqualTo("1");
        assertThat(service.getCurrentClaimHeader().getClinic()).isEmpty();
        assertThat(service.getHtmlCode()).contains("<td bgcolor='FFFFFF'>");
        verify(siteDao, never()).getByLocation(any());
    }

    /** One rule for both previews: a claim that stops or endangers the real file must not show "Pass". */
    @ParameterizedTest(name = "multisites: {0}")
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldPassTheSimulation_whenEveryClaimIsComplete(boolean multisites) throws Exception {
        var preview = simulate(multisites, List.of("DOE", "JANE", "1980-01-01", "1234567890", "AB", "ON", "2"), "123456");

        assertThat(org.jsoup.Jsoup.parse(preview.bodyMarkup()).text()).contains("Pass").doesNotContain("FAIL");
        assertThat(preview.errorCount()).isZero();
        assertThat(preview.recordCount()).isEqualTo(2);
    }

    @ParameterizedTest(name = "multisites: {0}")
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldFailTheSimulation_whenPatientsHaveNoDateOfBirth(boolean multisites) throws Exception {
        var preview = simulate(multisites, List.of("DOE", "JANE", "null", "1234567890", "AB", "ON", "2"), "123456");

        assertThat(org.jsoup.Jsoup.parse(preview.bodyMarkup()).text())
                .contains("FAIL", "Header1: Date of birth missing or invalid! - 12345678", "invalid! - 12345679")
                .doesNotContain("Pass", "Batch Header");
        assertThat(preview.errorCount()).isEqualTo(2);
    }

    @ParameterizedTest(name = "multisites: {0}")
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldFailTheSimulation_whenServicesNeedALocationCode(boolean multisites) throws Exception {
        when(billingServiceDao.codeRequiresSLI("A001A")).thenReturn(true);

        var preview = simulate(multisites, List.of("DOE", "JANE", "1980-01-01", "1234567890", "AB", "ON", "2"), "123456");

        assertThat(org.jsoup.Jsoup.parse(preview.bodyMarkup()).text())
                .contains("FAIL", "Service code 'A001A' requires an SLI code.").doesNotContain("Pass");
        assertThat(preview.errorCount()).isEqualTo(2);
    }

    @ParameterizedTest(name = "multisites: {0}")
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldFailTheSimulation_whenProviderBillingNumberIsWrong(boolean multisites) throws Exception {
        var preview = simulate(multisites, List.of("DOE", "JANE", "1980-01-01", "1234567890", "AB", "ON", "2"), "1234");

        assertThat(org.jsoup.Jsoup.parse(preview.bodyMarkup()).text()).contains("FAIL", "The billing code (1234)").doesNotContain("Pass");
        assertThat(preview.errorCount()).isPositive();
    }

    /** Runs the simulation page's report for two claims of one patient. */
    private BillingOhipSimulationViewModel.SimulationPreview simulate(
            boolean multisites, List<String> chart, String ohipNo) throws Exception {
        BillingONCHeader1 second = hcpHeader();
        setEntityId(second, 12345679);
        BillingONItem secondItem = hcpItem();
        secondItem.setCh1Id(12345679);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        stubPatient123(loggedInInfo, chart);
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), any(), any(DateRange.class)))
                .thenReturn(List.of(hcpHeader(), second));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678, 12345679)))
                .thenReturn(List.of(hcpItem(), secondItem));
        var provider = new io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto();
        provider.setOhipNo(ohipNo);
        provider.setBillingGroupNo("0000");
        provider.setSpecialtyCode("00");
        when(lookupService.getProviderObj("999998")).thenReturn(provider);
        BillingReviewLoader reviews = mock(BillingReviewLoader.class);
        when(reviews.getProviderBillingStr()).thenReturn(List.of(
                new io.github.carlos_emr.carlos.billings.ca.on.dto.ProviderDropdownEntry(
                        "999998", "FAKE", "Doctor", ohipNo, "0000", "00")));
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setParameter("submit", "Create Report");
        request.setParameter("providers", "999998");
        request.setParameter("xml_appointment_date", "2026-04-30");
        try (var settings = org.mockito.Mockito.mockStatic(IsPropertiesOn.class)) {
            settings.when(IsPropertiesOn::isMultisitesEnable).thenReturn(multisites);
            return new BillingOhipSimulationViewModelAssembler(reviews, lookupService, this::newWriter)
                    .assemble(request, loggedInInfo, false, false, false).getPreview();
        }
    }

    /** Claim 12345679, every item of it deleted or settled, listed before claim 12345678 and its one item. */
    private void stubClaimWithoutItemsBesideClaim12345678(LoggedInInfo loggedInInfo) throws Exception {
        BillingONCHeader1 withoutItems = hcpHeader();
        setEntityId(withoutItems, 12345679);
        BillingONCHeader1 withItem = hcpHeader();
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(withoutItems, withItem));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345679, 12345678)))
                .thenReturn(List.of(hcpItem()));
    }

    /** A batch header whose fields all have the lengths the batch header record needs. */
    private static io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto completeBatchHeader() {
        var batch = new io.github.carlos_emr.carlos.billings.ca.on.dto.BillingBatchHeaderDto();
        batch.setId("42");
        batch.setTranscId("HE");
        batch.setRecId("B");
        batch.setSpecId("V03");
        batch.setMohOffice("P");
        batch.setBatchId("202604300001");
        batch.setGroupNum("0000");
        batch.setProviderRegNum("123456");
        batch.setSpecialty("00");
        return batch;
    }


    @Test
    void shouldWriteIndependentClaimWithoutPatientFields_whenFileAlsoHoldsAPatientClaim() throws Exception {
        // #6994: a status I claim bills a bonus that belongs to no one patient. Its patient fields
        // are blank on purpose, and that must not be reported as a missing date of birth.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 independent = hcpHeader();
        setEntityId(independent, 12345679);
        independent.setStatus("I");
        BillingONItem independentItem = hcpItem();
        independentItem.setCh1Id(12345679);
        independentItem.setServiceCode("Q040A");
        BillingONCHeader1 patientClaim = hcpHeader();
        BillingONItem patientItem = hcpItem();
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O", "I")), any(DateRange.class)))
                .thenReturn(List.of(independent, patientClaim));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345679, 12345678)))
                .thenReturn(List.of(independentItem, patientItem));

        service.setProviderNo("999998");
        service.setDateRange(new DateRange(
                BillingDates.parseIsoDate("2026-04-01"),
                BillingDates.parseIsoDate("2026-04-30")));
        service.setEFlag("0");
        service.setContextPath("");

        service.createBillingFileStr(loggedInInfo, "0", new String[] {"O", "I"}, true, "P", false);

        assertThat(service.getErrorFatalMsg()).isEmpty();
        assertThat(service.getErrorMsg()).doesNotContain("HIN is invalid");
        assertThat(service.getValue())
                // health number (10), version code (2) and date of birth (8) are blank
                .contains("\nHEH" + " ".repeat(20) + "12345679HCPP")
                .contains("\nHETQ040A")
                .contains("\nHEH1234567890AB1980010112345678HCPP");
        assertThat(service.getRecordCount()).isEqualTo(2);
        assertThat(service.getOhipClaim()).isEqualTo("2");
    }

    @Test
    void shouldAbortAsClaimFileFailure_whenAdmissionDateIsUnparseable() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 header = org.mockito.Mockito.spy(hcpHeader());
        org.mockito.Mockito.doThrow(new java.text.ParseException("bad", 0)).when(header).getAdmissionDate();
        BillingONItem item = hcpItem();
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "123456789", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(header));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678)))
                .thenReturn(List.of(item));

        service.setProviderNo("999998");
        service.setDateRange(new DateRange(
                BillingDates.parseIsoDate("2026-04-01"),
                BillingDates.parseIsoDate("2026-04-30")));
        service.setEFlag("0");
        service.setContextPath("");

        assertThatThrownBy(() -> service.createBillingFileStr(loggedInInfo, "0", new String[] {"O"}, true, "P", false))
                .isInstanceOfSatisfying(BillingDataLoadException.class,
                        e -> assertThat(e.duringClaimFileGeneration()).isTrue());
    }

    @Test
    void shouldReportMissingBirthDateAsFatal_whenClaimIsBilledForAPatient() throws Exception {
        // The other side of #6994: the check still applies to every claim that names a patient.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 header = hcpHeader();
        BillingONItem item = hcpItem();
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "", "123456789", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(header));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678)))
                .thenReturn(List.of(item));

        service.setProviderNo("999998");
        service.setDateRange(new DateRange(
                BillingDates.parseIsoDate("2026-04-01"),
                BillingDates.parseIsoDate("2026-04-30")));
        service.setEFlag("0");
        service.setContextPath("");

        service.createBillingFileStr(loggedInInfo, "0", new String[] {"O"}, true, "P", false);

        assertThat(service.getErrorFatalMsg())
                .contains("Header1: Date of birth missing or invalid! - 12345678");
        assertThat(service.getErrorMsg()).contains("12345678 - Header1: HIN is invalid!");
    }

    @Test
    void shouldRegenerateFiledBonusClaimAsItWasFiled_whenStoredAndFiledWithoutPatientIdentity() throws Exception {
        // A bonus claim is saved without patient identity and filed as status I, which writes its
        // patient fields blank. Filing marks it B. Regenerating that file must write it as it was
        // filed, not with the identity of patient 123, whose chart it was entered from.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 bonus = bonusHeader(12345679);
        BillingONItem bonusItem = hcpItem();
        bonusItem.setCh1Id(12345679);
        bonusItem.setServiceCode("Q040A");
        BillingONCHeader1 patientClaim = hcpHeader();
        BillingONItem patientItem = hcpItem();
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345679, 12345678)))
                .thenReturn(List.of(bonusItem, patientItem));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O", "I")), any(DateRange.class)))
                .thenReturn(List.of(bonus, patientClaim));
        prepare(service);
        service.createBillingFileStr(loggedInInfo, "0", new String[] {"O", "I"}, true, "P", false);
        String filed = service.getValue();
        service.setOhipFilename("HJ999998.001");
        service.writeFile(filed);

        // What finalizeGeneratedDisk does to every claim in the file.
        bonus.setStatus("B");
        patientClaim.setStatus("B");
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("B")), any(DateRange.class)))
                .thenReturn(List.of(bonus, patientClaim));
        OhipClaimFileService regeneration = newWriter();
        prepare(regeneration);
        regeneration.setOhipFilename("HJ999998.001");
        regeneration.readInBillingNo();
        regeneration.createBillingFileStr(loggedInInfo, "0", new String[] {"B"}, true, "P", false);

        assertThat(regeneration.getErrorFatalMsg()).isEmpty();
        assertThat(regeneration.getErrorMsg()).doesNotContain("HIN is invalid");
        assertThat(claimRecord(regeneration.getValue(), "12345679"))
                .isEqualTo(claimRecord(filed, "12345679"))
                .isEqualTo("HEH" + " ".repeat(20) + "12345679HCPP" + " ".repeat(44));
        assertThat(claimRecord(regeneration.getValue(), "12345678"))
                .isEqualTo("HEH1234567890AB1980010112345678HCPP" + " ".repeat(44));
        assertThat(regeneration.getRecordCount()).isEqualTo(2);
    }

    @Test
    void shouldRefreshClaimFromTheChart_whenStoredWithoutIdentityButFiledForThePatient() throws Exception {
        // The stored header alone does not decide: a claim stored without identity whose filed
        // record named the patient was filed as a patient claim, and is regenerated as one.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 claim = bonusHeader(12345679);
        claim.setStatus("B");
        BillingONItem item = hcpItem();
        item.setCh1Id(12345679);
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        stubRegeneratedClaims(List.of(claim), List.of(item));
        writeFiledRecords("HJ999998.002", "1234567890AB19800101", "12345679");

        OhipClaimFileService regeneration = regenerate(loggedInInfo, "HJ999998.002");

        assertThat(regeneration.getErrorFatalMsg()).isEmpty();
        assertThat(claimRecord(regeneration.getValue(), "12345679"))
                .isEqualTo("HEH1234567890AB1980010112345679HCPP" + " ".repeat(44));
    }

    @Test
    void shouldStillCheckThePatientFields_whenFiledWithoutIdentityButStoredForAPatient() throws Exception {
        // A filed record without identity but a stored patient name is a patient claim: one written
        // before fatal errors stopped generation, or one changed to status I in Billing Correction.
        // It is refreshed from the chart and checked, so a chart still without a date of birth is
        // reported instead of being written blank again without a word.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 claim = hcpHeader();
        claim.setStatus("B");
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "", "", "", "ON", "F"));
        stubRegeneratedClaims(List.of(claim), List.of(hcpItem()));
        writeFiledRecords("HJ999998.003", " ".repeat(20), "12345678");

        OhipClaimFileService regeneration = regenerate(loggedInInfo, "HJ999998.003");

        assertThat(regeneration.getErrorFatalMsg())
                .contains("Header1: Date of birth missing or invalid! - 12345678");
        assertThat(regeneration.getErrorMsg()).contains("12345678 - Header1: HIN is invalid!");
    }

    @Test
    void shouldTreatBilledClaimAsPatientClaim_whenNoFiledRecordWasRead() throws Exception {
        // Without the file being regenerated there is nothing to agree with: a billed claim stored
        // without identity is refreshed from the chart, as it always was.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 claim = bonusHeader(12345679);
        claim.setStatus("B");
        BillingONItem item = hcpItem();
        item.setCh1Id(12345679);
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        stubRegeneratedClaims(List.of(claim), List.of(item));
        prepare(service);

        service.createBillingFileStr(loggedInInfo, "0", new String[] {"B"}, true, "P", false);

        assertThat(claimRecord(service.getValue(), "12345679"))
                .isEqualTo("HEH1234567890AB1980010112345679HCPP" + " ".repeat(44));
    }

    @ParameterizedTest(name = "stored health number \"{0}\", date of birth \"{1}\"")
    @CsvSource(value = {"1234567890,''", "'',19800101"})
    void shouldRefreshClaimFromTheChart_whenStoredWithAHealthNumberOrDateOfBirthButNoName(String hin, String dob)
            throws Exception {
        // A blank name alone does not make a bonus claim: a header that still stores the patient's
        // health number or date of birth belongs to a patient, so it is refreshed from the chart
        // even though its filed record carries no identity.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 claim = bonusHeader(12345679);
        claim.setStatus("B");
        claim.setHin(hin);
        claim.setDob(dob);
        BillingONItem item = hcpItem();
        item.setCh1Id(12345679);
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        stubRegeneratedClaims(List.of(claim), List.of(item));
        writeFiledRecords("HJ999998.004", " ".repeat(20), "12345679");

        OhipClaimFileService regeneration = regenerate(loggedInInfo, "HJ999998.004");

        assertThat(regeneration.getErrorFatalMsg()).isEmpty();
        assertThat(claimRecord(regeneration.getValue(), "12345679"))
                .isEqualTo("HEH1234567890AB1980010112345679HCPP" + " ".repeat(44));
    }

    @Test
    void shouldRegenerateFiledBonusClaimAsItWasFiled_whenStoredIdentityFieldsAreNull() throws Exception {
        // A header whose name, health number and date of birth columns are NULL stores no patient
        // identity either; filed without any, it is regenerated without any.
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 claim = bonusHeader(12345679);
        claim.setStatus("B");
        claim.setDemographicName(null);
        claim.setHin(null);
        claim.setDob(null);
        BillingONItem item = hcpItem();
        item.setCh1Id(12345679);
        stubPatient123(loggedInInfo, List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        stubRegeneratedClaims(List.of(claim), List.of(item));
        writeFiledRecords("HJ999998.005", " ".repeat(20), "12345679");

        OhipClaimFileService regeneration = regenerate(loggedInInfo, "HJ999998.005");

        assertThat(regeneration.getErrorFatalMsg()).isEmpty();
        assertThat(regeneration.getErrorMsg()).doesNotContain("HIN is invalid");
        assertThat(claimRecord(regeneration.getValue(), "12345679"))
                .isEqualTo("HEH" + " ".repeat(20) + "12345679HCPP" + " ".repeat(44));
    }

    /** A claim header as the bonus save stores it: no patient name, health number, date of birth or sex. */
    private static BillingONCHeader1 bonusHeader(int id) throws Exception {
        BillingONCHeader1 header = hcpHeader();
        setEntityId(header, id);
        header.setHin("");
        header.setVer("");
        header.setDob("");
        header.setDemographicName("");
        header.setSex("");
        header.setStatus("I");
        return header;
    }

    private OhipClaimFileService newWriter() {
        return new OhipClaimFileService(
                demographicManager, cheaderDao, headerDao, filenameDao, siteDao,
                itemDao, billingServiceDao, diskNameDao, lookupService);
    }

    private static void prepare(OhipClaimFileService writer) {
        writer.setProviderNo("999998");
        writer.setDateRange(new DateRange(
                BillingDates.parseIsoDate("2026-04-01"),
                BillingDates.parseIsoDate("2026-04-30")));
        writer.setEFlag("0");
        writer.setContextPath("");
    }

    private void stubRegeneratedClaims(List<BillingONCHeader1> claims, List<BillingONItem> items) {
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("B")), any(DateRange.class)))
                .thenReturn(claims);
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(claims.stream().map(BillingONCHeader1::getId).toList()))
                .thenReturn(items);
    }

    /** Writes a filed claim file holding one standard header record for each claim number. */
    private void writeFiledRecords(String filename, String identity, String... claimNumbers) throws IOException {
        StringBuilder file = new StringBuilder();
        for (String claimNumber : claimNumbers) {
            file.append("\nHEH").append(identity).append(claimNumber).append("HCPP").append(" ".repeat(44)).append('\r');
        }
        Files.writeString(tempDir.resolve(filename), file.toString());
    }

    private OhipClaimFileService regenerate(LoggedInInfo loggedInInfo, String filename) {
        OhipClaimFileService regeneration = newWriter();
        prepare(regeneration);
        regeneration.setOhipFilename(filename);
        regeneration.readInBillingNo();
        regeneration.createBillingFileStr(loggedInInfo, "0", new String[] {"B"}, true, "P", false);
        return regeneration;
    }

    /** The claim header record (HEH) of one claim number in a generated file. */
    private static String claimRecord(String file, String claimNumber) {
        return file.lines()
                .map(line -> line.replace("\r", ""))
                .filter(line -> line.startsWith("HEH") && line.substring(23, 31).equals(claimNumber))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no header record for claim " + claimNumber));
    }

    /** Patient 123 as the billing lookup returns it: last name, first name, DOB, HIN, version, province, sex. */
    private void stubPatient123(LoggedInInfo loggedInInfo, List<String> billingDemo) {
        Demographic demographic = mock(Demographic.class);
        when(demographic.getRosterStatus()).thenReturn("RO");
        when(demographic.getBirthDayAsString()).thenReturn("1980-01-01");
        when(demographic.getSex()).thenReturn("F");
        when(demographicManager.getDemographic(loggedInInfo, "123")).thenReturn(demographic);
        when(lookupService.getPatientCurBillingDemo(loggedInInfo, "123")).thenReturn(billingDemo);
    }

    @Test
    void shouldSanitizeSummaryProviderToken_whenProviderNoContainsSelectorChars() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 header = hcpHeader();
        header.setProviderNo("99.99/8");
        BillingONItem item = hcpItem();
        Demographic demographic = mock(Demographic.class);
        when(demographic.getRosterStatus()).thenReturn("RO");
        when(demographic.getBirthDayAsString()).thenReturn("1980-01-01");
        when(demographic.getSex()).thenReturn("F");
        when(demographicManager.getDemographic(loggedInInfo, "123")).thenReturn(demographic);
        when(lookupService.getPatientCurBillingDemo(loggedInInfo, "123"))
                .thenReturn(List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("99.99/8"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(header));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678)))
                .thenReturn(List.of(item));
        when(billingServiceDao.codeRequiresSLI("A001A")).thenReturn(false);

        service.setProviderNo("99.99/8");
        service.setDateRange(new DateRange(
                BillingDates.parseIsoDate("2026-04-01"),
                BillingDates.parseIsoDate("2026-04-30")));
        service.setEFlag("0");
        service.setContextPath("");

        service.createBillingFileStr(loggedInInfo, "0", new String[] {"O"}, true, "P", true);

        assertThat(service.getHtmlValue())
                .contains("id='recordShowButton99_99_8'")
                .contains("id='recordHideButton99_99_8'")
                .contains("class='record99_99_8'")
                .contains("jQuery(\".record99_99_8\")")
                .doesNotContain("record99.99/8");
    }

    @Test
    void shouldKeepMutableErrorStatePrivate_forArchitectureContract() throws Exception {
        assertThat(Modifier.isPrivate(
                OhipClaimFileService.class.getDeclaredField("errorFatalMsg").getModifiers()))
                .isTrue();
        assertThat(Modifier.isPrivate(
                OhipClaimFileService.class.getDeclaredField("errorMsg").getModifiers()))
                .isTrue();
        assertThat(Modifier.isPrivate(
                OhipClaimFileService.class.getDeclaredField("errorPartMsg").getModifiers()))
                .isTrue();
        assertThat(OhipClaimFileService.class.getDeclaredField("errorParams")).isNotNull();
    }

    @Test
    void shouldNotAdvertiseThreadSafety_onPrototypeErrorAccessors() throws Exception {
        assertThat(Modifier.isSynchronized(
                OhipClaimFileService.class.getMethod("setErrorMsg", String.class).getModifiers()))
                .isFalse();
        assertThat(Modifier.isSynchronized(
                OhipClaimFileService.class.getMethod("getErrorMsg").getModifiers()))
                .isFalse();
        assertThat(Modifier.isSynchronized(
                OhipClaimFileService.class.getMethod("setErrorParams", String[].class).getModifiers()))
                .isFalse();
        assertThat(Modifier.isSynchronized(
                OhipClaimFileService.class.getMethod("setProviderNo", String.class).getModifiers()))
                .isFalse();
    }

    @Test
    void shouldKeepPrototypeWriterOutsideClassLevelTransactions_forFileSystemConsistency() {
        assertThat(OhipClaimFileService.class.getAnnotation(Transactional.class)).isNull();
    }

    /** Runs the simulated per-provider file for one HCP-header claim whose chart ends with the given province. */
    private LoggedInInfo runClaimWithChart(BillingONCHeader1 header, List<String> chart) {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        stubPatient123(loggedInInfo, chart);
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(header));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678))).thenReturn(List.of(hcpItem()));
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);
        service.setEFlag("1");
        service.createBillingFileStr(loggedInInfo, "42", new String[] {"O"}, true, "P", false);
        return loggedInInfo;
    }

    private static List<String> chartWithProvince(String province) {
        return java.util.Arrays.asList("DOE", "JANE", "19800101", "1234567890", "AB", province, "2");
    }

    @Test
    void shouldLeaveWcbClaimOutAndUnbilled_whenPatientHealthCardIsNotOntario() throws Exception {
        BillingONCHeader1 header = hcpHeader();
        header.setPayProgram("WCB");
        runClaimWithChart(header, chartWithProvince("BC"));

        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorMsg()).contains("12345678 is a WCB claim");
        assertThat(service.getErrorFatalMsg()).isEmpty();

        when(headerDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader());
        service.finalizeGeneratedDisk();
        verify(cheaderDao, never()).find(12345678);
        assertThat(header.getStatus()).isEqualTo("O");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"ON", "on", " ON "})
    void shouldKeepWcbPayProgram_whenPatientHealthCardIsOntario(String province) throws Exception {
        BillingONCHeader1 header = hcpHeader();
        header.setPayProgram("WCB");
        runClaimWithChart(header, chartWithProvince(province));

        assertThat(claimRecord(service.getValue(), "12345678")).contains("12345678WCBP");
        assertThat(service.getErrorMsg()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"1", "2"})
    void shouldSendHcpClaimAsRmb_whenPatientHealthCardIsAnotherProvince(String sex) throws Exception {
        List<String> chart = chartWithProvince("BC");
        chart.set(6, sex);
        runClaimWithChart(hcpHeader(), chart);

        assertThat(claimRecord(service.getValue(), "12345678")).contains("12345678RMBP");
        // Header 2 is "\nHER...\r": 81 characters with its line markers.
        String value = service.getValue();
        int start = value.indexOf("\nHER");
        String her = value.substring(start, value.indexOf('\r', start) + 1);
        assertThat(her).hasSize(81).endsWith(sex + "BC" + " ".repeat(47) + "\r");
        assertThat(service.getErrorFatalMsg()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" "})
    void shouldKeepOntarioFields_whenTheStoredHealthCardProvinceIsMissing(String province) throws Exception {
        runClaimWithChart(hcpHeader(), chartWithProvince(province));

        assertThat(claimRecord(service.getValue(), "12345678"))
                .contains("1234567890AB1980010112345678HCPP");
        assertThat(service.getValue()).doesNotContain("\nHER");
        assertThat(service.getErrorMsg()).isEmpty();
        assertThat(service.getErrorFatalMsg()).isEmpty();
    }

    @Test
    void shouldLeaveRmbClaimOut_whenHealthCardTypeIsLongerThanTwoLetters() throws Exception {
        runClaimWithChart(hcpHeader(), chartWithProvince("US-AK"));

        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorMsg()).contains("not a two-letter province code");
        assertThat(service.getErrorFatalMsg()).isEmpty();
    }

    /**
     * The ministry settles claims with every province and territory but Quebec, and refuses any other code (R03, R05).
     * Bill entry already stores RMB for a card from elsewhere, so both pay programs must follow the rule.
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "HCP, QC, Quebec", "RMB, QC, Quebec", "RMB, PQ, Quebec", "HCP, US, does not take part", "RMB, US, does not take part",
            "HCP, XX, does not take part", "RMB, ON, from Ontario"})
    void shouldLeaveClaimOutWithTheReason_whenProvinceTakesNoReciprocalClaims(
            String payProgram, String cardType, String reason) throws Exception {
        BillingONCHeader1 header = hcpHeader();
        header.setPayProgram(payProgram);
        runClaimWithChart(header, chartWithProvince(cardType));

        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorMsg()).contains("12345678", reason, "left out of this file");
        assertThat(service.getErrorFatalMsg()).isEmpty();
        when(headerDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader());
        service.finalizeGeneratedDisk();
        verify(cheaderDao, never()).find(12345678);
    }

    /** "NF" is the older code for Newfoundland and Labrador that charts can still hold; the ministry's code is "NL". */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"AB,AB", "BC,BC", "MB,MB", "NL,NL", "NF,NL", "NB,NB", "NT,NT", "NS,NS", "PE,PE",
            "SK,SK", "NU,NU", "YT,YT", "ab,AB"})
    void shouldSendReciprocalClaim_whenProvinceTakesPart(String cardType, String code) throws Exception {
        runClaimWithChart(hcpHeader(), chartWithProvince(cardType));

        assertThat(claimRecord(service.getValue(), "12345678")).contains("12345678RMBP");
        assertThat(service.getValue()).contains("DOE      JANE 2" + code + " ".repeat(47));
        assertThat(service.getErrorMsg()).isEmpty();
    }

    /** "Other" names no province: the ministry has no code for it and refuses the claim. */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"HCP", "RMB"})
    void shouldLeaveClaimOut_whenHealthCardTypeIsOther(String payProgram) throws Exception {
        BillingONCHeader1 header = hcpHeader();
        header.setPayProgram(payProgram);
        runClaimWithChart(header, chartWithProvince("OT"));

        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorMsg()).contains("12345678").contains("health card type Other");
        assertThat(service.getErrorFatalMsg()).isEmpty();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    void shouldLeaveRmbClaimOutWithoutError_whenProvinceIsMissing(String hcType) throws Exception {
        BillingONCHeader1 header = hcpHeader();
        header.setPayProgram("RMB");
        header.setProvince(null);

        org.assertj.core.api.Assertions.assertThatCode(() -> runClaimWithChart(header, chartWithProvince(hcType)))
                .doesNotThrowAnyException();

        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorMsg()).contains("not a two-letter province code");
        assertThat(service.getErrorFatalMsg()).isEmpty();
    }

    @Test
    void shouldLeaveWcbClaimOutOfTheSiteFile_whenPatientHealthCardIsNotOntario() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 header = hcpHeader();
        header.setPayProgram("WCB");
        stubPatient123(loggedInInfo, chartWithProvince("BC"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(header));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678))).thenReturn(List.of(hcpItem()));
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);

        service.createSiteBillingFileStr(loggedInInfo, "42", new String[] {"O"});

        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorFatalMsg()).isEmpty();
        assertThat(service.getHtmlCode())
                .contains("<td colspan='9'><font color='red'>The billing no:12345678 is a WCB claim");
    }

    @Test
    void shouldShowWcbClaimLeftOutInThePreview_whenARealFileHoldsAnOutOfProvinceCard() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        BillingONCHeader1 header = hcpHeader();
        header.setPayProgram("WCB");
        stubPatient123(loggedInInfo, chartWithProvince("BC"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(header));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678))).thenReturn(List.of(hcpItem()));
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);

        service.createBillingFileStr(loggedInInfo, "42", new String[] {"O"}, false, "P", false);

        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorFatalMsg()).isEmpty();
        assertThat(service.getHtmlCode())
                .contains("<td colspan='11'><font color='red'>The billing no:12345678 is a WCB claim");
    }

    @Test
    void shouldLeaveRmbClaimOutOfTheSiteFile_whenHealthCardTypeIsNotTwoLetters() throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        stubPatient123(loggedInInfo, chartWithProvince("US-AK"));
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("O")), any(DateRange.class)))
                .thenReturn(List.of(hcpHeader()));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678))).thenReturn(List.of(hcpItem()));
        service.stageRegeneratedBatchHeader(completeBatchHeader(), () -> { });
        prepare(service);

        service.createSiteBillingFileStr(loggedInInfo, "42", new String[] {"O"});

        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorFatalMsg()).isEmpty();
        assertThat(service.getHtmlCode())
                .contains("<td colspan='9'><font color='red'>The billing no:12345678 has a health card type that is not a two-letter province code");
    }

    @Test
    void shouldKeepPatPayProgram_whenPatientHealthCardIsAnotherProvince() throws Exception {
        BillingONCHeader1 header = hcpHeader();
        header.setPayProgram("PAT");
        runClaimWithChart(header, chartWithProvince("BC"));

        assertThat(claimRecord(service.getValue(), "12345678")).contains("12345678PATP");
        assertThat(service.getValue()).doesNotContain("RMB");
        assertThat(service.getErrorMsg()).isEmpty();
    }

    private static BillingONCHeader1 hcpHeader() throws Exception {
        BillingONCHeader1 header = new BillingONCHeader1();
        setEntityId(header, 12345678);
        header.setTranscId("HE");
        header.setRecId("H");
        header.setHin("1234567890");
        header.setVer("AB");
        header.setDob("19800101");
        header.setPayProgram("HCP");
        header.setPayee("P");
        header.setRefNum("");
        header.setFaciltyNum("0000");
        header.setAdmissionDate(null);
        header.setRefLabNum("");
        header.setManReview("");
        header.setLocation("0000");
        header.setDemographicNo(123);
        header.setProviderNo("999998");
        header.setAppointmentNo(0);
        header.setDemographicName("DOE,JANE");
        header.setSex("F");
        header.setProvince("ON");
        header.setBillingDate(BillingDates.parseIsoDate("2026-04-02"));
        header.setBillingTime(BillingDates.parseIsoTime("00:00:00"));
        header.setTotal(new BigDecimal("12.34"));
        header.setPaid(BigDecimal.ZERO);
        header.setStatus("O");
        header.setComment("");
        header.setVisitType("00");
        header.setProviderOhipNo("123456");
        header.setProviderRmaNo("");
        header.setApptProviderNo("999998");
        header.setAsstProviderNo("");
        header.setCreator("999998");
        header.setClinic("");
        return header;
    }

    private static BillingONItem hcpItem() {
        BillingONItem item = new BillingONItem();
        item.setCh1Id(12345678);
        item.setTranscId("HE");
        item.setRecId("T");
        item.setServiceCode("A001A");
        item.setFee("12.34");
        item.setServiceCount("1");
        item.setServiceDate(BillingDates.parseIsoDate("2026-04-02"));
        item.setDx("401");
        item.setDx1("");
        item.setDx2("");
        item.setStatus("O");
        return item;
    }

    private static void setEntityId(Object entity, Integer id) throws Exception {
        java.lang.reflect.Field field = entity.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(entity, id);
    }

    @Test
    void shouldRetainPriorOutputUnderLegacyTimestampName_afterCommittedRegeneration() throws IOException {
        // OSCAR 19 renamed the previous OHIP file to <name>.<epochMillis>; operators
        // find the prior submission there, and no hidden rollback copy is left behind.
        Path original = tempDir.resolve("claim.retain.txt");
        Files.writeString(original, "prior claim output");
        service.setOhipFilename("claim.retain.txt");
        service.backupFileForRollback();
        service.writeFile("replacement");

        service.retainFileBackup();

        assertThat(original).hasContent("replacement\032");
        try (var files = Files.list(tempDir)) {
            var names = files.map(path -> path.getFileName().toString()).sorted().toList();
            assertThat(names).hasSize(2);
            assertThat(names).anySatisfy(name -> assertThat(name).matches("claim\\.retain\\.txt\\.\\d{13}"));
            assertThat(names).noneMatch(name -> name.startsWith(".ohip-preview-"));
        }
        try (var files = Files.list(tempDir)) {
            Path retained = files.filter(path -> path.getFileName().toString().endsWith(".txt") == false).findFirst().orElseThrow();
            assertThat(retained).hasContent("prior claim output");
        }
        // A second call is a no-op: the backup has already been handed over.
        service.retainFileBackup();
    }

    @Test
    void shouldKeepRollbackCopyAndNotThrow_whenRetainingBackupFails() throws IOException {
        // Best effort after a committed regeneration: a failure here must not reach the
        // caller, which would otherwise report the committed disk as uncertain.
        Path original = tempDir.resolve("claim.keep.txt");
        Files.writeString(original, "prior claim output");
        service.setOhipFilename("claim.keep.txt");
        service.backupFileForRollback();
        service.writeFile("replacement");
        CarlosProperties.getInstance().remove("HOME_DIR");
        try {
            service.retainFileBackup();
        } finally {
            CarlosProperties.getInstance().put("HOME_DIR", tempDir.toString() + File.separator);
        }

        assertThat(original).hasContent("replacement\032");
        try (var files = Files.list(tempDir)) {
            assertThat(files.map(path -> path.getFileName().toString()))
                    .anyMatch(name -> name.startsWith(".ohip-preview-"));
        }
        // The hand-over is still pending, so a later restore can use the rollback copy.
        service.restoreRenamedFile();
        assertThat(original).hasContent("prior claim output");
    }

    @Test
    void shouldReportOutputFilePresence_forConfiguredOhipFilename() throws IOException {
        service.setOhipFilename("claim.exists.txt");
        assertThat(service.outputFileExists()).isFalse();

        Files.writeString(tempDir.resolve("claim.exists.txt"), "");

        assertThat(service.outputFileExists()).isTrue();
    }

    @Test
    void shouldTransliterateAccentedLetters_forHealthCardName() {
        // The spec forbids special characters; deleting the letter (the old \\W strip)
        // changed "Côté" into "CT". Transliterate, then drop what is still not A-Z/0-9.
        assertThat(OhipClaimFileService.mohName("Côté")).isEqualTo("COTE");
        assertThat(OhipClaimFileService.mohName(" Hélène-Marie ")).isEqualTo("HELENEMARIE");
        assertThat(OhipClaimFileService.mohName("O'Brien")).isEqualTo("OBRIEN");
        assertThat(OhipClaimFileService.mohName(null)).isEmpty();
    }

    @Test
    void shouldUpperCaseAsciiLettersOnly_forAlphabeticFields() {
        assertThat(OhipClaimFileService.upperAscii("a001a")).isEqualTo("A001A");
        assertThat(OhipClaimFileService.upperAscii("mn")).isEqualTo("MN");
        assertThat(OhipClaimFileService.upperAscii("é")).isEqualTo("é");
        assertThat(OhipClaimFileService.upperAscii(null)).isNull();
    }

    @Test
    void shouldReportOversizedValueAsFatal_insteadOfThrowing() {
        // A 7-character referral number used to throw StringIndexOutOfBounds and
        // surface as a "file write" failure; it is a data error on the claim.
        service.setErrorFatalMsg("");
        String padded = service.rightJustify(" ", 6, "1234567");

        assertThat(padded).hasSize(6);
        assertThat(service.getErrorFatalMsg()).contains("7 characters").contains("6-character field")
                .doesNotContain("1234567");
    }

    @Test
    void shouldTreatMissingOutputFileAsEmptyDedupSet_whenRegenerating() throws IOException {
        // A disk whose file was never written (failed generation) or was removed:
        // nothing to dedup against, so regeneration can write it instead of failing.
        service.setOhipFilename("never-written.txt");

        service.readInBillingNo();

        assertThat(service.getErrorFatalMsg()).isEmpty();
    }

    @Test
    void shouldLeaveAnUnrecordedCompanionAlone_whenTheLegacyHtmlFilenameIsBlank() {
        service.setOhipFilename("prior.001");
        service.setHtmlFilename(" ");
        service.readInBillingNo();
        org.mockito.Mockito.verify(diskNameDao, org.mockito.Mockito.never()).importedFilenameReviews(" ");
        assertThat(service.getErrorFatalMsg()).isEmpty();
    }

    @Test
    void shouldRefuseEmptyDedup_whenImportedFileIsAmbiguous() {
        String filename = "o19-claim-2021-2-0.claim";
        service.setOhipFilename(filename);
        when(diskNameDao.importedFilenameReviews(filename)).thenReturn(java.util.List.of(
                new io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao.FileReview(
                        "shared.001", filename, "ambiguous", null, null, false)));
        assertThatThrownBy(service::readInBillingNo)
                .isInstanceOf(BillingFileWriteException.class)
                .hasMessageContaining("requires reconciliation");
    }

    @Test
    void shouldRefuseRegeneration_whenImportedHtmlCompanionIsAmbiguous() {
        service.setOhipFilename("ordinary.001");
        String html = "o19-html-2021-2-0.html";
        service.setHtmlFilename(html);
        when(diskNameDao.importedFilenameReviews(html)).thenReturn(java.util.List.of(
                new io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao.FileReview(
                        "shared.html", html, "ambiguous", null, null, false)));
        assertThatThrownBy(service::readInBillingNo)
                .isInstanceOf(BillingFileWriteException.class)
                .hasMessageContaining("requires reconciliation");
    }

    @Test
    void shouldReportOmission_whenAClaimHasNoPatientRecord() throws Exception {
        runClaimWithChart(hcpHeader(), null);
        assertThat(service.getValue()).doesNotContain("12345678");
        assertThat(service.getErrorMsg()).contains("12345678 has no matching patient record");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" ", "X", "O", "U", "3"})
    void shouldReportOmission_whenReciprocalBillingWouldSendAnUnknownSex(String sex) throws Exception {
        BillingONCHeader1 header = hcpHeader();
        List<String> chart = chartWithProvince("BC");
        chart.set(6, sex);
        runClaimWithChart(header, chart);
        assertThat(service.getValue()).doesNotContain("12345678", "\nHER");
        assertThat(service.getErrorMsg()).contains("12345678 has no supported sex code for reciprocal billing");

        when(headerDao.find(42)).thenReturn(new io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader());
        service.finalizeGeneratedDisk();
        verify(cheaderDao, never()).find(12345678);
        assertThat(header.getStatus()).isEqualTo("O");
    }

    @Test
    void shouldKeepOntarioClaim_whenSexIsMissingAndNoReciprocalHeaderIsRequired() throws Exception {
        List<String> chart = chartWithProvince("ON");
        chart.set(6, " ");
        runClaimWithChart(hcpHeader(), chart);
        assertThat(claimRecord(service.getValue(), "12345678")).hasSize(79);
        assertThat(service.getErrorMsg()).isEmpty();
    }

    @Test
    void shouldKeepPatientlessBonus_whenTheOriginalChartIsUnavailable() throws Exception {
        LoggedInInfo login = mock(LoggedInInfo.class);
        BillingONCHeader1 bonus = bonusHeader(12345678);
        BillingONItem item = hcpItem();
        item.setServiceCode("Q040A");
        when(cheaderDao.findByProviderStatusAndDateRange(eq("999998"), eq(List.of("I")), any(DateRange.class)))
                .thenReturn(List.of(bonus));
        when(itemDao.findByCh1IdsExcludingDeletedAndSettled(List.of(12345678))).thenReturn(List.of(item));
        prepare(service);
        service.setEFlag("0");
        service.createBillingFileStr(login, "0", new String[] {"I"}, true, "P", false);
        assertThat(service.getValue()).contains("\nHEH" + " ".repeat(20) + "12345678HCPP", "\nHETQ040A");
        verify(lookupService, never()).getPatientCurBillingDemo(login, "123");
    }
}
