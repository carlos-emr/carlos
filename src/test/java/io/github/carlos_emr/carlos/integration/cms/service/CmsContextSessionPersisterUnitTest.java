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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dao.CmsContextSessionDao;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsTopicSession;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextSession;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Each grant's hub topic: a stale row is never returned and is reset in place, a current row is
 * kept, and the acknowledged login and language are recorded.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsContextSessionPersisterUnitTest {

    private static final Instant GRANT_CREATED = Instant.parse("2026-12-08T14:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");

    private final CmsContextSessionDao sessionDao = mock(CmsContextSessionDao.class);
    private final OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
    private final CmsContextSessionLoader loader = new CmsContextSessionLoader(sessionDao, grantDao);
    private final CmsContextSessionPersister persister = new CmsContextSessionPersister(sessionDao, grantDao);

    private void grant() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setCreatedAt(GRANT_CREATED);
        when(grantDao.find(7L)).thenReturn(grant);
    }

    private static CmsContextSession row(Instant createdAt) {
        CmsContextSession row = new CmsContextSession();
        row.setId(11L);
        row.setGrantId(7L);
        row.setProviderNo("999998");
        row.setHubTopic("OLD");
        row.setCreatedAt(createdAt);
        row.setUserLoginAt(createdAt);
        row.setSentAppLanguage("en");
        row.setSentUaoUpi("UAO");
        return row;
    }

    @Test
    @DisplayName("should return a current topic and hide a stale one or one without its grant")
    void shouldReturnOnlyCurrentTopic_forGrant() {
        grant();
        when(sessionDao.findByGrantId(7L)).thenReturn(Optional.of(row(GRANT_CREATED.plusSeconds(5))));
        Optional<CmsTopicSession> current = loader.findCurrent(7L);
        assertThat(current).isPresent();
        assertThat(current.get().hubTopic()).isEqualTo("OLD");
        assertThat(current.get().hasUserLogin()).isTrue();

        when(sessionDao.findByGrantId(7L)).thenReturn(Optional.of(row(GRANT_CREATED.minusSeconds(5))));
        assertThat(loader.findCurrent(7L)).isEmpty();

        when(grantDao.find(7L)).thenReturn(null);
        assertThat(loader.findCurrent(7L)).isEmpty();

        when(sessionDao.findByGrantId(7L)).thenReturn(Optional.empty());
        assertThat(loader.findCurrent(7L)).isEmpty();
    }

    @Test
    @DisplayName("should insert a new topic for a grant that has none")
    void shouldInsertTopic_whenGrantHasNone() {
        when(sessionDao.findByGrantId(7L)).thenReturn(Optional.empty());
        doAnswer(call -> {
            call.<CmsContextSession>getArgument(0).setId(21L);
            return null;
        }).when(sessionDao).persist(any(CmsContextSession.class));

        CmsTopicSession stored = persister.saveTopic(7L, "999998", "NEW", NOW);

        ArgumentCaptor<CmsContextSession> saved = ArgumentCaptor.forClass(CmsContextSession.class);
        verify(sessionDao).persist(saved.capture());
        verify(sessionDao).flush();
        assertThat(saved.getValue().getGrantId()).isEqualTo(7L);
        assertThat(saved.getValue().getHubTopic()).isEqualTo("NEW");
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getLastUpdateUser()).isEqualTo("999998");
        assertThat(stored.id()).isEqualTo(21L);
        assertThat(stored.hubTopic()).isEqualTo("NEW");
        assertThat(stored.hasUserLogin()).isFalse();
    }

    @Test
    @DisplayName("should keep a current row another request wrote")
    void shouldKeepCurrentRow_whenAlreadyStored() {
        grant();
        when(sessionDao.findByGrantId(7L)).thenReturn(Optional.of(row(GRANT_CREATED.plusSeconds(5))));

        CmsTopicSession stored = persister.saveTopic(7L, "999998", "NEW", NOW);

        assertThat(stored.hubTopic()).isEqualTo("OLD");
        verify(sessionDao, never()).persist(any());
        verify(sessionDao, never()).merge(any());
    }

    @Test
    @DisplayName("should reset a stale row in place rather than delete and insert")
    void shouldResetStaleRow_inPlace() {
        grant();
        CmsContextSession stale = row(GRANT_CREATED.minusSeconds(5));
        when(sessionDao.findByGrantId(7L)).thenReturn(Optional.of(stale));

        CmsTopicSession stored = persister.saveTopic(7L, "999998", "NEW", NOW);

        verify(sessionDao).merge(stale);
        verify(sessionDao, never()).remove(any(CmsContextSession.class));
        assertThat(stale.getHubTopic()).isEqualTo("NEW");
        assertThat(stale.getCreatedAt()).isEqualTo(NOW);
        assertThat(stale.getUserLoginAt()).isNull();
        assertThat(stale.getSentAppLanguage()).isNull();
        assertThat(stale.getSentUaoUpi()).isNull();
        assertThat(stored.hasUserLogin()).isFalse();
    }

    @Test
    @DisplayName("should refuse a topic that was not checked first")
    void shouldRefuseTopic_whenNotChecked() {
        assertThatThrownBy(() -> persister.saveTopic(7L, "999998", " NEW", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> persister.saveTopic(7L, "999998", "x".repeat(256), NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should record the acknowledged login and language change")
    void shouldRecordLoginAndLanguage_whenAcknowledged() {
        CmsContextSession stored = row(GRANT_CREATED);
        stored.setUserLoginAt(null);
        when(sessionDao.find(11L)).thenReturn(stored);

        persister.markUserLogin(11L, "1234567890123", "fr", "999998", NOW);
        assertThat(stored.getUserLoginAt()).isEqualTo(NOW);
        assertThat(stored.getSentUaoUpi()).isEqualTo("1234567890123");
        assertThat(stored.getSentAppLanguage()).isEqualTo("fr");

        persister.markLanguage(11L, "en", "999998", NOW.plusSeconds(1));
        assertThat(stored.getSentAppLanguage()).isEqualTo("en");
        assertThat(stored.getLastUpdateDate()).isEqualTo(NOW.plusSeconds(1));

        when(sessionDao.find(12L)).thenReturn(null);
        assertThatThrownBy(() -> persister.markLanguage(12L, "en", "999998", NOW))
                .isInstanceOf(IllegalStateException.class);
    }
}
