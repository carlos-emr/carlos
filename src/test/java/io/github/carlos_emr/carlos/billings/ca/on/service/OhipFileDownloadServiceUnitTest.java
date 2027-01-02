/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao.FileReview;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnFileAccessService.DownloadAccess;
import io.github.carlos_emr.carlos.util.DownloadStorageWarnings;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.StoredFileDownload;
import io.github.carlos_emr.carlos.utility.StoredFileDownload.OpenFile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Real files and the real guard for claim files; who owns a file is answered by a mock. */
@Tag("unit")
@Tag("billing")
@Tag("security")
@Isolated
class OhipFileDownloadServiceUnitTest {

    private static final String NAME = "HA123456.001";

    private final BillingOnFileAccessService access = mock(BillingOnFileAccessService.class);
    private final BillingFilenameImportDao imports = mock(BillingFilenameImportDao.class);
    private final OhipFileDownloadService downloads = new OhipFileDownloadService(access, imports);
    private final LoggedInInfo user = new LoggedInInfo();
    private Object previousHome;
    private Object previousRegion;

    @TempDir
    private Path directory;

    @BeforeEach
    void setUp() {
        CarlosProperties settings = CarlosProperties.getInstance();
        previousHome = settings.setProperty("HOME_DIR", directory.toString());
        previousRegion = settings.setProperty("billregion", "ON");
        when(access.downloadAccess(any(), anyString(), anyBoolean())).thenReturn(DownloadAccess.GRANTED);
        when(access.canDownload(any(), anyString(), anyBoolean())).thenReturn(true);
        doCallRealMethod().when(access).openScopedDownload(any());
    }

    @AfterEach
    void restoreSettings() {
        restore("HOME_DIR", previousHome);
        restore("billregion", previousRegion);
    }

    private static void restore(String setting, Object value) {
        if (value == null) {
            CarlosProperties.getInstance().remove(setting);
        } else {
            CarlosProperties.getInstance().put(setting, value);
        }
    }

    private static FileReview review(String original, String imported, String status, byte[] content) throws Exception {
        String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        return new FileReview(original, imported, status, checksum, "billing-admin", true);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private void limitToOwnBills() {
        when(access.downloadAccess(user, NAME, false)).thenReturn(DownloadAccess.VERIFY_OWNERS);
    }

    private String read(String name) throws IOException {
        try (OpenFile file = downloads.open(user, name)) {
            String content = new String(file.content().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(file.size()).isEqualTo(bytes(content).length);
            return content;
        }
    }

    @ParameterizedTest
    @EnumSource(value = DownloadAccess.class, names = {"GRANTED", "VERIFY_OWNERS"})
    void shouldOpenTheFile_forWhoeverMaySeeItsBills(DownloadAccess permission) throws Exception {
        when(access.downloadAccess(user, NAME, false)).thenReturn(permission);
        Files.writeString(directory.resolve(NAME), "FAKE claims");

        assertThat(read(NAME)).isEqualTo("FAKE claims");
    }

    /** Older files can have a space in their name, which the server stores as an underscore. */
    @Test
    void shouldOpenTheStoredName_whenTheNameAskedForHasASpace() throws Exception {
        Files.writeString(directory.resolve("report_final.txt"), "FAKE list");

        try (OpenFile file = downloads.open(user, "report final.txt")) {
            assertThat(file.name()).isEqualTo("report_final.txt");
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "../HA123456.001", "..\\HA123456.001", "/tmp/HA123456.001", ".env"})
    void shouldRefuseTheName_whenItIsNoneOfAFile(String name) {
        assertThatThrownBy(() -> downloads.open(user, name)).isInstanceOf(FileValidationException.class);
        verifyNoInteractions(access, imports);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ON", "ON ", " on", "", "unsupported", "ＢＣ", "BÇ"})
    void shouldOpenNothing_whenTheUserMaySeeNoneOfTheBills(String region) throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", region);
        Files.writeString(directory.resolve(NAME), "FAKE claims");
        when(access.downloadAccess(user, NAME, false)).thenReturn(DownloadAccess.DENIED);

        assertThatThrownBy(() -> downloads.open(user, NAME)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
        verifyNoInteractions(imports);
    }

    /** The Ontario rules know nothing about Teleplan files, so they may not decide about them. */
    @ParameterizedTest
    @ValueSource(strings = {"BC", "Bc", "bC", " bc "})
    void shouldOpenNothing_whenTheClinicBillsThroughTeleplan(String region) throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", region);
        Files.writeString(directory.resolve("teleplan.001"), "FAKE Teleplan file");

        assertThatThrownBy(() -> downloads.open(user, "teleplan.001")).isExactlyInstanceOf(SecurityException.class);
        verifyNoInteractions(access, imports);
    }

    @ParameterizedTest
    @EnumSource(value = DownloadAccess.class, names = {"GRANTED", "VERIFY_OWNERS"})
    void shouldReportAMissingFile_forWhoeverMaySeeItsBills(DownloadAccess permission) {
        when(access.downloadAccess(user, NAME, false)).thenReturn(permission);

        assertThatThrownBy(() -> downloads.open(user, NAME)).isInstanceOf(FileNotFoundException.class)
                .hasMessageNotContaining(directory.toString());
    }

    @ParameterizedTest
    @CsvSource({"gone", "a file", "no setting"})
    void shouldWarnTheOperator_whenTheDirectoryCannotBeRead(String state) throws Exception {
        Path configured = directory.resolve("FAKE-private-mount");
        if (state.equals("a file")) {
            Files.createFile(configured);
        }
        CarlosProperties.getInstance().setProperty("HOME_DIR", state.equals("no setting") ? "" : configured.toString());

        try (var warnings = mockStatic(DownloadStorageWarnings.class)) {
            assertThatThrownBy(() -> downloads.open(user, NAME)).isInstanceOf(FileNotFoundException.class)
                    .hasMessageNotContaining("FAKE-private-mount");
            warnings.verify(() -> DownloadStorageWarnings.reportIfUnavailable(any()));
        }
    }

    @Test
    void shouldReportAMissingFile_whenTheDirectoryIsNoPath() {
        CarlosProperties.getInstance().setProperty("HOME_DIR", directory + "\u0000unavailable");

        assertThatThrownBy(() -> downloads.open(user, NAME)).isInstanceOf(FileNotFoundException.class);
    }

    /** After the import of an older system two files can have had one name, and nobody knows whose bills these are. */
    @ParameterizedTest
    @EnumSource(value = DownloadAccess.class, names = {"GRANTED", "VERIFY_OWNERS"})
    void shouldRefuseAnImportedFile_whenNobodyHasConfirmedIt(DownloadAccess permission) throws Exception {
        when(access.downloadAccess(user, NAME, false)).thenReturn(permission);
        Files.writeString(directory.resolve(NAME), "FAKE claims");
        when(imports.findFileReviews(NAME)).thenReturn(List.of(review("older.001", NAME, "ambiguous", bytes("FAKE claims"))));

        assertThatThrownBy(() -> downloads.open(user, NAME)).isInstanceOfSatisfying(BillingFileWriteException.class,
                refused -> assertThat(refused.reason()).isEqualTo(BillingFileWriteException.Reason.IMPORTED_FILE_UNRESOLVED));
    }

    /** What was confirmed is the content, so a file that is exchanged after opening may not be sent in its place. */
    @ParameterizedTest
    @EnumSource(value = DownloadAccess.class, names = {"GRANTED", "VERIFY_OWNERS"})
    void shouldSendTheConfirmedContent_whenTheFileIsReplacedAfterOpening(DownloadAccess permission) throws Exception {
        when(access.downloadAccess(user, NAME, false)).thenReturn(permission);
        Path stored = Files.writeString(directory.resolve(NAME), "confirmed claims");
        when(imports.findFileReviews(NAME))
                .thenReturn(List.of(review("older.001", NAME, "reconciled", bytes("confirmed claims"))));

        try (OpenFile file = downloads.open(user, NAME)) {
            Files.move(Files.writeString(directory.resolve("replacement"), "other claims"), stored,
                    StandardCopyOption.REPLACE_EXISTING);
            assertThat(file.content().readAllBytes()).isEqualTo(bytes("confirmed claims"));
            assertThat(file.size()).isEqualTo(bytes("confirmed claims").length);
        }
        assertThatThrownBy(() -> downloads.open(user, NAME)).isInstanceOf(BillingFileWriteException.class);
    }

    @Test
    void shouldOpenNothing_whenTheFileHasBillsOfOtherProviders() throws Exception {
        limitToOwnBills();
        when(access.canDownload(user, NAME, false)).thenReturn(false);
        Files.writeString(directory.resolve(NAME), "FAKE claims");

        assertThatThrownBy(() -> downloads.open(user, NAME)).isExactlyInstanceOf(SecurityException.class);
        verifyNoInteractions(imports);
    }

    @Test
    void shouldNotFollowALink_whenTheUserIsLimitedToOwnBills() throws Exception {
        limitToOwnBills();
        Files.createSymbolicLink(directory.resolve(NAME), Files.writeString(directory.resolve("other.001"), "other claims"));

        assertThatThrownBy(() -> downloads.open(user, NAME)).isInstanceOf(FileNotFoundException.class);
    }

    /** Both names count: the bills can be recorded under the one that was changed for the file system. */
    @ParameterizedTest
    @CsvSource({"own, true", "of others, false"})
    void shouldAskAboutBothNames_whenTheStoredNameDiffers(String bills, boolean isAllowed) throws Exception {
        Files.writeString(directory.resolve("old_drawing.html"), "FAKE list");
        when(access.downloadAccess(user, "old_drawing.html", false)).thenReturn(DownloadAccess.VERIFY_OWNERS);
        when(access.canDownload(user, "old drawing.html", false)).thenReturn(isAllowed);

        if (isAllowed) {
            assertThat(read("old drawing.html")).isEqualTo("FAKE list");
        } else {
            assertThatThrownBy(() -> downloads.open(user, "old drawing.html")).as(bills)
                    .isExactlyInstanceOf(SecurityException.class);
        }
        verify(access).canDownload(user, "old_drawing.html", false);
        verify(access).canDownload(user, "old drawing.html", false);
    }

    @ParameterizedTest
    @EnumSource(value = DownloadAccess.class, names = {"GRANTED", "VERIFY_OWNERS"})
    void shouldRefuseAnImportedFile_whenOnlyTheOtherNameIsUnconfirmed(DownloadAccess permission) throws Exception {
        when(access.downloadAccess(user, "old_drawing.html", false)).thenReturn(permission);
        when(imports.findFileReviews("old drawing.html"))
                .thenReturn(List.of(review("old drawing.html", "o19-html-1.html", "ambiguous", bytes("FAKE list"))));
        AtomicInteger closed = new AtomicInteger();
        OpenFile file = new OpenFile("old_drawing.html", new ByteArrayInputStream(new byte[0]), 0, closed::incrementAndGet);

        try (var stored = mockStatic(StoredFileDownload.class)) {
            stored.when(() -> StoredFileDownload.open(any(), any(), any())).thenReturn(file);
            assertThatThrownBy(() -> downloads.open(user, "old drawing.html")).isInstanceOf(BillingFileWriteException.class);
        }

        assertThat(closed.get()).as("a file that was opened already is closed")
                .isEqualTo(permission == DownloadAccess.VERIFY_OWNERS ? 1 : 0);
    }

    /** The guard keeps claim files as they are until the file is open, and not for as long as a slow download takes. */
    @Test
    void shouldLeaveTheGuard_whenTheFileIsOpen() throws Exception {
        limitToOwnBills();
        Path guard = Files.createFile(directory.resolve(".carlos-ohip-disk.lock"));
        Path stored = Files.writeString(directory.resolve(NAME), "own claims");

        try (OpenFile file = downloads.open(user, NAME);
             FileChannel writer = FileChannel.open(guard, StandardOpenOption.WRITE)) {
            try (var lock = writer.tryLock()) {
                assertThat(lock).isNotNull();
                Files.move(Files.writeString(directory.resolve("replacement"), "later claims"), stored,
                        StandardCopyOption.REPLACE_EXISTING);
            }
            assertThat(file.content().readAllBytes()).isEqualTo(bytes("own claims"));
        }
    }

    @Test
    void shouldAskToTryAgain_whileClaimFilesAreWritten() throws Exception {
        limitToOwnBills();
        Path guard = Files.createFile(directory.resolve(".carlos-ohip-disk.lock"));
        Files.writeString(directory.resolve(NAME), "own claims");

        try (FileChannel writer = FileChannel.open(guard, StandardOpenOption.WRITE); var lock = writer.lock()) {
            assertThat(lock.isValid()).isTrue();
            assertThatThrownBy(() -> downloads.open(user, NAME)).isInstanceOfSatisfying(BillingFileWriteException.class,
                    refused -> assertThat(refused.reason()).isEqualTo(BillingFileWriteException.Reason.BUSY));
        }
        verify(access, never()).canDownload(any(), eq(NAME), anyBoolean());
    }
}
