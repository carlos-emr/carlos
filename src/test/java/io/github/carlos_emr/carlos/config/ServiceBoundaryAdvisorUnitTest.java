/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.config;

import io.github.carlos_emr.carlos.demographic.cds.security.CdsFreshAuthorizationReadAspect;
import io.github.carlos_emr.carlos.webserv.rest.AuditProbe;
import io.github.carlos_emr.carlos.webserv.rest.util.WebServiceLoggingAdvice;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.config.AopConfigUtils;
import org.springframework.aop.framework.autoproxy.DefaultAdvisorAutoProxyCreator;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class ServiceBoundaryAdvisorUnitTest {

    @Test
    void shouldRejectOrdinaryBean_whenRoleMissing() {
        try (var context = new GenericApplicationContext()) {
            AopConfigUtils.registerAutoProxyCreatorIfNecessary(context);
            context.registerBean(WebServiceLoggingAdvice.class);
            assertThatThrownBy(context::refresh).hasRootCauseInstanceOf(IllegalStateException.class)
                    .rootCause().hasMessageContaining("ROLE_INFRASTRUCTURE");
        }
    }

    @Test
    void shouldRejectUnadvisedContext_whenCreatorMissing() {
        try (var context = new GenericApplicationContext()) {
            registerAdvisor(context);
            assertThatThrownBy(context::refresh).hasRootCauseInstanceOf(IllegalStateException.class)
                    .rootCause().hasMessageContaining("exactly one auto-proxy creator, found []");
        }
    }

    @Test
    void shouldRejectNestedProxies_whenAnotherCreatorIsRegistered() {
        try (var context = new GenericApplicationContext()) {
            AopConfigUtils.registerAutoProxyCreatorIfNecessary(context);
            registerAdvisor(context);
            context.registerBean("extraCreator", DefaultAdvisorAutoProxyCreator.class);
            assertThatThrownBy(context::refresh).hasRootCauseInstanceOf(IllegalStateException.class)
                    .rootCause().hasMessageContaining("exactly one auto-proxy creator").hasMessageContaining("extraCreator");
        }
    }

    private static void registerAdvisor(GenericApplicationContext context) {
        context.registerBean(WebServiceLoggingAdvice.class,
                definition -> definition.setRole(BeanDefinition.ROLE_INFRASTRUCTURE));
    }

    @Test
    void shouldRejectCdsContext_whenFactoryMissing() {
        try (var context = new AnnotationConfigApplicationContext()) {
            AopConfigUtils.registerAutoProxyCreatorIfNecessary(context);
            context.register(CdsFreshAuthorizationReadAspect.class);
            assertThatThrownBy(context::refresh).isInstanceOf(NoSuchBeanDefinitionException.class)
                    .hasMessageContaining("EntityManagerFactory");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRestoreViewAndPreservePrimaryFailure_whenAuthorizationLeaksAContext(boolean fails)
            throws Throwable {
        var factory = mock(EntityManagerFactory.class);
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("entityManagerFactory", factory);
        var advisor = new CdsFreshAuthorizationReadAspect(beans.getBeanProvider(EntityManagerFactory.class));
        var view = new EntityManagerHolder(mock(EntityManager.class));
        var leaked = mock(EntityManager.class);
        when(leaked.isOpen()).thenReturn(true);
        var operation = mock(MethodInvocation.class);
        var denied = new SecurityException("denied");
        when(operation.proceed()).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.hasResource(factory)).isFalse();
            TransactionSynchronizationManager.bindResource(factory, new EntityManagerHolder(leaked));
            if (fails) {
                throw denied;
            }
            return null;
        });

        TransactionSynchronizationManager.bindResource(factory, view);
        try {
            if (fails) {
                assertThatThrownBy(() -> advisor.invoke(operation)).isSameAs(denied);
                assertThat(denied.getSuppressed()).singleElement()
                        .isInstanceOf(IllegalStateException.class);
            } else {
                assertThatThrownBy(() -> advisor.invoke(operation))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessage("CDS_AUTHORIZATION_CONTEXT_NOT_RETIRED");
            }
            verify(leaked).close();
            assertThat(TransactionSynchronizationManager.getResource(factory)).isSameAs(view);
        } finally {
            TransactionSynchronizationManager.unbindResourceIfPossible(factory);
        }
    }

    static class ExternalProbe extends AuditProbe {
        @Override
        public String read() {
            return "other";
        }

        public String read(int id) {
            return Integer.toString(id);
        }
    }

    static class InheritingProbe extends AuditProbe {}

    @Test
    void shouldKeepRestScope_whenServicesAreExtendedOutsidePackage() throws Exception {
        var advisor = new WebServiceLoggingAdvice();
        assertThat(advisor.matches(ExternalProbe.class.getMethod("read"), ExternalProbe.class)).isTrue();
        assertThat(advisor.matches(InheritingProbe.class.getMethod("read"), InheritingProbe.class)).isTrue();
        assertThat(advisor.matches(ExternalProbe.class.getMethod("read", int.class), ExternalProbe.class)).isFalse();
        assertThat(advisor.matches(AuditProbe.Member.class.getMethod("read"), AuditProbe.Member.class)).isFalse();
        assertThat(advisor.matches(AuditProbe.class.getDeclaredMethod("hidden"), AuditProbe.class)).isFalse();
        assertThat(advisor.matches(AuditProbe.class.getMethod("toString"), AuditProbe.class)).isFalse();
    }

    interface Contract<T> {
        T convert(T value);
    }

    interface Left extends Contract<String> {}
    interface Right extends Contract<String> {}

    static class Implementation implements Left, Right {
        @Override
        public String convert(String value) {
            return value;
        }

        public String convert(Integer value) {
            return value.toString();
        }
    }

    @Test
    void shouldResolveGenericContracts_withoutSelectingUnrelatedOverloads() throws Exception {
        for (Class<?> parameter : new Class<?>[] {Object.class, String.class, Integer.class}) {
            var method = Implementation.class.getMethod("convert", parameter);
            assertThat(ServiceBoundaryAdvisor.isPublicAndDeclaredBy(method, Implementation.class,
                    type -> type == Contract.class)).as(method.toString()).isEqualTo(parameter != Integer.class);
        }
    }
}
