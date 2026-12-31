/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A prevention, its details and the record that it replaces are stored together or not at all. */
@DisplayName("Storing a prevention")
@Tag("integration")
@Tag("prevention")
@Tag("update")
@Isolated("PreventionData retains static DAO references")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PreventionRecordServiceIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 89_004_177;

    @Autowired
    @Qualifier("preventionDao")
    private PreventionDao preventions;
    @Autowired
    private PreventionExtDao details;
    @Autowired
    private PartialDateDao partialDates;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;

    private final Map<String, Object> originals = new HashMap<>();
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final List<Boolean> started = new ArrayList<>();
    private PreventionRecordService service;

    @BeforeEach
    void setUp() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        // PreventionData keeps the DAOs of the context that loaded it.
        replace("preventionDao", preventions);
        replace("preventionExtDao", details);
        replace("partialDateDao", partialDates);
        ProxyFactory proxy = new ProxyFactory(new PreventionRecordService(mock(SecurityInfoManager.class),
                mock(DemographicDao.class), preventions, mock(WorkFlowDao.class), mock(CanadianVaccineCatalogueManager.class)));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        service = (PreventionRecordService) proxy.getProxy();
    }

    private void replace(String field, Object dao) {
        originals.putIfAbsent(field, ReflectionTestUtils.getField(PreventionData.class, field));
        ReflectionTestUtils.setField(PreventionData.class, field, dao);
    }

    @AfterEach
    void removeThePreventions() {
        try {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                for (Integer id : stored()) {
                    entities.createQuery("delete from PreventionExt e where e.preventionId = :id").setParameter("id", id).executeUpdate();
                    entities.createQuery("delete from PartialDate p where p.tableName = :table and p.tableId = :id")
                            .setParameter("table", PartialDate.PREVENTION).setParameter("id", id).executeUpdate();
                    entities.createQuery("delete from Prevention p where p.id = :id").setParameter("id", id).executeUpdate();
                }
            });
        } finally {
            originals.forEach((field, dao) -> ReflectionTestUtils.setField(PreventionData.class, field, dao));
        }
    }

    private List<Integer> stored() {
        return entities.createQuery("select p.id from Prevention p where p.demographicId = :patient order by p.id", Integer.class)
                .setParameter("patient", PATIENT).getResultList();
    }

    private boolean isDeleted(Integer id) {
        return entities.createQuery("select p.deleted from Prevention p where p.id = :id", Character.class)
                .setParameter("id", id).getSingleResult() == '1';
    }

    private static PreventionCommand flu(Integer record, String comment) {
        return new PreventionCommand(String.valueOf(PATIENT), record == null ? null : record.toString(), "Flu", "2026-09",
                "999998", null, "given", null, false, null, null, null, Map.of("comments", comment, "lot", "FAKE-LOT"));
    }

    private Integer save(PreventionCommand command) {
        return service.save(user, command, () -> started.add(true));
    }

    @Test
    void shouldReplaceTheRecord_andNameTheOldOne() {
        Integer first = save(flu(null, "FAKE first"));

        Integer second = save(flu(first, "FAKE second"));

        assertThat(stored()).containsExactly(first, second);
        assertThat(isDeleted(first)).isTrue();
        assertThat(isDeleted(second)).isFalse();
        assertThat(PreventionData.getPreventionKeyValues(second.toString()))
                .isEqualTo(Map.of("comments", "FAKE second", "lot", "FAKE-LOT", "previousId", first.toString()));
        assertThat(started).hasSize(2);
    }

    @Test
    void shouldKeepTheOldRecord_whenADetailOfTheNewOneCannotBeStored() {
        Integer first = save(flu(null, "FAKE first"));
        PreventionExtDao failing = mock(PreventionExtDao.class);
        doAnswer(call -> {
            PreventionExt detail = call.getArgument(0);
            if ("previousId".equals(detail.getkeyval())) {
                throw new DataAccessResourceFailureException("no connection");
            }
            details.persist(detail);
            return null;
        }).when(failing).persist(any());
        replace("preventionExtDao", failing);

        assertThatThrownBy(() -> save(flu(first, "FAKE second"))).isInstanceOf(DataAccessResourceFailureException.class);

        assertThat(stored()).containsExactly(first);
        assertThat(isDeleted(first)).isFalse();
        assertThat(entities.createQuery("select count(e) from PreventionExt e where e.val = 'FAKE second'", Long.class)
                .getSingleResult()).isZero();
    }

    @Test
    void shouldRefuseTheSecondChange_whenTheRecordWasReplacedMeanwhile() {
        Integer first = save(flu(null, "FAKE first"));
        Integer second = save(flu(first, "FAKE second"));

        assertThatThrownBy(() -> save(flu(first, "FAKE third"))).isInstanceOf(IllegalArgumentException.class);

        assertThat(stored()).containsExactly(first, second);
        assertThat(isDeleted(second)).isFalse();
    }

    @Test
    void shouldReadTheRecordAsItIsStored_whenItIsLocked() {
        Integer id = save(flu(null, "FAKE first"));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            Prevention read = preventions.find(id);
            assertThat(read.isDeleted()).isFalse();
            // Like the change of another user that this transaction has not read.
            entities.createQuery("update Prevention p set p.deleted = '1' where p.id = :id").setParameter("id", id).executeUpdate();

            assertThat(preventions.findForUpdate(id).isDeleted()).isTrue();
        });
    }

    @Test
    void shouldDeleteTheRecord_andKeepItsDetails() {
        Integer id = save(flu(null, "FAKE first"));

        service.delete(user, flu(id, "ignored"), () -> started.add(true));

        assertThat(isDeleted(id)).isTrue();
        assertThat(PreventionData.getPreventionKeyValues(id.toString())).containsEntry("comments", "FAKE first");
    }
}
