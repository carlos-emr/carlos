/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Checks all submitted contact controls before a form writer changes any record. */
public final class PhoneFormValidator {
    private final Map<String, String> toStore = new LinkedHashMap<>();
    private final Map<String, String> errors = new LinkedHashMap<>();
    private final Map<String, Object[]> arguments = new LinkedHashMap<>();
    private final List<PhoneOriginalRow> fixes = new ArrayList<>();
    private final Set<String> preferenceControls = new HashSet<>();
    private final List<PhoneFormValue> ticks = new ArrayList<>();
    private final List<PhoneFormValue> stars = new ArrayList<>();
    private final String notesBoxLabel;
    private final boolean newPatient;
    private String tickedPreference;

    private PhoneFormValidator(String notesBoxLabel, boolean newPatient) {
        this.notesBoxLabel = notesBoxLabel;
        this.newPatient = newPatient;
    }

    /** Check a form against what was shown. Only an interactive form refuses changed input. */
    public static PhoneFormResult check(List<PhoneFormValue> values, PhoneRoute route, String notesBoxLabel) {
        if (route != PhoneRoute.FORM) {
            throw new IllegalArgumentException("An interactive form requires the form route");
        }
        return new PhoneFormValidator(notesBoxLabel, false).validate(values);
    }

    /** Check a new patient form whose home number was prefilled from the clinic's settings. */
    public static PhoneFormResult checkNewPatient(List<PhoneFormValue> values, String notesBoxLabel) {
        return new PhoneFormValidator(notesBoxLabel, true).validate(values);
    }

    private PhoneFormResult validate(List<PhoneFormValue> values) {
        for (PhoneFormValue value : values) {
            checkValue(value);
        }
        return new PhoneFormResult(toStore, errors, arguments, preference(), fixes);
    }

    private void checkValue(PhoneFormValue value) {
        PhoneField field = value.field();
        if (field.kind() == PhoneFieldKind.EXTENSION) {
            if (value.present()) {
                checkExtension(field, value.inputName(), value.shown(), value.posted());
            }
            return;
        }

        boolean hasExt = value.extensionInputName() != null;
        if (hasExt && value.extensionPosted() != null
                && !PhoneColumn.unchanged(value.extensionShown(), value.extensionPosted(), PhoneFieldKind.EXTENSION)) {
            checkExtension(companionField(field), value.extensionInputName(), value.extensionShown(), value.extensionPosted());
        }
        if (!value.present()) {
            return;
        }
        boolean unchanged = PhoneColumn.unchanged(value.shown(), value.posted(), field.kind());
        if (newPatient && unchanged && field.table().equals("demographic") && field.column().equals("phone")
                && value.shown() != null && !value.shown().isBlank()) {
            toStore.put(value.inputName(), "");
        } else if (!unchanged) {
            checkNumber(value);
        }
        if (value.preferredName() != null) {
            preferenceControls.add(value.preferredName());
            if (value.preferredTicked()) {
                ticks.add(value);
                String effective = toStore.getOrDefault(value.inputName(), value.shown());
                PhoneReading reading = PhoneNumberParser.read(effective, PhoneReadContext.of(field.kind(), PhoneRoute.FORM));
                tickedPreference = reading.outcome() == PhoneReading.Outcome.EMPTY ? "" : value.preferredName();
            }
        }
    }

    private void checkNumber(PhoneFormValue value) {
        PhoneReading reading = PhoneNumberParser.read(value.posted(), PhoneReadContext.of(value.field().kind(), PhoneRoute.FORM));
        if (reading.outcome() == PhoneReading.Outcome.REFUSED) {
            numberError(value.inputName(), reading);
            return;
        }
        PhoneNumber number = reading.number();
        if (reading.markedPreferred() && value.preferredName() != null) {
            stars.add(value);
        }
        if (!number.extension().isEmpty() && value.extensionInputName() != null) {
            number = splitExtension(value, number);
        }
        toStore.put(value.inputName(), number.stored());
        recordFix(value.field(), value.inputName(), value.posted(), number.stored(), reading.fix(), reading.markedPreferred());
    }

    private PhoneNumber splitExtension(PhoneFormValue value, PhoneNumber number) {
        String typed = value.extensionPosted();
        boolean extChanged = typed != null && !PhoneColumn.unchanged(value.extensionShown(), typed, PhoneFieldKind.EXTENSION);
        ExtensionReading ext = PhoneNumberParser.readExtension(typed == null ? value.extensionShown() : typed,
                extChanged ? PhoneRoute.FORM : PhoneRoute.SETTER);
        if (ext.outcome() == PhoneReading.Outcome.REFUSED
                || (ext.outcome() == PhoneReading.Outcome.NUMBER && !ext.digits().equals(number.extension()))) {
            errors.put(value.inputName(), PhoneRefusal.EXTENSION_CONFLICT.messageKey());
            return number;
        }
        if (typed == null && ext.outcome() == PhoneReading.Outcome.EMPTY) {
            // No editable destination in this request. The number can carry its own extension.
            return number;
        }
        if (typed != null && ext.outcome() == PhoneReading.Outcome.EMPTY) {
            if (PhoneColumn.unchanged(value.extensionShown(), number.extension(), PhoneFieldKind.EXTENSION)) {
                toStore.remove(value.extensionInputName());
            } else {
                toStore.put(value.extensionInputName(), number.extension());
            }
        }
        return number.withoutExtension();
    }

    private void checkExtension(PhoneField field, String name, String shown, String posted) {
        if (PhoneColumn.unchanged(shown, posted, PhoneFieldKind.EXTENSION)) {
            return;
        }
        ExtensionReading reading = PhoneNumberParser.readExtension(posted, PhoneRoute.FORM);
        if (reading.outcome() == PhoneReading.Outcome.REFUSED) {
            errors.put(name, PhoneRefusal.EXTENSION_NOT_DIGITS.messageKey());
        } else {
            toStore.put(name, reading.digits());
            recordFix(field, name, posted, reading.digits(), reading.fix(), false);
        }
    }

    /** These are the three separate extension fields in the schema, independent of the page's input names. */
    private static PhoneField companionField(PhoneField number) {
        if (number.table().equals("demographic")) {
            if (number.column().equals("phone")) {
                return PhoneFields.find("demographicExt", "hPhoneExt").orElseThrow();
            }
            if (number.column().equals("phone2")) {
                return PhoneFields.find("demographicExt", "wPhoneExt").orElseThrow();
            }
        }
        if (number.table().equals("Contact") && number.column().equals("workPhone")) {
            return PhoneFields.find("Contact", "workPhoneExtension").orElseThrow();
        }
        throw new IllegalArgumentException("No separate extension field for this number");
    }

    private void numberError(String name, PhoneReading reading) {
        PhoneRefusal reason = reading.refusal();
        String key = reason.messageKey();
        if (reason == PhoneRefusal.DIGIT_COUNT) {
            arguments.put(name, new Object[]{reading.digitCount()});
        } else if (reason == PhoneRefusal.NOTE_BESIDE_NUMBER) {
            if (notesBoxLabel == null) {
                key = "phone.error.noteNoNotesBox";
            } else {
                arguments.put(name, new Object[]{notesBoxLabel});
            }
        }
        errors.put(name, key);
    }

    private String preference() {
        List<PhoneFormValue> choices = stars.isEmpty() ? ticks : stars;
        if (choices.size() > 1) {
            for (PhoneFormValue choice : choices) {
                errors.put(choice.inputName(), PhoneRefusal.TWO_PREFERRED.messageKey());
            }
            return null;
        }
        if (!stars.isEmpty()) {
            return stars.getFirst().preferredName();
        }
        if (!ticks.isEmpty()) {
            return tickedPreference;
        }
        return preferenceControls.containsAll(Set.of("home", "work", "cell")) ? "" : null;
    }

    private void recordFix(PhoneField field, String inputName, String posted, String stored, PhoneFix fix, boolean marked) {
        if (fix == null) {
            return;
        }
        ObjectNode detail = JsonNodeFactory.instance.objectNode();
        if (marked) {
            detail.put("markedPreferred", true);
        }
        if (field.store() == PhoneField.Store.XML_TAG || field.store() == PhoneField.Store.DELIMITED_LIST) {
            // The owning writer knows the whole column and coalesces its fixed fragments before archiving.
            detail.put("inputName", inputName);
            if (field.xmlTag() != null) {
                detail.put("tag", field.xmlTag());
            }
        }
        String fieldName = field.key() == null ? field.column() : field.key();
        fixes.add(new PhoneOriginalRow(null, "form", "typo-fixed", field.table(), fieldName, null,
                posted, stored, fix.name(), detail.isEmpty() ? null : detail.toString()));
    }
}
