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
package io.github.carlos_emr.carlos.documentManager.annotation;

import com.google.common.base.Suppliers;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentResultsDao.InboxDocument;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager.PrivilegeSnapshot;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import org.apache.commons.lang3.StringUtils;

/**
 * Resolves the patient a document is filed against, if any.
 *
 * <p>{@code ctl_document} is a generic link table: {@code module} names the KIND of thing the
 * document is attached to and {@code module_id} is that thing's id. Only when the module is
 * {@code demographic} is {@code module_id} a demographic number. A document filed against a
 * provider carries a PROVIDER number there, and reading it as a demographic number gives a
 * different patient's chart — so a circle-of-care check on it either denies a legitimate action
 * or, worse, authorises and audit-logs against an unrelated patient.
 *
 * <p>{@code CtlDocument.isDemographicDocument()} makes the same test on the entity; this is the
 * equivalent for callers holding the {@link EDoc} view, which flattens both columns to strings.
 *
 * @since 2026-09
 */
public final class DocumentPatientLink {

    /** A deliberate denial by the stored-document policy. */
    public static final class AccessDenied extends SecurityException {
        private static final long serialVersionUID = 1L;

        private AccessDenied(String message) {
            super(message);
        }
    }

    /** Module value under which {@code module_id} is a demographic number. */
    private static final String DEMOGRAPHIC_MODULE = "demographic";

    private DocumentPatientLink() {
    }

    /**
     * Requires access to every patient linked or DOC-routed to the stored document. A request's patient
     * parameter or a flattened first link must never authorize bytes shared by several charts.
     * Provider links and the unfiled inbox sentinel IDs are deliberately not patient records.
     * Persisted program restrictions and actual active-queue visibility apply to every caller.
     */
    public static void requireAccess(LoggedInInfo info, int documentNo, SecurityInfoManager security,
                                     CtlDocumentDao links, PatientLabRoutingDao routes,
                                     DocumentDao documents, QueueDocumentLinkDao queues,
                                     ProgramManager2 programs) {
        requireAccess(info, documentNo, security, links, routes, documents, queues, () -> programs);
    }

    /**
     * Requires access to every patient linked or DOC-routed to the stored document, resolving
     * {@link ProgramManager2} only when the document is restricted to a program.
     */
    public static void requireAccess(LoggedInInfo info, int documentNo, SecurityInfoManager security,
                                     CtlDocumentDao links, PatientLabRoutingDao routes,
                                     DocumentDao documents, QueueDocumentLinkDao queues,
                                     Supplier<ProgramManager2> programs) {
        if (info == null || documentNo <= 0) throw new AccessDenied("Document access denied");
        Set<Integer> checkedPatients = new HashSet<>();
        for (CtlDocument link : links.findByDocumentNoAndModule(documentNo, DEMOGRAPHIC_MODULE)) {
            requirePatientAccess(info, link.getId().getModuleId(), security, checkedPatients);
        }
        // Some stored documents are patient-bound only through DOC routing.
        // Re-read actual routes for each request; another session's successful
        // authorization or a flattened first ctl_document link is insufficient.
        for (PatientLabRouting route : routes.findByLabNoAndLabType(documentNo, "DOC")) {
            requirePatientAccess(info, route.getDemographicNo(), security, checkedPatients);
        }
        requireProgramAccess(info, documents.find(documentNo), programs);
        requireQueueAccess(queues.getQueueFromDocument(documentNo),
                queue -> security.hasPrivilege(info, "_queue." + queue, SecurityInfoManager.READ, (String) null));
    }

    /** Applies the same source gate to document ownership and routing loaded in a batch. */
    public static Set<Integer> requireAccess(LoggedInInfo info, Document document, SecurityInfoManager security,
            List<CtlDocument> links, List<PatientLabRouting> routes, List<QueueDocumentLink> queues,
            ProgramManager2 programs) {
        return requireAccess(info, document, security, links, routes, queues, () -> programs);
    }

    /**
     * Applies the same source gate to document ownership and routing loaded in a batch, resolving
     * {@link ProgramManager2} only when the document is restricted to a program.
     */
    public static Set<Integer> requireAccess(LoggedInInfo info, Document document, SecurityInfoManager security,
            List<CtlDocument> links, List<PatientLabRouting> routes, List<QueueDocumentLink> queues,
            Supplier<ProgramManager2> programs) {
        if (info == null || document == null || document.getId() == null || document.getId() <= 0) {
            throw new AccessDenied("Document access denied");
        }
        return requireStoredAccess(links, routes, queues,
                patient -> security.isAllowedAccessToPatientRecord(info, patient),
                queue -> security.hasPrivilegeReadOnlyOrThrow(info, "_queue." + queue, SecurityInfoManager.READ, null),
                () -> isWithinReadersPrograms(info, document, programs));
    }

    /** As above, over permission rows already read for the whole batch. */
    public static Set<Integer> requireAccess(LoggedInInfo info, Document document, PrivilegeSnapshot access,
            List<CtlDocument> links, List<PatientLabRouting> routes, List<QueueDocumentLink> queues,
            ProgramManager2 programs) {
        return requireAccess(info, document, access, links, routes, queues, () -> programs);
    }

    /**
     * As above, over permission rows already read for the whole batch, resolving
     * {@link ProgramManager2} only when the document is restricted to a program.
     */
    public static Set<Integer> requireAccess(LoggedInInfo info, Document document, PrivilegeSnapshot access,
            List<CtlDocument> links, List<PatientLabRouting> routes, List<QueueDocumentLink> queues,
            Supplier<ProgramManager2> programs) {
        if (info == null || document == null || document.getId() == null || document.getId() <= 0) {
            throw new AccessDenied("Document access denied");
        }
        return requireStoredAccess(links, routes, queues,
                access::isAllowedAccessToPatientRecord,
                queue -> access.hasPrivilegeOrThrow("_queue." + queue, SecurityInfoManager.READ, null),
                () -> isWithinReadersPrograms(info, document, programs));
    }

    /** One page of the provider inbox. A direct delivery still needs the stored source checks. */
    public static final class InboxPolicy {
        private final PrivilegeSnapshot privileges;
        private final Supplier<List<ProgramProvider>> domain;

        public InboxPolicy(LoggedInInfo info, PrivilegeSnapshot privileges, ProgramManager2 programs) {
            this.privileges = privileges;
            this.domain = Suppliers.memoize(() -> programDomain(info, programs));
        }

        private boolean canReadQueue(int queue) {
            return privileges.hasPrivilegeOrThrow("_queue." + queue, SecurityInfoManager.READ, null);
        }

        private boolean canReadPatient(int patient) {
            return patient > 0 && privileges.isAllowedAccessToPatientRecord(patient)
                    && privileges.hasPrivilegeOrThrow("_edoc", SecurityInfoManager.READ, Integer.toString(patient));
        }

        /** A named, readable active queue can deliver a document. The shared default alone cannot. */
        public boolean canRead(InboxDocument document, List<CtlDocument> links, List<PatientLabRouting> routes,
                               List<QueueDocumentLink> queues, boolean delivered, Integer displayedPatient) {
            if (!privileges.hasPrivilegeOrThrow("_edoc", SecurityInfoManager.READ, null)) return false;
            if (!delivered && queues.stream().noneMatch(link -> "A".equals(link.getStatus())
                    && link.getQueueId() != Queue.DEFAULT_QUEUE_ID && canReadQueue(link.getQueueId()))) {
                return false;
            }
            try {
                var patients = requireStoredAccess(links, routes, queues,
                        this::canReadPatient, this::canReadQueue,
                        () -> isWithinReadersPrograms(document.programId(), document.restrictToProgram(), domain));
                return displayedPatient == null || displayedPatient == -1
                        || patients.contains(displayedPatient) || canReadPatient(displayedPatient);
            } catch (AccessDenied denied) {
                // Only a deliberate denial hides a row. Policy and storage errors must propagate.
                return false;
            }
        }
    }

    private static Set<Integer> requireStoredAccess(List<CtlDocument> links, List<PatientLabRouting> routes,
            List<QueueDocumentLink> queues, IntPredicate canReadPatient, IntPredicate canReadQueue,
            BooleanSupplier withinProgram) {
        Set<Integer> patients = new HashSet<>();
        for (CtlDocument link : links) {
            requirePatientAccess(link.getId().getModuleId(), canReadPatient, patients);
        }
        for (PatientLabRouting route : routes) {
            requirePatientAccess(route.getDemographicNo(), canReadPatient, patients);
        }
        if (!withinProgram.getAsBoolean()) {
            throw new AccessDenied("Document program access denied");
        }
        requireQueueAccess(queues, canReadQueue);
        return patients;
    }

    private static void requirePatientAccess(LoggedInInfo info, Integer patient, SecurityInfoManager security,
                                              Set<Integer> checkedPatients) {
        requirePatientAccess(patient, id -> security.isAllowedAccessToPatientRecord(info, id), checkedPatients);
    }

    private static void requirePatientAccess(Integer patient, IntPredicate allowed, Set<Integer> checkedPatients) {
        if (patient != null && patient > 0 && checkedPatients.add(patient) && !allowed.test(patient)) {
            throw new AccessDenied("Unauthorized access to patient record");
        }
    }

    /** Match inbox visibility: one visible active queue suffices; no active queue is unrestricted. */
    private static void requireQueueAccess(List<QueueDocumentLink> queues, IntPredicate canReadQueue) {
        boolean hasActiveQueue = false;
        for (QueueDocumentLink link : queues) {
            if (!"A".equals(link.getStatus())) continue;
            hasActiveQueue = true;
            if (link.getQueueId() == Queue.DEFAULT_QUEUE_ID || canReadQueue.test(link.getQueueId())) return;
        }
        if (hasActiveQueue) throw new AccessDenied("You do not have access to the source document queue.");
    }

    /** Match the persisted restriction used by EDocUtil's document-list filtering. */
    private static void requireProgramAccess(LoggedInInfo info, Document document,
                                             Supplier<ProgramManager2> programs) {
        if (document == null) {
            throw new AccessDenied("Document is not available");
        }
        if (!isWithinReadersPrograms(info, document, programs)) {
            throw new AccessDenied("Document program access denied");
        }
    }

    /** Whether the document's own program restriction, if it has one, admits the reader. */
    public static boolean isWithinReadersPrograms(LoggedInInfo info, Document document, ProgramManager2 programs) {
        return isWithinReadersPrograms(info, document, () -> programs);
    }

    /**
     * Whether the document's own program restriction, if it has one, admits the reader, resolving
     * {@link ProgramManager2} only when the document is restricted to a program.
     */
    public static boolean isWithinReadersPrograms(LoggedInInfo info, Document document,
                                                  Supplier<ProgramManager2> programs) {
        return isWithinReadersPrograms(document.getProgramId(), document.isRestrictToProgram(),
                () -> programDomain(info, programs.get()));
    }

    private static List<ProgramProvider> programDomain(LoggedInInfo info, ProgramManager2 programs) {
        return programs.getProgramDomain(info, info.getLoggedInProviderNo());
    }

    private static boolean isWithinReadersPrograms(Integer program, Boolean restricted,
                                                  Supplier<List<ProgramProvider>> programs) {
        if (!Boolean.TRUE.equals(restricted) || program == null || program == -1) return true;
        var domain = programs.get();
        return domain != null && domain.stream().anyMatch(link -> link.getProgramId() != null
                && program.longValue() == link.getProgramId().longValue());
    }

    /**
     * @return the demographic number this document is filed against, or {@code 0} when it is not
     *         patient-linked — a provider-scoped document, an unfiled inbox document
     *         ({@code module_id} of {@code 0} or {@code -1}), or a non-numeric link
     */
    // IMPROPER_UNICODE: case-insensitive comparison of the ctl_document module name against "demographic", an ASCII protocol/domain
    // constant. String.equalsIgnoreCase is locale-independent, and the detector fires on the
    // call shape regardless of Locale, so it cannot be cleared in code.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an ASCII protocol/domain constant; equalsIgnoreCase is locale-independent")
    public static int demographicNoOf(EDoc doc) {
        if (doc == null || !DEMOGRAPHIC_MODULE.equalsIgnoreCase(StringUtils.trimToEmpty(doc.getModule()))) {
            return 0;
        }
        String moduleId = StringUtils.trimToNull(doc.getModuleId());
        if (moduleId == null || "0".equals(moduleId) || "-1".equals(moduleId)) {
            return 0;
        }
        try {
            int demographicNo = Integer.parseInt(moduleId);
            return demographicNo > 0 ? demographicNo : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
