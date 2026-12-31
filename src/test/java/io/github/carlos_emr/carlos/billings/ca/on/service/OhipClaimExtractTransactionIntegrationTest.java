/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The claims of one file are marked as billed together or not at all, with real commits. */
@Tag("integration")
@Tag("billing")
@DisplayName("Marking the claims of an OHIP file (database)")
@ContextConfiguration(inheritLocations = false, locations = "classpath:test-bc-billing-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OhipClaimExtractTransactionIntegrationTest extends CarlosTestBase {

    private static final String OHIP_NUMBER = "987653";
    private static final String PROVIDER = "876543";

    @Autowired private BillingDao bills;
    @Autowired private BillingDetailDao items;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private DataSource dataSource;

    private JdbcTemplate committed;

    @BeforeEach
    void openTheDatabase() {
        committed = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void removeTheClaims() {
        committed.update("DELETE FROM billing WHERE provider_ohip_no=?", OHIP_NUMBER);
    }

    private void storeClaim(String provider) {
        committed.update("""
                INSERT INTO billing (provider_no, provider_ohip_no, billing_date, visitdate, visittype, dob, hin,
                                     demographic_name, clinic_ref_code, content, status, clinic_no, demographic_no)
                VALUES (?, ?, '2025-04-03', '2025-04-03', '00', '19700101', '9999999999', 'FAKE claim', '', '', 'O', 0, 987653)
                """, provider, OHIP_NUMBER);
    }

    private List<String> statuses() {
        return committed.queryForList("SELECT status FROM billing WHERE provider_ohip_no=? ORDER BY billing_no",
                String.class, OHIP_NUMBER);
    }

    /** The service as Spring hands it out, with its transactions, for a file of the provider. */
    private OhipClaimExtractService extract(BillingDetailDao details) {
        OhipClaimExtractService service = new OhipClaimExtractService(bills, details);
        service.setProviderNo(OHIP_NUMBER);
        service.setBatchCount("1");
        service.setOhipVer("V03");
        service.setOhipCenter("4");
        service.setGroupNo("0000");
        service.setSpecialty("00");
        ProxyFactory factory = new ProxyFactory(service);
        factory.setProxyTargetClass(true);
        TransactionInterceptor advice = new TransactionInterceptor();
        advice.setTransactionManager(transactions);
        advice.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        factory.addAdvice(advice);
        return (OhipClaimExtractService) factory.getProxy();
    }

    private void runExtract(OhipClaimExtractService service, boolean restricted) {
        if (restricted) {
            service.dbQueryForProvider(PROVIDER);
        } else {
            service.dbQuery();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldMarkOnlySelectedClaims_whenAllCanBeRead(boolean restricted) {
        storeClaim(PROVIDER);
        storeClaim(PROVIDER);
        storeClaim("876544");

        runExtract(extract(items), restricted);

        assertThat(statuses()).containsExactly("B", "B", restricted ? "O" : "B");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldLeaveEveryClaimOpen_whenTheSecondReadFails(boolean restricted) {
        storeClaim(PROVIDER);
        storeClaim(PROVIDER);
        // Fail on the second read regardless of the database's choice of row order.
        BillingDetailDao details = mock(BillingDetailDao.class);
        IllegalStateException failure = new IllegalStateException("FAKE detail read failure");
        when(details.findByBillingNoAndStatus(anyInt(), eq("O"))).thenReturn(List.of()).thenThrow(failure);
        OhipClaimExtractService service = extract(details);

        assertThatThrownBy(() -> runExtract(service, restricted))
                .isInstanceOf(BillingDataLoadException.class)
                .hasCause(failure);

        assertThat(statuses()).containsExactly("O", "O");
    }
}
