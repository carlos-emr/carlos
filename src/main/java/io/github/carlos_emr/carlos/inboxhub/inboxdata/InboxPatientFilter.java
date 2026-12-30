/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.inboxhub.inboxdata;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.documentManager.DocumentListAccess;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;

/** Request-local visibility decisions shared by Inbox Hub rows and patient counts. */
public final class InboxPatientFilter {
    private final SecurityInfoManager security;
    private final LoggedInInfo actor;
    private final Map<Integer, Boolean> labPatients = new HashMap<>();
    private final Function<List<Integer>, List<PatientLabRouting>> loadRoutes;
    private final Function<List<Integer>, List<Document>> loadDocuments;
    private Map<Integer, List<PatientLabRouting>> routes = Map.of();
    private Set<Integer> documents = Set.of();
    private SecurityInfoManager.PrivilegeSnapshot access;

    /** Bind both batch readers to this request. */
    public InboxPatientFilter(SecurityInfoManager security, LoggedInInfo actor,
                              Function<List<Integer>, List<PatientLabRouting>> loadRoutes,
                              Function<List<Integer>, List<Document>> loadDocuments) {
        this.security = security;
        this.actor = actor;
        this.loadRoutes = loadRoutes;
        this.loadDocuments = loadDocuments;
    }

    /** Check all current patient, program and queue links for the selected documents. */
    public BiPredicate<Integer, Integer> prepareDocuments(List<Integer> ids) {
        documents = Set.of();
        if (actor != null && !ids.isEmpty() && security.hasPrivilegeReadOnly(actor, "_edoc", "r", null)) {
            documents = DocumentListAccess.readableStoredDocuments(actor, security, loadDocuments.apply(ids))
                    .stream().map(Document::getId).collect(Collectors.toSet());
        }
        return (patient, document) -> document(document);
    }

    public boolean document(int id) {
        return documents.contains(id);
    }

    /** As {@link #prepareLabs(List, String)}, for HL7 labs. */
    public BiPredicate<Integer, Integer> prepareLabs(List<Integer> ids) {
        return prepareLabs(ids, "HL7");
    }

    /** Fetch every link, including secondary owners, once per batch of one lab type. */
    public BiPredicate<Integer, Integer> prepareLabs(List<Integer> ids, String type) {
        routes = actor == null || ids.isEmpty() ? Map.of()
                : loadRoutes.apply(ids).stream().collect(Collectors.groupingBy(PatientLabRouting::getLabNo));
        if (actor != null) {
            Set<String> objects = new LinkedHashSet<>();
            objects.add("_lab");
            for (var links : routes.values()) {
                for (var link : links) {
                    Integer patient = link.getDemographicNo();
                    if (patient != null && patient > 0 && !labPatients.containsKey(patient)) {
                        objects.add("_lab$" + patient);
                        objects.add("_demographic$" + patient);
                        objects.add("_eChart$" + patient);
                    }
                }
            }
            access = security.readOnlySnapshot(actor, objects);
        }
        return (patient, report) -> lab(report, type, patient);
    }

    /** A routed, unmatched lab can be listed, but every known patient must be readable. */
    public boolean lab(int id, String type, Integer displayed) {
        if (actor == null || id <= 0 || type == null || type.isBlank()
                || !access().hasPrivilege("_lab", "r", null)) return false;
        boolean matched = displayed != null && displayed != -1 && !PatientLabRoutingDao.UNMATCHED.equals(displayed);
        if (matched && !readable(displayed)) return false;
        boolean found = !matched;
        for (var link : routes.getOrDefault(id, List.of())) {
            if (!type.equals(link.getLabType())) continue;
            Integer patient = link.getDemographicNo();
            // Unlinking retains a routing row with a zero patient. Other linked patients
            // still need to be checked, even when this row is shown as unmatched.
            if (PatientLabRoutingDao.UNMATCHED.equals(patient)) continue;
            if (patient == null || !readable(patient)) return false;
            if (patient.equals(displayed)) found = true;
        }
        return found;
    }

    private boolean readable(int patient) {
        return patient > 0 && labPatients.computeIfAbsent(patient, number ->
                access().hasPrivilege("_lab", "r", number.toString())
                        && access().isAllowedAccessToPatientRecord(number));
    }

    private SecurityInfoManager.PrivilegeSnapshot access() {
        if (access == null) access = security.readOnlySnapshot(actor, List.of("_lab"));
        return access;
    }
}
