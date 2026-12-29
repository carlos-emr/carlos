/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The published addresses of the pages, compared with the recorded table, and what must hold for each of them.
 *
 * <p>The table is what bookmarks, installed eForms, the firewall rules and the browser checks rely on. A
 * change is made on purpose: run this test with {@code -Dcarlos.updateRouteSnapshot=true} and commit the
 * table together with the change.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Page addresses")
class PageRouteTableUnitTest {

    private static final Path TABLE = Path.of("src/test/resources/mvc/page-routes.tsv");
    private static final Path WEB_ROOT = Path.of("src/main/webapp");

    /** Addresses of other servlets and filters that a page hands over to. */
    private static final Set<String> OTHER_SERVLETS = Set.of("/", "/index", "/form/createpdf", "/eform/createpdf");

    private static GenericWebApplicationContext pages;
    private static Map<RequestMappingInfo, HandlerMethod> handlers;

    @BeforeAll
    static void readMappings() {
        pages = PageServletFixture.createContext(new MockServletContext(), null, PageControllers.all());
        handlers = pages.getBean(PageHandlerMapping.class).getHandlerMethods();
    }

    @AfterAll
    static void close() {
        pages.close();
    }

    @Test
    @DisplayName("should match the recorded table")
    void shouldMatchRecordedTable_forEveryAddress() throws IOException {
        List<String> rows = rows();
        List<String> recorded = Files.exists(TABLE) ? Files.readAllLines(TABLE) : List.of();
        List<String> introduction = recorded.stream().takeWhile(line -> line.startsWith("#")).toList();
        if (Boolean.getBoolean("carlos.updateRouteSnapshot")) {
            List<String> table = new ArrayList<>(introduction);
            table.addAll(rows);
            Files.write(TABLE, table);
        }

        assertThat(recorded.subList(introduction.size(), recorded.size())).containsExactlyElementsOf(rows);
    }

    @Test
    @DisplayName("should build a new controller for every request")
    void shouldBuildNewController_forEveryRequest() {
        List<String> shared = new ArrayList<>();
        for (String name : pages.getBeanNamesForAnnotation(PageController.class)) {
            if (!pages.getBeanDefinition(name).isPrototype()) {
                shared.add(name);
            }
        }

        assertThat(shared).as("controllers that would mix the data of two requests").isEmpty();
    }

    @Test
    @DisplayName("should have a file for every page an outcome draws")
    void shouldHaveFile_forEveryView() {
        Set<String> missing = new TreeSet<>();
        outcomes((handler, outcome) -> {
            if (!outcome.view().isEmpty() && !Files.isRegularFile(WEB_ROOT.resolve(path(outcome.view()).substring(1)))) {
                missing.add(handler + " -> " + outcome.view());
            }
        });

        assertThat(missing).isEmpty();
    }

    @Test
    @DisplayName("should have an address for every forward and redirect")
    void shouldHaveAddress_forEveryForwardAndRedirect() {
        Set<String> known = new TreeSet<>(OTHER_SERVLETS);
        handlers.keySet().forEach(info -> known.addAll(info.getPatternValues()));
        Set<String> missing = new TreeSet<>();
        outcomes((handler, outcome) -> {
            String target = path(outcome.forward() + outcome.redirect());
            if (!target.isEmpty() && !known.contains(target)) {
                missing.add(handler + " -> " + target);
            }
        });

        assertThat(missing).isEmpty();
    }

    /** One row for each address and handler, as described at the top of the table. */
    private static List<String> rows() {
        Map<String, String> rows = new TreeMap<>();
        handlers.forEach((info, handler) -> {
            Method method = handler.getMethod();
            String methods = info.getMethodsCondition().getMethods().stream().map(Enum::name).sorted()
                    .collect(Collectors.joining(","));
            for (String address : info.getPatternValues()) {
                rows.put(address + "\t" + methods, String.join("\t", address, methods,
                        handler.getBeanType().getName() + "#" + method.getName(), flags(handler),
                        targets(method)));
            }
        });
        return List.copyOf(rows.values());
    }

    private static String flags(HandlerMethod handler) {
        List<String> flags = new ArrayList<>();
        if (handler.hasMethodAnnotation(BarePage.class)) {
            flags.add("bare");
        }
        if (UploadReceiver.class.isAssignableFrom(handler.getBeanType())) {
            flags.add("uploads");
        }
        for (Outcome outcome : handler.getMethod().getAnnotationsByType(Outcome.class)) {
            if (outcome.onFailure()) {
                flags.add("on-failure:" + outcome.name());
            }
        }
        return flags.isEmpty() ? "-" : String.join(" ", flags);
    }

    private static String targets(Method method) {
        List<String> targets = new ArrayList<>();
        for (Outcome outcome : method.getAnnotationsByType(Outcome.class)) {
            String target;
            if (!outcome.view().isEmpty()) {
                target = "view:" + outcome.view();
            } else if (!outcome.forward().isEmpty()) {
                target = "forward:" + outcome.forward();
            } else if (!outcome.redirect().isEmpty()) {
                target = "redirect:" + outcome.redirect();
            } else if (outcome.status() != 0) {
                target = "status:" + outcome.status();
            } else {
                target = "error:" + outcome.error();
            }
            targets.add(outcome.name() + "=" + target);
        }
        Collections.sort(targets);
        return targets.isEmpty() ? "-" : String.join(" ", targets);
    }

    private static void outcomes(OutcomeVisitor visitor) {
        handlers.values().forEach(handler -> {
            for (Outcome outcome : handler.getMethod().getAnnotationsByType(Outcome.class)) {
                visitor.visit(handler.getBeanType().getName() + "#" + handler.getMethod().getName(), outcome);
            }
        });
    }

    private static String path(String target) {
        int query = target.indexOf('?');
        return query < 0 ? target : target.substring(0, query);
    }

    @FunctionalInterface
    private interface OutcomeVisitor {
        void visit(String handler, Outcome outcome);
    }
}
