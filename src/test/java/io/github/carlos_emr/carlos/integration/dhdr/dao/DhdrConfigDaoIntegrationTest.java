/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.dao;

import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The single DHDR settings row: read by its fixed identifier, and protected against an edit made
 * from a stale copy.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("dhdr")
@Transactional
class DhdrConfigDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private DhdrConfigDao configDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("read")
    @DisplayName("should return nothing when the settings row has not been seeded")
    void shouldReturnEmpty_whenRowNotSeeded() {
        // The H2 schema is built from the entities, so the row the migration seeds is not there.
        assertThat(configDao.findSingleton()).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should return the settings row with every value it was stored with")
    void shouldReturnSingleton_whenRowPersisted() {
        configDao.persist(newConfig());
        entityManager.flush();
        entityManager.clear();

        DhdrConfig found = configDao.findSingleton().orElseThrow();

        assertThat(found.getId()).isEqualTo(DhdrConfig.SINGLETON_ID);
        assertThat(found.isEnabled()).isFalse();
        assertThat(found.getServiceLabel()).isEqualTo("DHDR");
        assertThat(found.getEndpointValue()).isNull();
        assertThat(found.getDefaultSearchDays()).isEqualTo(120);
        assertThat(found.getDefaultRangeFromDaysAgo()).isNull();
        assertThat(found.getAllEventsFromDate()).isEqualTo(LocalDate.of(2010, 1, 1));
        // Seeded by the migration, so no user has written the row yet.
        assertThat(found.getLastUpdateUser()).isNull();
        assertThat(found.getLastUpdateDate()).isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
        assertThat(found.getVersion()).isZero();
    }

    @Test
    @Tag("update")
    @DisplayName("should refuse an update made from a copy older than the stored row")
    void shouldRefuseUpdate_whenCopyIsStale() {
        configDao.persist(newConfig());
        entityManager.flush();
        entityManager.clear();

        DhdrConfig stale = configDao.findSingleton().orElseThrow();
        entityManager.detach(stale);
        DhdrConfig current = configDao.findSingleton().orElseThrow();
        current.setEnabled(true);
        entityManager.flush();
        entityManager.clear();
        assertThat(configDao.findSingleton().orElseThrow().getVersion()).isEqualTo(1L);
        entityManager.clear();

        stale.setServiceLabel("Stale edit");

        assertThatThrownBy(() -> {
            configDao.merge(stale);
            entityManager.flush();
        }).isInstanceOfAny(OptimisticLockException.class, OptimisticLockingFailureException.class);
    }

    private static DhdrConfig newConfig() {
        DhdrConfig config = new DhdrConfig();
        config.setId(DhdrConfig.SINGLETON_ID);
        config.setEnabled(false);
        config.setServiceLabel("DHDR");
        config.setQueryProfile("STANDARD");
        config.setFhirIssuerToolbarKey("fhir_iss");
        config.setPcoiToolbarKey("pcoi_url");
        config.setCmsToolbarKey("cms_url");
        config.setConsentTarget("http://ehealthontario.ca/StructureDefinition/ca-on-consent-pcoi");
        config.setDefaultSearchMode("DAYS_BACK");
        config.setDefaultSearchDays(120);
        config.setAllEventsFromDate(LocalDate.of(2010, 1, 1));
        config.setPageSize(100);
        config.setMaxEvents(2000);
        config.setSearchDeadlineSeconds(90);
        config.setMinTokenSecondsForOverride(120);
        config.setDisclaimerInfoUrl("https://example.invalid/disclaimer");
        config.setOdbFormularyUrl("https://example.invalid/formulary");
        config.setEapUrl("https://example.invalid/eap");
        config.setLastUpdateDate(Instant.parse("2026-12-01T15:00:00Z"));
        return config;
    }
}
