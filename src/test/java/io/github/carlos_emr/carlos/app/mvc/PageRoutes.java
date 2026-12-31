/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import io.github.carlos_emr.carlos.test.support.ControllerFactory;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The published page addresses, for tests that rely on one of them: where it leads and what it shows.
 *
 * <p>They come from the recorded table, which {@link PageRouteTableUnitTest} keeps equal to the controllers. So
 * a test that asks here fails when its address moves to another controller or another page. No application
 * context is started, and no controller class is loaded until {@link Route#controllerType()} asks for it.</p>
 *
 * @since 2026-12-29
 */
public final class PageRoutes {

    private static final Path TABLE = Path.of("src/test/resources/mvc/page-routes.tsv");

    /** Fewer than there are. A test that an address is gone must not pass because the table is empty. */
    private static final int AT_LEAST = 1_000;

    private static final List<Route> ROUTES = read();

    private PageRoutes() {
    }

    /** The one route of an address, for example {@code /tickler/AddTickler}. */
    public static Route of(String address) {
        return only(ROUTES.stream().filter(route -> route.address().equals(address)).toList(), address);
    }

    /** The route of an address for one HTTP method, where showing and saving have a handler each. */
    public static Route of(String address, String method) {
        return only(ROUTES.stream().filter(route -> route.address().equals(address) && route.takes(method)).toList(),
                method + " " + address);
    }

    private static Route only(List<Route> found, String address) {
        if (found.size() != 1) {
            throw new AssertionError(found.size() + " routes for the address " + address);
        }
        return found.getFirst();
    }

    /** Whether a controller answers exactly this address. */
    public static boolean has(String address) {
        return ROUTES.stream().anyMatch(route -> route.address().equals(address));
    }

    /** Every route, ordered by address; an address with two handlers has two. */
    public static List<Route> all() {
        return ROUTES;
    }

    /** The routes of one controller; there must be one. */
    public static List<Route> of(Class<?> controller) {
        List<Route> found = ROUTES.stream().filter(route -> route.controller().equals(controller.getName())).toList();
        if (found.isEmpty()) {
            throw new AssertionError("No route for " + controller.getName());
        }
        return found;
    }

    /**
     * One address and a handler behind it.
     *
     * @param address what follows the context path
     * @param methods the HTTP methods as declared
     * @param controller the name of the controller class
     * @param handler the name of the method that answers
     * @param flags who may use it ({@code right:<object>,<object>:<level>}, {@code sign-in} or {@code public}),
     *              {@code only:<province>}, {@code bare}, {@code no-head}, {@code uploads} and {@code on-failure} with or without the
     *              name of an outcome for an address with an error page of its own
     * @param outcomes where the declared outcomes lead, for example {@code success} to
     *                 {@code view:/WEB-INF/jsp/x.jsp}
     * @param answers where a controller without declared outcomes leads, in the same form
     */
    public record Route(String address, Set<String> methods, String controller, String handler, Set<String> flags,
                        Map<String, String> outcomes, Set<String> answers) {

        private static final String VIEW = "view:";

        /** GET also answers HEAD unless the protocol expressly refuses it. */
        public boolean takes(String method) {
            return methods.contains(method)
                    || method.equals("HEAD") && methods.contains("GET") && !flags.contains("no-head");
        }

        /** The controller class, not initialised. */
        public Class<?> controllerType() {
            try {
                return Class.forName(controller, false, PageRoutes.class.getClassLoader());
            } catch (ClassNotFoundException missing) {
                throw new AssertionError("No class " + controller + " for the address " + address, missing);
            }
        }

        /** The controller, built with the mocks that the test has registered. */
        public Object newController() {
            return ControllerFactory.newController(controllerType());
        }

        /** Lets a controller answer a request with the handler of this address; returns the outcome. */
        public String call(Object controllerObject, HttpServletRequest request, HttpServletResponse response)
                throws Exception {
            return PageRequests.call(controllerObject, handler, request, response);
        }

        /**
         * Lets a new controller answer a request with the handler of this address, without the servlet around it.
         *
         * @return the outcome
         */
        public String call(HttpServletRequest request, HttpServletResponse response) throws Exception {
            try (PageRequestContext _ = PageRequestContext.open(request, response, request.getServletContext())) {
                return call(newController(), request, response);
            }
        }

        /** The file that an outcome shows; it must show one. */
        public String page(String outcome) {
            String target = outcomes.get(outcome);
            if (target == null || !target.startsWith(VIEW)) {
                throw new AssertionError("The outcome " + outcome + " of " + address + " shows no page: " + outcomes);
            }
            return viewFile(target);
        }

        /** The only file that this address shows. */
        public String page() {
            List<String> pages = pages();
            if (pages.size() != 1) {
                throw new AssertionError(address + " shows " + pages);
            }
            return pages.getFirst();
        }

        /** The files that this address shows. */
        public List<String> pages() {
            return targets().stream().filter(target -> target.startsWith(VIEW))
                    .map(Route::viewFile).distinct().toList();
        }

        private static String viewFile(String target) {
            int query = target.indexOf('?');
            return target.substring(VIEW.length(), query < 0 ? target.length() : query);
        }

        /** Where this address leads, whether its controller declares outcomes or names its pages. */
        public List<String> targets() {
            return Stream.concat(outcomes.values().stream(), answers.stream()).distinct().toList();
        }
    }

    private static List<Route> read() {
        List<Route> routes;
        try {
            routes = Files.readAllLines(TABLE).stream().filter(line -> !line.startsWith("#")).map(PageRoutes::route)
                    .toList();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        if (routes.size() < AT_LEAST) {
            throw new IllegalStateException("Only " + routes.size() + " routes in " + TABLE);
        }
        return routes;
    }

    /** Reads one row of the table. */
    static Route route(String row) {
        String[] cells = row.split("\t", -1);
        if (cells.length != 5) {
            throw new IllegalStateException("Not a row of the route table: " + row);
        }
        String[] handler = cells[2].split("#");
        Map<String, String> outcomes = new LinkedHashMap<>();
        Set<String> answers = new LinkedHashSet<>();
        for (String answer : words(cells[4], " ")) {
            int equals = answer.indexOf('=');
            if (equals >= 0 && equals < answer.indexOf(':')) {
                outcomes.put(answer.substring(0, equals), answer.substring(equals + 1));
            } else {
                answers.add(answer);
            }
        }
        return new Route(cells[0], words(cells[1], ","), handler[0], handler[1], words(cells[3], " "), outcomes,
                answers);
    }

    private static Set<String> words(String cell, String separator) {
        return cell.equals("-") ? Set.of() : new LinkedHashSet<>(List.of(cell.split(separator)));
    }
}
