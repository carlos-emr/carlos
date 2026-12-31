/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.tracing;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

import jakarta.servlet.ServletRequestListener;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanDefinitionHolder;
import org.springframework.beans.factory.config.RuntimeBeanReference;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.scheduling.config.CronTask;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.test.support.ApplicationBeans;

import static org.assertj.core.api.Assertions.assertThat;

/** Where the start-up files of CARLOS name the parts of this package. */
@Tag("unit")
@DisplayName("Wiring of the request numbers and times")
class TracingWiringUnitTest {

    private static DefaultListableBeanFactory beans;

    @BeforeAll
    static void readTheStartUpFiles() throws Exception {
        beans = ApplicationBeans.read(TracingWiringUnitTest.class).definitions();
    }

    @Test
    @DisplayName("should give a request its number before any other listener can log a line")
    void shouldNumberARequest_beforeEveryOtherListener() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        NodeList names;
        try (InputStream file = Files.newInputStream(Path.of("src/main/webapp/WEB-INF/web.xml"))) {
            names = factory.newDocumentBuilder().parse(file).getElementsByTagName("listener-class");
        }
        List<Class<?>> ofRequests = new ArrayList<>();
        for (int index = 0; index < names.getLength(); index++) {
            Class<?> listener = Class.forName(names.item(index).getTextContent().strip(), false, getClass().getClassLoader());
            if (ServletRequestListener.class.isAssignableFrom(listener)) {
                ofRequests.add(listener);
            }
        }

        assertThat(ofRequests).first().isEqualTo(RequestNumberListener.class);
    }

    @Test
    @DisplayName("should hand the number to both pools that run work for a request")
    void shouldHandTheNumberOn_toTheCommonExecutors() {
        BeanDefinition multicaster = beans.getMergedBeanDefinition("applicationEventMulticaster");
        BeanDefinition events = ((BeanDefinitionHolder) multicaster.getPropertyValues().get("taskExecutor")).getBeanDefinition();

        assertThat(Stream.of(beans.getMergedBeanDefinition("taskExecutor"), events)
                .map(pool -> pool.getPropertyValues().get("taskDecorator"))
                .map(decorator -> ((RuntimeBeanReference) decorator).getBeanName())
                .map(name -> beans.getMergedBeanDefinition(name).getBeanClassName()))
                .containsExactly(RequestNumberTaskDecorator.class.getName(), RequestNumberTaskDecorator.class.getName());
    }

    @Test
    @DisplayName("should have the filter that web.xml names")
    void shouldHaveTheFilter_underTheNameInWebXml() {
        assertThat(beans.getMergedBeanDefinition("requestTimingFilter").getBeanClassName())
                .isEqualTo(RequestTimingFilter.class.getName());
    }

    @Test
    @DisplayName("should publish the times every hour")
    void shouldPublishTheTimes_everyHour() {
        assertThat(Stream.of(beans.getBeanDefinitionNames()).map(beans::getMergedBeanDefinition)
                .filter(bean -> CronTask.class.getName().equals(bean.getBeanClassName()))
                .map(task -> {
                    BeanDefinition call = beans.getMergedBeanDefinition(((RuntimeBeanReference) given(task, 0)).getBeanName());
                    return ((RuntimeBeanReference) given(call, 0)).getBeanName() + "." + given(call, 1) + " " + given(task, 1);
                })).contains("requestTimings.publish 0 0 * * * *");
    }

    /** An argument of the constructor, as the file has it. */
    private static Object given(BeanDefinition bean, int argument) {
        return bean.getConstructorArgumentValues().getIndexedArgumentValues().get(argument).getValue();
    }
}
