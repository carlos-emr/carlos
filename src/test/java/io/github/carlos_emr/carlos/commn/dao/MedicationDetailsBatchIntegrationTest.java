/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Count statements in a private Hibernate session so other tests cannot affect the counts. */
@Tag("integration")
@Tag("dao")
class MedicationDetailsBatchIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    void shouldPreserveIncompleteInput_whenApplyingLoadedPrecision() {
        PartialDateDao dates = new PartialDateDaoImpl();
        assertThat(dates.getDatePartial((String) null, PartialDate.YEARONLY)).isNull();
        assertThat(dates.getDatePartial("2032-02", PartialDate.YEARONLY)).isEqualTo("2032-02");
        assertThat(dates.getDatePartial("2032-02-09", PartialDate.YEARMONTH)).isEqualTo("2032-02");
    }

    @Test
    void shouldReadEachTableOncePerBatch_whenLoadingMedicationDetails() {
        List<String> sql = new ArrayList<>();
        try (Session session = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class)
                .withOptions().statementInspector((StatementInspector) statement -> {
                    sql.add(statement);
                    return statement;
                }).openSession()) {
            PartialDateDaoImpl dates = new PartialDateDaoImpl();
            DrugReasonDaoImpl reasons = new DrugReasonDaoImpl();
            ReflectionTestUtils.setField(dates, "entityManager", session);
            ReflectionTestUtils.setField(reasons, "entityManager", session);
            session.beginTransaction();
            try {
                session.persist(new PartialDate(PartialDate.DRUGS, 9001, PartialDate.DRUGS_STARTDATE, PartialDate.YEARONLY));
                session.persist(new PartialDate(PartialDate.DRUGS, 9001, PartialDate.DRUGS_STARTDATE, null));
                session.persist(new PartialDate(PartialDate.DRUGS, 10001, PartialDate.DRUGS_STARTDATE, PartialDate.YEARMONTH));
                session.persist(reason(9001, "Z", false));
                session.persist(reason(9001, "archived", true));
                session.persist(reason(10001, "last", false));
                session.persist(reason(9001, "A", false));
                session.flush();
                session.clear();
                sql.clear();

                assertThat(dates.findFormatsByTableFieldAndIds(PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, List.of())).isEmpty();
                assertThat(reasons.findActiveReasonsByDrugIds(null)).isEmpty();
                assertThat(reasons.findActiveReasonsByDrugIds(List.of())).isEmpty();
                assertThat(sql).isEmpty();

                for (int size : List.of(49, 500, 1001)) {
                    List<Integer> ids = new ArrayList<>(IntStream.range(9001, 9001 + size).boxed().toList());
                    ids.addAll(Arrays.asList(null, 9001));
                    int batches = size == 1001 ? 3 : 1;
                    sql.clear();
                    var formats = dates.findFormatsByTableFieldAndIds(PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, ids);
                    assertThat(sql).hasSize(batches);
                    assertThat(formats).containsEntry(9001, null);
                    sql.clear();
                    var active = reasons.findActiveReasonsByDrugIds(ids);
                    assertThat(sql).hasSize(batches);
                    assertThat(active.get(9001)).extracting(DrugReason::getCode).containsExactly("Z", "A");
                    if (size == 1001) {
                        assertThat(formats).containsEntry(10001, PartialDate.YEARMONTH);
                        assertThat(active.get(10001)).extracting(DrugReason::getCode).containsExactly("last");
                    } else {
                        assertThat(active).containsOnlyKeys(9001);
                    }
                }
            } finally {
                session.getTransaction().rollback();
            }
        }
    }

    private static DrugReason reason(int drugId, String code, boolean archived) {
        DrugReason reason = new DrugReason();
        reason.setDrugId(drugId);
        reason.setDemographicNo(41);
        reason.setProviderNo("990001");
        reason.setPrimaryReasonFlag(false);
        reason.setCode(code);
        reason.setArchivedFlag(archived);
        return reason;
    }
}
