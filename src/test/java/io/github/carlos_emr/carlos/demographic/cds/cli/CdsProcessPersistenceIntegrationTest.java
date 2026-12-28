/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.cds.cli;

import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import jakarta.transaction.Status;
import jakarta.transaction.Synchronization;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercise Hibernate's local synchronization contract using the actual CDS model and factories. */
@Tag("integration")
class CdsProcessPersistenceIntegrationTest {
    @Test
    void shouldNotifyHibernateAndPersistOnlyCommittedRows_withCdsFactories() throws Exception {
        try (var source = new CarlosDataSource()) {
            source.setDriverClassName("org.h2.Driver");
            source.setUrl("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;NON_KEYWORDS=VALUE");
            source.setUsername("sa");
            source.setPassword("");
            var properties = new Properties();
            properties.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
            var bean = CdsProcessPersistence.entityManagerFactory(source, properties);
            bean.afterPropertiesSet();
            try (var connection = source.getConnection(); var statement = connection.createStatement()) {
                statement.execute("CREATE TABLE property (id INT AUTO_INCREMENT PRIMARY KEY, "
                        + "name VARCHAR(100), value VARCHAR(100), provider_no VARCHAR(10))");
                var factory = bean.getObject();
                var transactions = new TransactionTemplate(CdsProcessPersistence.transactionManager(factory));
                List<String> events = new ArrayList<>();
                var callback = new Synchronization() {
                    @Override public void beforeCompletion() {
                        events.add("before");
                    }
                    @Override public void afterCompletion(int status) {
                        events.add("after " + status);
                    }
                };
                for (boolean rollback : List.of(false, true)) {
                    transactions.executeWithoutResult(status -> {
                        var manager = EntityManagerFactoryUtils.getTransactionalEntityManager(factory);
                        assertThat(manager).isNotNull();
                        manager.unwrap(Session.class).getTransaction().registerSynchronization(callback);
                        manager.persist(new Property(rollback ? "discard" : "keep"));
                        manager.flush();
                        if (rollback) status.setRollbackOnly();
                    });
                }
                assertThat(events).containsExactly("before", "after " + Status.STATUS_COMMITTED,
                        "after " + Status.STATUS_ROLLEDBACK);
                List<String> names = transactions.execute(status ->
                        EntityManagerFactoryUtils.getTransactionalEntityManager(factory)
                                .createQuery("select p.name from Property p", String.class).getResultList());
                assertThat(names).containsExactly("keep");
            } finally {
                bean.destroy();
            }
        }
    }
}
