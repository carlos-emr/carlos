/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;

import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.MsgDemoMap;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("A place in the list of the messages of a patient")
@Tag("integration")
@Tag("messenger")
class PatientMessagePositionIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 994451;

    @Autowired
    private FormsDao formsDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @BeforeEach
    void setUp() {
        message(PATIENT, "FAKE b", "FAKE sender 1");
        message(PATIENT + 1, "FAKE of another patient", "FAKE sender 2");
        message(PATIENT, "FAKE c", "FAKE sender 3");
        message(PATIENT, "FAKE a", "FAKE sender 2");
        entityManager.flush();
    }

    private void message(int patient, String subject, String sender) {
        MessageTbl message = new MessageTbl();
        message.setDate(new Date());
        message.setTime(new Date());
        message.setSubject(subject);
        message.setMessage("FAKE");
        message.setSentBy(sender);
        entityManager.persist(message);
        MsgDemoMap link = new MsgDemoMap();
        link.setMessageID(message.getId());
        link.setDemographic_no(patient);
        entityManager.persist(link);
    }

    /** The chart opens a message by its place, so the place has to mean the same as in the list that the user sees. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"date", "!date", "from", "!from", "subject", "!subject", "status", "!status", "linked",
            "!linked", "sentto", "FAKE order"})
    void shouldHoldTheMessageThatTheListShowsThere_inEachOrder(String order) {
        String patient = String.valueOf(PATIENT);
        List<String> listed = new MsgDisplayMessagesBean().estDemographicInbox(formsDao, order, patient).stream()
                .map(MsgDisplayMessage::getMessageId).toList();

        assertThat(listed).hasSize(3);
        for (int position = 0; position < 3; position++) {
            assertThat(new MsgDisplayMessagesBean().findInDemographicInbox(formsDao, order, patient, position))
                    .hasToString(listed.get(position));
        }
    }

    @Test
    void shouldHoldNoMessage_whenTheListEndsBeforeIt() {
        assertThat(new MsgDisplayMessagesBean().findInDemographicInbox(formsDao, "date", String.valueOf(PATIENT), 3)).isNull();
        assertThat(new MsgDisplayMessagesBean().findInDemographicInbox(formsDao, "date", "994459", 0)).isNull();
    }
}
