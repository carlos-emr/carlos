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

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

@Tag("integration")
@Tag("dao")
@Transactional
@DisplayName("Dashboard partial updates preserve unrelated changes")
class DashboardDaoIntegrationTest extends CarlosTestBase {
    @Autowired private DashboardDao dao;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private Dashboard createDashboard(boolean locked) {
        Dashboard dashboard = new Dashboard();
        dashboard.setName("FAKE dashboard");
        dashboard.setDescription("Original description");
        dashboard.setCreator("999998");
        dashboard.setActive(true);
        dashboard.setLocked(locked);
        dashboard.setEdited(new Date());
        dao.persist(dashboard);
        entityManager.flush();
        entityManager.clear();
        return dashboard;
    }

    @Test
    @DisplayName("should preserve an inactivation that happened after the edit form loaded")
    void shouldPreserveStatus_whenStaleMetadataFormSaved() {
        Dashboard original = createDashboard(false);
        int id = original.getId();
        Dashboard stale = dao.find(id);
        entityManager.detach(stale);
        assertThat(dao.updateActive(id, false, new Date())).isTrue();
        assertThat(dao.updateMetadata(id, "Renamed", "Edited description", new Date())).isTrue();
        entityManager.clear();
        Dashboard stored = dao.find(id);
        assertThat(stored.isActive()).isFalse();
        assertThat(stored.getName()).isEqualTo("Renamed");
        assertThat(stored.getDescription()).isEqualTo("Edited description");
        assertThat(stored.getCreator()).isEqualTo("999998");
        assertThat(stored.isLocked()).isFalse();
    }

    @Test
    @DisplayName("should preserve a metadata edit that happened before a status update")
    void shouldPreserveMetadata_whenStatusFormSaved() {
        int id = createDashboard(false).getId();
        assertThat(dao.updateMetadata(id, "Renamed", "Edited description", new Date())).isTrue();
        assertThat(dao.updateActive(id, false, new Date())).isTrue();
        entityManager.clear();
        Dashboard stored = dao.find(id);
        assertThat(stored.getName()).isEqualTo("Renamed");
        assertThat(stored.getDescription()).isEqualTo("Edited description");
        assertThat(stored.isActive()).isFalse();
    }

    @Test
    @DisplayName("should hydrate nullable legacy flags and permit editing and activation of an unlocked dashboard")
    void shouldPermitUpdates_whenLegacyFlagsAreNull() {
        int id = createDashboard(false).getId();
        entityManager.createNativeQuery("UPDATE dashboard SET locked=NULL, active=NULL WHERE id=:id")
                .setParameter("id", id).executeUpdate();
        entityManager.clear();
        Dashboard legacy = dao.find(id);
        assertThat(legacy.isLocked()).isFalse();
        assertThat(legacy.isActive()).isFalse();
        assertThat(dao.getDashboardsByStatus(false)).extracting(Dashboard::getId).contains(id);
        assertThat(dao.getActiveDashboards()).extracting(Dashboard::getId).doesNotContain(id);
        assertThat(dao.updateMetadata(id, "Legacy renamed", "Updated", new Date())).isTrue();
        assertThat(dao.updateActive(id, true, new Date())).isTrue();
        entityManager.clear();
        Dashboard updated = dao.find(id);
        assertThat(updated.getName()).isEqualTo("Legacy renamed");
        assertThat(updated.isActive()).isTrue();
        assertThat(updated.isLocked()).isFalse();
    }

    @Test
    @DisplayName("should reject metadata and status changes when a dashboard is locked or missing")
    void shouldRefuseUpdates_whenLockedOrMissing() {
        int id = createDashboard(true).getId();
        assertThat(dao.updateMetadata(id, "Renamed", "Edited", new Date())).isFalse();
        assertThat(dao.updateActive(id, false, new Date())).isFalse();
        assertThat(dao.updateMetadata(Integer.MAX_VALUE, "Renamed", "Edited", new Date())).isFalse();
        assertThat(dao.updateActive(Integer.MAX_VALUE, false, new Date())).isFalse();
        entityManager.clear();
        Dashboard stored = dao.find(id);
        assertThat(stored.getName()).isEqualTo("FAKE dashboard");
        assertThat(stored.isActive()).isTrue();
        assertThat(stored.isLocked()).isTrue();
    }

    @Test
    void shouldRefuseOutdatedChangesAndAcceptRepeats_inTheSameTimestampSecond() {
        int id = createDashboard(false).getId();
        Dashboard before = dao.find(id);
        Date now = before.getEdited();
        String firstRevision = before.getAdministrationRevision();

        assertThat(dao.updateMetadata(id, "New name", "New description", now, firstRevision)).isTrue();
        Dashboard after = dao.find(id);
        String metadataRevision = after.getAdministrationRevision();
        assertThat(metadataRevision).isNotEqualTo(firstRevision);
        assertThat(dao.updateMetadata(id, "New name", "New description", now, firstRevision)).isTrue();
        assertThat(dao.updateMetadata(id, "Lost update", "Stale description", now, firstRevision)).isFalse();

        assertThat(dao.updateActive(id, false, now, metadataRevision)).isTrue();
        String inactivatedRevision = dao.find(id).getAdministrationRevision();
        assertThat(inactivatedRevision).isNotEqualTo(metadataRevision);
        assertThat(dao.updateActive(id, false, now, metadataRevision)).isTrue();
        assertThat(dao.updateActive(id, true, now, inactivatedRevision)).isTrue();
        assertThat(dao.updateActive(id, false, now, metadataRevision)).isFalse();

        Dashboard stored = dao.find(id);
        assertThat(stored.isActive()).isTrue();
        assertThat(stored.getName()).isEqualTo("New name");
        assertThat(stored.getDescription()).isEqualTo("New description");
    }

}
