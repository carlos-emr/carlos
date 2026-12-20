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

import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConsentOverrideDao;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrViewletAttemptDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrViewletAttempt;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The reads behind the DHDR consent step: a decision or a blocked search is returned only to the
 * user who made it and only for the patient the request was authorised for, and the other
 * finders answer what their DAO answers. Every DAO is a mock and every row holds synthetic values.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR consent decision reads")
class DhdrConsentOverrideLoaderUnitTest {

    private static final String PROVIDER = "999998";
    private static final String OTHER_PROVIDER = "999997";
    private static final int DEMOGRAPHIC = 123;
    private static final int OTHER_DEMOGRAPHIC = 124;
    private static final long OVERRIDE_ID = 7L;
    private static final long SEARCH_ID = 41L;
    private static final long GRANT_ID = 501L;

    private final DhdrConsentOverrideDao overrideDao = mock(DhdrConsentOverrideDao.class);
    private final DhdrTransactionLogDao transactionLogDao = mock(DhdrTransactionLogDao.class);
    private final DhdrViewletAttemptDao attemptDao = mock(DhdrViewletAttemptDao.class);
    private final DhdrConsentOverrideLoader loader =
            new DhdrConsentOverrideLoader(overrideDao, transactionLogDao, attemptDao);

    private static DhdrConsentOverride decision(String providerNo, Integer demographicNo) {
        DhdrConsentOverride row = new DhdrConsentOverride();
        row.setId(OVERRIDE_ID);
        row.setProviderNo(providerNo);
        row.setDemographicNo(demographicNo);
        row.setDecision("CONTINUE");
        row.setSearchTransactionId(SEARCH_ID);
        row.setState("RECORDED");
        return row;
    }

    private static DhdrTransactionLog search(String providerNo, Integer demographicNo, String outcome,
            String searchMode) {
        DhdrTransactionLog row = new DhdrTransactionLog();
        row.setId(SEARCH_ID);
        row.setProviderNo(providerNo);
        row.setDemographicNo(demographicNo);
        row.setOutcome(outcome);
        row.setSearchMode(searchMode);
        return row;
    }

    private static DhdrTransactionLog blockedSearch() {
        return search(PROVIDER, DEMOGRAPHIC, DhdrSearchOutcome.CONSENT_BLOCKED.name(), "DAYS_BACK");
    }

    private static DhdrViewletAttempt attempt(int attemptNo) {
        DhdrViewletAttempt row = new DhdrViewletAttempt();
        row.setOverrideId(OVERRIDE_ID);
        row.setAttemptNo(attemptNo);
        row.setStatus("FAILED");
        return row;
    }

    @Nested
    @DisplayName("findOwned")
    class FindOwned {

        @Test
        @DisplayName("should return the decision when it is this user's and this patient's")
        void shouldReturnDecision_whenOwnerAndPatientMatch() {
            DhdrConsentOverride row = decision(PROVIDER, DEMOGRAPHIC);
            when(overrideDao.find(OVERRIDE_ID)).thenReturn(row);

            assertThat(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).containsSame(row);
        }

        @Test
        @DisplayName("should answer empty for a decision another user made")
        void shouldReturnEmpty_whenOwnedByAnotherProvider() {
            when(overrideDao.find(OVERRIDE_ID)).thenReturn(decision(OTHER_PROVIDER, DEMOGRAPHIC));

            assertThat(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty for a decision about another patient")
        void shouldReturnEmpty_whenForAnotherPatient() {
            when(overrideDao.find(OVERRIDE_ID)).thenReturn(decision(PROVIDER, OTHER_DEMOGRAPHIC));

            assertThat(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty for a decision that names no patient")
        void shouldReturnEmpty_whenPatientMissing() {
            when(overrideDao.find(OVERRIDE_ID)).thenReturn(decision(PROVIDER, null));

            assertThat(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty for a decision that names no user")
        void shouldReturnEmpty_whenOwnerMissing() {
            when(overrideDao.find(OVERRIDE_ID)).thenReturn(decision(null, DEMOGRAPHIC));

            assertThat(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty when no decision has that number")
        void shouldReturnEmpty_whenDecisionMissing() {
            when(overrideDao.find(OVERRIDE_ID)).thenReturn(null);

            assertThat(loader.findOwned(OVERRIDE_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @ParameterizedTest(name = "decision number {0}")
        @ValueSource(longs = {0L, -1L})
        @DisplayName("should answer empty without reading when the decision number is not positive")
        void shouldSkipLookup_whenNumberNotPositive(long overrideId) {
            assertThat(loader.findOwned(overrideId, PROVIDER, DEMOGRAPHIC)).isEmpty();

            verifyNoInteractions(overrideDao);
        }

        @Test
        @DisplayName("should answer empty without reading when no user is signed in")
        void shouldSkipLookup_whenProviderMissing() {
            assertThat(loader.findOwned(OVERRIDE_ID, null, DEMOGRAPHIC)).isEmpty();

            verifyNoInteractions(overrideDao);
        }
    }

    @Nested
    @DisplayName("findBlockedSearch")
    class FindBlockedSearch {

        @Test
        @DisplayName("should return a consent-blocked search by this user for this patient")
        void shouldReturnSearch_whenBlockedSearchMatches() {
            DhdrTransactionLog row = blockedSearch();
            when(transactionLogDao.find(SEARCH_ID)).thenReturn(row);

            assertThat(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).containsSame(row);
        }

        @Test
        @DisplayName("should answer empty for a search another user ran")
        void shouldReturnEmpty_whenSearchedByAnotherProvider() {
            when(transactionLogDao.find(SEARCH_ID)).thenReturn(search(OTHER_PROVIDER, DEMOGRAPHIC,
                    DhdrSearchOutcome.CONSENT_BLOCKED.name(), "DAYS_BACK"));

            assertThat(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty for a search about another patient")
        void shouldReturnEmpty_whenForAnotherPatient() {
            when(transactionLogDao.find(SEARCH_ID)).thenReturn(search(PROVIDER, OTHER_DEMOGRAPHIC,
                    DhdrSearchOutcome.CONSENT_BLOCKED.name(), "DAYS_BACK"));

            assertThat(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty for a search that names no patient")
        void shouldReturnEmpty_whenPatientMissing() {
            when(transactionLogDao.find(SEARCH_ID)).thenReturn(search(PROVIDER, null,
                    DhdrSearchOutcome.CONSENT_BLOCKED.name(), "DAYS_BACK"));

            assertThat(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @ParameterizedTest(name = "outcome {0}")
        @EnumSource(value = DhdrSearchOutcome.class, mode = EnumSource.Mode.EXCLUDE, names = "CONSENT_BLOCKED")
        @DisplayName("should answer empty for a search that did not record a consent block")
        void shouldReturnEmpty_whenOutcomeNotConsentBlocked(DhdrSearchOutcome outcome) {
            when(transactionLogDao.find(SEARCH_ID)).thenReturn(search(PROVIDER, DEMOGRAPHIC, outcome.name(),
                    "DAYS_BACK"));

            assertThat(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty for a search with no recorded outcome")
        void shouldReturnEmpty_whenOutcomeMissing() {
            when(transactionLogDao.find(SEARCH_ID)).thenReturn(search(PROVIDER, DEMOGRAPHIC, null, "DAYS_BACK"));

            assertThat(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty for a blocked search that recorded no search mode")
        void shouldReturnEmpty_whenSearchModeMissing() {
            when(transactionLogDao.find(SEARCH_ID)).thenReturn(search(PROVIDER, DEMOGRAPHIC,
                    DhdrSearchOutcome.CONSENT_BLOCKED.name(), null));

            assertThat(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @Test
        @DisplayName("should answer empty when no search has that number")
        void shouldReturnEmpty_whenSearchMissing() {
            when(transactionLogDao.find(SEARCH_ID)).thenReturn(null);

            assertThat(loader.findBlockedSearch(SEARCH_ID, PROVIDER, DEMOGRAPHIC)).isEmpty();
        }

        @ParameterizedTest(name = "search number {0}")
        @ValueSource(longs = {0L, -1L})
        @DisplayName("should answer empty without reading when the search number is not positive")
        void shouldSkipLookup_whenNumberNotPositive(long searchTransactionId) {
            assertThat(loader.findBlockedSearch(searchTransactionId, PROVIDER, DEMOGRAPHIC)).isEmpty();

            verifyNoInteractions(transactionLogDao);
        }

        @Test
        @DisplayName("should answer empty without reading when no user is signed in")
        void shouldSkipLookup_whenProviderMissing() {
            assertThat(loader.findBlockedSearch(SEARCH_ID, null, DEMOGRAPHIC)).isEmpty();

            verifyNoInteractions(transactionLogDao);
        }
    }

    @Nested
    @DisplayName("the finders that answer what their DAO answers")
    class DelegatingFinders {

        @Test
        @DisplayName("should find the decision already recorded for a blocked search")
        void shouldFindDecision_bySearch() {
            DhdrConsentOverride row = decision(PROVIDER, DEMOGRAPHIC);
            when(overrideDao.findBySearchTransactionId(SEARCH_ID)).thenReturn(Optional.of(row));

            assertThat(loader.findBySearch(SEARCH_ID)).containsSame(row);
        }

        @Test
        @DisplayName("should answer empty when a blocked search has no decision yet")
        void shouldReturnEmpty_whenSearchHasNoDecision() {
            when(overrideDao.findBySearchTransactionId(SEARCH_ID)).thenReturn(Optional.empty());

            assertThat(loader.findBySearch(SEARCH_ID)).isEmpty();
        }

        @Test
        @DisplayName("should find the user's open consent session")
        void shouldFindOpenSession_byProvider() {
            DhdrConsentOverride row = decision(PROVIDER, DEMOGRAPHIC);
            row.setOpenProviderNo(PROVIDER);
            when(overrideDao.findOpenByProviderNo(PROVIDER)).thenReturn(Optional.of(row));

            assertThat(loader.findOpen(PROVIDER)).containsSame(row);
            assertThat(loader.findOpen(OTHER_PROVIDER)).isEmpty();
        }

        @Test
        @DisplayName("should find the latest session opened under a grant, leaving the named decision out")
        void shouldFindLatestOpened_underGrant() {
            DhdrConsentOverride row = decision(PROVIDER, DEMOGRAPHIC);
            when(overrideDao.findLatestOpenedByGrantAndProvider(GRANT_ID, PROVIDER, 9L)).thenReturn(Optional.of(row));

            assertThat(loader.findLatestOpenedUnder(GRANT_ID, PROVIDER, 9L)).containsSame(row);
        }

        @Test
        @DisplayName("should pass no exclusion on when every decision is to be considered")
        void shouldPassNullExclusion_whenNoneLeftOut() {
            DhdrConsentOverride row = decision(PROVIDER, DEMOGRAPHIC);
            when(overrideDao.findLatestOpenedByGrantAndProvider(GRANT_ID, PROVIDER, null))
                    .thenReturn(Optional.of(row));

            assertThat(loader.findLatestOpenedUnder(GRANT_ID, PROVIDER, null)).containsSame(row);
        }
    }

    @Nested
    @DisplayName("attemptRecorded")
    class AttemptRecorded {

        @Test
        @DisplayName("should answer true when that attempt number is already recorded")
        void shouldReturnTrue_whenAttemptNumberRecorded() {
            when(attemptDao.findByOverrideId(OVERRIDE_ID)).thenReturn(List.of(attempt(1), attempt(2)));

            assertThat(loader.attemptRecorded(OVERRIDE_ID, 2)).isTrue();
        }

        @Test
        @DisplayName("should answer false when only other attempt numbers are recorded")
        void shouldReturnFalse_whenAttemptNumberNotRecorded() {
            when(attemptDao.findByOverrideId(OVERRIDE_ID)).thenReturn(List.of(attempt(1), attempt(2)));

            assertThat(loader.attemptRecorded(OVERRIDE_ID, 3)).isFalse();
        }

        @Test
        @DisplayName("should answer false when the decision has no attempt")
        void shouldReturnFalse_whenNoAttempts() {
            when(attemptDao.findByOverrideId(OVERRIDE_ID)).thenReturn(List.of());

            assertThat(loader.attemptRecorded(OVERRIDE_ID, 1)).isFalse();
        }
    }
}
