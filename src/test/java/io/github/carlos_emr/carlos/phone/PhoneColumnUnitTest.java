/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@Tag("unit")
@DisplayName("PhoneColumn")
class PhoneColumnUnitTest {

    private static final PhoneFieldKind PHONE = PhoneFieldKind.PHONE;

    @Test
    void shouldKeepCurrent_whenTypedIsWhatWasShown() {
        String current = new String("+16045551234;ext=22");
        assertThat(PhoneColumn.assign(current, "604-555-1234 ext. 22", PHONE)).isSameAs(current);
        assertThat(PhoneColumn.assign(current, "(604) 555-1234 x22", PHONE)).isSameAs(current);
        assertThat(PhoneColumn.unchanged(current, "604-555-1234 ext. 22", PHONE)).isTrue();
    }

    @Test
    void shouldKeepUnreadableText_whenBrowserChangedOnlyItsSpaces() {
        String current = new String("604-555  1234 (mom)");
        assertThat(PhoneColumn.assign(current, " 604-555 1234 (mom)\r\n", PHONE)).isSameAs(current);
    }

    @Test
    void shouldStoreWhatTodaysSetterStores_whenNothingStoredAndNothingTyped() {
        for (String current : new String[] {null, ""}) {
            for (String typed : new String[] {"", "  ", "n/a"}) {
                assertThat(PhoneColumn.assign(current, typed, PHONE)).as("%s over %s", typed, current).isEqualTo("");
            }
            assertThat(PhoneColumn.assign(current, null, PHONE)).as("null over %s", current).isNull();
        }
    }

    @Test
    void shouldStoreEmpty_whenPlaceholderReplacesAValue() {
        assertThat(PhoneColumn.assign("+16045551234", "n/a", PHONE)).isEqualTo("");
        assertThat(PhoneColumn.assign("+16045551234", "", PHONE)).isEqualTo("");
    }

    @ParameterizedTest
    @EnumSource(value = PhoneFieldKind.class, names = {"PHONE", "EXTENSION"})
    void shouldKeepStoredWhitespace_whenTheShownValueIsPostedBack(PhoneFieldKind kind) {
        String current = new String(" \t\r\n ");
        String shown = kind == PhoneFieldKind.EXTENSION ? current : PhoneColumn.shown(current);

        assertThat(PhoneColumn.assign(current, shown, kind)).isSameAs(current);
        assertThat(PhoneColumn.assign(current, "", kind)).isSameAs(current);
    }

    @ParameterizedTest
    @EnumSource(value = PhoneFieldKind.class, names = {"PHONE", "EXTENSION"})
    void shouldEmptyTheField_whenPlaceholderReplacesStoredWhitespace(PhoneFieldKind kind) {
        assertThat(PhoneColumn.unchanged(" \t ", "n/a", kind)).isFalse();
        assertThat(PhoneColumn.assign(" \t ", "n/a", kind)).isEmpty();
        assertThat(PhoneColumn.assign(" \t ", null, kind)).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = PhoneFieldKind.class, names = {"PHONE", "EXTENSION"})
    void shouldEmptyTheField_whenWhitespaceReplacesANumber(PhoneFieldKind kind) {
        String current = kind == PhoneFieldKind.EXTENSION ? "22" : "+16045550123";

        assertThat(PhoneColumn.assign(current, " \t\r\n ", kind)).isEmpty();
    }

    @Test
    void shouldKeepTypedText_whenItCannotBeRead() {
        String typed = "604-555-1234 (mom)";
        assertThat(PhoneColumn.assign(null, typed, PHONE)).isSameAs(typed);
        assertThat(PhoneColumn.assign("", typed, PHONE)).isSameAs(typed);
    }

    @Test
    void shouldReadExtensionWithoutFix_forExtensionField() {
        assertThat(PhoneColumn.assignExtension(null, "x22")).isEqualTo("22");
        assertThat(PhoneColumn.assignExtension("", "ext. 22")).isEqualTo("22");
        assertThat(PhoneColumn.assignExtension("", "after 5pm")).isEqualTo("after 5pm");
        String current = new String("22");
        assertThat(PhoneColumn.assignExtension(current, "x22")).isSameAs(current);
        assertThat(PhoneColumn.assignExtension(null, null)).isNull();
        assertThat(PhoneColumn.assignExtension("", "n/a")).isEqualTo("");
    }

    @Test
    void shouldShowReadableForm_forStoredValue() {
        assertThat(PhoneColumn.shown(null)).isNull();
        assertThat(PhoneColumn.shown("")).isEqualTo("");
        assertThat(PhoneColumn.shown("+16045551234;ext=22")).isEqualTo("604-555-1234 ext. 22");
        assertThat(PhoneColumn.shown("604-555-1234 (mom)")).isEqualTo("604-555-1234 (mom)");
        assertThat(PhoneColumn.number("+16045551234").e164()).isEqualTo("+16045551234");
        assertThat(PhoneColumn.number(null).isEmpty()).isTrue();
    }

    @Test
    void shouldCompareTheRawExtension_whenItsLegacyTextHasTheShapeOfAStoredPhone() {
        String current = new String("+16045550123");
        assertThat(PhoneColumn.unchanged(current, " " + current + "\r\n", PhoneFieldKind.EXTENSION)).isTrue();
        assertThat(PhoneColumn.assignExtension(current, current)).isSameAs(current);
        assertThat(PhoneColumn.unchanged(current, "604-555-0123", PhoneFieldKind.EXTENSION)).isFalse();
        assertThat(PhoneColumn.assignExtension(current, "604-555-0123")).isEqualTo("604-555-0123");
        assertThat(PhoneColumn.unchanged(current, "604-555-0123", PhoneFieldKind.PHONE)).isTrue();
    }
}
