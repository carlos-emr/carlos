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

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import io.github.carlos_emr.carlos.test.support.ApplicationBeans;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.DependencyDescriptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.MethodParameter;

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
        ApplicationBeans application = ApplicationBeans.read(FormEngineWiringUnitTest.class);
        DefaultListableBeanFactory beans = application.definitions();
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
                application.problem(name, new DependencyDescriptor(new MethodParameter(constructor, index), true)).ifPresent(problems::add);
            }
        }
        assertThat(problems).isEmpty();
        // An empty scan would pass without having looked at anything.
        assertThat(checked).hasSizeGreaterThan(FEWEST_BEANS);
    }

    private static Constructor<?> constructor(Class<?> type) {
        Constructor<?>[] all = type.getDeclaredConstructors();
        if (all.length == 1) return all[0];
        List<Constructor<?>> marked = Arrays.stream(all).filter(one -> one.isAnnotationPresent(Autowired.class)).toList();
        assertThat(marked).as("@Autowired constructors of %s, which has %d constructors", type.getSimpleName(), all.length).hasSize(1);
        return marked.get(0);
    }
}
