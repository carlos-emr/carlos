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
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecord;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * Prints the current revision of a Rourke Baby Record 2017 or 2020 (the latest saved row of the
 * form for the patient) beside the revision's data summary. The guides come only from an approved
 * installed package, through the form engine ({@link CdsExportEngineFormComposer}). They are licensed
 * work, so no page or image kept in CARLOS may stand in for the package. Earlier revisions stay data
 * summaries only.
 *
 * <p>The engine receives the captured revision row with its captured checkbox and note rows.
 * Nothing is read from the form table again. A chart that cannot be printed, including one with no
 * package installed, is refused with its category. The data summary still carries every value exactly.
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
        var revision = plan.reportRevisions().get(group.table());
        String patient = root.text(DEMOGRAPHIC_COLUMN);
        if (patient == null || !patient.equals(plan.demographic().get(DEMOGRAPHIC_COLUMN))
                || !group.id().equals(root.text("ID"))) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        }
        requireRevision(group, revision);
        byte[] pdf = engine.print(reader, revision, captured(group, revision));
        var metadata = new LinkedHashMap<String, String>();
        CdsExportDateDto event = date(root.text("formCreated"));
        if (event != null) metadata.put("formCreated", "Reports/EventDateTime");
        String providerNo = root.text("provider_no");
        var provider = providerNo == null || providerNo.isBlank() ? null : references.provider(providerNo);
        String author = provider == null ? null : provider.lastName() + ", " + provider.firstName();
        if (author != null) metadata.put("provider_no", "Reports/SourceAuthorPhysician");
        return new CdsExportDataSummaryOccurrenceService.Printed(
                pdf, SUB_CLASSES.get(group.table()), event, author, metadata, List.of());
    }

    /** Preserve SQL nulls and blank strings separately. No defaults from today's demographics. */
    private static CapturedRecord captured(CdsExportDataSummaryPlanner.Group group, ReportRevision revision)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        var children = new HashMap<String, List<Map<String, String>>>();
        children.put("form_boolean_value", new ArrayList<>());
        if (FormRourke2017.FORM_TABLE.equals(group.table())) children.put("native_form_note", new ArrayList<>());
        var root = group.rows().getFirst();
        for (var row : group.rows()) {
            if (row.values().values().stream().anyMatch(value -> value.storage() == CdsExportDataSummaryPlanner.Storage.BINARY))
                throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
            if (row == root) continue;
            var relation = children.get(row.table());
            if (relation == null) throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
            relation.add(row.assessed().fields());
        }
        return new CapturedRecord(group.table(), revision.digest(), root.assessed().fields(), children);
    }

    private static void requireRevision(CdsExportDataSummaryPlanner.Group group, ReportRevision revision)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        var root = group.rows().getFirst();
        if (revision == null || !group.table().equals(root.table()) || !revision.table().equals(group.table())
                || !group.id().equals(Integer.toString(revision.record()))
                || !group.id().equals(root.text("ID"))
                || !Integer.toString(revision.patient()).equals(root.text(DEMOGRAPHIC_COLUMN))) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        }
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
