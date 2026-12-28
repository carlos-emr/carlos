/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;

@Tag("unit")
@Tag("security")
class MetroDefaultConfigurationUnitTest {

    @Test
    void shouldSelectMetroWithoutAPayloadLoggingProvider() {
        assertThat(jakarta.xml.ws.spi.Provider.provider().getClass().getName()).isEqualTo("com.sun.xml.ws.spi.ProviderImpl");
        assertThat(getClass().getResource("/cxf.xml")).isNull();
        assertThat(getClass().getResource("/org/glassfish/ha/store/api/BackingStoreException.class")).isNull();
        assertThat(Boolean.getBoolean("com.sun.xml.ws.transport.http.client.HttpTransportPipe.dump")).isFalse();
        assertThat(Boolean.getBoolean("com.sun.xml.ws.transport.http.HttpAdapter.dump")).isFalse();
    }

    @Test
    void shouldKeepTheSpringServiceInventoryFreeOfPayloadInterceptors() {
        var definitions = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(definitions).loadBeanDefinitions("classpath:spring_ws.xml");
        for (var entry : MetroEndpoints.services().entrySet()) {
            assertThat(definitions.getBeanDefinition(entry.getKey()).getBeanClassName()).isEqualTo(entry.getValue().getName());
        }
        assertThat(definitions.containsBeanDefinition("oscarUsernameTokenValidator")).isTrue();
        assertThat(definitions.getBeanDefinitionNames()).doesNotContain("loggingInInterceptor", "loggingOutInterceptor");
    }
}
