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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The version-checked writes on a DHDR consent decision row: what a decision is written with,
 * which change each conditional write refuses (a version that moved on, a finished row, an unmet
 * precondition) and the fields each sets when it succeeds. The DAO is a mock and every row is a
 * real entity holding synthetic values only.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR consent decision writes")
class DhdrConsentOverridePersisterUnitTest {

    private static final Instant EARLIER = Instant.parse("2026-12-08T14:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final String PROVIDER = "999998";
    private static final String EARLIER_WRITER = "999997";
    private static final int DEMOGRAPHIC = 123;
    private static final long OVERRIDE_ID = 7L;
    private static final long VERSION = 3L;
    private static final long MOVED_ON = VERSION + 1;
    private static final long SEARCH_ID = 41L;
    private static final long GRANT_ID = 501L;
    private static final String HUB_TOPIC = "fake-hub-topic-1";

    private final DhdrConsentOverrideDao dao = mock(DhdrConsentOverrideDao.class);
    private final DhdrConsentOverridePersister persister = new DhdrConsentOverridePersister(dao);

    private static DhdrTransactionLog blockedSearch() {
        DhdrTransactionLog search = new DhdrTransactionLog();
        search.setId(SEARCH_ID);
        search.setSearchMode("DATE_RANGE");
        search.setSearchFrom(LocalDate.of(2026, 1, 1));
        search.setSearchTo(LocalDate.of(2026, 6, 30));
        return search;
    }

    /** A Continue row as the DAO reads it back at {@link #VERSION}, in the given state and not finished. */
    private DhdrConsentOverride stored(DhdrConsentCodes.State state) {
        DhdrConsentOverride row = new DhdrConsentOverride();
        row.setId(OVERRIDE_ID);
        row.setVersion(VERSION);
        row.setCreatedAt(EARLIER);
        row.setProviderNo(PROVIDER);
        row.setDemographicNo(DEMOGRAPHIC);
        row.setDecision(DhdrConsentCodes.Decision.CONTINUE.name());
        row.setSearchTransactionId(SEARCH_ID);
        row.setSearchMode("DAYS_BACK");
        row.setState(state.name());
        row.setLastUpdateUser(EARLIER_WRITER);
        row.setLastUpdateDate(EARLIER);
        when(dao.find(OVERRIDE_ID)).thenReturn(row);
        return row;
    }

    /** A row whose session already ended, as the DAO reads it back at {@link #VERSION}. */
    private DhdrConsentOverride storedFinished() {
        DhdrConsentOverride row = stored(DhdrConsentCodes.State.CLOSED);
        row.setFinalOutcome(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED.name());
        row.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.ACKNOWLEDGED.name());
        row.setCompletedAt(EARLIER);
        return row;
    }

    private void assertStampedAndFlushed(DhdrConsentOverride row) {
        assertThat(row.getLastUpdateUser()).isEqualTo(PROVIDER);
        assertThat(row.getLastUpdateDate()).isEqualTo(NOW);
        verify(dao).flush();
    }

    private void assertNotWritten(DhdrConsentOverride row) {
        assertThat(row.getLastUpdateUser()).isEqualTo(EARLIER_WRITER);
        assertThat(row.getLastUpdateDate()).isEqualTo(EARLIER);
        verify(dao, never()).flush();
        verify(dao, never()).persist(any());
    }

    @Nested
    @DisplayName("recordDecision")
    class RecordDecision {

        private DhdrConsentOverride persisted() {
            ArgumentCaptor<DhdrConsentOverride> row = ArgumentCaptor.forClass(DhdrConsentOverride.class);
            verify(dao).persist(row.capture());
            return row.getValue();
        }

        @Test
        @DisplayName("should write a Continue as recorded and unfinished, with the blocked search's period copied")
        void shouldWriteContinue_withNothingFinished() {
            DhdrConsentDecisionCommand command = new DhdrConsentDecisionCommand(DEMOGRAPHIC, SEARCH_ID,
                    DhdrConsentCodes.Decision.CONTINUE, "  FAKE reason to continue  ");

            DhdrConsentOverride written = persister.recordDecision(command, PROVIDER, blockedSearch(), NOW);

            DhdrConsentOverride row = persisted();
            assertThat(written).isSameAs(row);
            assertThat(row.getCreatedAt()).isEqualTo(NOW);
            assertThat(row.getProviderNo()).isEqualTo(PROVIDER);
            assertThat(row.getDemographicNo()).isEqualTo(DEMOGRAPHIC);
            assertThat(row.getDecision()).isEqualTo("CONTINUE");
            assertThat(row.getReason()).isEqualTo("FAKE reason to continue");
            assertThat(row.getSearchTransactionId()).isEqualTo(SEARCH_ID);
            assertThat(row.getSearchMode()).isEqualTo("DATE_RANGE");
            assertThat(row.getSearchFrom()).isEqualTo(LocalDate.of(2026, 1, 1));
            assertThat(row.getSearchTo()).isEqualTo(LocalDate.of(2026, 6, 30));
            assertThat(row.getState()).isEqualTo("RECORDED");
            assertThat(row.getFinalOutcome()).isNull();
            assertThat(row.getPatientCloseStatus()).isNull();
            assertThat(row.getCompletedAt()).isNull();
            assertThat(row.getGrantId()).isNull();
            assertThat(row.getOpenProviderNo()).isNull();
            assertThat(row.getPatientOpenedAt()).isNull();
            assertThat(row.getLastUpdateUser()).isEqualTo(PROVIDER);
            assertThat(row.getLastUpdateDate()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("should write a Refuse already finished as refused, with no close needed")
        void shouldWriteRefuseFinished_atPrompt() {
            DhdrConsentDecisionCommand command = new DhdrConsentDecisionCommand(DEMOGRAPHIC, SEARCH_ID,
                    DhdrConsentCodes.Decision.REFUSE, "FAKE reason to refuse");

            persister.recordDecision(command, PROVIDER, blockedSearch(), NOW);

            DhdrConsentOverride row = persisted();
            assertThat(row.getDecision()).isEqualTo("REFUSE");
            assertThat(row.getReason()).isEqualTo("FAKE reason to refuse");
            assertThat(row.getState()).isEqualTo("RECORDED");
            assertThat(row.getFinalOutcome()).isEqualTo("REFUSED");
            assertThat(row.getPatientCloseStatus()).isEqualTo("NOT_NEEDED");
            assertThat(row.getCompletedAt()).isEqualTo(NOW);
            assertThat(row.getSearchMode()).isEqualTo("DATE_RANGE");
            assertThat(row.getOpenProviderNo()).isNull();
        }

        @Test
        @DisplayName("should write a Cancel already finished as cancelled, without the reason it carried")
        void shouldWriteCancelFinished_withoutReason() {
            DhdrConsentDecisionCommand command = new DhdrConsentDecisionCommand(DEMOGRAPHIC, SEARCH_ID,
                    DhdrConsentCodes.Decision.CANCEL, "FAKE reason the command drops");

            persister.recordDecision(command, PROVIDER, blockedSearch(), NOW);

            DhdrConsentOverride row = persisted();
            assertThat(row.getDecision()).isEqualTo("CANCEL");
            assertThat(row.getReason()).isNull();
            assertThat(row.getState()).isEqualTo("RECORDED");
            assertThat(row.getFinalOutcome()).isEqualTo("CANCELLED");
            assertThat(row.getPatientCloseStatus()).isEqualTo("NOT_NEEDED");
            assertThat(row.getCompletedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("should persist the row and then flush it, so a second decision fails inside this write")
        void shouldFlushAfterPersist_forNewDecision() {
            DhdrConsentDecisionCommand command = new DhdrConsentDecisionCommand(DEMOGRAPHIC, SEARCH_ID,
                    DhdrConsentCodes.Decision.CONTINUE, null);

            DhdrConsentOverride written = persister.recordDecision(command, PROVIDER, blockedSearch(), NOW);

            InOrder order = inOrder(dao);
            order.verify(dao).persist(written);
            order.verify(dao).flush();
        }

        @Test
        @DisplayName("should copy an open-ended period from the blocked search as it is")
        void shouldCopySearchPeriod_whenOpenEnded() {
            DhdrTransactionLog search = blockedSearch();
            search.setSearchMode("ALL_EVENTS");
            search.setSearchFrom(null);
            search.setSearchTo(null);
            DhdrConsentDecisionCommand command = new DhdrConsentDecisionCommand(DEMOGRAPHIC, SEARCH_ID,
                    DhdrConsentCodes.Decision.CONTINUE, null);

            persister.recordDecision(command, PROVIDER, search, NOW);

            DhdrConsentOverride row = persisted();
            assertThat(row.getSearchMode()).isEqualTo("ALL_EVENTS");
            assertThat(row.getSearchFrom()).isNull();
            assertThat(row.getSearchTo()).isNull();
        }

        @Test
        @DisplayName("should refuse a decision without its blocked search before writing anything")
        void shouldRejectMissingSearch_beforeWriting() {
            DhdrConsentDecisionCommand command = new DhdrConsentDecisionCommand(DEMOGRAPHIC, SEARCH_ID,
                    DhdrConsentCodes.Decision.CONTINUE, null);

            assertThatThrownBy(() -> persister.recordDecision(command, PROVIDER, null, NOW))
                    .isInstanceOf(NullPointerException.class);

            verifyNoInteractions(dao);
        }
    }

    @Nested
    @DisplayName("the version check every conditional write shares")
    class VersionCheck {

        @Test
        @DisplayName("should answer empty when the decision no longer exists")
        void shouldReturnEmpty_whenRowMissing() {
            when(dao.find(OVERRIDE_ID)).thenReturn(null);

            assertThat(persister.beginContext(OVERRIDE_ID, VERSION, GRANT_ID, PROVIDER, NOW)).isEmpty();
            assertThat(persister.claimClose(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            verify(dao, never()).flush();
        }

        @Test
        @DisplayName("should answer empty when the row carries no version to compare")
        void shouldReturnEmpty_whenVersionUnset() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.RECORDED);
            row.setVersion(null);

            assertThat(persister.beginContext(OVERRIDE_ID, VERSION, GRANT_ID, PROVIDER, NOW)).isEmpty();
            assertThat(persister.claimClose(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            assertThat(row.getGrantId()).isNull();
            assertNotWritten(row);
        }
    }

    @Nested
    @DisplayName("beginContext")
    class BeginContext {

        @Test
        @DisplayName("should bind the grant and move to context pending when no grant is bound yet")
        void shouldBindGrant_whenNotYetBound() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.RECORDED);

            Optional<DhdrConsentOverride> result = persister.beginContext(OVERRIDE_ID, VERSION, GRANT_ID, PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getGrantId()).isEqualTo(GRANT_ID);
            assertThat(row.getState()).isEqualTo("CONTEXT_PENDING");
            assertThat(row.getFinalOutcome()).isNull();
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should answer empty and keep the first grant when one is already bound")
        void shouldReturnEmpty_whenGrantAlreadyBound() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);
            row.setGrantId(400L);

            assertThat(persister.beginContext(OVERRIDE_ID, VERSION, GRANT_ID, PROVIDER, NOW)).isEmpty();

            assertThat(row.getGrantId()).isEqualTo(400L);
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when the decision is already finished")
        void shouldReturnEmpty_whenRowFinished() {
            DhdrConsentOverride row = storedFinished();

            assertThat(persister.beginContext(OVERRIDE_ID, VERSION, GRANT_ID, PROVIDER, NOW)).isEmpty();

            assertThat(row.getGrantId()).isNull();
            assertThat(row.getState()).isEqualTo("CLOSED");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when another request moved the version on")
        void shouldReturnEmpty_whenVersionMoved() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.RECORDED);

            assertThat(persister.beginContext(OVERRIDE_ID, MOVED_ON, GRANT_ID, PROVIDER, NOW)).isEmpty();

            assertThat(row.getGrantId()).isNull();
            assertThat(row.getState()).isEqualTo("RECORDED");
            assertNotWritten(row);
        }
    }

    @Nested
    @DisplayName("openPatient")
    class OpenPatient {

        @Test
        @DisplayName("should hold the user's open place, note when the patient was opened and the hub topic")
        void shouldOpenPatient_withOpenPlaceHeld() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);
            row.setGrantId(GRANT_ID);

            Optional<DhdrConsentOverride> result = persister.openPatient(OVERRIDE_ID, VERSION, HUB_TOPIC, PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getOpenProviderNo()).isEqualTo(PROVIDER);
            assertThat(row.getPatientOpenedAt()).isEqualTo(NOW);
            assertThat(row.getHubTopic()).isEqualTo(HUB_TOPIC);
            assertThat(row.getState()).isEqualTo("CONTEXT_PENDING");
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should keep the time the patient was first opened when it is opened again")
        void shouldKeepFirstOpenedTime_whenAlreadyOpened() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);
            row.setGrantId(GRANT_ID);
            row.setPatientOpenedAt(EARLIER);
            row.setHubTopic("fake-hub-topic-0");

            Optional<DhdrConsentOverride> result = persister.openPatient(OVERRIDE_ID, VERSION, HUB_TOPIC, PROVIDER, NOW);

            assertThat(result).isPresent();
            assertThat(row.getPatientOpenedAt()).isEqualTo(EARLIER);
            assertThat(row.getHubTopic()).isEqualTo(HUB_TOPIC);
            assertThat(row.getOpenProviderNo()).isEqualTo(PROVIDER);
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should answer empty when the decision is already finished")
        void shouldReturnEmpty_whenRowFinished() {
            DhdrConsentOverride row = storedFinished();

            assertThat(persister.openPatient(OVERRIDE_ID, VERSION, HUB_TOPIC, PROVIDER, NOW)).isEmpty();

            assertThat(row.getOpenProviderNo()).isNull();
            assertThat(row.getPatientOpenedAt()).isNull();
            assertThat(row.getHubTopic()).isNull();
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when another request moved the version on")
        void shouldReturnEmpty_whenVersionMoved() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);

            assertThat(persister.openPatient(OVERRIDE_ID, MOVED_ON, HUB_TOPIC, PROVIDER, NOW)).isEmpty();

            assertThat(row.getOpenProviderNo()).isNull();
            assertThat(row.getPatientOpenedAt()).isNull();
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty for a step not yet bound to a ONE ID grant")
        void shouldReturnEmpty_whenNotBoundToGrant() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);

            assertThat(persister.openPatient(OVERRIDE_ID, VERSION, HUB_TOPIC, PROVIDER, NOW)).isEmpty();

            assertThat(row.getPatientOpenedAt()).isNull();
            assertThat(row.getHubTopic()).isNull();
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should refuse a missing hub topic before reading the row")
        void shouldRejectMissingHubTopic_beforeReading() {
            assertThatThrownBy(() -> persister.openPatient(OVERRIDE_ID, VERSION, null, PROVIDER, NOW))
                    .isInstanceOf(NullPointerException.class);

            verifyNoInteractions(dao);
        }
    }

    @Nested
    @DisplayName("markViewletReady")
    class MarkViewletReady {

        @Test
        @DisplayName("should mark the viewlet ready once every context event was acknowledged")
        void shouldMarkReady_whenContextPending() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);

            Optional<DhdrConsentOverride> result = persister.markViewletReady(OVERRIDE_ID, VERSION, PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getState()).isEqualTo("VIEWLET_READY");
            assertThat(row.getFinalOutcome()).isNull();
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should answer empty when the decision is already finished")
        void shouldReturnEmpty_whenRowFinished() {
            DhdrConsentOverride row = storedFinished();

            assertThat(persister.markViewletReady(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            assertThat(row.getState()).isEqualTo("CLOSED");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when another request moved the version on")
        void shouldReturnEmpty_whenVersionMoved() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);

            assertThat(persister.markViewletReady(OVERRIDE_ID, MOVED_ON, PROVIDER, NOW)).isEmpty();

            assertThat(row.getState()).isEqualTo("CONTEXT_PENDING");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty for a step whose context events were never sent")
        void shouldReturnEmpty_whenContextNotPending() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.RECORDED);

            assertThat(persister.markViewletReady(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            assertThat(row.getState()).isEqualTo("RECORDED");
            assertNotWritten(row);
        }
    }

    @Nested
    @DisplayName("markViewletOpen")
    class MarkViewletOpen {

        @Test
        @DisplayName("should mark the viewlet open when it was ready")
        void shouldMarkOpen_whenViewletReady() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_READY);

            Optional<DhdrConsentOverride> result = persister.markViewletOpen(OVERRIDE_ID, VERSION, PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getState()).isEqualTo("VIEWLET_OPEN");
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should answer empty while the context events are still pending")
        void shouldReturnEmpty_whenContextPending() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);

            assertThat(persister.markViewletOpen(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            assertThat(row.getState()).isEqualTo("CONTEXT_PENDING");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when the page already reported the frame loaded")
        void shouldReturnEmpty_whenAlreadyOpen() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_OPEN);

            assertThat(persister.markViewletOpen(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            assertThat(row.getState()).isEqualTo("VIEWLET_OPEN");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when the decision is finished, whatever state it names")
        void shouldReturnEmpty_whenRowFinished() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_READY);
            row.setFinalOutcome(DhdrConsentCodes.FinalOutcome.LAPSED.name());

            assertThat(persister.markViewletOpen(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            assertThat(row.getState()).isEqualTo("VIEWLET_READY");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when another request moved the version on")
        void shouldReturnEmpty_whenVersionMoved() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_READY);

            assertThat(persister.markViewletOpen(OVERRIDE_ID, MOVED_ON, PROVIDER, NOW)).isEmpty();

            assertThat(row.getState()).isEqualTo("VIEWLET_READY");
            assertNotWritten(row);
        }
    }

    @Nested
    @DisplayName("close")
    class Close {

        @Test
        @DisplayName("should finish the session with its outcome and close status and free the open place")
        void shouldFinishSession_withOutcomeAndCloseStatus() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_OPEN);
            row.setOpenProviderNo(PROVIDER);
            row.setPatientOpenedAt(EARLIER);

            Optional<DhdrConsentOverride> result = persister.close(OVERRIDE_ID, VERSION,
                    DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED, DhdrConsentCodes.CloseStatus.ACKNOWLEDGED,
                    PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getState()).isEqualTo("CLOSED");
            assertThat(row.getFinalOutcome()).isEqualTo("OVERRIDE_REPORTED");
            assertThat(row.getPatientCloseStatus()).isEqualTo("ACKNOWLEDGED");
            assertThat(row.getOpenProviderNo()).isNull();
            assertThat(row.getCompletedAt()).isEqualTo(NOW);
            assertThat(row.getPatientOpenedAt()).isEqualTo(EARLIER);
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should answer empty and keep the first ending when the session is already finished")
        void shouldReturnEmpty_whenAlreadyFinished() {
            DhdrConsentOverride row = storedFinished();

            assertThat(persister.close(OVERRIDE_ID, VERSION, DhdrConsentCodes.FinalOutcome.WINDOW_LEFT,
                    DhdrConsentCodes.CloseStatus.FAILED, PROVIDER, NOW)).isEmpty();

            assertThat(row.getFinalOutcome()).isEqualTo("OVERRIDE_REPORTED");
            assertThat(row.getPatientCloseStatus()).isEqualTo("ACKNOWLEDGED");
            assertThat(row.getCompletedAt()).isEqualTo(EARLIER);
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty and leave the session open when another request moved the version on")
        void shouldReturnEmpty_whenVersionMoved() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_OPEN);
            row.setOpenProviderNo(PROVIDER);

            assertThat(persister.close(OVERRIDE_ID, MOVED_ON, DhdrConsentCodes.FinalOutcome.WINDOW_LEFT,
                    DhdrConsentCodes.CloseStatus.NOT_SENT, PROVIDER, NOW)).isEmpty();

            assertThat(row.getFinalOutcome()).isNull();
            assertThat(row.getOpenProviderNo()).isEqualTo(PROVIDER);
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should refuse a missing outcome or close status before reading the row")
        void shouldRejectMissingOutcome_beforeReading() {
            assertThatThrownBy(() -> persister.close(OVERRIDE_ID, VERSION, null,
                    DhdrConsentCodes.CloseStatus.NOT_NEEDED, PROVIDER, NOW))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> persister.close(OVERRIDE_ID, VERSION,
                    DhdrConsentCodes.FinalOutcome.LAPSED, null, PROVIDER, NOW))
                    .isInstanceOf(NullPointerException.class);

            verifyNoInteractions(dao);
        }
    }

    @Nested
    @DisplayName("supersede")
    class Supersede {

        @Test
        @DisplayName("should close a taken-over session whose patient was opened with its close not sent")
        void shouldRecordCloseNotSent_whenPatientOpened() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_OPEN);
            row.setOpenProviderNo(PROVIDER);
            row.setPatientOpenedAt(EARLIER);

            Optional<DhdrConsentOverride> result = persister.supersede(OVERRIDE_ID, VERSION, false, PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getState()).isEqualTo("CLOSED");
            assertThat(row.getFinalOutcome()).isEqualTo("SUPERSEDED");
            assertThat(row.getPatientCloseStatus()).isEqualTo("NOT_SENT");
            assertThat(row.getOpenProviderNo()).isNull();
            assertThat(row.getCompletedAt()).isEqualTo(NOW);
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should record the close as sent and not yet answered when the caller is about to send it")
        void shouldRecordCloseFailed_whenCloseBeingSent() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_OPEN);
            row.setOpenProviderNo(PROVIDER);
            row.setPatientOpenedAt(EARLIER);

            Optional<DhdrConsentOverride> result = persister.supersede(OVERRIDE_ID, VERSION, true, PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getFinalOutcome()).isEqualTo("SUPERSEDED");
            assertThat(row.getPatientCloseStatus()).isEqualTo("FAILED");
            assertThat(row.getOpenProviderNo()).isNull();
            assertStampedAndFlushed(row);
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("should close a taken-over session that never opened its patient with no close needed")
        void shouldRecordCloseNotNeeded_whenPatientNeverOpened(boolean closeBeingSent) {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.CONTEXT_PENDING);

            Optional<DhdrConsentOverride> result = persister.supersede(OVERRIDE_ID, VERSION, closeBeingSent, PROVIDER,
                    NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getFinalOutcome()).isEqualTo("SUPERSEDED");
            assertThat(row.getPatientCloseStatus()).isEqualTo("NOT_NEEDED");
            assertThat(row.getCompletedAt()).isEqualTo(NOW);
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should answer empty when the session is already finished")
        void shouldReturnEmpty_whenAlreadyFinished() {
            DhdrConsentOverride row = storedFinished();

            assertThat(persister.supersede(OVERRIDE_ID, VERSION, false, PROVIDER, NOW)).isEmpty();

            assertThat(row.getFinalOutcome()).isEqualTo("OVERRIDE_REPORTED");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when another request took the session over first")
        void shouldReturnEmpty_whenVersionMoved() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_OPEN);
            row.setOpenProviderNo(PROVIDER);

            assertThat(persister.supersede(OVERRIDE_ID, MOVED_ON, true, PROVIDER, NOW)).isEmpty();

            assertThat(row.getFinalOutcome()).isNull();
            assertThat(row.getOpenProviderNo()).isEqualTo(PROVIDER);
            assertNotWritten(row);
        }
    }

    @Nested
    @DisplayName("claimClose")
    class ClaimClose {

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.CloseStatus.class, names = {"NOT_SENT", "FAILED"})
        @DisplayName("should claim a finished session's owed close by recording it as on its way")
        void shouldRecordCloseOnItsWay_whenClaimed(DhdrConsentCodes.CloseStatus owed) {
            DhdrConsentOverride row = storedFinished();
            row.setPatientCloseStatus(owed.name());

            Optional<DhdrConsentOverride> result = persister.claimClose(OVERRIDE_ID, VERSION, PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getState()).isEqualTo("CLOSED");
            assertThat(row.getFinalOutcome()).isEqualTo("OVERRIDE_REPORTED");
            assertThat(row.getPatientCloseStatus()).isEqualTo("FAILED");
            assertThat(row.getCompletedAt()).isEqualTo(EARLIER);
            assertStampedAndFlushed(row);
        }

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.CloseStatus.class, names = {"ACKNOWLEDGED", "NOT_NEEDED"})
        @DisplayName("should answer empty for a session that owes no close")
        void shouldReturnEmpty_whenNoCloseIsOwed(DhdrConsentCodes.CloseStatus settled) {
            DhdrConsentOverride row = storedFinished();
            row.setPatientCloseStatus(settled.name());

            assertThat(persister.claimClose(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            assertThat(row.getPatientCloseStatus()).isEqualTo(settled.name());
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty when another request claimed the close first")
        void shouldReturnEmpty_whenVersionMoved() {
            DhdrConsentOverride row = storedFinished();
            row.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.NOT_SENT.name());

            assertThat(persister.claimClose(OVERRIDE_ID, MOVED_ON, PROVIDER, NOW)).isEmpty();

            assertThat(row.getPatientCloseStatus()).isEqualTo("NOT_SENT");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should answer empty for a session that has not finished")
        void shouldReturnEmpty_whenNotFinished() {
            DhdrConsentOverride row = stored(DhdrConsentCodes.State.VIEWLET_OPEN);
            // A close status that would be owed, so only the session not being finished refuses it.
            row.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.NOT_SENT.name());

            assertThat(persister.claimClose(OVERRIDE_ID, VERSION, PROVIDER, NOW)).isEmpty();

            assertNotWritten(row);
        }
    }

    @Nested
    @DisplayName("releaseClose")
    class ReleaseClose {

        @ParameterizedTest
        @EnumSource(value = DhdrConsentCodes.CloseStatus.class, names = {"NOT_SENT", "FAILED"})
        @DisplayName("should record the close as it was before a claim that sent nothing")
        void shouldRestoreCloseStatus_whenClaimSentNothing(DhdrConsentCodes.CloseStatus before) {
            DhdrConsentOverride row = storedFinished();
            row.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.FAILED.name());

            Optional<DhdrConsentOverride> result = persister.releaseClose(OVERRIDE_ID, VERSION, before, PROVIDER, NOW);

            assertThat(result).containsSame(row);
            assertThat(row.getPatientCloseStatus()).isEqualTo(before.name());
            assertThat(row.getFinalOutcome()).isEqualTo("OVERRIDE_REPORTED");
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should leave a row another request changed since the claim")
        void shouldReturnEmpty_whenVersionMoved() {
            DhdrConsentOverride row = storedFinished();
            row.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.FAILED.name());

            assertThat(persister.releaseClose(OVERRIDE_ID, MOVED_ON, DhdrConsentCodes.CloseStatus.NOT_SENT, PROVIDER,
                    NOW)).isEmpty();

            assertThat(row.getPatientCloseStatus()).isEqualTo("FAILED");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should leave a close whose result was recorded since the claim")
        void shouldReturnEmpty_whenCloseResultRecorded() {
            DhdrConsentOverride row = storedFinished();

            assertThat(persister.releaseClose(OVERRIDE_ID, VERSION, DhdrConsentCodes.CloseStatus.NOT_SENT, PROVIDER,
                    NOW)).isEmpty();

            assertThat(row.getPatientCloseStatus()).isEqualTo("ACKNOWLEDGED");
            assertNotWritten(row);
        }

        @Test
        @DisplayName("should reject a missing earlier status before reading")
        void shouldRejectMissingStatus_beforeReading() {
            assertThatThrownBy(() -> persister.releaseClose(OVERRIDE_ID, VERSION, null, PROVIDER, NOW))
                    .isInstanceOf(NullPointerException.class);

            verifyNoInteractions(dao);
        }
    }

    @Nested
    @DisplayName("recordCloseStatus")
    class RecordCloseStatus {

        @Test
        @DisplayName("should record what became of the close on a finished row without a version check")
        void shouldRecordCloseStatus_onFinishedRow() {
            DhdrConsentOverride row = storedFinished();
            row.setPatientCloseStatus(DhdrConsentCodes.CloseStatus.NOT_SENT.name());
            row.setVersion(VERSION + 5);

            persister.recordCloseStatus(OVERRIDE_ID, DhdrConsentCodes.CloseStatus.ACKNOWLEDGED, PROVIDER, NOW);

            assertThat(row.getPatientCloseStatus()).isEqualTo("ACKNOWLEDGED");
            assertThat(row.getFinalOutcome()).isEqualTo("OVERRIDE_REPORTED");
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should do nothing when the decision no longer exists")
        void shouldDoNothing_whenRowMissing() {
            when(dao.find(OVERRIDE_ID)).thenReturn(null);

            persister.recordCloseStatus(OVERRIDE_ID, DhdrConsentCodes.CloseStatus.FAILED, PROVIDER, NOW);

            verify(dao, never()).flush();
        }

        @Test
        @DisplayName("should refuse a missing close status before reading the row")
        void shouldRejectMissingCloseStatus_beforeReading() {
            assertThatThrownBy(() -> persister.recordCloseStatus(OVERRIDE_ID, null, PROVIDER, NOW))
                    .isInstanceOf(NullPointerException.class);

            verifyNoInteractions(dao);
        }
    }

    @Nested
    @DisplayName("recordResubmit")
    class RecordResubmit {

        @Test
        @DisplayName("should record the search that followed the viewlet on a finished row without a version check")
        void shouldRecordResubmit_onFinishedRow() {
            DhdrConsentOverride row = storedFinished();
            row.setVersion(VERSION + 5);

            persister.recordResubmit(OVERRIDE_ID, 88L, "RESULTS", PROVIDER, NOW);

            assertThat(row.getResubmitTransactionId()).isEqualTo(88L);
            assertThat(row.getResubmitOutcome()).isEqualTo("RESULTS");
            assertThat(row.getFinalOutcome()).isEqualTo("OVERRIDE_REPORTED");
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should record an outcome without a log row when the search wrote none")
        void shouldRecordOutcome_withoutTransactionRow() {
            DhdrConsentOverride row = storedFinished();

            persister.recordResubmit(OVERRIDE_ID, null, "OUT_OF_TIME", PROVIDER, NOW);

            assertThat(row.getResubmitTransactionId()).isNull();
            assertThat(row.getResubmitOutcome()).isEqualTo("OUT_OF_TIME");
            assertStampedAndFlushed(row);
        }

        @Test
        @DisplayName("should do nothing when the decision no longer exists")
        void shouldDoNothing_whenRowMissing() {
            when(dao.find(OVERRIDE_ID)).thenReturn(null);

            persister.recordResubmit(OVERRIDE_ID, 88L, "RESULTS", PROVIDER, NOW);

            verify(dao, never()).flush();
        }
    }

    @Nested
    @DisplayName("neededClose")
    class NeededClose {

        @Test
        @DisplayName("should need a close that is not yet sent when the patient was opened")
        void shouldReturnNotSent_whenPatientOpened() {
            DhdrConsentOverride row = new DhdrConsentOverride();
            row.setPatientOpenedAt(EARLIER);

            assertThat(DhdrConsentOverridePersister.neededClose(row)).isEqualTo(DhdrConsentCodes.CloseStatus.NOT_SENT);
        }

        @Test
        @DisplayName("should need no close when the patient was never opened")
        void shouldReturnNotNeeded_whenPatientNeverOpened() {
            DhdrConsentOverride row = new DhdrConsentOverride();
            row.setOpenProviderNo(PROVIDER);

            assertThat(DhdrConsentOverridePersister.neededClose(row))
                    .isEqualTo(DhdrConsentCodes.CloseStatus.NOT_NEEDED);
        }
    }
}
