/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.text.DateFormat;
import java.text.MessageFormat;
import java.util.*;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/** Validated history rows; a display order never changes HRM's current-version selection rule. */
@Service
public class HrmVersionService {
    private static final int MAX_HISTORY_IDS = 100;
    private static final int MAX_CACHED_VERSIONS = 20_000;
    private final HRMDocumentDao documents;
    private final HRMDocumentToDemographicDao patients;
    private final SecurityInfoManager security;
    /**
     * What a stored report file says about its version. A stored file never changes, and reading each
     * one again for every inbox page would be slow. The entries name no patient.
     */
    private final Cache<StoredFile, StoredVersion> versions = Caffeine.newBuilder()
            .maximumSize(MAX_CACHED_VERSIONS).build();

    private record StoredFile(int document, String file) { }
    private record StoredVersion(String facility, String reportNumber, String recipient, HrmVersionOrdering.VersionKey key) { }
    private record LinkedVersions(int original, Set<Integer> patients) { }

    public HrmVersionService(HRMDocumentDao documents, HRMDocumentToDemographicDao patients,
            SecurityInfoManager security) {
        this.documents = documents; this.patients = patients; this.security = security;
    }

    public record Version(int id, String reportDate, String received, String label) {
        public int getId() { return id; }
        public String getLabel() { return label; }
    }
    public record History(List<Version> versions, boolean incomplete) {
        public History { versions = List.copyOf(versions); }
    }

    /**
     * What the versions of one report have in common. Incomplete source identifiers cannot establish that two
     * messages are versions of one report. A hospital may also use one number for two reports of a patient: once a
     * user has marked one of them as independent, its versions share {@code singleDocument}, their first version.
     */
    public record ReportGroup(String facility, String reportNumber, String recipient, Set<Integer> patients, Integer singleDocument) {
        static ReportGroup single(int document) {
            return new ReportGroup(null, null, null, Set.of(), document);
        }

        /** Groups inbox messages using the same source fields and patient links as the chart viewer. */
        public static ReportGroup forLinks(HRMReport report, Collection<HRMDocumentToDemographic> links, HRMDocument document) {
            return of(report, patientIds(links), document);
        }

        static ReportGroup of(HRMReport report, Set<Integer> patients, HRMDocument document) {
            if (report == null || patients.isEmpty() || !document.isIndependent()) return of(report, patients, document.getId());
            return new ReportGroup(null, null, null, Set.copyOf(patients), originalOf(document));
        }

        static ReportGroup of(HRMReport report, Set<Integer> patients, int document) {
            // A report that cannot be read has no report number. Keep it selectable.
            if (report == null) return single(document);
            return of(report.getSendingFacilityId(), report.getSendingFacilityReportNo(), report.getDeliverToUserId(),
                    patients, document);
        }

        private static ReportGroup of(String facility, String number, String recipient, Set<Integer> patients, int document) {
            // The viewer cannot establish a shared patient for unfiled reports. Keep each one selectable.
            if (patients.isEmpty()) return single(document);
            if (org.apache.commons.lang3.StringUtils.isAnyBlank(facility, number, recipient)) return single(document);
            return new ReportGroup(facility, number, recipient, Set.copyOf(patients), null);
        }
    }

    /**
     * The version choice behind one inbox view.
     *
     * @param earlierByNewest       document ID of the newest version to the IDs of the versions it replaces, newest first
     * @param cancellationUndecided the newest versions that replace a cancelled one although no date says so
     */
    public record InboxVersions(Map<Integer, List<Integer>> earlierByNewest, Set<Integer> cancellationUndecided) {
        public InboxVersions {
            earlierByNewest = Map.copyOf(earlierByNewest);
            cancellationUndecided = Set.copyOf(cancellationUndecided);
        }

        /** @return the reports the view must not offer, because it stands for them with a newer version */
        public Set<Integer> superseded() {
            Set<Integer> ids = new HashSet<>();
            earlierByNewest.values().forEach(ids::addAll);
            return ids;
        }

        /** @return the versions {@code document} replaces, newest first; empty when there are none */
        public List<Integer> earlierVersionsOf(Integer document) {
            return earlierByNewest.getOrDefault(document, List.of());
        }
    }

    /**
     * Finds the newest version of each report in an inbox view, before the view is filtered by sign-off,
     * date or page: an older version must not take the place of a newer one that was filed or falls outside
     * the dates. A provider who was never sent the newer version keeps the older one.
     *
     * <p>{@link #groupVersions} says which reports are versions of one another, as for the chart. A report
     * whose file cannot be read is no version of any other, so it never hides one.</p>
     *
     * @param providerNo provider number, {@code "-1"} for unclaimed reports, null or {@code "%"} for any provider
     * @param signedOff  0 or 1 when the view lists only that sign-off state, which saves reading the other files
     * @return the newest versions with the earlier ones they replace
     */
    public InboxVersions inboxVersions(String providerNo, Integer signedOff) {
        Map<Integer, HRMDocumentDao.VersionCandidate> reports = new LinkedHashMap<>();
        Map<Integer, Set<Integer>> patientsOf = new HashMap<>();
        for (var candidate : documents.findVersionCandidates(providerNo, signedOff)) {
            if (candidate.reportFile() == null) continue;
            reports.put(candidate.documentId(), candidate);
            patientsOf.computeIfAbsent(candidate.documentId(), id -> new HashSet<>()).add(candidate.demographicNo());
        }
        Map<Integer, HrmVersionOrdering.VersionKey> keys = new LinkedHashMap<>();
        Map<Integer, List<Object>> shared = new HashMap<>();
        reports.forEach((document, candidate) -> {
            StoredVersion version = versions.get(new StoredFile(document, candidate.reportFile()), HrmVersionService::read);
            if (version == null) return;
            Set<Integer> patients = patientsOf.get(document);
            keys.put(document, version.key());
            shared.put(document, sharedByVersions(candidate.originalId(), candidate.independent(), ReportGroup.of(
                    version.facility(), version.reportNumber(), version.recipient(), patients, document), patients));
        });
        Map<Integer, List<Integer>> earlierByNewest = new HashMap<>();
        Set<Integer> cancellationUndecided = new HashSet<>();
        for (var group : groupVersions(keys, key -> shared.get(key.documentId()))) {
            if (group.size() < 2) continue;
            var newestFirst = HrmVersionOrdering.newestFirst(group, key -> key);
            Integer newest = newestFirst.getFirst().documentId();
            earlierByNewest.put(newest,
                    newestFirst.stream().skip(1).map(HrmVersionOrdering.VersionKey::documentId).toList());
            if (HrmVersionOrdering.isCancellationUndecided(newestFirst)) cancellationUndecided.add(newest);
        }
        return new InboxVersions(earlierByNewest, cancellationUndecided);
    }

    /**
     * Puts the versions of one report together, for the inbox and for the chart.
     *
     * <p>Reports filed to the same patients are versions of one another when their files form one
     * {@link ReportGroup}, or when they are stored with the same original. The link is needed because only
     * the first recipient's copy of each version is kept: the files of two versions can name different
     * recipients although both versions went to both. Only the link counts for a report marked as independent.</p>
     *
     * @param reports          the reports of one list by their document ID
     * @param sharedByVersions what a report has in common with its other versions, from {@link #sharedByVersions}
     * @return the same reports, those of each list being versions of one report, in the order of their first one
     */
    static <T> Collection<List<T>> groupVersions(Map<Integer, T> reports, Function<T, List<Object>> sharedByVersions) {
        Map<Object, Integer> firstWith = new HashMap<>();
        Map<Integer, Integer> sameReportAs = new HashMap<>();
        reports.forEach((document, report) -> {
            for (Object shared : sharedByVersions.apply(report)) {
                int other = representative(sameReportAs, firstWith.computeIfAbsent(shared, first -> document));
                int self = representative(sameReportAs, document);
                if (self != other) sameReportAs.put(self, other);
            }
        });
        Map<Integer, List<T>> groups = new LinkedHashMap<>();
        reports.forEach((document, report) -> groups.computeIfAbsent(
                representative(sameReportAs, document), first -> new ArrayList<>()).add(report));
        return groups.values();
    }

    /** Empty for a report whose file cannot be read, or that is filed to no patient: it stays by itself. */
    static List<Object> sharedByVersions(HRMDocument document, HRMReport report, Set<Integer> patients) {
        if (report == null || patients.isEmpty()) return List.of();
        return sharedByVersions(originalOf(document), document.isIndependent(),
                ReportGroup.of(report, patients, document.getId()), patients);
    }

    private static List<Object> sharedByVersions(int original, boolean independent, ReportGroup group, Set<Integer> patients) {
        Object link = new LinkedVersions(original, patients);
        return independent ? List.of(link) : List.of(link, group);
    }

    /**
     * Orders versions of one report by the rule of the inbox, which goes by the date of the hospital's message:
     * the event date is part of the report and a correction may change it. Reports whose file cannot be read
     * come last, since they cannot be shown to be newer than another.
     *
     * @param reports stored versions of one report
     * @return the same reports, newest version first
     */
    public List<HRMDocument> newestFirst(Collection<HRMDocument> reports) {
        Map<HRMDocument, HrmVersionOrdering.VersionKey> keys = new LinkedHashMap<>();
        List<HRMDocument> unreadable = new ArrayList<>();
        for (HRMDocument report : reports) {
            StoredVersion version = versions.get(
                    new StoredFile(report.getId(), report.getReportFile()), HrmVersionService::read);
            if (version == null) unreadable.add(report); // NOSONAR java:S2583 - read returns null for a file that cannot be read
            else keys.put(report, version.key());
        }
        List<HRMDocument> ordered = new ArrayList<>(HrmVersionOrdering.newestFirst(keys.keySet(), keys::get));
        ordered.addAll(unreadable);
        return ordered;
    }

    private static int representative(Map<Integer, Integer> sameReportAs, Integer document) {
        Integer current = document;
        while (sameReportAs.containsKey(current)) current = sameReportAs.get(current);
        return current;
    }

    /** Null for an unreadable file, which is then tried again next time instead of being remembered. */
    private static StoredVersion read(StoredFile stored) {
        HRMReport report = HRMReportParser.parseReport(null, stored.file());
        return report == null ? null : new StoredVersion(report.getSendingFacilityId(), report.getSendingFacilityReportNo(),
                report.getDeliverToUserId(), HrmVersionOrdering.VersionKey.of(stored.document(), report));
    }

    /** Request IDs are only hints: every rendered row is checked against the stored group and patient scope. */
    public History history(LoggedInInfo info, HRMDocument displayed, HRMReport report, String requested, Locale locale) {
        if (!security.hasPrivilege(info, "_hrm", "r", (String) null)) throw new SecurityException("missing required sec object (_hrm)");
        if (requested == null || requested.isBlank()) return new History(List.of(), false);
        if (requested.length() > 16384) return new History(List.of(), true);
        String[] candidates = requested.split(",", MAX_HISTORY_IDS + 1);
        if (candidates.length > MAX_HISTORY_IDS) return new History(List.of(), true);
        Set<Integer> scope = patientIds(patients.findByHrmDocumentId(displayed.getId()));
        if (scope.isEmpty() || !canRead(info, scope)) return new History(List.of(), true);
        var group = ReportGroup.of(report, scope, displayed);
        Map<HRMDocument, HRMReport> rows = new LinkedHashMap<>();
        Set<Integer> seen = new HashSet<>();
        boolean incomplete = false;
        for (String value : candidates) {
            int id;
            try { id = Integer.parseInt(value.trim()); }
            catch (NumberFormatException invalid) { incomplete = true; continue; }
            if (id <= 0) { incomplete = true; continue; }
            if (!seen.add(id) || id == displayed.getId()) continue;
            HRMDocument candidate = documents.find(id);
            if (candidate == null || !scope.equals(patientIds(patients.findByHrmDocumentId(id)))) {
                incomplete = true; continue;
            }
            HRMReport other = HRMReportParser.parseReport(info, candidate.getReportFile());
            if (other == null || !(originalOf(candidate) == originalOf(displayed)
                    || group.equals(ReportGroup.of(other, scope, candidate)))) { incomplete = true; continue; }
            rows.put(candidate, other);
        }
        return new History(format(rows, locale), incomplete);
    }

    private static int originalOf(HRMDocument document) {
        Integer original = document.getParentReport();
        return original != null && original > 0 ? original : document.getId();
    }

    private boolean canRead(LoggedInInfo info, Set<Integer> scope) {
        for (int id : scope) if (!HRMReportAccess.mayReadPatient(security, info, id)) return false;
        return true;
    }

    static Set<Integer> patientIds(Collection<HRMDocumentToDemographic> links) {
        Set<Integer> ids = new HashSet<>();
        for (var link : links) {
            Integer patient = link.getDemographicNo();
            if (patient != null && patient > 0) ids.add(patient);
        }
        return ids;
    }

    /** Newest stored date first; {@code reports} are the stored reports with their parsed files, null for an unreadable one. */
    static List<Version> format(Map<HRMDocument, HRMReport> reports, Locale locale) {
        var bundle = ResourceBundle.getBundle("oscarResources", locale);
        DateFormat dates = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale);
        String unknown = bundle.getString("hrm.version.unknownDate");
        return reports.keySet().stream().sorted(Comparator.comparing(HRMDocument::getReportDate,
                    Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(HRMDocument::getTimeReceived, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(HRMDocument::getId, Comparator.reverseOrder()))
                .map(d -> {
                    String report = HrmReportDate.textOrUnknown(d, reports.get(d), dates, locale);
                    String received = d.getTimeReceived() == null ? unknown : dates.format(d.getTimeReceived());
                    return new Version(d.getId(), report, received,
                            new MessageFormat(bundle.getString("hrm.version.label"), locale).format(new Object[]{report, received}));
                }).toList();
    }
}
