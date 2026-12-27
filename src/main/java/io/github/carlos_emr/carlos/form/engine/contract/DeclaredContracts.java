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
package io.github.carlos_emr.carlos.form.engine.contract;

import io.github.carlos_emr.carlos.form.engine.contract.OperationContract.Kind;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract.Port;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract.Privilege;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Compile-time declarations of all 33 clinical operations, 14 link targets, and all chart facts, with zero runtime DAO
 * or catalog dependencies. Both the package compiler and the offline CLI verifier use these exact declarations, and the
 * runtime operations and link catalogue bind to the same constants so they cannot diverge.
 */
@Component
public final class DeclaredContracts implements OperationContracts, FactSchema {
    private static final String WITHHELD = "withheld";
    private static final String INSTRUCTIONS = "instructions";
    private static final String WORDINGS = "wordings";
    private static final String UNITS = "units";
    private static final String OTHER_UNIT = "otherUnit";
    private static final String READING = "reading";
    private static final String STATUS = "status";
    private static final String REMARK = "remark";
    private static final String ANY = "any";
    private static final String UNITLESS = "unitless";
    private static final String DEFINITIONS = "definitions";
    private static final Set<String> DEFINITION_FIELDS = Set.of("type", "instruction", "name", "description", "rule", "least", "most", "words", "pressure", "date", "replaces");
    private static final String DEFINITION_WORDS = "[\\p{L}\\p{N} /-]++(?:\\|[\\p{L}\\p{N} /-]++)*+";

    /** Provider directory numbers that a clinician can bill or refer under. */
    public static final Set<String> PROVIDER_NUMBERS = Set.of("ohipNumber", "practitionerNumber", "billingNumber", "rmaNumber", "hsoNumber");

    public static final Contract MEASUREMENT_LATEST = Contract.of(Kind.READ, "measurement.latest@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types", INSTRUCTIONS).agreeing(DeclaredContracts::requireMeasurementInstructions).agreeing(DeclaredContracts::requireMeasurementUnits)
            .explaining(DeclaredContracts::measurementExplanations).reasoning(DeclaredContracts::measurementOtherUnits).optional(ValueType.DATE, "onOrBefore")
            .option(ValueType.TEXTS, UNITS).option(ValueType.TEXT, "by").option(ValueType.ROWS, WORDINGS)
            .givesNumber(ValueType.TEXT, "type").gives(ValueType.TEXT, "value", OTHER_UNIT, READING, "unit", "instruction", STATUS, REMARK, "comments", "id", "time")
            .gives(ValueType.DATE, "date", "entered").rows();

    public static final Contract MEASUREMENT_HISTORY = Contract.of(Kind.READ, "measurement.history@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types", INSTRUCTIONS).agreeing(DeclaredContracts::requireMeasurementInstructions).agreeing(DeclaredContracts::requireMeasurementUnits)
            .explaining(DeclaredContracts::measurementHistoryExplanations).reasoning(DeclaredContracts::measurementOtherUnits).optional(ValueType.DATE, "since", "until")
            .option(ValueType.TEXTS, UNITS).option(ValueType.DECIMAL, "limit").option(ValueType.TEXT, "order").option(ValueType.ROWS, WORDINGS)
            .givesNumber(ValueType.TEXT, "type").gives(ValueType.TEXT, "value", OTHER_UNIT, READING, "unit", "instruction", STATUS, REMARK, "comments", "id", "time")
            .gives(ValueType.DATE, "date", "entered").gives(ValueType.BOOLEAN, "more").rows();

    public static final Contract MEASUREMENT_TYPE = Contract.of(Kind.LOOKUP, "measurement.type@1").needs("_measurement", "r")
            .required(ValueType.TEXTS, "types", INSTRUCTIONS).option(ValueType.ROWS, WORDINGS).agreeing(DeclaredContracts::requireMeasurementInstructions)
            .explaining(fixed -> leavesUnitOpen(fixed) ? Map.of("least", "instruction", "most", "instruction") : Map.of())
            .givesNumber(ValueType.TEXT, "type").gives(ValueType.TEXT, "name", "description", "instruction", "rule").gives(ValueType.DECIMAL, "least", "most", "longest")
            .gives(ValueType.BOOLEAN, "numeric").rows();

    public static final Contract MEASUREMENT_APPEND = Contract.of(Kind.WRITE, "measurement.append@1").needs("_measurement", "w")
            .required(ValueType.TEXT, "type", "value").required(ValueType.DATE, "date").stated(ValueType.TEXT, "instruction").detail(ValueType.TEXT, "comments")
            .option(ValueType.ROWS, WORDINGS, DEFINITIONS).agreeing(DeclaredContracts::requireMeasurementTables)
            .gives(ValueType.TEXT, "id", "leftOut").changes("measurement.latest@1", "measurement.history@1", "measurement.type@1").single();

    public static final Contract MEDICATION_LIST = Contract.of(Kind.READ, "medication.list@1").needs("_rx", "r").needs("_demographic", "r")
            .fixed(ValueType.TEXT, "scope").option(ValueType.TEXT, "order").option(ValueType.BOOLEAN, "inEffect", "capitals", "review")
            .givesNumber(ValueType.TEXT, "atc", "durationUnit").gives(ValueType.TEXT, "id", "name", "summary", "instructions", "dose", "schedule", "frequency", "route", "startText", "provider",
                    "duration", "quantity", "repeats", "product", "directions", "reason", "minimumOnly", "maximumOnly", "writtenQuantity", "chartQuantity", "writtenRepeats", "chartRepeats",
                    "version", "listVersion")
            .gives(ValueType.DATE, "startDate", "endDate").gives(ValueType.BOOLEAN, "longTerm", "prn", "noSubs", "imported", "inEffect", "unitUnconfirmed").rows();

    public static final Contract MEDICATION_REVIEW = Contract.of(Kind.WRITE, "medication.review@1").needs("_rx", "r").needs("_demographic", "r")
            .needsWhen(fixed -> Boolean.TRUE.equals(fixed.get("withAllergies")) ? List.of(new Privilege("_allergy", "r")) : List.of())
            .detail(ValueType.TEXT, "listVersion", "allergyVersion").detail(ValueType.TEXTS, "versions", "products", "directions", "reasons")
            .option(ValueType.BOOLEAN, "withAllergies").gives(ValueType.TEXT, "id").gives(ValueType.DECIMAL, "medications").single();

    public static final Contract WRITTEN_REPEATS = Contract.of(Kind.LOOKUP, "medication.writtenRepeats@1").needsOpenForm("r").stated(ValueType.TEXTS, "prescriptions", "repeats")
            .gives(ValueType.TEXT, "prescription", "repeats", "written").rows();

    public static final Contract ALLERGY_LIST = Contract.of(Kind.READ, "allergy.list@1").needs("_allergy", "r").option(ValueType.BOOLEAN, "capitals")
            .givesNumber(ValueType.TEXT, "typeCode", "severityCode").gives(ValueType.TEXT, "id", "description", "type", "reaction", "severity", "startText", "summary", "listVersion")
            .gives(ValueType.DATE, "startDate", "entered").rows();

    public static final Contract ISSUE_LIST = Contract.of(Kind.READ, "issue.list@1").needs("_eChart", "r").needs("_casemgmt.issues", "r")
            .optional(ValueType.TEXTS, "codes").option(ValueType.BOOLEAN, "resolved")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.TEXT, "system", "description").gives(ValueType.DATE, "date")
            .gives(ValueType.BOOLEAN, "resolved", "acute", "certain", "major", WITHHELD).rows();

    public static final Contract NOTE_BY_ISSUE = Contract.of(Kind.READ, "note.byIssue@1").needs("_eChart", "r").needs("_casemgmt.notes", "r")
            .fixed(ValueType.TEXTS, "issues").givesNumber(ValueType.TEXT, "issue").gives(ValueType.TEXT, "text", "provider").gives(ValueType.DATE, "date")
            .gives(ValueType.BOOLEAN, WITHHELD).rows();

    public static final Contract PREVENTION_LIST = Contract.of(Kind.READ, "prevention.list@1").needs("_prevention", "r")
            .optional(ValueType.TEXTS, "types").option(ValueType.TEXT, "category", "status", "order", "withExtension").optional(ValueType.TEXT, "extensionValue")
            .gives(ValueType.TEXT, "id", "name", "category", "dateText", "status", "statusText", "provider").givesNumber(ValueType.TEXT, "type", "providerNumber", "extension.*")
            .gives(ValueType.DATE, "date", "nextDate").gives(ValueType.BOOLEAN, "never", "uncertain").rows();

    public static final Contract PREVENTION_APPEND = Contract.of(Kind.WRITE, "prevention.append@1").needs("_prevention", "w")
            .fixed(ValueType.TEXT, "type").required(ValueType.TEXT, "status", "provider").optional(ValueType.DATE, "date").optional(ValueType.TEXT, "dateText").detail(ValueType.TEXT, "extension.*")
            .detail(ValueType.DATE, "nextDate").detail(ValueType.BOOLEAN, "never").option(ValueType.BOOLEAN, "unlisted")
            .option(ValueType.TEXT, "withExtension", "episodeType").together("episodeType", "withExtension")
            .gives(ValueType.TEXT, "id").changes("prevention.list@1").single();

    public static final Contract PREVENTION_RETIRE = Contract.of(Kind.WRITE, "prevention.retire@1").needs("_prevention", "w")
            .required(ValueType.TEXT, "id").fixed(ValueType.TEXTS, "types").option(ValueType.TEXT, "withExtension", "episodeType").optional(ValueType.TEXT, "extensionValue")
            .together("episodeType", "withExtension").gives(ValueType.TEXT, "id").changes("prevention.list@1").single();

    public static final Contract EPISODE_CURRENT = Contract.of(Kind.READ, "episode.current@1").needs("_form", "r").fixed(ValueType.TEXT, "type").optional(ValueType.TEXT, "id")
            .gives(ValueType.TEXT, "id", "state").givesNumber(ValueType.TEXT, "providerNumber").gives(ValueType.DATE, "startDate", "dueDate").gives(ValueType.BOOLEAN, "closed").single();

    public static final Contract EPISODE_LIST = Contract.of(Kind.READ, "episode.list@1").needs("_form", "r").fixed(ValueType.TEXT, "type")
            .gives(ValueType.TEXT, "id", "state").givesNumber(ValueType.TEXT, "providerNumber").gives(ValueType.DATE, "startDate", "dueDate").rows();

    public static final Contract EPISODE_ADVANCE = Contract.of(Kind.WRITE, "episode.advance@1").needs("_form", "w")
            .fixed(ValueType.TEXT, "type").fixed(ValueType.TEXTS, "states").required(ValueType.TEXT, "state")
            .optional(ValueType.TEXT, "id").detail(ValueType.TEXT, "readState").detail(ValueType.DATE, "dueDate").option(ValueType.BOOLEAN, "setsDueDate")
            .gives(ValueType.TEXT, "id", "state").changes("episode.current@1", "episode.list@1").single();

    public static final Contract LAB_RESULTS = Contract.of(Kind.READ, "lab.results@1").needs("_lab", "r")
            .fixed(ValueType.TEXTS, "codes").optional(ValueType.DATE, "since", "until")
            .option(ValueType.TEXT, "origin").option(ValueType.BOOLEAN, "numeric", "onePerDay").option(ValueType.DECIMAL, "limit")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.TEXT, "id", "value", "unit", "range", "abnormal", "status", "statusText", "labId", "origin", "issue", "reason", "reported")
            .explaining(_ -> Map.of("reported", "reason"))
            .gives(ValueType.DATE, "date").gives(ValueType.BOOLEAN, "more").rows();

    public static final Contract LINKED_REPORT = Contract.of(Kind.READ, "document.linked@1").needs("_lab", "r")
            .fixed(ValueType.TEXT, "kind").option(ValueType.BOOLEAN, "linkedOnly").option(ValueType.DECIMAL, "limit")
            .gives(ValueType.TEXT, "id", "name", "status").gives(ValueType.DATE, "date").gives(ValueType.BOOLEAN, "linked").rows();

    public static final Contract REQUISITION_LINK = Contract.of(Kind.WRITE, "requisition.link@1").needs("_lab", "w").needsRecord()
            .required(ValueType.TEXT, "report").required(ValueType.DATE, "requested").gives(ValueType.TEXT, "id").changes("document.linked@1").single();

    public static final Contract BILLING_EMPLOYERS = Contract.of(Kind.READ, "billing.employers@1").needs("_billing", "r")
            .gives(ValueType.TEXT, "name", "address", "city").givesNumber(ValueType.TEXT, "area", "phone").rows();

    public static final Contract BILLING_CLAIMS = Contract.of(Kind.READ, "billing.claims@1").needs("_billing", "r")
            .gives(ValueType.TEXT, "employer", "employerAddress", "employerCity")
            .givesNumber(ValueType.TEXT, "number", "diagnosis", "bodyPart", "side", "natureOfInjury", "employerArea", "employerPhone")
            .gives(ValueType.DATE, "injuryDate").rows();

    public static final Contract BILLING_SERVICES = Contract.of(Kind.READ, "billing.services@1").needs("_billing", "r")
            .fixed(ValueType.TEXTS, "codes").optional(ValueType.DATE, "since").option(ValueType.DECIMAL, "limit")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.DATE, "date").rows();

    public static final Contract CLAIM_REPORT = Contract.of(Kind.WRITE, "billing.claimReport@1").needs("_billing", "w").needs("_demographic", "r")
            .fixed(ValueType.TEXT, "kind").required(ValueType.TEXT, "provider").required(ValueType.DATE, "serviceDate", "injuryDate")
            .detail(ValueType.DATE, "returnDate", "estimateDate").detail(ValueType.BOOLEAN, "needed").detail(ValueType.TEXT, "field.*")
            .gives(ValueType.TEXT, "id").changes("billing.claims@1", "billing.employers@1").single();

    public static final Contract PROVIDER_DIRECTORY = Contract.of(Kind.LOOKUP, "directory.provider@1").needsOpenForm("r")
            .optional(ValueType.TEXT, "number", "query").option(ValueType.TEXT, "type").option(ValueType.BOOLEAN, "active").option(ValueType.TEXTS, "withNumber").option(ValueType.DECIMAL, "limit")
            .agreeing(DeclaredContracts::requireProviderNumbers)
            .gives(ValueType.TEXT, "lastName", "firstName", "formattedName", "title", "type", "specialty").givesNumber(ValueType.TEXT, "number", "phone", "fax")
            .givesNumber(ValueType.TEXT, "billingNumber", "hsoNumber", "ohipNumber", "practitionerNumber", "rmaNumber")
            .gives(ValueType.BOOLEAN, "active", "more").rows();

    public static final Contract SPECIALIST_DIRECTORY = Contract.of(Kind.LOOKUP, "directory.specialist@1").needsOpenForm("r")
            .detail(ValueType.TEXT, "query").optional(ValueType.TEXT, "number", "specialty")
            .gives(ValueType.TEXT, "id", "lastName", "firstName", "formattedName", "title", "address", "specialty", "warning").givesNumber(ValueType.TEXT, "number", "phone", "fax").gives(ValueType.BOOLEAN, "more").rows();

    public static final Contract DIRECTORY_HEADER = Contract.of(Kind.LOOKUP, "directory.letterhead@1").needsOpenForm("r")
            .option(ValueType.TEXTS, "kinds")
            .gives(ValueType.TEXT, "kind", "name", "address", "city", "province", "postal", "fullAddress").givesNumber(ValueType.TEXT, "code", "phone", "fax").rows();

    public static final Contract CODE_SEARCH = Contract.of(Kind.LOOKUP, "code.search@1").needsOpenForm("r")
            .fixed(ValueType.TEXT, "system").optional(ValueType.TEXT, "query").option(ValueType.BOOLEAN, "exact").option(ValueType.DECIMAL, "limit")
            .givesNumber(ValueType.TEXT, "code").gives(ValueType.TEXT, "description", "group", "note").gives(ValueType.BOOLEAN, "inactive", "more").rows();

    public static final Contract PRESET_ANSWERS = Contract.of(Kind.LOOKUP, "preset.answers@1").needsOpenForm("r").required(ValueType.TEXT, "name")
            .gives(ValueType.TEXT, "question", "issue").givesNumber(ValueType.TEXT, "value").givesNumber(ValueType.TEXTS, "values").gives(ValueType.BOOLEAN, "checked").rows();

    public static final Contract CARE_TEAM = Contract.of(Kind.READ, "careTeam.member@1").needs("_demographic", "r")
            .fixed(ValueType.TEXT, "role").option(ValueType.TEXT, "noteName", "notePhone", "noteFax")
            .gives(ValueType.TEXT, "name", "source").givesNumber(ValueType.TEXT, "phone", "fax").rows();

    public static final Contract ENCOUNTER_APPEND = Contract.of(Kind.WRITE, "encounter.append@1").needs("_form", "w")
            .required(ValueType.TEXT, "text").gives(ValueType.TEXT, "text").single();

    public static final Contract FORM_EARLIER = Contract.of(Kind.READ, "form.earlier@1").needs("_form", "r")
            .fixed(ValueType.TEXT, "form").fixed(ValueType.TEXTS, "fields")
            .option(ValueType.TEXT, "group", "distinctBy", "order").option(ValueType.BOOLEAN, "changes").option(ValueType.DECIMAL, "limit")
            .agreeing(fixed -> {
                if (Boolean.TRUE.equals(fixed.get("changes")) && (fixed.containsKey("group") || fixed.containsKey("distinctBy"))) {
                    throw new IllegalArgumentException("changes looks at single answers of every record, not at a group or at distinctBy");
                }
                if (fixed.containsKey("order")) {
                    String order = blankToNull(fixed.get("order") instanceof String text ? text : null);
                    if (order == null || !List.of("edited", "created").contains(order)) {
                        throw new IllegalArgumentException("Unknown value for order");
                    }
                }
            })
            .gives(ValueType.TEXT, "id", "row", "author", "origin").givesNumber(ValueType.TEXT, "answer.*").gives(ValueType.DATE, "created", "edited")
            .gives(ValueType.BOOLEAN, WITHHELD, "more").rows();

    public static final Contract FORM_RECORDED = Contract.of(Kind.READ, "form.recorded@1").needs("_form", "r")
            .fixed(ValueType.TEXT, "source").option(ValueType.TEXTS, "columns").option(ValueType.TEXT, "order")
            .gives(ValueType.TEXT, "id").givesNumber(ValueType.TEXT, "value.*").gives(ValueType.DATE, "date").single();

    public static final Contract ORDERING_PRACTITIONER = Contract.of(Kind.READ, "directory.orderingPractitioner@1").needs("_demographic", "r")
            .fixed(ValueType.TEXT, "siteOverride", "unnumbered").option(ValueType.BOOLEAN, "requireChartProvider")
            .gives(ValueType.TEXT, "name", "specialty", "source", "warning", "siteWarning").givesNumber(ValueType.TEXT, "billingNumber", "siteNumber").single();

    public static final List<Contract> CONTRACTS = List.of(
            MEASUREMENT_LATEST, MEASUREMENT_HISTORY, MEASUREMENT_TYPE, MEASUREMENT_APPEND,
            MEDICATION_LIST, MEDICATION_REVIEW, WRITTEN_REPEATS, ALLERGY_LIST,
            ISSUE_LIST, NOTE_BY_ISSUE, PREVENTION_LIST, PREVENTION_APPEND, PREVENTION_RETIRE,
            EPISODE_CURRENT, EPISODE_LIST, EPISODE_ADVANCE, LAB_RESULTS, LINKED_REPORT, REQUISITION_LINK,
            BILLING_EMPLOYERS, BILLING_CLAIMS, BILLING_SERVICES, CLAIM_REPORT,
            PROVIDER_DIRECTORY, SPECIALIST_DIRECTORY, DIRECTORY_HEADER, CODE_SEARCH, PRESET_ANSWERS,
            CARE_TEAM, ENCOUNTER_APPEND, FORM_EARLIER, FORM_RECORDED, ORDERING_PRACTITIONER);

    private static final Map<String, Contract> BY_ID;

    private static final Port TEXT = new Port(ValueType.TEXT, false, false);
    private static final Port NAME = new Port(ValueType.TEXT, true, true);

    public static final Map<String, LinkContract> LINKS = Map.ofEntries(
            Map.entry("encounter", new LinkContract(Map.of(), read("_eChart"))),
            Map.entry("consultation.new", new LinkContract(Map.of(), List.of(new Privilege("_eChart", "r"), new Privilege("_con", "w")))),
            Map.entry("measurement.history", new LinkContract(Map.of("type", TEXT), read("_measurement"))),
            Map.entry("medication.list", new LinkContract(Map.of(), read("_rx"))),
            Map.entry("prevention.list", new LinkContract(Map.of(), read("_prevention"))),
            Map.entry("lab.results", new LinkContract(Map.of(), read("_lab"))),
            Map.entry("careTeam", new LinkContract(Map.of(), read("_demographic"))),
            Map.entry("prevention.planner", new LinkContract(Map.of(), read("_form"))),
            Map.entry("form", new LinkContract(Map.of("name", NAME, "record", TEXT), read("_form"))),
            Map.entry("form.history", new LinkContract(Map.of(), read("_form"), true)),
            Map.entry("form.view", new LinkContract(Map.of("page", TEXT), read("_form"), true)),
            Map.entry("billing.new", new LinkContract(Map.of("date", new Port(ValueType.DATE, false, false), "claimReport", TEXT), read("_billing"))),
            Map.entry("asset", new LinkContract(Map.of("path", NAME), List.of())),
            Map.entry("reference", new LinkContract(Map.of("name", NAME, "topic", new Port(ValueType.TEXT, false, true)), List.of())));

    private static final Map<String, ValueType> FACT_TYPES;
    private static final Set<String> FACT_FAMILIES = Set.of("patient.extension", "site.setting", "site.settingList", "user.setting");
    private static final Set<String> FACT_NUMBERS = Set.of("patient.hin", "patient.hinVersion", "patient.chartNo", "patient.email", "patient.phone", "patient.phoneExtension",
            "patient.phoneWork", "patient.phoneWorkExtension", "patient.phoneCell", "patient.familyDoctor.number", "patient.familyPhysician.number",
            "provider.number", "provider.ohipNumber", "provider.practitionerNumber", "provider.billingNumber", "provider.specialtyCode", "provider.phone", "provider.fax",
            "mrp.number", "mrp.ohipNumber", "mrp.practitionerNumber", "mrp.billingNumber", "mrp.specialtyCode", "mrp.phone", "mrp.fax",
            "clinic.phone", "clinic.fax", "clinic.code", "clinic.phones", "clinic.faxes", "appointment.number");

    static {
        var operations = new TreeMap<String, Contract>();
        for (var contract : CONTRACTS) {
            if (operations.putIfAbsent(contract.id(), contract) != null) {
                throw new IllegalStateException("Duplicate operation contract " + contract.id());
            }
        }
        BY_ID = Collections.unmodifiableMap(operations);

        var facts = new HashMap<String, ValueType>();
        facts.put("today", ValueType.DATE);
        facts.put("now.time", ValueType.TEXT);
        for (var name : List.of("lastName", "firstName", "middleNames", "preferredName", "aliases", "pronoun", "title", "fullName", "formattedName",
                "birthYear", "birthMonth", "birthDay", "ageText", "sex", "gender", "hin", "hinVersion", "hinType", "hinProvince",
                "chartNo", "rosterStatus", "patientStatus", "language", "spokenLanguage", "address", "city", "province", "postal", "email",
                "phone", "phoneWork", "phoneExtension", "phoneWorkExtension", "phoneCell",
                "familyDoctor.name", "familyDoctor.lastName", "familyDoctor.firstName", "familyDoctor.number",
                "familyPhysician.name", "familyPhysician.lastName", "familyPhysician.firstName", "familyPhysician.number")) {
            facts.put("patient." + name, ValueType.TEXT);
        }
        facts.put("patient.birthDate", ValueType.DATE);
        for (var role : List.of("provider", "mrp")) {
            for (var name : List.of("lastName", "firstName", "formattedName", "number", "ohipNumber", "practitionerNumber", "specialty",
                    "specialtyCode", "billingNumber", "title", "phone", "fax", "signature")) {
                facts.put(role + "." + name, ValueType.TEXT);
            }
        }
        for (var name : List.of("name", "address", "city", "province", "postal", "phone", "fax", "code")) {
            facts.put("clinic." + name, ValueType.TEXT);
        }
        facts.put("clinic.phones", ValueType.TEXTS);
        facts.put("clinic.faxes", ValueType.TEXTS);
        facts.put("appointment.number", ValueType.TEXT);
        facts.put("appointment.date", ValueType.DATE);
        facts.put("appointment.reason", ValueType.TEXT);
        facts.put("appointment.location", ValueType.TEXT);
        facts.put("site.province", ValueType.TEXT);
        FACT_TYPES = Collections.unmodifiableMap(facts);
    }

    public DeclaredContracts() { }

    @Override
    public Optional<OperationContract> find(String id) {
        return Optional.ofNullable(BY_ID.get(id));
    }

    @Override
    public Set<String> ids() {
        return BY_ID.keySet();
    }

    @Override
    public Map<String, Port> link(String target) {
        return linkParameters(target);
    }

    @Override
    public ValueType type(String name) {
        return factType(name);
    }

    @Override
    public boolean isNumber(String name) {
        return isFactNumber(name);
    }

    /** Declared parameters of a link target, or null when the target does not exist. */
    public static Map<String, Port> linkParameters(String target) {
        var known = LINKS.get(target);
        return known == null ? null : known.parameters();
    }

    /** Type of a declared chart fact, or null when unknown or unreadable setting. */
    public static ValueType factType(String name) {
        var type = FACT_TYPES.get(name);
        if (type != null) return type;
        var family = factFamily(name);
        if (family == null || FactSchema.isSetting(name) && !FactSchema.isReadableSetting(name.substring(family.length() + 1))) return null;
        return "site.settingList".equals(family) ? ValueType.TEXTS : ValueType.TEXT;
    }

    /** Extensions and settings hold whatever a site has put there, also numbers. */
    public static boolean isFactNumber(String name) {
        return FACT_NUMBERS.contains(name) || !FACT_TYPES.containsKey(name) && factFamily(name) != null;
    }

    /** All facts. The name of a family ends with {@code <key>}. */
    public static Set<String> factNames() {
        return Stream.concat(FACT_TYPES.keySet().stream(), FACT_FAMILIES.stream().map(family -> family + ".<key>")).collect(Collectors.toUnmodifiableSet());
    }

    private static String factFamily(String name) {
        return FACT_FAMILIES.stream().filter(prefix -> name.startsWith(prefix + ".") && name.length() > prefix.length() + 1)
                .findFirst().orElse(null);
    }

    private static List<Privilege> read(String object) {
        return List.of(new Privilege(object, "r"));
    }

    // ---- fixed-input contract validators shared with runtime operations

    private static void requireProviderNumbers(Map<String, Object> values) {
        if (!(values.get("withNumber") instanceof List<?> list)) return;
        for (var entry : list) {
            String text = entry instanceof String s ? blankToNull(s) : null;
            if (text != null && !PROVIDER_NUMBERS.contains(text)) {
                throw new IllegalArgumentException("withNumber names an unknown number");
            }
        }
    }

    private static void requireMeasurementInstructions(Map<String, Object> values) {
        if (values.get("types") instanceof List<?> types && values.get(INSTRUCTIONS) instanceof List<?> instructions && types.size() != instructions.size()) {
            throw new IllegalArgumentException(INSTRUCTIONS + " needs one entry for each of the types");
        }
        requireMeasurementWordings(values);
    }

    private static void requireMeasurementUnits(Map<String, Object> values) {
        if (!(values.get(UNITS) instanceof List<?> units)) {
            if (values.get(INSTRUCTIONS) instanceof List<?> instructions && instructions.contains(ANY)) {
                throw new IllegalArgumentException(UNITS + " has to give the unit of the question for each of the types, because one is read with \"" + ANY + '"');
            }
            return;
        }
        if (values.get("types") instanceof List<?> types && types.size() != units.size()) {
            throw new IllegalArgumentException(UNITS + " needs one entry for each of the types");
        }
        for (var unit : units) {
            if (!String.valueOf(unit).isEmpty() && !MeasurementUnits.isKnown(String.valueOf(unit))) {
                throw new IllegalArgumentException(UNITS + " has \"" + unit + "\", which CARLOS cannot compare. An empty text leaves it open");
            }
        }
    }

    public static void requireMeasurementWordings(Map<String, Object> values) {
        if (!(values.get(WORDINGS) instanceof List<?> rows)) return;
        for (var entry : rows) {
            Map<?, ?> row = (Map<?, ?>) entry;
            if (!(row.get("type") instanceof String type) || type.isBlank() || !(row.get("instruction") instanceof String instruction) || row.size() > 2) {
                throw new IllegalArgumentException(WORDINGS + " needs a type and an instruction in each entry");
            }
            if (ANY.equals(instruction) || UNITLESS.equals(instruction)) {
                throw new IllegalArgumentException(WORDINGS + " needs instructions of clinics");
            }
        }
    }

    public static boolean leavesUnitOpen(Map<String, Object> fixed) {
        return !(fixed.get(INSTRUCTIONS) instanceof List<?> instructions) || instructions.contains(ANY);
    }

    public static Map<String, String> measurementExplanations(Map<String, Object> fixed) {
        return leavesUnitOpen(fixed) && unitsOfAny(fixed).anyMatch(String::isEmpty) ? Map.of("value", READING) : Map.of();
    }

    public static Map<String, String> measurementHistoryExplanations(Map<String, Object> fixed) {
        var fields = new HashMap<>(measurementExplanations(fixed));
        fields.put(READING, REMARK);
        return fields;
    }

    public static Map<String, String> measurementOtherUnits(Map<String, Object> fixed) {
        return leavesUnitOpen(fixed) && unitsOfAny(fixed).anyMatch(unit -> !unit.isEmpty()) ? Map.of("value", OTHER_UNIT) : Map.of();
    }

    private static Stream<String> unitsOfAny(Map<String, Object> fixed) {
        if (!(fixed.get(UNITS) instanceof List<?> units)) return Stream.of("");
        return IntStream.range(0, units.size()).filter(at -> !(fixed.get(INSTRUCTIONS) instanceof List<?> instructions) || ANY.equals(instructions.get(at)))
                .mapToObj(at -> (String) units.get(at));
    }

    private static void requireMeasurementTables(Map<String, Object> values) {
        validateMeasurementDefinitions(values);
        requireMeasurementWordings(values);
    }

    /** Validates the {@code definitions} option of {@code measurement.append@1} without depending on JPA models. */
    public static void validateMeasurementDefinitions(Map<String, Object> values) {
        if (!(values.get(DEFINITIONS) instanceof List<?> rows)) return;
        var seen = new HashSet<String>();
        for (var entry : rows) {
            Map<?, ?> row = (Map<?, ?>) entry;
            requireDefinition(DEFINITION_FIELDS.containsAll(row.keySet()), "an unknown field");
            var least = definitionValue(row, "least", BigDecimal.class);
            var most = definitionValue(row, "most", BigDecimal.class);
            var words = definitionText(row, "words", 250);
            boolean isPressure = Boolean.TRUE.equals(definitionValue(row, "pressure", Boolean.class));
            boolean isDate = Boolean.TRUE.equals(definitionValue(row, "date", Boolean.class));
            definitionValue(row, "replaces", Boolean.class);
            requireDefinition(Stream.of(least != null || most != null, words != null, isPressure, isDate).filter(kind -> kind).count() <= 1, "limits of more than one kind");
            requireDefinition(words == null || words.matches(DEFINITION_WORDS), "words that are not separated by |");
            requireDefinition(most == null || (least == null ? most.signum() != 0 : least.compareTo(most) < 0), "limits that leave no value");
            requiredDefinitionText(row, "rule", 100);
            String type = requiredDefinitionText(row, "type", 50);
            String instruction = Objects.requireNonNullElse(definitionText(row, "instruction", 255), "");
            requiredDefinitionText(row, "name", 255);
            definitionText(row, "description", 255);
            requireDefinition(seen.add(type.toLowerCase(Locale.ROOT) + "\n" + instruction.toLowerCase(Locale.ROOT)), "a measurement twice");
        }
    }

    private static String requiredDefinitionText(Map<?, ?> row, String field, int longest) {
        String text = definitionText(row, field, longest);
        if (text == null) throw new IllegalArgumentException(DEFINITIONS + " has no " + field);
        return text;
    }

    private static String definitionText(Map<?, ?> row, String field, int longest) {
        var text = blankToNull(definitionValue(row, field, String.class));
        requireDefinition(text == null || text.length() <= longest, field + " longer than " + longest + " characters");
        return text;
    }

    private static <T> T definitionValue(Map<?, ?> row, String field, Class<T> type) {
        var value = row.get(field);
        requireDefinition(value == null || type.isInstance(value), field + " of another type");
        return type.cast(value);
    }

    private static void requireDefinition(boolean isMet, String fault) {
        if (!isMet) throw new IllegalArgumentException(DEFINITIONS + " has " + fault);
    }

    private static String blankToNull(String text) {
        if (text == null) return null;
        String trimmed = text.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
