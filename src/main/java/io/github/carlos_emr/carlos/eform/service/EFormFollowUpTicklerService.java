/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDocsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.Date;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the tickler that an eForm built in the visual editor with "Include Set Tickler" promises:
 * a reminder for the patient's most responsible provider, a chosen number of weeks after the form is
 * submitted.
 *
 * <p>Every submission of a saved eForm stores a new row, so faxing a form after downloading its PDF is
 * two submissions of one clinical act. The tickler carries the saved form as an attachment, which both
 * gives the provider the form to follow up and lets the next submission find the reminder that is
 * already waiting.</p>
 *
 * @since 2026-12-24
 */
@Service
public class EFormFollowUpTicklerService {
    private static final String ACTIVE_PROVIDER = "1";

    /** What became of the promised tickler. */
    public enum Outcome {
        CREATED,
        /** The form this one was opened from still has its reminder waiting; the new form was added to it. */
        ALREADY_PENDING,
        /** The patient has no active most responsible provider, so there is nobody to remind. */
        NO_PROVIDER
    }

    /**
     * @param demographicNo the patient
     * @param fdid the eForm just saved
     * @param sourceFdid the saved eForm it was opened from, or {@code null} for a new form
     * @param weeks weeks from today until the reminder is due
     * @param message the tickler's text
     */
    public record FollowUp(int demographicNo, int fdid, Integer sourceFdid, int weeks, String message) { }

    private final TicklerManager ticklerManager;
    private final TicklerAttachmentService ticklerAttachmentService;
    private final TicklerDao ticklerDao;
    private final TicklerDocsDao ticklerDocsDao;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final ProgramManager2 programManager;

    public EFormFollowUpTicklerService(TicklerManager ticklerManager, TicklerAttachmentService ticklerAttachmentService,
                                       TicklerDao ticklerDao, TicklerDocsDao ticklerDocsDao,
                                       DemographicDao demographicDao, ProviderDao providerDao,
                                       ProgramManager2 programManager) {
        this.ticklerManager = ticklerManager;
        this.ticklerAttachmentService = ticklerAttachmentService;
        this.ticklerDao = ticklerDao;
        this.ticklerDocsDao = ticklerDocsDao;
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.programManager = programManager;
    }

    /**
     * Makes sure the promised tickler exists. The tickler and its attachment are stored together or not
     * at all, so a failure never leaves a reminder the next submission cannot find.
     *
     * @throws SecurityException when the user may not write ticklers for this patient
     */
    @Transactional
    public Outcome ensureTickler(LoggedInInfo loggedInInfo, FollowUp followUp) {
        String providerNo = mostResponsibleProvider(followUp.demographicNo());
        if (providerNo == null) {
            return Outcome.NO_PROVIDER;
        }
        if (addToPending(loggedInInfo, followUp, providerNo)) {
            return Outcome.ALREADY_PENDING;
        }
        Tickler tickler = new Tickler();
        tickler.setDemographicNo(followUp.demographicNo());
        tickler.setMessage(followUp.message());
        tickler.setCreator(loggedInInfo.getLoggedInProviderNo());
        tickler.setTaskAssignedTo(providerNo);
        tickler.setServiceDate(java.sql.Date.valueOf(LocalDate.now().plusWeeks(followUp.weeks())));
        ProgramProvider program = programManager.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
        if (program != null) {
            tickler.setProgramId(program.getProgramId().intValue());
        }
        if (!ticklerManager.addTickler(loggedInInfo, tickler)) {
            throw new IllegalStateException("The follow-up tickler was refused");
        }
        ticklerAttachmentService.attachFollowUpEForm(loggedInInfo, tickler, followUp.fdid());
        return Outcome.CREATED;
    }

    /**
     * Adds a form that was stored only for its PDF preview to the reminder its source form has waiting, and
     * creates none. The page goes on from the previewed form, so the next submission looks for the reminder there.
     */
    @Transactional
    public void keepPendingTickler(LoggedInInfo loggedInInfo, FollowUp preview) {
        String providerNo = mostResponsibleProvider(preview.demographicNo());
        if (providerNo != null) {
            addToPending(loggedInInfo, preview, providerNo);
        }
    }

    private boolean addToPending(LoggedInInfo loggedInInfo, FollowUp followUp, String providerNo) {
        Tickler pending = findPending(followUp, providerNo);
        if (pending == null) {
            return false;
        }
        ticklerAttachmentService.attachFollowUpEForm(loggedInInfo, pending, followUp.fdid());
        return true;
    }

    /** The provider on the patient's record now; the form's own field can hold one from an earlier save. */
    private String mostResponsibleProvider(int demographicNo) {
        Demographic patient = demographicDao.getDemographicById(demographicNo);
        String providerNo = patient == null ? null : patient.getProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            return null;
        }
        Provider provider = providerDao.getProvider(providerNo.trim());
        return provider != null && ACTIVE_PROVIDER.equals(provider.getStatus()) ? provider.getProviderNo() : null;
    }

    private Tickler findPending(FollowUp followUp, String providerNo) {
        if (followUp.sourceFdid() == null) {
            return null;
        }
        // The reverse lookup gives candidates only. Another clinician may have completed the
        // reminder or detached the form since this transaction's snapshot. Lock the parent
        // before its links, as attachment edits do, and check both before promising reuse.
        var candidates = ticklerDocsDao.findByDocument(followUp.sourceFdid(), TicklerDocs.DOCTYPE_EFORM).stream()
                .filter(TicklerDocs::isEformFollowUp)
                .map(TicklerDocs::getTicklerId).distinct().sorted().toList();
        if (!candidates.isEmpty()) {
            // The locking read refreshes any managed tickler. Keep changes made in this transaction.
            ticklerDao.flush();
        }
        for (int id : candidates) {
            Tickler tickler = ticklerDao.lockForAttachmentSync(id);
            if (tickler != null && keepsThePromise(tickler, followUp, providerNo)
                    && ticklerDocsDao.hasAutomaticFollowUpForUpdate(id, followUp.sourceFdid())) {
                return tickler;
            }
        }
        return null;
    }

    /**
     * An automatic reminder still applies only to the same provider and interval, through its due date.
     */
    private static boolean keepsThePromise(Tickler tickler, FollowUp followUp, String providerNo) {
        if (tickler.getStatus() != Tickler.STATUS.A
                || !Objects.equals(tickler.getDemographicNo(), followUp.demographicNo())
                || !providerNo.equals(tickler.getTaskAssignedTo())
                || tickler.getServiceDate() == null || tickler.getCreateDate() == null) {
            return false;
        }
        LocalDate due = day(tickler.getServiceDate());
        return due.equals(day(tickler.getCreateDate()).plusWeeks(followUp.weeks())) && !due.isBefore(LocalDate.now());
    }

    private static LocalDate day(Date date) {
        return new Timestamp(date.getTime()).toLocalDateTime().toLocalDate();
    }
}
