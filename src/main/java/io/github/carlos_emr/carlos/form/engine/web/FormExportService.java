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
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OutsideFormExport;
import io.github.carlos_emr.carlos.form.engine.lifecycle.QuestionnaireResponseComposer;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;

/**
 * Standalone form exports. Each record goes through the same authorized reader as a single-record
 * download. The catalog and the patient's rights are checked again while the archive is written.
 *
 * @since 2026-12-29
 */
@Service
public class FormExportService {
    private final FormCatalog catalog;
    private final FormHistory history;
    private final FormLifecycle forms;
    private final CapturedReportService reports;
    private final DemographicDao patients;
    private final FormAudit audit;

    public FormExportService(FormCatalog catalog, FormHistory history, FormLifecycle forms,
                             CapturedReportService reports, DemographicDao patients, FormAudit audit) {
        this.catalog = catalog;
        this.history = history;
        this.forms = forms;
        this.reports = reports;
        this.patients = patients;
        this.audit = audit;
    }

    /** The selector exposes only the installed formats and their display labels. */
    List<Map<String, Object>> plans() {
        return catalog.active().values().stream()
                .sorted(Comparator.comparing(FormPlan::title).thenComparing(FormPlan::id))
                .map(plan -> Map.<String, Object>of("id", plan.id(), "title", plan.title(),
                        "edition", Objects.toString(plan.edition(), ""),
                        "formats", plan.exports().entrySet().stream()
                                .map(entry -> Map.of("key", entry.getKey(), "title", entry.getValue().title())).toList()))
                .toList();
    }

    record Selection(FormPlan plan, String format, boolean includeIncompleteXml, boolean includeSourceFhir) { }

    /** Resolve the approved plan and format before any patient or patient set is read. */
    Selection select(String value, boolean includeIncompleteXml, boolean includeSourceFhir) {
        String[] choice = Objects.toString(value, "").split("/", -1);
        if (choice.length != 2) throw new IllegalArgumentException();
        var plan = catalog.active().get(choice[0]);
        String format = choice[1];
        if (plan == null || !Set.of("pdf", "fhir", "fhir-xml").contains(format) &&
                !(format.startsWith("xml-") && plan.exports().containsKey(format.substring(4))))
            throw new IllegalArgumentException();
        return new Selection(plan, format, includeIncompleteXml, includeSourceFhir);
    }

    /** Stream a patient set without retaining the contents of other records in memory. */
    void write(LoggedInInfo user, Selection selection, List<Integer> ids, Locale locale, OutputStream output) throws IOException {
        FormPlan plan = selection.plan();
        String format = selection.format();
        String generation = catalog.generation();
        boolean packageXml = format.startsWith("xml-");
        boolean latest = format.equals("pdf") || packageXml && plan.exports().get(format.substring(4)).latestOnly();
        var xmlPolicy = new XmlPolicy(packageXml && selection.includeIncompleteXml(), packageXml && selection.includeSourceFhir(),
                ResourceBundle.getBundle("cdsExportMessages", locale,
                        ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)));
        int reviewed = 0;
        int missing = 0;
        int sourceFailures = 0;
        int incomplete = 0;
        try (var zip = new ZipOutputStream(output)) {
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
                        var address = new FormAddress(plan.id(), ref.source(), patient, Integer.toString(ref.id()));
                        try {
                            if (!Objects.equals(generation, catalog.generation())) throw new SecurityException();
                            var saved = forms.export(user, plan.id(), patient, ref.id(), ref.source());
                            if (saved.record().demographicNo() != patient || !saved.record().ref().equals(ref)
                                    || latest && !saved.record().latest() || !Objects.equals(generation, catalog.generation()))
                                throw new SecurityException();
                            String path = "record-" + (reviewed + 1);
                            var delivery = writeRecord(zip, path, user, address, saved, plan, format, generation, xmlPolicy);
                            reviewed++;
                            if (delivery.missing()) missing++;
                            if (delivery.sourceFailed()) sourceFailures++;
                            if (delivery.missing() || delivery.sourceFailed()) gap = true;
                        } catch (FormRefusal refused) {
                            // A release can lack this format while a later record is still eligible.
                            audit.write(user, FormAudit.Event.of(refused), address, FormAudit.detail(refused));
                            gap = true;
                        }
                    }
                    if (gap) incomplete++;
                } catch (RuntimeException refused) {
                    audit.write(user, FormAudit.Event.REFUSED, new FormAddress(plan.id(), null, patient, null), "export");
                    incomplete++;
                }
            }
            int withheld = xmlPolicy.include() ? 0 : missing;
            String result = "records=" + (reviewed - withheld) + "\nincompleteCharts=" + incomplete + "\n";
            if (missing > 0)
                result += "incompleteXmlIncluded=" + (missing - withheld) + "\nincompleteXmlWithheld=" + withheld + "\n";
            if (xmlPolicy.source())
                result += "sourceFhirIncluded=" + (reviewed - sourceFailures) + "\nsourceFhirFailed=" + sourceFailures + "\n";
            add(zip, "result.txt", bytes(result));
        }
    }

    private record Delivery(boolean missing, boolean sourceFailed) { }

    private record XmlPolicy(boolean include, boolean source, ResourceBundle messages) { }

    /** Write one authorized record. A missing required element makes its chart incomplete. */
    private Delivery writeRecord(ZipOutputStream zip, String path, LoggedInInfo user, FormAddress address,
                                ExportedForm saved, FormPlan selected, String format, String generation, XmlPolicy policy)
            throws FormRefusal, IOException {
        byte[] data;
        String extension;
        List<String> omitted = List.of();
        List<String> missing = List.of();
        String review = "";
        switch (format) {
            case "pdf" -> {
                data = reports.paper(user, saved);
                extension = ".pdf";
            }
            case "fhir" -> {
                data = QuestionnaireResponseComposer.captured(saved);
                extension = ".fhir.json";
            }
            case "fhir-xml" -> {
                data = QuestionnaireResponseComposer.capturedXml(saved);
                extension = ".fhir.xml";
            }
            default -> {
                String key = format.substring(4);
                var requested = selected.exports().get(key);
                if (!requested.sameMapping(saved.plan().exports().get(key)))
                    throw new FormRefusal(FormRefusal.Code.REPORT, "The saved release does not provide the selected format.");
                var xml = OutsideFormExport.write(saved, key, facts(saved, key), requested.allFieldsRequired());
                data = xml.content();
                omitted = xml.omitted();
                missing = xml.missing();
                review = XmlExportReview.describe(saved, saved.plan().exports().get(key), missing, policy.include(), policy.messages());
                extension = ".xml";
            }
        }
        // Prepare both files from the same authorized revision before the final generation check.
        byte[] source = null;
        if (policy.source()) {
            try {
                source = QuestionnaireResponseComposer.captured(saved);
            } catch (SecurityException denied) {
                throw denied;
            } catch (RuntimeException unavailable) {
                // A failed optional encoding must not discard the primary document or disclose a value.
            }
        }
        if (!Objects.equals(generation, catalog.generation())) throw new SecurityException();
        if (missing.isEmpty()) {
            audit.write(user, FormAudit.Event.EXPORTED, address, format);
            add(zip, path + extension, data);
        } else if (policy.include()) {
            audit.write(user, FormAudit.Event.EXPORTED, address, format + ":incomplete");
            add(zip, "incomplete/" + path + extension, data);
        } else {
            audit.write(user, FormAudit.Event.REFUSED, address, format + ":withheld");
        }
        if (!omitted.isEmpty()) add(zip, path + "-omitted.txt", bytes(String.join("\n", omitted)));
        if (!missing.isEmpty()) add(zip, path + "-missing.txt", bytes(String.join("\n", missing)));
        if (!review.isEmpty()) add(zip, path + "-review.txt", bytes(review));
        if (policy.source()) {
            if (source == null) {
                audit.write(user, FormAudit.Event.REFUSED, address, format + ":source-fhir");
            } else {
                audit.write(user, FormAudit.Event.EXPORTED, address, format + ":source-fhir");
                add(zip, "source/" + path + ".fhir.json", source);
            }
        }
        return new Delivery(!missing.isEmpty(), policy.source() && source == null);
    }

    private Map<String, String> facts(ExportedForm saved, String key) throws FormRefusal {
        var result = new HashMap<String, String>();
        var requested = saved.plan().exports().get(key).fields().stream().map(field -> field.patient())
                .filter(Objects::nonNull).distinct().toList();
        if (requested.isEmpty()) return result;
        var person = patients.getDemographicById(saved.record().demographicNo());
        if (person == null) throw new SecurityException();
        for (String fact : requested) {
            String value = switch (fact) {
                case "name" -> name(person);
                case "healthNumber" -> person.getHin();
                case "birthDate", "birthMonth" -> birth(person, fact.equals("birthDate"));
                case "sex" -> person.getSex();
                case "postalPrefix" -> person.getPostal() == null || person.getPostal().length() < 3
                        ? null : person.getPostal().substring(0, 3);
                default -> throw new IllegalArgumentException();
            };
            if (value != null && !value.isBlank()) result.put(fact, value);
        }
        return result;
    }

    private static String name(Demographic person) {
        if (Objects.toString(person.getLastName(), "").isBlank()) return person.getFirstName();
        if (Objects.toString(person.getFirstName(), "").isBlank()) return person.getLastName();
        return person.getFormattedName();
    }

    private static String birth(Demographic person, boolean includeDay) throws FormRefusal {
        String year = person.getYearOfBirth();
        String month = person.getMonthOfBirth();
        String day = includeDay ? person.getDateOfBirth() : null;
        if (year == null || month == null || includeDay && day == null) return null;
        try {
            int birthYear = Integer.parseInt(year);
            if (birthYear < 1000 || birthYear > 9999) return null;
            var date = java.time.YearMonth.of(birthYear, Integer.parseInt(month));
            return includeDay ? date.atDay(Integer.parseInt(day)).toString() : date.toString();
        } catch (NumberFormatException | java.time.DateTimeException invalid) {
            throw new FormRefusal(FormRefusal.Code.REPORT, "The birth date cannot be represented.");
        }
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
