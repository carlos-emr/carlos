// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors.
import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFields;

/** Emit the actual Java field registry for the OSCAR 19 manifest, without a Maven build. */
public final class PhoneConversionFields {
    private static void emit(String section, String table, String name) {
        System.out.println(section + "\t" + table + "\t" + name);
    }

    public static void main(String[] args) {
        for (PhoneField field : PhoneFields.all()) {
            if (field.category() == PhoneField.Category.SETTING
                    && field.store() == PhoneField.Store.KEY_VALUE) {
                emit("added_row_keys", field.table(), field.key());
            }
        }
        for (PhoneField field : PhoneFields.contact()) {
            switch (field.store()) {
                case COLUMN -> emit("contact_columns", field.table(), field.column());
                case KEY_VALUE -> emit("contact_keys", field.table(), field.key());
                case XML_TAG, DELIMITED_LIST -> emit("whole_columns", field.table(), field.column());
            }
            if (field.notesKey() != null) {
                emit("notes_keys", field.notesTable(), field.notesKey());
                emit("added_row_keys", field.notesTable(), field.notesKey());
            } else if (field.notesColumn() != null) {
                emit("notes_columns", field.notesTable(), field.notesColumn());
            }
        }
    }
}
