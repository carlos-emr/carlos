/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.mock.web.MockServletContext;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;
import org.springframework.web.multipart.MultipartFile;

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

    /**
     * Answers of the form pages that this test cannot follow, and the closed list each of them is taken from. No request
     * can add to those lists: {@code FormViewRoutes} knows the files of the form folder, the catalogue knows the forms.
     */
    private static final Map<String, String> CHOSEN_FROM_A_LIST = Map.of(
            "/form/* -> computed:Optional.orElse", "FormViewRoutes.pageOf",
            "/form/SetupForm -> view:/WEB-INF/jsp/form/form*.jsp", "SetupFormNameResolver",
            "/form/forwardshortcutname -> redirect:*", "FormShortcutRouteResolver.resolve",
            "/form/native -> redirect:*", "HistoryEntry.url");

    private static GenericWebApplicationContext pages;
    private static List<String> rows;

    /**
     * Leads to a page, a file and an address that do not exist, to a file that no browser gets, and to wherever a
     * request asks for.
     */
    @Controller
    @PublicPage
    public static class LostController {

        @GetMapping("/lost/page")
        public String page() {
            return "no/such/page";
        }

        @GetMapping("/lost/file")
        public String file() {
            return "forward:/WEB-INF/jsp/no/such/page.jsp?error=true";
        }

        @GetMapping("/lost/address")
        public String address() {
            return "redirect:/no/such/address?error=true";
        }

        @GetMapping("/lost/hidden")
        public String hidden() {
            return "redirect:/WEB-INF/jsp/error/errorpage.jsp";
        }

        @GetMapping("/lost/hidden")
        public String hidden() {
            return "redirect:/WEB-INF/web.xml";
        }

        @GetMapping("/lost/anywhere")
        public String anywhere(@RequestParam String page) {
            return page;
        }
    }

    @BeforeAll
    static void readMappings() {
        pages = PageServletFixture.createContext(new MockServletContext(), null, PageControllers.all());
        rows = rows(pages);
    }

    @AfterAll
    static void close() {
        pages.close();
    }

    @Test
    @DisplayName("should match the recorded table")
    void shouldMatchRecordedTable_forEveryAddress() throws IOException {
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
    @DisplayName("should lead to pages and addresses that exist")
    void shouldLeadSomewhere_withEveryAnswer() {
        assertThat(deadEnds(rows)).containsExactlyInAnyOrderElementsOf(CHOSEN_FROM_A_LIST.keySet());
    }

    @Test
    @DisplayName("should notice an answer that leads nowhere, or wherever a request asks for")
    void shouldFindDeadEnds_ofStandardController() {
        try (GenericWebApplicationContext lost = PageServletFixture.createContext(new MockServletContext(), null,
                List.of(LostController.class))) {
            assertThat(deadEnds(rows(lost))).containsExactly(
                    "/lost/address -> redirect:/no/such/address?error=true",
                    "/lost/anywhere -> computed:parameter",
                    "/lost/file -> forward:/WEB-INF/jsp/no/such/page.jsp?error=true",
                    "/lost/hidden -> redirect:/WEB-INF/jsp/error/errorpage.jsp",
                    "/lost/hidden -> redirect:/WEB-INF/web.xml",
                    "/lost/page -> view:/WEB-INF/jsp/no/such/page.jsp");
        }
    }

    /** The addresses with an answer that leads to no page and to no address. */
    private static List<String> deadEnds(List<String> rows) {
        List<PageRoutes.Route> routes = rows.stream().map(PageRoutes::route).toList();
        Set<String> addresses = new HashSet<>(OTHER_SERVLETS);
        routes.forEach(route -> addresses.add(route.address()));
        return routes.stream().flatMap(route -> route.targets().stream()
                .filter(target -> !leadsSomewhere(target, addresses))
                .map(target -> route.address() + " -> " + target)).toList();
    }

    private static boolean leadsSomewhere(String target, Set<String> addresses) {
        String kind = target.substring(0, target.indexOf(':'));
        String place = target.substring(kind.length() + 1).replaceFirst("\\?.*", "");
        return switch (kind) {
            case "view" -> isFile(place);
            case "forward" -> isFile(place) || addresses.contains(place);
            // No browser is given a file below WEB-INF.
            case "redirect" -> addresses.contains(place) || !place.startsWith("/WEB-INF/") && isFile(place);
            case "status", "error" -> true;
            default -> false;
        };
    }

    private static boolean isFile(String place) {
        return Files.isRegularFile(WEB_ROOT.resolve(place.substring(1)));
    }

    /** One row for each address and handler, as described at the top of the table. */
    private static List<String> rows(GenericWebApplicationContext pages) {
        ReturnedNames code = new ReturnedNames();
        Map<String, String> rows = new TreeMap<>();
        pages.getBean(PageHandlerMapping.class).getHandlerMethods().forEach((info, handler) -> {
            Method method = handler.getMethod();
            String methods = info.getMethodsCondition().getMethods().stream().map(Enum::name).sorted()
                    .collect(Collectors.joining(","));
            for (String address : info.getPatternValues()) {
                rows.put(address + "\t" + methods, String.join("\t", address, methods,
                        handler.getBeanType().getName() + "#" + method.getName(), flags(handler),
                        answers(handler, code)));
            }
        });
        return List.copyOf(rows.values());
    }

    private static String flags(HandlerMethod handler) {
        List<String> flags = new ArrayList<>();
        AccessInterceptor.mark(handler.getMethod(), handler.getBeanType()).ifPresent(mark -> flags.add(access(mark)));
        OnlyInProvince province = handler.getBeanType().getAnnotation(OnlyInProvince.class);
        if (province != null) {
            flags.add("only:" + province.value());
        }
        if (handler.hasMethodAnnotation(BarePage.class)) {
            flags.add("bare");
        }
        if (handler.hasMethodAnnotation(NoHead.class)) {
            flags.add("no-head");
        }
        if (takesFiles(handler)) {
            flags.add("uploads");
        }
        for (Outcome outcome : handler.getMethod().getAnnotationsByType(Outcome.class)) {
            if (outcome.onFailure()) {
                flags.add("on-failure:" + outcome.name());
            }
        }
        if (new ExceptionHandlerMethodResolver(handler.getBeanType()).resolveMethod(new PageFault()) != null) {
            flags.add("on-failure");
        }
        return flags.isEmpty() ? "-" : String.join(" ", flags);
    }

    /** Who may use an address, as one word. */
    private static String access(MergedAnnotation<?> mark) {
        if (mark.getType() == RequiresPrivilege.class) {
            return "right:" + String.join(",", mark.getStringArray("value")) + ":" + mark.getString("level");
        }
        return mark.getType() == PublicPage.class ? "public" : "sign-in";
    }

    private static boolean takesFiles(HandlerMethod handler) {
        if (UploadReceiver.class.isAssignableFrom(handler.getBeanType())) {
            return true;
        }
        for (Parameter argument : handler.getMethod().getParameters()) {
            Stream<Type> types = argument.isAnnotationPresent(ModelAttribute.class)
                    ? Arrays.stream(argument.getType().getDeclaredFields()).map(Field::getGenericType)
                    : Stream.of(argument.getParameterizedType());
            if (types.anyMatch(type -> type.getTypeName().contains(MultipartFile.class.getName()))) {
                return true;
            }
        }
        return false;
    }

    private static String answers(HandlerMethod handler, ReturnedNames code) {
        Set<String> targets = new TreeSet<>();
        if (handler.getBeanType().isAnnotationPresent(Controller.class)) {
            ReturnedNames.Found found = code.of(handler.getBeanType(), handler.getMethod());
            found.computed().forEach(source -> targets.add("computed:" + source));
            for (String name : found.names()) {
                if (name.startsWith("redirect:") || name.startsWith("forward:")) {
                    targets.add(name);
                } else if (!name.equals(PageRoute.HANDLED)) {
                    targets.add("view:/WEB-INF/jsp/" + name + ".jsp");
                }
            }
        }
        for (Outcome outcome : handler.getMethod().getAnnotationsByType(Outcome.class)) {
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
        return targets.isEmpty() ? "-" : String.join(" ", targets);
    }
}
