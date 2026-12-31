/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.time.LocalDate;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

@Tag("integration")
@Tag("billing")
class BcFeeImportServiceIntegrationTest extends CarlosTestBase {
    @Autowired private BillingServiceDao fees;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager database;

    @Test
    void shouldKeepOneNewPriceAndTheOriginalHistory_whenImportingAnExistingCodeTwice() {
        if (database.find(SecObjectName.class, "_admin.billing") == null) {
            SecObjectName lock = new SecObjectName();
            lock.setId("_admin.billing");
            database.persist(lock);
        }
        LocalDate today = LocalDate.now();
        BillingService history = BillingCodeData.newCode("T7952", "FAKE clinic", "10.00", Date.valueOf(today.minusDays(1)));
        history.setGstFlag(true);
        fees.persist(history);
        database.flush();
        database.clear();

        BcFeeImportService importer = new BcFeeImportService(fees);
        importer.importFees(new String[]{"T795220.00   FAKE first"});
        database.flush();
        database.clear();
        Integer firstId = new BcFeeResolver(fees).feeOn("T7952", today).orElseThrow().getId();
        assertThat(firstId).isNotEqualTo(history.getId());

        importer.importFees(new String[]{"T795225.00   FAKE second"});
        database.flush();
        database.clear();
        assertThat(fees.findByServiceCode("T7952")).extracting(BillingService::getId)
                .containsExactly(firstId, history.getId());
        BcFeeResolver resolver = new BcFeeResolver(fees);
        assertThat(resolver.feeOn("T7952", today.minusDays(1)).orElseThrow().getValue()).isEqualTo("10.00");
        BillingService current = resolver.feeOn("T7952", today).orElseThrow();
        assertThat(current.getValue()).isEqualTo("25.00");
        assertThat(current.getGstFlag()).isTrue();
        assertThat(current.getDescription()).isEqualTo("FAKE clinic");
    }
}
