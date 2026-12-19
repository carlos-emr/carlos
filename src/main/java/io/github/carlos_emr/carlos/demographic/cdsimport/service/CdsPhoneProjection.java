/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsClinicalDiagnosticDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsPhoneChangeDto;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneReading;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.phone.adapter.CdsPhoneParser;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The same projection is used to prepare the import and prove its retained source on export. */
public record CdsPhoneProjection(String number, String extension, String original, String moved,
                                 String fix, boolean marked, boolean conflict) {
    /** Bound used when reading an individual structured phone component from CDS. */
    static final int MAX_COMPONENT = 30;

    /** Accept either choice of phone elements. A conflicting area code never becomes a number. */
    public static CdsPhoneProjection read(Map<String, String> parts, PhoneFieldKind kind,
                                          boolean separate, String region) {
        String text = parts.get("phoneNumber");
        String area = parts.get("areaCode");
        String exchange = parts.get("exchange");
        String local = parts.get("number");
        String ext = parts.get("extension");
        var typed = CdsPhoneParser.typedValue(text, area, local, exchange);
        String raw = text != null && !text.isBlank() ? text : java.util.stream.Stream.of(area, exchange, local)
                .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining("-"));
        boolean disagreement = typed.partsDisagree() || typed.value().isBlank() && !raw.isBlank();
        var reading = PhoneNumberParser.takeOut(disagreement ? "" : typed.value(),
                new PhoneReadContext(kind, PhoneRoute.CDS_IMPORT, region, null));
        var parsed = reading.number();
        var companion = PhoneNumberParser.readExtension(ext, PhoneRoute.CDS_IMPORT);
        String digits = companion.digits();
        String moved = disagreement ? raw : reading.movedText();
        boolean conflict = !digits.isEmpty() && !parsed.extension().isEmpty()
                && !digits.equals(parsed.extension());
        String original = ext == null || ext.isEmpty() ? raw : raw + " ext " + ext;
        if (companion.outcome() == PhoneReading.Outcome.REFUSED || !digits.isEmpty() && !parsed.isNumber()
                || conflict && !separate) {
            moved = moved == null ? "ext " + ext : moved + " ext " + ext;
        }
        String extension = null;
        if (parsed.isNumber()) {
            if (separate) {
                extension = digits.isEmpty() ? parsed.extension() : digits;
                if (extension.isEmpty()) extension = null;
                if (!conflict) parsed = parsed.withoutExtension();
            } else {
                parsed = parsed.withFieldExtension(digits);
            }
        }
        var correction = reading.fix() == null ? companion.fix() : reading.fix();
        return new CdsPhoneProjection(parsed.isNumber() ? parsed.stored() : null, extension,
                original, moved, correction == null ? null : correction.name(), reading.markedPreferred(), conflict);
    }

    /** Empty and formatting-only projections do not need a separate archive entry. */
    void record(String column, String path, boolean multiple, List<CdsPhoneChangeDto> changes,
                Consumer<CdsClinicalDiagnosticDto> notice) {
        if (moved == null && fix == null && !marked && !conflict) return;
        String kind = moved != null ? "text-moved" : fix != null ? "typo-fixed" : "formatted";
        changes.add(new CdsPhoneChangeDto(column, original, number, kind, fix, marked, multiple, conflict));
        if (moved != null) notice.accept(new CdsClinicalDiagnosticDto(
                number == null ? "CDS_PHONE_FIELD_EMPTIED" : "CDS_PHONE_TEXT_MOVED", path));
        if (fix != null) notice.accept(new CdsClinicalDiagnosticDto("CDS_PHONE_TYPO_FIXED_" + fix, path));
        if (conflict) notice.accept(new CdsClinicalDiagnosticDto("CDS_PHONE_EXTENSION_CONFLICT", path));
        if (multiple && marked) notice.accept(new CdsClinicalDiagnosticDto("CDS_PHONE_MULTIPLE_MARKS", path));
    }

    record Note(String label, String text) {
        String appendTo(String notes) {
            return append(notes, label, text);
        }

        @Override
        public String toString() {
            return "Note[protected]";
        }
    }

    static String append(String notes, String label, String value) {
        if (value == null || value.isEmpty()) return notes;
        String line = label + ": " + value;
        if (notes == null || notes.isEmpty()) return line;
        return notes.lines().anyMatch(line::equals) ? notes : notes + (notes.endsWith("\n") ? "" : "\n") + line;
    }

    static void noteChange(List<CdsPhoneChangeDto> changes, String column, String before, String after) {
        if (!java.util.Objects.equals(before, after))
            changes.add(new CdsPhoneChangeDto(column, before, after, "note-added", null, false, false, false));
    }

    static void archive(PhoneOriginalDao dao, List<CdsPhoneChangeDto> changes, String table,
                        String id, Map<String, String> propertyIds) {
        if (changes.isEmpty()) return;
        var rows = new java.util.ArrayList<PhoneOriginalRow>();
        for (var change : changes) {
            boolean extra = propertyIds.containsKey(change.column());
            String detail = "{\"markedPreferred\":" + change.marked()
                    + ",\"multipleMarked\":" + change.multiple()
                    + ",\"extensionConflict\":" + change.conflictingExtension() + "}";
            rows.add(new PhoneOriginalRow(null, "cds-import", change.kind(), extra ? "demographicExt" : table,
                    change.column(), extra ? propertyIds.get(change.column()) : id, change.before(),
                    change.after(), change.fix(), detail));
        }
        dao.save(rows, id);
    }

    @Override
    public String toString() {
        return "CdsPhoneProjection[protected]";
    }
}
