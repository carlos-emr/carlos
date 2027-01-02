/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;

/** Changes the rules as the pages do, and looks where the next report goes. */
@Tag("integration")
@Tag("lab")
@Transactional
@DisplayName("The forwarding rules of a provider")
class ForwardingRulesServiceIntegrationTest extends CarlosTestBase {

    private static final String OWNER = "984121";
    private static final String FIRST = "984122";
    private static final String SECOND = "984123";
    private static final int REPORT = 9841200;

    @Autowired
    private IncomingLabRulesDao dao;
    @Autowired
    private ProviderDao providerDao;
    @Autowired
    private ProviderInboxRoutingDao routing;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private ForwardingRulesService rules;
    private Object autoFile;

    @BeforeEach
    void createProviders() {
        rules = new ForwardingRulesService(dao, providerDao);
        for (String number : List.of(OWNER, FIRST, SECOND)) {
            Provider provider = new Provider(number, "FAKE", "doctor", "F", "", "Forwarding");
            provider.setStatus("1");
            entityManager.persist(provider);
        }
        autoFile = CarlosProperties.getInstance().setProperty("AUTO_FILE_LABS", "yes");
    }

    @AfterEach
    void restoreTheSetting() {
        if (autoFile == null) CarlosProperties.getInstance().remove("AUTO_FILE_LABS");
        else CarlosProperties.getInstance().put("AUTO_FILE_LABS", autoFile);
    }

    /** The providers who receive the next report of the owner, with the status of their copy. */
    private Map<String, String> receivers() {
        routing.addToProviderInboxStrict(OWNER, REPORT, "HL7");
        entityManager.flush();
        return routing.getProvidersWithRoutingForDocument("HL7", REPORT).stream()
                .collect(Collectors.toMap(ProviderInboxItem::getProviderNo, ProviderInboxItem::getStatus));
    }

    @Test
    void shouldForwardAndFileTheOwnCopy_whenRecipientsAreChosen() {
        rules.update(OWNER, List.of(FIRST, SECOND), true);

        assertThat(receivers()).containsOnly(Map.entry(OWNER, "F"), Map.entry(FIRST, "N"), Map.entry(SECOND, "N"));
    }

    @Test
    void shouldLeaveTheOwnCopyNew_forAllRecipients() {
        rules.update(OWNER, List.of(FIRST), true);
        rules.update(OWNER, List.of(SECOND), false);

        assertThat(receivers()).containsOnly(Map.entry(OWNER, "N"), Map.entry(FIRST, "N"), Map.entry(SECOND, "N"));
    }

    @Test
    void shouldKeepOneRule_whenARecipientIsNamedTwiceOrAgain() {
        rules.update(OWNER, List.of(FIRST, FIRST), true);
        rules.update(OWNER, List.of(FIRST), false);
        entityManager.flush();

        assertThat(dao.findCurrentByProviderNo(OWNER)).singleElement()
                .satisfies(rule -> assertThat(rule.getStatus()).isEqualTo("N"));
    }

    @Test
    void shouldKeepFiling_whenTheLastRecipientIsRemoved() {
        rules.update(OWNER, List.of(FIRST), true);
        rules.removeRecipient(OWNER, FIRST);

        assertThat(receivers()).containsEntry(OWNER, "F").doesNotContainKey(FIRST);
    }

    @Test
    void shouldStopFiling_whenTheLastRecipientIsRemovedInAClinicThatNeedsOne() {
        CarlosProperties.getInstance().setProperty("AUTO_FILE_LABS", "no");
        rules.update(OWNER, List.of(FIRST), true);
        rules.removeRecipient(OWNER, FIRST);

        assertThat(receivers()).containsOnly(Map.entry(OWNER, "N"));
    }

    @Test
    void shouldKeepTheOthers_whenOneRecipientIsRemoved() {
        rules.update(OWNER, List.of(FIRST, SECOND), true);
        rules.removeRecipient(OWNER, FIRST);

        assertThat(receivers()).containsOnly(Map.entry(OWNER, "F"), Map.entry(SECOND, "N"));
    }

    @Test
    void shouldHaveOneRule_whenAProviderFilesWithoutForwarding() {
        rules.update(OWNER, List.of(), true);
        rules.update(OWNER, List.of(), true);

        assertThat(dao.findCurrentByProviderNo(OWNER)).singleElement()
                .extracting(IncomingLabRules::getFrwdProviderNo).isEqualTo("0");
    }

    @Test
    void shouldHaveOneRule_whenTheLastRecipientIsRemovedTwice() {
        rules.update(OWNER, List.of(FIRST), true);
        rules.removeRecipient(OWNER, FIRST);
        rules.removeRecipient(OWNER, FIRST);

        assertThat(dao.findCurrentByProviderNo(OWNER)).singleElement()
                .extracting(IncomingLabRules::getFrwdProviderNo).isEqualTo("0");
        assertThat(receivers()).containsOnly(Map.entry(OWNER, "F"));
    }

    @Test
    void shouldForwardToNobody_afterTheRulesAreCleared() {
        rules.update(OWNER, List.of(FIRST), true);
        rules.clear(OWNER);

        assertThat(receivers()).containsOnly(Map.entry(OWNER, "N"));
    }
}
