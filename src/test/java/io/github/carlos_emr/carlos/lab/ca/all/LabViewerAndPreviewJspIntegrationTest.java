/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.lab.LabArchive;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.IHAPOIHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MEDITECHHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.PathL7EmbeddedDocumentMessage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renders stored lab reports in the full viewer and in the preview of the classic inbox: what one shows
 * of a report, the other must show too.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("lab")
class LabViewerAndPreviewJspIntegrationTest {
    @TempDir
    static Path directory;
    private static LabReportPages pages;

    @BeforeAll
    static void startPages() throws Exception {
        pages = LabReportPages.start(directory);
    }

    @AfterAll
    static void stopPages() throws Exception {
        if (pages != null) {
            pages.close();
        }
    }

    private static final String PLAIN = "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FAKE1|P|2.3\r"
            + "PID|1||9999999999||FAKE^PATIENT||19800102|F\r"
            + "OBR|1||FAKE1|CHEM^Synthetic panel|||20260310080000\r"
            + "OBX|1|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F\r";

    @ParameterizedTest
    @MethodSource("requisitions")
    void shouldShowReportAndOnlyAvailableRequisition_whenLinksVary(Integer[] requests, String rowId, String requestId) throws Exception {
        int lab = pages.store("HL7", PLAIN);
        pages.requisitions("hl7TextMessage", lab, requests);

        Document viewer = pages.viewer(lab);
        Document preview = pages.preview(lab);
        assertThat(viewer.text()).contains("Potassium", "6.9");
        assertThat(preview.text()).contains("Potassium", "6.9");
        assertRequisition(viewer, lab, rowId, requestId);
        // Reader View and CML have always left the number blank for an explicit zero.
        String number = "0".equals(requestId) ? "" : requestId;
        assertRequisition(preview, lab, rowId, number);
        int cmlLab = lab + 10000;
        pages.requisitions("labPatientPhysicianInfo", cmlLab, requests);
        Document cml = pages.cml(cmlLab);
        assertThat(cml.text()).contains("FAKE-CML");
        assertRequisition(cml, cmlLab, rowId, number);
    }

    private static Stream<Arguments> requisitions() {
        return Stream.of(
                Arguments.of(new Integer[] {}, "", ""),
                Arguments.of(new Integer[] {null}, "", ""),
                Arguments.of(new Integer[] {0}, "41", "0"),
                Arguments.of(new Integer[] {5}, "41", "5"),
                Arguments.of(new Integer[] {null, 5}, "42", "5"),
                Arguments.of(new Integer[] {5, null}, "41", "5"),
                Arguments.of(new Integer[] {3, 5, null}, "42", "5"));
    }

    private static void assertRequisition(Document page, int lab, String rowId, String number) {
        Element button = page.expectFirst("input[title='Link to Requisition']");
        assertThat(button.val()).isEqualTo("Req# " + number);
        assertThat(button.attr("onclick")).isEqualTo("linkreq('" + lab + "','" + rowId + "');");
    }

    @Test
    void shouldFindTheOwnComment_whenPractitionerNumberDiffersFromProviderNumber() throws Exception {
        int lab = pages.store("HL7", PLAIN);
        pages.route(lab, LabReportPages.PROVIDER, "54321", "FAKE call patient");
        pages.route(lab, "101", null, "FAKE colleague's comment");

        Document preview = pages.preview(lab);
        assertThat(preview.select("#V0commentLabel" + lab + LabReportPages.PROVIDER).eachText()).containsExactly("comment:");
        assertThat(preview.select("#V0commentText" + lab + LabReportPages.PROVIDER).eachText())
                .containsExactly("FAKE call patient");
        assertThat(preview.select("#V0commentText" + lab + "101").eachText()).containsExactly("FAKE colleague's comment");
    }

    /** The server saves a comment under the signed-in provider, whichever provider's list was opened. */
    @Test
    void shouldLookForTheSignedInProvidersComment_whenAnotherProvidersListIsOpen() throws Exception {
        int lab = pages.store("HL7", PLAIN);

        String script = pages.preview(lab, "101").select("script").stream()
                .flatMap(element -> element.dataNodes().stream()).map(DataNode::getWholeData).collect(joining());
        assertThat(script.contains("labCommentProviderNo = '" + LabReportPages.PROVIDER + "';")).isTrue();
    }

    @Test
    void shouldShowTheSameLinkedTicklersOnce_whenPreviewingOrComparingACorrection() throws Exception {
        int earlier = pages.store("HL7", PLAIN);
        int current = pages.store("HL7", PLAIN.replace("6.9", "5.9"));
        int unrelated = pages.store("HL7", PLAIN.replace("FAKE1", "FAKE10"));
        Tickler followUp = new Tickler();
        followUp.setMessage("FAKE follow-up <review>");
        pages.linkVersions(earlier, current, List.of(followUp));

        // Even an explicit comparison cannot add a report to the tickler lookup.
        for (Document page : List.of(pages.preview(current), pages.viewer(current),
                pages.comparison(current, earlier + "," + current + "," + unrelated))) {
            assertThat(page.select("#ticklerDisplay td[colspan=4]").eachText())
                    .containsExactly("FAKE follow-up <review>");
        }
    }

    @Test
    void shouldShowTheSameResult_inViewerAndPreview() throws Exception {
        int lab = pages.store("HL7", PLAIN);

        assertThat(pages.viewer(lab).text()).contains("Potassium", "6.9");
        assertThat(pages.preview(lab).text()).contains("Potassium", "6.9");
    }

    /** GDML repeats NTE-3 for a second sentence of one note; every sentence and note starts a line. */
    @Test
    void shouldShowEveryLineOfThePatientRemark_inViewerAndPreview() throws Exception {
        int lab = pages.store("GDML", "MSH|^~\\&|GDML|FAKELAB|HTTPCLIENT|carlos|20261001101500||ORU^R01|FAKE2|P|2.3|||ER|AL\r"
                + "PID||9999999999|FAKE-ACC-2||FAKE^PATIENT||19800102|F\r"
                + "NTE|1|L|FAKE fasting < 8 hours~sample haemolysed\rNTE|2|L|FAKE kept cold\\.br\\overnight\r"
                + "OBR|1|PL|FAKE-ACC-2|CHEM^Chemistry^L^CHEM|R|20261001100000|20261001100000|||||||20261001100000"
                + "||99999^FAKE-ORDERING^DOC||||||20261001110000||CHEM|F\r"
                + "OBX|1|NM|K^Potassium^Potassium serum||4.1|mmol/L|3.5-5.0|N|||F|||20261001110000\r");

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(remarks(page)).containsExactly(
                    "1-FAKE fasting < 8 hours", "sample haemolysed", "2-FAKE kept cold", "overnight");
        }
        assertThat(remarks(pages.preview(pages.store("HL7", PLAIN)))).isEmpty();
    }

    /** OntarioMD OLIS04.10: everyone who can review a saved report must see that results are blocked. */
    @ParameterizedTest
    @ValueSource(strings = {"blocked", "override"})
    void shouldShowTheConsentNotice_ofAStoredOlisReport(String copy) throws Exception {
        int lab = pages.store("OLIS_HL7",
                Files.readString(Path.of("src/test/resources/olis/conformance/hl7-stored-copy-" + copy + ".hl7")));

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            List<String> remarks = remarks(page);
            assertThat(remarks).first().asString().startsWith("[OLIS 320] Warning: Some or all of the requested");
            if ("override".equals(copy)) {
                assertThat(remarks).last().isEqualTo("SENSITIVE RESULT: Accessed via audited patient consent override");
            }
        }
    }

    /** GDML and CML mark one result in OBX-13; MDS marks the whole report in ZPD-3. */
    @ParameterizedTest
    @ValueSource(strings = {"GDML", "CML", "MDS"})
    void shouldMarkTheBlockedResult_inViewerAndPreview(String type) throws Exception {
        String chemistry = "MDS".equals(type) ? "FAKE-1-24323-8" : "CHEM^Chemistry";
        String hl7 = "MSH|^~\\&|" + type + "|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE3|P|2.3\r"
                + "PID|1||9999999999|FAKE-ACC-3|FAKE^PATIENT^||19800102|F\r"
                + "OBR|1|PL|FAKE-ACC-3|CHEM^Chemistry^L^CHEM|R|20261001100000|20261001100000|||||||20261001100000"
                + "||99999^FAKE-ORDERING^DOC||||||20261001110000||CHEM|F\r"
                + "OBX|1|NM|24323-8^Viral load^Viral load|" + chemistry + "|5120|cp/mL|0-20|H|||F||"
                + ("MDS".equals(type) ? "" : "BLOCKED") + "|20261001110000\r"
                + ("MDS".equals(type) ? "ZRG|1.1|4000|||FAKE CHEMISTRY|1|\rZMN||FAKE||FAKE|cp/mL||0-20|8||4000\rZPD|1||Y\r"
                        : "OBX|2|NM|K^Potassium^Potassium|" + chemistry + "|4.1|mmol/L|3.5-5.0|N|||F|||20261001110000\r");
        // MDS files end their lines with a line feed.
        int lab = pages.store(type, "MDS".equals(type) ? hl7.replace('\r', '\n') : hl7);

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(cell(page, "Viral load", 2)).isEqualTo("5120 (BLOCKED)");
            assertThat(page.select("a[title='Do Not Disclose Without Explicit Patient Consent']")).hasSize(1);
            if (!"MDS".equals(type)) {
                assertThat(cell(page, "Potassium", 2)).isEqualTo("4.1");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"LAB, NM|K^Potassium||4.1|mmol/L, 4.1", "PTH, TX|||FAKE findings, FAKE findings"})
    void shouldShowTheMeditechConsentNotice_besideTheResultInViewerAndPreview(String application, String row,
                                                                            String value) throws Exception {
        String message = narrative(application, "TEST^FAKE report") + "OBX|1|" + row + "||||||F|||20261001110000\r";
        int lab = pages.store("MEDITECH", message.replace("\rOBR|", "\rZPD|||Y\rOBR|"));

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            var marks = page.select("a[title='Do Not Disclose Without Explicit Patient Consent']");
            assertThat(marks.eachText()).containsExactly("(BLOCKED)");
            assertThat(marks.first().parent().text()).contains(value);
        }
    }

    /** OLIS releases a result that the patient blocked to its named recipient, with a mark. */
    @Test
    void shouldMarkTheReleasedResult_whenThePatientBlockedItInOlis() throws Exception {
        int lab = pages.store("OLIS_HL7",
                Files.readString(Path.of("src/test/resources/olis/conformance/hl7-published-request-mark.hl7")));

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(cell(page, "FERRITIN:MCNC:PT:SER/PLAS:QN", 2)).isEqualTo("88 (BLOCKED)");
            assertThat(cell(page, "HEMOGLOBIN:MCNC:PT:BLD:QN", 2)).isEqualTo("135");
        }
    }

    /** OBX-3.2 is optional: the test code stands for a missing name, and a result never disappears. */
    @ParameterizedTest
    @ValueSource(strings = {"ALPHA", "CDL", "GDML", "CML", "HL7", "PATHL7", "CLS", "Spire", "BIOTEST", "TRUENORTH",
            "HHSEMR", "MDS", "ExcellerisON", "CARLOS-CDS", "EPSILON", "MEDITECH", "IHAPOI"})
    void shouldShowTheResult_whenTheLaboratorySentNoTestName(String type) throws Exception {
        int lab = pages.store(type, LabReportPages.unnamedResults(type));

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(cell(page, "Potassium", 2)).isEqualTo("4.1");
            assertThat(cell(page, "ZQ7", 2)).isEqualTo("88.8");
            assertThat(cell(page, "ZQ7", 3)).isEqualTo("H");
            assertThat(cell(page, "Unnamed test", 2)).isEqualTo("77.7");
            assertThat(page.select("td > a:matchesOwn(^ZQ8$)")).as("a row that says nothing").isEmpty();
        }
    }

    /** An order often holds one result, and that one can come without a code like any other. */
    @ParameterizedTest
    @ValueSource(strings = {"ALPHA", "CDL", "GDML", "CML", "HL7", "PATHL7", "CLS", "Spire", "BIOTEST", "TRUENORTH",
            "HHSEMR", "MDS", "ExcellerisON", "CARLOS-CDS", "EPSILON", "MEDITECH", "IHAPOI"})
    void shouldShowTheOnlyResultOfAnOrder_whenItHasNoCode(String type) throws Exception {
        int lab = pages.store(type, LabReportPages.singleResultWithoutCode(type));

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(cell(page, "Potassium", 2)).isEqualTo("4.1");
            assertThat(cell(page, "FAKE Troponin", 2)).isEqualTo("99.9");
            assertThat(cell(page, "FAKE Troponin", 3)).isEqualTo("HH");
        }
    }

    /** Text rows that belong to one test show its name once; without a code only the name tells two tests apart. */
    @ParameterizedTest
    @CsvSource({"CLS, CHEM", "PATHL7, CHEM", "PATHL7, CELLPATH"})
    void shouldNameEachTextResult_whenNoneHasACode(String type, String section) throws Exception {
        int lab = pages.store(type, textRows(type, section, "^Colour", "^Clarity", "^Clarity", ""));

        assertThat(nameCells(pages.viewer(lab))).containsExactly("Colour", "Clarity", "", "Unnamed test");
        // The preview has no layout of its own for CLS text and names every row.
        assertThat(nameCells(pages.preview(lab)))
                .containsExactly("Colour", "Clarity", "CLS".equals(type) ? "Clarity" : "", "Unnamed test");
    }

    @ParameterizedTest
    @CsvSource({"CLS, CHEM", "PATHL7, CHEM", "PATHL7, CELLPATH"})
    void shouldNameTheTestOnce_forTextRowsThatShareACode(String type, String section) throws Exception {
        int lab = pages.store(type, textRows(type, section, "UC^FAKE culture", "UC^FAKE culture", "ZQ7", "ZQ7"));

        assertThat(nameCells(pages.viewer(lab))).containsExactly("FAKE culture", "", "ZQ7", "");
        if ("PATHL7".equals(type)) {
            assertThat(nameCells(pages.preview(lab))).containsExactly("FAKE culture", "", "ZQ7", "");
        }
    }

    /** GDML and MEDITECH send comments as text rows; Alpha 2.2 repeats a result as a form and as a coded value. */
    @ParameterizedTest
    @ValueSource(strings = {"GDML", "ALPHA", "MEDITECH"})
    void shouldNotAddRows_whenTheParserHidesAnUnnamedRowOnPurpose(String type) throws Exception {
        int lab = pages.store(type, LabReportPages.hiddenRows(type));

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(page.select("tr > td:eq(0) > a[href*=ViewLabValues]").eachText()).containsExactly("Potassium");
            assertThat(page.text()).doesNotContain("Unnamed test");
        }
    }

    /** The laboratory's comment can be all there is of a result, as in the cytology reports of CML. */
    @ParameterizedTest
    @ValueSource(strings = {"CDL", "CML"})
    void shouldShowTheCommentWithTheCode_whenAnUnnamedResultHasNoValue(String type) throws Exception {
        int lab = pages.store(type, LabReportPages.unnamedResults(type) + "NTE|1|L|FAKE not enough sample\r");

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(cell(page, "ZQ8", 2)).isEmpty();
            assertThat(page.select("tr:has(> td:eq(0) > a:matchesOwn(^ZQ8$)) + tr").text())
                    .isEqualTo("FAKE not enough sample");
        }
    }

    /** A comment on the request made the pages repeat an unnamed value below it. */
    @Test
    void shouldShowTheValueOnce_whenTheRequestHasAComment() throws Exception {
        String hl7 = LabReportPages.unnamedResults("HL7").replace("OBX|1|NM|K^Potassium^Potassium|", "OBX|1|NM|ZQ6|")
                .replace("OBX|1|", "NTE|1|L|FAKE request comment\rOBX|1|");
        int lab = pages.store("HL7", hl7);

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(cell(page, "ZQ6", 2)).isEqualTo("4.1");
            assertThat(page.select("td:matchesOwn(^4\\.1$)")).hasSize(1);
            assertThat(page.text()).contains("FAKE request comment");
        }
    }

    /**
     * A radiology report of MEDITECH or Interior Health is a list of text rows without a name. The order may
     * come without a name of its own (OBR-4); it is then listed under a heading that stands in for it.
     */
    @ParameterizedTest
    @MethodSource("narrativeReports")
    void shouldShowEveryLineOnce_inANarrativeReport(String type, String application, String order) throws Exception {
        int lab = pages.store(type, narrative(application, order)
                + "OBX|1|TX|||FAKE FINDINGS: 3 cm mass < left hilum.||||||F|||20261001110000\r"
                + "NTE|1|L|FAKE comment on the line\r"
                + "OBX|2|TX|||||||||F|||20261001110000\r"
                + "OBX|3|TX|||FAKE IMPRESSION: urgent follow-up.||||||F|||20261001110000\r");

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(report(page)).containsOnlyOnce("FAKE FINDINGS: 3 cm mass < left hilum.")
                    .containsOnlyOnce("FAKE comment on the line").containsOnlyOnce("FAKE IMPRESSION: urgent follow-up.")
                    .containsOnlyOnce("FAKE request comment").doesNotContain("Unnamed test");
        }
    }

    @ParameterizedTest
    @CsvSource({"MEDITECH, false", "IHAPOI, false", "MEDITECH, true", "IHAPOI, true"})
    void shouldKeepBothExamHeadings_whenOnlyTheSecondExamHasResults(String type, boolean withComment) throws Exception {
        String first = narrative("ITS", "ONE^FAKE first exam");
        if (!withComment) {
            first = first.replace("NTE|1|L|FAKE request comment\r", "");
        }
        int lab = pages.store(type, first
                + "OBR|2|PL|FAKE-ACC-6|TWO^FAKE second exam|||20261001101000\r"
                + "OBX|1|TX|||FAKE second exam result||||||F|||20261001110000\r");

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(page.select("div.Title2").eachText()).containsExactly("FAKE first exam", "FAKE second exam");
            assertResultCells(page, List.of("FAKE second exam result"), type);
            if (withComment) {
                assertThat(report(page)).containsOnlyOnce("FAKE request comment")
                        .containsSubsequence("FAKE first exam", "FAKE request comment", "FAKE second exam");
            } else {
                assertThat(report(page)).doesNotContain("FAKE request comment");
            }
        }
    }

    /** Microbiology and pathology of Interior Health repeat the test on every line of its text. */
    @ParameterizedTest
    @ValueSource(strings = {"MEDITECH", "IHAPOI"})
    void shouldShowTheNameAboveItsLines_forTextOfOneNamedTest(String type) throws Exception {
        int lab = pages.store(type, narrative("LAB", "UC^FAKE order")
                + "OBX|1|TX|UC^FAKE culture||FAKE line one||||||F|||20261001110000\r"
                + "OBX|2|TX|UC^FAKE culture||FAKE line two||||||F|||20261001110000\r");

        assertThat(pages.viewer(lab).select("tr.NarrativeRes").eachText().stream().map(row -> row.replaceAll(" 2026.*", "")))
                .containsExactly("FAKE culture", "FAKE line one", "FAKE line two");
    }

    /** A PDF of a MEDITECH report may come without a name; it must not be taken for one of the lines of text. */
    @ParameterizedTest
    @MethodSource("narrativeReports")
    void shouldOfferTheEmbeddedPdf_amongLinesOfText(String type, String application, String order) throws Exception {
        String pdf = Base64.getEncoder().encodeToString(PathL7EmbeddedDocumentMessage.PDF);
        for (String result : List.of("", "OBX|3|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F|||20261001110000\r")) {
            int lab = pages.store(type, narrative(application, order)
                    + "OBX|1|TX|||FAKE opening line.||||||F|||20261001110000\r"
                    + "OBX|2|ED|||^TEXT^PDF^Base64^" + pdf + "||||||F|||20261001110000\r" + result);

            for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
                assertThat(page.select("a.lab-embedded-pdf-download")).as(result).hasSize(1);
                assertThat(report(page)).containsOnlyOnce("FAKE opening line.").doesNotContain(pdf.substring(0, 20));
            }
        }
    }

    /** Imaging and pathology systems send measured results too, and lines of text can stand around them. */
    @ParameterizedTest
    @MethodSource("narrativeReports")
    void shouldShowNameFlagRangeAndUnitOfAResult_amongLinesOfText(String type, String application, String order)
            throws Exception {
        int lab = pages.store(type, narrative(application, order)
                + "OBX|1|TX|||FAKE opening line.||||||F|||20261001110000\r"
                + "OBX|2|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F|||20261001110000\r"
                + "OBX|3|TX|||FAKE closing line.||||||F|||20261001110000\r");

        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(IntStream.rangeClosed(2, 5).mapToObj(column -> cell(page, "Potassium", column)))
                    .containsExactly("6.9", "HH", "3.5-5.0", "mmol/L");
            assertThat(page.select("tr:has(> td:eq(0) > a:matchesOwn(^Potassium$))").first().hasClass("AbnormalRes")).isTrue();
            assertThat(report(page)).containsOnlyOnce("FAKE opening line.").containsOnlyOnce("FAKE closing line.");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"MEDITECH", "IHAPOI"})
    void shouldKeepBothOccurrences_whenNarrativeLinesRepeatAroundASpacer(String type) throws Exception {
        int lab = pages.store(type, narrative("ITS", "TEST^FAKE report")
                + "OBX|1|TX|||FAKE repeated line||||||F|||20261001110000\r"
                + "OBX|2|TX|||||||||F|||20261001110000\r"
                + "OBX|3|TX|||FAKE repeated line||||||F|||20261001110000\r");

        assertResultCells(pages.viewer(lab), List.of("FAKE repeated line", "", "FAKE repeated line"), type + " viewer");
        assertResultCells(pages.preview(lab), List.of("FAKE repeated line", "FAKE repeated line"), type + " preview");
    }

    /** Compare result cells in order. Neither a matching range nor the raw HL7 can stand in for a missing value. */
    @ParameterizedTest
    @CsvSource({"MEDITECH, 27", "IHAPOI, 12"})
    void shouldShowEveryResultValue_ofTheSampleReports(String type, int reports) throws Exception {
        LabArchive archive = LabArchive.valueOf(type);
        Class<?> parser = archive == LabArchive.IHAPOI ? IHAPOIHandler.class : MEDITECHHandler.class;
        int read = 0;
        for (String hl7 : archive.messages().values()) {
            String id = archive.caseId(++read);
            MessageHandler handler = Factory.getHandler(type, hl7);
            assertThat(handler).as("%s parser", id).isExactlyInstanceOf(parser);
            List<String> viewer = new ArrayList<>();
            List<String> preview = new ArrayList<>();
            for (int i = 0; i < handler.getOBRCount(); i++) {
                for (int j = 0; j < handler.getOBXCount(i); j++) {
                    String value = handler.getOBXResult(i, j)
                            .replaceAll("(?i)<br\\s*/?>", " ").replaceAll("\\s+", " ").strip();
                    viewer.add(value);
                    // The preview omits empty, unnamed spacer lines but keeps named rows and comments.
                    if (!value.isEmpty() || !handler.getOBXName(i, j).isBlank() || handler.getOBXCommentCount(i, j) > 0) {
                        preview.add(value);
                    }
                }
            }
            assertThat(hl7.lines().filter(line -> line.startsWith("OBX|")).count())
                    .as("%s observation count", id).isEqualTo(viewer.size());
            assertThat(viewer.stream().anyMatch(value -> !value.isEmpty())).as("%s has results", id).isTrue();
            int lab = pages.store(type, hl7);
            assertResultCells(pages.viewer(lab), viewer, id + " viewer");
            assertResultCells(pages.preview(lab), preview, id + " preview");
        }
        assertThat(read).isEqualTo(reports);
    }

    private static void assertResultCells(Document page, List<String> expected, String label) {
        // Named results follow a test link. Narrative text uses a span in the viewer or a wide cell in the preview.
        var cells = page.select("tr > td:first-child:has(> a[href*=ViewLabValues]) + td, "
                + "tr.NarrativeRes > td:first-child > span, tr.NormalRes > td:first-child[colspan=5]");
        assertThat(cells.size()).as("%s result cells", label).isEqualTo(expected.size());
        for (int i = 0; i < expected.size(); i++) {
            // Keep the result text and the rest of the report out of failure output.
            assertThat(cells.get(i).text().equals(expected.get(i))).as("%s result %d", label, i + 1).isTrue();
        }
    }

    static List<Arguments> narrativeReports() {
        return Stream.of("MEDITECH", "IHAPOI").flatMap(type -> Stream.of("ITS", "PTH", "LAB").flatMap(application ->
                Stream.of("CHEST^CHEST 2 VIEWS", "").map(order -> Arguments.of(type, application, order)))).toList();
    }

    /** The head of a report; OBR-20 names the order that OBR-4 leaves out. */
    private static String narrative(String application, String order) {
        return "MSH|^~\\&|" + application + "|FAKELAB|CARLOS|CLINIC|20261001101500||ORU^R01|FAKE6|P|2.3\r"
                + "PID|1||9999999999|FAKE-ACC-6|FAKE^PATIENT^||19800102|F\r"
                + "OBR|1|PL|FAKE-ACC-6|" + order + "|R|20261001100000|20261001100000|||||||20261001100000"
                + "||99999^FAKE-ORDERING^DOC||||FAKE-RAD||20261001110000|||F\r"
                + "NTE|1|L|FAKE request comment\r";
    }

    /** A report of text rows only, one for each test identifier (OBX-3); PATHL7 lays out a CELLPATH section as text. */
    private static String textRows(String type, String section, String... tests) {
        String hl7 = LabReportPages.unnamedResults(type).replace("||CHEM|F\r", "||" + section + "|F\r");
        return hl7.substring(0, hl7.indexOf("OBX|")) + IntStream.rangeClosed(1, tests.length)
                .mapToObj(row -> "OBX|" + row + "|TX|" + tests[row - 1] + "||FAKE" + row + "||||||F|||20261001110000\r")
                .collect(joining());
    }

    /** The name in front of each value FAKE1, FAKE2 and so on. */
    private static List<String> nameCells(Document page) {
        return page.select("tr:has(> td:eq(1):matches(^FAKE[0-9]$)) > td:eq(0) > a").stream().map(Element::text).toList();
    }

    /** What the page says without the received message that it can unfold at its end. */
    private static String report(Document page) {
        Document copy = page.clone();
        copy.select("pre[id^=rawhl7]").remove();
        return copy.text();
    }

    /** The text of one cell, counted from 1, in the row of the named test. */
    private static String cell(Document page, String test, int column) {
        return page.select("tr:has(> td:eq(0) > a:matchesOwn(^" + Pattern.quote(test) + "$)) > td:eq(" + (column - 1) + ")")
                .text();
    }

    /** The lines of the "Remarks" field in the head of the report. */
    private static List<String> remarks(Document page) {
        return page.select("tr:has(> td > .FieldData > strong:matchesOwn(^Remarks:$)) > td:eq(1) > .FieldData").stream()
                .flatMap(field -> field.textNodes().stream()).map(line -> line.text().strip())
                .filter(line -> !line.isEmpty()).toList();
    }

    @Test
    void shouldShowEachEpsilonFlapWithClinicalMetadata_inViewerAndPreview() throws Exception {
        int lab = pages.store("EPSILON", LabReportPages.epsilonFlaps());
        for (Document page : List.of(pages.viewer(lab), pages.preview(lab))) {
            assertThat(cell(page, "FOB3", 2)).isEqualTo("Negative");
            assertThat(cell(page, "FOB1", 2)).isEqualTo("Negative");
            assertThat(IntStream.rangeClosed(2, 5).mapToObj(column -> cell(page, "FOB2", column)))
                    .containsExactly("Positive", "A", "Negative", "units");
            assertThat(cell(page, "FOB2", 7)).isEqualTo("Final");
            assertThat(page.select("tr.AbnormalRes td > a:matchesOwn(^FOB2$)")).hasSize(1);
            assertThat(report(page)).containsOnlyOnce("FAKE follow up");
        }
    }
}
