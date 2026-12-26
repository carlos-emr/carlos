/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Prints the laboratory's remark about the patient, which carries the consent notice of an OLIS report,
 * in the head of the printed lab report, as the lab viewer shows it.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("lab")
@Tag("pdf")
class LabPDFCreatorPatientRemarkUnitTest extends CarlosUnitTestBase {
    private static String alpha(String... notes) {
        return String.join("\r", "MSH|^~\\&|ALPHA|FAC|CARLOS|CLINIC|20261015080000||ORU^R01|FAKENOTE|P|2.3",
                "PID|1||FAKE-CLI-22||FAKE-DOE^FAKE-JANE||19850102|F",
                IntStream.range(0, notes.length).mapToObj(i -> "NTE|" + (i + 1) + "||" + notes[i] + "\r")
                        .collect(Collectors.joining()) + "OBR|1|PL1|ACC-22|100^CHEMISTRY^^CHEMISTRY||20261015070000|20261015073000",
                "OBX|1|NM|K^Potassium^Serum K||4.2|mmol/L|^3.5-5.0|N|||F") + "\r";
    }

    private static List<String> print(String type, String hl7) throws Exception {
        MessageHandler handler = Factory.getHandler(type, hl7);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        LabPDFCreator creator = new LabPDFCreator();
        creator.setOs(out);
        creator.setHandler(handler);
        creator.printPdf();
        try (var pdf = Loader.loadPDF(out.toByteArray())) {
            return new PDFTextStripper().getText(pdf).lines().map(String::strip).toList();
        }
    }

    @Test
    void shouldPrintEachNoteOnItsOwnLine_whenAlphaSendsNotesAboutThePatient() throws Exception {
        assertThat(print("ALPHA", alpha("FAKE fasting < 8 hours", "FAKE sample haemolysed")))
                .containsSubsequence("Remarks:", "FAKE fasting < 8 hours", "FAKE sample haemolysed", "CHEMISTRY");
        assertThat(print("ALPHA", alpha())).noneMatch(line -> line.contains("Remarks"));
    }

    /** GDML repeats NTE-3 for a second sentence of one note. */
    @Test
    void shouldPrintEachSentenceOnItsOwnLine_whenGdmlRepeatsTheComment() throws Exception {
        createAndRegisterMock(Hl7TextInfoDao.class);
        assertThat(print("GDML", "MSH|^~\\&|GDML|FAKELAB|HTTPCLIENT|carlos|20261001101500||ORU^R01|FAKE2|P|2.3|||ER|AL\r"
                + "PID||9999999999|FAKE-ACC-2||FAKE^PATIENT||19800102|F\rNTE|1|L|FAKE fasting unknown~sample haemolysed\r"
                + "OBR|1|PL|FAKE-ACC-2|CHEM^Chemistry^L^CHEM|R|20261001100000|20261001100000|||||||20261001100000"
                + "||99999^FAKE-ORDERING^DOC||||||20261001110000||CHEM|F\r"
                + "OBX|1|NM|K^Potassium^Potassium serum||4.1|mmol/L|3.5-5.0|N|||F|||20261001110000\r"))
                .containsSubsequence("Remarks:", "1-FAKE fasting unknown", "sample haemolysed");
    }

    /** OntarioMD OLIS04.10: everyone who can review a saved report must see that results are blocked. */
    @ParameterizedTest
    @ValueSource(strings = {"blocked", "override"})
    void shouldPrintTheConsentNotice_ofAStoredOlisReport(String copy) throws Exception {
        String text = String.join(" ", print("OLIS_HL7",
                Files.readString(Path.of("src/test/resources/olis/conformance/hl7-stored-copy-" + copy + ".hl7"))));

        assertThat(text).contains("[OLIS 320] Warning: Some or all of the requested laboratory information was not returned "
                + "due to a patient consent directive.");
        assertThat(text.contains("SENSITIVE RESULT: Accessed via audited patient consent override"))
                .isEqualTo("override".equals(copy));
    }

    @Test
    void shouldPrintTheWholeRemark_whenItIsLongerThanAPage() throws Exception {
        String[] notes = IntStream.rangeClosed(1, 120).mapToObj(i -> "FAKE note " + i + ".").toArray(String[]::new);

        assertThat(print("ALPHA", alpha(notes))).contains(notes).contains("CHEMISTRY", "END OF REPORT");
    }

    @Test
    void shouldPrintTheRemark_inTheHeadOfAnRtfReport() throws Exception {
        MessageHandler handler = mock(MessageHandler.class, call -> call.getMethod().getReturnType() == String.class
                ? "" : RETURNS_DEFAULTS.answer(call));
        when(handler.getNteForPID()).thenReturn("FAKE fasting unknown<br />FAKE repeat\nin a week");
        when(handler.getOBXResult(0, 0)).thenReturn("{\\rtf1\\ansi FAKE report \\b bold\\b0}");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        LabPDFCreator creator = new LabPDFCreator();
        creator.setOs(out);
        creator.setHandler(handler);

        creator.printRtf();

        assertThat(out.toString(StandardCharsets.US_ASCII))
                .contains("Remarks: ").contains("FAKE fasting unknown\\par FAKE repeat\\par in a week\\par ")
                .contains("FAKE report");
    }
}
