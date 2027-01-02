/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.lab.service.ForwardingRulesService.AdminForwardingRulesViewModel;
import io.github.carlos_emr.carlos.lab.service.ForwardingRulesService.ProviderOption;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/** Verifies transactional rollback and admin view assembly of ForwardingRulesService against a real database. */
@Tag("integration")
@Tag("lab")
@DisplayName("ForwardingRulesService rollback and admin view")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ForwardingRulesRollbackIntegrationTest extends CarlosTestBase {

    private static final String OWNER = "984221";
    private static final String OLD_RECIPIENT = "984222";
    private static final String FIRST = "984223";
    private static final String SECOND = "984224";
    private static final List<String> ALL_IDS = List.of(OWNER, OLD_RECIPIENT, FIRST, SECOND);

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private IncomingLabRulesDao stored;
    @Autowired
    private ProviderDao providerDao;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private TransactionTemplate tx;
    private Object previousAutoFile;

    @BeforeEach
    void seedProviders() {
        tx = new TransactionTemplate(transactions);
        previousAutoFile = CarlosProperties.getInstance().setProperty("AUTO_FILE_LABS", "yes");
        deleteFixtures();
        tx.executeWithoutResult(status -> {
            for (String number : ALL_IDS) {
                Provider provider = new Provider(number, "FAKE" + number, "doctor", "F", "", "Forwarding");
                provider.setStatus("1");
                entityManager.persist(provider);
            }
        });
    }

    @AfterEach
    void restoreAndCleanUp() {
        if (previousAutoFile == null) {
            CarlosProperties.getInstance().remove("AUTO_FILE_LABS");
        } else {
            CarlosProperties.getInstance().put("AUTO_FILE_LABS", previousAutoFile);
        }
        deleteFixtures();
    }

    private void deleteFixtures() {
        tx.executeWithoutResult(status -> {
            entityManager.createQuery("DELETE FROM IncomingLabRules r WHERE r.providerNo = :owner")
                    .setParameter("owner", OWNER)
                    .executeUpdate();
            entityManager.createQuery("DELETE FROM Provider p WHERE p.id IN :ids")
                    .setParameter("ids", ALL_IDS)
                    .executeUpdate();
        });
    }

    private ForwardingRulesService proxied(IncomingLabRulesDao dao) {
        ProxyFactory proxy = new ProxyFactory(new ForwardingRulesService(dao, providerDao));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (ForwardingRulesService) proxy.getProxy();
    }

    @Test
    void shouldRollbackAllRuleChanges_whenSecondInsertFails() {
        proxied(stored).update(OWNER, List.of(OLD_RECIPIENT), false);
        IncomingLabRulesDao failing = mock(IncomingLabRulesDao.class, AdditionalAnswers.delegatesTo(stored));
        doThrow(new IllegalStateException("FAKE second insert failure")).when(failing)
                .persist(argThat((IncomingLabRules rule) -> rule != null && SECOND.equals(rule.getFrwdProviderNo())));

        assertThatThrownBy(() -> proxied(failing).update(OWNER, List.of(FIRST, SECOND), true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("FAKE second insert failure");

        assertThat(stored.findCurrentByProviderNo(OWNER))
                .extracting(IncomingLabRules::getFrwdProviderNo, IncomingLabRules::getStatus, IncomingLabRules::getArchive)
                .containsExactly(tuple(OLD_RECIPIENT, "N", "0"));
    }

    @Test
    void shouldKeepNobodyAutoFileRule_whenLastRecipientRemovedWithAutoFileLabs() {
        ForwardingRulesService service = proxied(stored);
        service.update(OWNER, List.of(FIRST), true);
        service.removeRecipient(OWNER, FIRST);

        assertThat(stored.findCurrentByProviderNo(OWNER))
                .extracting(IncomingLabRules::getFrwdProviderNo, IncomingLabRules::getStatus)
                .containsExactly(tuple("0", "F"));
    }

    @Test
    void shouldBuildAdminViewModel_excludingSelfAndCurrentRecipients() {
        ForwardingRulesService service = proxied(stored);
        service.update(OWNER, List.of(OLD_RECIPIENT), true);

        AdminForwardingRulesViewModel model = service.loadAdminPage(OWNER);

        assertThat(model.providerNo()).isEqualTo(OWNER);
        assertThat(model.rulesSet()).isTrue();
        assertThat(model.status()).isEqualTo("F");
        assertThat(model.autoFileLabs()).isTrue();
        assertThat(model.forwardedProviders())
                .extracting(ProviderOption::providerNo)
                .containsExactly(OLD_RECIPIENT);
        assertThat(model.availableProviders())
                .extracting(ProviderOption::providerNo)
                .contains(FIRST, SECOND)
                .doesNotContain(OWNER, OLD_RECIPIENT);
    }
}
