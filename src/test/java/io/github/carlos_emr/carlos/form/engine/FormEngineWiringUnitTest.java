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
package io.github.carlos_emr.carlos.form.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.ConfigurationClassPostProcessor;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Asks the start-up configuration of CARLOS, which web.xml names, whether every constructor argument of the form engine
 * has exactly one bean. No bean is created and no database is needed. Without this check a second bean of a type that
 * CARLOS already had twice is noticed only when a complete server fails to start.
 */
@Tag("unit")
@DisplayName("Form engine wiring")
class FormEngineWiringUnitTest {
    private static final String ENGINE = FormEngineWiringUnitTest.class.getPackageName() + ".";
    private static final int FEWEST_BEANS = 50;

    @Test
    @DisplayName("every constructor argument has exactly one bean in the real configuration")
    void shouldFindOneBean_forEveryConstructorArgument() throws Exception {
        DefaultListableBeanFactory beans = configuration();
        var checked = new ArrayList<String>();
        var problems = new ArrayList<String>();
        for (String name : beans.getBeanDefinitionNames()) {
            Class<?> type = beans.getType(name, false);
            if (type == null || !type.getName().startsWith(ENGINE)) continue;
            // A bean from a @Bean method gets its arguments there. The engine declares its beans by annotation only.
            assertThat(beans.getBeanDefinition(name).getFactoryMethodName()).as("factory method of %s", name).isNull();
            checked.add(name);
            Constructor<?> constructor = constructor(type);
            for (int index = 0; index < constructor.getParameterCount(); index++) {
                problem(beans, name, new MethodParameter(constructor, index)).ifPresent(problems::add);
            }
        }
        assertThat(problems).isEmpty();
        // An empty scan would pass without having looked at anything.
        assertThat(checked).hasSizeGreaterThan(FEWEST_BEANS);
    }

    private static DefaultListableBeanFactory configuration() throws Exception {
        var beans = new DefaultListableBeanFactory();
        // The files of the application, not the ones of the test classpath. They declare annotation support themselves, so qualifiers and @Value are understood as at a real start.
        var application = new ApplicationResources();
        var reader = new XmlBeanDefinitionReader(beans);
        reader.setResourceLoader(application);
        reader.loadBeanDefinitions(application.getResources("file:src/main/resources/applicationContext*.xml"));
        var annotations = new ConfigurationClassPostProcessor();
        annotations.setResourceLoader(application);
        annotations.postProcessBeanDefinitionRegistry(beans);
        return beans;
    }

    /** The application scans its whole package, which contains the {@code @Configuration} classes of other tests when tests run. */
    private static final class ApplicationResources extends PathMatchingResourcePatternResolver {
        /** Where compiled tests are. The engine's tests can be compiled to a place of their own. */
        private final List<String> tests = new ArrayList<>();

        ApplicationResources() throws IOException {
            for (String test : List.of(FormEngineWiringUnitTest.class.getName(), "io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase")) {
                String file = test.replace('.', '/') + ".class";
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

    private static Constructor<?> constructor(Class<?> type) {
        Constructor<?>[] all = type.getDeclaredConstructors();
        if (all.length == 1) return all[0];
        List<Constructor<?>> marked = Arrays.stream(all).filter(one -> one.isAnnotationPresent(Autowired.class)).toList();
        assertThat(marked).as("@Autowired constructors of %s, which has %d constructors", type.getSimpleName(), all.length).hasSize(1);
        return marked.get(0);
    }

    private static Optional<String> problem(DefaultListableBeanFactory beans, String bean, MethodParameter parameter) {
        parameter.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());
        var wanted = new DependencyDescriptor(parameter, true);
        if (beans.getAutowireCandidateResolver().getSuggestedValue(wanted) != null) return Optional.empty();
        Class<?> type = parameter.getParameterType();
        // These take any number of beans, also none.
        if (Collection.class.isAssignableFrom(type) || Map.class.isAssignableFrom(type) || ObjectProvider.class.isAssignableFrom(type) || type == Optional.class) {
            return Optional.empty();
        }
        // CARLOS and Spring add these to the factory itself.
        if (type.getName().startsWith("org.springframework.context.") || type.isInstance(beans)) return Optional.empty();
        List<String> found = Arrays.stream(beans.getBeanNamesForType(wanted.getResolvableType(), true, true))
                .filter(candidate -> beans.isAutowireCandidate(candidate, wanted)).toList();
        if (found.size() == 1) return Optional.empty();
        long primary = found.stream().filter(candidate -> beans.containsBeanDefinition(candidate) && beans.getBeanDefinition(candidate).isPrimary()).count();
        // Spring takes the only primary bean, and without one the bean that is called like the argument.
        if (primary == 1 || primary == 0 && found.contains(parameter.getParameterName())) return Optional.empty();
        return Optional.of(bean + " needs one " + type.getSimpleName() + " \"" + parameter.getParameterName() + "\" but finds " + found);
    }
}
