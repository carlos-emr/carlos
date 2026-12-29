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
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit coverage for CDS transfer action constructor injection wiring.
 *
 * @since 2026-06-01
 */
@DisplayName("CDS transfer action constructor injection")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class CdsTransferConstructorInjectionUnitTest extends CarlosWebTestBase {

    private static final Path DEMOGRAPHIC_SOURCE_DIR =
            Path.of("src/main/java/io/github/carlos_emr/carlos/demographic");
    private static final String DEMOGRAPHIC_PACKAGE = "io.github.carlos_emr.carlos.demographic";

    @ParameterizedTest(name = "{0}")
    @MethodSource("constructorInjectedActions")
    @DisplayName("should instantiate actions with constructor dependencies")
    void shouldInstantiate_withConstructorDependencies(Class<?> actionClass) throws Exception {
        Constructor<?> constructor = injectionConstructor(actionClass);
        Object[] dependencies = Arrays.stream(constructor.getParameterTypes())
                .map(CdsTransferConstructorInjectionUnitTest::testDependency)
                .toArray();

        Object action = constructor.newInstance(dependencies);

        assertThat(action).isInstanceOf(actionClass);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("constructorInjectedActions")
    @DisplayName("should get a new, fully supplied action from the page servlet for every request")
    void shouldBuildAFreshAction_forEveryRequestToItsAddress(Class<?> actionClass) {
        assertThat(PageRoutes.of(actionClass)).as("addresses of %s", actionClass.getName()).isNotEmpty();
        try (var root = new GenericApplicationContext()) {
            List<Object> dependencies = new ArrayList<>();
            for (Class<?> type : injectionConstructor(actionClass).getParameterTypes()) {
                dependencies.add(testDependency(type));
                root.getBeanFactory().registerSingleton(type.getName(), dependencies.getLast());
            }
            root.refresh();
            try (var pages = PageServletFixture.createContext(new MockServletContext(), root, List.of(actionClass))) {
                Object first = pages.getBean(actionClass);
                Object second = pages.getBean(actionClass);

                assertThat(first).as("%s must have request-independent instances", actionClass.getName())
                        .isInstanceOf(actionClass).isNotSameAs(second);
                assertThat(valuesOfFields(first)).containsAll(dependencies);
                assertThat(valuesOfFields(second)).containsAll(dependencies);
            }
        }
    }

    private static List<Object> valuesOfFields(Object action) {
        return Arrays.stream(action.getClass().getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .map(field -> ReflectionTestUtils.getField(action, field.getName()))
                .toList();
    }

    /** The dependency-injection entry point: the only public constructor, which Spring calls. */
    private static Constructor<?> injectionConstructor(Class<?> actionClass) {
        assertThat(actionClass.getConstructors()).as("public constructors of %s", actionClass.getName()).hasSize(1);
        Constructor<?> injection = actionClass.getConstructors()[0];
        assertThat(injection.getParameterCount())
                .as("%s should expose a constructor-injection entry point with dependencies", actionClass.getName())
                .isPositive();
        return injection;
    }

    private static Object testDependency(Class<?> dependencyType) {
        if (dependencyType == String.class) {
            return "";
        }
        if (dependencyType == Integer.class || dependencyType == int.class) {
            return 0;
        }
        if (dependencyType == Long.class || dependencyType == long.class) {
            return 0L;
        }
        if (dependencyType == Boolean.class || dependencyType == boolean.class) {
            return false;
        }
        return mock(dependencyType);
    }

    private static Stream<Class<?>> constructorInjectedActions() throws IOException {
        try (Stream<Path> sourceFiles = CdsTransferActionTestSources.actions()) {
            return sourceFiles
                    .map(CdsTransferConstructorInjectionUnitTest::sourcePathToClass)
                    .filter(CdsTransferConstructorInjectionUnitTest::isConcreteClass)
                    .sorted(Comparator.comparing(Class::getName))
                    .toList()
                    .stream();
        }
    }

    private static Class<?> sourcePathToClass(Path path) {
        String relativeClassName = DEMOGRAPHIC_SOURCE_DIR.relativize(path).toString()
                .replace('/', '.')
                .replace('\\', '.')
                .replaceAll("\\.java$", "");
        try {
            return Class.forName(DEMOGRAPHIC_PACKAGE + "." + relativeClassName);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("Unable to load action class for " + path, e);
        }
    }

    private static boolean isConcreteClass(Class<?> actionClass) {
        int modifiers = actionClass.getModifiers();
        return !actionClass.isInterface() && !Modifier.isAbstract(modifiers);
    }
}
