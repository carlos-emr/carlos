/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.phone.PhoneFormValidator.NewPatientHomeSource;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class PhoneFormValidatorUnitTest {
    private static final PhoneField HOME = PhoneFields.find("demographic", "phone").orElseThrow();
    private static final PhoneField WORK = PhoneFields.find("demographic", "phone2").orElseThrow();
    private static final PhoneField EXT = PhoneFields.find("demographicExt", "hPhoneExt").orElseThrow();
    private static final String STORED = "+16045550123";
    private static final String READABLE = "604-555-0123";

    private static PhoneFormValue home(String shown, String posted) {
        return new PhoneFormValue(HOME, "home", true, shown, posted, null, null, null, "home", false);
    }

    private static PhoneFormResult check(PhoneFormValue... values) {
        return PhoneFormValidator.check(List.of(values), PhoneRoute.FORM, "Phone comment");
    }

    private static PhoneFormValue paired(String posted, String extShown, String extPosted) {
        return new PhoneFormValue(HOME, "home", true, null, posted, "ext", extShown, extPosted, "home", false);
    }

    @Test
    void shouldStoreNothing_whenNothingWasChanged() {
        for (String legacy : List.of("unlisted", "604-555-0123 (note)", "n/a", "604=555-0123", "905-", "604")) {
            PhoneFormResult result = check(home(legacy, " " + legacy + " "));
            assertThat(result.refused()).isFalse();
            assertThat(result.toStore()).isEmpty();
            assertThat(result.serverFixes()).isEmpty();
        }
        assertThat(check(home(STORED, READABLE)).toStore()).isEmpty();
        assertThat(check(home(READABLE, "(604) 555-0123")).toStore()).isEmpty();
        assertThat(check(home(null, "n/a")).toStore()).isEmpty();
    }

    @Test
    void shouldSkipAnInput_theRequestDoesNotCarry() {
        var value = new PhoneFormValue(HOME, "home", false, "legacy", null, "ext", "legacy", null, "home", true);
        PhoneFormResult result = check(value);
        assertThat(result.toStore()).isEmpty();
        assertThat(result.errors()).isEmpty();
        assertThat(result.preferred()).isNull();
        assertThat(check(paired("604-555-0123 x22", "99", null)).errors())
                .containsEntry("home", "phone.error.extensionConflict");
        assertThat(check(paired("604-555-0123 x22", "22", null)).toStore())
                .containsExactlyEntriesOf(Map.of("home", STORED));
        assertThat(check(paired("604-555-0123 x22", "", null)).toStore())
                .containsExactlyEntriesOf(Map.of("home", STORED + ";ext=22"));
    }

    @Test
    void shouldClear_whenAFieldHoldingLegacyTextIsEmptied() {
        assertThat(check(home("unlisted", "")).toStore()).containsExactlyEntriesOf(Map.of("home", ""));
        assertThat(check(home("n/a", "")).toStore()).containsEntry("home", "");
    }

    @Test
    void shouldCheckEveryValue_beforeAnyIsAccepted() {
        var work = new PhoneFormValue(WORK, "work", true, null, "555-0123", "ext", null, "after 5pm", "work", false);
        var result = check(home("", "604=555-0123*"), work);
        assertThat(result.refused()).isTrue();
        assertThat(result.errors()).containsOnlyKeys("work", "ext");
        assertThat(result.toStore()).isEmpty();
        assertThat(result.serverFixes()).isEmpty();
        assertThat(result.preferred()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "555-0123,areaCodeNeeded", "604,digitCount", "604-555-012,digitCount", "6040-555-0123,digitCount",
            "9-604-555-0123,digitCount", "250-778-555-0123,digitCount", "905-416-555-0123,digitCount",
            "604-555-0123 (note),noteBesideNumber", "604-555-0123 (22),noteBesideNumber",
            "604-555 CELL,noteBesideNumber", "(250) 604-555-0123,noteBesideNumber",
            "604-555-0123 or 778-555-0100,moreThanOneNumber", "604-555-0123 7785550100,moreThanOneNumber",
            "unlisted!,notANumber"})
    void shouldRefuseWithTheSpecsMessage_forEachFlaggedExample(String posted, String reason) {
        var value = home(null, posted);
        var result = check(value);
        assertThat(result.errors()).containsExactlyEntriesOf(Map.of("home", "phone.error." + reason));
        if (reason.equals("noteBesideNumber")) {
            assertThat(result.errorArguments().get("home")).containsExactly("Phone comment");
            var noNotes = PhoneFormValidator.check(List.of(value), PhoneRoute.FORM, null);
            assertThat(noNotes.errors()).containsEntry("home", "phone.error.noteNoNotesBox");
            assertThat(noNotes.errorArguments()).isEmpty();
        } else if (reason.equals("digitCount")) {
            assertThat(result.errorArguments().get("home")).containsExactly((int) posted.chars().filter(Character::isDigit).count());
        }
    }

    @Test
    void shouldMoveAnInlineExtension_toAnEmptyOrAgreeingExtBox() {
        for (String ext : List.of("", "22", "x22")) {
            assertThat(check(paired("604-555-0123 x22", "", ext)).toStore())
                    .containsExactlyInAnyOrderEntriesOf(Map.of("home", STORED, "ext", "22"));
        }
        assertThat(check(paired("604-555-0123 x22", "22", "22")).toStore()).containsOnlyKeys("home");
        assertThat(check(paired("604-555-0123 x22", "22", "")).toStore()).containsOnlyKeys("home");
        var conflict = check(paired("604-555-0123 x22", "201", "201"));
        assertThat(conflict.errors()).containsEntry("home", "phone.error.extensionConflict");
        assertThat(conflict.toStore()).isEmpty();

        String foreign = "+44 20 7946 0123 ext. 22";
        assertThat(check(paired(foreign, "33", "33")).errors()).containsEntry("home", "phone.error.extensionConflict");
        assertThat(check(paired(foreign, "33", "22")).toStore())
                .containsExactlyInAnyOrderEntriesOf(Map.of("home", "+442079460123", "ext", "22"));
        assertThat(check(paired("+999 555 0123 ext. 22", "22", "22")).errors())
                .containsEntry("home", "phone.error.notANumber");
    }

    @Test
    void shouldCheckSeparateExtensions_evenWhenTheNumberIsUnchangedOrOmitted() {
        var value = new PhoneFormValue(HOME, "home", false, READABLE, null, "ext", null, "loc 022", "home", false);
        var result = check(value);
        assertThat(result.toStore()).containsExactlyEntriesOf(Map.of("ext", "022"));
        assertThat(result.serverFixes()).containsExactly(
                new PhoneOriginalRow(null, "form", "typo-fixed", "demographicExt", "hPhoneExt", null,
                        "loc 022", "022", "B", null));
        for (String text : List.of("after 5pm", "6045550123")) {
            assertThat(check(paired(null, null, text)).errors()).containsEntry("ext", "phone.error.extensionNotDigits");
        }
        var ext = new PhoneFormValue(EXT, "ext", true, null, "x003", null, null, null, null, false);
        assertThat(check(ext).toStore()).containsExactlyEntriesOf(Map.of("ext", "003"));
        assertThat(check(paired(READABLE, "unreadable", "unreadable")).errors()).isEmpty();
    }

    @Test
    void shouldSetThePreference_fromATypedStar() {
        var work = new PhoneFormValue(WORK, "work", true, READABLE, READABLE, null, null, null, "work", true);
        assertThat(check(home(READABLE, READABLE + "*"), work).preferred()).isEqualTo("home");
        var starred = new PhoneFormValue(WORK, "work", true, "", "*" + READABLE, null, null, null, "work", false);
        var result = check(home(null, READABLE + "*"), starred);
        assertThat(result.errors()).containsValue("phone.error.twoPreferred");
        assertThat(result.preferred()).isNull();
        assertThat(result.toStore()).isEmpty();
    }

    @Test
    void shouldClearAnUntickedPreference_onlyWithEveryPatientControlPresent() {
        var work = new PhoneFormValue(WORK, "work", true, READABLE, READABLE, null, null, null, "work", false);
        var cell = new PhoneFormValue(PhoneFields.find("demographicExt", "demo_cell").orElseThrow(), "cell", true,
                "", "", null, null, null, "cell", false);
        assertThat(check(home(READABLE, READABLE), work, cell).preferred()).isEqualTo("");
        assertThat(check(home(READABLE, READABLE), cell).preferred()).isNull();
    }

    @Test
    void shouldRefuseAmbiguousTicks_whenTwoNumbersAreTicked() {
        var home = new PhoneFormValue(HOME, "home", true, "", READABLE, null, null, null, "home", true);
        var work = new PhoneFormValue(WORK, "work", true, "", READABLE, null, null, null, "work", true);
        assertThat(check(home, work).errors()).containsValue("phone.error.twoPreferred");
    }

    @Test
    void shouldNotAssignAPreference_toAnUncallableLegacyValue() {
        var value = new PhoneFormValue(HOME, "home", true, "old desk", "old desk",
                null, null, null, "home", true);
        var checked = check(value);
        assertThat(checked.refused()).isFalse();
        assertThat(checked.preferred()).isEmpty();
        assertThat(checked.toStore()).isEmpty();
    }

    @Test
    void shouldRemoveThePreference_whenItsNumberIsEmptied() {
        var value = new PhoneFormValue(HOME, "home", true, STORED, "none", null, null, null, "home", true);
        assertThat(check(value).preferred()).isEqualTo("");
    }

    @Test
    void shouldRecordAServerFix_onlyWhenTheServerMadeIt() {
        var fixed = check(paired(" 604=555-0123 x22* ", "", ""));
        assertThat(fixed.toStore()).containsEntry("home", STORED);
        assertThat(fixed.serverFixes()).containsExactly(new PhoneOriginalRow(null, "form", "typo-fixed",
                "demographic", "phone", null, " 604=555-0123 x22* ", STORED, "A", "{\"markedPreferred\":true}"));
        assertThat(check(home(null, READABLE)).serverFixes()).isEmpty();
        assertThat(check(home(null, "(604) 555-0123")).serverFixes()).isEmpty();
    }

    @Test
    void shouldIdentifyThePhysicalColumn_whenAFormNameIsAnAlias() {
        var contactWork = PhoneFields.find("Contact", "workPhone").orElseThrow();
        var value = new PhoneFormValue(contactWork, "work", true, "", READABLE, "ext", "", "(x22)", null, false);
        assertThat(check(value).serverFixes()).containsExactly(new PhoneOriginalRow(null, "form", "typo-fixed",
                "Contact", "workPhoneExtension", null, "(x22)", "22", "B", null));
        var cell = PhoneFields.find("demographicExt", "demo_cell").orElseThrow();
        var cellValue = new PhoneFormValue(cell, "cell", true, "", "604=555-0123", null, null, null, "cell", false);
        assertThat(check(cellValue).serverFixes().getFirst().field()).isEqualTo("demo_cell");
        var pager = PhoneFields.find("provider", "xml_p_pager").orElseThrow();
        var pagerValue = new PhoneFormValue(pager, "pager", true, "", "604=555-0123", null, null, null, null, false);
        var fragment = check(pagerValue).serverFixes().getFirst();
        assertThat(fragment.field()).isEqualTo("comments");
        assertThat(fragment.detailJson()).contains("xml_p_pager", "pager");
    }

    @ParameterizedTest
    @ValueSource(strings = {"905-", "604"})
    void shouldSaveThePrefillAsEmpty_onTheAddPatientForm(String prefix) {
        var untouched = PhoneFormValidator.checkNewPatient(List.of(home(prefix, prefix)), "Phone comment", NewPatientHomeSource.CLINIC_DEFAULT);
        assertThat(untouched.toStore()).containsExactlyEntriesOf(Map.of("home", ""));
        assertThat(untouched.errors()).isEmpty();
        var changed = PhoneFormValidator.checkNewPatient(List.of(home(prefix, "905-416-555-0123")), null, NewPatientHomeSource.CLINIC_DEFAULT);
        assertThat(changed.errors()).containsEntry("home", "phone.error.digitCount");
        assertThat(changed.errorArguments().get("home")).containsExactly(13);
        assertThat(changed.toStore()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLeaveAnUnchangedLegacyExtensionAlone_forStandaloneAndPairedControls(boolean standalone) {
        String shown = STORED;
        var posted = standalone
                ? new PhoneFormValue(EXT, "ext", true, shown, shown, null, null, null, null, false)
                : paired("", shown, shown);
        assertThat(check(posted).errors()).isEmpty();
        assertThat(check(posted).toStore()).isEmpty();
        var changed = standalone
                ? new PhoneFormValue(EXT, "ext", true, shown, READABLE, null, null, null, null, false)
                : paired("", shown, READABLE);
        assertThat(check(changed).errors()).containsEntry("ext", "phone.error.extensionNotDigits");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepAgreeingLegacyExtensionBytes_whenTheCompanionIsUnchangedOrOmitted(boolean present) {
        var shown = "loc 022";
        var posted = present ? shown : null;
        var result = check(paired(READABLE + " x022", shown, posted));
        assertThat(result.errors()).isEmpty();
        assertThat(result.toStore()).containsExactlyEntriesOf(Map.of("home", STORED));
        assertThat(result.serverFixes()).isEmpty();
        var conflict = check(paired(READABLE + " x22", shown, posted));
        assertThat(conflict.errors()).containsEntry("home", "phone.error.extensionConflict");
        assertThat(conflict.toStore()).isEmpty();
    }

    @Test
    void shouldSkipAnEmptyFormReading_whenThePatientHasNoCellNumber() {
        var cell = PhoneFields.find("demographicExt", "demo_cell").orElseThrow();
        for (String shown : new String[]{null, ""}) {
            var field = new PhoneFormValue(cell, "cell", true, shown, "*", null, null, null, "cell", false);
            var result = check(field);
            assertThat(result.toStore()).isEmpty();
            assertThat(result.errors()).isEmpty();
            assertThat(result.preferred()).isNull();
            assertThat(result.serverFixes()).isEmpty();
        }
        assertThat(check(home(READABLE, "*")).toStore()).containsEntry("home", "");
    }

    @Test
    void shouldValidateLabSuppliedHomePhone_whenItWasShownOnANewPatientForm() {
        var lab = PhoneFormValidator.checkNewPatient(List.of(home(READABLE, READABLE)), null, NewPatientHomeSource.LAB_SUPPLIED);
        assertThat(lab.toStore()).containsExactlyEntriesOf(Map.of("home", STORED));
        assertThat(lab.errors()).isEmpty();
        var invalid = PhoneFormValidator.checkNewPatient(List.of(home("unlisted!", "unlisted!")), null, NewPatientHomeSource.LAB_SUPPLIED);
        assertThat(invalid.errors()).containsEntry("home", "phone.error.notANumber");
        assertThat(invalid.toStore()).isEmpty();
        var prefixLike = PhoneFormValidator.checkNewPatient(List.of(home("604", "604")), null,
                NewPatientHomeSource.LAB_SUPPLIED);
        assertThat(prefixLike.errors()).containsEntry("home", "phone.error.digitCount");
        assertThat(prefixLike.toStore()).isEmpty();
    }
    @Test
    void shouldRefuseDifferentCompanionExtension_whenTheNumberItselfDidNotChange() {
        String shown = READABLE + " ext. 22";
        for (boolean posted : List.of(true, false)) {
            var value = new PhoneFormValue(HOME, "home", posted, STORED + ";ext=22",
                    posted ? shown : null, "ext", "", "33", "home", false);
            var refused = check(value);
            assertThat(refused.errors()).containsEntry("ext", "phone.error.extensionConflict");
            assertThat(refused.toStore()).isEmpty();
        }
    }

    @Test
    void shouldLeaveLegacyValuesAlone_whenSingleLineInputsRemoveLineBreaks() {
        for (String legacy : List.of("604\n5550123", "call\rmom", "call\r\nmom")) {
            var result = check(home(legacy, legacy.replace("\r", "").replace("\n", "")));
            assertThat(result.refused()).isFalse();
            assertThat(result.toStore()).isEmpty();
        }
        assertThat(check(home("604\n5550123", "6045550124")).toStore()).containsEntry("home", "+16045550124");
        var field = new PhoneFormValue(HOME, "home", true, READABLE, READABLE, "ext", "1\r\n2", "12", "home", false);
        assertThat(check(field).toStore()).isEmpty();
    }
}
