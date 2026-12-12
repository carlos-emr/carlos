/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/**
 * A machine submission and its physical destination. Intake happens before setters so typo
 * repairs, marks, and any text taken out can be recorded with the exact submitted value.
 */
public record MachinePhoneInput(String archiveRoute, PhoneField field, String submitted, String normalized,
                                String movedText, PhoneFix fix, boolean marked, boolean leftover, boolean changed) {

    public static MachinePhoneInput read(String table, String key, String previous, String sent) {
        return read("rest", table, key, previous, sent, null);
    }

    public static MachinePhoneInput read(String route, String table, String key, String previous, String sent, String country) {
        PhoneField field = PhoneFields.find(table, key).orElseThrow();
        PhoneFieldKind kind = field.kind();
        if (PhoneColumn.unchanged(previous, sent, kind)
                || kind != PhoneFieldKind.EXTENSION && previous != null && !previous.isBlank()
                && Objects.equals(PhoneWire.shown(previous), sent)) {
            return new MachinePhoneInput(route, field, sent, previous, null, null, false, false, false);
        }
        if (kind == PhoneFieldKind.EXTENSION) {
            var reading = PhoneNumberParser.readExtension(sent, PhoneRoute.MACHINE);
            String moved = reading.outcome() == PhoneReading.Outcome.REFUSED ? sent : reading.movedText();
            return new MachinePhoneInput(route, field, sent, reading.digits(), moved, reading.fix(), false, false, true);
        }
        var reading = PhoneNumberParser.takeOut(sent, new PhoneReadContext(kind, PhoneRoute.MACHINE, country, null));
        return new MachinePhoneInput(route, field, sent, reading.number().stored(), reading.movedText(), reading.fix(),
                reading.markedPreferred(), reading.leftoverDropped(), true);
    }

    public boolean emptied() {
        return changed && (normalized == null || normalized.isEmpty());
    }

    private static void checkCapacity(String text) {
        if (text != null && text.getBytes(StandardCharsets.UTF_8).length > 16_777_215)
            throw new IllegalArgumentException("Telephone original or notes exceed MEDIUMTEXT capacity");
    }

    /** Keep original note bytes and append only complete, new lines. */
    public static String append(String notes, List<MachinePhoneInput> inputs) {
        String result = PhoneNoteComposer.append(notes, inputs.stream()
                .filter(input -> input.movedText != null && !input.movedText.isBlank())
                .map(input -> PhoneNoteComposer.moved(input.field.label(), input.movedText)).toList());
        checkCapacity(result);
        return result;
    }

    /** A key/value original uses the physical id assigned to the row, never the chart id. */
    public void archive(List<PhoneOriginalRow> rows, Integer id, String actual, boolean multiple) {
        if (!changed || fix == null && !marked && movedText == null && !leftover
                && !(emptied() && submitted != null && !submitted.isBlank())) return;
        checkCapacity(submitted);
        var detail = JsonNodeFactory.instance.objectNode();
        if (marked) detail.put("markedPreferred", true);
        if (marked && multiple) detail.put("multipleMarked", true).put("multiplePreferred", true).put("worthALook", true);
        if (leftover) detail.put("leftoverDropped", true);
        if (emptied()) detail.put("emptied", true);
        if (movedText != null && movedText.length() <= 2048) detail.put("movedText", movedText);
        String kind = movedText != null ? field.notesTable() == null ? "text-not-kept" : "text-moved"
                : fix != null ? "typo-fixed" : emptied() ? "cleared" : "converted";
        rows.add(new PhoneOriginalRow(null, archiveRoute, kind, field.table(),
                field.key() == null ? field.column() : field.key(), id == null ? null : id.toString(),
                submitted, actual, fix == null ? null : fix.name(), detail.toString()));
    }

    public static void archiveNote(List<PhoneOriginalRow> rows, Integer id, String before, String after,
                                   List<MachinePhoneInput> inputs) {
        if (Objects.equals(before, after)) return;
        checkCapacity(before);
        var detail = JsonNodeFactory.instance.objectNode();
        var sources = detail.putArray("sources");
        for (var input : inputs) if (input.movedText != null) sources.add(input.field.label());
        var field = inputs.getFirst().field;
        rows.add(new PhoneOriginalRow(null, inputs.getFirst().archiveRoute, "note-added", field.notesTable(),
                field.notesKey() == null ? field.notesColumn() : field.notesKey(), id == null ? null : id.toString(),
                before, after, null, detail.toString()));
    }

    @Override public String toString() { return "MachinePhoneInput[protected]"; }
}
