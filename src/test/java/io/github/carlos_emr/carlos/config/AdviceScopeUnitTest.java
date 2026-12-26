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
package io.github.carlos_emr.carlos.config;

import io.github.carlos_emr.carlos.demographic.cds.security.CdsFreshAuthorizationReadAspect;
import io.github.carlos_emr.carlos.webserv.rest.util.WebServiceLoggingAdvice;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import org.aspectj.lang.annotation.Around;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.MethodMatcher;
import org.springframework.aop.aspectj.AspectJExpressionPointcut;
import org.springframework.util.ClassUtils;

import static org.assertj.core.api.Assertions.assertThat;

/** Record the full target/method pairs, including calls via an interface, before removing the weaver. */
@Tag("unit")
class AdviceScopeUnitTest {

    @Test
    void shouldMatchRecordedMethods_acrossAllApplicationClasses() throws Exception {
        MethodMatcher audit = pointcut(WebServiceLoggingAdvice.class);
        MethodMatcher fresh = pointcut(CdsFreshAuthorizationReadAspect.class);
        Set<String> matches = new TreeSet<>();
        Path root = Path.of(WebServiceLoggingAdvice.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".class")).toList()) {
                String name = root.relativize(file).toString().replace(File.separatorChar, '.');
                Class<?> type = Class.forName(name.substring(0, name.length() - ".class".length()),
                        false, getClass().getClassLoader());
                for (Method method : methods(type)) {
                    if (audit.matches(method, type)) {
                        matches.add("REST " + type.getName() + " " + method);
                    }
                    if (fresh.matches(method, type)) {
                        matches.add("CDS " + type.getName() + " " + method);
                    }
                }
            }
        }
        Files.write(Path.of("target/advised-methods.txt"), matches);
        assertThat(matches).containsExactlyElementsOf(Files.readAllLines(Path.of("src/test/resources/advised-methods.txt")));
    }

    private static Set<Method> methods(Class<?> type) {
        Set<Method> methods = new HashSet<>(Arrays.asList(type.getMethods()));
        methods.addAll(Arrays.asList(type.getDeclaredMethods()));
        for (Class<?> contract : ClassUtils.getAllInterfacesForClass(type)) {
            methods.addAll(Arrays.asList(contract.getMethods()));
        }
        return methods;
    }

    private static MethodMatcher pointcut(Class<?> aspect) {
        var pointcut = new AspectJExpressionPointcut();
        String expression = Arrays.stream(aspect.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Around.class))
                .findFirst().orElseThrow().getAnnotation(Around.class).value();
        pointcut.setExpression(expression);
        return pointcut;
    }
}
