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

import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsFormSources;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecord;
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
import java.util.Optional;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;

/**
 * Prints only the latest encounter form beside its data summary. The engine
 * verifies the captured record and its child rows against the installed package.
 *
 * @since 2026-11-13
 */
@Service
public class CdsExportEncounterFormComposer implements CdsExportDataSummaryOccurrenceService.Printer {
    private static final String DEMOGRAPHIC_COLUMN = "demographic_no";

    static final String MAPPING_MISMATCH = "FORM_MAPPING_MISMATCH";

    private final CdsExportPrintedFormReadDao references;
    private final CdsExportEngineFormComposer engine;

    /**
     * Create the encounter-form printer for authenticated mapped records and engine snapshots.
     *
     * @param references CdsExportPrintedFormReadDao for provider names only
     * @param engine CdsExportEngineFormComposer resolving approved packages and enforcing form access
     */
    public CdsExportEncounterFormComposer(CdsExportPrintedFormReadDao references, CdsExportEngineFormComposer engine) {
        this.references = Objects.requireNonNull(references);
        this.engine = Objects.requireNonNull(engine);
    }

    @Override
    public boolean prints(CdsExportDataSummaryPlanner.Group group) {
        return suppliesAnswers(group) && group.revision() == group.revisions();
    }

    /**
     * Check whether a captured group can supply answers. No authorization or reading happens here.
     *
     * @param group CdsExportDataSummaryPlanner.Group from a captured chart
     * @return boolean true for a version of an attached mapped form or engine snapshot
     */
    @Override
    public boolean suppliesAnswers(CdsExportDataSummaryPlanner.Group group) {
        return group.kind() == CdsExportDataSummaryRegistry.Kind.ENCOUNTER_FORM
                && (CdsExportDataSummaryRegistry.formRoot(group.table()) || snapshot(group))
                && !group.detached()
                && group.revisions() > 0;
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
        var revision = plan.reportRevisions().get(snapshot(group) ? group.table() + "#" + group.id() : group.table());
        String patient = root.text(DEMOGRAPHIC_COLUMN);
        if (patient == null || !patient.equals(plan.demographic().get(DEMOGRAPHIC_COLUMN))
                || !group.id().equals(identity(root))) {
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        }
        requireRevision(group, revision);
        var paper = engine.print(reader, revision, captured(group, revision, Map.of()));
        var metadata = new LinkedHashMap<String, String>();
        String created = snapshot(group) ? "recorded_at" : CdsFormSources.reviewed().created();
        CdsExportDateDto event = snapshot(group) ? group.event() : date(root.text(created));
        if (event != null) metadata.put(created, "Reports/EventDateTime");
        String providerNo = root.text("provider_no");
        var provider = providerNo == null || providerNo.isBlank() ? null : references.provider(providerNo);
        String author = provider == null ? null : provider.lastName() + ", " + provider.firstName();
        if (author != null) metadata.put("provider_no", "Reports/SourceAuthorPhysician");
        return new CdsExportDataSummaryOccurrenceService.Printed(
                paper.pdf(), paper.title(), event, author, metadata, List.of());
    }

    /**
     * Convert a whole captured revision to FHIR. The caller supplies a chart-authorized reader.
     * The engine checks the installed release and all applicable form rights before disclosure.
     *
     * @param group CdsExportDataSummaryPlanner.Group containing the complete record and children
     * @param plan CdsExportDataSummaryOccurrenceService.Plan holding authenticated pins and history
     * @param reader LoggedInInfo authorized for the chart
     * @return an authorized UTF-8 R4 QuestionnaireResponse, or empty for authorized stored fields alone
     * @throws CdsExportDataSummaryOccurrenceService.PrintRefusal for a mismatched, missing or denied form
     * @throws IOException if the preceding captured completion cannot be loaded
     */
    @Override
    public Optional<byte[]> answers(CdsExportDataSummaryPlanner.Group group, CdsExportDataSummaryOccurrenceService.Plan plan, LoggedInInfo reader)
            throws IOException {
        CdsExportChartInputs.uncaptured();
        var revision = plan.reportRevisions().get(group.table() + "#" + group.id());
        if (revision == null && !snapshot(group)) revision = plan.reportRevisions().get(group.table());
        requireRevision(group, revision);
        if (!Integer.toString(revision.patient()).equals(plan.demographic().get(DEMOGRAPHIC_COLUMN)))
            throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
        return engine.answers(reader, revision, captured(group, revision,
                snapshot(group) ? plan.previousCompletion(group.id()) : Map.of()), plan.zone());
    }

    /** Preserve SQL nulls and blank strings separately. No defaults from today's demographics. */
    private static CapturedRecord captured(CdsExportDataSummaryPlanner.Group group, ReportRevision revision, Map<String, String> previous)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        if (snapshot(group)) {
            // The authoritative content of an engine revision is its snapshot. Answer rows
            // are its search index. The summary includes both, even on a digest failure.
            var row = group.rows().getFirst();
            var digest = row.values().get("snapshot_sha256");
            if (digest == null || digest.storage() != CdsExportDataSummaryPlanner.Storage.BINARY || digest.bytes() != 32)
                throw new CdsExportDataSummaryOccurrenceService.PrintRefusal(MAPPING_MISMATCH);
            return new CapturedRecord(group.table(), revision.digest(), row.assessed().fields(), Map.of(), true, revision.created(), previous);
        }
        // A package cannot decode binary columns. For unclaimed records the engine
        // only needs the root's author fields to authorize the summary attachment.
        // The XML writer retains binary metadata from the complete captured group.
        if (revision.rendering() != null && CdsExportEngineFormComposer.PACKAGE_NOT_INSTALLED.equals(revision.rendering().refusal()))
            return new CapturedRecord(group.table(), revision.digest(), group.rows().getFirst().assessed().fields(), Map.of());
        var children = new HashMap<String, List<Map<String, String>>>();
        for (String table : CdsExportDataSummaryRegistry.formChildren(group.table())) {
            children.put(table, new ArrayList<>());
        }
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

    private static boolean snapshot(CdsExportDataSummaryPlanner.Group group) {
        return CdsExportDataSummaryRegistry.ENGINE_REVISIONS.equals(group.table());
    }

    private static String identity(CdsExportDataSummaryPlanner.Row row) {
        if (CdsExportDataSummaryRegistry.ENGINE_REVISIONS.equals(row.table())) return row.text("revision_id");
        return row.text(row.values().containsKey("ID") ? "ID" : "id");
    }

    private static void requireRevision(CdsExportDataSummaryPlanner.Group group, ReportRevision revision)
            throws CdsExportDataSummaryOccurrenceService.PrintRefusal {
        var root = group.rows().getFirst();
        if (revision == null || !group.table().equals(root.table()) || !revision.table().equals(group.table())
                || !group.id().equals(Integer.toString(revision.record()))
                || !group.id().equals(identity(root))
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
