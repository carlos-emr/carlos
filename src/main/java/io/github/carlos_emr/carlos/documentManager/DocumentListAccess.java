/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.documentManager;

import com.google.common.collect.Lists;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;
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
        return readableStoredDocuments(info, security, candidates, patient -> true);
    }

    /** Allows a service to apply its additional patient policy to every persisted owner. */
    public static List<Document> readableStoredDocuments(LoggedInInfo info, SecurityInfoManager security,
            List<Document> candidates, IntPredicate permitsPatient) {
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
            for (Document document : batch) {
                int id = document.getId();
                try {
                    var patients = DocumentPatientLink.requireAccess(info, document, security,
                            links.getOrDefault(id, List.of()), routes.getOrDefault(id, List.of()),
                            queues.getOrDefault(id, List.of()));
                    if (patients.stream().allMatch(patient -> canReadPatient.computeIfAbsent(patient,
                            number -> security.hasPrivilegeReadOnlyOrThrow(info, "_edoc", "r", number.toString())
                                    && permitsPatient.test(number)))) {
                        visible.add(document);
                    }
                } catch (DocumentPatientLink.AccessDenied denied) {
                    // A denied source is hidden from the list.
                }
            }
        }
        return visible;
    }
}
