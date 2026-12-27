/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Finds the chart in which a report from OLIS is filed when nobody chose one.
 *
 * <p>OntarioMD OLIS04.09 lets a report be filed without a person only when health number, sex, birth date and last
 * name all match ({@link OlisPatientIdentity}). Every other report waits in the inbox for somebody to match it.</p>
 *
 * @since 2026-12-25
 */
public class OlisPatientResolver {

    /**
     * The chart of a report.
     *
     * @param demographicNo Integer the chart, or {@code null} when the report has to be matched by hand
     * @param mrpProviderNo String the provider of the chart, or {@code null} for none
     */
    public record Match(Integer demographicNo, String mrpProviderNo) {
        static final Match NONE = new Match(null, null);
    }

    private final LabRoutingLookupDao lookups;
    private final DemographicDao demographics;
    private final DemographicMergeResolver merges;

    /**
     * Creates the resolver.
     *
     * @param lookups      LabRoutingLookupDao finds the charts with a health number
     * @param demographics DemographicDao reads a chart
     * @param merges       DemographicMergeResolver follows a merged chart to the one that remains
     */
    public OlisPatientResolver(
            LabRoutingLookupDao lookups, DemographicDao demographics, DemographicMergeResolver merges) {
        this.lookups = Objects.requireNonNull(lookups, "lookups");
        this.demographics = Objects.requireNonNull(demographics, "demographics");
        this.merges = Objects.requireNonNull(merges, "merges");
    }

    /**
     * Finds the chart of the patient a report names.
     *
     * @param patient PatientSnapshot the patient as the report states it (nullable)
     * @return Match the chart, or no chart when none or more than one patient agrees in all four elements
     */
    public Match resolve(PatientSnapshot patient) {
        // Merged charts are one patient, and the chart that remains takes the report. A merge that leads to no
        // single chart gives null here, which keeps the report out of every chart.
        List<Integer> charts = chartsWithHealthNumber(patient).stream()
                .map(chart -> candidate(chart, patient))
                .filter(candidate -> candidate.comparison().matched())
                .map(Candidate::chartNo)
                .distinct().toList();
        Demographic chart = charts.size() == 1 && charts.getFirst() != null
                ? demographics.getDemographicById(charts.getFirst()) : null;
        return chart == null ? Match.NONE : new Match(chart.getDemographicNo(), chart.getProviderNo());
    }

    /**
     * Finds the chart that takes a report for which somebody has named a chart.
     *
     * @param chart int the named chart
     * @return int the chart that remains when it was merged into another one; otherwise, or when the merge leads to no
     *         single chart, the named one
     */
    public int remainingChart(int chart) {
        Integer remaining = merges.findHead(chart);
        return remaining == null ? chart : remaining;
    }

    /**
     * Finds the charts that are one patient. A report that was filed before a merge stays linked to its old chart.
     *
     * @param chart int one chart of the patient
     * @return Set&lt;Integer&gt; that chart and all that are merged with it
     */
    public Set<Integer> chartsOfPatient(int chart) {
        return merges.chartsOf(chart);
    }

    /** Either the old chart or its successor can be the chart on a stored routing. */
    boolean hasConflictingCard(int chart, PatientSnapshot patient) {
        return conflictsWithCardHistory(chart).test(patient);
    }

    /**
     * Loads the charts once for a batch of reports. A missing issuer on the surviving chart must
     * not hide a known issuer for the same card on an earlier chart.
     *
     * @param chart int the open chart or the chart on a stored routing
     * @return predicate that rejects reports with conflicting health card details
     */
    public Predicate<PatientSnapshot> conflictsWithCardHistory(int chart) {
        int remaining = remainingChart(chart);
        List<Demographic> records = chartsOfPatient(chart).stream()
                .map(demographics::getDemographicById).filter(Objects::nonNull).toList();
        return patient -> records.stream().anyMatch(record -> {
            // An older chart may carry a different historical card. It supplies issuer
            // evidence for this number only when it names the same card or omits the number.
            int related = record.getDemographicNo();
            if (related != chart && related != remaining) {
                String historical = OlisPatientIdentity.healthNumber(record.getHin());
                if (!historical.isEmpty() && !historical.equals(OlisPatientIdentity.healthNumber(patient.hin()))) {
                    return false;
                }
            }
            return OlisPatientIdentity.compare(record, patient).different()
                    .contains(OlisPatientIdentity.Element.HEALTH_NUMBER);
        });
    }

    /**
     * Tells why a report was not filed in the chart that holds its health number.
     *
     * @param patient PatientSnapshot the patient as the report states it (nullable)
     * @return Set&lt;OlisPatientIdentity.Element&gt; the details that differ from that chart or are missing, for the
     *         chart that agrees best; empty when no chart holds the number
     */
    public Set<OlisPatientIdentity.Element> openElements(PatientSnapshot patient) {
        return chartsWithHealthNumber(patient).stream()
                .map(chart -> candidate(chart, patient).comparison().open())
                .min(Comparator.comparingInt(Set::size))
                .orElse(Set.of());
    }

    private record Candidate(Integer chartNo, OlisPatientIdentity.Comparison comparison) {}

    private Candidate candidate(Demographic chart, PatientSnapshot patient) {
        var comparison = OlisPatientIdentity.compare(chart, patient);
        if (!comparison.matched()) {
            return new Candidate(null, comparison);
        }
        Integer remaining = merges.findHead(chart.getDemographicNo());
        if (remaining != null && !remaining.equals(chart.getDemographicNo())) {
            // An older chart can supply a missing number, but cannot override a conflicting
            // card issuer or other identifying detail on the chart that will receive the result.
            var current = OlisPatientIdentity.compare(demographics.getDemographicById(remaining), patient);
            if (current.namesAnotherPatient()) {
                return new Candidate(null, current);
            }
        }
        if (remaining != null && hasConflictingCard(remaining, patient)) {
            return new Candidate(null, new OlisPatientIdentity.Comparison(
                    Set.of(OlisPatientIdentity.Element.HEALTH_NUMBER), Set.of()));
        }
        return new Candidate(remaining, comparison);
    }

    /**
     * The lookup only lists the charts with this number. Which one is the patient's is decided by the comparison,
     * because the lookup lets a sex or a birth date that the report does not state match every chart.
     */
    private List<Demographic> chartsWithHealthNumber(PatientSnapshot patient) {
        String healthNumber = patient == null ? "" : OlisPatientIdentity.healthNumber(patient.hin());
        if (healthNumber.isEmpty()) {
            return List.of();
        }
        // The legacy HL7 lookup treats the final two characters as an Ontario version code.
        // Newfoundland and Labrador issue twelve-digit numbers, all of which identify the card.
        if (healthNumber.matches("\\d{12}")) {
            return demographics.searchByHealthCard(healthNumber);
        }
        return lookups.findHl7Patients("", "", "", "", healthNumber, true).stream()
                .map(candidate -> demographics.getDemographicById(candidate.demographicNo()))
                .toList();
    }
}
