/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.test.support;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.ConfigurationClassPostProcessor;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * The beans that the start-up configuration of CARLOS declares, which web.xml names. It is read as at a real start,
 * with its component scans, but no bean is created and no database is needed.
 *
 * @since 2026-12-29
 */
public final class ApplicationBeans {

    private final DefaultListableBeanFactory definitions = new DefaultListableBeanFactory();

    private ApplicationBeans() {
    }

    /** @param test the test that asks; classes beside it are no part of the application */
    public static ApplicationBeans read(Class<?> test) throws IOException {
        var beans = new ApplicationBeans();
        // The files of the application, not the ones of the test classpath. They declare annotation support themselves, so qualifiers and @Value are understood as at a real start.
        var application = new ApplicationResources(test);
        var reader = new XmlBeanDefinitionReader(beans.definitions);
        reader.setResourceLoader(application);
        reader.loadBeanDefinitions(application.getResources("file:src/main/resources/applicationContext*.xml"));
        var annotations = new ConfigurationClassPostProcessor();
        annotations.setResourceLoader(application);
        annotations.postProcessBeanDefinitionRegistry(beans.definitions);
        return beans;
    }

    public DefaultListableBeanFactory definitions() {
        return definitions;
    }

    /**
     * Says why Spring cannot choose the bean for an argument or a field; empty if it can.
     *
     * @param user what the argument belongs to, for the message
     */
    public Optional<String> problem(String user, DependencyDescriptor wanted) {
        wanted.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());
        if (definitions.getAutowireCandidateResolver().getSuggestedValue(wanted) != null) return Optional.empty();
        Class<?> type = wanted.getDependencyType();
        // These take any number of beans, also none.
        if (Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type) || ObjectProvider.class.isAssignableFrom(type) || type == Optional.class) {
            return Optional.empty();
        }
        // CARLOS and Spring add these to the factory itself.
        if (type.getName().startsWith("org.springframework.context.") || type.isInstance(definitions)) return Optional.empty();
        List<String> found = Arrays.stream(definitions.getBeanNamesForType(wanted.getResolvableType(), true, true))
                .filter(candidate -> definitions.isAutowireCandidate(candidate, wanted)).toList();
        if (found.size() == 1) return Optional.empty();
        long primary = found.stream().filter(candidate -> definitions.containsBeanDefinition(candidate) && definitions.getBeanDefinition(candidate).isPrimary()).count();
        // Spring takes the only primary bean, and without one the bean that is called like the argument.
        if (primary == 1 || primary == 0 && found.contains(wanted.getDependencyName())) return Optional.empty();
        return Optional.of(user + " needs one " + type.getSimpleName() + " \"" + wanted.getDependencyName() + "\" but finds " + found);
    }

    /** The application scans its whole package, which contains the {@code @Configuration} classes of other tests when tests run. */
    private static final class ApplicationResources extends PathMatchingResourcePatternResolver {
        /** Where compiled tests are. A test can be compiled to a place of its own. */
        private final List<String> tests = new ArrayList<>();

        ApplicationResources(Class<?> asking) throws IOException {
            for (Class<?> test : List.of(asking, ApplicationBeans.class)) {
                String file = test.getName().replace('.', '/') + ".class";
                for (var found : super.getResources("classpath*:" + file)) tests.add(found.getURL().toString().replace(file, ""));
            }
        }

        @Override
        public Resource[] getResources(String pattern) throws IOException {
            var result = new ArrayList<Resource>();
            for (var resource : super.getResources(pattern)) {
                String place = resource.getURL().toString();
                if (tests.stream().noneMatch(place::startsWith)) result.add(resource);
            }
            return result.toArray(Resource[]::new);
        }
    }
}
