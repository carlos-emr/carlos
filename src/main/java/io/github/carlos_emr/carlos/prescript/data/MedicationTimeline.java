/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.data;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.commons.codec.digest.DigestUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The product picker, graph and explanation of missing courses share this patient-scoped selection.
 *
 * @since 2026-12-27
 */
public record MedicationTimeline(Map<String, List<Course>> products, Set<String> selected,
                                 List<Omission> omissions, int notes) {
    /** Which recorded dates support the plotted interval or single point. */
    public enum Kind { INTERVAL, START, END, WRITTEN, SINGLE_DATE }
    /** Why an order was excluded from the graph, including corrections and unselected products. */
    public enum Reason { NO_DATE, REVERSED_DATES, NO_NAME, NOT_SELECTED, ENTERED_IN_ERROR, NULLIFIED, PRESCRIBING_ERROR, SUPERSEDED }
    /** Display name and reason for a course that could not be plotted. */
    public record Omission(String name, Reason reason) {}
    /** A dated order for the selected patient. A single point has equal first and last dates. */
    public record Course(int id, String name, String directions, LocalDate first, LocalDate last, Kind kind,
                         boolean archived, String importedStatus) {}

    /** Compatibility lookup for callers limited to the DAO's direct history. */
    public static MedicationTimeline load(int demographicNo, String[] requested) {
        List<Drug> chart = SpringUtils.getBean(DrugDao.class).findByDemographicId(demographicNo);
        Set<Integer> owners = RxPrescriptionData.historyOwners(demographicNo, chart.stream());
        return build(chart, owners, requested);
    }

    /**
     * Both the picker and the graph request start with an authorized open chart.
     * Review every linked chart again for each request, including the primary when
     * navigating from a child. Read date precision for the same verified rows.
     */
    public static MedicationTimeline load(LoggedInInfo caller, int demographicNo, String[] requested) {
        var dao = SpringUtils.getBean(DrugDao.class);
        var chart = RxMedicationReview.complete(caller, demographicNo,
                dao.findByDemographicId(demographicNo), dao::findByDemographicId);
        var owners = new HashSet<Integer>();
        owners.add(demographicNo);
        for (Drug drug : chart) owners.add(drug.getDemographicId());
        return build(chart, owners, requested);
    }

    /**
     * A null request selects every plottable product. An empty request explicitly clears the graph.
     * Keep the entire prescription history, including expired, discontinued and imported courses.
     * Neither graph nor picker resolves a submitted identifier outside the patient's merged history.
     */
    private static MedicationTimeline build(List<Drug> chart, Set<Integer> owners, String[] requested) {
        var partialStarts = new HashSet<Integer>();
        var partialWritten = new HashSet<Integer>();
        for (PartialDate marker : SpringUtils.getBean(PartialDateDao.class).findMedicationDates(owners)) {
            Set<Integer> partial;
            if (PartialDate.DRUGS_STARTDATE.equals(marker.getFieldName())) partial = partialStarts;
            else if (PartialDate.DRUGS_WRITTENDATE.equals(marker.getFieldName())) partial = partialWritten;
            else continue;
            // Like PartialDateDao.getFormat, use the latest marker, including a cleared precision.
            if (StringUtils.filled(marker.getFormat())) partial.add(marker.getTableId());
            else partial.remove(marker.getTableId());
        }

        var products = new LinkedHashMap<String, List<Course>>();
        var omissions = new ArrayList<Omission>();
        int notes = 0;
        for (Drug drug : chart.stream().sorted(new Drug.ComparatorIdDesc()).toList()) {
            if (drug.isDeleted() || !owners.contains(drug.getDemographicId())) continue;
            if (drug.isCustomNote()) {
                notes++;
                continue;
            }
            String name = UniqueMedicationList.productName(drug);
            Reason correction = correctionReason(drug);
            if (correction != null) {
                omissions.add(new Omission(name, correction));
                continue;
            }
            if (name.isBlank()) {
                omissions.add(new Omission("", Reason.NO_NAME));
                continue;
            }
            boolean partial = partialStarts.contains(drug.getId());
            LocalDate start = partial ? null : date(UniqueMedicationList.recordedStart(drug, false));
            LocalDate end = date(UniqueMedicationList.recordedEnd(drug, partial));
            Kind kind;
            if (start != null && end != null) {
                if (end.isBefore(start)) {
                    omissions.add(new Omission(name, Reason.REVERSED_DATES));
                    continue;
                }
                // One distinct date does not establish a one-day course.
                kind = start.equals(end) ? Kind.SINGLE_DATE : Kind.INTERVAL;
            } else if (start != null) {
                kind = Kind.START;
                end = start;
            } else if (end != null) {
                kind = Kind.END;
                start = end;
            } else {
                LocalDate written = partialWritten.contains(drug.getId()) ? null : date(UniqueMedicationList.recordedDate(drug.getWrittenDate()));
                if (written == null) {
                    omissions.add(new Omission(name, Reason.NO_DATE));
                    continue;
                }
                kind = Kind.WRITTEN;
                start = end = written;
            }

            // A DIN groups renewals. Unidentified products must never be merged by name or a blank DIN.
            String key = UniqueMedicationList.productIdentifier(drug);
            if (key == null) key = "#" + drug.getId();
            else if (key.startsWith("#")) key = "#" + key;
            String directions = UniqueMedicationList.displayText(drug);
            products.computeIfAbsent(key, ignored -> new ArrayList<>()).add(new Course(drug.getId(), name,
                    directions, start, end, kind, drug.isArchived(), drug.getCdsCurrentness()));
        }
        var selected = new LinkedHashSet<>(products.keySet());
        if (requested != null) {
            selected.retainAll(new HashSet<>(Arrays.asList(requested)));
            products.forEach((key, courses) -> {
                if (!selected.contains(key)) omissions.add(new Omission(courses.getFirst().name(), Reason.NOT_SELECTED));
            });
        }
        return new MedicationTimeline(products, selected, omissions, notes);
    }

    /** Only the surviving record of a valid order can supply a new prescription or a printed profile. */
    public static boolean isVoidedOrSuperseded(Drug drug) {
        return drug.isDeleted() || correctionReason(drug) != null;
    }

    /** A long-term flag change alone does not void the prescription. */
    public static boolean isVoidedOrder(Drug drug) {
        Reason correction = correctionReason(drug);
        return drug.isDeleted() || (correction != null && correction != Reason.SUPERSEDED);
    }

    /** A voided order is not a historical course, even when it still has scheduled dates. */
    private static Reason correctionReason(Drug drug) {
        if (Ascii.equalsIgnoreCase("Nullified", java.util.Objects.toString(drug.getRxStatus(), "").trim())) {
            return Reason.NULLIFIED;
        }
        if (!drug.isArchived()) return null;
        return switch (java.util.Objects.toString(drug.getArchivedReason(), "")) {
            case "enteredInError" -> Reason.ENTERED_IN_ERROR;
            case "cds:Nullified" -> Reason.NULLIFIED;
            case Drug.PRESCRIBING_ERROR -> Reason.PRESCRIBING_ERROR;
            // A long-term toggle replaces the row but does not start another course.
            case Drug.ARCHIVED_REASON_LT_ENABLED, Drug.ARCHIVED_REASON_LT_DISABLED -> Reason.SUPERSEDED;
            default -> null;
        };
    }

    private static LocalDate date(Date stored) {
        if (stored == null) return null;
        return Instant.ofEpochMilli(stored.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /** Keep each image below the browser canvas height and request-line limits. */
    public List<String> imageQueries() {
        List<String> queries = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        StringBuilder params = new StringBuilder();
        String snapshot = snapshot();
        for (String key : selected) {
            String param = "&drug=" + SafeEncode.forUriComponent(key);
            if (!keys.isEmpty() && (keys.size() >= 100 || params.length() + param.length() > 4096)) {
                queries.add("&timeline=" + version(snapshot, keys) + params);
                keys.clear();
                params.setLength(0);
            }
            keys.add(key);
            params.append(param);
        }
        // Clearing every checkbox still renders the empty graph.
        queries.add("&timeline=" + version(snapshot, keys) + params);
        return queries;
    }

    private String snapshot() {
        return DigestUtils.sha256Hex(products.toString() + omissions.stream()
                .filter(item -> item.reason() != Reason.NOT_SELECTED).toList() + notes);
    }

    private static String version(String snapshot, Iterable<String> keys) {
        return DigestUtils.sha256Hex(snapshot + keys);
    }

    /** Detect changes between the picker and each separately authorized image request. */
    public String version() {
        return version(snapshot(), selected);
    }
}
