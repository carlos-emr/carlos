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
import java.util.Objects;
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
    private final NewPatientHomeSource newPatientHomeSource;
    private String tickedPreference;

    /** The add-patient JSP shows either the clinic prefix or a phone carried from a lab result. */
    public enum NewPatientHomeSource {
        CLINIC_DEFAULT, LAB_SUPPLIED
    }

    private PhoneFormValidator(String notesBoxLabel, NewPatientHomeSource newPatientHomeSource) {
        this.notesBoxLabel = notesBoxLabel;
        this.newPatientHomeSource = newPatientHomeSource;
    }

    /** Check a form against what was shown. Only an interactive form refuses changed input. */
    public static PhoneFormResult check(List<PhoneFormValue> values, PhoneRoute route, String notesBoxLabel) {
        if (route != PhoneRoute.FORM) {
            throw new IllegalArgumentException("An interactive form requires the form route");
        }
        return new PhoneFormValidator(notesBoxLabel, null).validate(values);
    }

    /**
     * A clinic prefix left as shown saves as empty. A lab-supplied number is new chart data
     * even when the user posts exactly what was shown. The caller knows which source it used.
     */
    public static PhoneFormResult checkNewPatient(List<PhoneFormValue> values, String notesBoxLabel,
                                                   NewPatientHomeSource homeSource) {
        return new PhoneFormValidator(notesBoxLabel, Objects.requireNonNull(homeSource, "homeSource")).validate(values);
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
        boolean extensionChanged = hasExt && value.extensionPosted() != null
                && !PhoneColumn.unchangedOnForm(value.extensionShown(), value.extensionPosted(), PhoneFieldKind.EXTENSION);
        if (extensionChanged) {
            checkExtension(companionField(field), value.extensionInputName(), value.extensionShown(), value.extensionPosted());
            // Even when an edit only changes the companion, an embedded extension remains authoritative.
            if (!value.present() || PhoneColumn.unchangedOnForm(value.shown(), value.posted(), field.kind())) {
                String separate = toStore.get(value.extensionInputName());
                String inline = PhoneNumberParser.read(value.shown(),
                        PhoneReadContext.of(field.kind(), PhoneRoute.FORM)).number().extension();
                if (separate != null && !separate.isEmpty() && !inline.isEmpty() && !inline.equals(separate)) {
                    errors.put(value.extensionInputName(), PhoneRefusal.EXTENSION_CONFLICT.messageKey());
                }
            }
        }
        if (!value.present()) {
            return;
        }
        boolean newHome = newPatientHomeSource != null && field.table().equals("demographic") && field.column().equals("phone");
        String previous = newHome ? null : value.shown();
        if (newHome && newPatientHomeSource == NewPatientHomeSource.CLINIC_DEFAULT
                && value.shown() != null && !value.shown().isBlank()
                && PhoneColumn.unchangedOnForm(value.shown(), value.posted(), field.kind())) {
            toStore.put(value.inputName(), "");
        } else if (!PhoneColumn.unchangedOnForm(previous, value.posted(), field.kind())) {
            checkNumber(value, previous);
        }
        if (value.preferredName() != null) {
            preferenceControls.add(value.preferredName());
            if (value.preferredTicked()) {
                ticks.add(value);
                String effective = toStore.getOrDefault(value.inputName(), previous);
                PhoneReading reading = PhoneNumberParser.read(effective, PhoneReadContext.of(field.kind(), PhoneRoute.FORM));
                tickedPreference = reading.outcome() == PhoneReading.Outcome.NUMBER ? value.preferredName() : "";
            }
        }
    }

    private void checkNumber(PhoneFormValue value, String previous) {
        PhoneReading reading = PhoneNumberParser.read(value.posted(), PhoneReadContext.of(value.field().kind(), PhoneRoute.FORM));
        if (reading.outcome() == PhoneReading.Outcome.REFUSED) {
            numberError(value.inputName(), reading);
            return;
        }
        if (reading.outcome() == PhoneReading.Outcome.EMPTY && (previous == null || previous.isEmpty())) {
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
        ExtensionReading ext = PhoneNumberParser.readExtension(typed == null ? value.extensionShown() : typed, PhoneRoute.FORM);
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
        if (PhoneColumn.unchangedOnForm(shown, posted, PhoneFieldKind.EXTENSION)) {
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
        if (number.table().equals("professionalSpecialists") && number.column().equals("phone")) {
            // The health-care-team form exposes an Ext control but saves both parts in one column.
            return number;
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
