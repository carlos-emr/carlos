/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Hibernate;
import org.hibernate.proxy.HibernateProxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link DemographicExtDao} covering demographic
 * extension key-value CRUD, demographic-based lookups, and update operations.
 *
 * <p>Migrated from legacy {@code DemographicExtDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see DemographicExtDao
 */
@DisplayName("DemographicExtDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("demographic")
@Transactional
public class DemographicExtDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private DemographicExtDao demographicExtDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final int DEMO_1 = 70001;
    private static final int DEMO_2 = 70002;

    @BeforeEach
    void createParentDemographics() {
        String sql = "INSERT INTO demographic (demographic_no, first_name, last_name, sex, year_of_birth, month_of_birth, date_of_birth) "
                + "VALUES (?, 'Test', 'Patient', 'M', '1990', '01', '15') ON DUPLICATE KEY UPDATE "
                + "first_name=VALUES(first_name), last_name=VALUES(last_name), sex=VALUES(sex), "
                + "year_of_birth=VALUES(year_of_birth), month_of_birth=VALUES(month_of_birth), date_of_birth=VALUES(date_of_birth)";
        for (int demoNo : new int[]{DEMO_1, DEMO_2}) {
            entityManager.createNativeQuery(sql)
                    .setParameter(1, demoNo)
                    .executeUpdate();
        }
        entityManager.flush();
    }

    private DemographicExt createExt(int demographicNo, String key, String value) {
        DemographicExt ext = new DemographicExt();
        ext.setDemographicNo(demographicNo);
        ext.setProviderNo("999998");
        ext.setKey(key);
        ext.setValue(value);
        demographicExtDao.persist(ext);
        return ext;
    }

    @Test
    void shouldOrderPatientExtensionsByDateThenId_whenAnOlderRowWasBackfilled() {
        // The chart and Edit Tickler rely on this order. Use distinct keys because current
        // MariaDB schemas only allow one demo_cell per patient, unlike legacy data.
        var first = createExt(DEMO_1, "demo_cell", "416-555-0101");
        var older = createExt(DEMO_1, "phoneComment", "Home");
        var tied = createExt(DEMO_1, "phone_preference", "cell");
        entityManager.flush();
        // Entity callbacks set the timestamp to the current time on every write.
        entityManager.createNativeQuery("UPDATE demographicExt SET date_time=?1 WHERE demographic_no=?2")
                .setParameter(1, java.sql.Timestamp.valueOf("2026-02-01 09:00:00"))
                .setParameter(2, DEMO_1).executeUpdate();
        entityManager.createNativeQuery("UPDATE demographicExt SET date_time=?1 WHERE id=?2")
                .setParameter(1, java.sql.Timestamp.valueOf("2026-01-01 09:00:00"))
                .setParameter(2, older.getId()).executeUpdate();
        entityManager.clear();

        assertThat(demographicExtDao.getDemographicExtByDemographicNo(DEMO_1))
                .extracting(DemographicExt::getId)
                .containsExactly(older.getId(), first.getId(), tied.getId());
    }

    @Test
    void shouldFormatOnlyContactKeys_whenReadingReportValues() {
        String stored = "+14165550100;ext=02";
        createExt(DEMO_1, "demo_cell", stored);
        createExt(DEMO_1, "phoneComment", stored);
        createExt(DEMO_1, "hPhoneExt", "022");
        entityManager.flush();
        assertThat(demographicExtDao.findReportValues("demo_cell", List.of(DEMO_1), true).getFirst().value())
                .isEqualTo("416-555-0100 ext. 02");
        assertThat(demographicExtDao.findReportValues("phoneComment", List.of(DEMO_1), false).getFirst().value())
                .isEqualTo(stored);
        assertThat(demographicExtDao.findReportValues("hPhoneExt", List.of(DEMO_1), false).getFirst().value())
                .isEqualTo("022");
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist demographic extension with generated ID")
        void shouldPersistDemographicExt_whenValidDataProvided() {
            DemographicExt ext = createExt(DEMO_1, "aboriginal", "yes");
            assertThat(ext.getId()).isPositive();
        }

        @Test
        @Tag("create")
        void shouldKeepTheSameSetEntry_whenAnExtensionIsPersistedAndReloaded() {
            DemographicExt consent = new DemographicExt();
            consent.setDemographicNo(DEMO_1);
            consent.setProviderNo("999998");
            consent.setKey("informedConsent");
            consent.setValue("YES");
            var properties = new HashSet<DemographicExt>();
            properties.add(consent);

            demographicExtDao.persist(consent);
            entityManager.flush();
            assertThat(consent.getId()).isPositive();
            assertThat(properties.contains(consent)).isTrue();

            entityManager.clear();
            DemographicExt reloaded = demographicExtDao.getDemographicExt(consent.getId());
            assertThat(reloaded).isNotSameAs(consent).isEqualTo(consent);
            assertThat(consent).isEqualTo(reloaded);
            assertThat(reloaded.getValue()).isEqualTo("YES");
            assertThat(properties.contains(reloaded)).isTrue();
            assertThat(properties.add(reloaded)).isFalse();
        }

        @Test
        @Tag("read")
        @DisplayName("should find demographic extension by ID")
        void shouldFindDemographicExt_whenValidIdProvided() {
            DemographicExt saved = createExt(DEMO_1, "ethnicity", "Canadian");
            DemographicExt found = demographicExtDao.getDemographicExt(saved.getId());
            assertThat(found).isNotNull();
            assertThat(found.getKey()).isEqualTo("ethnicity");
            assertThat(found.getValue()).isEqualTo("Canadian");
        }

        @Test
        @Tag("update")
        @DisplayName("should update demographic extension value")
        void shouldUpdateDemographicExt_whenModified() {
            DemographicExt saved = createExt(DEMO_1, "language", "en");
            saved.setValue("fr");
            demographicExtDao.updateDemographicExt(saved);
            DemographicExt found = demographicExtDao.getDemographicExt(saved.getId());
            assertThat(found.getValue()).isEqualTo("fr");
        }

        @Test
        @Tag("read")
        void shouldCompareWithUninitializedProxy_withoutInitializingIt() {
            DemographicExt saved = createExt(DEMO_1, "ethnicity", "Canadian");
            DemographicExt other = createExt(DEMO_1, "language", "en");
            entityManager.flush();
            int expectedHash = saved.hashCode();
            Integer savedId = saved.getId();
            Integer otherId = other.getId();
            entityManager.clear();

            DemographicExt copy = new DemographicExt();
            copy.setId(savedId);
            DemographicExt different = new DemographicExt();
            different.setId(otherId);
            DemographicExt proxy = entityManager.getReference(DemographicExt.class, savedId);

            assertThat(proxy).isInstanceOf(HibernateProxy.class);
            assertThat(Hibernate.isInitialized(proxy)).isFalse();
            assertThat(copy.equals(proxy)).isTrue();
            assertThat(different.equals(proxy)).isFalse();
            assertThat(Hibernate.isInitialized(proxy)).isFalse();
            // Hibernate initializes a proxy receiver on overridden hashCode() when equals() is overridden.
            assertThat(proxy.hashCode()).isEqualTo(expectedHash);
        }
    }

    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @BeforeEach
        void setUp() {
            createExt(DEMO_1, "aboriginal", "yes");
            createExt(DEMO_1, "ethnicity", "Canadian");
            createExt(DEMO_1, "language", "en");
            createExt(DEMO_2, "aboriginal", "no");
            createExt(DEMO_2, "language", "fr");
        }

        @Test
        @Tag("query")
        @DisplayName("should find extensions by demographic number")
        void shouldFindExtensions_byDemographicNo() {
            List<DemographicExt> results = demographicExtDao.getDemographicExtByDemographicNo(DEMO_1);
            assertThat(results).hasSize(3);
        }

        @Test
        @Tag("query")
        @DisplayName("should find extension by demographic number and key")
        void shouldFindExtension_byDemographicNoAndKey() {
            DemographicExt result = demographicExtDao.getDemographicExt(DEMO_1, "ethnicity");
            assertThat(result).isNotNull();
            assertThat(result.getValue()).isEqualTo("Canadian");
        }

        @Test
        @Tag("query")
        @DisplayName("should find latest extension by demographic number and key")
        void shouldFindLatestExtension_byDemographicNoAndKey() {
            DemographicExt result = demographicExtDao.getLatestDemographicExt(DEMO_1, "language");
            assertThat(result).isNotNull();
            assertThat(result.getValue()).isEqualTo("en");
        }

        @Test
        @Tag("query")
        @DisplayName("should find extensions by key and value")
        void shouldFindExtensions_byKeyAndValue() {
            List<DemographicExt> results = demographicExtDao.getDemographicExtByKeyAndValue("aboriginal", "yes");
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getDemographicNo()).isEqualTo(DEMO_1);
        }

        @Test
        @Tag("query")
        @DisplayName("should get all values as map for demographic")
        void shouldGetAllValues_asMapForDemographic() {
            HashMap<String, String> map = (HashMap<String, String>) demographicExtDao.getAllValuesForDemo(DEMO_1);
            assertThat(map).containsEntry("aboriginal", "yes");
            assertThat(map).containsEntry("ethnicity", "Canadian");
            assertThat(map).containsEntry("language", "en");
        }

        @Test
        @Tag("query")
        @DisplayName("should return null for non-existent key")
        void shouldReturnNull_whenKeyNotFound() {
            DemographicExt result = demographicExtDao.getDemographicExt(DEMO_1, "nonexistent");
            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("Save shortcut operations")
    class SaveShortcutOperations {

        @Test
        @Tag("create")
        @DisplayName("should save demographic ext via shortcut method")
        void shouldSaveDemographicExt_viaShortcutMethod() {
            demographicExtDao.saveDemographicExt(DEMO_1, "test_key", "test_value");
            DemographicExt found = demographicExtDao.getDemographicExt(DEMO_1, "test_key");
            assertThat(found).isNotNull();
            assertThat(found.getValue()).isEqualTo("test_value");
        }

        @Test
        @Tag("update")
        void shouldSaveDemographicExt_byUpdatingExistingRowInPlace() {
            demographicExtDao.saveDemographicExt(DEMO_1, "test_key", "first");
            entityManager.flush();
            Integer firstId = demographicExtDao.getDemographicExt(DEMO_1, "test_key").getId();
            entityManager.clear();

            demographicExtDao.saveDemographicExt(DEMO_1, "test_key", "second");
            entityManager.flush();
            entityManager.clear();

            List<DemographicExt> matching = demographicExtDao.getDemographicExtByDemographicNo(DEMO_1).stream()
                    .filter(ext -> "test_key".equals(ext.getKey()))
                    .toList();
            assertThat(matching).hasSize(1);
            assertThat(matching.getFirst().getId()).isEqualTo(firstId);
            assertThat(matching.getFirst().getValue()).isEqualTo("second");
        }
    }
    @Test
    void shouldSkipCurrentExclusion_forTheSamePatientProviderAndIndicator() {
        java.util.Date since = new java.util.Date(System.currentTimeMillis() - 86400000L);
        assertThat(demographicExtDao.addKeyIfAbsentSince("999998", DEMO_1, "excludeIndicator", "owned", since)).isTrue();
        assertThat(demographicExtDao.addKeyIfAbsentSince("999998", DEMO_1, "excludeIndicator", "owned", since)).isFalse();
        assertThat(demographicExtDao.addKeyIfAbsentSince("999999", DEMO_1, "excludeIndicator", "owned", since)).isTrue();
        assertThat(demographicExtDao.addKeyIfAbsentSince("999998", DEMO_2, "excludeIndicator", "owned", since)).isTrue();
        assertThat(demographicExtDao.addKeyIfAbsentSince("999998", DEMO_1, "excludeIndicator", "different", since)).isTrue();
        assertThat(demographicExtDao.getDemographicExtByKeyAndValue("excludeIndicator", "owned")).hasSize(3);
    }

    @Test
    void shouldKeepHistoricalExclusion_whenAReplacementIsCreated() {
        DemographicExt old = createExt(DEMO_1, "excludeIndicator", "owned");
        entityManager.flush();
        // Entity lifecycle callbacks refresh dateCreated on every entity update.
        // Seed a historical database row directly, as it would exist from a prior year.
        entityManager.createNativeQuery("UPDATE demographicExt SET date_time=?1 WHERE id=?2")
                .setParameter(1, new java.sql.Timestamp(0))
                .setParameter(2, old.getId()).executeUpdate();
        entityManager.clear();
        java.util.Date since = new java.util.Date(System.currentTimeMillis() - 86400000L);
        assertThat(demographicExtDao.addKeyIfAbsentSince("999998", DEMO_1, "excludeIndicator", "owned", since)).isTrue();
        assertThat(demographicExtDao.getDemographicExtByKeyAndValue("excludeIndicator", "owned")).hasSize(2);
    }

    @Test
    void shouldMatchNullProvider_whenAnUnassignedExclusionAlreadyExists() {
        java.util.Date since = new java.util.Date(System.currentTimeMillis() - 86400000L);
        assertThat(demographicExtDao.addKeyIfAbsentSince(null, DEMO_1, "excludeIndicator", "owned", since)).isTrue();
        assertThat(demographicExtDao.addKeyIfAbsentSince(null, DEMO_1, "excludeIndicator", "owned", since)).isFalse();
    }

    @Test
    void shouldSkipMissingPatient_whenAddingACurrentExclusion() {
        assertThat(demographicExtDao.addKeyIfAbsentSince("999998", Integer.MAX_VALUE,
                "excludeIndicator", "owned", new java.util.Date(0))).isFalse();
        assertThat(demographicExtDao.getDemographicExtByKeyAndValue("excludeIndicator", "owned")).isEmpty();
    }

}
