/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationEditVersion;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Explicit removal of confirmed missing HRM sources, preserving permission-hidden relationships. */
@Service
public class UnavailableHrmAttachmentService {
    private static final String SESSION_KEY = UnavailableHrmAttachmentService.class.getName();
    private static final long MAX_AGE = 30 * 60 * 1000L;
    private final ConsultationRequestDao consultations;
    private final ConsultDocsDao attachments;
    private final ConsultationRequestExtDao extensions;
    private final HRMDocumentDao reports;
    private final SecurityInfoManager security;
    private final PlatformTransactionManager transactions;
    private final EReferAttachmentDataDao pendingAttachments;

    public UnavailableHrmAttachmentService(ConsultationRequestDao consultations, ConsultDocsDao attachments,
            HRMDocumentDao reports, SecurityInfoManager security, PlatformTransactionManager transactions,
            EReferAttachmentDataDao pendingAttachments, ConsultationRequestExtDao extensions) {
        this.extensions = extensions;
        this.consultations = consultations; this.attachments = attachments; this.reports = reports;
        this.security = security; this.transactions = transactions;
        this.pendingAttachments = pendingAttachments;
    }

    private record Selection(int consultation, int patient, String actor, List<Integer> relationships,
            long created) implements Serializable { }

    /** Opaque, session-bound selection: the page discloses no hidden report IDs, titles or counts. */
    public String prepare(LoggedInInfo actor, int consultation, HttpSession session) {
        return prepare(actor, consultation, null, session);
    }

    /**
     * As {@link #prepare(LoggedInInfo, int, HttpSession)}, reusing the consultation's HRM relationship
     * rows the caller already loaded ({@code ConsultDocsDao.findByRequestIdDocType(consultation, "H")})
     * so the request view queries them once (#5668). {@code null} loads them here. Rows for another
     * consultation, another type or a deleted relationship are ignored, and {@link #remove} rechecks
     * every selected relationship under the attachment-sync lock, so the caller's copy decides nothing.
     *
     * @param storedHrmRows the consultation's live HRM relationships, or {@code null} to load them
     * @return the selection token, or an empty string when nothing is removable
     */
    public String prepare(LoggedInInfo actor, int consultation, List<ConsultDocs> storedHrmRows, HttpSession session) {
        var owner = consultations.find(consultation);
        if (owner == null || owner.getDemographicId() == null) return "";
        int patient = owner.getDemographicId();
        if (!mayWrite(actor, patient)) return "";
        List<ConsultDocs> stored = storedHrmRows != null ? storedHrmRows
                : attachments.findByRequestIdDocType(consultation, ConsultDocs.DOCTYPE_HRM);
        List<Integer> missing = new ArrayList<>();
        for (var row : stored) {
            if (row.getRequestId() != consultation || !ConsultDocs.DOCTYPE_HRM.equals(row.getDocType())
                    || row.getDeleted() != null) continue;
            if (reports.find(row.getDocumentNo()) == null) missing.add(row.getId());
        }
        if (missing.isEmpty()) return "";
        String token = UUID.randomUUID().toString();
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) {
            var selections = selections(session);
            selections.entrySet().removeIf(e -> System.currentTimeMillis() - e.getValue().created() > MAX_AGE);
            while (selections.size() >= 16) selections.remove(selections.keySet().iterator().next());
            selections.put(token, new Selection(consultation, patient, actor.getLoggedInProviderNo(),
                    List.copyOf(missing), System.currentTimeMillis()));
            session.setAttribute(SESSION_KEY, selections);
        }
        return token;
    }

    /** Parent and exact relationship IDs are rechecked while holding the normal attachment-sync lock. */
    public void remove(LoggedInInfo actor, String token, HttpSession session) {
        remove(actor, token, session, null);
    }

    /**
     * Removes the session's confirmed missing relationships and refreshes a current edit form.
     *
     * @param actor LoggedInInfo the authenticated provider who prepared the selection
     * @param token String the opaque selection from the displayed consultation
     * @param session HttpSession the session that issued the selection
     * @param editVersion String the displayed edit version, or null for an unversioned caller
     * @return String the resulting version when the form was current beforehand. A stale or absent
     *         version returns null even when the selected relationships were successfully removed.
     * @throws IllegalArgumentException if the selection expired or a report became available
     * @throws SecurityException if consultation or patient access is denied
     */
    public String remove(LoggedInInfo actor, String token, HttpSession session, String editVersion) {
        if (actor == null) throw new SecurityException("missing required sec object (_con)");
        if (session == null || token == null) throw new IllegalArgumentException("Attachment selection expired; reload the consultation");
        Selection selected;
        synchronized (org.springframework.web.util.WebUtils.getSessionMutex(session)) { selected = selections(session).get(token); }
        if (selected == null || System.currentTimeMillis() - selected.created() > MAX_AGE
                || !Objects.equals(selected.actor(), actor.getLoggedInProviderNo())) {
            throw new IllegalArgumentException("Attachment selection expired; reload the consultation");
        }
        var transaction = new TransactionTemplate(transactions);
        transaction.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        return transaction.execute(status -> {
            var owner = editVersion == null ? consultations.lockForAttachmentSync(selected.consultation())
                    : consultations.lockForEdit(selected.consultation());
            if (owner == null || !Objects.equals(owner.getDemographicId(), selected.patient())
                    || !mayWrite(actor, selected.patient())) throw new SecurityException("missing required sec object (_con)");
            boolean formIsCurrent = editVersion != null && editVersion.equals(ConsultationEditVersion.current(owner, extensions, attachments));
            var current = attachments.findByRequestIdDocTypeForUpdate(selected.consultation(), ConsultDocs.DOCTYPE_HRM);
            for (var row : current) {
                if (!selected.relationships().contains(row.getId())) continue;
                if (reports.find(row.getDocumentNo()) != null) {
                    throw new IllegalArgumentException("Attachment availability changed; reload the consultation");
                }
                row.setDeleted(ConsultDocs.DELETED);
                attachments.merge(row);
                LogAction.addLogStrict(actor, "DETACHED", "consultation", String.valueOf(selected.consultation()),
                        String.valueOf(selected.patient()), "Unavailable relationship " + row.getId());
                // A missing source cannot remain in this patient's pending external-referral packet.
                pendingAttachments.removeRecentByDocumentId(row.getDocumentNo(), ConsultDocs.DOCTYPE_HRM,
                        selected.patient(), new Date(System.currentTimeMillis() - 60 * 60 * 1000L));
            }
            return formIsCurrent ? ConsultationEditVersion.current(owner, extensions, attachments) : null;
        });
    }

    private boolean mayWrite(LoggedInInfo info, int patient) {
        return info != null && security.hasPrivilege(info, "_con", "w", String.valueOf(patient))
                && security.isAllowedAccessToPatientRecord(info, patient);
    }

    @SuppressWarnings("unchecked")
    private static LinkedHashMap<String, Selection> selections(HttpSession session) {
        Object existing = session.getAttribute(SESSION_KEY);
        return existing instanceof LinkedHashMap<?, ?> ? (LinkedHashMap<String, Selection>) existing : new LinkedHashMap<>();
    }
}
