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
package io.github.carlos_emr.carlos.form.engine.catalog;

import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.gate.FormViewRoutes;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The site's own list of forms, {@code encounterForm}: the names it uses, what Select Forms shows and in which order, and
 * the relations it registered. It is a setting, not a source of behaviour, and rows can be missing.
 */
public final class SiteForms {
    /** The same page had different spellings over the years, in links, in {@code encounterForm} and in packages. */
    private static final List<String> EXTENSIONS = List.of(".do", ".jsp", ".html");

    private final List<Row> rows;

    /**
     * @param address original address from the application root, with its fixed parameters
     * @param table relation of saved records, null for a preset of another form
     * @param order place in Select Forms, 0 when it is not shown
     */
    public record Row(String name, String address, String table, int order) {
        /** Route of a reader inside CARLOS that is not a package, null when there is none. */
        public String builtIn() {
            return FormViewRoutes.resolveActionPath(address);
        }

        /** The address without its parameters and without an extension. */
        public String path() {
            int query = address.indexOf('?');
            return withoutExtension(query < 0 ? address : address.substring(0, query));
        }

        /** Fixed parameters of the address, for example of a preset. {@code demographic_no=} at its end is completed by the menu. */
        public Map<String, String[]> parameters() {
            var parameters = new LinkedHashMap<String, String[]>();
            int query = address.indexOf('?');
            if (query < 0) return parameters;
            for (String part : address.substring(query + 1).split("&")) {
                int equals = part.indexOf('=');
                if (equals > 0 && equals < part.length() - 1) {
                    parameters.put(decoded(part.substring(0, equals)), new String[] {decoded(part.substring(equals + 1))});
                }
            }
            return parameters;
        }

        /** Something outside the forms module that the site has put into its menu. */
        public boolean external() {
            return !address.startsWith("/form/") && !FormViewRoutes.isRetiredActionPath(path()) && builtIn() == null;
        }
    }

    public SiteForms(List<EncounterForm> registered) {
        rows = registered.stream().filter(form -> form.getFormName() != null)
                .map(form -> new Row(form.getFormName().trim(), address(form.getFormValue()), blankToNull(form.getFormTable()), form.getDisplayOrder()))
                .sorted(Comparator.comparing(Row::name).thenComparing(Row::address)).toList();
    }

    public List<Row> rows() {
        return rows;
    }

    /** The row that names the records of a relation. */
    public Optional<Row> ofTable(String table) {
        return rows.stream().filter(row -> table.equalsIgnoreCase(row.table())).findFirst();
    }

    public Optional<Row> named(String name) {
        return rows.stream().filter(row -> row.name().equalsIgnoreCase(name)).findFirst();
    }

    /** Registered relations that no inventory source describes, with the columns that every such relation had to have. */
    public List<HistorySource> undescribed(List<HistorySource> inventory) {
        List<HistorySource> found = new ArrayList<>();
        for (Row row : rows) {
            String table = row.table();
            if (table == null || inventory.stream().anyMatch(source -> covers(source, table))
                    || found.stream().anyMatch(source -> covers(source, table))) continue;
            found.add(new HistorySource(table, row.name(), Set.of(row.name()), "carlos",
                    Map.of("record", new HistorySource.Relation(table, "ID", "demographic_no", null, "formCreated", "formEdited", null, Map.of())),
                    true, new HistorySource.Access(List.of(), Set.of(), false), HistorySource.Listing.LISTED, HistorySource.Write.NONE, 0));
        }
        return found;
    }

    /** Menu rows without a relation of their own that neither an installed form nor CARLOS itself answers. */
    public List<Row> unanswered(FormCatalog catalog) {
        return rows.stream().filter(row -> row.order() > 0 && row.table() == null && row.builtIn() == null && !row.external()
                && entry(row, catalog, "").isEmpty()).toList();
    }

    /** Rows by the installed form and entry that they stand for, see {@link #key}. */
    public Map<String, Row> placed(FormCatalog catalog, String province) {
        Map<String, Row> placed = new HashMap<>();
        for (Row row : rows) entry(row, catalog, province).ifPresent(key -> placed.putIfAbsent(key, row));
        return placed;
    }

    public static String key(String formId, String entry) {
        return formId + '/' + entry;
    }

    private static Optional<String> entry(Row row, FormCatalog catalog, String province) {
        return route(catalog, row.path(), row.parameters()).map(route -> key(route.plan(), route.entry(), row, province))
                .or(() -> catalog.byName(row.name()).map(plan -> key(plan, entryNamed(plan, row.name()), row, province)));
    }

    /**
     * An address or name that has no entry of its own stands for the form: for its first entry, of those for this province if
     * there are any. The name of an entry means that entry in every province.
     */
    private static String key(FormPlan plan, String entry, Row row, String province) {
        if (entry != null) return key(plan.id(), entry);
        List<Registration.Entry> entries = plan.registration().entries();
        Registration.Entry first = entries.getFirst();
        if (row.name().equalsIgnoreCase(first.label())) return key(plan.id(), first.id());
        return key(plan.id(), entries.stream().filter(candidate -> isFor(candidate, province)).findFirst().orElse(first).id());
    }

    /** Whether the package offers this entry in the province by itself, without a row of the site. */
    public static boolean isFor(Registration.Entry entry, String province) {
        return entry.provinces().isEmpty() || entry.provinces().contains(province);
    }

    /** The entry that has this name in the menu. Null for the first entry, which stands for the form itself, and for another name. */
    public static String entryNamed(FormPlan plan, String name) {
        return plan.registration().entries().stream().skip(1).filter(entry -> name.equalsIgnoreCase(entry.label())).map(Registration.Entry::id).findFirst().orElse(null);
    }

    public static String withoutExtension(String path) {
        return EXTENSIONS.stream().filter(path::endsWith).findFirst().map(end -> path.substring(0, path.length() - end.length())).orElse(path);
    }

    /**
     * The form behind an original address, whichever spelling the package uses for it.
     *
     * @param path from the application root, without an extension
     */
    public static Optional<FormCatalog.Route> route(FormCatalog catalog, String path, Map<String, String[]> parameters) {
        return spellings(path).map(spelling -> catalog.route(spelling, parameters)).flatMap(Optional::stream).findFirst();
    }

    /** Why there is no {@link #route} for the address of an installed form that cannot be used now. */
    public static Optional<HandlerProblem> routeProblem(FormCatalog catalog, String path) {
        return spellings(path).map(catalog::routeProblem).flatMap(Optional::stream).findFirst();
    }

    private static Stream<String> spellings(String path) {
        return Stream.concat(Stream.of(path), EXTENSIONS.stream().map(path::concat));
    }

    public static boolean covers(HistorySource source, String table) {
        HistorySource.Relation relation = source.relations().get("record");
        return relation != null && table.equalsIgnoreCase(relation.table());
    }

    private static String address(String registered) {
        String address = Objects.toString(registered, "").trim();
        if (address.startsWith("../")) address = address.substring(2);
        return address.startsWith("/") || address.contains("://") ? address : "/" + address;
    }

    private static String decoded(String text) {
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException malformed) {
            return text;
        }
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
