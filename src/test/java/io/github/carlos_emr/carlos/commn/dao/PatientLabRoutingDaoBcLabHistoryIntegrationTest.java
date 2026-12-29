/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obr;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obx;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The history of one test for a patient's legacy BC (BCP) labs, as the lab value and graph pages
 * read it through {@link PatientLabRoutingDao#findHl7InfoForRoutingsAndTests}.
 *
 * <p>The query joined an order (OBR) to a result (OBX) on the two rows' own ids instead of the
 * result's order id. A patient's results were then left out, and another patient's result was
 * shown in their place whenever its result id equalled the first patient's order id. The fixture
 * builds exactly that collision with fixed, synthetic ids; the transaction rolls it back.
 */
@Tag("integration")
@Tag("dao")
@Tag("lab")
@Tag("read")
@DisplayName("PatientLabRoutingDao BC legacy lab history")
class PatientLabRoutingDaoBcLabHistoryIntegrationTest extends CarlosTestBase {

    private static final int PATIENT_A = 50101;
    private static final int PATIENT_B = 50102;
    private static final int MESSAGE_A = 7001;
    private static final int MESSAGE_B = 7002;
    private static final int PID_A = 960201;
    private static final int PID_B = 960202;
    private static final int FIRST_ORDER_A = 960301;
    private static final int SECOND_ORDER_A = 960302;
    private static final int ORDER_B = 960303;
    private static final int FIRST_RESULT_A = 960511;
    private static final int SECOND_RESULT_A = 960512;
    /** Patient B's result id equals patient A's first order id: the collision the wrong join matched. */
    private static final int RESULT_B = FIRST_ORDER_A;
    private static final String TEST = "FAKE-HGB";

    @Autowired
    private PatientLabRoutingDao patientLabRoutingDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @BeforeEach
    void storeTwoPatientsLabs() {
        route(PATIENT_A, MESSAGE_A);
        route(PATIENT_B, MESSAGE_B);

        message(960101, MESSAGE_A, PID_A, 960401, "FAKE-A1-1");
        order(FIRST_ORDER_A, PID_A, "2026-01-10 08:00:00");
        order(SECOND_ORDER_A, PID_A, "2026-02-10 08:00:00");
        result(FIRST_RESULT_A, FIRST_ORDER_A, "141");
        result(SECOND_RESULT_A, SECOND_ORDER_A, "139");

        message(960102, MESSAGE_B, PID_B, 960402, "FAKE-B1-1");
        order(ORDER_B, PID_B, "2026-03-10 08:00:00");
        result(RESULT_B, ORDER_B, "99");

        entityManager.flush();
    }

    @Test
    @DisplayName("should list each patient's own results of the test, matched to their own orders")
    void shouldListOwnResults_byResultOrderId() {
        List<Object[]> patientA = patientLabRoutingDao.findHl7InfoForRoutingsAndTests(PATIENT_A, "BCP", TEST);
        List<Object[]> patientB = patientLabRoutingDao.findHl7InfoForRoutingsAndTests(PATIENT_B, "BCP", TEST);

        assertThat(patientA).extracting(row -> ((Hl7Obx) row[4]).getId())
                .containsExactly(FIRST_RESULT_A, SECOND_RESULT_A);
        assertThat(patientA).extracting(row -> ((Hl7Obx) row[4]).getObservationResults())
                .containsExactly("141", "139");
        assertThat(patientA).allSatisfy(row -> {
            assertThat(((Hl7Obx) row[4]).getObrId()).isEqualTo(((Hl7Obr) row[3]).getId());
            assertThat(((Hl7Pid) row[2]).getId()).isEqualTo(PID_A);
        });
        assertThat(patientB).extracting(row -> ((Hl7Obx) row[4]).getId()).containsExactly(RESULT_B);
        assertThat(patientB).extracting(row -> ((Hl7Obr) row[3]).getId()).containsExactly(ORDER_B);
    }

    @Test
    @DisplayName("should join obr.pidId to pid.id when listing unique Excelleris test names (#6912)")
    void shouldListUniqueExcellerisTestNames_whenObrIdDiffersFromPidId() {
        List<Object[]> testsA = patientLabRoutingDao.findUniqueTestNamesForPatientExcelleris(PATIENT_A, "BCP");
        assertThat(testsA).isNotEmpty();
        assertThat(testsA).anySatisfy(row -> assertThat(row[1]).isEqualTo(TEST));
    }

    private void route(int demographicNo, int messageId) {
        PatientLabRouting routing = new PatientLabRouting();
        routing.setDemographicNo(demographicNo);
        routing.setLabNo(messageId);
        routing.setLabType("BCP");
        routing.setCreated(new Date());
        patientLabRoutingDao.persist(routing);
    }

    /** One message header, its patient segment and its common order segment. */
    private void message(int mshId, int messageId, int pidId, int orcId, String fillerOrderNumber) {
        insert("INSERT INTO hl7_msh (msh_id, message_id) VALUES (?1, ?2)", mshId, messageId);
        insert("INSERT INTO hl7_pid (pid_id, message_id, set_id) VALUES (?1, ?2, ?3)", pidId, messageId, "1");
        insert("INSERT INTO hl7_orc (orc_id, pid_id, filler_order_number) VALUES (?1, ?2, ?3)",
                orcId, pidId, fillerOrderNumber);
    }

    private void order(int obrId, int pidId, String observed) {
        insert("INSERT INTO hl7_obr (obr_id, pid_id, observation_date_time) VALUES (?1, ?2, ?3)",
                obrId, pidId, Timestamp.valueOf(observed));
    }

    private void result(int obxId, int obrId, String value) {
        insert("INSERT INTO hl7_obx (obx_id, obr_id, observation_identifier, observation_results) VALUES (?1, ?2, ?3, ?4)",
                obxId, obrId, TEST, value);
    }

    private void insert(String sql, Object... values) {
        var statement = entityManager.createNativeQuery(sql);
        for (int i = 0; i < values.length; i++) {
            statement.setParameter(i + 1, values[i]);
        }
        assertThat(statement.executeUpdate()).isEqualTo(1);
    }
}
