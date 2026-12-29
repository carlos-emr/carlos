/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Request and response are arguments of the handler that needs them. A controller that asks a holder for "the current
 * request", or keeps one of its objects in a field, hides what it depends on and can never be shared between requests.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Request and response in page controllers")
class RequestAsArgumentUnitTest {

    private static final Set<String> HOLDERS = Set.of(
            "io/github/carlos_emr/carlos/app/mvc/CurrentRequest",
            "io/github/carlos_emr/carlos/app/mvc/PageRequestContext",
            "org/springframework/web/context/request/RequestContextHolder");
    private static final List<Class<?>> PER_REQUEST = List.of(
            HttpServletRequest.class, HttpServletResponse.class, HttpSession.class, ServletContext.class);

    @Test
    void shouldAskNoHolder_inAnyControllerOrItsBaseClasses() {
        assertThat(controllers().filter(RequestAsArgumentUnitTest::asksAHolder)).isEmpty();
    }

    @Test
    void shouldKeepNoRequest_inAnyField() {
        assertThat(controllers().flatMap(type -> Stream.of(type.getDeclaredFields()))
                .filter(RequestAsArgumentUnitTest::belongsToARequest)).isEmpty();
    }

    @Test
    void shouldFindBoth_inAControllerThatDoesThem() throws Exception {
        assertThat(asksAHolder(Asking.class)).isTrue();
        assertThat(asksAHolder(Taking.class)).isFalse();
        assertThat(belongsToARequest(Asking.class.getDeclaredField("request"))).isTrue();
        assertThat(belongsToARequest(Asking.class.getDeclaredField("NAMES"))).isFalse();
    }

    /** Every controller with its base classes, nested classes and lambdas. */
    private static Stream<Class<?>> controllers() {
        return PageControllers.all().stream().flatMap(controller -> {
            List<Class<?>> line = new ArrayList<>();
            for (Class<?> type = controller; type != Object.class && type != PageSupport.class; type = type.getSuperclass()) {
                line.add(type);
            }
            return line.stream();
        }).distinct();
    }

    private static boolean belongsToARequest(Field field) {
        return !Modifier.isStatic(field.getModifiers())
                && PER_REQUEST.stream().anyMatch(type -> type.isAssignableFrom(field.getType()));
    }

    /** Whether the compiled code of a class, or of a class inside it, names one of the holders. */
    private static boolean asksAHolder(Class<?> type) {
        String own = type.getName().replace('.', '/');
        return asksAHolder(own) || names(own).anyMatch(name -> name.startsWith(own + "$") && asksAHolder(name));
    }

    private static boolean asksAHolder(String name) {
        return names(name).anyMatch(HOLDERS::contains);
    }

    private static Stream<String> names(String type) {
        List<String> names = new ArrayList<>();
        read(type).constantPool().forEach(entry -> {
            if (entry instanceof ClassEntry named) {
                names.add(named.asInternalName());
            }
        });
        return names.stream();
    }

    private static ClassModel read(String type) {
        try (InputStream code = RequestAsArgumentUnitTest.class.getClassLoader().getResourceAsStream(type + ".class")) {
            return ClassFile.of().parse(code.readAllBytes());
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    private static final class Asking {

        private static final List<String> NAMES = List.of();
        private final HttpServletRequest request = PageRequestContext.current().request();
    }

    private static final class Taking {

        String execute(HttpServletRequest request) {
            return request.getMethod();
        }
    }
}
