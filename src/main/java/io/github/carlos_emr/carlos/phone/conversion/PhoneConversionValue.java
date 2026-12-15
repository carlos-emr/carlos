/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.conversion;

import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNoteComposer;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneReading;
import io.github.carlos_emr.carlos.phone.PhoneRefusal;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A physical cell, including any compound results. Mutable only while planning this record. */
final class PhoneConversionValue {
    private static final List<String> ORDER = List.of("corrected", "text-moved", "text-not-kept",
            "completed", "typo-fixed", "converted", "cleared", "left", "noted", "unchanged");
    final PhoneField field;
    final String id;
    final String before;
    final Map<String, Object> detail = new LinkedHashMap<>();
    String after;
    String line;
    String kind = "unchanged";
    String fix;
    boolean marked;

    PhoneConversionValue(PhoneField field, String id, String raw) {
        this.field = field;
        this.id = id;
        before = raw;
        after = raw;
    }

    String name() {
        return field.key() == null ? field.column() : field.key();
    }

    void leave(String reason) {
        after = before;
        line = null;
        marked = false;
        kind = "left";
        detail.put("reason", reason);
    }

    void flag(String flag) {
        detail.put(flag, true);
        if ("unchanged".equals(kind)) {
            kind = "noted";
        }
    }

    void withoutNotes() {
        line = null;
        if ("text-moved".equals(kind)) {
            kind = "text-not-kept";
        }
    }

    private void moved(String text) {
        kind = field.notesTable() == null ? "text-not-kept" : "text-moved";
        line = field.notesTable() == null ? null : PhoneNoteComposer.moved(field.label(), text);
        if (after.isEmpty()) {
            detail.put("emptied", true);
        } else {
            detail.put("movedText", text);
        }
    }

    void read(String region, String area, long width, PhoneConversionReport report) {
        if (PhoneStorageCheck.blank(before)) {
            return;
        }
        if (field.kind() == PhoneFieldKind.EXTENSION) {
            var extension = PhoneNumberParser.readExtension(before, PhoneRoute.CONVERSION);
            after = extension.digits();
            if (extension.outcome() == PhoneReading.Outcome.REFUSED) {
                moved(before);
            } else if (extension.fix() != null) {
                fix = extension.fix().name();
                kind = "typo-fixed";
            } else if (!before.equals(after)) {
                kind = after.isEmpty() ? "cleared" : "converted";
            }
        } else {
            var context = new PhoneReadContext(field.kind(), PhoneRoute.CONVERSION, region, area);
            var read = PhoneNumberParser.takeOut(before, context);
            after = read.number().stored();
            if (PhoneNumber.isStoredShape(before) && !before.equals(after)) {
                leave("stored shape refused");
                return;
            }
            // Count local bases with annotations too. A probe never supplies a stored value.
            if (read.areaCodeAdded() || after.isEmpty() && !read.zerosOrX()
                    && (read.digitCount() == 7
                        && PhoneNumberParser.read(before, context).refusal() == PhoneRefusal.AREA_CODE_NEEDED
                        || area == null && field.kind() != PhoneFieldKind.FAX && read.movedText() != null
                        && PhoneNumberParser.takeOut(before, new PhoneReadContext(field.kind(),
                                PhoneRoute.CONVERSION, region, "604")).areaCodeAdded())) {
                report.increment("sevenDigit", 1);
            }
            if (read.zerosOrX()) {
                report.increment("zerosOrX", 1);
                detail.put("zerosOrX", true);
            }
            if (!before.equals(after)) {
                kind = after.isEmpty() ? "cleared" : "converted";
            }
            if (read.fix() != null) {
                fix = read.fix().name();
                kind = "typo-fixed";
            }
            if (read.areaCodeAdded()) {
                kind = "completed";
                detail.put("completed", true);
            }
            if (read.movedText() != null) {
                moved(read.movedText());
            }
            if (field.kind() == PhoneFieldKind.PATIENT_PHONE
                    && (read.movedText() != null || read.areaCodeAdded() || fix != null)) {
                line = PhoneNoteComposer.asReceived(field.label(), before);
            }
            if (read.markedPreferred() && read.number().isNumber()) {
                marked = true;
                detail.put("markedPreferred", true);
            }
            if (read.leftoverDropped()) {
                flag("leftoverDropped");
            }
            if (read.plainAmbiguous()) {
                flag("plainAmbiguous");
            }
            if (read.number().isNumber()) {
                if (!read.rangeRecognised()) {
                    flag("rangeUnrecognised");
                }
                if (read.number().isShownAsStored()) {
                    flag("shownAsStored");
                }
                if (before.codePointCount(0, before.length()) == width && !read.number().extension().isEmpty()) {
                    flag("extensionAtLimit");
                }
            }
        }
        if (fix != null) {
            detail.put("fix", fix);
            report.fix(fix);
        }
    }

    void compound(List<PhoneField> tags, String area, PhoneConversionReport report) {
        if (PhoneStorageCheck.blank(before)) {
            return;
        }
        List<Map<String, Object>> entries = new ArrayList<>();
        if (field.store() == PhoneField.Store.XML_TAG) {
            for (PhoneField tag : tags) {
                String open = "<" + tag.xmlTag() + ">";
                int start = after.indexOf(open);
                if (start < 0) {
                    continue;
                }
                start += open.length();
                String raw = PhoneStorageCheck.tagText(after, tag.xmlTag());
                if (raw == null || raw.indexOf('<') >= 0 || after.indexOf(open, start) >= 0) {
                    leave("malformed or repeated provider tag");
                    return;
                }
                var value = new PhoneConversionValue(tag, id, raw);
                value.read(null, area, -1, report);
                value.detail.put("tag", tag.xmlTag());
                combine(value, entries);
                after = after.substring(0, start) + value.after + after.substring(start + raw.length());
            }
        } else {
            StringBuilder list = new StringBuilder(before.length());
            int position = 0;
            for (int start = 0; start <= before.length();) {
                int separator = before.indexOf('|', start);
                int end = separator < 0 ? before.length() : separator;
                if (end > start) {
                    var value = new PhoneConversionValue(field, id, before.substring(start, end));
                    value.read(null, area, -1, report);
                    value.detail.put("entry", position + 1);
                    combine(value, entries);
                    list.append(value.after);
                }
                position++;
                if (separator < 0) {
                    break;
                }
                list.append('|');
                start = end + 1;
            }
            detail.put("entryCount", position);
            after = list.toString();
        }
        detail.put("entries", entries);
        if (Objects.equals(before, after) && !"unchanged".equals(kind) && !"left".equals(kind)) {
            kind = "noted";
        }
    }

    private void combine(PhoneConversionValue value, List<Map<String, Object>> entries) {
        if (ORDER.indexOf(value.kind) < ORDER.indexOf(kind)) {
            kind = value.kind;
        }
        if (fix == null) {
            fix = value.fix;
        }
        value.detail.put("kind", value.kind);
        entries.add(value.detail);
    }
}
