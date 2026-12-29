/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Date;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for {@link FaxJobDao} outbound-queue queries and the
 * provider-job-id duplicate-prevention lookup.
 *
 * <p>Runs against the H2 test schema generated from the {@link FaxJob} entity. All fax
 * numbers are fictitious test numbers (416555xxxx / 905555xxxx) and no credentials are
 * involved.</p>
 *
 * @since 2026-08-21
 * @see FaxJobDao
 */
@DisplayName("FaxJob Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("fax")
@Transactional
public class FaxJobDaoIntegrationTest extends CarlosTestBase {

    private static final String FAX_LINE = "4165550100";

    @Autowired
    private FaxJobDao faxJobDao;

    @Autowired
    private FaxConfigDao faxConfigDao;

    @Test
    @Tag("query")
    @DisplayName("should return only WAITING jobs without a job id when getting ready-to-send faxes")
    void shouldReturnOnlyWaitingJobsWithoutJobId_whenGettingReadyToSendFaxes() {
        // Given: a WAITING job on the line without a provider job id (the only ready one),
        // a WAITING job already handed to the provider (jobId set), a SENT job, and a
        // WAITING job on a different line
        FaxJob ready = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, null);
        persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, 101L);
        persistFaxJob(FaxJob.STATUS.SENT, FAX_LINE, null);
        persistFaxJob(FaxJob.STATUS.WAITING, "9055550111", null);

        // When
        List<FaxJob> result = faxJobDao.getReadyToSendFaxes(FAX_LINE);

        // Then
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getId()).isEqualTo(ready.getId());
        assertThat(result.get(0).getStatus()).isEqualTo(FaxJob.STATUS.WAITING);
        assertThat(result.get(0).getJobId()).isNull();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldHoldQueuedJob_whenLineChangesAccounts() {
        FaxJob queued = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, null);
        try {
            assertThat(faxJobDao.claimForSending(queued.getId(), FAX_LINE, "other")).isNull();
            assertThat(faxJobDao.find(queued.getId()).getStatus()).isEqualTo(FaxJob.STATUS.UNKNOWN);
            assertThat(faxJobDao.getReadyToSendFaxes(FAX_LINE)).isEmpty();
        } finally {
            faxJobDao.remove(queued);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should commit only one of cancellation and dispatch despite stale queue snapshots")
    void shouldSerializeCancellationAndDispatch_whenBothReadWaiting() {
        // Independent transactions exercise both orders of the race and any subsequent poll.
        FaxJob first = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, null);
        FaxJob second = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, null);
        FaxJob remote = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, 444L);
        try {
            assertThat(faxJobDao.getReadyToSendFaxes(FAX_LINE)).extracting(FaxJob::getId)
                    .containsExactlyInAnyOrder(first.getId(), second.getId());
            assertThat(faxJobDao.claimForSending(first.getId(), "9055550111", "-1")).isNull();
            FaxJob payload = faxJobDao.claimForSending(first.getId(), FAX_LINE, "-1");
            assertThat(payload.getId()).isEqualTo(first.getId());
            assertThat(payload.getStatus()).isEqualTo(FaxJob.STATUS.WAITING);
            assertThat(payload.getFile_name()).isEqualTo(first.getFile_name());

            // While one handoff is in flight another sender cannot claim it, and
            // a cancellation can succeed only for the other, still waiting job.
            assertThat(faxJobDao.claimForSending(first.getId(), FAX_LINE, "-1")).isNull();
            assertThat(faxJobDao.cancelWaiting(first.getId(), FAX_LINE)).isFalse();
            assertThat(faxJobDao.cancelWaiting(second.getId(), FAX_LINE)).isTrue();
            assertThat(faxJobDao.claimForSending(second.getId(), FAX_LINE, "-1")).isNull();
            assertThat(faxJobDao.find(first.getId()).getStatus()).isEqualTo(FaxJob.STATUS.UNKNOWN);
            assertThat(faxJobDao.find(second.getId()).getStatus()).isEqualTo(FaxJob.STATUS.CANCELLED);
            assertThat(faxJobDao.getReadyToSendFaxes(FAX_LINE)).isEmpty();

            // Even a WAITING row with a provider id requires provider-side cancellation.
            assertThat(faxJobDao.cancelWaiting(remote.getId(), FAX_LINE)).isFalse();
            assertThat(faxJobDao.claimForSending(remote.getId(), FAX_LINE, "-1")).isNull();
        } finally {
            faxJobDao.remove(first);
            faxJobDao.remove(second);
            faxJobDao.remove(remote);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldCommitExactlyOneOutcome_whenSendAndCancelRaceOnTheSameRow() throws Exception {
        FaxJob queued = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, null);
        Integer id = queued.getId();
        var start = new CyclicBarrier(2);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var dispatch = workers.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return faxJobDao.claimForSending(id, FAX_LINE, "-1") != null;
            });
            var cancel = workers.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return faxJobDao.cancelWaiting(id, FAX_LINE);
            });

            boolean claimed = dispatch.get(20, TimeUnit.SECONDS);
            assertThat(cancel.get(20, TimeUnit.SECONDS)).isNotEqualTo(claimed);
            assertThat(faxJobDao.find(id).getStatus())
                    .isEqualTo(claimed ? FaxJob.STATUS.UNKNOWN : FaxJob.STATUS.CANCELLED);
        } finally {
            faxJobDao.remove(queued);
        }
    }

    @Test
    @Tag("query")
    @DisplayName("should return SENT and WAITING jobs with a job id when getting in-progress faxes")
    void shouldReturnSentAndWaitingJobsWithJobId_whenGettingInprogressFaxes() {
        // Given: in-progress = (SENT or WAITING) with a provider job id
        FaxJob sentWithJobId = persistFaxJob(FaxJob.STATUS.SENT, FAX_LINE, 201L);
        FaxJob waitingWithJobId = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, 202L);
        persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, null);
        persistFaxJob(FaxJob.STATUS.RECEIVED, FAX_LINE, 203L);
        persistFaxJob(FaxJob.STATUS.ERROR, FAX_LINE, 204L);

        // When
        List<FaxJob> result = faxJobDao.getInprogressFaxesByJobId();

        // Then
        assertThat(result)
                .extracting(FaxJob::getId)
                .containsExactlyInAnyOrder(sentWithJobId.getId(), waitingWithJobId.getId());
    }

    @Test
    @Tag("create")
    @DisplayName("should persist a job id beyond int range for the SRFax FaxDetailsID")
    void shouldPersistJobIdBeyondIntRange_forSrfaxFaxDetailsId() {
        // Given: SRFax FaxDetailsID values exceed Integer.MAX_VALUE - the column must be BIGINT
        long largeJobId = 3_000_000_000L;
        FaxJob job = persistFaxJob(FaxJob.STATUS.SENT, FAX_LINE, largeJobId);

        // When: query round-trips the value through the database column
        List<FaxJob> found = faxJobDao.findByProviderJobId(largeJobId);

        // Then
        assertThat(found).hasSize(1);
        assertThat(found.get(0).getId()).isEqualTo(job.getId());
        assertThat(found.get(0).getJobId()).isEqualTo(largeJobId);
    }

    @Test
    @Tag("query")
    @DisplayName("should find rows by provider job id and return empty for an unknown id")
    void shouldFindRows_byProviderJobId() {
        // Given: two rows sharing a provider job id (e.g. an ERROR retry plus the final
        // RECEIVED import) and an unrelated row
        FaxJob errorRow = persistFaxJob(FaxJob.STATUS.ERROR, FAX_LINE, 777L);
        FaxJob receivedRow = persistFaxJob(FaxJob.STATUS.RECEIVED, FAX_LINE, 777L);
        persistFaxJob(FaxJob.STATUS.RECEIVED, FAX_LINE, 778L);

        // When / Then: both rows for the shared id
        assertThat(faxJobDao.findByProviderJobId(777L))
                .extracting(FaxJob::getId)
                .containsExactlyInAnyOrder(errorRow.getId(), receivedRow.getId());

        // When / Then: unknown id yields an empty list, never null
        assertThat(faxJobDao.findByProviderJobId(999_999L)).isEmpty();
    }

    // -- helper methods --

    private FaxJob persistFaxJob(FaxJob.STATUS status, String faxLine, Long jobId) {
        return persistFaxJob(status, faxLine, jobId, null);
    }

    private FaxJob persistFaxJob(FaxJob.STATUS status, String faxLine, Long jobId, FaxJob.Direction direction) {
        FaxJob job = new FaxJob();
        job.setStatus(status);
        job.setFax_line(faxLine);
        job.setJobId(jobId);
        job.setDirection(direction);
        job.setUser("-1");
        job.setDestination("9055550122");
        job.setFile_name("test-fax.pdf");
        job.setStamp(new Date());
        faxJobDao.persist(job);
        assertThat(job.getId()).isPositive();
        return job;
    }

    @Test
    void shouldSeparatePendingFromUnconfirmedJobs_whenReportingRetiredLines() {
        persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, null);
        persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, 51L);
        persistFaxJob(FaxJob.STATUS.SENT, "1" + FAX_LINE, 52L);
        persistFaxJob(FaxJob.STATUS.ERROR, FAX_LINE, 53L).setDirection(FaxJob.Direction.OUT);
        persistFaxJob(FaxJob.STATUS.ERROR, FAX_LINE, 56L);
        persistFaxJob(FaxJob.STATUS.ERROR, FAX_LINE, 54L).setDirection(FaxJob.Direction.IN);
        persistFaxJob(FaxJob.STATUS.COMPLETE, FAX_LINE, 55L);
        persistFaxJob(FaxJob.STATUS.WAITING, "9055550112", null);
        assertThat(faxJobDao.countBlockedWork(FAX_LINE)).isEqualTo(new FaxJobDao.BlockedWork(1, 2, 1, 1));
        assertThat(faxJobDao.countBlockedWork("1" + FAX_LINE)).isEqualTo(faxJobDao.countBlockedWork(FAX_LINE));
        assertThat(faxJobDao.countBlockedWork(null)).isEqualTo(new FaxJobDao.BlockedWork(0, 0, 0, 0));
        assertThat(faxJobDao.countBlockedWork(" ")).isEqualTo(new FaxJobDao.BlockedWork(0, 0, 0, 0));
    }

    @Test
    void shouldOmitBlockedLinesFromStatusSweep_withoutChangingJobsOrHidingOrphans() {
        String shared = "4165550121";
        String eligible = "4165550122";
        for (String line : List.of(FAX_LINE, shared, shared, eligible)) {
            var account = new FaxConfig();
            account.setFaxNumber(line);
            account.setActive(true);
            account.setProviderType(FAX_LINE.equals(line)
                    ? FaxConfig.ProviderType.MIDDLEWARE
                    : FaxConfig.ProviderType.SRFAX);
            faxConfigDao.persist(account);
        }
        var retired = persistFaxJob(FaxJob.STATUS.SENT, "1" + FAX_LINE, 71L);
        var ambiguous = persistFaxJob(FaxJob.STATUS.WAITING, shared, 72L);
        var supported = persistFaxJob(FaxJob.STATUS.SENT, eligible, 73L);
        var orphan = persistFaxJob(FaxJob.STATUS.WAITING, "4165550123", 74L);
        assertThat(faxJobDao.getInprogressFaxesByJobId()).extracting(FaxJob::getId)
                .containsExactlyInAnyOrder(supported.getId(), orphan.getId());
        assertThat(faxJobDao.find(retired.getId())).extracting(FaxJob::getStatus).isEqualTo(FaxJob.STATUS.SENT);
        assertThat(faxJobDao.find(ambiguous.getId())).extracting(FaxJob::getStatus).isEqualTo(FaxJob.STATUS.WAITING);
    }

    @Test
    void shouldCancelOnlyBlockedOutboundWaitingJobsWithoutRemoteId_whenManuallyRetiringWork() {
        String supported = "4165550122";
        for (String line : List.of(FAX_LINE, supported)) {
            var account = new FaxConfig();
            account.setFaxNumber(line);
            account.setActive(true);
            account.setProviderType(FAX_LINE.equals(line) ? FaxConfig.ProviderType.MIDDLEWARE : FaxConfig.ProviderType.SRFAX);
            faxConfigDao.persist(account);
        }
        var pending = persistFaxJob(FaxJob.STATUS.WAITING, "1" + FAX_LINE, null);
        var inbound = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, null);
        inbound.setDirection(FaxJob.Direction.IN);
        var submitted = persistFaxJob(FaxJob.STATUS.WAITING, FAX_LINE, 74L);
        var sent = persistFaxJob(FaxJob.STATUS.SENT, FAX_LINE, null);
        var live = persistFaxJob(FaxJob.STATUS.WAITING, supported, null);
        var missingLine = persistFaxJob(FaxJob.STATUS.WAITING, "", null);
        // Flush the direction before the locking refresh re-reads the row.
        faxJobDao.getInprogressFaxesByJobId();

        assertThat(faxJobDao.cancelBlockedWaitingJob(pending.getId())).isTrue();
        assertThat(faxJobDao.cancelBlockedWaitingJob(pending.getId())).isFalse();
        assertThat(pending.getStatus()).isEqualTo(FaxJob.STATUS.CANCELLED);
        assertThat(pending.getStatusString()).contains("locally only", "Remote delivery not verified");
        for (var protectedJob : List.of(inbound, submitted, sent, live, missingLine)) {
            var original = protectedJob.getStatus();
            assertThat(faxJobDao.cancelBlockedWaitingJob(protectedJob.getId())).isFalse();
            assertThat(protectedJob.getStatus()).isEqualTo(original);
        }
        assertThat(faxJobDao.cancelBlockedWaitingJob(-1)).isFalse();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @Tag("query")
    @DisplayName("should match and claim WAITING jobs across 10-digit and 11-digit line formats while excluding incoming jobs")
    void shouldMatchAndClaimWaitingJobsAcrossLineFormats_whileExcludingIncoming() {
        String tenDigit = "6045551234";
        String elevenDigit = "16045551234";
        FaxJob elevenDigitJob = persistFaxJob(FaxJob.STATUS.WAITING, elevenDigit, null, FaxJob.Direction.OUT);
        FaxJob tenDigitJob = persistFaxJob(FaxJob.STATUS.WAITING, tenDigit, null, null);
        FaxJob incomingJob = persistFaxJob(FaxJob.STATUS.WAITING, elevenDigit, null, FaxJob.Direction.IN);
        try {
            assertThat(faxJobDao.getReadyToSendFaxes(tenDigit))
                    .extracting(FaxJob::getId)
                    .containsExactlyInAnyOrder(elevenDigitJob.getId(), tenDigitJob.getId())
                    .doesNotContain(incomingJob.getId());
            assertThat(faxJobDao.getReadyToSendFaxes(elevenDigit))
                    .extracting(FaxJob::getId)
                    .containsExactlyInAnyOrder(elevenDigitJob.getId(), tenDigitJob.getId())
                    .doesNotContain(incomingJob.getId());
            assertThat(faxJobDao.getReadyToSendFaxes(null)).isEmpty();
            assertThat(faxJobDao.getReadyToSendFaxes(" ")).isEmpty();

            FaxJob claimedFromTenDigit = faxJobDao.claimForSending(elevenDigitJob.getId(), tenDigit, "-1");
            assertThat(claimedFromTenDigit).isNotNull();
            assertThat(claimedFromTenDigit.getId()).isEqualTo(elevenDigitJob.getId());

            FaxJob claimedFromElevenDigit = faxJobDao.claimForSending(tenDigitJob.getId(), elevenDigit, "-1");
            assertThat(claimedFromElevenDigit).isNotNull();
            assertThat(claimedFromElevenDigit.getId()).isEqualTo(tenDigitJob.getId());

            assertThat(faxJobDao.claimForSending(incomingJob.getId(), tenDigit, "-1")).isNull();
        } finally {
            faxJobDao.remove(elevenDigitJob);
            faxJobDao.remove(tenDigitJob);
            faxJobDao.remove(incomingJob);
        }
    }

    @Test
    @Tag("query")
    @DisplayName("should count outbound UNKNOWN jobs as unconfirmed while excluding incoming UNKNOWN jobs")
    void shouldCountUnknownOutboundJobsAsUnconfirmed_whenCountingBlockedWork() {
        persistFaxJob(FaxJob.STATUS.UNKNOWN, FAX_LINE, null, FaxJob.Direction.OUT);
        persistFaxJob(FaxJob.STATUS.UNKNOWN, "1" + FAX_LINE, 81L, null);
        persistFaxJob(FaxJob.STATUS.UNKNOWN, FAX_LINE, 82L, FaxJob.Direction.IN);

        assertThat(faxJobDao.countBlockedWork(FAX_LINE)).isEqualTo(new FaxJobDao.BlockedWork(0, 2, 0, 0));
    }

    @Test
    @Tag("filter")
    @DisplayName("should list an account's received faxes by its line and its sent faxes by its user")
    void shouldListReceivedAndSentFaxes_byAccount() {
        for (String[] account : new String[][] {{"770077", FAX_LINE}, {"880088", "4165550122"}, {"990099", null}}) {
            var config = new FaxConfig();
            config.setFaxUser(account[0]);
            config.setFaxNumber(account[1]);
            config.setActive(true);
            config.setProviderType(FaxConfig.ProviderType.SRFAX);
            faxConfigDao.persist(config);
        }
        var received = persistFaxJob(FaxJob.STATUS.RECEIVED, FAX_LINE, 91L, FaxJob.Direction.IN);
        var receivedLongForm = persistFaxJob(FaxJob.STATUS.ERROR, "1" + FAX_LINE, 92L, FaxJob.Direction.IN);
        var sent = persistFaxJob(FaxJob.STATUS.SENT, FAX_LINE, 93L, FaxJob.Direction.OUT);
        sent.setUser("770077");
        // The line belonged to another account when this one was sent.
        var sentByFormerOwner = persistFaxJob(FaxJob.STATUS.SENT, FAX_LINE, 94L, FaxJob.Direction.OUT);
        sentByFormerOwner.setUser("660066");
        var legacySent = persistFaxJob(FaxJob.STATUS.SENT, null, 95L, null);
        legacySent.setUser("770077");
        var otherReceived = persistFaxJob(FaxJob.STATUS.RECEIVED, "4165550122", 96L, FaxJob.Direction.IN);
        var sentWithoutLine = persistFaxJob(FaxJob.STATUS.SENT, null, 97L, FaxJob.Direction.OUT);
        sentWithoutLine.setUser("990099");
        faxJobDao.flush();

        assertThat(faxesOf("770077", null)).containsExactlyInAnyOrder(
                received.getId(), receivedLongForm.getId(), sent.getId(), legacySent.getId());
        assertThat(faxesOf("880088", null)).containsExactly(otherReceived.getId());
        assertThat(faxesOf("990099", null)).containsExactly(sentWithoutLine.getId());
        assertThat(faxesOf("770077", "RECEIVED")).containsExactly(received.getId());
        assertThat(faxesOf("unknown", null)).isEmpty();
    }

    private List<Integer> faxesOf(String account, String status) {
        return faxJobDao.getFaxStatusByDateDemographicProviderStatusTeam(null, null, status, account, null, null)
                .stream().map(FaxJob::getId).toList();
    }

    @Test
    @Tag("query")
    @DisplayName("should omit formatted legacy blocked lines from status sweeps and allow local cancellation")
    void shouldBlockAndCancelFormattedLegacyLines_inStatusSweepAndLocalCancellation() {
        // Flyway allows ten characters in fax_config and eleven on a job. Oversized legacy
        // spellings are truncated on refresh there. Exercise those on the wider generated schema.
        boolean releasedSchema = "flyway".equals(System.getenv("CARLOS_TEST_MARIADB_SCHEMA"));
        FaxConfig retired = new FaxConfig();
        retired.setFaxNumber(releasedSchema ? "4165550190" : "(416) 555-0190");
        retired.setActive(true);
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        faxConfigDao.persist(retired);

        FaxJob formattedInProgress = persistFaxJob(FaxJob.STATUS.SENT,
                releasedSchema ? "416555-0190" : "416-555-0190", 901L, FaxJob.Direction.OUT);
        String waitingLine = releasedSchema ? "416-5550190" : "1-416-555-0190";
        FaxJob waitingFormatted = persistFaxJob(FaxJob.STATUS.WAITING, waitingLine, null, FaxJob.Direction.OUT);

        assertThat(faxJobDao.getInprogressFaxesByJobId())
                .extracting(FaxJob::getId)
                .doesNotContain(formattedInProgress.getId());
        assertThat(faxJobDao.cancelBlockedWaitingJob(waitingFormatted.getId())).isTrue();
        assertThat(waitingFormatted.getStatus()).isEqualTo(FaxJob.STATUS.CANCELLED);
        assertThat(waitingFormatted.getFax_line()).isEqualTo(waitingLine);
    }
}
