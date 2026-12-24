/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.phone.PhoneField.Store;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck.Count;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck.Result;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The parts of the shape check that need no database; the SQL is in the MariaDB test. */
@Tag("unit")
@DisplayName("PhoneStorageCheck")
class PhoneStorageCheckUnitTest {

    @Test
    void shouldNameKeyColumn_forEveryKeyValueContactTable() {
        for (PhoneField field : PhoneFields.contact()) {
            if (field.store() == Store.KEY_VALUE) {
                assertThat(PhoneStorageCheck.keyColumn(field.table())).as(field.table()).isNotBlank();
            }
        }
    }

    @Test
    void shouldTestEachValue_byItsFieldsStoredShape() {
        PhoneField phone = PhoneFields.find("demographic", "phone").orElseThrow();
        PhoneField extension = PhoneFields.find("demographicExt", "hPhoneExt").orElseThrow();
        assertThat(PhoneStorageCheck.notStoredValue("+16045551234;ext=22", phone)).isFalse();
        assertThat(PhoneStorageCheck.notStoredValue("+16045551234 ", phone)).isTrue();
        assertThat(PhoneStorageCheck.notStoredValue("+16045551234;EXT=22", phone)).isTrue();
        assertThat(PhoneStorageCheck.notStoredValue("  ", phone)).isFalse();
        assertThat(PhoneStorageCheck.notStoredValue(null, phone)).isFalse();
        assertThat(PhoneStorageCheck.notStoredValue("\t", phone)).isFalse();
        assertThat(PhoneStorageCheck.notStoredValue("+16045551234\n", phone)).isTrue();
        assertThat(PhoneStorageCheck.notStoredValue("+16045551234\r", phone)).isTrue();
        assertThat(PhoneStorageCheck.notStoredValue("22\n", extension)).isTrue();
        assertThat(PhoneStorageCheck.notStoredValue("22", extension)).isFalse();
        assertThat(PhoneStorageCheck.notStoredValue("x22", extension)).isTrue();
    }

    @Test
    void shouldReadTagTextAndListEntries_asTheFormsShowThem() {
        assertThat(PhoneStorageCheck.tagText("<a>1</a><xml_p_fax>604-555-0101</xml_p_fax>", "xml_p_fax"))
                .isEqualTo("604-555-0101");
        assertThat(PhoneStorageCheck.tagText("<xml_p_fax>unclosed", "xml_p_fax")).isNull();
        assertThat(PhoneStorageCheck.tagText("</xml_p_fax><xml_p_fax>", "xml_p_fax")).isNull();
    }

    @Test
    void shouldAnchorAtTheAbsoluteEnd_forMariaDbPatterns() {
        assertThat(PhoneStorageCheck.anchored("[0-9]{1,10}")).isEqualTo("^[0-9]{1,10}\\z");
    }

    @Test
    void shouldAddUpEveryField_forTotal() {
        Result result = new Result(List.of(new Count("demographic", "phone", 2), new Count("site", "fax", 3)),
                List.of(new Count("program", "fax", 0)));
        assertThat(result.total()).isEqualTo(5);
    }
}
