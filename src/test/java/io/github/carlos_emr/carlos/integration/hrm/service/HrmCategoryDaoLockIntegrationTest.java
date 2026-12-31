/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.hrm.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The table of the mappings has no unique key, so two administrators who save the same one at the same time must follow
 * each other. Both commit for real, so the rows are deleted at the end. The class has "Dao" in its name because GitHub
 * runs such tests against MariaDB as well, whose locks and snapshots differ from those of H2.
 */
@Tag("integration")
@Tag("hrm")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class HrmCategoryDaoLockIntegrationTest extends CarlosTestBase {

    private static final String HOSPITAL = "FAKE-TWICE";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;
    @Autowired private PlatformTransactionManager transactions;

    private final HRMCategoryDao categories = new HRMCategoryDao();
    private final HrmFacilitySubClassRuleRepository mappings = new HrmFacilitySubClassRuleRepository();
    private HrmCategoryService service;
    private TransactionTemplate tx;
    private Integer category;

    @BeforeEach
    void storeACategory() {
        for (Object dao : List.of(categories, mappings)) {
            applicationContext.getAutowireCapableBeanFactory().autowireBean(dao);
        }
        service = new HrmCategoryService(categories, mappings);
        tx = new TransactionTemplate(transactions);
        category = tx.execute(_ -> {
            HRMCategory stored = new HRMCategory();
            stored.setCategoryName("FAKE Imaging");
            stored.setSendingFacilityId(HOSPITAL);
            categories.persist(stored);
            return stored.getId();
        });
    }

    @AfterEach
    void deleteTheRows() {
        tx.executeWithoutResult(_ -> {
            em.createQuery("DELETE FROM HrmFacilitySubClassRule m WHERE m.sendingFacilityId = :hospital")
                    .setParameter("hospital", HOSPITAL).executeUpdate();
            em.createQuery("DELETE FROM HRMCategory c WHERE c.sendingFacilityId = :hospital")
                    .setParameter("hospital", HOSPITAL).executeUpdate();
            em.createQuery("DELETE FROM OscarLog l WHERE l.data = 'hrm.subclass.mapping.save'").executeUpdate();
        });
    }

    @Test
    void shouldKeepOneMapping_whenTwoAdministratorsSaveItAtTheSameTime() throws Exception {
        Future<Boolean> second;
        try (ExecutorService colleague = Executors.newSingleThreadExecutor()) {
            second = tx.execute(_ -> {
                service.saveMapping(user(), mapping(), category);
                Future<Boolean> other = colleague.submit(() ->
                        tx.execute(_ -> service.saveMapping(user(), mapping(), category)));
                giveTimeTo(other);
                return other;
            });
        }

        assertThat(second.get()).isTrue();
        List<HrmFacilitySubClassRule> stored = tx.execute(_ -> mappings.findAllOrdered());
        assertThat(stored).filteredOn(mapping -> HOSPITAL.equals(mapping.getSendingFacilityId())).hasSize(1);
    }

    /** Lets the other one finish if nothing holds it back. */
    private static void giveTimeTo(Future<Boolean> other) {
        try {
            other.get(500, TimeUnit.MILLISECONDS);
        } catch (TimeoutException _) {
            // It waits for this transaction.
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static HrmFacilitySubClassRule mapping() {
        HrmFacilitySubClassRule mapping = new HrmFacilitySubClassRule();
        mapping.setClassName("Diagnostic Imaging Report");
        mapping.setSubClassName("CT");
        mapping.setSendingFacilityId(HOSPITAL);
        mapping.setSubClassMnemonic("CT1");
        return mapping;
    }

    private static LoggedInInfo user() {
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("999998"));
        return user;
    }
}
