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

import io.github.carlos_emr.carlos.app.mvc.PageController;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;

/**
 * Regression coverage for the dependency injection of the CDS page classes and for the form of each: a
 * {@code @PageController} gives every request an object of its own, the one object of a {@code @Controller} answers all.
 *
 * @since 2026-05-31
 */
@DisplayName("CDS page class injection regression tests")
@Tag("unit")
@Tag("demographic")
class CdsTransferInjectionRegressionTest {

    /**
     * Matches a field declaration initialized from {@code SpringUtils.getBean(...)}.
     *
     * <p>Applied to a whole normalized statement (see {@link #fieldGetBeanViolations(Path, String)}),
     * not to one physical line, so wrapping the initializer onto its own line does not hide the shim.
     */
    private static final Pattern FIELD_PREFIX =
            Pattern.compile(
                    "^(?:(?:private|protected|public)\\s++)?(?:(?:static|final|transient)\\s++)*+[A-Z]");

    private static boolean fieldInitializedFromSpring(String statement) {
        if (!FIELD_PREFIX.matcher(statement).find()) return false;
        int assignment = statement.indexOf('=');
        if (assignment < 0) return false;
        String initializer = statement.substring(assignment + 1).stripLeading();
        if (initializer.startsWith("(")) {
            int castEnd = initializer.indexOf(')');
            if (castEnd < 0) return false;
            initializer = initializer.substring(castEnd + 1).stripLeading();
        }
        return initializer.startsWith("SpringUtils.getBean(");
    }

    @Test
    @DisplayName("should use constructor injection instead of SpringUtils field shims")
    void shouldUseConstructorInjection_whenDemographicControllersNeedSpringBeans() throws IOException {
        List<String> violations;
        try (Stream<Path> sourceFiles = CdsTransferPageClasses.sources()) {
            violations =
                    sourceFiles
                            .flatMap(CdsTransferInjectionRegressionTest::fieldGetBeanViolations)
                            .toList();
        }

        assertThat(violations)
                .as(
                        "all CDS importer/exporter page classes should receive Spring beans through"
                                + " constructors")
                .isEmpty();
    }

    @Test
    @DisplayName("should hold every CDS page class to the rules of the form that it declares")
    void shouldFollowTheRulesOfItsForm_inEveryPageClass() throws IOException {
        assertThat(CdsTransferPageClasses.all().stream().flatMap(CdsTransferInjectionRegressionTest::brokenRules)).isEmpty();
    }

    @Test
    @DisplayName("should name every rule that a page class of either form breaks")
    void shouldNameEveryBrokenRule_forAPageClassOfEitherForm() {
        assertThat(brokenRules(PerRequest.class)).isEmpty();
        assertThat(brokenRules(PerRequestButShared.class)).containsExactly(
                "PerRequestButShared has 2 constructors",
                "PerRequestButShared is a @PageController but no prototype");
        assertThat(brokenRules(Shared.class)).isEmpty();
        assertThat(brokenRules(SharedWithState.class)).containsExactly(
                "SharedWithState has 2 constructors",
                "SharedWithState is a @Controller with a scope of its own",
                "SharedWithState.patient can change",
                "Base.message can change");
        assertThat(brokenRules(OfNoForm.class)).containsExactly("OfNoForm is neither a @PageController nor a @Controller");
        assertThat(brokenRules(OfBothForms.class)).containsExactly("OfBothForms is a @PageController and a @Controller");
    }

    /**
     * What in a page class breaks the rules of its form. An object of a {@code @PageController} keeps the values of a request in
     * its fields, so each request needs an object of its own. Several requests use the one object of a {@code @Controller} at the
     * same moment, so nothing in it may change.
     */
    private static Stream<String> brokenRules(Class<?> pageClass) {
        String name = pageClass.getSimpleName();
        boolean shared = AnnotatedElementUtils.hasAnnotation(pageClass, Controller.class);
        if (shared == AnnotatedElementUtils.hasAnnotation(pageClass, PageController.class)) {
            return Stream.of(name + (shared ? " is a @PageController and a @Controller" : " is neither a @PageController nor a @Controller"));
        }
        List<String> broken = new ArrayList<>();
        int constructors = pageClass.getDeclaredConstructors().length;
        if (constructors != 1) {
            broken.add(name + " has " + constructors + " constructors");
        }
        Scope scope = AnnotatedElementUtils.findMergedAnnotation(pageClass, Scope.class);
        if (!shared && (scope == null || !ConfigurableBeanFactory.SCOPE_PROTOTYPE.equals(scope.value()))) {
            broken.add(name + " is a @PageController but no prototype");
        }
        if (shared && scope != null) {
            broken.add(name + " is a @Controller with a scope of its own");
        }
        if (shared) {
            fieldsThatCanChange(pageClass).forEach(field -> broken.add(field + " can change"));
        }
        return broken.stream();
    }

    /** The fields that are not final, those of the base classes included. */
    private static Stream<String> fieldsThatCanChange(Class<?> pageClass) {
        return Stream.<Class<?>>iterate(pageClass, type -> type != Object.class, Class::getSuperclass)
                .flatMap(type -> Stream.of(type.getDeclaredFields()))
                .filter(field -> !field.isSynthetic() && !Modifier.isFinal(field.getModifiers()))
                .map(field -> field.getDeclaringClass().getSimpleName() + "." + field.getName());
    }

    @Test
    @DisplayName("should detect SpringUtils field shims with nonstandard indentation")
    void shouldDetectFieldShim_whenIndentationVaries(@TempDir Path tempDir) throws IOException {
        Path sourceFile = tempDir.resolve("TabIndentedController.java");
        Files.writeString(
                sourceFile,
                """
                class TabIndentedController {
                \tprivate final transient SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
                }
                """,
                StandardCharsets.UTF_8);

        assertThat(fieldGetBeanViolations(sourceFile)).containsExactly(sourceFile + ":2");
    }

    @Test
    @DisplayName("should ignore SpringUtils method-local lookups")
    void shouldIgnoreLocalLookup_whenInsideMethod(@TempDir Path tempDir) throws IOException {
        Path sourceFile = tempDir.resolve("LocalLookupController.java");
        Files.writeString(
                sourceFile,
                """
                class LocalLookupController {
                    void execute() {
                        SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
                    }
                }
                """,
                StandardCharsets.UTF_8);

        assertThat(fieldGetBeanViolations(sourceFile)).isEmpty();
    }

    @Test
    @DisplayName("should detect SpringUtils field shims split across lines")
    void shouldDetectFieldShim_whenDeclarationSpansLines(@TempDir Path tempDir) throws IOException {
        Path sourceFile = tempDir.resolve("WrappedDeclarationController.java");
        Files.writeString(
                sourceFile,
                """
                class WrappedDeclarationController {
                    @SuppressFBWarnings(value = "X", justification = "wraps (parens) and a ; too")
                    private final transient SecurityInfoManager securityInfoManager =
                            SpringUtils.getBean(SecurityInfoManager.class);
                }
                """,
                StandardCharsets.UTF_8);

        assertThat(fieldGetBeanViolations(sourceFile)).containsExactly(sourceFile + ":3");
    }

    @Test
    @DisplayName("should ignore SpringUtils lookups inside comments")
    void shouldIgnoreFieldShim_whenOnlyInAComment(@TempDir Path tempDir) throws IOException {
        Path sourceFile = tempDir.resolve("CommentedOutController.java");
        Files.writeString(
                sourceFile,
                """
                class CommentedOutController {
                    // private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
                    /* private SecurityInfoManager other = SpringUtils.getBean(SecurityInfoManager.class); */
                }
                """,
                StandardCharsets.UTF_8);

        assertThat(fieldGetBeanViolations(sourceFile)).isEmpty();
    }

    private static Stream<String> fieldGetBeanViolations(Path path) {
        try {
            return fieldGetBeanViolations(path, Files.readString(path, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Unable to read " + path, e);
        }
    }

    /**
     * Reports every class-body field declaration initialized from {@code SpringUtils.getBean(...)}.
     *
     * <p>The scan works on statements, not physical lines. A declaration a formatter wrapped onto
     * two lines, or one carrying an annotation, is the same banned shim, so a line-at-a-time matcher
     * would let the prohibited pattern back in unnoticed. Comments and string/char literals are
     * skipped so their contents cannot supply a stray {@code ;} or brace, and only statements at
     * brace depth 1 count: the same lookup inside a method body is a permitted local lookup.
     *
     * @param path source file the violations are reported against
     * @param source that file's contents
     * @return {@code path:line} for each violation, line being where the declaration starts
     */
    private static Stream<String> fieldGetBeanViolations(Path path, String source) {
        List<String> violations = new ArrayList<>();
        StringBuilder statement = new StringBuilder();
        int statementLine = 0;
        int line = 1;
        int braceDepth = 0;

        for (int index = 0; index < source.length(); index++) {
            char current = source.charAt(index);
            char next = index + 1 < source.length() ? source.charAt(index + 1) : '\0';

            if (current == '\n') {
                line++;
                appendSeparator(statement);
                continue;
            }
            if (current == '/' && next == '/') {
                int newline = source.indexOf('\n', index);
                // Stop one short of the newline so the branch above still counts the line.
                index = (newline < 0 ? source.length() : newline) - 1;
                continue;
            }
            if (current == '/' && next == '*') {
                int close = source.indexOf("*/", index + 2);
                int end = close < 0 ? source.length() - 1 : close + 1;
                line += countNewlines(source, index, end);
                index = end;
                appendSeparator(statement);
                continue;
            }
            if (current == '"' || current == '\'') {
                int end = endOfLiteral(source, index);
                line += countNewlines(source, index, end);
                index = end;
                // The literal's contents cannot be part of a declaration; keep the statement
                // well-formed (balanced parens for annotation skipping) without them.
                appendSeparator(statement);
                continue;
            }
            if (braceDepth == 1 && statement.isEmpty() && current == '@') {
                // Annotations precede the declaration they document; drop them so the reported
                // line is the declaration's own and the pattern still anchors at its start.
                int end = endOfAnnotation(source, index);
                line += countNewlines(source, index, end);
                index = end;
                continue;
            }
            if (current == '{' || current == '}') {
                braceDepth += current == '{' ? 1 : -1;
                // A member body or initializer block is not the single field declaration scanned
                // for.
                statement.setLength(0);
                continue;
            }
            if (current == ';') {
                if (braceDepth == 1 && fieldInitializedFromSpring(statement.toString().trim())) {
                    violations.add(path + ":" + statementLine);
                }
                statement.setLength(0);
                continue;
            }
            if (braceDepth == 1) {
                if (statement.isEmpty()) {
                    if (Character.isWhitespace(current)) {
                        continue;
                    }
                    statementLine = line;
                }
                statement.append(current);
            }
        }

        return violations.stream();
    }

    private static void appendSeparator(StringBuilder statement) {
        if (!statement.isEmpty() && statement.charAt(statement.length() - 1) != ' ') {
            statement.append(' ');
        }
    }

    /** Returns the index of the last character of the literal starting at {@code start}. */
    private static int endOfLiteral(String source, int start) {
        char quote = source.charAt(start);
        for (int index = start + 1; index < source.length(); index++) {
            char current = source.charAt(index);
            if (current == '\\') {
                index++;
            } else if (current == quote) {
                return index;
            }
        }
        return source.length() - 1;
    }

    /**
     * Returns the index of the last character of the annotation starting at {@code start},
     * including its parenthesized arguments when present.
     */
    private static int endOfAnnotation(String source, int start) {
        int index = start + 1;
        while (index < source.length()
                && (Character.isJavaIdentifierPart(source.charAt(index))
                        || source.charAt(index) == '.')) {
            index++;
        }
        int argumentStart = index;
        while (argumentStart < source.length()
                && Character.isWhitespace(source.charAt(argumentStart))) {
            argumentStart++;
        }
        if (argumentStart >= source.length() || source.charAt(argumentStart) != '(') {
            return index - 1;
        }
        int depth = 0;
        for (index = argumentStart; index < source.length(); index++) {
            char current = source.charAt(index);
            if (current == '"' || current == '\'') {
                // Justification strings routinely contain parentheses; skip them wholesale.
                index = endOfLiteral(source, index);
            } else if (current == '(') {
                depth++;
            } else if (current == ')' && --depth == 0) {
                return index;
            }
        }
        return source.length() - 1;
    }

    private static int countNewlines(String source, int start, int end) {
        int count = 0;
        for (int index = start; index <= end && index < source.length(); index++) {
            if (source.charAt(index) == '\n') {
                count++;
            }
        }
        return count;
    }

    /** Keeps the values of one request, which its form allows. */
    @PageController
    private static class PerRequest {
        String patient;
    }

    @PageController
    @Scope(ConfigurableBeanFactory.SCOPE_SINGLETON)
    private static class PerRequestButShared {
        final String patient;

        PerRequestButShared() {
            this("FAKE-1");
        }

        PerRequestButShared(String patient) {
            this.patient = patient;
        }
    }

    @Controller
    private static class Shared {
        final String title = "FAKE title";
    }

    private abstract static class Base {
        String message;
    }

    @Controller
    @Scope(ConfigurableBeanFactory.SCOPE_SINGLETON)
    private static class SharedWithState extends Base {
        final String title;
        String patient;

        SharedWithState() {
            this("FAKE title");
        }

        SharedWithState(String title) {
            this.title = title;
        }
    }

    private static class OfNoForm {}

    @PageController
    @Controller
    private static class OfBothForms {}
}
