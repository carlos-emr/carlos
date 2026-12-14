/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/**
 * Unit tests for {@link TeleplanCodesManager#parse(File)}, which reads the fee schedule file the
 * British Columbia Medical Services Plan (MSP) sends: a fixed-width text file in which columns
 * 1-5 hold the fee item code, columns 6-12 the fee as seven digits of cents, and columns 27-76 the
 * description.
 *
 * <p>The fee is money, so the cents-to-dollars conversion, each way a line can be too short or
 * not a number, and the exact point where one bad line stops the whole parse are pinned here as
 * the code does them today. Some of those behaviours (a signed fee is accepted; one bad or blank
 * line throws away every good line read before it; an unset DOCUMENT_DIR ends in a
 * NullPointerException) are pinned as they are, for a maintainer to judge, not as a wish.</p>
 */
class TeleplanCodesManagerUnitTest extends CarlosUnitTestBase {

    private static final String DOCUMENT_DIR = "DOCUMENT_DIR";

    @TempDir
    Path tempDir;

    private final TeleplanCodesManager manager = new TeleplanCodesManager();
    private String previousDocumentDir;
    private Path documentDir;
    private Path outsideTempBase;

    @BeforeEach
    void pointDocumentDirAtAFreshDirectory() throws IOException {
        previousDocumentDir = CarlosProperties.getInstance().getProperty(DOCUMENT_DIR);
        documentDir = Files.createDirectory(tempDir.resolve("documents"));
        CarlosProperties.getInstance().setProperty(DOCUMENT_DIR, documentDir.toAbsolutePath().toString());
    }

    @AfterEach
    void restoreDocumentDir() throws IOException {
        if (previousDocumentDir != null) {
            CarlosProperties.getInstance().setProperty(DOCUMENT_DIR, previousDocumentDir);
        } else {
            CarlosProperties.getInstance().remove(DOCUMENT_DIR);
        }
        if (outsideTempBase != null && Files.exists(outsideTempBase)) {
            try (Stream<Path> paths = Files.walk(outsideTempBase)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    /**
     * A fresh directory under the build directory, outside every directory the temporary-directory
     * rule of PathValidationUtils admits (java.io.tmpdir and Tomcat's work directories). A file is
     * read from DOCUMENT_DIR only through the document-directory rule there, never through the
     * temporary-directory fallback that admits every {@code @TempDir}. Skipped, not passed, when
     * the checkout itself lies under java.io.tmpdir, where no such directory can be made.
     */
    private Path freshDirectoryOutsideTheTempDirectories() throws IOException {
        Path parent = Files.createDirectories(Path.of("target", "teleplan-codes-manager-test").toAbsolutePath());
        outsideTempBase = Files.createTempDirectory(parent, "run-");
        Path temp = Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
        assumeFalse(outsideTempBase.toRealPath().startsWith(temp),
                "the checkout is under java.io.tmpdir, so no directory outside the temp rule exists");
        return outsideTempBase;
    }

    /** One data line of exactly 76 columns: code, seven fee characters, 14 filler, 50 of description. */
    private static String entry(String code, String fee, String description) {
        assertThat(code).hasSizeLessThanOrEqualTo(5);
        assertThat(fee).hasSize(7);
        assertThat(description).hasSizeLessThanOrEqualTo(50);
        return String.format("%-5s%s%14s%-50s", code, fee, "", description);
    }

    private File write(Path directory, String content) throws IOException {
        return Files.writeString(directory.resolve("fees.txt"), content, StandardCharsets.US_ASCII).toFile();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parsed(String content) throws Exception {
        return (List<Map<String, Object>>) manager.parse(write(documentDir, content));
    }

    // ---------------------------------------------------------------- the fee, in cents

    @DisplayName("should read seven digits of cents as dollars with two decimals")
    @ParameterizedTest(name = "{0} cents is {1}")
    @CsvSource({
            "0000000, 0.00",
            "0000001, 0.01",
            "0000099, 0.99",
            "0000100, 1.00",
            "0001234, 12.34",
            "0100000, 1000.00",
            "9999999, 99999.99"
    })
    void shouldReadSevenDigitsOfCentsAsDollars_whenTheFeeIsWritten(String fee, String dollars) throws Exception {
        List<Map<String, Object>> rows = parsed(entry("A0001", fee, "FEE") + "\n");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("fee")).isEqualTo(new BigDecimal(dollars));
        assertThat(((BigDecimal) rows.get(0).get("fee")).scale()).isEqualTo(2);
    }

    @DisplayName("should ignore the spaces around a fee that does not fill its seven columns")
    @Test
    void shouldIgnoreSpacesAroundTheFee_whenItDoesNotFillItsColumns() throws Exception {
        List<Map<String, Object>> rows = parsed(
                entry("A0001", "  12345", "LEADING") + "\n"
                        + entry("A0002", "12345  ", "TRAILING") + "\n"
                        + entry("A0003", " 12345 ", "BOTH") + "\n");

        assertThat(rows).extracting(row -> row.get("fee"))
                .containsExactly(new BigDecimal("123.45"), new BigDecimal("123.45"), new BigDecimal("123.45"));
    }

    @DisplayName("should stop the whole parse with a NumberFormatException when the fee is not a whole number")
    @ParameterizedTest(name = "fee text [{0}]")
    @ValueSource(strings = {"12A4567", "123.456", "1,23456", "       ", "0001 23"})
    void shouldStopTheParse_whenTheFeeIsNotAWholeNumber(String badFee) throws Exception {
        File file = write(documentDir, entry("A0001", "0000100", "GOOD") + "\n"
                + entry("A0002", badFee, "BAD") + "\n");

        assertThatThrownBy(() -> manager.parse(file)).isInstanceOf(NumberFormatException.class);
    }

    @DisplayName("should accept a signed fee as it stands, a minus giving a negative amount")
    @Test
    void shouldAcceptASignedFee_whenTheFeeStartsWithAPlusOrMinus() throws Exception {
        List<Map<String, Object>> rows = parsed(
                entry("A0001", "-000100", "NEGATIVE") + "\n"
                        + entry("A0002", "+000100", "POSITIVE") + "\n");

        assertThat(rows).extracting(row -> row.get("fee"))
                .containsExactly(new BigDecimal("-1.00"), new BigDecimal("1.00"));
    }

    @DisplayName("should take only columns 6 to 12 as the fee and ignore the filler up to column 26")
    @Test
    void shouldIgnoreTheFiller_whenItHoldsDigitsOrLetters() throws Exception {
        String line = "A0001" + "0000250" + "98765432109876" + String.format("%-50s", "FILLER IGNORED");
        assertThat(line).hasSize(76);

        List<Map<String, Object>> rows = parsed(line + "\n");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("fee")).isEqualTo(new BigDecimal("2.50"));
        assertThat(rows.get(0).get("desc")).isEqualTo(String.format("%-50s", "FILLER IGNORED"));
    }

    // ---------------------------------------------------------------- the code and the description

    @DisplayName("should keep the five code columns as they are, spaces included")
    @Test
    void shouldKeepTheCodeUntrimmed_whenItHasSpaces() throws Exception {
        List<Map<String, Object>> rows = parsed(
                entry("A", "0000100", "SHORT CODE") + "\n"
                        + entry("  7  ", "0000100", "PADDED CODE") + "\n");

        assertThat(rows).extracting(row -> row.get("code")).containsExactly("A    ", "  7  ");
    }

    @DisplayName("should keep the 50 description columns as they are, trailing spaces included")
    @Test
    void shouldKeepTheDescriptionUntrimmed_whenItIsShorterThanItsColumns() throws Exception {
        List<Map<String, Object>> rows = parsed(entry("A0001", "0000100", "CODE ONE") + "\n");

        String description = (String) rows.get(0).get("desc");
        assertThat(description).hasSize(50);
        assertThat(description).isEqualTo("CODE ONE" + " ".repeat(42));
    }

    @DisplayName("should take the description from column 27 to column 76 and nothing either side")
    @Test
    void shouldTakeColumns27To76_whenTheLineIsLongerThanTheFormat() throws Exception {
        // Index 25 is column 26 (X, just before the description), 26 is column 27 (S, first of the
        // description), 75 is column 76 (E, last of it), 76 is column 77 (Z, just after it).
        StringBuilder line = new StringBuilder("A0001" + "0000100");
        while (line.length() < 25) {
            line.append(' ');
        }
        line.append('X').append('S');
        while (line.length() < 75) {
            line.append('.');
        }
        line.append('E').append("ZZZZ");
        assertThat(line.charAt(25)).isEqualTo('X');
        assertThat(line.charAt(26)).isEqualTo('S');
        assertThat(line.charAt(75)).isEqualTo('E');
        assertThat(line.charAt(76)).isEqualTo('Z');

        List<Map<String, Object>> rows = parsed(line + "\n");

        String description = (String) rows.get(0).get("desc");
        assertThat(description).hasSize(50);
        assertThat(description).startsWith("S.").endsWith(".E");
        assertThat(description).doesNotContain("X").doesNotContain("Z");
    }

    @DisplayName("should accept a line of exactly 76 columns as the shortest line that can be read")
    @Test
    void shouldAcceptTheShortestLine_whenItHasExactly76Columns() throws Exception {
        String line = entry("A0001", "0000100", "X".repeat(50));
        assertThat(line).hasSize(76);

        List<Map<String, Object>> rows = parsed(line + "\n");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("desc")).isEqualTo("X".repeat(50));
    }

    // ---------------------------------------------------------------- a line that is too short

    @DisplayName("should stop the whole parse with a StringIndexOutOfBoundsException when a line is too short")
    @ParameterizedTest(name = "line of {0} columns")
    @CsvSource({"0", "4", "11", "12", "25", "75"})
    void shouldStopTheParse_whenALineIsShorterThan76Columns(int columns) throws Exception {
        String shortLine = entry("A0002", "0000100", "SHORT").substring(0, columns);
        File file = write(documentDir, entry("A0001", "0000100", "GOOD") + "\n" + shortLine + "\n");

        assertThatThrownBy(() -> manager.parse(file)).isInstanceOf(StringIndexOutOfBoundsException.class);
    }

    @DisplayName("should stop at the first bad line, so a later bad line of another kind is never reached")
    @Test
    void shouldStopAtTheFirstBadLine_whenSeveralLinesAreBad() throws Exception {
        File file = write(documentDir, entry("A0001", "0000100", "GOOD") + "\n"
                + entry("A0002", "12A4567", "FIRST BAD, NOT A NUMBER") + "\n"
                + "\n"
                + entry("A0003", "0000100", "GOOD AGAIN") + "\n");

        assertThatThrownBy(() -> manager.parse(file)).isInstanceOf(NumberFormatException.class);
    }

    @DisplayName("should give nothing back when one bad line follows many good ones")
    @Test
    void shouldGiveNothingBack_whenOneBadLineFollowsGoodOnes() throws Exception {
        StringBuilder content = new StringBuilder();
        for (int i = 0; i < 25; i++) {
            content.append(entry(String.format("G%04d", i), "0000100", "GOOD")).append('\n');
        }
        content.append("no fee\n");
        File file = write(documentDir, content.toString());

        assertThatThrownBy(() -> manager.parse(file)).isInstanceOf(StringIndexOutOfBoundsException.class);
    }

    @DisplayName("should stop the parse when an empty line follows the last entry")
    @Test
    void shouldStopTheParse_whenAnEmptyLineFollowsTheLastEntry() throws Exception {
        File file = write(documentDir, entry("A0001", "0000100", "GOOD") + "\n\n");

        assertThatThrownBy(() -> manager.parse(file)).isInstanceOf(StringIndexOutOfBoundsException.class);
    }

    @DisplayName("should read the same entries whatever ends the last line")
    @Test
    void shouldReadTheSameEntries_whenTheFileEndsWithOneNewlineOrNone() throws Exception {
        String line = entry("A0001", "0000100", "GOOD");

        assertThat(parsed(line + "\n")).hasSize(1);
        assertThat(parsed(line)).hasSize(1);
        assertThat(parsed(line + "\r\n")).hasSize(1);
        assertThat(parsed(line + "\r\n").get(0).get("desc")).isEqualTo(String.format("%-50s", "GOOD"));
    }

    // ---------------------------------------------------------------- lines that are skipped

    @DisplayName("should skip a line that starts with REM or with a hash, however it is shaped")
    @Test
    void shouldSkipTheLine_whenItStartsWithREMOrAHash() throws Exception {
        List<Map<String, Object>> rows = parsed(
                "REM026 **  01 - 05 Fee Item Code  X(5)\n"
                        + entry("REM01", "0000100", "WELL SHAPED BUT A REMARK") + "\n"
                        + "# a comment\n"
                        + entry("#1234", "0000100", "WELL SHAPED BUT A COMMENT") + "\n"
                        + entry("A0001", "0000100", "KEPT") + "\n");

        assertThat(rows).extracting(row -> row.get("code")).containsExactly("A0001");
    }

    @DisplayName("should read a line as data when REM or a hash is not at the very start")
    @ParameterizedTest(name = "code [{0}]")
    @ValueSource(strings = {"Rem01", "rem01", " REM1", "A#123", " #123"})
    void shouldReadTheLine_whenREMOrAHashIsNotAtTheStart(String code) throws Exception {
        List<Map<String, Object>> rows = parsed(entry(code, "0000100", "DATA") + "\n");

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("code")).isEqualTo(String.format("%-5s", code));
    }

    @DisplayName("should give an empty list for an empty file or one holding only skipped lines")
    @Test
    void shouldGiveAnEmptyList_whenThereIsNoDataLine() throws Exception {
        assertThat(parsed("")).isEmpty();
        assertThat(parsed("REM header\n# note\nREM end\n")).isEmpty();
    }

    @DisplayName("should keep the order of the file and give each entry the keys code, fee and desc")
    @Test
    void shouldKeepTheFileOrder_whenThereAreSeveralEntries() throws Exception {
        List<Map<String, Object>> rows = parsed(
                entry("C0003", "0000300", "THIRD CODE FIRST") + "\n"
                        + entry("A0001", "0000100", "FIRST CODE SECOND") + "\n"
                        + entry("B0002", "0000200", "SECOND CODE THIRD") + "\n");

        assertThat(rows).extracting(row -> row.get("code")).containsExactly("C0003", "A0001", "B0002");
        assertThat(rows).extracting(row -> row.get("fee"))
                .containsExactly(new BigDecimal("3.00"), new BigDecimal("1.00"), new BigDecimal("2.00"));
        assertThat(rows.get(0).keySet()).containsExactlyInAnyOrder("code", "fee", "desc");
    }

    @DisplayName("should keep every entry when the same code, or the whole line, is written more than once")
    @Test
    void shouldKeepEveryEntry_whenACodeOrALineIsRepeated() throws Exception {
        List<Map<String, Object>> rows = parsed(
                entry("A0001", "0000100", "FIRST") + "\n"
                        + entry("A0001", "0000200", "SECOND") + "\n"
                        + entry("A0001", "0000200", "SECOND") + "\n");

        assertThat(rows).extracting(row -> row.get("fee"))
                .containsExactly(new BigDecimal("1.00"), new BigDecimal("2.00"), new BigDecimal("2.00"));
    }

    // ---------------------------------------------------------------- which file may be read

    @DisplayName("should read a file in the temporary directory that is outside DOCUMENT_DIR")
    @Test
    void shouldReadTheFile_whenItIsInTheTempDirectoryOutsideDocumentDir() throws Exception {
        File outsideDocuments = write(tempDir, entry("A0001", "0000100", "FROM THE API") + "\n");
        assertThat(outsideDocuments.toPath().startsWith(documentDir)).isFalse();

        List<?> rows = manager.parse(outsideDocuments);

        assertThat(rows).hasSize(1);
    }

    @DisplayName("should refuse a file outside DOCUMENT_DIR and the temporary directories")
    @Test
    void shouldRefuseTheFile_whenItIsOutsideDocumentDirAndTheTempDirectories() {
        assertThatThrownBy(() -> manager.parse(new File("/etc/passwd")))
                .isInstanceOf(SecurityException.class)
                .hasMessage("File access not allowed outside designated directory");
    }

    @DisplayName("should read a file in DOCUMENT_DIR when DOCUMENT_DIR is outside the temporary directories")
    @Test
    void shouldReadTheFile_whenItIsInDocumentDirOutsideTheTempDirectories() throws Exception {
        Path base = freshDirectoryOutsideTheTempDirectories();
        Path documents = Files.createDirectory(base.resolve("documents"));
        CarlosProperties.getInstance().setProperty(DOCUMENT_DIR, documents.toAbsolutePath().toString());

        List<?> rows = manager.parse(write(documents, entry("A0001", "0000100", "IN DOCUMENTS") + "\n"));

        assertThat(rows).hasSize(1);
    }

    @DisplayName("should refuse a sibling of DOCUMENT_DIR that is outside the temporary directories")
    @Test
    void shouldRefuseTheFile_whenItIsBesideDocumentDirOutsideTheTempDirectories() throws Exception {
        Path base = freshDirectoryOutsideTheTempDirectories();
        Path documents = Files.createDirectory(base.resolve("documents"));
        Path beside = Files.createDirectory(base.resolve("beside"));
        CarlosProperties.getInstance().setProperty(DOCUMENT_DIR, documents.toAbsolutePath().toString());
        File file = write(beside, entry("A0001", "0000100", "BESIDE") + "\n");

        assertThatThrownBy(() -> manager.parse(file))
                .isInstanceOf(SecurityException.class)
                .hasMessage("File access not allowed outside designated directory");
    }

    @DisplayName("should read an accented letter in the description of a UTF-8 file as one character")
    @Test
    void shouldKeepAnAccentedLetter_whenTheDescriptionHoldsOne() throws Exception {
        File file = Files.writeString(documentDir.resolve("fees-utf8.txt"),
                entry("A0001", "0000100", "Séance à domicile") + "\n", StandardCharsets.UTF_8).toFile();

        List<Map<String, Object>> rows = (List<Map<String, Object>>) manager.parse(file);

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("desc")).isEqualTo(String.format("%-50s", "Séance à domicile"));
    }

    @DisplayName("should read a line whose code starts with RE but is not a REM remark")
    @Test
    void shouldReadTheLine_whenTheCodeStartsWithREButNotREM() throws Exception {
        List<Map<String, Object>> rows = parsed(
                entry("REX01", "0000100", "STARTS WITH RE") + "\n"
                        + entry("RE001", "0000200", "ALSO STARTS WITH RE") + "\n");

        assertThat(rows).extracting(row -> row.get("code")).containsExactly("REX01", "RE001");
    }

    @DisplayName("should refuse a missing file name the same way")
    @Test
    void shouldRefuseTheFile_whenNoFileIsGiven() {
        assertThatThrownBy(() -> manager.parse(null))
                .isInstanceOf(SecurityException.class)
                .hasMessage("File access not allowed outside designated directory");
    }

    @DisplayName("should fail on a file that is allowed but does not exist")
    @Test
    void shouldFailWithFileNotFound_whenTheAllowedFileDoesNotExist() {
        File missing = documentDir.resolve("no-such-file.txt").toFile();

        assertThatThrownBy(() -> manager.parse(missing)).isInstanceOf(FileNotFoundException.class);
    }

    @DisplayName("should end in a NullPointerException when DOCUMENT_DIR is not configured")
    @Test
    void shouldEndInANullPointerException_whenDocumentDirIsNotConfigured() throws Exception {
        File file = write(documentDir, entry("A0001", "0000100", "GOOD") + "\n");
        CarlosProperties.getInstance().remove(DOCUMENT_DIR);

        assertThatThrownBy(() -> manager.parse(file)).isInstanceOf(NullPointerException.class);
    }
}
