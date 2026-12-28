/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import java.time.LocalDateTime;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Runs the updates that act on a stored referral against a real table. */
@Tag("integration")
@Tag("dao")
@DisplayName("eReferral request DAO")
class EReferralRequestDaoIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2027, 1, 4, 9, 30);

    private SessionFactory factory;
    private Session session;
    private EReferralRequestDao dao;

    @BeforeEach
    void setUp() {
        factory = new Configuration().addAnnotatedClass(EReferralRequest.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:ereferralRequest;MODE=MySQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
        session = factory.openSession();
        session.beginTransaction();
        dao = new EReferralRequestDao();
        ReflectionTestUtils.setField(dao, "entityManager", session);
    }

    @AfterEach
    void tearDown() {
        session.getTransaction().rollback();
        session.close();
        factory.close();
    }

    @Test
    void shouldConvertOnce_evenWhenConsultIsCompleted() {
        store("fake-sr-consult", EReferralRequest.WORKFLOW_ECONSULT, "completed", false);

        assertThat(dao.convertToReferralIfActive("fake-sr-consult", "999998", NOW)).isEqualTo(1);
        assertThat(dao.convertToReferralIfActive("fake-sr-consult", "999998", NOW)).isZero();

        session.clear();
        EReferralRequest converted = dao.findByFhirServiceRequestId("fake-sr-consult").orElseThrow();
        assertThat(converted.getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);
        assertThat(converted.getStatus()).isEqualTo("completed");
    }

    @Test
    void shouldConvertNothing_whenRowIsReferralOrRevoked() {
        store("fake-sr-referral", EReferralRequest.WORKFLOW_EREFERRAL, "active", false);
        store("fake-sr-revoked", EReferralRequest.WORKFLOW_ECONSULT, "REVOKED", true);

        assertThat(dao.convertToReferralIfActive("fake-sr-referral", "999998", NOW)).isZero();
        assertThat(dao.convertToReferralIfActive("fake-sr-revoked", "999998", NOW)).isZero();
    }

    @Test
    void shouldEraseStoredMessageAndAppointments_whenReferralIsRevoked() {
        EReferralRequest row = store("fake-sr-erase", EReferralRequest.WORKFLOW_EREFERRAL, "active", false);
        row.setPayloadJson("{\"id\":\"FAKE\"}");
        row.setAppointmentsJson("[]");
        session.flush();

        dao.erasePayloadOnRevocation(row.getId(), NOW, "999998");

        session.clear();
        EReferralRequest erased = dao.findByFhirServiceRequestId("fake-sr-erase").orElseThrow();
        assertThat(erased.isRevoked()).isTrue();
        assertThat(erased.getPayloadJson()).isNull();
        assertThat(erased.getAppointmentsJson()).isNull();
    }

    @Test
    void shouldKeepAppointmentsOfOtherMessage_whenStatusIsWrittenLater() {
        EReferralRequest row = store("fake-sr-both", EReferralRequest.WORKFLOW_EREFERRAL, "active", false);
        session.createMutationQuery("UPDATE EReferralRequest r SET r.appointmentsJson = '[]'").executeUpdate();

        row.setTaskStatus("accepted");
        session.flush();

        session.clear();
        EReferralRequest stored = dao.findByFhirServiceRequestId("fake-sr-both").orElseThrow();
        assertThat(stored.getTaskStatus()).isEqualTo("accepted");
        assertThat(stored.getAppointmentsJson()).isEqualTo("[]");
    }

    private EReferralRequest store(String srId, String workflowKind, String status, boolean revoked) {
        EReferralRequest row = new EReferralRequest();
        row.setFhirServiceRequestId(srId);
        row.setDemographicNo(1001);
        row.setProviderNo("999998");
        row.setWorkflowKind(workflowKind);
        row.setStatus(status);
        row.setRevoked(revoked);
        row.setCreatedAt(NOW);
        row.setLastUpdateDate(NOW);
        dao.persist(row);
        session.flush();
        return row;
    }
}
