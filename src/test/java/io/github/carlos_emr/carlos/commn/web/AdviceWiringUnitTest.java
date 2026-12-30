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
package io.github.carlos_emr.carlos.commn.web;

import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.demographic.cds.security.CdsFreshAuthorizationReadAspect;
import io.github.carlos_emr.carlos.demographic.cdsexport.cli.CdsExportCliSpringConfiguration;
import io.github.carlos_emr.carlos.demographic.cdsimport.cli.CdsCliSpringConfiguration;
import io.github.carlos_emr.carlos.webserv.rest.util.WebServiceLoggingAdvice;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.Advisor;
import org.springframework.aop.config.AopConfigUtils;
import org.springframework.aop.framework.ProxyProcessorSupport;
import org.springframework.aop.framework.autoproxy.InfrastructureAdvisorAutoProxyCreator;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ConfigurationClassPostProcessor;
import static org.assertj.core.api.Assertions.assertThat;

/** Process production configuration without instantiating the web application or connecting to a database. */
@Tag("unit")
class AdviceWiringUnitTest {

    @Test
    void shouldUseOneProxyCreator_inWebRoot() {
        try (var context = new AnnotationConfigApplicationContext()) {
            var reader = new XmlBeanDefinitionReader(context);
            OscarSpringContextLoader.resolveConfigLocations(null).forEach(reader::loadBeanDefinitions);
            verifyInfrastructure(context, 10);
            assertThat(context.getDefaultListableBeanFactory().getBeanNamesForType(WebServiceLoggingAdvice.class, true, false)).hasSize(1);
        }
    }

    @Test
    void shouldUseOneProxyCreator_inExportCli() {
        verifyCli("cds-export-cli", CdsExportCliSpringConfiguration.class);
    }

    @Test
    void shouldUseOneProxyCreator_inImportCli() {
        verifyCli("cds-import-cli", CdsCliSpringConfiguration.class);
    }

    private static void verifyCli(String profile, Class<?> configuration) {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().setActiveProfiles(profile);
            context.register(configuration);
            verifyInfrastructure(context, 2);
            // SecurityInfoManager must distinguish provider numbers from role names in both CLIs.
            assertThat(context.getDefaultListableBeanFactory().getBeanNamesForType(SecRoleDao.class, true, false))
                    .as("role lookup in %s", profile)
                    .hasSize(1);
        }
    }

    private static void verifyInfrastructure(AnnotationConfigApplicationContext context, int advisorCount) {
        var factory = context.getDefaultListableBeanFactory();
        var processor = new ConfigurationClassPostProcessor();
        processor.setEnvironment(context.getEnvironment());
        processor.setResourceLoader(context);
        processor.postProcessBeanDefinitionRegistry(factory);

        String creator = AopConfigUtils.AUTO_PROXY_CREATOR_BEAN_NAME;
        assertThat(factory.getBeanNamesForType(ProxyProcessorSupport.class, true, false)).containsExactly(creator);
        assertThat(factory.getType(creator, false)).isEqualTo(InfrastructureAdvisorAutoProxyCreator.class);
        var defaults = factory.getBeanDefinition("org.springframework.aop.framework.autoproxy.defaultProxyConfig");
        assertThat(defaults.getPropertyValues().get("proxyTargetClass")).isEqualTo(true);
        assertThat(factory.getBeanNamesForType(CdsFreshAuthorizationReadAspect.class, true, false)).hasSize(1);
        assertThat(factory.getBeanNamesForType(Advisor.class, true, false))
                .hasSize(advisorCount)
                .allSatisfy(name -> assertThat(factory.getBeanDefinition(name).getRole())
                        .as(name).isEqualTo(BeanDefinition.ROLE_INFRASTRUCTURE));
    }
}
