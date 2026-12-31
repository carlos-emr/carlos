/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * Without a {@link BindingResult} a form with a mistake is refused before the handler. A handler that takes one gets the
 * form all the same and has to ask it: otherwise nobody hears of the mistake, and the form is saved.
 */
@DisplayName("Handlers that take the mistakes of a form")
@Tag("unit")
class FormProblemsUnitTest {

    @Test
    @DisplayName("should ask for the mistakes that they take")
    void shouldUseTheProblems_inEveryHandlerThatTakesThem() {
        List<Method> taking = PageControllers.all().stream().flatMap(FormProblemsUnitTest::handlers).toList();

        assertThat(taking).as("handlers that take a BindingResult").hasSizeGreaterThan(3);
        assertThat(taking).filteredOn(handler -> !usesProblems(handler)).isEmpty();
    }

    @Test
    @DisplayName("should tell a handler that asks from one that does not")
    void shouldFindTheDifference_betweenTwoHandlers() {
        assertThat(handlers(Two.class)).hasSize(3).allSatisfy(handler -> assertThat(usesProblems(handler))
                .as(handler.getName()).isEqualTo(handler.getName().startsWith("asks")));
    }

    private static Stream<Method> handlers(Class<?> controller) {
        return Arrays.stream(controller.getDeclaredMethods())
                .filter(method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)
                        && List.of(method.getParameterTypes()).contains(BindingResult.class));
    }

    /** Whether the compiled code reads the argument at all, for itself or to give it to somebody else. */
    private static boolean usesProblems(Method handler) {
        List<Class<?>> arguments = List.of(handler.getParameterTypes());
        // Number 0 is the controller, and a long or double takes two numbers.
        int place = 1 + arguments.stream().takeWhile(type -> type != BindingResult.class)
                .mapToInt(type -> type == long.class || type == double.class ? 2 : 1).sum();
        String signature = MethodType.methodType(handler.getReturnType(), arguments).toMethodDescriptorString();
        return code(handler.getDeclaringClass()).methods().stream()
                .filter(method -> method.methodName().equalsString(handler.getName())
                        && method.methodType().equalsString(signature))
                .flatMap(method -> method.code().orElseThrow().elementStream())
                .anyMatch(element -> element instanceof LoadInstruction load && load.slot() == place);
    }

    private static ClassModel code(Class<?> type) {
        try (InputStream code = type.getResourceAsStream(type.getName().substring(type.getPackageName().length() + 1) + ".class")) {
            return ClassFile.of().parse(code.readAllBytes());
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }

    @SuppressWarnings("unused")
    private static final class Two {

        @PostMapping("/asks")
        String asks(long number, BindingResult problems, PageMessages messages) {
            messages.addErrors(problems);
            return problems.hasErrors() ? "again" : "done";
        }

        @PostMapping("/asks-later")
        Stream<String> asksLater(String form, BindingResult problems) {
            return Stream.of(form).filter(text -> problems.hasErrors());
        }

        @PostMapping("/forgets")
        String forgets(long number, BindingResult problems, PageMessages messages) {
            return messages.hasErrors() ? "again" : "done";
        }
    }
}
