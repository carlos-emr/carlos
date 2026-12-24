/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class FaxJobDaoImpl extends AbstractDaoImpl<FaxJob> implements FaxJobDao {

    public FaxJobDaoImpl() {
        super(FaxJob.class);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public FaxJob findForUpdate(int id) {
        FaxJob job = entityManager.find(FaxJob.class, id, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (job != null) entityManager.refresh(job, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return job;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public boolean cancelBlockedWaitingJob(int id) {
        FaxJob job = findForUpdate(id);
        if (job == null || job.getStatus() != FaxJob.STATUS.WAITING || job.getJobId() != null
                || job.getDirection() == FaxJob.Direction.IN) return false;
        var lines = FaxRouting.storedForms(job.getFax_line());
        if (lines.isEmpty()) return false;
        var accounts = entityManager.createQuery(
                "select c from FaxConfig c order by c.id", FaxConfig.class)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_READ).getResultList();
        if (!FaxRouting.isBlocked(FaxRouting.blockedLines(accounts), job.getFax_line())) return false;
        job.setStatus(FaxJob.STATUS.CANCELLED);
        job.setStatusString(LOCAL_CANCELLATION_MESSAGE);
        // A repeated locking refresh in this transaction must see the disposition.
        entityManager.flush();
        return true;
    }

    /** How the lines of this account may be stored: a received fax names its line, not the account's user. */
    private Set<String> faxLines(String faxUser) {
        Set<String> lines = new HashSet<>();
        entityManager.createQuery("select c.faxNumber from FaxConfig c where c.faxUser = :faxUser", String.class)
                .setParameter("faxUser", faxUser).getResultList()
                .forEach(line -> lines.addAll(FaxRouting.storedForms(line)));
        return lines;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<FaxJob> getFaxStatusByDateDemographicProviderStatusTeam(String demographic_no, String provider_no,
                                                                        String status, String team, Date beginDate, Date endDate) {

        StringBuilder sql = new StringBuilder("select job from FaxJob job ");
        Set<String> teamLines = team == null ? Set.of() : faxLines(team);

        if (demographic_no != null || status != null || team != null || beginDate != null || endDate != null
                || provider_no != null) {
            sql.append(" where ");
        }

        boolean firstClause = true;

        if (demographic_no != null) {
            if (!firstClause) sql.append(" and ");
            sql.append("job.demographicNo = :demographic");
            firstClause = false;
        }
        if (status != null) {
            if (!firstClause) sql.append(" and ");
            sql.append("job.status = :status");
            firstClause = false;
        }
        if (team != null) {
            if (!firstClause) sql.append(" and ");
            sql.append("(((job.direction is null or job.direction <> :incoming) and job.user = :team)");
            if (!teamLines.isEmpty()) sql.append(" or (job.direction = :incoming and job.fax_line in :teamLines)");
            sql.append(")");
            firstClause = false;
        }
        if (beginDate != null) {
            if (!firstClause) sql.append(" and ");
            sql.append("job.stamp >= :beginDate");
            firstClause = false;
        }
        if (endDate != null) {
            if (!firstClause) sql.append(" and ");
            sql.append("job.stamp <= :endDate");
            firstClause = false;
        }
        if (provider_no != null) {
            if (!firstClause) sql.append(" and ");
            sql.append("job.oscarUser = :provider");
            firstClause = false;
        }
        
        // Create query and set parameters
        Query query = entityManager.createQuery(sql.toString());
        
        if (demographic_no != null) {
            query.setParameter("demographic", Integer.parseInt(demographic_no));
        }
        if (status != null) {
            query.setParameter("status", FaxJob.STATUS.valueOf(status));
        }
        if (team != null) {
            query.setParameter("team", team);
            query.setParameter("incoming", FaxJob.Direction.IN);
            if (!teamLines.isEmpty()) query.setParameter("teamLines", teamLines);
        }
        if (beginDate != null) {
            query.setParameter("beginDate", beginDate);
        }
        if (endDate != null) {
            query.setParameter("endDate", endDate);
        }
        if (provider_no != null) {
            query.setParameter("provider", provider_no);
        }

        List<FaxJob> faxJobList = query.getResultList();

        Collections.sort(faxJobList);

        return faxJobList;
    }

    @Override
    public BlockedWork countBlockedWork(String line) {
        if (line == null || line.isBlank()) return new BlockedWork(0, 0, 0, 0);
        // A provider ID means delivery may already be in progress, even for WAITING.
        // UNKNOWN means dispatch was claimed or interrupted before confirmation.
        Object[] counts = entityManager.createQuery("""
                select count(case when j.status = :waiting and j.jobId is null then 1 end),
                       count(case when j.status = :sent or j.status = :unknown or (j.status = :waiting and j.jobId is not null) then 1 end),
                       count(case when j.status = :error and j.direction = :outgoing then 1 end),
                       count(case when j.status = :error and j.direction is null then 1 end)
                from FaxJob j where j.fax_line in :lines
                and (j.direction is null or j.direction <> :incoming)
                """, Object[].class)
                .setParameter("waiting", FaxJob.STATUS.WAITING)
                .setParameter("sent", FaxJob.STATUS.SENT)
                .setParameter("unknown", FaxJob.STATUS.UNKNOWN)
                .setParameter("error", FaxJob.STATUS.ERROR)
                .setParameter("lines", FaxRouting.storedForms(line))
                .setParameter("outgoing", FaxJob.Direction.OUT)
                .setParameter("incoming", FaxJob.Direction.IN)
                .getSingleResult();
        return new BlockedWork((Long) counts[0], (Long) counts[1], (Long) counts[2], (Long) counts[3]);
    }

    @Override
    public List<FaxJob> getReadyToSendFaxes(String number) {
        Set<String> lines = FaxRouting.storedForms(number);
        if (lines.isEmpty()) {
            return List.of();
        }
        // these faxes are "waiting" to be sent
        // they become "sent" after they clear the api
        return entityManager.createQuery(
                        "select job from FaxJob job where job.status = :status and job.fax_line in :lines "
                                + "and job.jobId is null and (job.direction is null or job.direction <> :incoming)",
                        FaxJob.class)
                .setParameter("status", FaxJob.STATUS.WAITING)
                .setParameter("lines", lines)
                .setParameter("incoming", FaxJob.Direction.IN)
                .getResultList();
    }

    // The queue scan and the admin page can both hold stale snapshots. Serialize the
    // two decisions on the same row and release the lock before calling the provider.
    private FaxJob lockWaiting(int id, String faxLine) {
        FaxJob job = findForUpdate(id);
        if (job == null || job.getStatus() != FaxJob.STATUS.WAITING || job.getJobId() != null
                || job.getDirection() == FaxJob.Direction.IN
                || faxLine == null || job.getFax_line() == null
                || !FaxRouting.sameLine(faxLine, job.getFax_line())) {
            return null;
        }
        return job;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public FaxJob claimForSending(int id, String faxLine, String accountUser) {
        FaxJob job = lockWaiting(id, faxLine);
        if (job == null) return null;

        // A line may have been reassigned since the document was queued. Never hand
        // the document to a different account, even if the queue scan predates the change.
        if (!FaxRouting.matchesSender(accountUser, job)) {
            job.setStatus(FaxJob.STATUS.UNKNOWN);
            job.setStatusString("Sending account changed or missing. Verify the account before resending.");
            return null;
        }

        // Send a detached copy of the waiting job. Until the provider responds
        // the outcome is unknown. If the process stops here, a later poll must never
        // send this document a second time or report a successful local cancellation.
        FaxJob outbound = new FaxJob(job);
        outbound.setId(job.getId());
        job.setStatus(FaxJob.STATUS.UNKNOWN);
        job.setStatusString("Awaiting fax service confirmation. If interrupted, check delivery before sending again.");
        return outbound;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean cancelWaiting(int id, String faxLine) {
        FaxJob job = lockWaiting(id, faxLine);
        if (job == null) return false;

        job.setStatus(FaxJob.STATUS.CANCELLED);
        job.setStatusString("Cancelled before transmission");
        return true;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<FaxJob> getInprogressFaxesByJobId() {
        // Keep blocked jobs available for manual review without loading or looking them up
        // individually on every scheduler cycle. Missing configurations still reach orphan handling.
        var blocked = FaxRouting.blockedLines(entityManager.createQuery(
                "select c from FaxConfig c", FaxConfig.class).getResultList());
        String hql = "select job from FaxJob job where job.status in (:sent, :waiting) and job.jobId is not null";
        if (!blocked.isEmpty()) hql += " and (job.fax_line is null or job.fax_line not in :blocked)";
        TypedQuery<FaxJob> query = entityManager.createQuery(hql, FaxJob.class)
                .setParameter("sent", FaxJob.STATUS.SENT)
                .setParameter("waiting", FaxJob.STATUS.WAITING);
        if (!blocked.isEmpty()) query.setParameter("blocked", blocked);
        List<FaxJob> faxJobList = new java.util.ArrayList<>(query.getResultList());
        if (!blocked.isEmpty()) {
            faxJobList.removeIf(job -> FaxRouting.isBlocked(blocked, job.getFax_line()));
        }

        Collections.sort(faxJobList);

        return faxJobList;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<FaxJob> findByProviderJobId(Long jobId) {
        Query query = entityManager.createQuery(
                "select job from FaxJob job where job.jobId = ?1");

        query.setParameter(1, jobId);

        return query.getResultList();
    }

    /**
     * All {@link FaxJob} rows whose staged file name equals {@code fileName}.
     * Used by the retry path to locate the row for a quarantined document
     * (which carries no provider job id). Returns an empty list when none
     * match; order is unspecified.
     */
    @Override
    public List<FaxJob> findByFileName(String fileName) {
        TypedQuery<FaxJob> query = entityManager.createQuery(
                "select job from FaxJob job where job.file_name = ?1", FaxJob.class);

        query.setParameter(1, fileName);

        return query.getResultList();
    }

}
