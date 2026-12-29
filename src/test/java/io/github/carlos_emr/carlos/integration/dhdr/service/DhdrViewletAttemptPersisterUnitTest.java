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

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrViewletAttemptCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrViewletAttemptDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrViewletAttempt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The rows written for each attempt to load the PCOI viewlet: what one reported attempt holds,
 * and how the latest attempt records the viewlet's ending and the codes it returned. The DAO is a
 * mock and every row is a real entity holding synthetic values only.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR viewlet attempt writes")
class DhdrViewletAttemptPersisterUnitTest {

    private static final Instant EARLIER = Instant.parse("2026-12-08T14:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");
    private static final String PROVIDER = "999998";
    private static final String EARLIER_WRITER = "999997";
    private static final int DEMOGRAPHIC = 123;
    private static final long OVERRIDE_ID = 7L;
    private static final String ENDPOINT = "https://viewlet.fake.example/pcoi/launch";
    private static final String BLOCKED_ORIGIN = "https://blocked.fake.example";

    private final DhdrViewletAttemptDao dao = mock(DhdrViewletAttemptDao.class);
    private final DhdrViewletAttemptPersister persister = new DhdrViewletAttemptPersister(dao);

    @Nested
    @DisplayName("record")
    class RecordAttempt {

        private DhdrViewletAttempt persisted() {
            ArgumentCaptor<DhdrViewletAttempt> row = ArgumentCaptor.forClass(DhdrViewletAttempt.class);
            verify(dao).persist(row.capture());
            return row.getValue();
        }

        private DhdrViewletAttemptCommand command(int attemptNo, DhdrConsentCodes.AttemptStatus status,
                String blockedOrigin) {
            return new DhdrViewletAttemptCommand(DEMOGRAPHIC, OVERRIDE_ID, attemptNo, status, ENDPOINT, blockedOrigin);
        }

        @Test
        @DisplayName("should record a loaded attempt as still running, with the address and the user")
        void shouldRecordLoadedAttempt_withoutCompletion() {
            persister.record(command(1, DhdrConsentCodes.AttemptStatus.LOADED, null), PROVIDER, NOW);

            DhdrViewletAttempt row = persisted();
            assertThat(row.getOverrideId()).isEqualTo(OVERRIDE_ID);
            assertThat(row.getAttemptNo()).isEqualTo(1);
            assertThat(row.getStartedAt()).isEqualTo(NOW);
            assertThat(row.getViewletEndpoint()).isEqualTo(ENDPOINT);
            assertThat(row.getProviderNo()).isEqualTo(PROVIDER);
            assertThat(row.getStatus()).isEqualTo("LOADED");
            assertThat(row.getBlockedOrigin()).isNull();
            assertThat(row.getCompletedAt()).isNull();
            assertThat(row.getReturnCodes()).isNull();
            assertThat(row.getLastUpdateUser()).isEqualTo(PROVIDER);
            assertThat(row.getLastUpdateDate()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("should record a failed load as over as soon as it is reported")
        void shouldRecordFailedAttempt_asCompleted() {
            persister.record(command(2, DhdrConsentCodes.AttemptStatus.FAILED, null), PROVIDER, NOW);

            DhdrViewletAttempt row = persisted();
            assertThat(row.getAttemptNo()).isEqualTo(2);
            assertThat(row.getStatus()).isEqualTo("FAILED");
            assertThat(row.getStartedAt()).isEqualTo(NOW);
            assertThat(row.getCompletedAt()).isEqualTo(NOW);
            assertThat(row.getBlockedOrigin()).isNull();
        }

        @Test
        @DisplayName("should record a blocked load as over, with the origin the frame policy refused")
        void shouldRecordBlockedAttempt_withBlockedOrigin() {
            persister.record(command(3, DhdrConsentCodes.AttemptStatus.BLOCKED, BLOCKED_ORIGIN), PROVIDER, NOW);

            DhdrViewletAttempt row = persisted();
            assertThat(row.getAttemptNo()).isEqualTo(3);
            assertThat(row.getStatus()).isEqualTo("BLOCKED");
            assertThat(row.getBlockedOrigin()).isEqualTo(BLOCKED_ORIGIN);
            assertThat(row.getCompletedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("should persist the attempt and then flush it, so a repeated attempt fails inside this write")
        void shouldFlushAfterPersist_forNewAttempt() {
            persister.record(command(1, DhdrConsentCodes.AttemptStatus.LOADED, null), PROVIDER, NOW);

            DhdrViewletAttempt row = persisted();
            InOrder order = inOrder(dao);
            order.verify(dao).persist(row);
            order.verify(dao).flush();
        }

        @Test
        @DisplayName("should refuse an attempt without its user before writing anything")
        void shouldRejectMissingProvider_beforeWriting() {
            DhdrViewletAttemptCommand command = command(1, DhdrConsentCodes.AttemptStatus.LOADED, null);

            assertThatThrownBy(() -> persister.record(command, null, NOW)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> persister.record(null, PROVIDER, NOW)).isInstanceOf(NullPointerException.class);

            verifyNoInteractions(dao);
        }
    }

    @Nested
    @DisplayName("blockAfterLoad")
    class BlockAfterLoad {

        private DhdrViewletAttempt attempt(int attemptNo, DhdrConsentCodes.AttemptStatus status) {
            DhdrViewletAttempt row = new DhdrViewletAttempt();
            row.setOverrideId(OVERRIDE_ID);
            row.setAttemptNo(attemptNo);
            row.setStartedAt(EARLIER);
            row.setStatus(status.name());
            row.setLastUpdateUser(EARLIER_WRITER);
            row.setLastUpdateDate(EARLIER);
            return row;
        }

        private DhdrViewletAttemptCommand blocked(int attemptNo) {
            return new DhdrViewletAttemptCommand(DEMOGRAPHIC, OVERRIDE_ID, attemptNo,
                    DhdrConsentCodes.AttemptStatus.BLOCKED, ENDPOINT, "https://outside.fake.example");
        }

        @Test
        @DisplayName("should record the block and its origin on the attempt that loaded")
        void shouldMarkLoadedAttempt_asBlocked() {
            DhdrViewletAttempt first = attempt(1, DhdrConsentCodes.AttemptStatus.FAILED);
            DhdrViewletAttempt loaded = attempt(2, DhdrConsentCodes.AttemptStatus.LOADED);
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(first, loaded));

            assertThat(persister.blockAfterLoad(blocked(2), PROVIDER, NOW)).isTrue();

            assertThat(loaded.getStatus()).isEqualTo("BLOCKED");
            assertThat(loaded.getBlockedOrigin()).isEqualTo("https://outside.fake.example");
            assertThat(loaded.getCompletedAt()).isEqualTo(NOW);
            assertThat(loaded.getLastUpdateUser()).isEqualTo(PROVIDER);
            assertThat(first.getStatus()).isEqualTo("FAILED");
            assertThat(first.getBlockedOrigin()).isNull();
            verify(dao).flush();
        }

        @Test
        @DisplayName("should keep the block on an attempt whose ending was recorded first, with the codes it returned")
        void shouldMarkCompletedAttempt_asBlocked() {
            DhdrViewletAttempt completed = attempt(1, DhdrConsentCodes.AttemptStatus.COMPLETED);
            completed.setReturnCodes("FAKE-CODE");
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(completed));

            assertThat(persister.blockAfterLoad(blocked(1), PROVIDER, NOW)).isTrue();

            assertThat(completed.getStatus()).isEqualTo("BLOCKED");
            assertThat(completed.getBlockedOrigin()).isEqualTo("https://outside.fake.example");
            assertThat(completed.getReturnCodes()).isEqualTo("FAKE-CODE");
            verify(dao, never()).findByOverrideId(anyLong());
            verify(dao).flush();
        }

        @Test
        @DisplayName("should change nothing when the attempt with that number did not load")
        void shouldLeaveAttempt_whenItDidNotLoad() {
            DhdrViewletAttempt failed = attempt(1, DhdrConsentCodes.AttemptStatus.FAILED);
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(failed));

            assertThat(persister.blockAfterLoad(blocked(1), PROVIDER, NOW)).isFalse();

            assertThat(failed.getStatus()).isEqualTo("FAILED");
            assertThat(failed.getLastUpdateDate()).isEqualTo(EARLIER);
            verify(dao, never()).flush();
        }
    }

    @Nested
    @DisplayName("complete")
    class CompleteAttempt {

        private DhdrViewletAttempt attempt(int attemptNo, DhdrConsentCodes.AttemptStatus status, Instant completedAt) {
            DhdrViewletAttempt row = new DhdrViewletAttempt();
            row.setId(100L + attemptNo);
            row.setOverrideId(OVERRIDE_ID);
            row.setAttemptNo(attemptNo);
            row.setStartedAt(EARLIER);
            row.setViewletEndpoint(ENDPOINT);
            row.setProviderNo(PROVIDER);
            row.setStatus(status.name());
            row.setCompletedAt(completedAt);
            row.setLastUpdateUser(EARLIER_WRITER);
            row.setLastUpdateDate(EARLIER);
            return row;
        }

        private PcoiViewletMessage codes(String success, String error, String utility) {
            return new PcoiViewletMessage(List.of(success), List.of(error), List.of(utility), 0);
        }

        @Test
        @DisplayName("should answer false and write nothing when no attempt was recorded")
        void shouldReturnFalse_whenNoAttemptRecorded() {
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of());

            boolean completed = persister.complete(OVERRIDE_ID, codes("OK1", "ERR1", "UT1"), PROVIDER, NOW);

            assertThat(completed).isFalse();
            verify(dao, never()).flush();
        }

        @Test
        @DisplayName("should complete the attempt with the highest number and record its codes there only")
        void shouldCompleteLatestLoadedAttempt_byAttemptNumber() {
            DhdrViewletAttempt first = attempt(1, DhdrConsentCodes.AttemptStatus.FAILED, EARLIER);
            DhdrViewletAttempt second = attempt(2, DhdrConsentCodes.AttemptStatus.FAILED, EARLIER);
            DhdrViewletAttempt latest = attempt(3, DhdrConsentCodes.AttemptStatus.LOADED, null);
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(first, latest, second));

            boolean completed = persister.complete(OVERRIDE_ID, codes("OK1", "ERR1", "UT1"), PROVIDER, NOW);

            assertThat(completed).isTrue();
            assertThat(latest.getStatus()).isEqualTo("COMPLETED");
            assertThat(latest.getCompletedAt()).isEqualTo(NOW);
            assertThat(latest.getReturnCodes()).isEqualTo("S:OK1;E:ERR1;U:UT1");
            assertThat(latest.getLastUpdateUser()).isEqualTo(PROVIDER);
            assertThat(latest.getLastUpdateDate()).isEqualTo(NOW);
            for (DhdrViewletAttempt earlier : List.of(first, second)) {
                assertThat(earlier.getStatus()).isEqualTo("FAILED");
                assertThat(earlier.getReturnCodes()).isNull();
                assertThat(earlier.getLastUpdateDate()).isEqualTo(EARLIER);
            }
            verify(dao).flush();
        }

        @Test
        @DisplayName("should keep a failed latest attempt's status and end time and still record the codes")
        void shouldKeepFailedStatus_whenLatestNotLoaded() {
            DhdrViewletAttempt latest = attempt(2, DhdrConsentCodes.AttemptStatus.FAILED, EARLIER);
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(
                    attempt(1, DhdrConsentCodes.AttemptStatus.FAILED, EARLIER), latest));

            boolean completed = persister.complete(OVERRIDE_ID, codes("OK1", "ERR1", "UT1"), PROVIDER, NOW);

            assertThat(completed).isTrue();
            assertThat(latest.getStatus()).isEqualTo("FAILED");
            assertThat(latest.getCompletedAt()).isEqualTo(EARLIER);
            assertThat(latest.getReturnCodes()).isEqualTo("S:OK1;E:ERR1;U:UT1");
            assertThat(latest.getLastUpdateUser()).isEqualTo(PROVIDER);
            assertThat(latest.getLastUpdateDate()).isEqualTo(NOW);
            verify(dao).flush();
        }

        @Test
        @DisplayName("should keep a blocked latest attempt's status")
        void shouldKeepBlockedStatus_whenLatestBlocked() {
            DhdrViewletAttempt latest = attempt(1, DhdrConsentCodes.AttemptStatus.BLOCKED, EARLIER);
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(latest));

            assertThat(persister.complete(OVERRIDE_ID, PcoiViewletMessage.NONE, PROVIDER, NOW)).isTrue();

            assertThat(latest.getStatus()).isEqualTo("BLOCKED");
            assertThat(latest.getCompletedAt()).isEqualTo(EARLIER);
        }

        @Test
        @DisplayName("should leave the codes already recorded when the message carries none")
        void shouldKeepRecordedCodes_whenMessageEmpty() {
            DhdrViewletAttempt latest = attempt(1, DhdrConsentCodes.AttemptStatus.LOADED, null);
            latest.setReturnCodes("S:EARLIER");
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(latest));

            boolean completed = persister.complete(OVERRIDE_ID, PcoiViewletMessage.NONE, PROVIDER, NOW);

            assertThat(completed).isTrue();
            assertThat(latest.getReturnCodes()).isEqualTo("S:EARLIER");
            assertThat(latest.getStatus()).isEqualTo("COMPLETED");
            assertThat(latest.getCompletedAt()).isEqualTo(NOW);
            verify(dao).flush();
        }

        @Test
        @DisplayName("should cut return codes longer than their column to 1024 characters")
        void shouldCutReturnCodes_toColumnLength() {
            DhdrViewletAttempt latest = attempt(1, DhdrConsentCodes.AttemptStatus.LOADED, null);
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(latest));
            PcoiViewletMessage message = new PcoiViewletMessage(List.of("A".repeat(1100)), List.of(), List.of(), 0);

            persister.complete(OVERRIDE_ID, message, PROVIDER, NOW);

            assertThat(DhdrViewletAttemptPersister.MAX_RETURN_CODES).isEqualTo(1024);
            assertThat(latest.getReturnCodes()).hasSize(1024)
                    .isEqualTo(message.recorded().substring(0, 1024))
                    .startsWith("S:AAA");
        }

        @Test
        @DisplayName("should keep return codes whole when they fill the column exactly")
        void shouldKeepReturnCodesWhole_atColumnLength() {
            DhdrViewletAttempt latest = attempt(1, DhdrConsentCodes.AttemptStatus.LOADED, null);
            when(dao.findByOverrideIdForUpdate(OVERRIDE_ID)).thenReturn(List.of(latest));
            PcoiViewletMessage message = new PcoiViewletMessage(List.of("B".repeat(1022)), List.of(), List.of(), 0);

            persister.complete(OVERRIDE_ID, message, PROVIDER, NOW);

            assertThat(message.recorded()).hasSize(1024);
            assertThat(latest.getReturnCodes()).isEqualTo(message.recorded());
        }

        @Test
        @DisplayName("should refuse a missing message before reading the attempts")
        void shouldRejectMissingMessage_beforeReading() {
            assertThatThrownBy(() -> persister.complete(OVERRIDE_ID, null, PROVIDER, NOW))
                    .isInstanceOf(NullPointerException.class);

            verifyNoInteractions(dao);
        }
    }
}
