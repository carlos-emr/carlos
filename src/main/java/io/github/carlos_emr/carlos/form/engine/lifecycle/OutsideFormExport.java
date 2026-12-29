/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.plan.ExportFormat;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;

/** Serialize the closed XML vocabulary of an approved form, with no external lookups. */
public final class OutsideFormExport {
    private OutsideFormExport() { }

    /** Missing destinations are visible to the recipient in a separate reconciliation file. */
    public record Document(byte[] content, List<String> omitted) {
        @Override public String toString() { return "OutsideFormExport.Document[protected]"; }
    }

    /**
     * Convert a previously authorized record to UTF-8 XML in package field order. Latest-only
     * formats require the latest record. Whole numbers round half up. Reconciliation identifies
     * recorded answers and undisplayed columns that had no destination.
     *
     * @param form ExportedForm supplied by the authorized reader
     * @param name String key of the installed outside format
     * @param patient Map of String patient facts keyed by the declared names
     * @return Document containing XML bytes and the list of omitted identifiers
     * @throws FormRefusal for an unavailable format, excluded revision or unrepresentable value
     */
    public static Document write(ExportedForm form, String name, Map<String, String> patient) throws FormRefusal {
        var spec = form.plan().exports().get(name);
        var record = form.record();
        if (spec == null || spec.latestOnly() && !record.latest()) throw refused();
        var bytes = new ByteArrayOutputStream();
        var answers = record.answers();
        var used = new HashSet<String>();
        try {
            var xml = XMLOutputFactory.newFactory().createXMLStreamWriter(bytes, "UTF-8");
            xml.writeStartDocument("UTF-8", "1.0");
            xml.writeStartElement(spec.element());
            if (spec.namespace() != null) xml.writeDefaultNamespace(spec.namespace());
            for (var field : spec.fields()) {
                String value = value(field, answers.values(), patient, used);
                if (value == null) continue;
                if (!value.codePoints().allMatch(OutsideFormExport::xmlCharacter)) throw refused();
                xml.writeStartElement(field.name());
                xml.writeCharacters(value);
                xml.writeEndElement();
            }
            xml.writeEndElement();
            xml.writeEndDocument();
            xml.close();
        } catch (XMLStreamException | IllegalArgumentException | java.time.DateTimeException invalid) {
            throw refused();
        }
        var omitted = new ArrayList<String>();
        form.plan().questions().forEach((id, question) -> {
            if (question.group() == null) {
                if (!used.contains(id) && answers.values().getOrDefault(id, Answer.NULL).isRecorded()) omitted.add(id);
            } else if (answers.rows().getOrDefault(question.group(), List.of()).stream()
                    .anyMatch(row -> row.values().getOrDefault(id, Answer.NULL).isRecorded())) omitted.add(id);
        });
        record.undisplayed().forEach(value -> omitted.add(value.column()));
        return new Document(bytes.toByteArray(), List.copyOf(omitted));
    }

    private static boolean xmlCharacter(int ch) {
        return ch == 9 || ch == 10 || ch == 13 || ch >= 32 && ch <= 0xd7ff
                || ch >= 0xe000 && ch <= 0xfffd || ch >= 0x10000 && ch <= 0x10ffff;
    }

    private static String value(ExportFormat.Field field, Map<String, Answer> answers, Map<String, String> patient,
                                Set<String> used) throws FormRefusal {
        if (field.patient() != null) {
            String value = patient.get(field.patient());
            if (value == null || field.codes().isEmpty()) return value;
            String mapped = field.codes().get(value);
            if (mapped == null) throw refused();
            return mapped;
        }
        if (field.answer() == null) {
            for (var tick : field.ticks()) {
                var answer = answers.getOrDefault(tick.answer(), Answer.NULL);
                if (Answer.YES.equals(answer)) {
                    used.add(tick.answer());
                    return tick.code();
                }
                if (Answer.NO.equals(answer)) used.add(tick.answer());
            }
            return field.ifUnticked();
        }
        var saved = answers.getOrDefault(field.answer(), Answer.NULL);
        if (!saved.isRecorded()) return null;
        used.add(field.answer());
        if (field.date()) return LocalDate.parse(saved.text()).toString();
        if (!field.whole()) return saved.text();
        var number = new BigDecimal(saved.text());
        if (number.scale() < -1024 || number.scale() > 1024 || number.precision() > 1024) throw refused();
        return number.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    private static FormRefusal refused() {
        return new FormRefusal(FormRefusal.Code.REPORT, "This saved form cannot be exported in the selected format.");
    }
}
