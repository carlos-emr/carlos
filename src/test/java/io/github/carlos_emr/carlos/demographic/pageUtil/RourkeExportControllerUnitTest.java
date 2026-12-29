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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.commn.model.DataExport;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.RecordSummary;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class RourkeExportControllerUnitTest extends CarlosUnitTestBase {
    private static final String FILE = "rourke2009_export-2026-10-02.12.30.00.zip";
    @TempDir Path directory;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private DataExportDao exports;
    private ClinicDAO clinic;
    private DemographicDao demographicDao;
    private Rourke2009DAO rourke2009Dao;
    private RecordDirectory records;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<LoggedInInfo> login;
    private MockedStatic<CarlosProperties> properties;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        exports = createAndRegisterMock(DataExportDao.class);
        clinic = createAndRegisterMock(ClinicDAO.class);
        demographicDao = createAndRegisterMock(DemographicDao.class);
        rourke2009Dao = createAndRegisterMock(Rourke2009DAO.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class);
        records = mock(RecordDirectory.class);
        registerMock(OriginalFormTable.class, new OriginalFormTable(records, mock(FormCatalog.class)));
        request = new MockHttpServletRequest("GET", "/demographic/eRourkeExport");
        request.setParameter("method", "getFile");
        request.setParameter("zipFile", FILE);
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(loggedInInfo);
        CarlosProperties config = mock(CarlosProperties.class);
        when(config.getProperty("DOCUMENT_DIR")).thenReturn(directory.toString());
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(config);
        when(security.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(true);
        when(security.hasPrivilege(loggedInInfo, "_admin", "r", null)).thenReturn(true);
        DataExport export = new DataExport();
        export.setFile(FILE);
        when(exports.findAllByType(DataExportDao.ROURKE)).thenReturn(List.of(export));
    }

    @AfterEach
    void tearDown() {
        properties.close();
        login.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectExportMutation_beforeQueryingPersistence(String method) throws Exception {
        request.setMethod(method);
        request.removeParameter("method");
        RourkeExportController action = newController(RourkeExportController.class);
        RourkeExportForm form = new RourkeExportForm();
        form.setPatientSet("owned-set");
        assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(exports, clinic);
    }

    @Test
    void shouldDownloadRecordedExport_whenDispatchedThroughExecute() throws Exception {
        byte[] bytes = {80, 75, 3, 4, 0, 1};
        Files.write(directory.resolve(FILE), bytes);
        Files.write(directory.resolve(FILE + ".patients"), List.of(DigestUtils.sha256Hex(bytes), "1", "101"));
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, "101")).thenReturn(true);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        assertThat(newController(RourkeExportController.class).execute(request, response, new RourkeExportForm())).isEqualTo(PageSupport.NONE);
        logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(LogConst.READ), eq(LogConst.CON_DOCUMENT), eq(FILE), any()));
        assertThat(response.getContentAsByteArray()).containsExactly(bytes);
        assertThat(response.getContentType()).isEqualTo("application/zip");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"" + FILE + "\"");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(exports, never()).persist(any());
    }

    @Test
    void shouldRefuseArchive_whenAnyIncludedPatientIsOutsideDownloadersScope() throws Exception {
        byte[] bytes = {80, 75, 3, 4, 0, 1};
        Files.write(directory.resolve(FILE), bytes);
        Files.write(directory.resolve(FILE + ".patients"), List.of(DigestUtils.sha256Hex(bytes), "2", "101", "102"));
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, "101")).thenReturn(true);

        assertThat(newController(RourkeExportController.class).execute(request, response, new RourkeExportForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "invalid count", "negative count", "truncated", "duplicate", "invalid patient", "extra row", "wrong archive"})
    void shouldRequireRegeneration_whenAudienceCannotBeVerified(String invalid) throws Exception {
        byte[] bytes = {80, 75, 3, 4, 0, 1};
        Files.write(directory.resolve(FILE), bytes);
        String hash = DigestUtils.sha256Hex(bytes);
        List<String> audience = switch (invalid) {
            case "missing" -> List.of();
            case "invalid count" -> List.of(hash, "unknown");
            case "negative count" -> List.of(hash, "-1");
            case "truncated" -> List.of(hash, "2", "101");
            case "duplicate" -> List.of(hash, "2", "101", "101");
            case "invalid patient" -> List.of(hash, "1", "0");
            case "extra row" -> List.of(hash, "1", "101", "102");
            case "wrong archive" -> List.of(DigestUtils.sha256Hex("another archive"), "1", "101");
            default -> throw new IllegalArgumentException(invalid);
        };
        if (!audience.isEmpty()) {
            Files.write(directory.resolve(FILE + ".patients"), audience);
        }

        assertThat(newController(RourkeExportController.class).execute(request, response, new RourkeExportForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"../secret.zip", "other.zip", "rourke2009_export-1.zip/../secret", "rourke2009_export-1.zip\r\nHeader: injected"})
    void shouldRejectInvalidFilename_whenDownloadRequested(String filename) throws Exception {
        request.setParameter("zipFile", filename);
        newController(RourkeExportController.class).execute(request, response, new RourkeExportForm());
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(exports);
    }

    @Test
    void shouldRejectUnrecordedExport_whenFileExists() throws Exception {
        Files.writeString(directory.resolve(FILE), "synthetic export");
        when(exports.findAllByType(DataExportDao.ROURKE)).thenReturn(List.of());
        newController(RourkeExportController.class).execute(request, response, new RourkeExportForm());
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldReturnNotFound_whenRecordedFileMissing() throws Exception {
        newController(RourkeExportController.class).execute(request, response, new RourkeExportForm());
        assertThat(response.getStatus()).isEqualTo(404);
    }

    @Test
    void shouldRejectEscapingSymlink_whenRecordedFilePointsOutsideDirectory(@TempDir Path outside) throws Exception {
        Path secret = Files.writeString(outside.resolve("secret"), "synthetic secret");
        Files.createSymbolicLink(directory.resolve(FILE), secret);
        newController(RourkeExportController.class).execute(request, response, new RourkeExportForm());
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic", "_admin"})
    void shouldDenyDownload_whenPrivilegeMissing(String privilege) {
        when(security.hasPrivilege(loggedInInfo, privilege, "r", null)).thenReturn(false);
        assertThatThrownBy(() -> PageRequests.answer(newController(RourkeExportController.class), "execute", security, request, response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(exports);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic", "_admin"})
    void shouldDenyExecute_whenDemographicOrAdminPrivilegeMissing(String privilege) {
        request.setMethod("POST");
        request.removeParameter("method");
        when(security.hasPrivilege(loggedInInfo, privilege, "r", null)).thenReturn(false);
        assertThatThrownBy(() -> PageRequests.answer(newController(RourkeExportController.class), "execute", security, request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (" + privilege + ")");
        verifyNoInteractions(exports, clinic);
    }

    @Test
    void shouldExcludePatient_whenPrivacyLockoutOrPatientPrivilegeDeniesAccess() {
        RourkeExportController action = newController(RourkeExportController.class);

        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, "101")).thenReturn(true);
        assertThat(action.isPatientPermittedForExport(loggedInInfo, 101)).isTrue();

        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 102)).thenReturn(false);
        assertThat(action.isPatientPermittedForExport(loggedInInfo, 102)).isFalse();

        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 103)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, "103")).thenReturn(false);
        assertThat(action.isPatientPermittedForExport(loggedInInfo, 103)).isFalse();

        assertThat(action.isPatientPermittedForExport(loggedInInfo, null)).isFalse();
        assertThat(action.isPatientPermittedForExport(null, 101)).isFalse();
    }

    @Test
    void shouldRemoveTheArchiveAndItsPatientManifest_whenRegistrationFails() throws Exception {
        String zipName = "rourke2009_export-2026-12-07.10.00.00-000001.zip";
        Files.writeString(directory.resolve(zipName), "SYNTHETIC-ARCHIVE");
        Files.writeString(directory.resolve(zipName + ".patients"), "hash\n1\n101\n");
        Files.writeString(directory.resolve(FILE), "SYNTHETIC-REGISTERED-ARCHIVE");
        var failure = new IllegalStateException("synthetic DataExport failure");
        org.mockito.Mockito.doThrow(failure).when(exports).persist(any());
        DataExport export = new DataExport();
        export.setFile(zipName);

        assertThatThrownBy(() -> newController(RourkeExportController.class).registerExport(export)).isSameAs(failure);

        assertThat(directory.resolve(zipName)).doesNotExist();
        assertThat(directory.resolve(zipName + ".patients")).doesNotExist();
        assertThat(failure.getSuppressed()).isEmpty();
        // Only the failed export's own files are removed.
        assertThat(directory.resolve(FILE)).exists();
    }

    @Test
    void shouldRemoveTheArchiveAndThePartialManifest_whenWritingTheManifestFails(@TempDir Path tmpDir) throws Exception {
        var patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setDemographicNo(101);
        patient.setLastName("ManifestSynthetic");
        patient.setFirstName("PatientOne");
        patient.setYearOfBirth("2024");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("15");
        patient.setSex("F");
        var form = new io.github.carlos_emr.carlos.form.model.FormRourke2009();
        form.setP1_birthRemarksr1((byte) 1);
        when(demographicDao.getDemographic("101")).thenReturn(patient);
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, "101")).thenReturn(true);
        when(rourke2009Dao.findAllDistinctForms(101)).thenReturn(List.of(form));
        var diskFull = new java.io.IOException("synthetic manifest write failure");

        try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            // The manifest is created, then its content cannot be written: only then is it this export's to remove.
            files.when(() -> Files.newBufferedWriter(any(Path.class), any(java.nio.charset.Charset.class),
                    any(java.nio.file.OpenOption[].class))).thenAnswer(invocation -> {
                        Path target = invocation.getArgument(0);
                        if (!target.getFileName().toString().endsWith(".patients")) {
                            return invocation.callRealMethod();
                        }
                        Files.createFile(target);
                        return new java.io.BufferedWriter(new java.io.Writer() {
                            @Override public void write(char[] buffer, int offset, int length) throws java.io.IOException {
                                throw diskFull;
                            }
                            @Override public void flush() throws java.io.IOException {
                                throw diskFull;
                            }
                            @Override public void close() {
                            }
                        });
                    });

            assertThatThrownBy(() -> newController(RourkeExportController.class).make(loggedInInfo, List.of("101"), tmpDir.toString()))
                    .isSameAs(diskFull);
        }

        try (var left = Files.list(directory)) {
            assertThat(left.filter(path -> path.getFileName().toString().startsWith("rourke2009_export-")))
                    .as("no archive or patient manifest is left for an export that failed")
                    .isEmpty();
        }
    }

    @Test
    void shouldRemoveOnlyTheArchive_whenAnotherExportCreatedTheManifestFirst(@TempDir Path tmpDir) throws Exception {
        stubOneExportablePatient();
        var foreignManifest = new java.util.concurrent.atomic.AtomicReference<Path>();

        try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            // Another export creates the same manifest name between the existence check and CREATE_NEW.
            files.when(() -> Files.newBufferedWriter(any(Path.class), any(java.nio.charset.Charset.class),
                    any(java.nio.file.OpenOption[].class))).thenAnswer(invocation -> {
                        Path target = invocation.getArgument(0);
                        if (!target.getFileName().toString().endsWith(".patients")) {
                            return invocation.callRealMethod();
                        }
                        Files.writeString(target, "OTHER-EXPORT-MANIFEST");
                        foreignManifest.set(target);
                        return invocation.callRealMethod();
                    });

            assertThatThrownBy(() -> newController(RourkeExportController.class).make(loggedInInfo, List.of("101"), tmpDir.toString()))
                    .isInstanceOf(java.nio.file.FileAlreadyExistsException.class);
        }

        assertThat(foreignManifest.get()).as("the manifest was reached").isNotNull();
        assertThat(Files.readString(foreignManifest.get()))
                .as("a manifest this export did not create is left as it was")
                .isEqualTo("OTHER-EXPORT-MANIFEST");
        try (var left = Files.list(directory)) {
            assertThat(left.filter(path -> path.getFileName().toString().endsWith(".zip")))
                    .as("the archive of the failed export is removed")
                    .isEmpty();
        }
    }

    @Test
    void shouldRemoveTheArchive_whenTheArchiveDigestCannotBeRead(@TempDir Path tmpDir) throws Exception {
        stubOneExportablePatient();
        var unreadable = new java.io.IOException("synthetic archive read failure");

        try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            files.when(() -> Files.newInputStream(any(Path.class), any(java.nio.file.OpenOption[].class)))
                    .thenAnswer(invocation -> {
                        Path source = invocation.getArgument(0);
                        if (isExportArchive(source)) {
                            throw unreadable;
                        }
                        return invocation.callRealMethod();
                    });

            assertThatThrownBy(() -> newController(RourkeExportController.class).make(loggedInInfo, List.of("101"), tmpDir.toString()))
                    .isSameAs(unreadable);
        }

        try (var left = Files.list(directory)) {
            assertThat(left.filter(path -> path.getFileName().toString().startsWith("rourke2009_export-")))
                    .as("neither the archive nor a manifest is left when the archive cannot be hashed")
                    .isEmpty();
        }
    }

    @Test
    void shouldRetryWithAnotherName_whenTheArchiveNameIsTakenDuringTheCopy(@TempDir Path tmpDir) throws Exception {
        stubOneExportablePatient();
        var collisions = new java.util.concurrent.atomic.AtomicInteger();

        String zipName;
        try (MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            // Another export takes the first name between the existence check and the copy.
            files.when(() -> Files.copy(any(Path.class), any(Path.class), any(java.nio.file.CopyOption[].class)))
                    .thenAnswer(invocation -> {
                        Path target = invocation.getArgument(1);
                        if (isExportArchive(target) && collisions.getAndIncrement() == 0) {
                            throw new java.nio.file.FileAlreadyExistsException(target.getFileName().toString());
                        }
                        return invocation.callRealMethod();
                    });

            zipName = newController(RourkeExportController.class).make(loggedInInfo, List.of("101"), tmpDir.toString());
        }

        assertThat(collisions.get()).as("the first copy collided and a second name was tried").isEqualTo(2);
        assertThat(directory.resolve(zipName)).exists();
        assertThat(Files.readAllLines(directory.resolve(zipName + ".patients")))
                .as("the manifest of the retried export names its archive digest, count and patient")
                .containsExactly(DigestUtils.sha256Hex(Files.readAllBytes(directory.resolve(zipName))), "1", "101");
        try (var left = Files.list(directory)) {
            assertThat(left.filter(path -> path.getFileName().toString().endsWith(".zip")))
                    .as("only the retried archive is published")
                    .hasSize(1);
        }
    }

    private static boolean isExportArchive(Path path) {
        String name = path.getFileName().toString();
        return name.startsWith("rourke2009_export-") && name.endsWith(".zip");
    }

    /** Two patients with a visit in the original table. The installed form has continued the visit of the second one. */
    @Test
    void shouldWriteNoArchive_whenAVisitWasContinuedOutsideTheOriginalTable(@TempDir Path tmpDir) throws Exception {
        stubOneExportablePatient();
        var second = new io.github.carlos_emr.carlos.commn.model.Demographic();
        second.setDemographicNo(102);
        when(demographicDao.getDemographic("102")).thenReturn(second);
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 102)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, "102")).thenReturn(true);
        var source = new HistorySource("visits", "FAKE", java.util.Set.of(), "carlos", java.util.Map.of("record",
                new HistorySource.Relation("formRourke2009", "ID", "demographic_no", null, null, null, null, java.util.Map.of())), false,
                new HistorySource.Access(List.of(), java.util.Set.of(), false), HistorySource.Listing.LISTED, HistorySource.Write.FROZEN, 1000);
        when(records.sources()).thenReturn(List.of(source));
        when(records.chartRecords(List.of(source), 101)).thenReturn(java.util.Map.of("visits", new RecordDirectory.SourceRecords(List.of(visit(7)), null)));
        when(records.chartRecords(List.of(source), 102)).thenReturn(java.util.Map.of("visits", new RecordDirectory.SourceRecords(List.of(visit(8), visit(1000)), null)));

        assertThat(newController(RourkeExportController.class).make(loggedInInfo, List.of("101"), tmpDir.toString())).endsWith(".zip");
        long before = archives();
        assertThatThrownBy(() -> newController(RourkeExportController.class).make(loggedInInfo, List.of("101", "102"), tmpDir.toString()))
                .isInstanceOfSatisfying(RourkeExportController.VisitsMissing.class, refused -> assertThat(refused.patients).isEqualTo(1));
        assertThat(archives()).isEqualTo(before);
    }

    @Test
    void shouldWriteNoArchive_whenImportedChoicesCannotBeRepresented(@TempDir Path tmpDir) throws Exception {
        stubOneExportablePatient();
        when(rourke2009Dao.hasUnexportableVisit(101)).thenReturn(true);
        assertThatThrownBy(() -> newController(RourkeExportController.class).make(loggedInInfo, List.of("101"), tmpDir.toString()))
                .isInstanceOfSatisfying(RourkeExportController.VisitsMissing.class, refused -> assertThat(refused.patients).isEqualTo(1));
        verify(rourke2009Dao, never()).findAllDistinctForms(101);
        assertThat(archives()).isZero();
    }

    @Test
    void shouldNotQueryMissingColumnsOnAnOlderLayout(@TempDir Path tmpDir) throws Exception {
        stubOneExportablePatient();
        when(rourke2009Dao.missingExportColumns()).thenReturn(true);
        when(rourke2009Dao.latestRevision(101)).thenReturn(37);
        assertThatThrownBy(() -> newController(RourkeExportController.class).make(loggedInInfo, List.of("101"), tmpDir.toString()))
                .isInstanceOf(RourkeExportController.VisitsMissing.class);
        verify(rourke2009Dao, never()).hasUnexportableVisit(101);
        verify(rourke2009Dao, never()).findAllDistinctForms(101);
        assertThat(archives()).isZero();
    }

    private static RecordSummary visit(int id) {
        return new RecordSummary(new RecordRef("visits", id), null, null, null, null, null, "unknown", null, false);
    }

    private long archives() throws java.io.IOException {
        try (var files = Files.list(directory)) {
            return files.count();
        }
    }

    private void stubOneExportablePatient() {
        var patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setDemographicNo(101);
        patient.setLastName("ManifestSynthetic");
        patient.setFirstName("PatientOne");
        patient.setYearOfBirth("2024");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("15");
        patient.setSex("F");
        var form = new io.github.carlos_emr.carlos.form.model.FormRourke2009();
        form.setP1_birthRemarksr1((byte) 1);
        when(demographicDao.getDemographic("101")).thenReturn(patient);
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, "101")).thenReturn(true);
        when(rourke2009Dao.findAllDistinctForms(101)).thenReturn(List.of(form));
    }

    @Test
    void shouldKeepTheArchive_whenRegistrationSucceeds() throws Exception {
        String zipName = "rourke2009_export-2026-12-07.10.00.00-000002.zip";
        Files.writeString(directory.resolve(zipName), "SYNTHETIC-ARCHIVE");
        Files.writeString(directory.resolve(zipName + ".patients"), "hash\n1\n101\n");
        DataExport export = new DataExport();
        export.setFile(zipName);

        newController(RourkeExportController.class).registerExport(export);

        verify(exports).persist(export);
        assertThat(directory.resolve(zipName)).exists();
        assertThat(directory.resolve(zipName + ".patients")).exists();
    }

    @Test
    void shouldOmitRestrictedPatientsAndIsolateConcurrentArchives_whenGeneratingRourkeExport(@TempDir Path tmpDir)
            throws Exception {
        // Plant a stale Rourke2009Export.xml in shared tmpDir to prove per-export staging never reuses it.
        Files.writeString(tmpDir.resolve("Rourke2009Export.xml"), "<STALE_RESTRICTED_PATIENT/>");

        var allowed = new io.github.carlos_emr.carlos.commn.model.Demographic();
        allowed.setDemographicNo(101);
        allowed.setLastName("AllowedSynthetic");
        allowed.setFirstName("PatientOne");
        allowed.setHin("9000000101");
        allowed.setYearOfBirth("2024");
        allowed.setMonthOfBirth("01");
        allowed.setDateOfBirth("15");
        allowed.setSex("F");
        allowed.setPostal("M5V 1A1");

        var locked = new io.github.carlos_emr.carlos.commn.model.Demographic();
        locked.setDemographicNo(102);
        locked.setLastName("LockedSynthetic");
        locked.setFirstName("PatientTwo");
        locked.setHin("9000000102");
        locked.setYearOfBirth("2023");
        locked.setMonthOfBirth("06");
        locked.setDateOfBirth("20");
        locked.setSex("M");
        locked.setPostal("V6B 2W9");

        var allowedForm = new io.github.carlos_emr.carlos.form.model.FormRourke2009();
        allowedForm.setP1_birthRemarksr1((byte) 1);
        var lockedForm = new io.github.carlos_emr.carlos.form.model.FormRourke2009();
        lockedForm.setP1_birthRemarksr1((byte) 1);

        when(demographicDao.getDemographic("101")).thenReturn(allowed);
        when(demographicDao.getDemographic("102")).thenReturn(locked);
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        when(security.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 102)).thenReturn(false);
        when(rourke2009Dao.findAllDistinctForms(101)).thenReturn(List.of(allowedForm));
        when(rourke2009Dao.findAllDistinctForms(102)).thenReturn(List.of(lockedForm));

        RourkeExportController action = newController(RourkeExportController.class);
        String firstZip = action.make(loggedInInfo, List.of("101", "102"), tmpDir.toString());
        String secondZip = action.make(loggedInInfo, List.of("101", "102"), tmpDir.toString());

        assertThat(firstZip).matches("rourke2009_export-[0-9.\\-]+\\.zip");
        assertThat(secondZip).matches("rourke2009_export-[0-9.\\-]+\\.zip").isNotEqualTo(firstZip);
        assertThat(Files.readAllLines(directory.resolve(firstZip + ".patients")))
                .containsExactly(DigestUtils.sha256Hex(Files.readAllBytes(directory.resolve(firstZip))), "1", "101");
        verify(rourke2009Dao, never()).findAllDistinctForms(102);

        StringBuilder xml = new StringBuilder();
        try (var zip = new java.util.zip.ZipInputStream(Files.newInputStream(directory.resolve(firstZip)))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().endsWith(".xml")) {
                    xml.append(new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                }
            }
        }
        assertThat(xml.toString())
                .contains("AllowedSynthetic")
                .contains("M5V")
                .doesNotContain("LockedSynthetic")
                .doesNotContain("V6B")
                .doesNotContain("STALE_RESTRICTED_PATIENT");
    }

    @Test
    void shouldPreserveOneMonthEyeResult_whenTwoMonthVisitHasConcerns() {
        var form = new io.github.carlos_emr.carlos.form.model.FormRourke2009();
        form.setP1_eyes1mOk((byte) 1);
        form.setP2_eyes2mOkConcerns((byte) 1);
        var patient = io.github.carlos_emr.carlos.utility.LegacyXmlBeans.newInstance(
                cdsrourke.PatientDocument.class, cdsrourke.PatientDocument.type).addNewPatient();
        newController(RourkeExportController.class).buildPhysicalExam(patient, form);
        assertThat(patient.getEYE1M()).isEqualTo(java.math.BigInteger.ZERO);
        assertThat(patient.getEYE2M()).isEqualTo(java.math.BigInteger.ONE);
    }
}
