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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockServletContext;
import org.springframework.stereotype.Controller;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit coverage for the constructor injection of the CDS page classes and for the objects that the page servlet gets.
 *
 * @since 2026-06-01
 */
@DisplayName("CDS page class constructor injection")
@Tag("unit")
@Tag("web")
@Tag("demographic")
class CdsTransferConstructorInjectionUnitTest extends CarlosWebTestBase {

    @ParameterizedTest(name = "{0}")
    @MethodSource("pageClasses")
    @DisplayName("should instantiate page classes with constructor dependencies")
    void shouldInstantiate_withConstructorDependencies(Class<?> pageClass) throws Exception {
        Constructor<?> constructor = injectionConstructor(pageClass);
        Object[] dependencies = Arrays.stream(constructor.getParameterTypes())
                .map(CdsTransferConstructorInjectionUnitTest::testDependency)
                .toArray();

        Object page = constructor.newInstance(dependencies);

        assertThat(page).isInstanceOf(pageClass);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pageClasses")
    @DisplayName("should answer two requests with two objects of a @PageController or with the one object of a @Controller")
    void shouldAnswerTwoRequests_withTheObjectsOfItsForm(Class<?> pageClass) {
        assertThat(PageRoutes.of(pageClass)).as("addresses of %s", pageClass.getName()).isNotEmpty();
        try (var root = new GenericApplicationContext()) {
            List<Object> dependencies = new ArrayList<>();
            for (Class<?> type : injectionConstructor(pageClass).getParameterTypes()) {
                dependencies.add(testDependency(type));
                root.getBeanFactory().registerSingleton(type.getName(), dependencies.getLast());
            }
            root.refresh();
            try (var pages = PageServletFixture.createContext(new MockServletContext(), root, List.of(pageClass))) {
                Object first = pages.getBean(pageClass);
                Object second = pages.getBean(pageClass);

                var forTheSecondRequest = assertThat(second).as("the object for a second request to %s", pageClass.getName());
                if (AnnotatedElementUtils.hasAnnotation(pageClass, Controller.class)) {
                    forTheSecondRequest.isSameAs(first);
                } else {
                    forTheSecondRequest.isNotSameAs(first);
                }
                assertThat(valuesOfFields(first)).containsAll(dependencies);
                assertThat(valuesOfFields(second)).containsAll(dependencies);
            }
        }
    }

    private static List<Object> valuesOfFields(Object page) {
        return Arrays.stream(page.getClass().getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .map(field -> ReflectionTestUtils.getField(page, field.getName()))
                .toList();
    }

    /** The dependency-injection entry point: the only public constructor, which Spring calls. */
    private static Constructor<?> injectionConstructor(Class<?> pageClass) {
        assertThat(pageClass.getConstructors()).as("public constructors of %s", pageClass.getName()).hasSize(1);
        Constructor<?> injection = pageClass.getConstructors()[0];
        assertThat(injection.getParameterCount())
                .as("%s should expose a constructor-injection entry point with dependencies", pageClass.getName())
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

    private static List<Class<?>> pageClasses() throws IOException {
        return CdsTransferPageClasses.all();
    }
}
