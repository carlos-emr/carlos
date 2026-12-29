/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTextRowDto;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/**
 * Exact category classification from captured configuration/catalogue evidence. This does not
 * select a clinical code, establish row disclosure authority or qualify native immunization
 * export. Callers must authenticate both the XML bytes and catalogue rows in the bound source
 * generation before constructing this immutable classifier. {@link #classify} reports what the
 * evidence proves and leaves unknown and conflicting types for review; {@link #place} then puts
 * every such row in a category by a documented rule, so no row's category holds the patient.
 */
public final class CdsExportPreventionClassifier {
    public enum Kind {
        IMMUNIZATION,
        NON_IMMUNIZATION,
        REQUIRES_REVIEW
    }

    public enum Rule {
        CONFIGURED_IMMUNIZATION,
        /**
         * The built-in catch-all {@code OtherA} ("Other immunization or injection"): an
         * {@code injection} layout outside the Screenings heading with no declared type. It is
         * exported as an Immunizations entry without ImmunizationType, the shape the CARLOS
         * importer itself writes back as {@code OtherA}.
         */
        CATCH_ALL_INJECTION,
        /**
         * An Rh immune globulin injection (type {@code RH}), which the Rh Immune Globulin form
         * records through {@code AddPreventionController} without any configured prevention item.
         * It is exported as an Immunizations entry without ImmunizationType; a configured
         * {@code RH} item is classified by its configuration instead.
         */
        RH_IMMUNE_GLOBULIN,
        CVC_IMMUNIZATION,
        CONFIGURED_NON_IMMUNIZATION,
        UNKNOWN_TYPE,
        CATEGORY_NOT_PROVEN,
        UNSUPPORTED_LAYOUT,
        CONFLICTING_CATEGORY,
        UNRESOLVED_CVC_MAPPING,
        UNRESOLVED_NON_IMMUNIZATION_CODE,
        /**
         * {@link #place}: a type no configured item and no catalogue entry names (a type the
         * OSCAR 19 migration copied without a CARLOS item, a vaccine the clinic's catalogue no
         * longer lists, a configuration that dropped an item). The prevention module is the
         * chart's immunization record, so it is an Immunizations entry without ImmunizationType,
         * named by its recorded name or its stored type.
         */
        UNCONFIGURED_TYPE,
        /**
         * {@link #place}: a configured item whose configuration does not state its category
         * consistently ({@link #CATEGORY_NOT_PROVEN}, {@link #UNSUPPORTED_LAYOUT}, a declared
         * type beside a screening form or under Screenings). It is placed where the prevention
         * screen files it and by the form that recorded it: under Screenings it is a screening;
         * otherwise a declared Health Canada type or a vaccine form (injection, h1n1) makes it an
         * immunization, a screening form (PAPMAM, history) a screening, and any other form an
         * immunization.
         */
        CONFIGURED_HEADING_AND_FORM,
        /**
         * {@link #place}: a configured screening whose catalogue evidence conflicts with its
         * configuration (a screening the vaccine catalogue also names, a screening row recorded
         * with a SNOMED concept). The configuration places it; the stored concept travels in the
         * residual.
         */
        CONFIGURED_OVER_CATALOGUE
    }

    public record Definition(String nativeName, String healthCanadaType) {
        @Override
        public String toString() {
            return "CdsExportPreventionClassifier.Definition[protected]";
        }
    }

    public record Decision(Kind kind, Rule rule) {
        public Decision {
            Objects.requireNonNull(kind);
            Objects.requireNonNull(rule);
        }
    }

    /** The catch-all prevention type of the shipped configuration and of the CARLOS importer. */
    static final String CATCH_ALL_TYPE = "OtherA";

    /** The prevention type the Rh Immune Globulin form saves (AddPreventionController.RH_INJECTION_TYPE). */
    static final String RH_TYPE = "RH";

    private static final Set<String> VACCINE_COLUMNS =
            Set.of(
                    "displayName",
                    "generic",
                    "id",
                    "ispa",
                    "parentConceptId",
                    "picklistName",
                    "prevalence",
                    "snomedConceptId",
                    "versionId");
    private static final Set<String> MAPPING_COLUMNS =
            Set.of("cvcSnomedId", "id", "oscarName", "preferCVC");
    private final String sourceManifestSha256, configurationSha256, catalogueSha256;
    private final Map<String, Definition> definitions;
    private final Map<String, Kind> configured;
    private final Map<String, Rule> configuredReviews;
    /** Where each configured item {@link #configured} cannot place is placed ({@link #place}). */
    private final Map<String, Kind> placements;
    private final Set<String> catchAll;
    private final Set<String> vaccineNames, vaccineCodes, unresolvedMappings, unconfiguredGenerics;

    public static CdsExportPreventionClassifier fromCaptured(
            String sourceManifestSha256,
            byte[] configuration,
            Iterable<CdsExportCapturedTextRowDto> catalogue)
            throws IOException {
        if (sourceManifestSha256 == null || !sourceManifestSha256.matches("[0-9a-f]{64}"))
            invalid();
        return new CdsExportPreventionClassifier(sourceManifestSha256, configuration, catalogue);
    }

    static CdsExportPreventionClassifier forSelection(
            byte[] configuration, Iterable<CdsExportCapturedTextRowDto> catalogue)
            throws IOException {
        return new CdsExportPreventionClassifier(null, configuration, catalogue);
    }

    // FindSecBugs XXE_XMLREADER: The reader comes from CdsXmlReaders.reader, which sets secure processing and disallow-doctype-decl, turns off external general and parameter entities and external DTD loading, clears ACCESS_EXTERNAL_DTD and installs a resolver that always refuses.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "XXE_XMLREADER", justification = "the reader comes from CdsXmlReaders.reader, which sets secure processing and disallow-doctype-decl, turns off external general and parameter entities and external DTD loading, clears ACCESS_EXTERNAL_DTD and installs a resolver that always refuses")
    private CdsExportPreventionClassifier(
            String source, byte[] configuration, Iterable<CdsExportCapturedTextRowDto> catalogue)
            throws IOException {
        if (source != null && !source.matches("[0-9a-f]{64}")
                || configuration == null
                || configuration.length < 1
                || catalogue == null) invalid();
        sourceManifestSha256 = source;
        byte[] xml = configuration.clone();
        configurationSha256 = sha256(xml);
        var extracted = new HashMap<String, Definition>();
        var types = new HashMap<String, Kind>();
        var reviewRules = new HashMap<String, Rule>();
        var placed = new HashMap<String, Kind>();
        var catchAllNames = new HashSet<String>();
        try {
            // The clinic's own configuration, not chart data: neither its size nor the number or
            // length of an item's attributes refuses an export. Only its shape is checked (one
            // root, items one level below it, no namespaces) with the JDK's own secure
            // processing; the depth is the format, not a size.
            int unbounded = Integer.MAX_VALUE - 8;
            var reader =
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsXmlReaders.reader(
                            unbounded, unbounded, 2, unbounded, 4);
            var handler =
                    new org.xml.sax.helpers.DefaultHandler() {
                        private int depth;
                        private boolean root;

                        @Override
                        public void startElement(
                                String uri,
                                String local,
                                String qualified,
                                org.xml.sax.Attributes attributes)
                                throws org.xml.sax.SAXException {
                            if (!uri.isEmpty() || ++depth > 2) reject();
                            for (int i = 0; i < attributes.getLength(); i++)
                                if (!attributes.getURI(i).isEmpty()) reject();
                            if (depth == 1) {
                                if (root || !"preventions".equals(local)) reject();
                                root = true;
                                return;
                            }
                            String name = attributes.getValue("name"),
                                    layout = attributes.getValue("layout");
                            if (!"item".equals(local)
                                    || name == null
                                    || name.isEmpty()
                                    || !CdsExportNativeFieldAssessments.legal(name, 255)) reject();
                            String healthType = attributes.getValue("healthCanadaType"),
                                    heading = attributes.getValue("headingName");
                            boolean vaccineLayout =
                                    "injection".equals(layout) || "h1n1".equals(layout);
                            boolean supported =
                                    vaccineLayout
                                            || "PAPMAM".equals(layout)
                                            || "history".equals(layout);
                            boolean immunizationDeclared =
                                    healthType != null && !healthType.isBlank();
                            Kind kind;
                            if (!supported) {
                                kind = Kind.REQUIRES_REVIEW;
                                reviewRules.put(name, Rule.UNSUPPORTED_LAYOUT);
                            } else if (immunizationDeclared) {
                                if (!CdsExportNativeFieldAssessments.legal(healthType, 255))
                                    reject();
                                if (!vaccineLayout || "Screenings".equals(heading)) {
                                    kind = Kind.REQUIRES_REVIEW;
                                    reviewRules.put(name, Rule.CONFLICTING_CATEGORY);
                                } else kind = Kind.IMMUNIZATION;
                            } else if ("Screenings".equals(heading)
                                    || "OtherB".equals(name)
                                            && "PAPMAM".equals(layout)
                                            && "Other".equals(heading))
                                kind = Kind.NON_IMMUNIZATION;
                            else if (CATCH_ALL_TYPE.equals(name)
                                    && "injection".equals(layout)
                                    && "Other".equals(heading)) {
                                // A30: the catch-all "Other immunization or injection" records an
                                // injection with the vaccine fields (name, lot, route, site, dose).
                                // Its natural CDS home is Immunizations without a type, which is
                                // exactly what the CARLOS importer maps back to OtherA; holding
                                // every chart that used it lost nothing less.
                                kind = Kind.IMMUNIZATION;
                                catchAllNames.add(name);
                            } else {
                                kind = Kind.REQUIRES_REVIEW;
                                reviewRules.put(name, Rule.CATEGORY_NOT_PROVEN);
                            }
                            // Rule CONFIGURED_HEADING_AND_FORM, for an item the rules above do
                            // not place: the Screenings heading files it as a screening; a
                            // declared type or a vaccine form makes it an immunization, a
                            // screening form a screening, and any other form an immunization.
                            if (kind == Kind.REQUIRES_REVIEW)
                                placed.put(
                                        name,
                                        "Screenings".equals(heading)
                                                        || !immunizationDeclared
                                                                && ("PAPMAM".equals(layout)
                                                                        || "history"
                                                                                .equals(layout))
                                                ? Kind.NON_IMMUNIZATION
                                                : Kind.IMMUNIZATION);
                            extracted.put(name, new Definition(name, healthType));
                            if (types.putIfAbsent(name, kind) != null) reject();
                        }

                        @Override
                        public void endElement(String uri, String local, String qualified) {
                            depth--;
                        }

                        @Override
                        public void characters(char[] text, int start, int length)
                                throws org.xml.sax.SAXException {
                            for (int i = start; i < start + length; i++)
                                if (!Character.isWhitespace(text[i])) reject();
                        }

                        @Override
                        public void error(org.xml.sax.SAXParseException failed)
                                throws org.xml.sax.SAXException {
                            reject();
                        }

                        @Override
                        public void fatalError(org.xml.sax.SAXParseException failed)
                                throws org.xml.sax.SAXException {
                            reject();
                        }

                        private void reject() throws org.xml.sax.SAXException {
                            throw new org.xml.sax.SAXException(
                                    "CDS_EXPORT_PREVENTION_CLASSIFICATION_INVALID");
                        }
                    };
            reader.setContentHandler(handler);
            reader.setErrorHandler(handler);
            reader.parse(new org.xml.sax.InputSource(new ByteArrayInputStream(xml)));
            if (types.isEmpty()) invalid();
        } catch (org.xml.sax.SAXException
                | javax.xml.parsers.ParserConfigurationException
                | RuntimeException failed) {
            throw new IOException("CDS_EXPORT_PREVENTION_CLASSIFICATION_INVALID");
        }
        definitions = Map.copyOf(extracted);
        configured = Map.copyOf(types);
        configuredReviews = Map.copyOf(reviewRules);
        placements = Map.copyOf(placed);
        catchAll = Set.copyOf(catchAllNames);
        // The clinic's vaccine catalogue is vocabulary, not rows of a chart: no count or size
        // of it refuses a patient.
        var rows = new TreeMap<String, CdsExportCapturedTextRowDto>();
        for (var row : catalogue) {
            if (row == null) invalid();
            Set<String> columns =
                    switch (row.table()) {
                        case "CVCImmunization" -> VACCINE_COLUMNS;
                        case "CVCMapping" -> MAPPING_COLUMNS;
                        default -> Set.of();
                    };
            if (columns.isEmpty()
                    || !row.fields().keySet().equals(columns)
                    || !row.exactNumbers().isEmpty()) invalid();
            String id = row.fields().get("id");
            try {
                int number = Integer.parseInt(id);
                if (!Integer.toString(number).equals(id)
                        || !CdsExportPatientTableSourceReader.key(number).equals(row.recordKey()))
                    invalid();
            } catch (NumberFormatException failed) {
                invalid();
            }
            if (rows.putIfAbsent(row.table() + ":" + row.recordKey(), row) != null) invalid();
            for (String value : row.fields().values())
                if (value != null) {
                    if (!CdsExportNativeFieldAssessments.legal(value, 255)) invalid();
                }
            for (String field :
                    row.table().equals("CVCMapping")
                            ? Set.of("preferCVC")
                            : Set.of("generic", "ispa")) {
                String value = row.fields().get(field);
                if (value != null && !Set.of("0", "1").contains(value)) invalid();
            }
        }
        var names = new HashSet<String>();
        var codes = new HashSet<String>();
        var generics = collectVaccines(rows.values(), names, codes);
        var unresolved = resolveMappings(rows.values(), names, codes);
        // Only an unambiguous generic with no XML declaration can prove
        // the importer's exact picklist-name fallback. Never use an alias.
        generics.keySet().removeAll(definitions.keySet());
        generics.keySet().removeAll(unresolved);
        unconfiguredGenerics = Set.copyOf(generics.keySet());
        vaccineNames = Set.copyOf(names);
        vaccineCodes = Set.copyOf(codes);
        unresolvedMappings = Set.copyOf(unresolved);
        var digest = digest();
        try (var data =
                new DataOutputStream(
                        new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
            frame(data, "CDS_EXPORT_PREVENTION_CATALOGUE_V1");
            for (var row : rows.values()) {
                frame(data, row.table());
                frame(data, row.recordKey());
                for (var entry : new TreeMap<>(row.fields()).entrySet()) {
                    frame(data, entry.getKey());
                    frame(data, entry.getValue());
                }
            }
        }
        catalogueSha256 = HexFormat.of().formatHex(digest.digest());
    }

    private static Map<String, String> collectVaccines(
            Collection<CdsExportCapturedTextRowDto> rows, Set<String> names, Set<String> codes) {
        var generics = new HashMap<String, String>();
        for (var row : rows) {
            if (!row.table().equals("CVCImmunization")) continue;
            String name = row.fields().get("picklistName"), code = row.fields().get("snomedConceptId");
            add(names, name);
            add(codes, code);
            if ("1".equals(row.fields().get("generic"))
                    && org.apache.commons.lang3.StringUtils.isNotBlank(name)) {
                // As in PreventionCatalogue, a missing code on any row makes the name uncertain.
                generics.merge(name, org.apache.commons.lang3.StringUtils.defaultIfBlank(code, ""),
                        (first, next) -> first.equals(next) ? first : "");
            }
        }
        generics.values().removeIf(String::isEmpty);
        return generics;
    }

    private static Set<String> resolveMappings(
            Collection<CdsExportCapturedTextRowDto> rows, Set<String> names, Set<String> codes)
            throws IOException {
        var unresolved = new HashSet<String>();
        // Distinct physical rows still belong to the catalogue digest. For
        // classification, only identical codes and nullable preferences agree.
        record Mapping(String code, String preference) {}
        var mappings = new HashMap<String, Mapping>();
        for (var row : rows) {
            if (!row.table().equals("CVCMapping")) continue;
            String name = row.fields().get("oscarName"), code = row.fields().get("cvcSnomedId");
            if (name == null || name.isEmpty())
                throw new IOException("CDS_EXPORT_PREVENTION_CLASSIFICATION_INVALID");
            var mapping = new Mapping(code, row.fields().get("preferCVC"));
            var previous = mappings.putIfAbsent(name, mapping);
            if (previous != null && !previous.equals(mapping)) unresolved.add(name);
        }
        mappings.forEach((name, mapping) -> {
            if (codes.contains(mapping.code()) && !unresolved.contains(name)) names.add(name);
            else unresolved.add(name);
        });
        return unresolved;
    }

    public String sourceManifestSha256() {
        if (sourceManifestSha256 == null)
            throw new IllegalStateException("CDS_EXPORT_PREVENTION_CLASSIFIER_UNBOUND");
        return sourceManifestSha256;
    }

    public String configurationSha256() {
        return configurationSha256;
    }

    public String catalogueSha256() {
        return catalogueSha256;
    }

    public java.util.Optional<Definition> definition(String nativeType) {
        return java.util.Optional.ofNullable(
                nativeType == null ? null : definitions.get(nativeType));
    }

    /** Type evidence for an unchanged imported row only. Native exports use the XML declaration. */
    String importedType(String nativeType) {
        if (nativeType == null) return null;
        if (unconfiguredGenerics.contains(nativeType)) return nativeType;
        return definition(nativeType).map(Definition::healthCanadaType).orElse(null);
    }

    public Decision classify(String nativeType, String nativeSnomed) {
        Kind configuredKind = nativeType == null ? null : configured.get(nativeType);
        boolean byName = nativeType != null && vaccineNames.contains(nativeType),
                byCode = nativeSnomed != null && vaccineCodes.contains(nativeSnomed);
        Rule configuredReview = nativeType == null ? null : configuredReviews.get(nativeType);
        if (configuredReview == Rule.UNSUPPORTED_LAYOUT
                || configuredReview == Rule.CONFLICTING_CATEGORY)
            return new Decision(Kind.REQUIRES_REVIEW, configuredReview);
        if (nativeType != null && unresolvedMappings.contains(nativeType))
            return new Decision(Kind.REQUIRES_REVIEW, Rule.UNRESOLVED_CVC_MAPPING);
        if (configuredKind == Kind.NON_IMMUNIZATION && (byName || byCode))
            return new Decision(Kind.REQUIRES_REVIEW, Rule.CONFLICTING_CATEGORY);
        if (configuredKind == Kind.IMMUNIZATION)
            return new Decision(
                    Kind.IMMUNIZATION,
                    catchAll.contains(nativeType)
                            ? Rule.CATCH_ALL_INJECTION
                            : Rule.CONFIGURED_IMMUNIZATION);
        if (byName || byCode) return new Decision(Kind.IMMUNIZATION, Rule.CVC_IMMUNIZATION);
        // AddPreventionController accepts RH without a configured item (the Rh Immune Globulin form).
        if (configuredKind == null && RH_TYPE.equals(nativeType))
            return new Decision(Kind.IMMUNIZATION, Rule.RH_IMMUNE_GLOBULIN);
        if (configuredKind == Kind.NON_IMMUNIZATION)
            return nativeSnomed == null || nativeSnomed.isEmpty()
                    ? new Decision(Kind.NON_IMMUNIZATION, Rule.CONFIGURED_NON_IMMUNIZATION)
                    : new Decision(Kind.REQUIRES_REVIEW, Rule.UNRESOLVED_NON_IMMUNIZATION_CODE);
        return new Decision(
                Kind.REQUIRES_REVIEW,
                configuredReview == Rule.CATEGORY_NOT_PROVEN
                        ? Rule.CATEGORY_NOT_PROVEN
                        : Rule.UNKNOWN_TYPE);
    }

    /**
     * The category a row is exported in. A decision {@link #classify} reaches is kept; a row it
     * leaves for review is placed by a documented rule instead, so no prevention row holds the
     * patient for its category (they did, as {@code CATEGORY_NOT_PROVEN}, {@code UNKNOWN_TYPE},
     * {@code UNSUPPORTED_LAYOUT}, {@code CONFLICTING_CATEGORY}, {@code UNRESOLVED_CVC_MAPPING} and
     * {@code UNRESOLVED_NON_IMMUNIZATION_CODE}). Whatever the placement, the complete row travels
     * in {@code CARLOS.Prevention.Source.v1}. An import receipt that proves a row was written from
     * a CDS Immunizations element still makes it an immunization ({@link
     * CdsExportPreventionScopePlanner}), before this placement.
     *
     * @return a decision of kind {@link Kind#IMMUNIZATION} or {@link Kind#NON_IMMUNIZATION}
     */
    public Decision place(String nativeType, String nativeSnomed) {
        var decision = classify(nativeType, nativeSnomed);
        if (decision.kind() != Kind.REQUIRES_REVIEW) return decision;
        Kind configuredKind = nativeType == null ? null : configured.get(nativeType);
        if (configuredKind == Kind.IMMUNIZATION)
            // The configured vaccine determines placement even when imported
            // mappings disagree or refer to a missing catalogue concept.
            return new Decision(
                    Kind.IMMUNIZATION,
                    catchAll.contains(nativeType)
                            ? Rule.CATCH_ALL_INJECTION
                            : Rule.CONFIGURED_IMMUNIZATION);
        if (configuredKind == Kind.NON_IMMUNIZATION)
            // A configured screening the catalogue also names, or one recorded with a SNOMED
            // concept: the configuration places it, and the catalogue value is carried.
            return new Decision(Kind.NON_IMMUNIZATION, Rule.CONFIGURED_OVER_CATALOGUE);
        Kind placed = nativeType == null ? null : placements.get(nativeType);
        if (placed != null) return new Decision(placed, Rule.CONFIGURED_HEADING_AND_FORM);
        // Not configured: a vaccine the catalogue still names by its name or concept (a mapping
        // whose own concept is missing is not used), or an unconfigured type.
        boolean catalogued =
                nativeType != null && vaccineNames.contains(nativeType)
                        || nativeSnomed != null && vaccineCodes.contains(nativeSnomed);
        return new Decision(
                Kind.IMMUNIZATION, catalogued ? Rule.CVC_IMMUNIZATION : Rule.UNCONFIGURED_TYPE);
    }

    private static void add(Set<String> target, String value) {
        if (value != null && !value.isEmpty()) target.add(value);
    }

    private static void frame(DataOutputStream output, String value) throws IOException {
        if (value == null) {
            output.writeInt(-1);
            return;
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        output.writeInt(bytes.length);
        output.write(bytes);
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException failed) {
            throw new IllegalStateException(failed);
        }
    }

    private static String sha256(byte[] bytes) {
        return HexFormat.of().formatHex(digest().digest(bytes));
    }

    private static void invalid() throws IOException {
        throw new IOException("CDS_EXPORT_PREVENTION_CLASSIFICATION_INVALID");
    }

    @Override
    public String toString() {
        return "CdsExportPreventionClassifier[protected]";
    }
}
