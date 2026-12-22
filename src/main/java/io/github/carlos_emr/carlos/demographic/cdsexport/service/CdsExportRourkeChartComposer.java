/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto;
import io.github.carlos_emr.carlos.form.FrmRourke2017Record;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import io.github.carlos_emr.carlos.form.structured.rourke.RourkeReport;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.model.FormBooleanValue;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.util.Rourke2017PdfReport;
import io.github.carlos_emr.carlos.form.util.Rourke2020PdfReport;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.Column;
import jakarta.persistence.Transient;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.sf.jasperreports.engine.JRException;
import org.springframework.stereotype.Service;

/**
 * Prints the current revision of a Rourke Baby Record 2017 or 2020 (the latest saved row of the
 * form for the patient) through the form engine when an installed package saved it ({@link
 * CdsExportEngineFormComposer}), otherwise through its pinned report or the form's fixed Jasper pages
 * ({@link Rourke2017PdfReport}, {@link Rourke2020PdfReport}: bundled DejaVu fonts only), beside
 * the revision's data summary. Earlier revisions stay data summaries only.
 *
 * <p>The form's values are the captured revision row and its captured checkbox rows ({@code
 * form_boolean_value}), read into the form's own entity so {@code toProperties()} fills the pages
 * exactly as the clinician's print does. Both editions use the saved name, date of birth,
 * FSA and immunization notes. Nothing is read from the form table again.
 * Text with no stored value prints blank. A value the pages
 * cannot print completely (a character DejaVu lacks, text that would be clipped) refuses the
 * printed chart with its category; the data summary still carries every value exactly.
 *
 * @since 2026-11-13
 */
@Service
public class CdsExportRourkeChartComposer implements CdsExportDataSummaryOccurrenceService.Printer {
    private static final String DEMOGRAPHIC_COLUMN = "demographic_no";

    static final Map<String, String> SUB_CLASSES =
            Map.of(
                    FormRourke2017.FORM_TABLE, "Rourke Baby Record 2017",
                    FormRourke2020.FORM_TABLE, "Rourke Baby Record 2020");
    static final List<Integer> PAGES = List.of(1, 2, 3, 4);
    static final String MAPPING_MISMATCH = "FORM_MAPPING_MISMATCH";

    private final CdsExportPrintedFormReadDao references;
    private final CdsExportEngineFormComposer engine;

    public CdsExportRourkeChartComposer(CdsExportPrintedFormReadDao references, CdsExportEngineFormComposer engine) {
        this.references = Objects.requireNonNull(references);
        this.engine = Objects.requireNonNull(engine);
    }

    @Override
    public boolean prints(CdsExportDataSummaryPlanner.Group group) {
        return group.kind() == CdsExportDataSummaryRegistry.Kind.ENCOUNTER_FORM
                && SUB_CLASSES.containsKey(group.table())
                && !group.detached()
                && group.revisions() > 0
                && group.revision() == group.revisions();
    }

    @Override
    public String readObject() {
        return "_form";
    }

    @Override
    public CdsExportDataSummaryOccurrenceService.Printed print(
            CdsExportDataSummaryPlanner.Group group, CdsExportDataSummaryOccurrenceService.Plan plan)
            throws IOException {
        return print(group, plan, () -> {
            throw new SecurityException("CDS_EXPORT_RENDER_AUTHORIZATION_REQUIRED");
        });
    }

    @Override
    public CdsExportDataSummaryOccurrenceService.Printed print(
            CdsExportDataSummaryPlanner.Group group, CdsExportDataSummaryOccurrenceService.Plan plan, Supplier<LoggedInInfo> reader)
            throws IOException {
        // A printed chart reads the provider directory live, outside the capture: a chart that
        // prints one is never adopted by a resumed export (CdsExportChartInputs).
        CdsExportChartInputs.uncaptured();
        var root = group.rows().getFirst();
        var output = new ByteArrayOutputStream();
        try {
            boolean edition2017 = FormRourke2017.FORM_TABLE.equals(group.table());
            var revision = plan.reportRevisions().get(group.table());
            String patient = root.text(DEMOGRAPHIC_COLUMN);
            if (patient == null || !patient.equals(plan.demographic().get(DEMOGRAPHIC_COLUMN))
                    || !group.id().equals(root.text("ID"))) {
                throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
            }
            requireRevision(group, revision);
            boolean installed = engine.saved(revision);
            var selected = installed ? Optional.<NativeFormRegistry.Definition>empty() : release(group, revision, this::captured);
            if (installed) {
                output.writeBytes(engine.print(reader.get(), revision));
            } else if (selected.isPresent()) {
                var definition = selected.get();
                RourkeReport.write(output, definition, properties(group, plan.demographic(), definition.bindings()), PAGES);
            } else if (edition2017) {
                Rourke2017PdfReport.write(output, properties(group, plan.demographic()), PAGES);
            } else {
                Rourke2020PdfReport.write(output, properties(group, plan.demographic()), PAGES);
            }
        } catch (Rourke2020PdfReport.RenderingException refused) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(refused.reason().name());
        } catch (CdsExportDataSummaryOccurrenceService.PrintRefusal refused) {
            throw refused;
        } catch (JRException | IOException _) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(
                    CdsExportDataSummaryOccurrenceService.RENDER_FAILED);
        }
        var metadata = new LinkedHashMap<String, String>();
        CdsExportDateDto event = date(root.text("formCreated"));
        if (event != null) metadata.put("formCreated", "Reports/EventDateTime");
        String providerNo = root.text("provider_no");
        var provider = providerNo == null || providerNo.isBlank() ? null : references.provider(providerNo);
        String author = provider == null ? null : provider.lastName() + ", " + provider.firstName();
        if (author != null) metadata.put("provider_no", "Reports/SourceAuthorPhysician");
        return new CdsExportDataSummaryOccurrenceService.Printed(
                output.toByteArray(), SUB_CLASSES.get(group.table()), event, author, metadata, List.of());
    }

    @FunctionalInterface
    interface ReportLookup {
        NativeFormRegistry.Definition load(String view, Release release) throws IOException;
    }

    /** A release that neither the engine nor the earlier forms know is refused by name. Its visit never prints on another edition. */
    private NativeFormRegistry.Definition captured(String view, Release release) throws IOException {
        try {
            return NativeFormRegistry.captured(view, release);
        } catch (IOException _) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(
                    engine.isRunning() ? CdsExportEngineFormComposer.RELEASE_MISSING : CdsExportEngineFormComposer.ENGINE_NOT_RUNNING);
        }
    }

    private static void requireRevision(CdsExportDataSummaryPlanner.Group group, ReportRevision revision)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        var root = group.rows().getFirst();
        if (revision == null || !revision.table().equals(group.table())
                || !group.id().equals(Integer.toString(revision.record()))
                || !group.id().equals(root.text("ID"))
                || !Integer.toString(revision.patient()).equals(root.text(DEMOGRAPHIC_COLUMN))) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        }
    }

    /** Resolve only the revision seen by the export reader, without a live chart or deployment lookup for legacy rows. */
    static Optional<NativeFormRegistry.Definition> release(
            CdsExportDataSummaryPlanner.Group group, ReportRevision revision, ReportLookup lookup) throws IOException {
        requireRevision(group, revision);
        // A null digest from the left join is explicit evidence of an unpinned row.
        // An absent revision above is ambiguous and does not authorize a Jasper fallback.
        if (revision.digest() == null) return Optional.empty();
        var pin = new Release(revision.form(), revision.edition(), revision.digest());
        String view = FormRourke2017.FORM_TABLE.equals(group.table())
                ? "formrourke2017complete" : "formrourke2020complete";
        var selected = lookup.load(view, pin);
        if (!group.table().equals(selected.table()) || !view.equals(selected.view()) || !pin.equals(selected.release())) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        }
        return Optional.of(selected);
    }

    /** A Jasper export uses the identity recorded on the visit, even for an imported, unpinned form. */
    static Properties properties(CdsExportDataSummaryPlanner.Group group, Map<String, String> demographic)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        return properties(group, demographic, null);
    }

    private static Map<String, FormBooleanValue> capturedFlags(CdsExportDataSummaryPlanner.Group group,
                                                               CdsExportDataSummaryPlanner.Row root,
                                                               FormBindings bindings)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        boolean mounted = bindings != null;
        Set<String> allowed = mounted ? bindings.fields().stream()
                .filter(field -> field.kind().flag()).map(FormBindings.Field::key).collect(Collectors.toSet()) : Set.of();
        var booleans = new HashMap<String, FormBooleanValue>();
        for (var row : group.rows()) {
            if (!"form_boolean_value".equals(row.table())) continue;
            String key = row.text("field_name");
            if (key == null) throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
            // Unknown imported flags remain in the exact data summary. Never turn them into
            // arbitrary Jasper parameters, especially names that also denote captured scalars.
            if (!printableFlag(root, key, mounted, allowed)) continue;
            String value = row.text("value");
            // The fixed templates mark a choice whenever its parameter is non-null, even
            // for an empty string. Only an explicit, valid positive may supply that parameter.
            if (value == null || "0".equals(value)) continue;
            requireCapturedFlag(group, row, value);
            booleans.put(key, new FormBooleanValue(group.table(), Integer.valueOf(group.id()), key, true));
        }
        return booleans;
    }

    private static boolean printableFlag(CdsExportDataSummaryPlanner.Row root, String key,
                                         boolean mounted, Set<String> allowed) {
        if (root.values().containsKey(key) || "c_startOfGestation".equals(key)) return false;
        return !mounted || allowed.contains(key);
    }

    private static void requireCapturedFlag(CdsExportDataSummaryPlanner.Group group,
                                            CdsExportDataSummaryPlanner.Row row, String value)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        if (!"1".equals(value) || !group.id().equals(row.text("form_id"))
                || !group.table().equals(row.text("form_name"))) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        }
    }

    private static void addCapturedNotes(CdsExportDataSummaryPlanner.Group group,
                                         CdsExportDataSummaryPlanner.Row root, Properties props)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        for (var row : group.rows()) {
            if (!"native_form_note".equals(row.table())) continue;
            String key = row.text("note_key");
            String value = row.text("note_text");
            if (!"Rourke2017".equals(row.text("form_class")) || !group.id().equals(row.text("form_id"))
                    || !root.text(DEMOGRAPHIC_COLUMN).equals(row.text(DEMOGRAPHIC_COLUMN))
                    || !("p3_immunization".equals(key) || "p4_immunization".equals(key))
                    || value == null || props.putIfAbsent(key, value) != null) {
                throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
            }
        }
    }

    /** Only the 2017 edition accepts captured note extensions, in both pinned and Jasper reports. */
    static Properties properties(CdsExportDataSummaryPlanner.Group group, Map<String, String> demographic,
                                 FormBindings bindings)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        boolean edition2017 = FormRourke2017.FORM_TABLE.equals(group.table());
        var root = group.rows().getFirst();
        boolean mounted = bindings != null;
        boolean hasNotes = group.rows().stream().anyMatch(row -> "native_form_note".equals(row.table()));
        if ((mounted || hasNotes) && (!group.id().equals(root.text("ID")) || demographic.get(DEMOGRAPHIC_COLUMN) == null
                || !demographic.get(DEMOGRAPHIC_COLUMN).equals(root.text(DEMOGRAPHIC_COLUMN)))) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        }
        var booleans = capturedFlags(group, root, bindings);
        if (edition2017) {
            var form = entity(FormRourke2017.class, root);
            form.setBooleanValueMap(booleans);
            var props = form.toProperties();
            addCapturedNotes(group, root, props);
            setSavedAge(props, form.getStartOfGestation(), form.getC_birthDate());
            return props;
        }
        if (hasNotes) throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        var form = entity(FormRourke2020.class, root);
        form.setBooleanValueMap(booleans);
        var props = form.toProperties();
        setSavedAge(props, form.getStartOfGestation(), form.getC_birthDate());
        return props;
    }

    private static void setSavedAge(Properties props, Date start, Date birth) {
        props.setProperty("c_gestationalAge", start == null || birth == null || birth.before(start) ? ""
                : FrmRourke2017Record.gestationalAgeInWeeks(start, birth) + " weeks");
    }

    /**
     * The form entity holding the captured revision: every persistent field takes the stored
     * value of its column. A column the capture lacks, or a value its field type cannot hold,
     * refuses the print ({@code FORM_MAPPING_MISMATCH}) rather than printing a guess.
     */
    static <T> T entity(Class<T> type, CdsExportDataSummaryPlanner.Row row)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        try {
            T entity = type.getDeclaredConstructor().newInstance();
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || field.isAnnotationPresent(Transient.class)
                        || Map.class.isAssignableFrom(field.getType())) continue;
                var column = field.getAnnotation(Column.class);
                String name = column != null && !column.name().isEmpty() ? column.name() : field.getName();
                var value = row.values().get(name);
                if (value == null) throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
                String text = value.storage() == CdsExportDataSummaryPlanner.Storage.TEXT ? value.text() : null;
                if (value.storage() == CdsExportDataSummaryPlanner.Storage.BINARY)
                    throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
                field.setAccessible(true);
                field.set(entity, convert(field.getType(), text));
            }
            return entity;
        } catch (CdsExportDataSummaryOccurrenceService.PrintRefusal refused) {
            throw refused;
        } catch (ReflectiveOperationException | RuntimeException failed) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        }
    }

    private static Object convert(Class<?> type, String text)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        // Text with no stored value prints blank, as an empty one does (the 2017 form's own
        // properties already treat it so; the 2020 form's would fail on it). The data summary
        // still says which it was.
        if (type == String.class) return text == null ? "" : text;
        if (text == null) return null;
        if (type == Integer.class) return Integer.valueOf(text);
        // A zero date is what MariaDB stores for "no date"; the chart reads it as none.
        if (text.startsWith("0000-00-00")) return null;
        if (type == Timestamp.class) return text.length() == 10 ? Timestamp.valueOf(text + " 00:00:00") : Timestamp.valueOf(text);
        if (type == Date.class)
            return text.length() == 10 ? java.sql.Date.valueOf(text) : Timestamp.valueOf(text);
        throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
    }

    private static CdsExportDateDto date(String value) {
        if (value == null) return null;
        try {
            return new CdsExportDateDto(CdsExportDateDto.Precision.DATE, LocalDate.parse(value).toString());
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }
}
