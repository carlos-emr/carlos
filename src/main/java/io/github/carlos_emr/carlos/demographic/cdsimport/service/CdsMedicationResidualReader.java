/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.commn.model.CdsClinicalException;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsInputException;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import java.io.*;
import java.util.*;

/**
 * Exact native medication carriers: the archive state, and the complete native row in
 * {@code CARLOS.Medication.Source.v1}, of which only the columns the importer restores (#6198)
 * are read. Invalid, malformed or duplicate known carriers never activate an archived
 * prescription and never fall back to a default; they require review. Every other residual
 * value stays opaque protected source.
 */
final class CdsMedicationResidualReader {
    static final String HISTORICAL_NAME_SUFFIX = "... (see residual)";
    private static final String COMPONENTS = "medication_components";
    private static final String COMPONENTS_PATH = "fields/" + COMPONENTS;
    private static final Set<String> KNOWN =
            Set.of(
                    CdsNativeExtensionContract.MEDICATION_ARCHIVED,
                    CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN,
                    CdsNativeExtensionContract.MEDICATION_SOURCE_CONTEXT);
    private final CdsFieldParser fields;

    CdsMedicationResidualReader(CdsFieldParser fields) {
        this.fields = Objects.requireNonNull(fields);
    }

    /** Older CDS 4 writers kept 100 UTF-16 units or 100 Unicode code points when the name exceeded 120. */
    static boolean matchesHistoricalBrandName(String name, String displayed) {
        if (name.length() <= 120 || displayed == null || !displayed.endsWith(HISTORICAL_NAME_SUFFIX)) return false;
        // An old UTF-16 cut through a surrogate pair cannot be proven from the replacement in XML.
        if (!Character.isHighSurrogate(name.charAt(99)) && displayed.equals(name.substring(0, 100) + HISTORICAL_NAME_SUFFIX))
            return true;
        return name.codePointCount(0, name.length()) > 120
                && displayed.equals(name.substring(0, name.offsetByCodePoints(0, 100)) + HISTORICAL_NAME_SUFFIX);
    }

    /**
     * The sender's native {@code drugs} columns the importer restores, exactly as captured (SQL
     * NULL as null). The normalizer checks them against the standard elements the exporter wrote
     * from the same row before any of them is restored.
     */
    record SourceContext(String quantity, String unit, String unitName, String prn, String medicationComponents, String copied, boolean incomplete) {
        /**
         * The source unit used to verify the standard Quantity. A historical equal pair or
         * literal "null" must be witnessed in that element. A placeholder is never a clinical unit.
         */
        String quantityUnit(String standardQuantity) {
            if (unitName == null || unitName.isBlank() || "1".equals(copied) || unconfirmedUnit()) return null;
            if (RxUtil.hasUnitName(unitName) && ("0".equals(copied) || !unitName.equals(unit))) return unitName;
            return quantity != null && standardQuantity != null
                    && CdsNativeExtensionContract.isElementTextOf(standardQuantity, quantity + " " + unitName.strip()) ? unitName : null;
        }

        boolean unconfirmedUnit() {
            return CdsNativeExtensionContract.UNCONFIRMED_DISPENSE_UNIT_ORIGIN.equals(copied);
        }

        @Override
        public String toString() {
            return "CdsMedicationResidualReader.SourceContext[protected]";
        }
    }

    /**
     * @param source the restorable columns of {@code CARLOS.Medication.Source.v1}, or null when
     *     the record carries none
     * @param dispensing the most recent declared dispensing fields, with the original carrier as fallback
     * @param invalidCurrentComponents whether the current component evidence could not be read
     * @param medicationComponents exact ingredient text from the most recent recognized native row
     * @param currentRow the content of the carrier that states the prescription's current stored
     *     row, or null: the last {@code CARLOS.Medication.CurrentSource.v1} (a sender that changed
     *     a prescription after its own import), else {@code CARLOS.Medication.Source.v1}. Elements
     *     the sender wrote with U+FFFD are proven against it before their text is restored
     *     ({@link CdsCarriedTextResolver}); a CurrentSource element of another shape is source
     *     data, never a reason to refuse the record.
     */
    record NativeState(boolean archived, SourceContext source, SourceContext dispensing, CdsFieldDto currentRow, String medicationComponents,
            boolean invalidCurrentComponents, CdsNativeExtensionContract.ArchiveRegimen archiveRegimen, boolean hasRecordedName) {
        NativeState(boolean archived) {
            this(archived, null, null, null, null, false, null, false);
        }

        NativeState(boolean archived, SourceContext source) {
            this(archived, source, source, null, source == null ? null : source.medicationComponents(), false, null, false);
        }
    }

    NativeState read(CdsRecordDto record) throws IOException {
        if (!record.section().equals("MedicationsAndTreatments")) return new NativeState(false);
        var state = new State(record);
        try {
            fields.forEachField(
                    record,
                    field -> {
                        try {
                            state.accept(field);
                        } catch (IOException failure) {
                            throw new UncheckedIOException(failure);
                        }
                    });
            state.finish();
            var edited = state.currentSource == null ? null : state.sourceContext(state.currentSource, true);
            return new NativeState(
                    Boolean.TRUE.equals(state.archived),
                    state.source,
                    edited == null ? state.source : edited,
                    state.currentSource != null ? state.currentSource : state.sourceContent,
                    state.currentComponents(), state.invalidCurrentComponents, state.archiveWithOriginalName(), state.originalName != null || state.ambiguousName);
        } catch (UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    private final class State {
        private final CdsRecordDto record;
        private boolean invalidCurrentComponents;
        private final Map<String, CdsFieldDto> values = new HashMap<>();
        private final Set<String> seen = new HashSet<>();
        private String group;
        private Boolean archived;
        private SourceContext source;
        private CdsFieldDto sourceContent;
        private CdsFieldDto currentSource;
        private CdsFieldDto originalName;
        private CdsFieldDto originalNameType;
        private boolean ambiguousName;
        private CdsNativeExtensionContract.ArchiveRegimen archiveRegimen;

        State(CdsRecordDto record) {
            this.record = record;
        }

        void accept(CdsFieldDto field) throws IOException {
            if (!Set.of("cds", "cds_dt").contains(field.namespace())) return;
            int slash = field.path().lastIndexOf('/');
            if (slash < 0) return;
            String parent = field.path().substring(0, slash);
            if (!CdsFieldParser.unindexed(parent).equals("ResidualInfo/DataElement")) return;
            String leaf = CdsFieldParser.unindexed(field.path().substring(slash + 1));
            if (!Set.of("Name", "DataType", "Content").contains(leaf)) return;
            if (!parent.equals(group)) {
                finish();
                values.clear();
                group = parent;
            }
            if (!field.kind().equals("TEXT") || values.putIfAbsent(leaf, field) != null) invalid();
        }

        void finish() throws IOException {
            var descriptor = values.get("Name");
            if (descriptor == null) return;
            String name;
            try {
                name = fields.readToken(record, descriptor, 64);
            } catch (CdsInputException capacity) {
                if (!capacity.code().equals("CDS_TARGET_TEXT_CAPACITY_EXCEEDED")) throw capacity;
                fields.verifyLogicalValue(record, descriptor);
                return;
            }
            if ("DrugName".equals(name)) {
                ambiguousName |= originalName != null || !values.keySet().equals(Set.of("Name", "DataType", "Content"));
                originalName = values.get("Content");
                originalNameType = values.get("DataType");
                return;
            }
            if (name.equals(CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE)) {
                // Earlier current-row extensions may only carry source text. Read declared dispensing separately.
                if (values.keySet().equals(Set.of("Name", "DataType", "Content"))
                        && isString(values.get("DataType")))
                    currentSource = values.get("Content");
                values.clear();
                return;
            }
            if (!KNOWN.contains(name)) return;
            if (!seen.add(name) || !values.keySet().equals(Set.of("Name", "DataType", "Content")))
                invalid();
            boolean archive = name.equals(CdsNativeExtensionContract.MEDICATION_ARCHIVED);
            String type = fields.readToken(record, values.get("DataType"), 7);
            if (!type.equals(
                    archive
                            ? CdsNativeExtensionContract.BOOLEAN_TYPE
                            : CdsNativeExtensionContract.STRING_TYPE)) invalid();
            if (archive) {
                String value = fields.readToken(record, values.get("Content"), 5);
                archived =
                        switch (value) {
                            case "true", "1" -> true;
                            case "false", "0" -> false;
                            default -> throw invalidValue();
                        };
            } else if (name.equals(CdsNativeExtensionContract.MEDICATION_ARCHIVE_REGIMEN)) {
                try (Reader token = fields.openToken(record, values.get("Content"))) {
                    var document = CdsSourceContextParser.read(token,
                            Set.of(COMPONENTS_PATH, "nameField", "frequency", "frequency/recorded", "frequency/asNeeded", "requiresReconciliation", "recordedStrength", "fields/name", "fields/din", "fields/quantity", "fields/dispenseUnit", "fields/patientDirections",
                                    "fields/pharmacyInstructions", "fields/unconfirmedDispenseUnit"));
                    if (document.has("requiresReconciliation") && !document.get("requiresReconciliation").isBoolean()) throw invalidValue();
                    if (document.has("nameField") && !"BN".equals(document.path("nameField").asText())) throw invalidValue();
                    CdsNativeExtensionContract.ArchiveFrequency frequency = null;
                    if (document.has("frequency")) {
                        var schedule = document.get("frequency");
                        if (!schedule.isObject() || !schedule.has("recorded") || !schedule.path("asNeeded").isBoolean()) throw invalidValue();
                        frequency = new CdsNativeExtensionContract.ArchiveFrequency(CdsSourceContextParser.text(schedule, "recorded"),
                                schedule.get("asNeeded").booleanValue());
                    }
                    if (document.has("recordedStrength")) {
                        var strength = document.get("recordedStrength");
                        if (!strength.isTextual() || strength.textValue().isBlank()
                                || strength.textValue().codePointCount(0, strength.textValue().length()) > 32768)
                            throw invalidValue();
                    }
                    var row = CdsSourceContextParser.row(document, "fields", "name", "din", "quantity", "dispenseUnit",
                            "patientDirections", "pharmacyInstructions");
                    archiveRegimen = new CdsNativeExtensionContract.ArchiveRegimen(CdsSourceContextParser.text(row, "name"),
                            CdsSourceContextParser.text(row, "din"), CdsSourceContextParser.text(row, "quantity"),
                            CdsSourceContextParser.text(row, "dispenseUnit"), CdsSourceContextParser.text(row, "patientDirections"),
                            CdsSourceContextParser.text(row, "pharmacyInstructions"),
                            row.has("unconfirmedDispenseUnit") ? CdsSourceContextParser.text(row, "unconfirmedDispenseUnit") : null,
                            document.path("requiresReconciliation").asBoolean(false),
                            document.has("recordedStrength") ? CdsSourceContextParser.text(document, "recordedStrength") : null,
                            document.has("nameField"), frequency,
                            row.has(COMPONENTS) ? CdsSourceContextParser.text(row, COMPONENTS) : null);
                } catch (IllegalArgumentException malformed) {
                    throw invalidValue();
                }
            } else {
                source = sourceContext(values.get("Content"), false);
                sourceContent = values.get("Content");
            }
            values.clear();
        }

        /** Older CARLOS 4 archives stored the displayed name twice and put the complete name in a separate residual. */
        private CdsNativeExtensionContract.ArchiveRegimen archiveWithOriginalName() throws IOException {
            var archive = archiveRegimen;
            if (archive == null) return null;
            if (ambiguousName) throw invalidValue();
            if (originalName == null) {
                if (archive.longBrandName() || archive.name() != null
                        && !archive.name().equals(CdsNativeExtensionContract.ArchiveRegimen.displayedName(archive.name(), 120))) throw invalidValue();
                return archive;
            }
            String type = fields.readToken(record, originalNameType, 12);
            byte[] bytes;
            try {
                if ("base64Binary".equals(type)) {
                    bytes = Base64.getDecoder().decode(fields.readToken(record, originalName, 2048));
                } else if ("string".equals(type)) {
                    try (var stream = fields.openValue(record, originalName)) {
                        bytes = stream.readNBytes(2049);
                    }
                    if (bytes.length > 2048) throw invalidValue();
                } else throw invalidValue();
            } catch (IllegalArgumentException malformed) {
                throw invalidValue();
            }
            String original;
            try {
                original = java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            } catch (java.nio.charset.CharacterCodingException malformed) {
                throw invalidValue();
            }
            if (original.equals(archive.name())) return archive;
            if (!CdsNativeExtensionContract.storable(original) || original.codePointCount(0, original.length()) > 255) throw invalidValue();
            boolean legacyBrand = matchesHistoricalBrandName(original, archive.name());
            if (legacyBrand && !archive.name().equals(fields.firstText(record, "DrugName", 120)))
                throw new CdsClinicalException("CDS_MEDICATION_NATIVE_FIELD_REQUIRES_REVIEW", "DrugName");
            if (!legacyBrand && !Objects.equals(archive.name(), CdsNativeExtensionContract.ArchiveRegimen.displayedName(original, 120)))
                throw invalidValue();
            return new CdsNativeExtensionContract.ArchiveRegimen(original, archive.din(), archive.quantity(), archive.dispenseUnit(),
                    archive.patientDirections(), archive.pharmacyInstructions(), archive.unconfirmedDispenseUnit(),
                    archive.requiresReconciliation(), archive.recordedStrength(), legacyBrand, archive.frequency(), archive.medicationComponents());
        }

        private String currentComponents() throws IOException {
            String original = source == null ? null : source.medicationComponents();
            if (currentSource == null) return original;
            try (Reader token = fields.openToken(record, currentSource)) {
                var current = CdsSourceContextParser.read(token, Set.of(COMPONENTS_PATH));
                if (!current.has("fields")) return original;
                var row = CdsSourceContextParser.row(current, "fields");
                return row.has(COMPONENTS) ? CdsSourceContextParser.text(row, COMPONENTS) : null;
            } catch (IllegalArgumentException unsupportedShape) {
                // A malformed current row cannot clear or restore an earlier ingredient list.
                invalidCurrentComponents = true;
                return null;
            }
        }

        private boolean isString(CdsFieldDto type) throws IOException {
            try {
                return CdsNativeExtensionContract.STRING_TYPE.equals(
                        fields.readToken(record, type, 7));
            } catch (CdsInputException capacity) {
                if (!capacity.code().equals("CDS_TARGET_TEXT_CAPACITY_EXCEEDED")) throw capacity;
                return false;
            }
        }

        /**
         * The complete native row (#6198); only a well-formed version 1 document is read. The
         * carrier is read as a stream and may be of any size: only the restorable columns
         * are kept, every other column is skipped where it stands.
         */
        private SourceContext sourceContext(CdsFieldDto content, boolean current) throws IOException {
            com.fasterxml.jackson.databind.JsonNode document;
            try (Reader token = fields.openToken(record, content)) {
                document = CdsSourceContextParser.read(token, Set.of("quantityUnit", "fields/quantity", "fields/unit",
                        "fields/unitName", "fields/prn", "fields/cds_currentness", "fields/cds_projection_incomplete",
                        "fields/cds_dispense_unit_copied", COMPONENTS_PATH));
            } catch (IllegalArgumentException malformed) {
                if (current) return null; // Older CurrentSource extensions could have unrelated shapes.
                throw invalidValue();
            }
            if (current && !document.has("quantityUnit")) return null;
            try {
                var row = CdsSourceContextParser.row(document, "fields", "quantity", "unit", "unitName", "prn");
                String dose = CdsSourceContextParser.text(row, "unit");
                String unit = CdsSourceContextParser.text(row, "unitName");
                // Some earlier CARLOS transfer files included this column in their source snapshot.
                String copied = row.has("cds_dispense_unit_copied") ? CdsSourceContextParser.text(row, "cds_dispense_unit_copied") : null;
                boolean unconfirmed = CdsNativeExtensionContract.UNCONFIRMED_DISPENSE_UNIT_ORIGIN.equals(copied);
                if (unconfirmed && (!document.path("quantityUnit").isNull() || !RxUtil.hasUnitName(unit))) throw invalidValue();
                if (copied != null && !"0".equals(copied) && !"1".equals(copied) && !unconfirmed) throw invalidValue();
                if (!current && copied == null && row.hasNonNull("cds_currentness") && RxUtil.hasUnitName(unit)) {
                    // Older native exporters copied unitName to both the declaration and Quantity for
                    // imported rows whose original receipt was unavailable. Neither proves origin.
                    throw invalidValue();
                }
                if (!unconfirmed && document.has("quantityUnit")) {
                    var declaration = document.get("quantityUnit");
                    if (!declaration.isNull() && !declaration.isTextual()) throw invalidValue();
                    String declaredUnit = declaration.textValue();
                    if (!Objects.equals(declaredUnit, unit) && !(declaredUnit == null
                            && (current || "1".equals(copied) || !RxUtil.hasUnitName(unit) || Objects.equals(unit, dose))))
                        throw invalidValue();
                    String declaredOrigin = declaredUnit == null ? "1" : "0";
                    if (copied != null && !copied.equals(declaredOrigin)) throw invalidValue();
                    copied = declaredOrigin;
                }
                String incomplete = row.has("cds_projection_incomplete") ? CdsSourceContextParser.text(row, "cds_projection_incomplete") : null;
                if (incomplete != null && !"1".equals(incomplete) && !"0".equals(incomplete)) throw invalidValue();
                return new SourceContext(CdsSourceContextParser.text(row, "quantity"), dose, unit,
                        CdsSourceContextParser.text(row, "prn"),
                        row.has(COMPONENTS) ? CdsSourceContextParser.text(row, COMPONENTS) : null, copied, "1".equals(incomplete));
            } catch (IllegalArgumentException malformed) {
                throw invalidValue();
            }
        }
    }

    private static CdsClinicalException invalidValue() {
        return new CdsClinicalException(
                "CDS_MEDICATION_NATIVE_STATE_REQUIRES_REVIEW", "ResidualInfo");
    }

    private static void invalid() {
        throw invalidValue();
    }
}
