/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.core;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Real chart, eForm, queue and audit tables inside the test's rollback transaction. */
@Tag("integration")
@Tag("fax")
class FaxPollResultWriterIntegrationTest extends CarlosTestBase {
    @Autowired private FaxJobDao jobs;
    @Autowired private FaxClientLogDao logs;
    @Autowired private EFormDataDao forms;
    @Autowired private SecRoleDao roles;
    @Autowired private CaseManagementManager chart;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;

    @Test
    void shouldFileOneLinkedNotePerRecipient_whenConfirmationsAreRepeated() {
        var writer = new FaxPollResultWriter(jobs, logs, forms, chart, mock(EctProgramManager.class), roles);
        EFormData form = new EFormData();
        form.setDemographicId(100);
        form.setFormId(1);
        form.setCurrent(true);
        form.setFormName("FAKE referral");
        form.setProviderNo("999998");
        form.setFormData("FAKE");
        forms.persist(form);
        FaxJob primary = sent(form, 6101L, "16045550101");
        FaxJob copy = sent(form, 6102L, "16045550102");
        em.flush();
        em.clear();

        primary.setStatus(FaxJob.STATUS.COMPLETE);
        writer.persist(primary);
        em.flush();
        em.clear();
        assertThat(jobs.find(copy.getId().intValue()).getStatus()).isEqualTo(FaxJob.STATUS.SENT);
        assertThat(chart.getLinkByTableId(CaseManagementNoteLink.EFORMDATA, form.getId().longValue())).hasSize(1);

        writer.persist(primary);
        copy.setStatus(FaxJob.STATUS.COMPLETE);
        writer.persist(copy);
        em.flush();
        em.clear();
        assertThat(chart.getLinkByTableId(CaseManagementNoteLink.EFORMDATA, form.getId().longValue())).hasSize(2);
        for (FaxJob job : java.util.List.of(primary, copy)) {
            assertThat(jobs.find(job.getId().intValue()).getStatus()).isEqualTo(FaxJob.STATUS.COMPLETE);
            var link = chart.getLatestLinkByTableId(CaseManagementNoteLink.EFORMDATA, form.getId().longValue(),
                    "fax:" + job.getId());
            var note = chart.getNote(link.getNoteId().toString());
            assertThat(note.getDemographic_no()).isEqualTo("100");
            assertThat(note.getNote()).contains("delivery confirmed", "FAKE referral", job.getDestination());
        }
    }

    private FaxJob sent(EFormData form, long remoteId, String destination) {
        FaxJob job = new FaxJob();
        job.setJobId(remoteId);
        job.setFax_line("16045550103");
        job.setFile_name("synthetic.pdf");
        job.setDestination(destination);
        job.setStamp(new Date());
        job.setOscarUser(form.getProviderNo());
        job.setDemographicNo(form.getDemographicId());
        job.setDirection(FaxJob.Direction.OUT);
        job.setStatus(FaxJob.STATUS.SENT);
        jobs.persist(job);
        FaxClientLog log = new FaxClientLog();
        log.setTransactionType("EFORM");
        log.setRequestId(form.getId());
        log.setFaxId(job.getId());
        log.setStartTime(new Date());
        log.setProviderNo(form.getProviderNo());
        logs.persist(log);
        return job;
    }
}
