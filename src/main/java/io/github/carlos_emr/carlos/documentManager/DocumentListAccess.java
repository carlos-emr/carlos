/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.documentManager;

import com.google.common.collect.Lists;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Read-side filtering uses the same stored-owner, program and queue gate as document bytes. */
public final class DocumentListAccess {
    private DocumentListAccess() { }

    public static boolean mayReadPatient(LoggedInInfo info, SecurityInfoManager security, String patient) {
        if (info == null || patient == null || !patient.matches("[0-9]+")) return false;
        final int number;
        try { number = Integer.parseInt(patient); }
        catch (NumberFormatException invalid) { return false; }
        return number > 0 && security.hasPrivilege(info, "_edoc", "r", (String) null)
                && security.hasPrivilegeReadOnly(info, "_edoc", "r", Integer.toString(number))
                && security.isAllowedAccessToPatientRecord(info, number);
    }

    public static boolean mayReadDocument(LoggedInInfo info, SecurityInfoManager security, Integer documentNo) {
        if (info == null || documentNo == null || documentNo <= 0) return false;
        try {
            IncomingDocumentCapacityResponse.requireStoredDocumentListReadAccess(security, info, documentNo);
            return true;
        } catch (SecurityException denied) {
            return false;
        }
    }

    public static ArrayList<EDoc> readableDocuments(LoggedInInfo info, SecurityInfoManager security,
                                                  List<EDoc> candidates) {
        ArrayList<EDoc> visible = new ArrayList<>();
        if (info == null || !security.hasPrivilege(info, "_edoc", "r", (String) null) || candidates == null) {
            return visible;
        }
        for (EDoc candidate : candidates) {
            if (candidate == null || candidate.getDocId() == null || !candidate.getDocId().matches("[0-9]+")) continue;
            final Integer number;
            try { number = Integer.valueOf(candidate.getDocId()); }
            catch (NumberFormatException invalid) { continue; }
            if (mayReadDocument(info, security, number)) visible.add(candidate);
        }
        return visible;
    }

    /** Filters stored rows from the same database snapshot as their links and routing. */
    public static List<Document> readableStoredDocuments(LoggedInInfo info, SecurityInfoManager security,
            List<Document> candidates) {
        return readableStoredDocuments(info, security, candidates, null);
    }

    /**
     * A chart print additionally requires a live link to that chart. Keep historical owners
     * in the permission decision even though a deleted link cannot establish membership.
     */
    public static List<Document> readableStoredDocuments(LoggedInInfo info, SecurityInfoManager security,
            List<Document> candidates, Integer requiredPatient) {
        if (info == null || !security.hasPrivilegeReadOnlyOrThrow(info, "_edoc", "r", null)) {
            throw new SecurityException("Document read access is required");
        }
        List<Document> stored = candidates.stream()
                .filter(document -> document != null && document.getId() != null && document.getId() > 0)
                .toList();
        List<Document> visible = new ArrayList<>();
        Map<Integer, Boolean> canReadPatient = new HashMap<>();
        for (List<Document> batch : Lists.partition(stored, 500)) {
            List<Integer> ids = batch.stream().map(Document::getId).distinct().toList();
            var links = SpringUtils.getBean(CtlDocumentDao.class).findDemographicLinksByDocumentNos(ids)
                    .stream().collect(Collectors.groupingBy(link -> link.getId().getDocumentNo()));
            var routes = SpringUtils.getBean(PatientLabRoutingDao.class).findDocRoutesByDocumentNos(ids)
                    .stream().collect(Collectors.groupingBy(PatientLabRouting::getLabNo));
            var queues = SpringUtils.getBean(QueueDocumentLinkDao.class).findQueueLinksByDocumentIds(ids)
                    .stream().collect(Collectors.groupingBy(QueueDocumentLink::getDocId));
            Set<String> objects = new LinkedHashSet<>();
            objects.add("_edoc");
            links.values().forEach(rows -> rows.forEach(link -> addPatientObjects(objects, link.getId().getModuleId())));
            routes.values().forEach(rows -> rows.forEach(route -> addPatientObjects(objects, route.getDemographicNo())));
            queues.values().forEach(rows -> rows.forEach(link -> objects.add("_queue." + link.getQueueId())));
            var access = security.readOnlySnapshot(info, objects);
            for (Document document : batch) {
                int id = document.getId();
                var filed = links.getOrDefault(id, List.of());
                var routed = routes.getOrDefault(id, List.of());
                if (requiredPatient != null && !belongsTo(requiredPatient, filed, routed)) continue;
                try {
                    var patients = DocumentPatientLink.requireAccess(info, document, access, filed, routed,
                            queues.getOrDefault(id, List.of()));
                    if (patients.stream().allMatch(patient -> canReadPatient.computeIfAbsent(patient,
                            number -> access.hasPrivilegeOrThrow("_edoc", "r", number.toString())))) {
                        visible.add(document);
                    }
                } catch (DocumentPatientLink.AccessDenied denied) {
                    // A denied source is hidden from the list.
                }
            }
        }
        return visible;
    }

    private static boolean belongsTo(Integer patient, List<CtlDocument> filed, List<PatientLabRouting> routed) {
        return patient > 0 && (filed.stream().anyMatch(link -> patient.equals(link.getId().getModuleId())
                && !"D".equals(link.getStatus()) && !"d".equals(link.getStatus()))
                || routed.stream().anyMatch(route -> patient.equals(route.getDemographicNo())));
    }

    private static void addPatientObjects(Set<String> objects, Integer patient) {
        if (patient != null && patient > 0) {
            objects.add("_demographic$" + patient);
            objects.add("_eChart$" + patient);
            objects.add("_edoc$" + patient);
        }
    }
}
