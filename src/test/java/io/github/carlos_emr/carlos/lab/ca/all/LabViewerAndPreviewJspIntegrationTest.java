/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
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

    /** The lines of the "Remarks" field in the head of the report. */
    private static List<String> remarks(Document page) {
        return page.select("tr:has(> td > .FieldData > strong:matchesOwn(^Remarks:$)) > td:eq(1) > .FieldData").stream()
                .flatMap(field -> field.textNodes().stream()).map(line -> line.text().strip())
                .filter(line -> !line.isEmpty()).toList();
    }
}
