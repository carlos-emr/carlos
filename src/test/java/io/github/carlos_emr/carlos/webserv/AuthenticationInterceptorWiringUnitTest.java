/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.io.InputStream;
import java.util.concurrent.atomic.AtomicInteger;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Exercises the deployed validator definition with Spring's actual dependency resolution. */
@Tag("unit")
@Tag("security")
class AuthenticationInterceptorWiringUnitTest {

    @Test
    void shouldInitializeSecurity_withoutCreatingUnrelatedBeans() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        Document document;
        try (InputStream input = getClass().getResourceAsStream("/spring_ws.xml")) {
            assertThat(input).isNotNull();
            document = factory.newDocumentBuilder().parse(input);
        }
        // Keep the actual bean and root defaults, excluding unrelated scans and aliases.
        Element root = document.getDocumentElement();
        for (Node child = root.getFirstChild(); child != null;) {
            Node next = child.getNextSibling();
            if (!(child instanceof Element element)
                    || !"oscarUsernameTokenValidator".equals(element.getAttribute("id"))) {
                root.removeChild(child);
            }
            child = next;
        }

        AtomicInteger creations = new AtomicInteger();
        SecurityDao security = mock(SecurityDao.class);
        ProviderDao providers = mock(ProviderDao.class);
        SecurityManager securityManager = mock(SecurityManager.class);
        AccountLivenessResolver liveness = mock(AccountLivenessResolver.class);
        SoapTokenService tokens = mock(SoapTokenService.class);
        try (GenericApplicationContext context = new GenericApplicationContext()) {
            AnnotationConfigUtils.registerAnnotationConfigProcessors(context);
            context.getBeanFactory().registerSingleton("securityDao", security);
            context.getBeanFactory().registerSingleton("providerDao", providers);
            context.getBeanFactory().registerSingleton("securityManager", securityManager);
            context.getBeanFactory().registerSingleton("accountLivenessResolver", liveness);
            context.getBeanFactory().registerSingleton("soapTokenService", tokens);
            // By-type Map<String, Object> injection collects Object-valued beans;
            // it does not require each candidate to implement Map. Restoring the
            // old XML autowire="byType" invokes this supplier and fails refresh.
            RootBeanDefinition unrelated = new RootBeanDefinition(Object.class, () -> {
                creations.incrementAndGet();
                throw new IllegalStateException("This bean cannot be created outside an HTTP request");
            });
            unrelated.setScope(BeanDefinition.SCOPE_PROTOTYPE);
            context.registerBeanDefinition("requestDependentBean", unrelated);
            new XmlBeanDefinitionReader(context).registerBeanDefinitions(document, null);
            context.refresh();

            var validator = context.getBean("oscarUsernameTokenValidator", OscarUsernameTokenValidator.class);
            assertThat(creations).hasValue(0);
            assertThat(ReflectionTestUtils.getField(validator, "securityDao")).isSameAs(security);
            assertThat(ReflectionTestUtils.getField(validator, "providerDao")).isSameAs(providers);
            assertThat(ReflectionTestUtils.getField(validator, "securityManager")).isSameAs(securityManager);
            assertThat(ReflectionTestUtils.getField(validator, "accountLivenessResolver")).isSameAs(liveness);
            assertThat(ReflectionTestUtils.getField(validator, "soapTokenService")).isSameAs(tokens);
            try (var authentication = new SoapHandler.Authentication(validator)) {
                var config = (org.apache.wss4j.dom.engine.WSSConfig) ReflectionTestUtils.getField(authentication, "config");
                assertThat(config.getValidator(org.apache.wss4j.dom.WSConstants.USERNAME_TOKEN)).isSameAs(validator);
            }
        }
    }
}
