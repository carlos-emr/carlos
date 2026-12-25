/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;

import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import jakarta.inject.Inject;

/**
 * Every component-scanned bean that has a {@link Clock} injected names the one it wants.
 *
 * <p>The HRM, OLIS, ONE ID and eReferral application contexts each define a {@code java.time.Clock}
 * bean ({@code hrmClock}, {@code olisClock}, {@code oneIdClock}, {@code smartClock}). Before
 * {@code oneIdClock} was marked primary, a constructor or field that asked for a {@code Clock} without
 * {@link Qualifier} left Spring several candidates and the whole web application failed to start:
 * {@code OneIdSecurityAuditService} did exactly that, and every page of an installed CARLOS answered
 * 404. The primary mark now hides the same mistake instead, handing the bean the ONE ID clock whatever
 * its own context defines, so every component still names the clock it wants: in its constructor, and
 * in every field and method that Spring injects, those it inherits included. Scanning the classes
 * rather than starting the context catches a lazy bean too.</p>
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("contract")
@DisplayName("Clock injection qualifier contract")
class ClockInjectionQualifierContractUnitTest {

    private static final String BASE_PACKAGE = "io.github.carlos_emr.carlos";

    private static List<Class<?>> components() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(true);
        ClassLoader loader = ClockInjectionQualifierContractUnitTest.class.getClassLoader();
        List<Class<?>> components = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents(BASE_PACKAGE)) {
            // Loaded without initialising: no static block of a scanned class runs.
            components.add(Class.forName(candidate.getBeanClassName(), false, loader));
        }
        return components;
    }

    /**
     * @param type a component class
     * @return the constructors Spring may call: those marked for injection, else the only one; none
     *         when Spring falls back to a no-argument constructor
     */
    private static List<Constructor<?>> injectedConstructors(Class<?> type) {
        Constructor<?>[] constructors = type.getDeclaredConstructors();
        List<Constructor<?>> autowired = Arrays.stream(constructors)
                .filter(ClockInjectionQualifierContractUnitTest::isInjected).toList();
        if (!autowired.isEmpty()) {
            return autowired;
        }
        return constructors.length == 1 ? List.of(constructors[0]) : List.of();
    }

    /** Spring reads {@code @Inject} as it does {@code @Autowired}. */
    private static boolean isInjected(AnnotatedElement member) {
        return member.isAnnotationPresent(Autowired.class) || member.isAnnotationPresent(Inject.class);
    }

    private static List<String> unqualifiedParameters(Class<?> type, Executable injected) {
        return Arrays.stream(injected.getParameters())
                .filter(parameter -> Clock.class.equals(parameter.getType()) && !parameter.isAnnotationPresent(Qualifier.class))
                .map(parameter -> type.getName() + " " + injected.getName() + " parameter " + parameter.getName()).toList();
    }

    private static List<String> unqualifiedClocks(Class<?> type) {
        List<String> found = new ArrayList<>();
        for (Constructor<?> constructor : injectedConstructors(type)) {
            found.addAll(unqualifiedParameters(type, constructor));
        }
        // Spring injects what a superclass declares too, whether or not that class is a component.
        for (Class<?> declaring = type; declaring != null; declaring = declaring.getSuperclass()) {
            for (Field field : declaring.getDeclaredFields()) {
                if (Clock.class.equals(field.getType()) && isInjected(field) && !field.isAnnotationPresent(Qualifier.class)) {
                    found.add(type.getName() + " field " + field.getName());
                }
            }
            for (Method method : declaring.getDeclaredMethods()) {
                if (isInjected(method)) {
                    found.addAll(unqualifiedParameters(type, method));
                }
            }
        }
        return found;
    }

    @Test
    @DisplayName("no component-scanned bean asks for an unnamed Clock")
    void shouldNameTheClock_forEveryComponentThatInjectsOne() throws Exception {
        List<Class<?>> components = components();
        List<String> unqualified = components.stream().flatMap(type -> unqualifiedClocks(type).stream()).toList();

        assertThat(components).as("the scan found the application's components").hasSizeGreaterThan(100)
                .contains(OneIdSecurityAuditService.class);
        assertThat(unqualified).as("Clock injection points without @Qualifier").isEmpty();
    }

    @Test
    @DisplayName("every way of injecting a Clock is looked at, inherited ones included")
    void shouldFindUnnamedClock_forEveryInjectionPoint() {
        assertThat(unqualifiedClocks(ByConstructor.class)).hasSize(1);
        assertThat(unqualifiedClocks(ByMember.class)).hasSize(2)
                .anyMatch(found -> found.endsWith(" field clock"))
                .anyMatch(found -> found.contains(" setClock parameter "));
        assertThat(unqualifiedClocks(Inheriting.class)).hasSize(2)
                .allMatch(found -> found.startsWith(Inheriting.class.getName()));
        assertThat(unqualifiedClocks(Named.class)).isEmpty();
    }

    /** Not components (the scan asks for an annotation): only what the check above looks at. */
    private static class ByConstructor {
        ByConstructor() {
        }

        @Inject
        ByConstructor(Clock clock) {
        }
    }

    private static class ByMember {
        @Inject
        private Clock clock;

        @Autowired
        void setClock(Clock value) {
            clock = value;
        }
    }

    private static class Inheriting extends ByMember {
    }

    private static class Named {
        @Autowired
        @Qualifier("oneIdClock")
        private Clock clock;

        /** Nothing injects this one. */
        void useClock(Clock value) {
            clock = value;
        }

        @Autowired
        void setClock(@Qualifier("oneIdClock") Clock value) {
            clock = value;
        }
    }

    @Test
    @DisplayName("the ONE ID audit service asks for the ONE ID clock")
    void shouldInjectOneIdClock_forOneIdSecurityAuditService() {
        Set<String> qualifiers = new HashSet<>();
        for (Constructor<?> constructor : injectedConstructors(OneIdSecurityAuditService.class)) {
            for (Parameter parameter : constructor.getParameters()) {
                if (Clock.class.equals(parameter.getType())) {
                    Qualifier qualifier = parameter.getAnnotation(Qualifier.class);
                    qualifiers.add(qualifier == null ? "(no qualifier)" : qualifier.value());
                }
            }
        }

        assertThat(qualifiers).containsExactly("oneIdClock");
    }
}
