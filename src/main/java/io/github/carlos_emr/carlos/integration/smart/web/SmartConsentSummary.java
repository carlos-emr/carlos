/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import io.github.carlos_emr.carlos.integration.smart.protocol.SmartScopeParser;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What an application asks for, in the groups and words of the consent page.
 *
 * <p>A {@code patient/} scope reaches the patient of the launch only. A {@code user/} or
 * {@code system/} scope reaches every patient whose chart the clinician may open.</p>
 *
 * @param thisPatient   records of the patient of the launch
 * @param allPatients   records of every patient the clinician may open
 * @param clinic        records that belong to no patient
 * @param identity      whether the application learns who the clinician is
 * @param openChart     whether the application learns which chart it was opened from
 * @param stayConnected whether the application may renew its access without a new question
 * @since 2026-12-25
 */
public record SmartConsentSummary(
        List<Entry> thisPatient,
        List<Entry> allPatients,
        List<Entry> clinic,
        boolean identity,
        boolean openChart,
        boolean stayConnected) {

    private static final String EVERYTHING = "all";

    /** The page's name for each FHIR type that a scope may name. */
    private static final Map<String, String> RECORDS = Map.ofEntries(
            Map.entry("*", EVERYTHING),
            Map.entry("Patient", "patient"),
            Map.entry("Practitioner", "providers"),
            Map.entry("PractitionerRole", "providers"),
            Map.entry("Organization", "clinics"),
            Map.entry("Location", "clinics"),
            Map.entry("HealthcareService", "clinics"),
            Map.entry("ServiceRequest", "referrals"),
            Map.entry("Task", "referrals"),
            Map.entry("Communication", "messages"),
            Map.entry("Bundle", "messages"),
            Map.entry("MessageHeader", "messages"),
            Map.entry("OperationOutcome", "messages"),
            Map.entry("DocumentReference", "documents"),
            Map.entry("Binary", "documents"),
            Map.entry("Appointment", "appointments"),
            Map.entry("Encounter", "visits"),
            Map.entry("Condition", "diagnoses"),
            Map.entry("AllergyIntolerance", "allergies"),
            Map.entry("MedicationRequest", "medications"),
            Map.entry("MedicationStatement", "medications"),
            Map.entry("Observation", "results"),
            Map.entry("DiagnosticReport", "results"),
            Map.entry("Immunization", "immunizations"),
            Map.entry("Questionnaire", "questionnaires"),
            Map.entry("QuestionnaireResponse", "questionnaireAnswers"),
            Map.entry("Consent", "consents"));

    private static final Set<String> CLINIC_RECORDS = Set.of("providers", "clinics", "questionnaires");

    /**
     * One line of the page.
     *
     * @param recordKey  message key of the kind of record
     * @param actionKeys message keys of what the application may do with it
     */
    public record Entry(String recordKey, List<String> actionKeys) {
    }

    /**
     * Sorts the requested scopes into the groups of the consent page.
     *
     * @param scopes List&lt;String&gt; validated scope tokens
     * @return SmartConsentSummary groups in the order of the request
     */
    static SmartConsentSummary of(List<String> scopes) {
        Map<String, String> thisPatient = new LinkedHashMap<>();
        Map<String, String> allPatients = new LinkedHashMap<>();
        Map<String, String> clinic = new LinkedHashMap<>();
        for (String token : scopes) {
            SmartScopeParser.ParsedScope scope = SmartScopeParser.parseSingle(token);
            if (scope.special()) {
                continue;
            }
            // A type without a name here is announced as everything: too much rather than too little.
            String kind = RECORDS.getOrDefault(scope.resourceType(), EVERYTHING);
            Map<String, String> group = CLINIC_RECORDS.contains(kind) ? clinic
                    : "patient".equals(scope.context()) ? thisPatient : allPatients;
            group.merge(kind, scope.cruds(), String::concat);
        }
        return new SmartConsentSummary(entries(thisPatient), entries(allPatients), entries(clinic),
                scopes.contains("openid") || scopes.contains("fhirUser"),
                scopes.stream().anyMatch(scope -> scope.equals("launch") || scope.startsWith("launch/")),
                scopes.contains("offline_access"));
    }

    /** Writes a duration in units that read the same in every language of CARLOS, such as "7 h 30 min". */
    static String format(Duration duration) {
        long minutes = duration.plusSeconds(59).toMinutes();
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours == 0) {
            return rest + " min";
        }
        return rest == 0 ? hours + " h" : hours + " h " + rest + " min";
    }

    private static List<Entry> entries(Map<String, String> group) {
        List<Entry> entries = new ArrayList<>();
        group.forEach((kind, cruds) -> {
            List<String> actions = new ArrayList<>();
            if (cruds.contains("r") || cruds.contains("s")) {
                actions.add("smart.consent.action.view");
            }
            if (cruds.contains("c")) {
                actions.add("smart.consent.action.add");
            }
            if (cruds.contains("u")) {
                actions.add("smart.consent.action.change");
            }
            if (cruds.contains("d")) {
                actions.add("smart.consent.action.delete");
            }
            entries.add(new Entry("smart.consent.record." + kind, List.copyOf(actions)));
        });
        return List.copyOf(entries);
    }
}
