/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.xml.transform.TransformerException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * A committed form version's XML copy is named for its own edit time and never replaces another
 * version's copy, and a new version's edit time never repeats the patient's latest one (#5693).
 *
 * @since 2026-11-26
 */
@Tag("unit")
@Tag("form")
@DisplayName("Form XML archive names")
class FormXmlArchiveUnitTest {
    private static final long NOW = 1_795_683_061_123L;
    private static final long SECOND = NOW - 123L;

    @TempDir Path archive;
    private String previousPath;
    private String previousEnabled;

    @BeforeEach
    void useTemporaryArchive() {
        Properties configuration = CarlosProperties.getInstance();
        previousPath = configuration.getProperty("form_record_path");
        previousEnabled = configuration.getProperty("save_as_xml");
        configuration.setProperty("form_record_path", archive.toString());
        configuration.setProperty("save_as_xml", "true");
    }

    @AfterEach
    void restoreArchivePath() {
        restore("form_record_path", previousPath);
        restore("save_as_xml", previousEnabled);
    }

    private static void restore(String key, String value) {
        if (value == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, value);
        }
    }

    @Test
    void shouldWriteCompleteArchive_withLegacyControlReferences() throws Exception {
        Document doc = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().newDocument();
        Element column = doc.createElement("Column");
        doc.appendChild(column);
        Path file = Files.createFile(archive.resolve("form.xml"));
        for (int code = 0; code <= 0xffff; code++) {
            if ((code >= 32 && code < 127) || (code > 159 && code != 0x2028 && code < 0xfffe)) {
                continue;
            }
            String value = "é😀" + (char) code + "end";
            column.setAttribute("name", value);
            column.setTextContent(value);
            String ref = switch (code) {
                case 0 -> "";
                case 9 -> "&#x9;";
                case 10 -> "&#xA;";
                case 13 -> "&#xD;";
                case 0xfffe, 0xffff -> String.valueOf((char) code);
                default -> "&#x" + Integer.toHexString(code) + ";";
            };
            String text = code == 9 || code == 10 ? value : "é😀" + ref + "end";
            String expected = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Column name=\"é😀"
                    + ref + "end\">" + text + "</Column>";
            assertThat(io.github.carlos_emr.carlos.util.UtilXML.toXML(doc)).isEqualTo(expected);
            JDBCUtil.saveAsXML(doc, file.toString());
            assertThat(Files.readAllBytes(file)).isEqualTo(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    @Test
    void shouldWriteCompleteArchive_whenSupplementaryTextContainsStrayLowSurrogate() throws Exception {
        Document doc = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().newDocument();
        Element column = doc.createElement("Column");
        doc.appendChild(column);
        column.setTextContent("😀\udc00a");
        Path file = Files.createFile(archive.resolve("form.xml"));

        JDBCUtil.saveAsXML(doc, file.toString());

        String expected = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Column>😀"
                + Character.toString(0x102461) + "</Column>";
        assertThat(Files.readAllBytes(file)).isEqualTo(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void shouldWriteCompleteArchive_whenEscapedTextFollowsMalformedPair() throws Exception {
        Document doc = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().newDocument();
        doc.appendChild(doc.createElement("Column")).setTextContent("\ud800&&");
        Path file = Files.createFile(archive.resolve("form.xml"));

        JDBCUtil.saveAsXML(doc, file.toString());

        String expected = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Column>\u2426&amp;</Column>";
        assertThat(Files.readAllBytes(file)).isEqualTo(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void shouldLeaveNoArchive_onUnpairedOrInvalidSurrogate() throws Exception {
        for (String value : List.of("a\ud800b", "a\udc00b")) {
            Document doc = document(22);
            doc.getElementsByTagName("ID").item(0).setTextContent(value);
            Path file = archive.resolve("form.xml");
            assertThatThrownBy(() -> JDBCUtil.saveAsXML(doc, file.toString())).isInstanceOf(TransformerException.class);
            assertThat(file).doesNotExist();
            // The staging caller owns the empty placeholder it creates before serialization.
            assertThatThrownBy(() -> FormXmlArchive.write("formSF36", 42, new Date(NOW), doc))
                    .isInstanceOf(TransformerException.class);
            try (var entries = Files.list(archive)) {
                assertThat(entries.toList()).isEmpty();
            }
        }
        Document invalidAttr = document(22);
        invalidAttr.getDocumentElement().setAttribute("bad", "\udbff\uffff");
        Path file = archive.resolve("form-attr.xml");
        assertThatThrownBy(() -> JDBCUtil.saveAsXML(invalidAttr, file.toString())).isInstanceOf(TransformerException.class);
        assertThat(file).doesNotExist();
    }

    @Test
    void shouldLeaveExistingTargetsUntouched_whenSerializationOrOpenFails() throws Exception {
        Path previous = Files.writeString(archive.resolve("form.xml"), "<previous/>");
        Document doc = document(22);
        doc.getElementsByTagName("ID").item(0).setTextContent("invalid\ud800");
        assertThatThrownBy(() -> JDBCUtil.saveAsXML(doc, previous.toString())).isInstanceOf(TransformerException.class);
        assertThat(Files.readString(previous)).isEqualTo("<previous/>");

        Path directory = Files.createDirectory(archive.resolve("folder.xml"));
        assertThatThrownBy(() -> JDBCUtil.saveAsXML(document(23), directory.toString())).isInstanceOf(IOException.class);
        assertThat(directory).isDirectory();
    }

    @Test
    void shouldCleanOnlyPartialWrites_andRetainTheOriginalError() throws Exception {
        Document doc = document(23);
        for (boolean cleanupFails : new boolean[]{false, true}) {
            Path file = archive.resolve("partial.xml");
            IOException writeError = new IOException("write failed");
            IOException cleanupError = new IOException("cleanup failed");
            try (var fs = org.mockito.Mockito.mockStatic(Files.class, call -> {
                if ("newOutputStream".equals(call.getMethod().getName()) && file.equals(call.getArgument(0))) {
                    return new FilterOutputStream((OutputStream) call.callRealMethod()) {
                        @Override
                        public void write(byte[] bytes, int offset, int length) throws IOException {
                            out.write(bytes, offset, 1);
                            throw writeError;
                        }
                    };
                }
                if (cleanupFails && "deleteIfExists".equals(call.getMethod().getName()) && file.equals(call.getArgument(0))) {
                    throw cleanupError;
                }
                return call.callRealMethod();
            })) {
                assertThatThrownBy(() -> JDBCUtil.saveAsXML(doc, file.toString())).isSameAs(writeError);
            }
            if (cleanupFails) {
                assertThat(writeError.getSuppressed()).containsExactly(cleanupError);
                assertThat(Files.readString(file)).isEqualTo("<");
            } else {
                assertThat(file).doesNotExist();
            }
        }
    }

    @Test
    void shouldUseTheCurrentWholeSecond_whenNoVersionIsAtOrAfterIt() {
        assertThat(nextEditTime()).isEqualTo(new Date(SECOND));
        assertThat(nextEditTime(new Date(SECOND - 1))).isEqualTo(new Date(SECOND));
        assertThat(FormXmlArchive.currentSecond().getTime() % 1000L).isZero();
    }

    @Test
    void shouldFollowTheLatestVersion_whenItHasTheCurrentSecondOrALaterOne() {
        // Two saves in one second, or in one transaction.
        assertThat(nextEditTime(new Date(SECOND + 999))).isEqualTo(new Date(SECOND + 1000));
        // A version a few seconds ahead (several saves in one second, or the clock stepped back).
        assertThat(nextEditTime(new Date(SECOND + 30_000))).isEqualTo(new Date(SECOND + 31_000));
        assertThat(nextEditTime(new Date(SECOND + FormXmlArchive.MAX_AHEAD_MILLIS)))
                .isEqualTo(new Date(SECOND + FormXmlArchive.MAX_AHEAD_MILLIS + 1000));
    }

    @Test
    void shouldIgnoreALatestVersion_moreThanAMinuteAheadOfTheClock() {
        Date outlier = new Date(SECOND + FormXmlArchive.MAX_AHEAD_MILLIS + 1000);
        assertThat(nextEditTime(outlier)).isEqualTo(new Date(SECOND));
        assertThat(nextEditTime(outlier, new Date(SECOND))).isEqualTo(new Date(SECOND + 1000));
        assertThat(nextEditTime(outlier, new Date(SECOND + FormXmlArchive.MAX_AHEAD_MILLIS)))
                .isEqualTo(new Date(outlier.getTime() + 1000));
    }

    @Test
    void shouldLeaveTheArchiveNameAvailable_whenTheReadReturnsNoRowOrMultipleRows() throws Exception {
        var snapshot = document(7);
        var root = snapshot.getDocumentElement();
        var row = root.removeChild(root.getFirstChild());
        var edited = new Date(NOW);
        assertThatThrownBy(() -> FormXmlArchive.write("formSF36", 42, edited, snapshot))
                .isInstanceOf(IOException.class).hasMessageContaining("exactly one row");
        root.appendChild(row);
        root.appendChild(row.cloneNode(true));
        assertThatThrownBy(() -> FormXmlArchive.write("formSF36", 42, edited, snapshot))
                .isInstanceOf(IOException.class).hasMessageContaining("exactly one row");
        try (var files = Files.list(archive)) {
            assertThat(files).isEmpty();
        }
        assertThat(FormXmlArchive.write("formSF36", 42, edited, document(7))).exists();
    }

    @Test
    void shouldNameTheCopyForTheVersionsEditTime_withTheImportContract() throws Exception {
        Path written = FormXmlArchive.write("formSF36", 42, new Date(NOW), document(7));

        assertThat(written).hasParentRaw(archive);
        assertThat(written.getFileName()).hasToString("formSF36_42_" + stamp(SECOND) + ".xml");
        assertThat(Files.readString(written)).contains("<Results>", "<Row>", "<ID>7</ID>");
    }

    @Test
    void shouldNeverReplaceAnotherVersionsCopy_whenItsNameIsTaken() throws Exception {
        Path taken = Files.writeString(archive.resolve("formSF36_42_" + stamp(SECOND) + ".xml"), "the other version");

        assertThatThrownBy(() -> FormXmlArchive.write("formSF36", 42, new Date(NOW), document(8)))
                .isInstanceOf(FileAlreadyExistsException.class);
        assertThat(Files.readString(taken)).isEqualTo("the other version");
    }

    @Test
    void shouldChooseAnUnusedEditTime_whenAnOlderArchiveExistsWithoutItsRow() throws Exception {
        FormXmlArchive.write("formSF36", 42, new Date(SECOND), document(7));

        Date edited = nextEditTime();
        assertThat(edited).isEqualTo(new Date(SECOND + 1000));
        Path written = FormXmlArchive.write("formSF36", 42, edited, document(8));
        assertThat(written.getFileName()).hasToString("formSF36_42_" + stamp(edited.getTime()) + ".xml");
        assertThat(Files.readString(written)).contains("<ID>8</ID>");
    }

    @Test
    void shouldChooseAnUnusedEditTime_whenArchivesFillMoreThanAMinute() throws Exception {
        for (long second = SECOND; second <= SECOND + 61_000L; second += 1000L) {
            Files.createFile(archive.resolve("formSF36_42_" + stamp(second) + ".xml"));
        }

        Date edited = nextEditTime();
        assertThat(edited).isEqualTo(new Date(SECOND + 62_000L));
        assertThat(FormXmlArchive.write("formSF36", 42, edited, document(9))).exists();
    }

    @Test
    void shouldHideFinalArchiveUntilSerializationCompletes_whenWriterIsPaused() throws Exception {
        Path expected = archive.resolve("formSF36_42_" + stamp(SECOND) + ".xml");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Document doc = document(11);

        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<Path> write = executor.submit(() -> FormXmlArchive.write("formSF36", 42, new Date(NOW), doc,
                    (document, target) -> {
                        entered.countDown();
                        try {
                            assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IOException("interrupted", interrupted);
                        }
                        JDBCUtil.saveAsXML(document, target.toString());
                    }));

            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(expected).doesNotExist();
            release.countDown();

            Path published = write.get(5, TimeUnit.SECONDS);
            assertThat(published).isEqualTo(expected);
            assertThat(Files.readString(published)).contains("<Results>", "<Row>", "<ID>11</ID>");
        }
        try (var entries = Files.list(archive)) {
            assertThat(entries.toList()).containsExactly(expected);
        }
    }

    @Test
    void shouldRefuseOverwriteAndCleanStagedFile_whenFinalArchiveAppearsDuringSerialization() throws Exception {
        Path expected = archive.resolve("formSF36_42_" + stamp(SECOND) + ".xml");
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Document doc = document(12);

        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<Path> write = executor.submit(() -> FormXmlArchive.write("formSF36", 42, new Date(NOW), doc,
                    (document, target) -> {
                        JDBCUtil.saveAsXML(document, target.toString());
                        entered.countDown();
                        try {
                            assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IOException("interrupted", interrupted);
                        }
                    }));

            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(expected).doesNotExist();
            Files.writeString(expected, "concurrent winner");
            release.countDown();

            assertThatThrownBy(() -> write.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .hasCauseInstanceOf(FileAlreadyExistsException.class);
        }
        assertThat(Files.readString(expected)).isEqualTo("concurrent winner");
        try (var entries = Files.list(archive)) {
            assertThat(entries.toList()).containsExactly(expected);
        }
    }

    @Test
    void shouldLeaveNoFinalOrTempFile_whenSerializationFails() throws Exception {
        Path expected = archive.resolve("formSF36_42_" + stamp(SECOND) + ".xml");

        assertThatThrownBy(() -> FormXmlArchive.write("formSF36", 42, new Date(NOW), document(13),
                (document, target) -> {
                    Files.writeString(target, "<partial");
                    throw new TransformerException("simulated serialization failure");
                }))
                .isInstanceOf(TransformerException.class);

        assertThat(expected).doesNotExist();
        try (var entries = Files.list(archive)) {
            assertThat(entries.toList()).isEmpty();
        }
    }

    @Test
    void shouldIgnoreUnusableArchivePath_whenChoosingNextEditTime() {
        assertThat(FormXmlArchive.nextEditTime(".hidden", 42, new Date(SECOND), List.of()))
                .isEqualTo(new Date(SECOND));
        CarlosProperties.getInstance().setProperty("save_as_xml", "false");
        assertThat(FormXmlArchive.nextEditTime("formSF36", 42, new Date(SECOND), List.of()))
                .isEqualTo(new Date(SECOND));
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.LINUX)
    void shouldPublishArchiveViaAtomicNoReplaceMove_whenHardLinksAreUnsupported() throws Exception {
        Path expected = archive.resolve("formSF36_42_" + stamp(SECOND) + ".xml");
        try (var fs = withoutHardLinks()) {
            Path written = FormXmlArchive.write("formSF36", 42, new Date(NOW), document(21));
            assertThat(written).isEqualTo(expected);
        }
        assertThat(Files.readString(expected)).contains("<Results>", "<Row>", "<ID>21</ID>");
        try (var entries = Files.list(archive)) {
            assertThat(entries.toList()).containsExactly(expected);
        }
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.LINUX)
    void shouldPreserveExistingArchiveAndCleanStagedFile_whenTargetAppearsBeforeNoReplaceMove() throws Exception {
        Path expected = archive.resolve("formSF36_42_" + stamp(SECOND) + ".xml");
        try (var fs = withoutHardLinks()) {
            assertThatThrownBy(() -> FormXmlArchive.write("formSF36", 42, new Date(NOW), document(22),
                    (doc, target) -> {
                        JDBCUtil.saveAsXML(doc, target.toString());
                        Files.writeString(expected, "existing archive");
                    }))
                    .isInstanceOf(FileAlreadyExistsException.class)
                    .hasSuppressedException(new UnsupportedOperationException("hard links unavailable"));
        }
        assertThat(Files.readString(expected)).isEqualTo("existing archive");
        try (var entries = Files.list(archive)) {
            assertThat(entries.toList()).containsExactly(expected);
        }
    }

    @Test
    void shouldSurfaceStorageRequirementAndLeaveNoArchive_whenNeitherHardLinkNorNoReplaceMoveExists() throws Exception {
        try (var fs = withoutHardLinks();
             var kernel = org.mockito.Mockito.mockStatic(FormNoReplaceMove.class, call -> {
                 if ("move".equals(call.getMethod().getName())) {
                     throw FormNoReplaceMove.unsupported(call.getArgument(0), call.getArgument(1));
                 }
                 return call.callRealMethod();
             });
             var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(
                     FormXmlArchive.class.getName())) {
            assertThatThrownBy(() -> FormXmlArchive.write("formSF36", 42, new Date(NOW), document(23)))
                    .isInstanceOf(java.nio.file.AtomicMoveNotSupportedException.class)
                    .hasMessageContaining("RENAME_NOREPLACE")
                    .hasMessageContaining("save_as_xml");
            assertThat(logs.messages()).anySatisfy(msg ->
                    assertThat(msg).contains(FormXmlArchive.STORAGE_REQUIREMENT_MESSAGE));
        }
        try (var entries = Files.list(archive)) {
            assertThat(entries.toList()).isEmpty();
        }
    }

    @Test
    void shouldVerifyStorageAtStartupWhenEnabled_andSurfaceUnsupportedOrUnwritablePaths() throws Exception {
        var validator = new FormXmlArchiveStartupValidator();

        // Disabled: no probe or warning.
        CarlosProperties.getInstance().setProperty("save_as_xml", "false");
        validator.verifyArchiveStorageAtStartup();

        // Enabled on supported storage (hard links and/or Linux RENAME_NOREPLACE): probe leaves directory clean.
        CarlosProperties.getInstance().setProperty("save_as_xml", "true");
        validator.verifyArchiveStorageAtStartup();
        try (var fs = withoutHardLinks()) {
            validator.verifyArchiveStorageAtStartup();
        }
        try (var entries = Files.list(archive)) {
            assertThat(entries.toList()).isEmpty();
        }

        // Enabled on storage supporting neither primitive: logs storage requirement without throwing.
        try (var fs = withoutHardLinks();
             var kernel = org.mockito.Mockito.mockStatic(FormNoReplaceMove.class, call -> {
                 if ("move".equals(call.getMethod().getName())) {
                     throw FormNoReplaceMove.unsupported(call.getArgument(0), call.getArgument(1));
                 }
                 return call.callRealMethod();
             });
             var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(
                     FormXmlArchive.class.getName())) {
            validator.verifyArchiveStorageAtStartup();
            assertThat(logs.messages()).anySatisfy(msg ->
                    assertThat(msg).contains(FormXmlArchive.STORAGE_REQUIREMENT_MESSAGE));
        }
        try (var entries = Files.list(archive)) {
            assertThat(entries.toList()).isEmpty();
        }

        // Enabled with unusable form_record_path (regular file instead of directory): logs failure without throwing.
        Path notDirectory = Files.writeString(archive.resolve("not_a_dir"), "x");
        CarlosProperties.getInstance().setProperty("form_record_path", notDirectory.toString());
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(
                FormXmlArchive.class.getName())) {
            validator.verifyArchiveStorageAtStartup();
            assertThat(logs.messages()).anySatisfy(msg ->
                    assertThat(msg).contains("form_record_path could not be verified"));
        }
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.LINUX)
    void shouldReportMissingSourceFromNoReplaceMove_whenStagedFileDoesNotExist() {
        Path missing = archive.resolve("missing.tmp");
        Path target = archive.resolve("target.xml");
        assertThatThrownBy(() -> FormNoReplaceMove.move(missing, target))
                .isInstanceOf(java.nio.file.NoSuchFileException.class);
    }

    private static org.mockito.MockedStatic<Files> withoutHardLinks() {
        return org.mockito.Mockito.mockStatic(Files.class, call -> {
            if ("createLink".equals(call.getMethod().getName())) {
                throw new UnsupportedOperationException("hard links unavailable");
            }
            return call.callRealMethod();
        });
    }

    private static Date nextEditTime(Date... existing) {
        return FormXmlArchive.nextEditTime("formSF36", 42, new Date(SECOND), List.of(existing));
    }

    private static String stamp(long millis) {
        return UtilDateUtilities.DateToString(new Date(millis), "yyyyMMddHHmmss");
    }

    private static Document document(int id) throws Exception {
        Document document = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().newDocument();
        Element results = document.createElement("Results");
        Element row = document.createElement("Row");
        Element column = document.createElement("ID");
        column.setTextContent(Integer.toString(id));
        row.appendChild(column);
        results.appendChild(row);
        document.appendChild(results);
        return document;
    }
}
