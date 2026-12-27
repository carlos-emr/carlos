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
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.webserv.rest.AuditProbe;
import io.github.carlos_emr.carlos.webserv.rest.RestApplication;
import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.config.AopConfigUtils;
import org.springframework.aop.framework.Advised;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.ManagedList;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mockStatic;

/**
 * Load each application's deployed providers and filters under the production auto-proxy
 * setup. Advising a final filter prevents startup. Other filters would run the audit advice
 * before the servlet has bound the current request.
 */
@Tag("unit")
@Tag("rest")
class RestProviderLoggingAdviceScopeUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {"jaxrServer", "restServices", "oauthEndpoints"})
    void shouldAdviseOnlyResources_whenStartingRestApplication(String applicationName) throws Exception {
        try (var context = new GenericApplicationContext()) {
            // Keep the real inner beans and references. Load only this application and replace
            // its database-backed resources with one auditable resource.
            new XmlBeanDefinitionReader(context).loadBeanDefinitions("classpath:applicationContextREST.xml");
            for (String name : context.getBeanDefinitionNames()) context.getBeanDefinition(name).setLazyInit(true);
            var resources = new ManagedList<BeanDefinition>();
            resources.add(new RootBeanDefinition(AuditProbe.class));
            context.getBeanDefinition(applicationName).getConstructorArgumentValues()
                    .getIndexedArgumentValues().get(0).setValue(resources);

            // What <tx:annotation-driven proxy-target-class="true"/> registers in applicationContext.xml.
            AopConfigUtils.registerAutoProxyCreatorIfNecessary(context);
            AopConfigUtils.forceAutoProxyCreatorToUseClassProxying(context);
            context.registerBean(WebServiceLoggingAdvice.class,
                    definition -> definition.setRole(BeanDefinition.ROLE_INFRASTRUCTURE));
            context.refresh();

            var application = context.getBean(applicationName, RestApplication.class);
            assertThat(application.providers()).isNotEmpty().noneMatch(AopUtils::isAopProxy);
            assertThat(application.filters()).isNotEmpty().noneMatch(AopUtils::isAopProxy);
            var probe = (AuditProbe) application.resources().getFirst();
            assertThat(AopUtils.isCglibProxy(probe)).isTrue();
            assertThat(AopUtils.isAopProxy(((Advised) probe).getTargetSource().getTarget())).isFalse();
            try (var log = mockStatic(LogAction.class)) {
                RestRequestContext.bind(new MockHttpServletRequest("GET", "/probe"), null)
                        .run(() -> assertThat(probe.read()).isEqualTo("ok"));
                log.verify(() -> LogAction.addLogSynchronousInNewTransaction(
                        argThat(row -> "REST WS: AuditProbe.read".equals(row.getAction()))));
                log.verifyNoMoreInteractions();
            }
        }
    }
}
