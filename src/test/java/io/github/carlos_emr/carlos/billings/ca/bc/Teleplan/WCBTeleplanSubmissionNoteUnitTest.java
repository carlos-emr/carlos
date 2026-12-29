/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The free text of a WorkSafeBC report, as the four N01 notes carry it. The forms here hold what a
 * browser posts and older saves stored: CR LF at each line end, and accents. WorkSafeBC's vendor
 * specification for MSP inbound records (section 3) allows neither character on the wire.
 */
@DisplayName("WCBTeleplanSubmission note text")
@Tag("unit")
@Tag("billing")
class WCBTeleplanSubmissionNoteUnitTest {
    private static final int BODY = 26;

    private final WCBTeleplanSubmission submission = new WCBTeleplanSubmission(new Demographic(), "901237217300");
    private final Billingmaster claim = new Billingmaster();
    private final WCB form = new WCB();

    @BeforeEach
    void fillReport() {
        form.setW_reporttype("F");
        form.setW_problem("");
        form.setW_clinicinfo("FAKE finding");
    }

    private static String field(String note, int start, int width) {
        assertThat(note).hasSize(426).startsWith("N01");
        return note.substring(BODY + start, BODY + start + width).stripTrailing();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\r\n", "\n", "\r"})
    void shouldSendOneSpace_forEachStoredLineBreak(String lineBreak) {
        form.setW_clinicinfo("FAKE fracture seen." + lineBreak + "No numbness." + lineBreak + lineBreak + "Normal gait.");
        form.setW_problem("FAKE none." + lineBreak + "Old strain.");
        form.setW_capreason("No lifting." + lineBreak + "No bending.");
        form.setW_diagnosis("FAKE sprain" + lineBreak + "left wrist");

        assertThat(field(submission.Line6("1", claim, form), 0, 400))
                .isEqualTo("FAKE fracture seen. No numbness.  Normal gait.");
        String problems = submission.Line4("1", claim, form);
        assertThat(field(problems, 0, 160)).isEqualTo("FAKE none. Old strain.");
        assertThat(field(problems, 160, 240)).isEqualTo("No lifting. No bending.");
        assertThat(field(submission.Line2("1", claim, form), 60, 120)).isEqualTo("FAKE sprain left wrist");
    }

    @Test
    void shouldSendPlainLetters_forAccentsInAnyNoteField() {
        form.setW_ftreatment("Dr. FAKE Lévesque");
        form.setW_diagnosis("Entorse FAKE à la cheville");
        form.setW_address("12 rue de l'E\u0301cole"); // the accent stored as its own character
        form.setW_city("Montréal");
        form.setW_empname("FAKE Café Ltd");
        form.setW_opaddress("1 chemin Bélanger");
        form.setW_opcity("Trois-Rivières");
        form.setW_problem("FAKE déjà vu");
        form.setW_capreason("FAKE à éviter");
        form.setW_clinicinfo("FAKE œdème, 38°");

        String employer = submission.Line2("1", claim, form);
        assertThat(field(employer, 35, 25)).isEqualTo("Dr. FAKE Levesque");
        assertThat(field(employer, 60, 120)).isEqualTo("Entorse FAKE a la cheville");
        assertThat(field(employer, 192, 25)).isEqualTo("12 rue de l'Ecole");
        assertThat(field(employer, 217, 20)).isEqualTo("Montreal");
        assertThat(field(employer, 253, 25)).isEqualTo("FAKE Cafe Ltd");
        assertThat(field(employer, 278, 25)).isEqualTo("1 chemin Belanger");
        assertThat(field(employer, 303, 25)).isEqualTo("Trois-Rivieres");
        String problems = submission.Line4("1", claim, form);
        assertThat(field(problems, 0, 160)).isEqualTo("FAKE deja vu");
        assertThat(field(problems, 160, 240)).isEqualTo("FAKE a eviter");
        // A character without a plain letter is still replaced, never sent as it is.
        assertThat(field(submission.Line6("1", claim, form), 0, 400)).isEqualTo("FAKE ?deme, 38?");
    }

    @Test
    void shouldSendAQuestionMark_forAFractionOrRaisedDigit() {
        // Its digits alone would read as another number: 21/2 cm, a count of 109.
        form.setW_clinicinfo("FAKE laceration 2½ cm. WBC 10⁹. Area 3 cm². Ratio ≠ 1.");
        form.setW_opaddress("1234½ FAKE ST");
        form.setW_empname("Łódź FAKE Ltd");

        assertThat(field(submission.Line6("1", claim, form), 0, 400))
                .isEqualTo("FAKE laceration 2? cm. WBC 10?. Area 3 cm?. Ratio ? 1.");
        String employer = submission.Line2("1", claim, form);
        assertThat(field(employer, 278, 25)).isEqualTo("1234? FAKE ST");
        assertThat(field(employer, 253, 25)).isEqualTo("Lodz FAKE Ltd");
    }

    @Test
    void shouldSendThePlainApostrophe_forATypographicOne() {
        form.setW_empname("FAKE Sam’s Café");
        form.setW_opaddress("12 rue de lʼÉcole");
        form.setW_opcity("Val d´Or");
        form.setW_problem("‘FAKE’ none");

        String employer = submission.Line2("1", claim, form);
        assertThat(field(employer, 253, 25)).isEqualTo("FAKE Sam's Cafe");
        assertThat(field(employer, 278, 25)).isEqualTo("12 rue de l'Ecole");
        assertThat(field(employer, 303, 25)).isEqualTo("Val d'Or");
        assertThat(field(submission.Line4("1", claim, form), 0, 160)).isEqualTo("'FAKE' none");
    }

    @Test
    void shouldSplitTheClinicalTextAsItIsSent_whenLineBreaksPrecedeTheFirst400Characters() {
        String first = "FAKE line one." + " " + "A".repeat(385);
        form.setW_clinicinfo(first.replace(". ", ".\r\n") + "CONTINUED\r\nEND");

        assertThat(submission.Line6("1", claim, form).substring(BODY)).isEqualTo(first);
        assertThat(field(submission.Line8("1", claim, form), 0, 400)).isEqualTo("CONTINUED END");
    }

    @Test
    void shouldSendNoDuration_whenNoneWasChosen() {
        assertThat(field(submission.Line2("1", claim, form), 34, 1)).isEmpty();

        form.setW_duration(9);
        assertThat(field(submission.Line2("1", claim, form), 34, 1)).isEqualTo("9");
    }

    @ParameterizedTest
    @CsvSource(value = {"N,C,''", "NULL,C,''", "Y,C,C", "Y,O,O", "Y,NULL,''"}, nullValues = "NULL")
    void shouldSendTheRehabType_onlyWhenRehabIsYes(String rehab, String type, String sent) {
        form.setW_rehab(rehab);
        form.setW_rehabtype(type);

        assertThat(field(submission.Line2("1", claim, form), 14, 1)).isEqualTo(sent);
    }

    @Test
    void shouldStripWhitespaceFromPostalCode_whenBuildingLine2() {
        form.setW_postal(" V0V 0V0 ");

        assertThat(field(submission.Line2("1", claim, form), 237, 6)).isEqualTo("V0V0V0");
    }
}
