/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.commn.web.OscarSpringContextLoader;
import io.github.carlos_emr.carlos.test.support.ShrinkingList;
import io.github.carlos_emr.carlos.utility.ContextStartupListener;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.web.OscarSessionListener;
import io.github.carlos_emr.carlos.webserv.SoapServlet;
import io.github.carlos_emr.carlos.webserv.rest.RestServlet;

import jakarta.servlet.ServletContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.springframework.web.context.support.WebApplicationContextUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a class needs stands in its constructor. The classes that fetch it with {@code SpringUtils.getBean} or from the
 * servlet context instead are recorded in a list that can only get shorter. After a repair
 * {@code mvn test -Dtest=BeanLookupsUnitTest -Dcarlos.shortenLists=true} takes them off it.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@DisplayName("Classes that fetch their beans themselves")
class BeanLookupsUnitTest {

    private static final ShrinkingList LIST = new ShrinkingList(Path.of("src/test/resources/mvc/classes-that-fetch-beans.txt"));
    private static final String LOOKUP = CompiledClasses.name(SpringUtils.class);
    private static final String CONTEXT_LOOKUP = CompiledClasses.name(WebApplicationContextUtils.class);

    /** Classes that go on fetching beans, with the reason: a published static entry, or an object that Spring cannot make. */
    private static final Map<Class<?>, String> STAYS = Map.of(
            ContextStartupListener.class, "Tomcat makes the listener before there is a Spring context",
            OscarSessionListener.class, "Tomcat makes the listener",
            OscarSpringContextLoader.class, "Makes the Spring context and hands it to SpringUtils",
            PageContextListener.class, "Tomcat makes the listener, which gives the pages their services",
            RestServlet.class, "Tomcat makes the servlet",
            SoapServlet.class, "Tomcat makes the servlet");

    @Test
    @DisplayName("should find no class beyond the recorded ones")
    void shouldFindNothingNew_inTheApplication() throws IOException {
        CompiledClasses classes = new CompiledClasses();
        assertThat(classes.names()).hasSizeGreaterThan(5_000);
        Set<String> found = classes.names().stream().filter(type -> !type.startsWith(LOOKUP) && fetches(classes, type))
                .map(type -> type.replaceFirst("\\$.*", "").replace('/', '.')).collect(Collectors.toCollection(TreeSet::new));

        Set<String> staying = STAYS.keySet().stream().map(Class::getName).collect(Collectors.toSet());
        assertThat(found).as("Classes that need their exception").containsAll(staying);
        found.removeAll(staying);
        LIST.compare(found);
    }

    @Test
    @DisplayName("should see a lookup in a method, a lambda and a method reference, and one in the servlet context")
    void shouldSeeLookup_whereverItStands() {
        CompiledClasses classes = new CompiledClasses(BeanLookupsUnitTest.class);

        assertThat(classes.names().stream().filter(type -> type.startsWith(CompiledClasses.name(BeanLookupsUnitTest.class) + "$"))
                .filter(type -> fetches(classes, type)).map(type -> type.substring(type.indexOf('$') + 1)))
                .containsExactlyInAnyOrder("InMethod", "InLambda", "InReference", "InServletContext");
    }

    private static boolean fetches(CompiledClasses classes, String type) {
        return classes.node(type).methods.stream().flatMap(method -> Arrays.stream(method.instructions.toArray())).anyMatch(BeanLookupsUnitTest::fetches);
    }

    private static boolean fetches(AbstractInsnNode at) {
        return switch (at) {
            case MethodInsnNode call -> isLookup(call.owner, call.name);
            case InvokeDynamicInsnNode dynamic -> Arrays.stream(dynamic.bsmArgs)
                    .anyMatch(argument -> argument instanceof Handle handle && isLookup(handle.getOwner(), handle.getName()));
            default -> false;
        };
    }

    private static boolean isLookup(String owner, String method) {
        return owner.equals(LOOKUP) && method.startsWith("getBean") || owner.equals(CONTEXT_LOOKUP);
    }

    private static class InMethod {
        Object dao() {
            return SpringUtils.getBean(Runnable.class);
        }
    }

    private static class InLambda {
        Supplier<Object> dao() {
            return () -> SpringUtils.getBean("dao");
        }
    }

    private static class InReference {
        Function<Class<Runnable>, Runnable> dao() {
            return SpringUtils::getBean;
        }
    }

    private static class InServletContext {
        Object dao(ServletContext application) {
            return WebApplicationContextUtils.getWebApplicationContext(application).getBean("dao");
        }
    }

    private static class InConstructor {
        private final Runnable dao;

        InConstructor(Runnable dao) {
            this.dao = dao;
        }

        void run() {
            dao.run();
        }
    }
}
