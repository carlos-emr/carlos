/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.form.engine.FormJpa;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import jakarta.persistence.EntityManager;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.TypeConverter;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.stereotype.Controller;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The engine as the application starts it: every component is found by the scan of {@code spring_managers.xml}, and the
 * page controllers are built by constructor. A real Hibernate factory supplies the persistence contexts. Other external
 * services are mocked, so a missing or ambiguous part of the engine fails here before server startup.
 */
@Tag("unit")
class EngineWiringUnitTest {
    private static final String ENGINE = "io.github.carlos_emr.carlos.form.engine";

    private final FormJpa jpa = FormJpa.h2(new DriverManagerDataSource("jdbc:h2:mem:engineWiring", "sa", ""));
    private final Map<Class<?>, Object> outside = new java.util.HashMap<>();
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(new DefaultListableBeanFactory() {
        @Override
        public Object doResolveDependency(DependencyDescriptor descriptor, String beanName, Set<String> autowired, TypeConverter converter) {
            try {
                return super.doResolveDependency(descriptor, beanName, autowired, converter);
            } catch (NoSuchBeanDefinitionException missing) {
                Class<?> type = descriptor.getDependencyType();
                if (type.getName().startsWith(ENGINE) || !type.getName().startsWith("io.github.carlos_emr.") && !type.getName().startsWith("javax.sql.")
                        && !type.getName().startsWith("org.springframework.")) throw missing;
                return outside.computeIfAbsent(type, found -> mock(found));
            }
        }
    });

    @AfterEach
    void close() {
        try {
            context.close();
        } finally {
            jpa.close();
        }
    }

    @Test
    void shouldStart_withEveryPartOfTheEngine() throws Exception {
        context.getBeanFactory().registerSingleton("entityManagerFactory", jpa.transactions.getEntityManagerFactory());
        context.getBeanFactory().registerSingleton("transactionManager", jpa.transactions);
        context.scan(ENGINE);
        context.refresh();

        // These package-private components use field injection. Construction alone cannot detect a missing @PersistenceContext.
        new TransactionTemplate(jpa.transactions).executeWithoutResult(status -> {
            for (String name : Set.of("formPersistence", "chartQueries")) {
                Object field = ReflectionTestUtils.getField(context.getBean(name), "em");
                assertThat(field).as("%s persistence context", name).isInstanceOfSatisfying(EntityManager.class, em -> {
                    assertThat(em.getEntityManagerFactory()).isSameAs(jpa.transactions.getEntityManagerFactory());
                    assertThat(em.isJoinedToTransaction()).isTrue();
                    assertThat(em.createQuery("select 1", Integer.class).getSingleResult()).isEqualTo(1);
                });
            }
        });

        for (Class<?> part : Set.of(FormLifecycle.class, FormCatalog.class, FormHistory.class, FormAudit.class, FormExportService.class)) assertThat(context.getBeansOfType(part)).as(part.getName()).hasSize(1);
        // The name in web.xml.
        assertThat(context.getBean("nativeFormAddresses")).isInstanceOf(NativeFormAddressFilter.class);

        var actions = new ClassPathScanningCandidateComponentProvider(false);
        actions.addIncludeFilter(new AssignableTypeFilter(PageSupport.class));
        actions.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
        var built = new TreeSet<String>();
        for (var action : actions.findCandidateComponents(ENGINE)) {
            Object instance = context.getAutowireCapableBeanFactory().autowire(Class.forName(action.getBeanClassName()), AutowireCapableBeanFactory.AUTOWIRE_CONSTRUCTOR, false);
            built.add(instance.getClass().getSimpleName());
        }
        assertThat(built).contains("NativeFormController", "NativeFormSaveController", "NativeFormDraftController", "NativeFormInvokeController", "NativeFormReportController",
                "NativeFormAssetController", "NativeFormExportController", "ExportFormsController");
    }
}
