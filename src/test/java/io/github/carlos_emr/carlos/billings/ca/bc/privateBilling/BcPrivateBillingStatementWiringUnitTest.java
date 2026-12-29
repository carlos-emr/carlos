/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.FileSystemResource;

/**
 * Builds the statement action from the bean names CARLOS's own Spring configuration declares and scans. A constructor
 * argument that asks for a name nobody declares fails only when the action is built, on every request.
 */
@DisplayName("BC private billing statement wiring")
@Tag("unit")
@Tag("billing")
class BcPrivateBillingStatementWiringUnitTest {

    @Test
    @DisplayName("should build the statement action from the configured beans")
    void shouldBuildTheStatementAction_fromTheConfiguredBeans() {
        try (var configured = new GenericApplicationContext();
             var context = new AnnotationConfigApplicationContext()) {
            // Reads the definitions, component scans included, without creating any of the beans.
            new XmlBeanDefinitionReader(configured)
                    .loadBeanDefinitions(new FileSystemResource("src/main/resources/applicationContext.xml"));
            for (Class<?> collaborator
                    : BcPrivateBillingStatementController.class.getConstructors()[0].getParameterTypes()) {
                for (String name : configured.getBeanFactory().getBeanNamesForType(collaborator, true, false)) {
                    context.getBeanFactory().registerSingleton(name, mock(collaborator));
                }
            }
            context.register(BcPrivateBillingStatementController.class);
            context.refresh();

            assertThat(context.getBean(BcPrivateBillingStatementController.class)).isNotNull();
        }
    }
}
