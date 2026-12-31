/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.core;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.Objects;

/** Commit a provider poll and its chart event together, after network I/O has finished. */
@Service
public class FaxPollResultWriter {
    private final FaxJobDao jobs;
    private final FaxClientLogDao logs;
    private final EFormDataDao forms;
    private final CaseManagementManager chart;
    private final EctProgramManager programs;
    private final SecRoleDao roles;

    public FaxPollResultWriter(FaxJobDao jobs, FaxClientLogDao logs, EFormDataDao forms,
                               CaseManagementManager chart, EctProgramManager programs, SecRoleDao roles) {
        this.jobs = jobs;
        this.logs = logs;
        this.forms = forms;
        this.chart = chart;
        this.programs = programs;
        this.roles = roles;
    }

    /**
     * Serialize all poll results, including failures, so a stale response cannot reopen
     * a completed job. A failed chart write rolls back to polling, never to dispatch.
     * @param result detached local job with the status returned by the provider
     */
    @Transactional
    public void persist(FaxJob result) {
        FaxJob job = jobs.findForUpdate(result.getId());
        if (job == null || job.getJobId() == null || !job.getJobId().equals(result.getJobId())
                || (job.getStatus() != FaxJob.STATUS.SENT && job.getStatus() != FaxJob.STATUS.WAITING)) {
            return;
        }
        job.setStatus(result.getStatus());
        job.setStatusString(result.getStatusString());
        if (job.getStatus() == FaxJob.STATUS.COMPLETE && job.getDirection() == FaxJob.Direction.OUT) {
            recordDelivery(job);
        }
    }

    private void recordDelivery(FaxJob job) {
        FaxClientLog log = logs.findClientLogbyFaxId(job.getId());
        if (log == null || !TransactionType.EFORM.name().equals(log.getTransactionType())) return;

        var form = log.getRequestId() == null ? null : forms.find(log.getRequestId().intValue());
        String provider = log.getProviderNo();
        if (form == null || job.getDemographicNo() == null || !job.getDemographicNo().equals(form.getDemographicId())
                || StringUtils.isBlank(provider) || !provider.equals(job.getOscarUser())
                || StringUtils.isBlank(form.getFormName()) || StringUtils.isBlank(job.getDestination())
                || job.getStamp() == null) {
            MiscUtils.getLogger().warn("Cannot establish chart binding for delivered eForm fax id {}", job.getId());
            return;
        }

        // Also guard against an independent writer (e.g. a late cancellation response)
        // returning a previously confirmed job to the polling set. Resends have new IDs.
        long formId = log.getRequestId().longValue();
        String delivery = "fax:" + job.getId();
        if (chart.getLatestLinkByTableId(CaseManagementNoteLink.EFORMDATA, formId, delivery) != null) return;

        // Follow the eForm chart convention. This is a new automated record, never
        // an edit to the clinician's note (which may already have been signed).
        Date now = new Date();
        String text = EFormFaxRecord.delivered(form.getFormName(), job, now);
        CaseManagementNote note = new CaseManagementNote();
        note.setUpdate_date(now);
        note.setObservation_date(now);
        note.setDemographic_no(job.getDemographicNo().toString());
        note.setProviderNo(provider);
        note.setSigning_provider_no(provider);
        note.setSigned(true);
        note.setProgram_no(EctProgram.programFor(programs, provider));
        var role = roles.findByName("doctor");
        note.setReporter_caisi_role(role == null ? "0" : Objects.toString(role.getId(), "0"));
        note.setReporter_program_team("0");
        note.setNote(text);
        note.setHistory(text);
        Long noteId = Objects.requireNonNull(chart.saveNoteSimpleReturnID(note));
        var link = new CaseManagementNoteLink(CaseManagementNoteLink.EFORMDATA, formId, noteId);
        link.setOtherId(delivery);
        chart.saveNoteLink(link);
    }
}
