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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.annotation.Annotation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.ClassTemplate;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.platform.commons.support.AnnotationSupport;

/**
 * Surefire writes no test case at all for a parameterized class whose condition is not met: no skip and no warning. The
 * tests of the form storage would then be missing from a run without anyone noticing. Such a class must decide in each test,
 * as {@link StoreDatabase} does.
 */
@Tag("unit")
@DisplayName("Conditions on the tests of the form engine")
class DatabaseConditionUnitTest {
    private static final String ENGINE = "io/github/carlos_emr/carlos/form/engine";

    @Test
    void shouldHaveNoCondition_onParameterizedClasses() throws Exception {
        var templates = testClasses().stream().filter(DatabaseConditionUnitTest::isTemplate).toList();

        assertThat(templates).as("the search finds the tests of the store").contains(MappedStoreIntegrationTest.class);
        assertThat(templates.stream().filter(DatabaseConditionUnitTest::hasCondition).map(Class::getName))
                .as("parameterized classes that vanish from the report when their condition is not met").isEmpty();
    }

    @Test
    void shouldRecognizeEveryCondition_onClass() {
        assertThat(List.of(ByProperty.class, ByDisabled.class, ByOuter.Inner.class)).allMatch(DatabaseConditionUnitTest::hasCondition);
        assertThat(Unconditional.class).matches(type -> isTemplate(type) && !hasCondition(type));
    }

    private static List<Class<?>> testClasses() throws Exception {
        Path root = Path.of("src/test/java");
        var found = new ArrayList<Class<?>>();
        try (Stream<Path> files = Files.walk(root.resolve(ENGINE))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String name = root.relativize(file).toString().replace('\\', '/').replace('/', '.');
                add(Class.forName(name.substring(0, name.length() - ".java".length()), false, DatabaseConditionUnitTest.class.getClassLoader()), found);
            }
        }
        return found;
    }

    /** The examples of this class are not tests of the engine. */
    private static void add(Class<?> type, List<Class<?>> found) {
        if (type == DatabaseConditionUnitTest.class) return;
        found.add(type);
        for (Class<?> member : type.getDeclaredClasses()) add(member, found);
    }

    private static boolean isTemplate(Class<?> type) {
        return AnnotationSupport.isAnnotated(type, ClassTemplate.class);
    }

    /** A condition of an enclosing class counts as well. */
    private static boolean hasCondition(Class<?> type) {
        for (Class<?> each = type; each != null; each = each.getEnclosingClass()) {
            if (AnnotationSupport.isAnnotated(each, Disabled.class)
                    || AnnotationSupport.findRepeatableAnnotations(each, ExtendWith.class).stream().flatMap(extension -> Arrays.stream(extension.value()))
                            .anyMatch(ExecutionCondition.class::isAssignableFrom)) return true;
        }
        return false;
    }

    @EnabledIfSystemProperty(named = "example", matches = ".+")
    private static class ByProperty { }

    @Disabled("example")
    private static class ByDisabled { }

    @Disabled("example")
    private static class ByOuter {
        private static class Inner { }
    }

    @ParameterizedClass
    @ValueSource(ints = 1)
    @Tag("example")
    private static class Unconditional { }
}
