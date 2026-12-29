/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Phaser;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ApplicationBeans;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.core.MethodParameter;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Asks the start-up configuration of CARLOS whether Spring can build every page controller. A controller is built when
 * somebody opens its page: without this check, an argument that no bean or more than one bean fits fails that request
 * and not the start of the server.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Page controller wiring")
class PageControllerWiringUnitTest {

    /** Fewer than there are. A check that found nothing to look at would pass as well. */
    private static final int AT_LEAST = 600;

    private static ApplicationBeans application;

    @BeforeAll
    static void readTheConfiguration() throws Exception {
        application = ApplicationBeans.read(PageControllerWiringUnitTest.class);
    }

    @Test
    void shouldFindOneBean_forEverythingAControllerIsGiven() {
        List<Class<?>> controllers = PageControllers.all();

        assertThat(controllers.stream().flatMap(controller -> given(controller).stream())).hasSizeGreaterThan(AT_LEAST);
        assertThat(controllers.stream().flatMap(controller -> problems(controller).stream())).isEmpty();
    }

    @Test
    void shouldNameTheArgument_thatNoBeanOrSeveralBeansFit() {
        assertThat(problems(Broken.class)).satisfiesExactly(
                nothing -> assertThat(nothing).isEqualTo("Broken needs one Phaser \"unknown\" but finds []"),
                several -> assertThat(several).startsWith("Broken needs one Filter \"anyFilter\" but finds [").contains(", "),
                later -> assertThat(later).isEqualTo("Broken needs one Phaser \"later\" but finds []"),
                field -> assertThat(field).isEqualTo("Broken needs one Phaser \"field\" but finds []"));
        assertThat(problems(Unclear.class)).containsExactly("Unclear has no constructor that Spring would choose");
    }

    private static List<String> problems(Class<?> controller) {
        String name = controller.getSimpleName();
        if (constructor(controller).isEmpty()) {
            return List.of(name + " has no constructor that Spring would choose");
        }
        return given(controller).stream().flatMap(wanted -> application.problem(name, wanted).stream()).toList();
    }

    /** What Spring gives to a new controller: the arguments of its constructor and of the marked methods, the marked fields. */
    private static List<DependencyDescriptor> given(Class<?> controller) {
        List<DependencyDescriptor> given = new ArrayList<>();
        constructor(controller).ifPresent(chosen -> given.addAll(arguments(chosen)));
        for (Class<?> type = controller; type != Object.class; type = type.getSuperclass()) {
            for (Method method : type.getDeclaredMethods()) {
                if (method.isAnnotationPresent(Autowired.class)) {
                    given.addAll(arguments(method));
                }
            }
            for (Field field : type.getDeclaredFields()) {
                if (field.isAnnotationPresent(Autowired.class)) {
                    given.add(new DependencyDescriptor(field, true));
                }
            }
        }
        return given;
    }

    private static List<DependencyDescriptor> arguments(Executable called) {
        List<DependencyDescriptor> arguments = new ArrayList<>();
        for (int index = 0; index < called.getParameterCount(); index++) {
            arguments.add(new DependencyDescriptor(MethodParameter.forExecutable(called, index), true));
        }
        return arguments;
    }

    /** The one that Spring takes: the marked one, else the only one, else the one without arguments. */
    private static Optional<Constructor<?>> constructor(Class<?> controller) {
        List<Constructor<?>> all = List.of(controller.getDeclaredConstructors());
        List<Constructor<?>> marked = all.stream().filter(one -> one.isAnnotationPresent(Autowired.class)).toList();
        if (!marked.isEmpty() || all.size() == 1) {
            return Stream.concat(marked.stream(), all.stream()).findFirst().filter(_ -> marked.size() < 2);
        }
        return all.stream().filter(one -> one.getParameterCount() == 0).findFirst();
    }

    /** Asks for what no bean or more than one bean can be. */
    private static final class Broken {

        @Autowired
        private Phaser field;

        Broken(Phaser unknown, Filter anyFilter, SecurityInfoManager known) {
        }

        @Autowired
        void setLater(Phaser later) {
        }
    }

    /** Two constructors, and nothing says which one is for Spring. */
    private static final class Unclear {

        Unclear(Phaser first) {
        }

        Unclear(Clock second) {
        }
    }
}
