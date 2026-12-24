/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentDecisionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConsentOverrideDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Writes consent decisions and the life of their consent sessions (plan sections 6.2 and 9).
 *
 * <p>Each write is a transaction of its own and is committed before the next gateway call
 * starts, so a row records what was about to be sent even when no answer comes back, and no row
 * lock is held while a call is in flight.</p>
 *
 * <p>A change to an existing row names the version the caller read. A row whose version has
 * moved on, which another request for the same decision changed meanwhile, is left alone and
 * the answer is empty; a change that loses that race at the moment it is written fails with the
 * persistence layer's optimistic-lock exception, which the caller treats the same way. Two
 * concurrent requests can therefore never both close or take over one session. A request about
 * to send a close it did not just write (a take-over, a claim) records it as on its way in the
 * same write, so the superseded window's rule, which sends only a close recorded as not sent,
 * does not send it too from a request that reads the row afterwards. The two unique keys
 * of the table are left to the database: a second decision for one
 * search, or a second open session for one user, fails with the database's exception, and the
 * caller reads the row that won.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrConsentOverridePersister {

    private final DhdrConsentOverrideDao overrideDao;

    /**
     * @param overrideDao DhdrConsentOverrideDao the decisions
     */
    public DhdrConsentOverridePersister(DhdrConsentOverrideDao overrideDao) {
        this.overrideDao = Objects.requireNonNull(overrideDao, "overrideDao");
    }

    /**
     * Records the user's decision, before anything else happens (DHDR09.04). Refuse and Cancel
     * are written finished; Continue is written with nothing sent yet.
     *
     * @param command    DhdrConsentDecisionCommand the decision
     * @param providerNo String the signed-in user
     * @param search     DhdrTransactionLog the blocked search it answers, already checked
     * @param now        Instant the current time
     * @return DhdrConsentOverride the row as written
     * @throws RuntimeException the database's own exception when the search already has a decision
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DhdrConsentOverride recordDecision(DhdrConsentDecisionCommand command, String providerNo,
            DhdrTransactionLog search, Instant now) {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(search, "search");
        Objects.requireNonNull(now, "now");
        DhdrConsentOverride row = new DhdrConsentOverride();
        row.setCreatedAt(now);
        row.setProviderNo(providerNo);
        row.setDemographicNo(command.demographicNo());
        row.setDecision(command.decision().name());
        row.setReason(command.reason());
        row.setSearchTransactionId(command.searchTransactionId());
        row.setSearchMode(search.getSearchMode());
        row.setSearchFrom(search.getSearchFrom());
        row.setSearchTo(search.getSearchTo());
        row.setState(DhdrConsentCodes.State.RECORDED.name());
        switch (command.decision()) {
            case REFUSE -> finishAtPrompt(row, DhdrConsentCodes.FinalOutcome.REFUSED, now);
            case CANCEL -> finishAtPrompt(row, DhdrConsentCodes.FinalOutcome.CANCELLED, now);
            case CONTINUE -> {
                // Nothing is sent yet: the consent step begins after this row is committed.
            }
            default -> throw new IllegalStateException("Unknown consent decision " + command.decision());
        }
        stamp(row, providerNo, now);
        overrideDao.persist(row);
        overrideDao.flush();
        return row;
    }

    /**
     * Binds a Continue to the ONE ID grant its consent step runs under, as its first context
     * event is about to be sent.
     *
     * @param overrideId long the decision
     * @param version    long the version the caller read
     * @param grantId    long the grant the request is bound to
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @return Optional&lt;DhdrConsentOverride&gt; the row, or empty when it moved on, is finished or is already bound
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<DhdrConsentOverride> beginContext(long overrideId, long version, long grantId,
            String providerNo, Instant now) {
        return current(overrideId, version)
                .filter(row -> row.getFinalOutcome() == null && row.getGrantId() == null)
                .map(row -> {
                    row.setGrantId(grantId);
                    row.setState(DhdrConsentCodes.State.CONTEXT_PENDING.name());
                    return save(row, providerNo, now);
                });
    }

    /**
     * Records that the patient is about to be opened: from this write the session is open and
     * holds the user's one open place, until its close is recorded.
     *
     * @param overrideId long the decision
     * @param version    long the version the caller read
     * @param hubTopic   String the topic the patient is opened on
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @return Optional&lt;DhdrConsentOverride&gt; the row, or empty when it moved on, is finished or
     *         has no ONE ID grant bound to it yet
     * @throws RuntimeException the database's own exception when the user has another open session
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<DhdrConsentOverride> openPatient(long overrideId, long version, String hubTopic,
            String providerNo, Instant now) {
        Objects.requireNonNull(hubTopic, "hubTopic");
        return current(overrideId, version)
                .filter(row -> row.getFinalOutcome() == null && row.getGrantId() != null)
                .map(row -> {
                    row.setOpenProviderNo(providerNo);
                    if (row.getPatientOpenedAt() == null) {
                        row.setPatientOpenedAt(now);
                    }
                    row.setHubTopic(hubTopic);
                    row.setState(DhdrConsentCodes.State.CONTEXT_PENDING.name());
                    return save(row, providerNo, now);
                });
    }

    /**
     * Records that every context event was acknowledged and the launch address was issued. Only
     * a session whose patient context was just sent ({@code CONTEXT_PENDING}) moves on.
     *
     * @param overrideId long the decision
     * @param version    long the version the caller read
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @return Optional&lt;DhdrConsentOverride&gt; the row, or empty when it moved on or is finished
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<DhdrConsentOverride> markViewletReady(long overrideId, long version, String providerNo,
            Instant now) {
        return current(overrideId, version)
                .filter(row -> row.getFinalOutcome() == null
                        && DhdrConsentCodes.State.CONTEXT_PENDING.name().equals(row.getState()))
                .map(row -> {
                    row.setState(DhdrConsentCodes.State.VIEWLET_READY.name());
                    return save(row, providerNo, now);
                });
    }

    /**
     * Records that the page reported the frame loaded.
     *
     * @param overrideId long the decision
     * @param version    long the version the caller read
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @return Optional&lt;DhdrConsentOverride&gt; the row, or empty when it moved on, is finished or was not ready
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<DhdrConsentOverride> markViewletOpen(long overrideId, long version, String providerNo,
            Instant now) {
        return current(overrideId, version)
                .filter(row -> row.getFinalOutcome() == null
                        && DhdrConsentCodes.State.VIEWLET_READY.name().equals(row.getState()))
                .map(row -> {
                    row.setState(DhdrConsentCodes.State.VIEWLET_OPEN.name());
                    return save(row, providerNo, now);
                });
    }

    /**
     * Finishes a decision: the session is closed and the user's open place freed.
     *
     * @param overrideId  long the decision
     * @param version     long the version the caller read
     * @param outcome     DhdrConsentCodes.FinalOutcome how it ended
     * @param closeStatus DhdrConsentCodes.CloseStatus what is known of its {@code Patient-close} at this moment
     * @param providerNo  String the signed-in user
     * @param now         Instant the current time
     * @return Optional&lt;DhdrConsentOverride&gt; the row, or empty when it moved on or was already finished
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<DhdrConsentOverride> close(long overrideId, long version, DhdrConsentCodes.FinalOutcome outcome,
            DhdrConsentCodes.CloseStatus closeStatus, String providerNo, Instant now) {
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(closeStatus, "closeStatus");
        return current(overrideId, version)
                .filter(row -> row.getFinalOutcome() == null)
                .map(row -> {
                    row.setState(DhdrConsentCodes.State.CLOSED.name());
                    row.setFinalOutcome(outcome.name());
                    row.setPatientCloseStatus(closeStatus.name());
                    row.setOpenProviderNo(null);
                    row.setCompletedAt(now);
                    return save(row, providerNo, now);
                });
    }

    /**
     * Marks another window's session as taken over. Of two requests taking over at once only one
     * succeeds. Its close is recorded as not needed when no patient was opened. Otherwise it is
     * recorded as not sent, or, when the caller is about to send it, as {@code FAILED}: sent and not
     * yet answered. The superseded window sends a close only while it is recorded as not sent, so
     * the two cannot both send it; the caller then records what became of the close it sent.
     *
     * @param overrideId     long the other session's decision
     * @param version        long the version the caller read
     * @param closeBeingSent boolean whether the caller sends the close once this returns
     * @param providerNo     String the signed-in user
     * @param now            Instant the current time
     * @return Optional&lt;DhdrConsentOverride&gt; the superseded row, or empty when another request got there first
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<DhdrConsentOverride> supersede(long overrideId, long version, boolean closeBeingSent,
            String providerNo, Instant now) {
        return current(overrideId, version)
                .filter(row -> row.getFinalOutcome() == null)
                .map(row -> {
                    DhdrConsentCodes.CloseStatus needed = neededClose(row);
                    row.setState(DhdrConsentCodes.State.CLOSED.name());
                    row.setFinalOutcome(DhdrConsentCodes.FinalOutcome.SUPERSEDED.name());
                    row.setPatientCloseStatus((closeBeingSent && needed == DhdrConsentCodes.CloseStatus.NOT_SENT
                            ? DhdrConsentCodes.CloseStatus.FAILED : needed).name());
                    row.setOpenProviderNo(null);
                    row.setCompletedAt(now);
                    return save(row, providerNo, now);
                });
    }

    /**
     * Claims the right to send a finished session's {@code Patient-close} once more, and records
     * the close as on its way in the same write ({@code FAILED}: sent and not yet answered), as a
     * take-over does. Only the request whose claim succeeds sends it. A request that reads the row
     * after the claim finds no close recorded as not sent, so the superseded window's rule, which
     * sends only such a close, cannot send it a second time. The caller then records what became
     * of the close it sent, or, when it sent nothing, gives the claim back with
     * {@link #releaseClose}.
     *
     * @param overrideId long the decision
     * @param version    long the version the caller read
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @return Optional&lt;DhdrConsentOverride&gt; the row as claimed, or empty when another request got
     *         there first, the session is not finished, or its close is recorded as neither not
     *         sent nor failed
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<DhdrConsentOverride> claimClose(long overrideId, long version, String providerNo, Instant now) {
        return current(overrideId, version)
                .filter(row -> row.getFinalOutcome() != null && isOwedClose(row.getPatientCloseStatus()))
                .map(row -> {
                    row.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.FAILED.name());
                    return save(row, providerNo, now);
                });
    }

    /**
     * Gives back a claim that sent nothing (no time left for the call, the gateway busy or
     * refusing it, the grant changed): the close is recorded as it was before the claim. A row
     * another request changed since is left alone.
     *
     * @param overrideId long the decision
     * @param version    long the version {@link #claimClose} returned
     * @param before     DhdrConsentCodes.CloseStatus the close status the claim replaced
     * @param providerNo String the signed-in user
     * @param now        Instant the current time
     * @return Optional&lt;DhdrConsentOverride&gt; the row, or empty when it moved on
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<DhdrConsentOverride> releaseClose(long overrideId, long version,
            DhdrConsentCodes.CloseStatus before, String providerNo, Instant now) {
        Objects.requireNonNull(before, "before");
        return current(overrideId, version)
                .filter(row -> DhdrConsentCodes.CloseStatus.FAILED.name().equals(row.getPatientCloseStatus()))
                .map(row -> {
                    row.setPatientCloseStatus(before.name());
                    return save(row, providerNo, now);
                });
    }

    /**
     * Records what became of a {@code Patient-close} the caller sent after closing or claiming the row.
     *
     * @param overrideId  long the decision
     * @param closeStatus DhdrConsentCodes.CloseStatus what became of it
     * @param providerNo  String the signed-in user
     * @param now         Instant the current time
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordCloseStatus(long overrideId, DhdrConsentCodes.CloseStatus closeStatus, String providerNo,
            Instant now) {
        Objects.requireNonNull(closeStatus, "closeStatus");
        DhdrConsentOverride row = overrideDao.find(overrideId);
        if (row == null) {
            return;
        }
        row.setPatientCloseStatus(closeStatus.name());
        save(row, providerNo, now);
    }

    /**
     * Records the search that followed the viewlet (DHDR11.02).
     *
     * @param overrideId    long the decision
     * @param transactionId Long the search's first log row, or {@code null} when none was written
     * @param outcome       String the search's outcome code
     * @param providerNo    String the signed-in user
     * @param now           Instant the current time
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordResubmit(long overrideId, Long transactionId, String outcome, String providerNo, Instant now) {
        DhdrConsentOverride row = overrideDao.find(overrideId);
        if (row == null) {
            return;
        }
        row.setResubmitTransactionId(transactionId);
        row.setResubmitOutcome(outcome);
        save(row, providerNo, now);
    }

    /**
     * @param row DhdrConsentOverride a session
     * @return DhdrConsentCodes.CloseStatus {@code NOT_SENT} when its patient was opened, else {@code NOT_NEEDED}
     */
    public static DhdrConsentCodes.CloseStatus neededClose(DhdrConsentOverride row) {
        return row.getPatientOpenedAt() == null
                ? DhdrConsentCodes.CloseStatus.NOT_NEEDED : DhdrConsentCodes.CloseStatus.NOT_SENT;
    }

    /** A close not sent, or sent and not acknowledged, is one the session may still owe. */
    private static boolean isOwedClose(String closeStatus) {
        return DhdrConsentCodes.CloseStatus.NOT_SENT.name().equals(closeStatus)
                || DhdrConsentCodes.CloseStatus.FAILED.name().equals(closeStatus);
    }

    private Optional<DhdrConsentOverride> current(long overrideId, long version) {
        DhdrConsentOverride row = overrideDao.find(overrideId);
        if (row == null || row.getVersion() == null || row.getVersion() != version) {
            return Optional.empty();
        }
        return Optional.of(row);
    }

    private DhdrConsentOverride save(DhdrConsentOverride row, String providerNo, Instant now) {
        stamp(row, providerNo, now);
        // The row was read in this transaction and is managed; flush here, so a lost race or a
        // second open session fails inside this transaction and nothing of it is committed.
        overrideDao.flush();
        return row;
    }

    private static void finishAtPrompt(DhdrConsentOverride row, DhdrConsentCodes.FinalOutcome outcome, Instant now) {
        row.setFinalOutcome(outcome.name());
        row.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.NOT_NEEDED.name());
        row.setCompletedAt(now);
    }

    private static void stamp(DhdrConsentOverride row, String providerNo, Instant now) {
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(now);
    }
}
