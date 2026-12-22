/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.SiteForms;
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
    private static final String WRITER = "/form/formname";

    private final FormCatalog catalog;
    private final EncounterFormDao registry;

    public NativeFormRouter(FormCatalog catalog, EncounterFormDao registry) {
        this.catalog = catalog;
        this.registry = registry;
    }

    /** @param url address of the form in the engine, from the application root */
    public record Claim(FormPlan plan, String url) { }

    /**
     * @param path decoded path from the application root
     * @param parameters parameters of the request; one is read only when the path can mean a form
     * @return empty when no installed package takes this address
     * @throws RequestRefused when a parameter that decides about the target is there twice
     */
    public Optional<Claim> claim(String path, Map<String, String[]> parameters) throws RequestRefused {
        if (catalog.active().isEmpty() || path.startsWith(FormUrls.FORM)) return Optional.empty();
        String address = FormUrls.withoutExtension(path);
        Map<String, String[]> all = parameters;
        Optional<FormCatalog.Route> route = route(address, parameters);
        if (route.isEmpty()) {
            String name = switch (address) {
                case SHORTCUT -> FormUrls.decoded(one(parameters, "formname"));
                case "/form/SetupForm" -> one(parameters, "formName");
                case "/form/SubmitForm" -> one(parameters, "value(formName)");
                case WRITER -> one(parameters, "form_class");
                case AFTER_SAVE -> one(parameters, "form_link");
                default -> null;
            };
            if (name == null || name.isBlank()) return Optional.empty();
            if (address.equals(AFTER_SAVE)) {
                route = route("/form/" + FormUrls.withoutExtension(name), parameters);
            } else {
                Optional<SiteForms.Row> registered = address.equals(SHORTCUT) ? site().named(name.trim()) : Optional.empty();
                if (registered.isPresent()) {
                    // The site can have renamed a form or registered a preset with fixed parameters.
                    all = new LinkedHashMap<>(parameters);
                    all.putAll(constants(registered.get().address()));
                    route = route(FormUrls.withoutExtension(FormUrls.withoutQuery(registered.get().address())), all);
                }
                if (route.isEmpty()) {
                    route = catalog.byName(name.trim()).map(plan -> new FormCatalog.Route(plan, null, null, null, null, null));
                }
            }
        }
        if (route.isEmpty()) return Optional.empty();
        return Optional.of(new Claim(route.get().plan(), url(route.get(), address, all)));
    }

    private String url(FormCatalog.Route route, String address, Map<String, String[]> parameters) throws RequestRefused {
        String patient = trimmed(one(parameters, route.patient() == null ? "demographic_no" : route.patient()));
        String alternative = trimmed(one(parameters, "demographicNo"));
        if (patient == null) patient = alternative;
        else if (alternative != null && !alternative.equals(patient)) throw new RequestRefused("The address names two patients.");
        String record = trimmed(one(parameters, route.record() == null ? "formId" : route.record()));
        // The shortcut opens the newest record unless the address says which one. Zero asks for a new form.
        if (address.equals(SHORTCUT) && (record == null || record.equalsIgnoreCase("latest"))) record = "latest";

        String url = FormUrls.address(FormUrls.FORM, route.plan().id(), null, 0, null);
        url = FormUrls.add(url, "demographic_no", patient);
        url = FormUrls.add(url, "formId", record);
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

    /** A package names the address in the spelling that the original system used, with or without an extension. */
    private Optional<FormCatalog.Route> route(String address, Map<String, String[]> parameters) {
        Optional<FormCatalog.Route> route = catalog.route(address, parameters);
        for (int i = 0; route.isEmpty() && i < FormUrls.EXTENSIONS.size(); i++) route = catalog.route(address + FormUrls.EXTENSIONS.get(i), parameters);
        return route;
    }

    private SiteForms site() {
        return new SiteForms(registry.findAll());
    }

    /** Fixed parameters of a registered address. {@code demographic_no=} at its end is completed by the menu. */
    private static Map<String, String[]> constants(String address) {
        var constants = new LinkedHashMap<String, String[]>();
        int query = address.indexOf('?');
        if (query < 0) return constants;
        for (String part : address.substring(query + 1).split("&")) {
            int equals = part.indexOf('=');
            if (equals > 0 && equals < part.length() - 1) constants.put(FormUrls.decoded(part.substring(0, equals)), new String[] {FormUrls.decoded(part.substring(equals + 1))});
        }
        return constants;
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
