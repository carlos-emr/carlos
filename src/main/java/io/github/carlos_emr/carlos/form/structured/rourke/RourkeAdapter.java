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
package io.github.carlos_emr.carlos.form.structured.rourke;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.service.CivilAgeCalculator;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRourke2017Record;
import io.github.carlos_emr.carlos.form.FrmRourke2020Record;

import static io.github.carlos_emr.carlos.form.structured.rourke.RourkeSchema.*;

/**
 * Adapter for revisioned visit grids with owned rows and sparse flags. The host authenticates
 * the release, scope, editor and retry identity. All native writes join that same transaction.
 */
public final class RourkeAdapter implements NativeFormAdapter, NativeFormAdapter.ChartRefresh {
    private static final String TO_CENTIMETRES = "toCentimetres";
    private static final String BULK_CHOICES = "bulkChoices";
    private static final String BIRTH_DATE = "c_birthDate";
    private static final String GRAPHS = "graphs";
    private static final String WORKFLOW_ASSET = "assets/workflow.json";

    private final RourkeEdition edition;

    public RourkeAdapter() {
        this(RourkeEdition.GUIDE_2017);
    }

    private RourkeAdapter(RourkeEdition edition) {
        this.edition = edition;
    }

    public static RourkeAdapter for2020() {
        return new RourkeAdapter(RourkeEdition.GUIDE_2020);
    }

    @Override public java.util.Set<String> capabilities() {
        var features = new java.util.HashSet<>(java.util.Set.of(
                "age-display", "appointment-context", "autosave", "character-count",
                "choice-group", "clear-group", "conditional-requirement", "date-normalization",
                "date-picker", "date-shortcut", "demographic-prefill", "edition-layout",
                "explicit-defaults", "gestational-age", "growth-graph", "historical-provenance",
                "measurement-read", "measurement-write", "multi-page", "reference-document",
                "signature-text", "sparse-flags", "supplemental-notes", "tab-navigation",
                "template-print", "unit-conversion", "visit-grid"));
        if (edition == RourkeEdition.GUIDE_2020) features.add("bulk-choice");
        return java.util.Set.copyOf(features);
    }

    @Override public java.util.Set<String> childTables() {
        return edition.noteKeys.isEmpty() ? java.util.Set.of("form_boolean_value")
                : java.util.Set.of("form_boolean_value", "native_form_note");
    }
    @Override public String legacyRoute(FrmRecord legacyForm) {
        boolean matches = switch (edition) {
            case GUIDE_2017 -> legacyForm instanceof FrmRourke2017Record;
            case GUIDE_2020 -> legacyForm instanceof FrmRourke2020Record;
        };
        return matches ? edition.view : null;
    }
    @Override public java.util.Set<String> legacyReports() {
        return java.util.Set.of("graph", "printAllJasperReport");
    }
    @Override public String legacyTable(String view) { return edition.view.equals(view) ? edition.table : null; }
    @Override public String family() { return "native-row-and-flags"; }
    @Override public boolean autosave() { return true; }

    @Override public boolean supports(String view, String formClass, String table) {
        return edition.view.equals(view) && edition.form.equals(formClass) && edition.table.equals(table);
    }

    @Override public void verify(Definition definition) throws IOException {
        if (!supports(definition.view(), definition.formClass(), definition.table())) {
            throw new IOException("Inconsistent form route");
        }
        verifyBindings(definition.bindings(), edition);
        RourkeReport.verify(definition);
        var workflow = definition.asset(WORKFLOW_ASSET);
        if (workflow == null || !"start_of_gestation".equals(workflow.at("/columnAliases/c_startOfGestation").asText())
                || !(edition.noteKeys.isEmpty() ? edition.table : "native_form_note")
                        .equals(workflow.at("/noteStorage/storage").asText())
                || !workflow.path(TO_CENTIMETRES).isArray()
                || !"https://www.rourkebabyrecord.ca/".equals(workflow.path("about").asText())) {
            throw new IOException("Missing native workflow contract");
        }
        if (edition == RourkeEdition.GUIDE_2020) {
            AgeDisplay.read(workflow.path("ageDisplay"));
            verifyBulkChoices(workflow.path("pages"));
        }
    }

    private static void verifyBulkChoices(JsonNode pages) throws IOException {
        var positives = new HashSet<String>();
        int actions = 0;
        for (var page : pages) {
            for (var action : page.path(BULK_CHOICES)) {
                actions++;
                for (var member : action.path("keys")) {
                    String key = member.asText();
                    if (!key.endsWith("Ok") || !positives.add(key)) {
                        throw new IOException("Invalid or repeated positive choice");
                    }
                }
            }
        }
        // The source contains one additional positive response outside any column with a bulk header.
        if (pages.size() != 4 || actions != 60 || positives.size() != 449
                || positives.contains("p3_firearmSafetyOk")) {
            throw new IOException("Incomplete visit column actions");
        }
    }

    /** Thresholds are expressed in completed civil months and apply only to the initial display. */
    record AgeDisplay(int monthsFrom, int yearsFromMonths) {
        static AgeDisplay read(JsonNode rules) throws IOException {
            var months = rules.path("monthsFrom");
            var years = rules.path("yearsFromMonths");
            if (!rules.isObject() || rules.size() != 2 || !months.isInt() || !years.isInt()
                    || months.intValue() < 1 || years.intValue() < 12 || years.intValue() > 1200
                    || years.intValue() <= months.intValue()) {
                throw new IOException("Invalid age display rules");
            }
            return new AgeDisplay(months.intValue(), years.intValue());
        }

        String unit(LocalDate birth, LocalDate today) {
            if (birth == null || birth.isAfter(today)) return "day";
            long months = CivilAgeCalculator.calculate(birth, today).orElseThrow().months();
            if (months < monthsFrom) return "day";
            return months < yearsFromMonths ? "month" : "year";
        }
    }

    static void verifyBindings(FormBindings bindings, RourkeEdition edition) throws IOException {
        if (!("rourke-" + edition.year).equals(bindings.id()) || !edition.year.equals(bindings.edition())
                || bindings.schema() != 2 || bindings.fields().size() != edition.fields
                || bindings.groups().size() != edition.groups
                || bindings.visits().size() != 12 || !bindings.actions().containsAll(
                        List.of(FormBindings.Action.SAVE, FormBindings.Action.SAVE_EXIT))) {
            throw new IOException("Incomplete visit grid form definition");
        }
        var pending = new HashSet<>(edition.types.keySet());
        pending.removeIf(edition::preserved);
        var notes = new HashSet<>(edition.noteKeys);
        var names = new HashSet<String>();
        for (var field : bindings.fields()) {
            String key = field.key();
            if (!names.add(key) || edition.preserved(key) || "start_of_gestation".equals(key)) {
                throw new IOException("Ambiguous form identifier");
            }
            verifyField(edition, field, key, notes, pending);
        }
        if (!pending.isEmpty() || !notes.isEmpty()) throw new IOException("Missing visit grid bindings");
    }

    /** An initial selection can only record the existing Not Discussed response. */
    static void verifyFlag(RourkeEdition edition, FormBindings.Field field) throws IOException {
        String key = field.key();
        if (key.length() > 50 || edition.types.containsKey(column(key)) || edition.noteKeys.contains(key)) {
            throw new IOException("Invalid native flag");
        }
        if (field.semantics().emptyHint() && !key.endsWith("NotDiscussed")) {
            throw new IOException("Unexpected initial discussion selection");
        }
    }

    private static void verifyField(RourkeEdition edition, FormBindings.Field field, String key,
                                    java.util.Set<String> notes, java.util.Set<String> pending) throws IOException {
        if (field.kind().flag()) {
            verifyFlag(edition, field);
            return;
        }
        if (notes.remove(key)) {
            if (field.kind() != FormBindings.Kind.TEXTAREA) throw new IOException("Invalid note binding");
            return;
        }
        if (!pending.remove(column(key)) || (LOCKED.contains(key) && !field.readOnly())) {
            throw new IOException("Invalid native column");
        }
        String type = edition.types.get(column(key));
        boolean day = "date".equals(type) && !BIRTH_DATE.equals(key);
        if (day != (field.semantics().valueType() == FormBindings.ValueType.DATE)
                || "int(11)".equals(type) != (field.kind() == FormBindings.Kind.SELECT)) {
            throw new IOException("Inconsistent column type");
        }
    }

    @Override public Opening open(LoggedInInfo actor, Definition definition, int patient, int source, String view)
            throws IOException {
        verify(definition);
        return opening(actor, definition, patient, source, "1".equals(view), false);
    }

    /** A recovered receipt cannot turn an intervening save into a deliberate historical edit. */
    @Override public Opening resumeAutosave(LoggedInInfo actor, Definition definition, int patient, int saved)
            throws IOException {
        verify(definition);
        if (saved <= 0) throw new RehabSubmission.Stale();
        return opening(actor, definition, patient, saved, false, true);
    }

    private Opening opening(LoggedInInfo actor, Definition definition, int patient, int source,
                                   boolean readOnly, boolean resume) {
        var print = RourkeReprint.forDisplay(definition);
        return transaction(edition, actor, patient, source, false, store -> {
            boolean atomic = store.transactional();
            var snapshot = load(actor, store, patient, source, resume);
            if (resume && (!atomic || snapshot.latest() != snapshot.source())) throw new RehabSubmission.Stale();
            var issues = new HashMap<String, String>();
            for (var field : definition.bindings().fields()) {
                if (snapshot.unusual().containsKey(field.key())) issues.put(field.key(), "unrecognized");
            }
            var context = context(definition, snapshot, actor.getLocale(), print);
            if (!atomic) context.put("storageReadOnly", true);
            return new Opening(snapshot.created(), "", snapshot.fingerprint(), snapshot.values(), edition.noteKeys,
                    context, issues, !atomic || readOnly || edition.archived(snapshot.values().columns()));
        });
    }

    /** Called exclusively for authorized editors, never on report, history or autosave continuation. */
    @Override public Map<String, Object> chartRefresh(LoggedInInfo actor, Definition definition, int patient,
                                                       int source, Opening opening) {
        if (source <= 0 || opening.readOnly()) return Map.of();
        return transaction(edition, actor, patient, source, false, store -> {
            if (store.latest(patient, false) != source) return Map.of();
            var chart = store.chartIdentity(patient, false);
            var stored = opening.values().columns();
            var changes = RourkeDemographics.changes(chart, stored::get);
            boolean mismatch = RourkeDemographics.skippedIdentityDiffers(chart, stored, changes);
            if (changes.isEmpty()) return mismatch ? Map.of("identityMismatch", true) : Map.of();
            var display = new HashMap<String, Object>();
            if (changes.containsKey(BIRTH_DATE)) {
                var workflow = definition.asset(WORKFLOW_ASSET);
                projectAge(display, workflow, parseDate(changes.get(BIRTH_DATE)), LocalDate.now(ZoneId.systemDefault()));
            }
            var labels = Map.of(RourkeDemographics.NAME, "Name", BIRTH_DATE, "Date of birth",
                    RourkeDemographics.FSA, "FSA");
            return Map.of("changes", changes, "display", display, "labels", labels, "identityMismatch", mismatch,
                    "version", RourkeDemographics.version(patient, source, changes));
        });
    }

    @Override public int save(LoggedInInfo actor, Definition definition, int patient, int source,
                              String fingerprint, Map<String, String> posted) {
        if (!supports(definition.view(), definition.formClass(), definition.table())) {
            throw new IllegalArgumentException("Invalid form route");
        }
        return transaction(edition, actor, patient, source, true, store -> {
            var baseline = load(actor, store, patient, source, true);
            var edits = new HashMap<>(posted);
            String version = edits.remove(ChartRefresh.VERSION);
            var verified = version == null ? Map.<String, String>of()
                    : RourkeDemographics.verified(baseline, store.chartIdentity(patient, true), version);
            var candidate = baseline.patch(definition.bindings(), fingerprint, edits, verified);
            return store.append(baseline, candidate, actor.getLoggedInProviderNo());
        });
    }

    public static java.util.Optional<Definition> selected(LoggedInInfo actor, int patient, int source) {
        return selected(actor, patient, source, RourkeEdition.GUIDE_2017);
    }

    public static java.util.Optional<Definition> selected2020(LoggedInInfo actor, int patient, int source) {
        return selected(actor, patient, source, RourkeEdition.GUIDE_2020);
    }

    private static java.util.Optional<Definition> selected(LoggedInInfo actor, int patient, int source,
                                                            RourkeEdition edition) {
        try {
            var installed = NativeFormRegistry.resolve(edition.view, patient, source);
            if (installed.isEmpty() || source <= 0) return installed;
            var release = SpringUtils.getBean(NativeFormLedger.class).provenance(actor, edition.table, patient, source);
            return java.util.Optional.of(NativeFormRegistry.historical(installed.get(), release));
        } catch (IOException _) {
            throw new IllegalStateException("Cannot resolve form release");
        }
    }

    /** Same exact revision as the screen. Never mix present-day demographics into a stored report. */
    public static Properties report(LoggedInInfo actor, Definition definition, int patient, int source) {
        if (source <= 0) throw new IllegalArgumentException("Save the form before printing");
        if (!(definition.adapter() instanceof RourkeAdapter adapter)) {
            throw new IllegalArgumentException("Wrong native report adapter");
        }
        return transaction(adapter.edition, actor, patient, source, false, store -> {
            store.transactional();
            return load(actor, store, patient, source, false).report(definition.bindings());
        });
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run(RourkeStore store) throws SQLException;
    }

    private static <T> T transaction(RourkeEdition edition, LoggedInInfo actor, int patient, int source,
                                     boolean writing,
                                     Operation<T> operation) {
        if (patient <= 0 || source < 0) throw new IllegalArgumentException("Invalid record identity");
        if (writing && !TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Form transaction required");
        }
        var template = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        return Objects.requireNonNull(template.execute(_ -> {
            var security = SpringUtils.getBean(SecurityInfoManager.class);
            PatientRecordAccess.require(security, actor, Integer.toString(patient), "_form", writing ? "w" : "r");
            PatientRecordAccess.require(security, actor, Integer.toString(patient), "_demographic", "r");
            var dataSource = SpringUtils.getBean(DataSource.class);
            var connection = DataSourceUtils.getConnection(dataSource);
            try {
                if (!DataSourceUtils.isConnectionTransactional(connection, dataSource) || connection.getAutoCommit()) {
                    throw new IllegalStateException("Form storage is outside the host transaction");
                }
                return operation.run(new RourkeStore(connection, edition));
            } catch (SQLException failure) {
                // Database diagnostics can contain raw form values.
                throw new IllegalStateException("Native revision storage failed (" + failure.getSQLState() + ")");
            } finally {
                DataSourceUtils.releaseConnection(connection, dataSource);
            }
        }));
    }

    private static RourkeSnapshot load(LoggedInInfo actor, RourkeStore store, int patient, int source,
                                       boolean lock) throws SQLException {
        int latest = store.latest(patient, lock);
        if (source != 0) return store.read(patient, source, latest, lock);
        Demographic chart = SpringUtils.getBean(DemographicManager.class).getDemographic(actor, patient);
        if (chart == null || !Integer.valueOf(patient).equals(chart.getDemographicNo())) {
            throw new SecurityException("Chart unavailable");
        }
        var columns = new HashMap<String, String>();
        var edition = store.edition();
        for (String name : edition.types.keySet()) columns.put(binding(name), null);
        if (edition.types.containsKey("archived")) columns.put("archived", "0");
        columns.put("demographic_no", Integer.toString(patient));
        columns.put("formCreated", DISPLAY_DATE.format(LocalDate.now(ZoneId.systemDefault())));
        columns.put("c_pName", chart.getFormattedName());
        columns.put("c_male", "M".equalsIgnoreCase(chart.getSex()) ? "x" : "");
        columns.put("c_female", "F".equalsIgnoreCase(chart.getSex()) ? "x" : "");
        String birth = chart.getFormattedDob();
        columns.put(BIRTH_DATE, birth == null || birth.isBlank() ? null : display(BIRTH_DATE, birth));
        String postal = Objects.toString(chart.getPostal(), "").replaceAll("\\s+", "");
        columns.put("c_fsa", postal.length() >= 6 ? postal.substring(0, 3) : "");
        columns.put("c_APGAR1min", "-1");
        columns.put("c_APGAR5min", "-1");
        return new RourkeSnapshot(patient, 0, latest, new LegacyFormValues(columns, Map.of(), Map.of()), Map.of(), edition);
    }

    private static ResourceBundle resources(Locale locale, ResourceBundle english) {
        if (locale == null) return english;
        try {
            return ResourceBundle.getBundle("oscarResources", locale);
        } catch (java.util.MissingResourceException _) {
            return english;
        }
    }

    private Map<String, Object> context(Definition definition, RourkeSnapshot snapshot, Locale locale,
                                        RourkeReprint print) {
        var english = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);
        var labels = resources(locale, english);
        java.util.function.UnaryOperator<String> label = key ->
                (labels.containsKey(key) ? labels : english).getString(key);
        var workflow = definition.asset(WORKFLOW_ASSET);
        var result = new HashMap<String, Object>();
        result.put("storageDateRange", Map.of("minYear", 1000, "maxYear", 9999));
        result.put("autosave", true);
        result.put("measurementsUrl", "/encounter/MeasurementData");
        var omitted = RourkeReport.disclosures(definition.bindings(), snapshot.values(), print.layout());
        result.put("printOmissions", omitted.labels());
        result.put("printDisclosure", printDisclosure(omitted, label));
        if (print.unavailable()) result.put("printCorrectionUnavailable", true);
        result.put("demographicNo", snapshot.patient());
        LocalDate today = LocalDate.now(ZoneId.systemDefault());
        result.put("today", today.toString());
        result.put("aboutUrl", workflow.required("about").textValue());
        result.put(TO_CENTIMETRES, workflow.required(TO_CENTIMETRES));
        projectActions(result, workflow, label);
        var columns = snapshot.values().columns();
        String dob = columns.get(BIRTH_DATE);
        LocalDate birth = dob == null || !dob.contains("/") ? null : parseDate(dob);
        projectAge(result, workflow, birth, today);
        boolean female = "x".equalsIgnoreCase(columns.get("c_female"));
        boolean male = "x".equalsIgnoreCase(columns.get("c_male"));
        String sexKey = female ? "encounter.formRourke1.msgFemale" : "encounter.formRourke1.msgMale";
        result.put("sex", female == male ? "" : "(" + label.apply(sexKey) + ")");
        if (snapshot.source() > 0) projectReports(result, snapshot, female, male);
        return result;
    }

    private static Map<String, Object> printDisclosure(RourkeReport.Omitted omitted,
                                                        java.util.function.UnaryOperator<String> label) {
        var notice = new HashMap<String, Object>();
        notice.put("indexes", omitted.defaults());
        for (String key : List.of("title", "detail", "caption", "cancel", "proceed", "unavailable", "reason")) {
            notice.put(key, label.apply("form.rourke.printNotice." + key));
        }
        return Map.copyOf(notice);
    }

    private void projectAge(Map<String, Object> result, JsonNode workflow, LocalDate birth, LocalDate today) {
        result.put("birthDate", Objects.toString(birth, ""));
        if (edition == RourkeEdition.GUIDE_2020) {
            try {
                result.put("initialAgeUnit", AgeDisplay.read(workflow.path("ageDisplay")).unit(birth, today));
            } catch (IOException ex) {
                throw new IllegalStateException("Invalid verified age display rules", ex);
            }
        }
    }

    private void projectActions(Map<String, Object> result, JsonNode workflow,
                                java.util.function.UnaryOperator<String> label) {
        if (edition == RourkeEdition.GUIDE_2020) {
            var choices = new java.util.ArrayList<JsonNode>();
            for (var page : workflow.path("pages")) {
                for (var choice : page.path(BULK_CHOICES)) choices.add(choice);
            }
            result.put(BULK_CHOICES, List.copyOf(choices));
        }
        // The original release predates declarative graph labels. Preserve its native resource keys.
        result.put(GRAPHS, workflow.has(GRAPHS) ? workflow.required(GRAPHS) : List.of(
                Map.of("label", label.apply("encounter.formRourke1.btnGraphLenghtWeight"),
                        "urlKey", "lengthWeightUrl"),
                Map.of("label", label.apply("encounter.formRourke1.btnGraphHead"),
                        "urlKey", "headCircumferenceUrl")));
    }

    private void projectReports(Map<String, Object> result, RourkeSnapshot snapshot, boolean female, boolean male) {
        String base = "/form/formname?form_class=" + edition.form + "&demographic_no=" + snapshot.patient()
                + "&formId=" + snapshot.source();
        String config = "&__cfgfile=" + (edition == RourkeEdition.GUIDE_2020 ? "Rourke2020" : "rourke2017")
                + "printCfgPg";
        result.put("printUrl", base + "&submit=printAllJasperReport" + config + "1" + config + "2"
                + config + "3" + config + "4");
        if (female != male) {
            String prefix = "GrowthChartRourke2009" + (female ? "Girl" : "Boy");
            String graph = base + "&submit=graph&__cfgfile=" + prefix + "s";
            String data = "&__cfgGraphicFile=" + prefix + "Graphic";
            String data2 = "&__cfgGraphicFile1=" + prefix + "Graphic";
            result.put("lengthWeightUrl", graph + "&__cfgfile=" + prefix + "s3" + data + data + "2"
                    + data2 + "5" + data2 + "6&__numPages=2&__graphType=LENGTH&__template=" + prefix + "s");
            result.put("headCircumferenceUrl", graph + "2" + data + "3" + data
                    + "4&__graphType=HEAD_CIRC&__template=" + prefix + "spg2");
        }
    }
}
