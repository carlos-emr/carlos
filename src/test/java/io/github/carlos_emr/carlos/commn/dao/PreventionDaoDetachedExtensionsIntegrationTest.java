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

import io.github.carlos_emr.carlos.commn.interfaces.Immunization.ImmunizationProperty;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression coverage for the lazy {@code Prevention.preventionExts} mapping as seen by
 * consumers that receive entities <em>after</em> the DAO transaction has ended.
 *
 * <p>Runs without a test-managed transaction so that every DAO call opens and closes its own
 * transaction, exactly like the REST and FHIR immunization paths in production, where no
 * OpenEntityManagerInView filter or outer {@code @Transactional} boundary exists.</p>
 *
 * @since 2026-09-17
 */
@DisplayName("PreventionDao detached preventionExts access")
@Tag("integration")
@Tag("dao")
@Tag("prevention")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PreventionDaoDetachedExtensionsIntegrationTest extends CarlosTestBase {

    private static final int DEMOGRAPHIC = 20777;
    private static final String PREVENTION_TYPE = "SYNTHETIC-DETACHED";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private PreventionDao preventionDao;

    @Autowired
    private PreventionExtDao preventionExtDao;

    private TransactionTemplate transactions;
    private Integer preventionId;

    @BeforeEach
    void seedPreventionWithExtensions() {
        transactions = new TransactionTemplate(transactionManager);
        transactions.executeWithoutResult(status -> {
            Prevention prevention = new Prevention();
            prevention.setDemographicId(DEMOGRAPHIC);
            prevention.setPreventionType(PREVENTION_TYPE);
            prevention.setPreventionDate(new Date());
            prevention.setProviderNo("-1");
            prevention.setCreatorProviderNo("999998");
            prevention.setDeleted(false);
            prevention.setRefused(false);
            preventionDao.persist(prevention);
            preventionId = prevention.getId();

            persistExt(prevention.getId(), ImmunizationProperty.lot.name(), "LOT-001");
            persistExt(prevention.getId(), ImmunizationProperty.providerName.name(), "External Clinic");
            persistExt(prevention.getId(), "cdsDatePrecision", "FULL_DATE");
        });
    }

    @AfterEach
    void removeSyntheticRows() {
        transactions.executeWithoutResult(status -> {
            entityManager.createQuery("delete from PreventionExt e where e.preventionId in "
                    + "(select p.id from Prevention p where p.demographicId = :demo)")
                    .setParameter("demo", DEMOGRAPHIC).executeUpdate();
            entityManager.createQuery("delete from Prevention p where p.demographicId = :demo")
                    .setParameter("demo", DEMOGRAPHIC).executeUpdate();
        });
    }

    @Test
    @Tag("query")
    void shouldLoadExtensionsOnlyForClinicalDetail_whenReadingById() {
        Prevention metadata = preventionDao.find(preventionId);
        assertThat(Hibernate.isInitialized(metadata.getPreventionExts())).isFalse();
        Prevention detail = preventionDao.findWithExtensions(preventionId);
        assertThat(detail.isCdsImported()).isTrue();
        assertThat(detail.getPreventionExts()).hasSize(3);
        detail.setPreventionExtendedProperties();
        assertThat(detail.getLotNo()).isEqualTo("LOT-001");
        assertThat(preventionDao.findWithExtensions(-1)).isNull();
    }

    @Test
    @Tag("query")
    void shouldPreserveDetachedImportMetadata_whenPagingSyncAndPatientHistory() {
        // Isolate this row in the global sync feed without relying on the wall clock.
        Date updated = Date.from(java.time.Instant.parse("2035-01-15T12:00:00Z"));
        Date after = new Date(updated.getTime() - 1_000L);
        transactions.executeWithoutResult(status -> entityManager.createQuery(
                "update Prevention p set p.lastUpdateDate = :updated where p.id = :id")
                .setParameter("updated", updated).setParameter("id", preventionId).executeUpdate());

        for (List<Prevention> rows : List.of(
                preventionDao.findByUpdateDate(after, 1),
                preventionDao.findByUpdateDateAndId(after, 0, 1),
                preventionDao.findByProviderDemographicLastUpdateDate("-1", DEMOGRAPHIC, after, 1),
                preventionDao.findByDemographicIdAfterDatetime(DEMOGRAPHIC, updated),
                preventionDao.findByDemographicIdAfterDatetimeExclusive(DEMOGRAPHIC, after))) {
            assertThat(rows).extracting(Prevention::getId).containsExactly(preventionId);
            assertThat(rows.getFirst().isCdsImported()).isTrue();
            assertThat(rows.getFirst().getPreventionExts()).hasSize(3);
        }
    }

    @Test
    @Tag("query")
    @DisplayName("findUniqueByDemographicId returns detached entities whose extensions are usable")
    void shouldInitializePreventionExts_whenLoadedViaFindUniqueByDemographicId() {
        List<Prevention> results = preventionDao.findUniqueByDemographicId(DEMOGRAPHIC);

        assertThat(results).hasSize(1);
        Prevention detached = results.get(0);
        assertThat(Hibernate.isInitialized(detached.getPreventionExts()))
                .as("preventionExts must be initialized before the DAO transaction ends")
                .isTrue();

        // Same call sequence as PreventionManagerImpl.getImmunizationsByDemographic and the
        // FHIR Immunization mapper, now outside any transaction.
        detached.setPreventionExtendedProperties();

        assertThat(detached.getLotNo()).isEqualTo("LOT-001");
        assertThat(detached.getImmunizationProperty(ImmunizationProperty.providerName))
                .isEqualTo("External Clinic");
    }

    @Test
    @Tag("query")
    @DisplayName("the generic list query retains usable detached extensions")
    void shouldInitializePreventionExts_whenLoadedViaListQuery() {
        List<Prevention> results = preventionDao.findByDemographicId(DEMOGRAPHIC);

        assertThat(results).hasSize(1);
        Prevention detached = results.get(0);

        assertThat(Hibernate.isInitialized(detached.getPreventionExts())).isTrue();
        assertThat(detached.getPreventionExts()).hasSize(3);
        detached.setPreventionExtendedProperties();
        assertThat(detached.getLotNo()).isEqualTo("LOT-001");
        assertThat(detached.getImmunizationProperty(ImmunizationProperty.providerName))
                .isEqualTo("External Clinic");
    }

    @Test
    @Tag("query")
    @DisplayName("single extension lookup agrees with the complete detached collection")
    void shouldResolveSingleExtension_withoutChangingDetachedMetadata() {
        Prevention detached = preventionDao.findByDemographicId(DEMOGRAPHIC).get(0);
        assertThat(Hibernate.isInitialized(detached.getPreventionExts())).isTrue();
        List<Integer> extensionIds = detached.getPreventionExts().stream().map(PreventionExt::getId).toList();

        // The PreventionData list view resolves the external provider name this way.
        List<PreventionExt> providerName = preventionExtDao.findByPreventionIdAndKey(
                detached.getId(), ImmunizationProperty.providerName.name());

        assertThat(providerName).extracting(PreventionExt::getVal).containsExactly("External Clinic");
        assertThat(detached.getPreventionExts()).extracting(PreventionExt::getId)
                .containsExactlyElementsOf(extensionIds);
        detached.setPreventionExtendedProperties();
        assertThat(detached.getImmunizationProperty(ImmunizationProperty.providerName))
                .isEqualTo(providerName.get(0).getVal());
    }

    @Test
    @Tag("query")
    @DisplayName("owning clinical lists fetch complete metadata without duplicate preventions")
    void shouldInitializeImportedMetadata_forEveryOwningClinicalList() {
        for (List<Prevention> results : List.of(
                preventionDao.findNotDeletedByDemographicId(DEMOGRAPHIC),
                preventionDao.findByTypeAndDate(PREVENTION_TYPE, new Date(0), new Date(System.currentTimeMillis() + 86400000)),
                preventionDao.findByTypeAndDemoNo(PREVENTION_TYPE, DEMOGRAPHIC),
                preventionDao.findActiveByDemoId(DEMOGRAPHIC))) {
            assertThat(results).hasSize(1);
            Prevention detached = results.get(0);
            assertThat(Hibernate.isInitialized(detached.getPreventionExts())).isTrue();
            assertThat(detached.getPreventionExts()).hasSize(3);
            assertThat(detached.isCdsImported()).isTrue();
            detached.setPreventionExtendedProperties();
            assertThat(detached.getLotNo()).isEqualTo("LOT-001");
            assertThat(detached.getImmunizationProperty(ImmunizationProperty.providerName))
                    .isEqualTo("External Clinic");
        }
    }

    @Test
    @Tag("query")
    @DisplayName("owning clinical lists keep a stable prevention order behind the extension join")
    void shouldReturnPreventionsInStableOrder_forEveryOwningClinicalList() {
        Date sameDay = new Date();
        List<Integer> added = new java.util.ArrayList<>();
        transactions.executeWithoutResult(status -> {
            for (int i = 0; i < 3; i++) {
                Prevention prevention = new Prevention();
                prevention.setDemographicId(DEMOGRAPHIC);
                prevention.setPreventionType(PREVENTION_TYPE);
                prevention.setPreventionDate(sameDay);
                prevention.setProviderNo("-1");
                prevention.setCreatorProviderNo("999998");
                prevention.setDeleted(false);
                prevention.setRefused(false);
                preventionDao.persist(prevention);
                persistExt(prevention.getId(), ImmunizationProperty.lot.name(), "LOT-" + i);
                persistExt(prevention.getId(), "cdsDatePrecision", "FULL_DATE");
                added.add(prevention.getId());
            }
        });
        List<Integer> byId = preventionDao.findNotDeletedByDemographicId(DEMOGRAPHIC).stream()
                .map(Prevention::getId).toList();
        assertThat(byId).hasSize(4).isSorted().containsAll(added);
        for (List<Prevention> results : List.of(
                preventionDao.findByTypeAndDate(PREVENTION_TYPE, new Date(0), new Date(System.currentTimeMillis() + 86400000)),
                preventionDao.findByTypeAndDemoNo(PREVENTION_TYPE, DEMOGRAPHIC),
                preventionDao.findActiveByDemoId(DEMOGRAPHIC))) {
            // Same type, so the date then the identifier decide: the three same-day additions
            // keep their identifier order and no prevention appears twice.
            List<Integer> ids = results.stream().map(Prevention::getId).toList();
            assertThat(ids).doesNotHaveDuplicates().hasSize(4);
            assertThat(ids.stream().filter(added::contains).toList()).isSorted();
        }
    }

    private void persistExt(Integer preventionId, String key, String value) {
        PreventionExt ext = new PreventionExt();
        ext.setPreventionId(preventionId);
        ext.setKeyval(key);
        ext.setVal(value);
        preventionExtDao.persist(ext);
    }
}
