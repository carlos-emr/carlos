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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportWebService;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.ExportPatientSets;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OutsideFormExport;
import io.github.carlos_emr.carlos.form.engine.lifecycle.QuestionnaireResponseComposer;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Standalone export. Each record goes through the same authorized reader as the single-record route.
 *
 * @since 2026-12-29
 */
public class ExportForms2Action extends ActionSupport {
    private static final Set<String> POST_PARAMETERS = Set.of("choice", "patient", "patientSet", "acknowledged");
    private final transient CdsExportWebService web;
    private final transient SecurityInfoManager security;
    private final transient ExportPatientSets sets;
    private final transient FormCatalog catalog;
    private final transient FormHistory history;
    private final transient FormLifecycle forms;
    private final transient CapturedReportService reports;
    private final transient DemographicDao patients;
    private final transient FormAudit audit;

    /**
     * Create a standalone export action.
     *
     * @param web CdsExportWebService enforcing request and operator checks
     * @param security SecurityInfoManager for session privileges
     * @param sets ExportPatientSets resolving the selected patients
     * @param catalog FormCatalog supplying installed, approved formats
     * @param history FormHistory listing form records for each patient
     * @param forms FormLifecycle authorizing and reading individual records
     * @param reports CapturedReportService rendering authorized records
     * @param patients DemographicDao for declared patient facts
     * @param audit FormAudit recording form disclosures
     */
    public ExportForms2Action(CdsExportWebService web, SecurityInfoManager security, ExportPatientSets sets,
                              FormCatalog catalog, FormHistory history, FormLifecycle forms,
                              CapturedReportService reports, DemographicDao patients, FormAudit audit) {
        this.web = web;
        this.security = security;
        this.sets = sets;
        this.catalog = catalog;
        this.history = history;
        this.forms = forms;
        this.reports = reports;
        this.patients = patients;
        this.audit = audit;
    }

    /**
     * List approved formats on GET. Stream the acknowledged selection as a ZIP on POST.
     *
     * @return String SUCCESS for the selection page or NONE after download or error handling
     * @throws IOException if writing the response fails
     */
    @Override
    public String execute() throws IOException {
        var request = ServletActionContext.getRequest();
        var response = ServletActionContext.getResponse();
        JsonReply.noStore(response);
        boolean view = "GET".equals(request.getMethod())
                && Collections.disjoint(POST_PARAMETERS, request.getParameterMap().keySet());
        if (!view && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "GET, POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        try {
            var user = web.authorize(request, security);
            if (view) {
                web.parameters(request, Set.of(), true);
                request.setAttribute("plans", catalog.active().values().stream()
                        .sorted(Comparator.comparing(FormPlan::title).thenComparing(FormPlan::id))
                        .map(plan -> Map.of("id", plan.id(), "title", plan.title(), "edition", Objects.toString(plan.edition(), ""),
                                "formats", plan.exports().entrySet().stream()
                                        .map(entry -> Map.of("key", entry.getKey(), "title", entry.getValue().title())).toList()))
                        .toList());
                request.setAttribute("patientSets", sets.names());
                return SUCCESS;
            }
            web.parameters(request, POST_PARAMETERS, false);
            if (!"yes".equals(request.getParameter("acknowledged"))) throw new IllegalArgumentException();
            String[] choice = Objects.toString(request.getParameter("choice"), "").split("/", -1);
            if (choice.length != 2) throw new IllegalArgumentException();
            var plan = catalog.active().get(choice[0]);
            if (plan == null || !Set.of("pdf", "fhir").contains(choice[1]) &&
                    !(choice[1].startsWith("xml-") && plan.exports().containsKey(choice[1].substring(4))))
                throw new IllegalArgumentException();
            var ids = sets.patients(request.getParameter("patient"), request.getParameter("patientSet"));
            write(user, plan, choice[1], ids, response);
        } catch (SecurityException denied) {
            if (!response.isCommitted()) response.sendError(HttpServletResponse.SC_FORBIDDEN);
        } catch (IllegalArgumentException invalid) {
            if (!response.isCommitted()) response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        } catch (RuntimeException failure) {
            if (!response.isCommitted()) response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }
        return NONE;
    }

    void write(LoggedInInfo user, FormPlan plan, String format, List<Integer> ids, HttpServletResponse response) throws IOException {
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename=exports.zip");
        response.setHeader("X-Content-Type-Options", "nosniff");
        String generation = catalog.generation();
        boolean latest = format.equals("pdf") || format.startsWith("xml-") && plan.exports().get(format.substring(4)).latestOnly();
        int written = 0;
        int incomplete = 0;
        try (var zip = new ZipOutputStream(response.getOutputStream())) {
            for (int patient : ids) {
                try {
                    if (!Objects.equals(generation, catalog.generation()) || catalog.active().get(plan.id()) != plan)
                        throw new SecurityException();
                    var found = history.form(user, patient, plan.id());
                    boolean gap = !found.gaps().isEmpty();
                    for (var entry : found.records()) {
                        if (entry.demographicNo() != patient || latest && !entry.latest()) continue;
                        if (entry.problem() != null || !plan.id().equals(entry.formId())) {
                            gap = true;
                            continue;
                        }
                        var ref = entry.ref();
                        var saved = forms.export(user, plan.id(), patient, ref.id(), ref.source());
                        if (saved.record().demographicNo() != patient || !saved.record().ref().equals(ref)
                                || latest && !saved.record().latest() || !Objects.equals(generation, catalog.generation()))
                            throw new SecurityException();
                        var address = new FormAddress(plan.id(), ref.source(), patient, Integer.toString(ref.id()));
                        String path = "record-" + (written + 1);
                        byte[] data;
                        String extension;
                        List<String> omitted = List.of();
                        List<String> missing = List.of();
                        switch (format) {
                            case "pdf" -> {
                                data = reports.paper(user, saved);
                                extension = ".pdf";
                            }
                            case "fhir" -> {
                                data = QuestionnaireResponseComposer.captured(saved);
                                extension = ".fhir.json";
                            }
                            default -> {
                                String key = format.substring(4);
                                if (!plan.exports().get(key).equals(saved.plan().exports().get(key))) throw new SecurityException();
                                var xml = OutsideFormExport.write(saved, key, facts(saved, key));
                                data = xml.content();
                                omitted = xml.omitted();
                                missing = xml.missing();
                                extension = ".xml";
                            }
                        }
                        if (!Objects.equals(generation, catalog.generation())) throw new SecurityException();
                        audit.write(user, FormAudit.Event.EXPORTED, address, format);
                        add(zip, path + extension, data);
                        if (!omitted.isEmpty()) add(zip, path + "-omitted.txt", bytes(String.join("\n", omitted)));
                        if (!missing.isEmpty()) {
                            add(zip, path + "-missing.txt", bytes(String.join("\n", missing)));
                            gap = true;
                        }
                        written++;
                    }
                    if (gap) incomplete++;
                } catch (FormRefusal | RuntimeException refused) {
                    audit.write(user, FormAudit.Event.REFUSED, new FormAddress(plan.id(), null, patient, null), "export");
                    incomplete++;
                }
            }
            add(zip, "result.txt", bytes("records=" + written + "\nincompleteCharts=" + incomplete + "\n"));
        }
    }

    private Map<String, String> facts(ExportedForm saved, String key) {
        var result = new HashMap<String, String>();
        var requested = saved.plan().exports().get(key).fields().stream().map(field -> field.patient())
                .filter(Objects::nonNull).distinct().toList();
        if (requested.isEmpty()) return result;
        var person = patients.getDemographicById(saved.record().demographicNo());
        for (String fact : requested) {
            String value = switch (fact) {
                case "name" -> person.getFormattedName();
                case "healthNumber" -> person.getHin();
                case "birthDate" -> java.time.LocalDate.of(Integer.parseInt(person.getYearOfBirth()),
                        Integer.parseInt(person.getMonthOfBirth()), Integer.parseInt(person.getDateOfBirth())).toString();
                case "birthMonth" -> java.time.YearMonth.of(Integer.parseInt(person.getYearOfBirth()),
                        Integer.parseInt(person.getMonthOfBirth())).toString();
                case "sex" -> person.getSex();
                case "postalPrefix" -> person.getPostal() == null || person.getPostal().length() < 3
                        ? null : person.getPostal().substring(0, 3);
                default -> throw new IllegalArgumentException();
            };
            if (value != null && !value.isBlank()) result.put(fact, value);
        }
        return result;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static void add(ZipOutputStream zip, String name, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content);
        zip.closeEntry();
    }
}
