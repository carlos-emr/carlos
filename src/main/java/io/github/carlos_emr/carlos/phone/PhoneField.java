/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import java.util.List;
import java.util.Objects;

/**
 * One phone-like place in the schema and what it is: a contact field that is converted and
 * enforced, a record kept as written, free text, a setting, a protocol value, or a column whose
 * name merely looks like a phone. {@link PhoneFields} holds the one list of them.
 *
 * <p>Where a value sits is given by {@code table} and {@code column}, and, for a value inside
 * that column, by {@code key} (a key/value row: {@code demographicExt.key_val},
 * {@code property.name}) or {@code xmlTag} (a tag inside {@code provider.comments}).
 *
 * @param table the table, spelled as the schema contract spells it
 * @param column the column; for a key/value or XML store, the column that holds the value
 * @param key the key of a {@link Store#KEY_VALUE} row; otherwise null
 * @param xmlTag the tag of an {@link Store#XML_TAG} value; otherwise null
 * @param category what the place is
 * @param kind how a value is read; required for {@link Category#CONTACT} and
 *        {@link Category#PROTOCOL}, given for a record that copies a number, otherwise null
 * @param store how the value is held
 * @param notesTable where text moved out of this contact field goes (with {@code notesColumn}
 *        and, for the patient's phone comment, {@code notesKey}); null when the record has no
 *        notes field
 * @param notesColumn see {@code notesTable}
 * @param notesKey see {@code notesTable}
 * @param label the name of the field in a notes line and on the review page
 *        ({@code Home phone}, {@code Fax}); required for a contact field
 * @param filledFromContact for a record: whether CARLOS fills it with the readable form of a
 *        contact field, which then needs a column at least 40 wide
 * @param entityClasses the fully qualified JPA entity classes that map the column
 * @param formControls {@code "<jsp path>#<input name>"} of the form controls bound to a contact
 *        field
 */
public record PhoneField(String table, String column, String key, String xmlTag, Category category,
                         PhoneFieldKind kind, Store store, String notesTable, String notesColumn,
                         String notesKey, String label, boolean filledFromContact,
                         List<String> entityClasses, List<String> formControls) {

    /** What a phone-like place is, and so what the conversion and the checks do with it. */
    public enum Category {
        /** The current number someone would dial or fax. Converted and enforced. */
        CONTACT,
        /** A copy of a number as it was at a moment. Never rewritten; shown as stored. */
        RECORD,
        /** Text that may mention a number. Not converted and not checked. */
        FREE_TEXT,
        /** A setting stored beside the numbers that is not a number ({@code phone_preference}). */
        SETTING,
        /** A number in the exact form an outside provider's API requires. */
        PROTOCOL,
        /** A column whose name matches the phone-like pattern but that holds no number. */
        NOT_A_PHONE
    }

    /** How the value is held. */
    public enum Store {
        /** The whole column is the value. */
        COLUMN,
        /** The value column of a key/value row with the given key. */
        KEY_VALUE,
        /** The text of an XML tag inside a text column. */
        XML_TAG,
        /** Each {@code |}-separated entry of a text column. */
        DELIMITED_LIST
    }

    /** Checks the shape every entry of the list must have, and copies the lists. */
    public PhoneField {
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(column, "column");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(store, "store");
        entityClasses = List.copyOf(entityClasses);
        formControls = List.copyOf(formControls);
        if ((store == Store.KEY_VALUE) != (key != null)) {
            throw new IllegalArgumentException("a key is given exactly for a key/value store: " + table + "." + column);
        }
        if ((store == Store.XML_TAG) != (xmlTag != null)) {
            throw new IllegalArgumentException("a tag is given exactly for an XML store: " + table + "." + column);
        }
        if ((category == Category.CONTACT || category == Category.PROTOCOL) && kind == null) {
            throw new IllegalArgumentException("a contact or protocol field has a kind: " + table + "." + column);
        }
        if (category == Category.CONTACT && label == null) {
            throw new IllegalArgumentException("a contact field has a label: " + table + "." + column);
        }
        if ((notesTable == null) != (notesColumn == null) || (notesKey != null && notesTable == null)) {
            throw new IllegalArgumentException("an incomplete notes target: " + table + "." + column);
        }
        if (notesTable != null && category != Category.CONTACT) {
            throw new IllegalArgumentException("only a contact field has a notes target: " + table + "." + column);
        }
        if (filledFromContact && category != Category.RECORD) {
            throw new IllegalArgumentException("only a record is filled from a contact field: " + table + "." + column);
        }
    }
}
