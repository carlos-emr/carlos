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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.on.dto.PremiumRow;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import java.sql.Date;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link CtlBillingServicePremiumDao} covering full method coverage
 * matching the legacy {@code CtlBillingServicePremiumDaoTest}.
 *
 * <p>Tests cover persist (create) and findByServiceCode operations.</p>
 *
 * @since 2026-03-07
 * @see CtlBillingServicePremiumDao
 */
@DisplayName("CtlBillingServicePremium Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class CtlBillingServicePremiumDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private CtlBillingServicePremiumDao dao;

    @Autowired
    private BillingServiceDao billingServiceDao;

    @jakarta.persistence.PersistenceContext(unitName = "entityManagerFactory")
    private jakarta.persistence.EntityManager entityManager;

    @Test
    @Tag("create")
    @DisplayName("should persist entity and assign generated ID")
    void shouldPersistEntity_withGeneratedId() throws Exception {
        CtlBillingServicePremium entity = new CtlBillingServicePremium();
        EntityDataGenerator.generateTestDataForModelClass(entity);
        dao.persist(entity);

        assertThat(entity.getId()).isPositive();
    }

    @Test
    @Tag("read")
    @DisplayName("should return premiums matching service code")
    void shouldReturnMatchingPremiums_whenSearchingByServiceCode() throws Exception {
        String serviceCode1 = "alpha";
        String serviceCode2 = "bravo";

        CtlBillingServicePremium cBSP1 = new CtlBillingServicePremium();
        EntityDataGenerator.generateTestDataForModelClass(cBSP1);
        cBSP1.setServiceCode(serviceCode1);
        dao.persist(cBSP1);

        CtlBillingServicePremium cBSP2 = new CtlBillingServicePremium();
        EntityDataGenerator.generateTestDataForModelClass(cBSP2);
        cBSP2.setServiceCode(serviceCode1);
        dao.persist(cBSP2);

        CtlBillingServicePremium cBSP3 = new CtlBillingServicePremium();
        EntityDataGenerator.generateTestDataForModelClass(cBSP3);
        cBSP3.setServiceCode(serviceCode2);
        dao.persist(cBSP3);

        CtlBillingServicePremium cBSP4 = new CtlBillingServicePremium();
        EntityDataGenerator.generateTestDataForModelClass(cBSP4);
        cBSP4.setServiceCode(serviceCode1);
        dao.persist(cBSP4);

        List<CtlBillingServicePremium> expectedResult = Arrays.asList(cBSP1, cBSP2, cBSP4);
        List<CtlBillingServicePremium> result = dao.findByServiceCode(serviceCode1);

        assertThat(result).hasSameSizeAs(expectedResult);
        assertThat(result).containsExactlyElementsOf(expectedResult);
    }

    @Test
    @Tag("read")
    @DisplayName("should order by code then newest fee date when searching premium")
    void shouldOrderByCodeThenNewestFeeDate_whenSearchingPremium() throws Exception {
        persistFee("Z900A", "Older", "2025-01-01");
        persistFee("Z900A", "Newer", "2026-01-01");
        persistFee("Z800A", "Other code", "2026-01-01");
        persistPremium("Z900A", "A");
        persistPremium("Z800A", "A");

        List<PremiumRow> rows = dao.search_ctlpremium("A");

        assertThat(rows).extracting(PremiumRow::serviceCode, PremiumRow::description)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Z800A", "Other code"),
                        org.assertj.core.groups.Tuple.tuple("Z900A", "Newer"),
                        org.assertj.core.groups.Tuple.tuple("Z900A", "Older"));
    }

    @Test
    @Tag("delete")
    @DisplayName("should find and remove an active premium that has no fee row")
    void shouldRemovePremium_whenItHasNoFeeRow() throws Exception {
        persistPremium("Z700A", "A");

        assertThat(dao.search_ctlpremium("A"))
                .as("the join query does not return a code without a fee row")
                .extracting(PremiumRow::serviceCode).doesNotContain("Z700A");
        List<CtlBillingServicePremium> active = dao.findByStatus("A");
        assertThat(active).extracting(CtlBillingServicePremium::getServiceCode).contains("Z700A");

        // The same lookup the delete action's service uses: by service code, no fee row needed.
        for (CtlBillingServicePremium p : dao.findByServiceCode("Z700A")) {
            dao.remove(p.getId());
        }
        entityManager.flush();

        assertThat(dao.findByServiceCode("Z700A")).isEmpty();
        assertThat(dao.findByStatus("A")).extracting(CtlBillingServicePremium::getServiceCode)
                .doesNotContain("Z700A");
    }

    private void persistFee(String code, String description, String date) throws Exception {
        BillingService bs = new BillingService();
        EntityDataGenerator.generateTestDataForModelClass(bs);
        bs.setServiceCode(code);
        bs.setDescription(description);
        bs.setBillingserviceDate(Date.valueOf(date));
        billingServiceDao.persist(bs);
    }

    private void persistPremium(String code, String status) throws Exception {
        CtlBillingServicePremium p = new CtlBillingServicePremium();
        EntityDataGenerator.generateTestDataForModelClass(p);
        p.setServiceCode(code);
        p.setStatus(status);
        dao.persist(p);
    }
}
