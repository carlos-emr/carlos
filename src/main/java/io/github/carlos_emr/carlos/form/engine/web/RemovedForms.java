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
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.SiteForms;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Explains an original address or name of a form whose page was removed from CARLOS, or whose installed form was removed after
 * it had saved records, when no installed form takes it over.
 * Links in old notes and lists still lead there, and a bare "not found" reads like a lost record. The old form actions ask
 * here before they answer that; an address or name that never was a form keeps that answer.
 */
@Component
public class RemovedForms {
    private final EncounterFormDao registry;
    private final RecordDirectory directory;
    private final FormAccess access;
    private final FormAudit audit;

    public RemovedForms(EncounterFormDao registry, RecordDirectory directory, FormAccess access, FormAudit audit) {
        this.registry = registry;
        this.directory = directory;
        this.access = access;
        this.audit = audit;
    }

    /**
     * @param path path from the application root
     * @param original CARLOS once had a page for this address, whether or not the site registered it
     * @return false when this never was a form and nothing was sent
     */
    public boolean explainPage(HttpServletRequest request, HttpServletResponse response, String path, boolean original) throws ServletException, IOException {
        String address = SiteForms.withoutExtension(path);
        Optional<SiteForms.Row> registered = new SiteForms(registry.findAll()).rows().stream()
                .filter(row -> row.path().equals(address)).findFirst();
        if (registered.isEmpty() && !original) return false;
        String table = registered.map(SiteForms.Row::table).orElse(null);
        show(request, response, registered.map(SiteForms.Row::name).orElse(null), source(table, null));
        return true;
    }

    /**
     * The same for a registered name without an address in CARLOS, or a name that only the site inventory still knows.
     *
     * @param formName as in the request
     * @return false when the name is unknown or its address still exists, and nothing was sent
     */
    public boolean explainName(HttpServletRequest request, HttpServletResponse response, String formName) throws ServletException, IOException {
        String name = FormUrls.decoded(formName);
        if (name == null || name.isBlank()) return false;
        Optional<SiteForms.Row> registered = new SiteForms(registry.findAll()).named(name.trim());
        if (registered.isPresent() && registered.get().builtIn() != null) return false;
        String source = source(registered.map(SiteForms.Row::table).orElse(null), name.trim());
        if (registered.isEmpty() && source == null) return false;
        show(request, response, registered.map(SiteForms.Row::name).orElse(name.trim()), source);
        return true;
    }

    /**
     * The same for an original page that CARLOS still has, after an installed form that had taken it over was removed. The
     * records of the engine stay in its table, so its writer is refused, see {@code OriginalFormTable}. An empty original page
     * would only let somebody enter answers that cannot be saved.
     *
     * @param path path of the original page from the application root
     * @return false when the original page may go on, and nothing was sent
     */
    public boolean explainUninstalled(HttpServletRequest request, HttpServletResponse response, String path) throws ServletException, IOException {
        String address = SiteForms.withoutExtension(path);
        Optional<SiteForms.Row> registered = new SiteForms(registry.findAll()).rows().stream()
                .filter(row -> row.path().equals(address) && belongsToTheEngine(row.table())).findFirst();
        if (registered.isEmpty()) return false;
        show(request, response, registered.get().name(), source(registered.get().table(), null));
        return true;
    }

    /**
     * The same for the save of a page that was open before the form was removed. The answers are still in that window.
     *
     * @param formClass name of the record class in the request, which is the name of the table without its prefix
     * @return false when the table does not belong to the engine, and nothing was sent
     */
    public boolean explainUnsaved(HttpServletRequest request, HttpServletResponse response, String formClass) throws ServletException, IOException {
        Optional<SiteForms.Row> registered = new SiteForms(registry.findAll()).ofTable("form" + formClass).filter(row -> belongsToTheEngine(row.table()));
        if (registered.isEmpty()) return false;
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        audit(request, user, source(registered.get().table(), null));
        FormExplanation.notSaved(PageTexts.locale(user, request), missing(registered.get().name())).show(request, response);
        return true;
    }

    /**
     * Explains that a save or print POST targeting a retired legacy form endpoint or form class was not saved.
     *
     * @param request    HttpServletRequest the submitted request
     * @param response   HttpServletResponse response receiving the HTTP 503 explanation page
     * @param identifier String either a route path starting with {@code /} (such as {@code /form/BCAR2020Save})
     *                   or a form class name suffix (such as {@code BCAR2012} or {@code BPMH}); never echoed raw
     * @throws ServletException if forwarding to the explanation JSP fails
     * @throws IOException      if writing the explanation response fails
     */
    public void explainRetiredSave(HttpServletRequest request, HttpServletResponse response, String identifier)
            throws ServletException, IOException {
        SiteForms siteForms = new SiteForms(registry.findAll());
        Optional<SiteForms.Row> registered;
        if (identifier != null && identifier.startsWith("/")) {
            String address = SiteForms.withoutExtension(identifier);
            registered = siteForms.rows().stream().filter(row -> row.path().equals(address)).findFirst();
        } else if (identifier != null && !identifier.isBlank()) {
            registered = siteForms.ofTable("form" + identifier);
        } else {
            registered = Optional.empty();
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        String label = registered.map(SiteForms.Row::name).orElse(null);
        String source = source(registered.map(SiteForms.Row::table).orElse(null), label);
        audit(request, user, source);
        FormExplanation.notSaved(PageTexts.locale(user, request), missing(label)).show(request, response);
    }

    /** Without an answer of the database the caller goes on. The writer asks again, and saves nothing on a guess. */
    private boolean belongsToTheEngine(String table) {
        if (table == null) return false;
        try {
            return directory.isWrittenByEngine(table);
        } catch (RuntimeException unavailable) {
            MiscUtils.getLogger().error("It is not known whether the engine writes a form ({})", LogSafe.exceptionTrace(unavailable));
            return false;
        }
    }

    private void audit(HttpServletRequest request, LoggedInInfo user, String source) {
        if (user != null) audit.write(user, FormAudit.Event.UNAVAILABLE, null, source, null, patient(request), "removed");
    }

    private static HandlerProblem missing(String label) {
        return HandlerProblem.of(HandlerState.MISSING, null, label, "original address");
    }

    private void show(HttpServletRequest request, HttpServletResponse response, String label, String source) throws ServletException, IOException {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        Locale locale = PageTexts.locale(user, request);
        int patient = patient(request);
        audit(request, user, source);
        HandlerProblem problem = missing(label).in(locale, label);
        FormExplanation.of(FormExplanation.Reason.UNAVAILABLE, locale, label, problem.clinical(), source,
                patient > 0 && access.chart(user, patient).readable(Registration.FORM) ? patient : 0).show(request, response);
    }

    private static int patient(HttpServletRequest request) {
        String number = request.getParameter("demographic_no");
        String canonical = PatientRecordAccess.canonicalizePositiveDemographicNo(number == null ? request.getParameter("demographicNo") : number);
        return canonical == null ? 0 : Integer.parseInt(canonical);
    }

    /** Source key under which the history lists the records. The page is still useful without it. */
    private String source(String table, String name) {
        List<HistorySource> sources;
        try {
            sources = directory.sources();
        } catch (RuntimeException unavailable) {
            MiscUtils.getLogger().error("The form inventory could not be read ({})", LogSafe.exceptionTrace(unavailable));
            return null;
        }
        return sources.stream().filter(source -> table != null && table.equalsIgnoreCase(source.relations().get("record").table())
                        || name != null && source.names().stream().anyMatch(name::equalsIgnoreCase))
                .map(HistorySource::key).findFirst().orElse(null);
    }
}
