/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import com.google.common.collect.Lists;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies the same stored-owner checks to REST inbox rows and outstanding counts. */
@Service
public class InboxReportAccessService {
    private final SecurityInfoManager security;
    private final PatientLabRoutingDao routes;
    private final HRMDocumentToDemographicDao reports;
    private final DocumentResultsDao documents;
    private final QueueDocumentLinkDao queueLinks;
    private final CtlDocumentDao ctlDocuments;
    private final ProgramManager2 programs;

    /** Compatibility constructor for callers that only evaluate non-document inbox items. */
    public InboxReportAccessService(SecurityInfoManager security, PatientLabRoutingDao routes, HRMDocumentToDemographicDao reports) {
        this(security, routes, reports, null, null, null, null);
    }

    /** Uses live privileges and the routing and document DAOs belonging to each report type. */
    @Autowired
    public InboxReportAccessService(SecurityInfoManager security, PatientLabRoutingDao routes,
                                    HRMDocumentToDemographicDao reports, DocumentResultsDao documents,
                                    QueueDocumentLinkDao queueLinks, CtlDocumentDao ctlDocuments,
                                    ProgramManager2 programs) {
        this.security = security;
        this.routes = routes;
        this.reports = reports;
        this.documents = documents;
        this.queueLinks = queueLinks;
        this.ctlDocuments = ctlDocuments;
        this.programs = programs;
    }

    /** Check provider inbox access before fetching any results or routes. */
    public void requireInbox(LoggedInInfo user) {
        if (user == null || user.getLoggedInProviderNo() == null || user.getLoggedInProviderNo().isBlank()
                || !(security.hasPrivilegeReadOnly(user, "_lab", "r", null)
                || security.hasPrivilegeReadOnly(user, "_edoc", "r", null))) {
            throw new SecurityException("Inbox read access required");
        }
    }

    /** Applies the displayed and stored chart checks to a provider-routed inbox result. */
    public boolean canRead(LoggedInInfo user, Integer report, String type, Integer displayedPatient) {
        return canRead(user, report, type, displayedPatient, null);
    }

    private record Key(Integer report, String type) { }

    /** Filter one raw manager page before counting visible rows. */
    @Transactional(readOnly = true)
    public Set<Integer> readableInboxDocuments(LoggedInInfo user, Set<Integer> ids) {
        return readableDocuments(user, ids, Map.of(), false);
    }

    /** Recheck the displayed patient as well as the stored document at the REST boundary. */
    @Transactional(readOnly = true)
    public Set<Integer> readableDisplayedDocuments(LoggedInInfo user, Map<Integer, Integer> patients) {
        return readableDocuments(user, patients.keySet(), patients, false);
    }

    private Set<Integer> readableDocuments(LoggedInInfo user, Set<Integer> ids,
                                           Map<Integer, Integer> displayed, boolean providerRouted) {
        if (ids.isEmpty() || user == null || user.getLoggedInProviderNo() == null
                || user.getLoggedInProviderNo().isBlank()) return Set.of();
        Set<Integer> visible = new LinkedHashSet<>();
        var valid = ids.stream().filter(id -> id != null && id > 0).toList();
        var documentDao = Objects.requireNonNull(documents, "documents DAO must not be null");
        var queueLinkDao = Objects.requireNonNull(queueLinks, "queueLinks DAO must not be null");
        var ctlDocumentDao = Objects.requireNonNull(ctlDocuments, "ctlDocuments DAO must not be null");
        for (var batch : Lists.partition(valid, 500)) {
            var delivered = providerRouted ? Set.copyOf(batch) : documentDao.findSentToProvider(batch, user.getLoggedInProviderNo());
            var queues = queueLinkDao.findQueueLinksByDocumentIds(batch)
                    .stream().collect(Collectors.groupingBy(QueueDocumentLink::getDocId));
            var links = ctlDocumentDao.findDemographicLinksByDocumentNos(batch)
                    .stream().collect(Collectors.groupingBy(link -> link.getId().getDocumentNo()));
            var owners = routes.findDocRoutesByDocumentNos(batch)
                    .stream().collect(Collectors.groupingBy(PatientLabRouting::getLabNo));

            Set<String> objects = new LinkedHashSet<>();
            objects.add("_edoc");
            for (Integer id : batch) {
                addPatientObjects(objects, displayed.get(id));
                links.getOrDefault(id, List.of()).forEach(link -> addPatientObjects(objects, link.getId().getModuleId()));
                owners.getOrDefault(id, List.of()).forEach(route -> addPatientObjects(objects, route.getDemographicNo()));
                queues.getOrDefault(id, List.of()).forEach(link -> objects.add("_queue." + link.getQueueId()));
            }
            var policy = new DocumentPatientLink.InboxPolicy(user, security.readOnlySnapshot(user, objects), programs);
            for (var document : documentDao.findInboxAccess(batch)) {
                Integer id = document.id();
                if (policy.canRead(document, links.getOrDefault(id, List.of()),
                        owners.getOrDefault(id, List.of()), queues.getOrDefault(id, List.of()),
                        delivered.contains(id), displayed.get(id))) {
                    visible.add(id);
                }
            }
        }
        return visible;
    }

    private static void addPatientObjects(Set<String> objects, Integer patient) {
        if (patient != null && patient > 0) {
            objects.add("_demographic$" + patient);
            objects.add("_eChart$" + patient);
            objects.add("_edoc$" + patient);
        }
    }

    /**
     * Resolve owners in bounded batches. Numeric identifiers can overlap across report types.
     * Keep the existing DAO transaction boundaries here. A transaction across the entire backlog
     * would retain managed routes and links from every previous batch in the persistence context.
     */
    public int countVisible(LoggedInInfo user, List<ProviderLabRoutingModel> pending) {
        int count = 0;
        for (int start = 0; start < pending.size(); start += 500) {
            var batch = pending.subList(start, Math.min(start + 500, pending.size()));
            var numbers = batch.stream().filter(row -> !LabResultData.DOCUMENT.equals(row.getLabType())
                            && !LabResultData.HRM.equals(row.getLabType()))
                    .map(ProviderLabRoutingModel::getLabNo).filter(id -> id != null && id > 0).distinct().toList();
            Map<Key, List<PatientLabRouting>> byReport = numbers.isEmpty() ? Map.of()
                    : routes.findRoutesByLabNos(numbers).stream().collect(Collectors.groupingBy(
                            row -> new Key(row.getLabNo(), row.getLabType())));
            var documents = batch.stream().filter(row -> LabResultData.DOCUMENT.equals(row.getLabType()))
                    .map(ProviderLabRoutingModel::getLabNo).collect(Collectors.toSet());
            // Pending rows are already direct deliveries. Preserve a count per route, including duplicates.
            var readable = readableDocuments(user, documents, Map.of(), true);
            for (var item : batch) {
                if (LabResultData.DOCUMENT.equals(item.getLabType())) {
                    if (item.getLabNo() != null && readable.contains(item.getLabNo())) count++;
                    continue;
                }
                var key = new Key(item.getLabNo(), item.getLabType());
                if (canRead(user, key.report(), key.type(), null, byReport.getOrDefault(key, List.of()))) count++;
            }
        }
        return count;
    }

    private boolean canRead(LoggedInInfo user, Integer report, String type, Integer displayedPatient,
                            List<PatientLabRouting> knownOwners) {
        if (user == null || report == null || report <= 0 || type == null || type.isBlank()) return false;
        // The provider inbox lists routed hospital reports under chart visibility, independently
        // of the _hrm viewer. Never let an unmatched sentinel bypass a stored chart restriction.
        if (LabResultData.HRM.equals(type)) {
            return (displayedPatient == null || displayedPatient == -1
                    || HRMReportAccess.inboxPatientFilter(security, user).test(displayedPatient))
                    && HRMReportAccess.listFilter(security, user, false).test(reports.findByHrmDocumentId(report));
        }
        String module = LabResultData.DOCUMENT.equals(type) ? "_edoc" : "_lab";
        boolean unmatchedLab = !LabResultData.DOCUMENT.equals(type)
                && PatientLabRoutingDao.UNMATCHED.equals(displayedPatient);
        boolean matched = displayedPatient != null && displayedPatient != -1 && !unmatchedLab;
        if (matched && !readablePatient(user, module, displayedPatient)) return false;
        if (LabResultData.DOCUMENT.equals(type)) {
            try {
                IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(security, user, report);
                return true;
            } catch (SecurityException denied) {
                return false;
            }
        }
        if (!security.hasPrivilegeReadOnly(user, module, "r", null)) return false;
        var owners = knownOwners == null ? routes.findByLabNoAndLabType(report, type) : knownOwners;
        // Unmatched labs are a provider work queue. A claimed chart must be a stored owner.
        boolean found = !matched;
        for (var owner : owners) {
            Integer patient = owner.getDemographicNo();
            if (PatientLabRoutingDao.UNMATCHED.equals(patient)) continue;
            if (patient == null || patient < 0) return false;
            if (!readablePatient(user, module, patient)) return false;
            if (patient.equals(displayedPatient)) found = true;
        }
        return found;
    }

    private boolean readablePatient(LoggedInInfo user, String module, Integer patient) {
        return patient > 0 && security.hasPrivilegeReadOnly(user, module, "r", patient.toString())
                && security.isAllowedAccessToPatientRecord(user, patient);
    }
}
