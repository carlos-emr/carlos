/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** The performer's answer "needs to be seen" shares the table of the messages without being one of them. */
@Tag("integration")
@Tag("dao")
@DisplayName("eReferral communication DAO")
class EReferralCommunicationDaoIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2027, 1, 4, 9, 30);

    private SessionFactory factory;
    private Session session;
    private EReferralCommunicationDao dao;

    @BeforeEach
    void setUp() {
        factory = new Configuration().addAnnotatedClass(EReferralCommunication.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:ereferralCommunication;MODE=MySQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
        session = factory.openSession();
        session.beginTransaction();
        dao = new EReferralCommunicationDao();
        ReflectionTestUtils.setField(dao, "entityManager", session);
    }

    @AfterEach
    void tearDown() {
        session.getTransaction().rollback();
        session.close();
        factory.close();
    }

    @Test
    void shouldKeepLatestAnswer_perReferral() {
        dao.saveNeedsToBeSeen(1L, true, NOW, null, "999998", NOW);
        dao.saveNeedsToBeSeen(2L, true, NOW, null, "999998", NOW);
        dao.saveNeedsToBeSeen(2L, false, NOW.plusDays(1), null, "999998", NOW.plusDays(1));

        assertThat(dao.findNeedsToBeSeen(List.of(1L, 2L, 3L))).isEqualTo(Set.of(1L));
        assertThat(dao.findNeedsToBeSeen(List.of())).isEmpty();
        assertThat(storedRows()).hasSize(2);
    }

    @Test
    void shouldReplaceBothAnswers_whenTwoWereStoredAtTheSameMoment() {
        dao.saveNeedsToBeSeen(1L, true, NOW, null, "999998", NOW);
        EReferralCommunication second = message("fake-second-answer");
        second.setSenderRole(storedRows().getFirst().getSenderRole());
        second.setMessageText("true");
        dao.persist(second);

        dao.saveNeedsToBeSeen(1L, false, NOW.plusDays(1), null, "999998", NOW.plusDays(1));

        assertThat(dao.findNeedsToBeSeen(List.of(1L))).isEmpty();
        assertThat(storedRows()).hasSize(2);
    }

    @Test
    void shouldLeaveAnswerOut_whenReadingMessages() {
        dao.persist(message("fake-comm-1"));
        dao.saveNeedsToBeSeen(1L, true, NOW, null, "999998", NOW);
        String answerId = storedRows().stream().map(EReferralCommunication::getFhirCommunicationId)
                .filter(id -> !"fake-comm-1".equals(id)).findFirst().orElseThrow();

        assertThat(dao.findByEReferralRequestId(1L)).extracting(EReferralCommunication::getFhirCommunicationId)
                .containsExactly("fake-comm-1");
        assertThat(dao.findByFhirCommunicationId("fake-comm-1")).isPresent();
        assertThat(dao.findByFhirCommunicationId(answerId)).isEmpty();
    }

    @Test
    void shouldEraseAnswerWithMessages_whenReferralIsRevoked() {
        dao.persist(message("fake-comm-1"));
        dao.saveNeedsToBeSeen(1L, true, NOW, null, "999998", NOW);

        assertThat(dao.eraseMessageTextByRequestId(1L, NOW, "999998")).isEqualTo(2);
        session.clear();

        assertThat(dao.findNeedsToBeSeen(List.of(1L))).isEmpty();
        assertThat(storedRows()).allSatisfy(row -> assertThat(row.getMessageText()).isNull());
    }

    private List<EReferralCommunication> storedRows() {
        return session.createQuery("from EReferralCommunication", EReferralCommunication.class).getResultList();
    }

    private static EReferralCommunication message(String id) {
        EReferralCommunication row = new EReferralCommunication();
        row.setFhirCommunicationId(id);
        row.setEreferralRequestId(1L);
        row.setDirection("INBOUND");
        row.setSenderRole("PROVIDER");
        row.setSentAt(NOW);
        row.setMessageText("FAKE message");
        row.setLastUpdateDate(NOW);
        return row;
    }
}
