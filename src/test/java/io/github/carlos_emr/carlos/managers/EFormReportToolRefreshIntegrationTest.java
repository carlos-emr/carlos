/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormReportToolDao;
import io.github.carlos_emr.carlos.commn.model.EFormReportTool;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("integration")
@Tag("manager")
class EFormReportToolRefreshIntegrationTest extends CarlosTestBase {
    @PersistenceContext private EntityManager em;
    @Autowired private EFormReportToolDao reports;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldKeepOneLatestPerPatientAndPreserveAllRows_whenRefreshFailsAfterDelete() {
        var tx = new TransactionTemplate(transactions);
        String table = "ERT_test" + String.format(java.util.Locale.ROOT, "%08o",
                java.util.concurrent.ThreadLocalRandom.current().nextInt(1 << 24));
        var report = new EFormReportTool();
        report.setName("test");
        report.setEformId(42);
        report.setTableName(table);
        var security = mock(SecurityInfoManager.class);
        var actor = new LoggedInInfo();
        when(security.hasPrivilege(actor, "_admin.eformreporttool", "w", null)).thenReturn(true);
        var data = mock(EFormDataDao.class);
        when(data.findMetaFieldsByFormId(42)).thenThrow(new IllegalStateException("unavailable"));
        var target = new EFormReportToolManagerImpl();
        ReflectionTestUtils.setField(target, "securityInfoManager", security);
        ReflectionTestUtils.setField(target, "eformReportToolDao", reports);
        ReflectionTestUtils.setField(target, "eformDataDao", data);
        var proxy = new ProxyFactory(target);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        var service = (EFormReportToolManager) proxy.getProxy();

        tx.executeWithoutResult(status -> em.createNativeQuery("create table " + table
                + " (id int primary key, fdid int, demographicNo int, dateFormCreated date, eft_latest int)").executeUpdate());
        try {
            tx.executeWithoutResult(status -> {
                reports.persist(report);
                em.createNativeQuery("insert into " + table + " values (1, 1, 101, '2026-01-01', 1),"
                        + " (2, 2, 101, '2026-01-01', 0), (3, 3, 102, '2026-01-01', 1),"
                        + " (4, 3, 102, '2026-01-01', 0), (5, 4, 102, '2025-12-31', 1)").executeUpdate();
            });
            service.markLatest(actor, report.getId());
            service.markLatest(actor, report.getId());
            assertThatThrownBy(() -> service.populateReportTable(actor, report.getId()))
                    .isInstanceOf(IllegalStateException.class).hasMessage("unavailable");
            tx.executeWithoutResult(status -> {
                List<?> rows = em.createNativeQuery("select eft_latest from " + table + " r order by r.id").getResultList();
                assertThat(rows).isEqualTo(List.of(0, 1, 0, 1, 0));
                assertThat(reports.find(report.getId()).isLatestMarked()).isTrue();
            });
        } finally {
            tx.executeWithoutResult(status -> {
                if (report.getId() != null) reports.remove(report.getId());
            });
            tx.executeWithoutResult(status -> em.createNativeQuery("drop table " + table).executeUpdate());
        }
    }
}
