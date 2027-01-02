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
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.catalog.SiteForms;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Leads the original addresses of the forms to the engine. An installed package that names the address, the registered
 * name or the form class in its aliases takes it over; everything else stays with the pages that CARLOS had before. The
 * router only knows the entries that carry a form name in a parameter. Which form an address means is always data.
 */
@Service
public class NativeFormRouter {
    /** Parameters of {@code form/native} itself. A package cannot redefine them. */
    static final Set<String> RESERVED = Set.of("form", "source", "demographic_no", "formId", "entry", "page", "view", "appointmentNo");
    private static final String SHORTCUT = "/form/forwardshortcutname";
    private static final String AFTER_SAVE = "/form/forwardname";
    private static final Set<String> AFTER_SAVES = Set.of(AFTER_SAVE, "/form/FormSaved");
    private static final String WRITER = "/form/formname";
    private static final Set<String> WRITERS = Set.of(WRITER, "/form/SaveForm", "/form/SaveFormAndClose",
            "/form/SaveFormAndPrint", "/form/AutosaveForm");
    private static final Set<String> SUBMIT_FORMS = Set.of("/form/SubmitForm", "/form/SubmitFormAndExit");

    private final FormCatalog catalog;
    private final EncounterFormDao registry;

    public NativeFormRouter(FormCatalog catalog, EncounterFormDao registry) {
        this.catalog = catalog;
        this.registry = registry;
    }

    /**
     * @param plan null when the form cannot be used now
     * @param url address of the form in the engine, from the application root; without a plan it leads to the explanation
     * @param problem why the form cannot be used, null when it can
     */
    public record Claim(String formId, FormPlan plan, String url, HandlerProblem problem) { }

    /**
     * @param path decoded path from the application root
     * @param parameters parameters of the request; one is read only when the path can mean a form
     * @return empty when no installed package takes this address. A package with a fault still takes it, because the original
     *         page and writer must not go on with records that belong to the engine.
     * @throws RequestRefused when a parameter that decides about the target is there twice
     */
    public Optional<Claim> claim(String path, Map<String, String[]> parameters) throws RequestRefused {
        if (path.startsWith(FormUrls.FORM) || catalog.active().isEmpty() && catalog.problems().isEmpty()) return Optional.empty();
        String address = SiteForms.withoutExtension(path);
        Optional<FormCatalog.Route> route = SiteForms.route(catalog, address, parameters);
        if (route.isPresent()) return claim(route.get(), address, parameters);
        String name;
        if (SHORTCUT.equals(address)) {
            name = FormUrls.decoded(one(parameters, "formname"));
        } else if ("/form/SetupForm".equals(address)) {
            name = one(parameters, "formName");
        } else if (SUBMIT_FORMS.contains(address)) {
            name = one(parameters, "value(formName)");
        } else if (WRITERS.contains(address)) {
            name = one(parameters, "form_class");
        } else if (AFTER_SAVES.contains(address)) {
            name = one(parameters, "form_link");
        } else {
            name = null;
        }
        if (name == null || name.isBlank()) return problem(problemOf(address), address, parameters);
        name = name.trim();
        if (AFTER_SAVES.contains(address)) {
            String target = "/form/" + SiteForms.withoutExtension(name);
            route = SiteForms.route(catalog, target, parameters);
            return route.isPresent() ? claim(route.get(), address, parameters) : problem(problemOf(target), address, parameters);
        }
        Map<String, String[]> all = parameters;
        Optional<HandlerProblem> problem = Optional.empty();
        Optional<SiteForms.Row> registered = address.equals(SHORTCUT) ? new SiteForms(registry.findAll()).named(name) : Optional.empty();
        if (registered.isPresent()) {
            // The site can have renamed a form or registered a preset with fixed parameters.
            all = new LinkedHashMap<>(parameters);
            all.putAll(registered.get().parameters());
            route = SiteForms.route(catalog, registered.get().path(), all);
            if (route.isPresent()) return claim(route.get(), address, all);
            problem = problemOf(registered.get());
        }
        if (problem.isEmpty()) {
            Optional<FormPlan> named = catalog.byName(name);
            if (named.isPresent()) {
                return claim(new FormCatalog.Route(named.get(), SiteForms.entryNamed(named.get(), name), null, null, null, null), address, all);
            }
            String registeredName = name;
            problem = catalog.nameProblem(name).or(() -> WRITERS.contains(address) ? catalog.nameProblem("form" + registeredName) : Optional.empty());
        }
        return problem(problem, address, all);
    }

    /** The policy of a site names the addresses of its forms. When it does not, the site's own list of forms knows whose address it is. */
    private Optional<HandlerProblem> problemOf(String address) {
        Optional<HandlerProblem> problem = SiteForms.routeProblem(catalog, address);
        if (problem.isPresent() || catalog.problems().isEmpty() || !address.startsWith("/form/")) return problem;
        return new SiteForms(registry.findAll()).rows().stream().filter(row -> row.path().equals(address)).map(this::problemOf).flatMap(Optional::stream).findFirst();
    }

    private Optional<HandlerProblem> problemOf(SiteForms.Row row) {
        return SiteForms.routeProblem(catalog, row.path()).or(() -> catalog.nameProblem(row.name()))
                .or(() -> row.table() == null ? Optional.empty() : catalog.nameProblem(row.table()));
    }

    private Optional<Claim> claim(FormCatalog.Route route, String address, Map<String, String[]> parameters) throws RequestRefused {
        return Optional.of(new Claim(route.plan().id(), route.plan(), url(route, address, parameters), null));
    }

    /** Without its plan nobody knows how the form names its parameters, so only the usual names are read. */
    private static Optional<Claim> problem(Optional<HandlerProblem> problem, String address, Map<String, String[]> parameters) throws RequestRefused {
        if (problem.isEmpty()) return Optional.empty();
        String formId = problem.get().formId();
        String url = FormUrls.address(FormUrls.FORM, formId, null, 0, null);
        url = FormUrls.add(url, "demographic_no", patient(parameters, "demographic_no"));
        url = FormUrls.add(url, "formId", record(parameters, "formId", address));
        return Optional.of(new Claim(formId, null, url, problem.get()));
    }

    private static String patient(Map<String, String[]> parameters, String parameter) throws RequestRefused {
        String patient = trimmed(one(parameters, parameter));
        String alternative = trimmed(one(parameters, "demographicNo"));
        if (patient != null && alternative != null && !alternative.equals(patient)) throw new RequestRefused("The address names two patients.");
        return patient == null ? alternative : patient;
    }

    /**
     * The shortcut opens the newest record of the chart, and a new form for a patient who has none, unless the address says
     * which one. Zero asks for a new form.
     */
    private static String record(Map<String, String[]> parameters, String parameter, String address) throws RequestRefused {
        String record = trimmed(one(parameters, parameter));
        return address.equals(SHORTCUT) && (record == null || record.equalsIgnoreCase("latest")) ? "latestOrNew" : record;
    }

    private static String url(FormCatalog.Route route, String address, Map<String, String[]> parameters) throws RequestRefused {
        String url = FormUrls.address(FormUrls.FORM, route.plan().id(), null, 0, null);
        url = FormUrls.add(url, "demographic_no", patient(parameters, route.patient() == null ? "demographic_no" : route.patient()));
        url = FormUrls.add(url, "formId", record(parameters, route.record() == null ? "formId" : route.record(), address));
        url = FormUrls.add(url, "entry", route.entry());
        url = FormUrls.add(url, "page", route.page());
        // The original writer answers a GET only with printed views.
        url = FormUrls.add(url, "view", route.view() == null && address.equals(WRITER) ? "print" : route.view());
        url = FormUrls.add(url, "appointmentNo", trimmed(one(parameters, "appointmentNo")));
        for (String name : route.plan().registration().parameters().keySet()) {
            if (!RESERVED.contains(name)) url = FormUrls.add(url, name, one(parameters, name));
        }
        return url;
    }

    private static String one(Map<String, String[]> parameters, String name) throws RequestRefused {
        String[] values = parameters.get(name);
        if (values == null || values.length == 0) return null;
        if (values.length > 1) throw new RequestRefused("The address has a parameter more than once.");
        return values[0];
    }

    private static String trimmed(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
