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
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/** Serialize the closed XML vocabulary of an approved form, with no external lookups. */
public final class OutsideFormExport {
    private OutsideFormExport() { }

    /** Separate saved answers without a destination from required destinations without a value. */
    public record Document(byte[] content, List<String> omitted, List<String> missing) {
        public Document(byte[] content, List<String> omitted) {
            this(content, omitted, List.of());
        }

        public Document {
            content = content.clone();
            omitted = List.copyOf(omitted);
            missing = List.copyOf(missing);
        }

        @Override public byte[] content() { return content.clone(); }
        @Override public boolean equals(Object other) {
            return other instanceof Document that && Arrays.equals(content, that.content)
                    && omitted.equals(that.omitted) && missing.equals(that.missing);
        }
        @Override public int hashCode() { return 31 * (31 * Arrays.hashCode(content) + omitted.hashCode()) + missing.hashCode(); }
        @Override public String toString() { return "OutsideFormExport.Document[protected]"; }
    }

    /**
     * Convert a previously authorized record to UTF-8 XML in package field order. Latest-only
     * formats require the latest record. Whole numbers round half up. Reconciliation identifies
     * recorded answers and undisplayed columns that had no destination. When every element
     * is required, report missing names in document order without manufacturing answers.
     *
     * @param form ExportedForm supplied by the authorized reader
     * @param name String key of the installed outside format
     * @param patient Map of String patient facts keyed by the declared names
     * @return Document containing XML bytes and the list of omitted identifiers
     * @throws FormRefusal for an unavailable format, excluded revision or unrepresentable value
     */
    public static Document write(ExportedForm form, String name, Map<String, String> patient) throws FormRefusal {
        return write(form, name, patient, false);
    }

    /**
     * Render with the saving edition's rules. A compatible current format may additionally
     * request absent element names without changing the document or relaxing the saved policy.
     *
     * @param form authorized record with the edition that may read it
     * @param name key of the declared XML format
     * @param patient authorized facts requested by the format
     * @param requireAll whether the current format also requires every element
     * @return XML and reconciliation lists
     * @throws FormRefusal if this record cannot be written in the selected format
     */
    public static Document write(ExportedForm form, String name, Map<String, String> patient,
                                 boolean requireAll) throws FormRefusal {
        var spec = form.plan().exports().get(name);
        var record = form.record();
        if (spec == null || spec.latestOnly() && !record.latest()) throw refused();
        boolean reportMissing = requireAll || spec.allFieldsRequired();
        var bytes = new ByteArrayOutputStream();
        var answers = record.answers();
        var used = new HashSet<String>();
        var missing = new ArrayList<String>();
        var conflicts = conflictingTicks(form, answers.values());
        try {
            var xml = XMLOutputFactory.newFactory().createXMLStreamWriter(bytes, "UTF-8");
            xml.writeStartDocument("UTF-8", "1.0");
            xml.writeStartElement(spec.element());
            if (spec.namespace() != null) xml.writeDefaultNamespace(spec.namespace());
            for (var field : spec.fields()) {
                if (field.integerList() != null) {
                    int written = writeList(xml, field, answers.values(), used);
                    var names = field.integerList().names();
                    if (reportMissing) missing.addAll(names.subList(written, names.size()));
                } else {
                    String text = field.ticks().isEmpty()
                            ? value(field, answers.values(), patient, used)
                            : tickValue(field, answers.values(), used, conflicts);
                    if (text != null) writeElement(xml, field.name(), text);
                    else if (reportMissing) missing.add(field.name());
                }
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
        return new Document(bytes.toByteArray(), omitted, missing);
    }

    private static void writeElement(XMLStreamWriter xml, String name, String value)
            throws XMLStreamException, FormRefusal {
        if (!value.codePoints().allMatch(OutsideFormExport::xmlCharacter)) throw refused();
        xml.writeStartElement(name);
        xml.writeCharacters(value);
        xml.writeEndElement();
    }

    /** Validate the complete list before emitting any slot. Leave ambiguous answers in reconciliation. */
    private static int writeList(XMLStreamWriter xml, ExportFormat.Field field, Map<String, Answer> answers,
                                 Set<String> used) throws XMLStreamException, FormRefusal {
        var answer = answers.getOrDefault(field.answer(), Answer.NULL);
        if (!answer.isRecorded()) return 0;
        var slots = field.integerList();
        String input = answer.text().strip();
        if (input.length() > 1024) return 0;
        String[] parts = input.replaceAll("\\s+", " ").replaceAll(" ?[,;] ?", " ").split(" ", -1);
        if (parts.length > slots.names().size()) return 0;
        var seen = new HashSet<Integer>();
        for (String part : parts) {
            if (!part.matches("0|[1-9][0-9]{0,5}")) return 0;
            int item = Integer.parseInt(part);
            if (item < slots.minimum() || item > slots.maximum() || !seen.add(item)) return 0;
        }
        for (int i = 0; i < parts.length; i++) writeElement(xml, slots.names().get(i), parts[i]);
        used.add(field.answer());
        return parts.length;
    }

    private static boolean xmlCharacter(int ch) {
        return ch == 9 || ch == 10 || ch == 13 || ch >= 32 && ch <= 0xd7ff
                || ch >= 0xe000 && ch <= 0xfffd || ch >= 0x10000 && ch <= 0x10ffff;
    }

    /** Earlier records can contain contradictory marks even where the current form prevents them. */
    private static Set<String> conflictingTicks(ExportedForm form, Map<String, Answer> answers) {
        var conflicts = new HashSet<String>();
        for (var choice : form.plan().behaviour().choices()) {
            if (choice.mirror()) continue;
            var marked = choice.members().stream().filter(id -> Answer.YES.equals(answers.get(id))).toList();
            if (marked.size() > 1) conflicts.addAll(marked);
        }
        return conflicts;
    }

    private static String tickValue(ExportFormat.Field field, Map<String, Answer> answers, Set<String> used,
                                    Set<String> conflicts) {
        ExportFormat.Tick first = null;
        boolean ambiguous = false;
        for (var tick : field.ticks()) {
            var answer = answers.getOrDefault(tick.answer(), Answer.NULL);
            if (Answer.NO.equals(answer)) used.add(tick.answer());
            if (Answer.YES.equals(answer) && first == null) first = tick;
            if (conflicts.contains(tick.answer()) || answer.state() == Answer.State.UNREPRESENTED) ambiguous = true;
        }
        if (ambiguous) return null;
        if (first == null) return field.ifUnticked();
        used.add(first.answer());
        return first.code();
    }

    private static String value(ExportFormat.Field field, Map<String, Answer> answers, Map<String, String> patient,
                                Set<String> used) throws FormRefusal {
        if (field.unassessed() != null) return field.unassessed();
        if (!field.textLines().isEmpty()) {
            var lines = new ArrayList<String>();
            for (String id : field.textLines()) {
                var line = answers.getOrDefault(id, Answer.NULL);
                if (line.isRecorded()) {
                    lines.add(line.text());
                    used.add(id);
                }
            }
            return String.join("\n", lines);
        }
        if (field.patient() != null) {
            String value = patient.get(field.patient());
            if (value == null || field.codes().isEmpty()) return value;
            String mapped = field.codes().get(value);
            if (mapped == null) throw refused();
            return mapped;
        }
        var saved = answers.getOrDefault(field.answer(), Answer.NULL);
        if (!saved.isRecorded() || saved.text().equals(field.omitCode())
                || field.omitCode() != null && saved.state() != Answer.State.VALUE) return null;
        String result = convert(field, saved.text());
        if (result != null) used.add(field.answer());
        return result;
    }

    private static String convert(ExportFormat.Field field, String text) throws FormRefusal {
        if (field.date()) return LocalDate.parse(text).toString() + ("isoUtc".equals(field.dateFormat()) ? "Z" : "");
        if (!field.whole()) return text;
        var scale = field.scale();
        if (scale != null && !text.matches("[0-9]{1,12}(?:[.][0-9]{1,12})?")) return null;
        var number = new BigDecimal(text);
        if (scale != null) {
            if (number.signum() <= 0 || number.compareTo(BigDecimal.valueOf(scale.below())) >= 0) return null;
            number = number.multiply(BigDecimal.valueOf(scale.factor()));
        }
        if (number.scale() < -1024 || number.scale() > 1024 || number.precision() > 1024) throw refused();
        return number.setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    private static FormRefusal refused() {
        return new FormRefusal(FormRefusal.Code.REPORT, "This saved form cannot be exported in the selected format.");
    }
}
