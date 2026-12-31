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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportEncounterFormComposer.MAPPING_MISMATCH;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRendering;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryOccurrenceService.PrintRefusal;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecord;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Resolve the approved package from the captured ledger or the sole reader of a legacy
 * table. Only the package supplies the paper. The data summary records any refusal.
 */
@Service
public class CdsExportEngineFormComposer {
    static final String ENGINE_NOT_RUNNING = "FORM_ENGINE_NOT_RUNNING";
    static final String PACKAGE_NOT_INSTALLED = "FORM_PACKAGE_NOT_INSTALLED";
    static final String RELEASE_MISSING = "FORM_RELEASE_MISSING";
    static final String RELEASE_UNAVAILABLE = "FORM_RELEASE_UNAVAILABLE";
    static final String REPORT_REFUSED = "FORM_REPORT_REFUSED";

    record Paper(byte[] pdf, String title) {
        Paper {
            pdf = pdf.clone();
        }

        @Override
        public byte[] pdf() {
            return pdf.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Paper paper && Objects.equals(title, paper.title) && Arrays.equals(pdf, paper.pdf);
        }

        @Override
        public int hashCode() {
            return 31 * Objects.hashCode(title) + Arrays.hashCode(pdf);
        }

        @Override
        public String toString() {
            return "Paper[redacted]";
        }
    }

    private final ObjectProvider<CapturedReportService> reports;
    private final ObjectProvider<FormCatalog> catalogs;
    private final ObjectProvider<RecordDirectory> directories;

    /**
     * Defers lookup so that an export can start even when the form engine is absent. Every visit is
     * then refused by name and keeps its data summary.
     *
     * @param reports provider of the {@link CapturedReportService} used for an approved rendering
     * @param catalogs provider of the {@link FormCatalog} that resolves releases and source readers
     * @param directories provider of the {@link RecordDirectory} that identifies tables and saved releases
     */
    public CdsExportEngineFormComposer(ObjectProvider<CapturedReportService> reports, ObjectProvider<FormCatalog> catalogs,
                                       ObjectProvider<RecordDirectory> directories) {
        this.reports = reports;
        this.catalogs = catalogs;
        this.directories = directories;
    }

    /** Always one outcome: the approved rendering of the visit, or the reason that it has none. */
    ReportRendering resolve(ReportRevision revision) {
        try {
            Presenter approved = presenter(revision);
            requireReports();
            return approved.rendering();
        } catch (PrintRefusal refusal) {
            return ReportRendering.refused(refusal.reason());
        } catch (SecurityException denied) {
            throw denied;
        } catch (RuntimeException failure) {
            // A catalogue or directory failure must not prevent the summary.
            return ReportRendering.refused(RELEASE_UNAVAILABLE);
        }
    }

    private record Presenter(FormPlan plan, ReportRendering rendering) { }

    /** A catalogue can resolve a plan even if this process has no report service. */
    private CapturedReportService requireReports() throws PrintRefusal {
        var service = reports.getIfAvailable();
        if (service == null) throw new PrintRefusal(ENGINE_NOT_RUNNING);
        return service;
    }

    /** Resolve again on use. A removed or replaced reader must never change the paper chosen at capture. */
    Paper print(Supplier<LoggedInInfo> reader, ReportRevision revision, CapturedRecord rows) throws PrintRefusal {
        ReportRendering pin = revision.rendering();
        if (pin != null && pin.refusal() != null) throw new PrintRefusal(pin.refusal());
        Presenter presenter;
        try {
            presenter = presenter(revision);
        } catch (SecurityException denied) {
            throw new PrintRefusal(CdsExportDataSummaryOccurrenceService.NOT_AUTHORIZED);
        }
        if (!presenter.rendering().equals(pin)) throw new PrintRefusal(RELEASE_UNAVAILABLE);
        if (ReportRendering.DATA_ONLY.equals(pin.report())) throw new PrintRefusal(REPORT_REFUSED);
        var command = new ReportCommand(pin.form(), revision.patient(), Integer.toString(revision.record()), pin.source(),
                null, null, ReportRendering.ANSWERS.equals(pin.report()) ? null : pin.report(),
                ReportRendering.DEFAULT.equals(pin.selection()) ? null : pin.selection());
        // Run authorization belongs to the whole job. A denial by the package applies only to this print.
        LoggedInInfo user = reader.get();
        try {
            byte[] pdf = requireReports().render(user, presenter.plan(), command, rows);
            if (pdf == null || pdf.length == 0) throw new PrintRefusal(REPORT_REFUSED);
            FormPlan shown = presenter.plan().readerFor(pin.source());
            String title = shown.title().strip();
            if (!title.endsWith(shown.edition())) title += " " + shown.edition();
            // Reports/SubClass has room for 60 characters. Never cut a surrogate pair.
            if (title.length() > 60) title = title.substring(0, Character.isHighSurrogate(title.charAt(59)) ? 59 : 60);
            return new Paper(pdf, title);
        } catch (SecurityException denied) {
            throw new PrintRefusal(CdsExportDataSummaryOccurrenceService.NOT_AUTHORIZED);
        } catch (FormRefusal refused) {
            throw new PrintRefusal(switch (refused.code()) {
                case UNAVAILABLE -> RELEASE_UNAVAILABLE;
                case REPORT, CHECK -> REPORT_REFUSED;
                case DENIED -> CdsExportDataSummaryOccurrenceService.NOT_AUTHORIZED;
                default -> MAPPING_MISMATCH;
            });
        }
    }

    /** Export the captured answers using exactly the approved reader pinned for this version. */
    Optional<byte[]> answers(LoggedInInfo user, ReportRevision revision, CapturedRecord rows, java.time.ZoneId zone) throws PrintRefusal {
        var pin = revision.rendering();
        if (pin == null) throw new PrintRefusal(RELEASE_UNAVAILABLE);
        if (pin.refusal() != null) {
            // Only a still-unclaimed, untracked table may supply stored fields without a
            // package. A new reader could impose narrower rights than the chart's form right.
            if (PACKAGE_NOT_INSTALLED.equals(pin.refusal())) {
                if (revision.digest() != null || !pin.equals(resolve(revision))) throw new PrintRefusal(RELEASE_UNAVAILABLE);
                try {
                    requireReports().requireSourceAccess(user, revision.patient(), rows);
                } catch (FormRefusal denied) {
                    throw new PrintRefusal(CdsExportDataSummaryOccurrenceService.NOT_AUTHORIZED);
                }
                if (!pin.equals(resolve(revision))) throw new PrintRefusal(RELEASE_UNAVAILABLE);
                return Optional.empty();
            }
            throw new PrintRefusal(pin.refusal());
        }
        var approved = presenter(revision);
        if (!approved.rendering().equals(pin)) throw new PrintRefusal(RELEASE_UNAVAILABLE);
        var command = new ReportCommand(pin.form(), revision.patient(), Integer.toString(revision.record()), pin.source(),
                null, null, null, null);
        try {
            return Optional.of(requireReports().answers(user, approved.plan(), command, rows, zone));
        } catch (FormRefusal refused) {
            throw new PrintRefusal(refused.code() == FormRefusal.Code.DENIED
                    ? CdsExportDataSummaryOccurrenceService.NOT_AUTHORIZED : MAPPING_MISMATCH);
        }
    }

    private Presenter presenter(ReportRevision revision) throws PrintRefusal {
        FormCatalog catalog = catalogs.getIfAvailable();
        RecordDirectory directory = directories.getIfAvailable();
        if (catalog == null || directory == null) throw new PrintRefusal(ENGINE_NOT_RUNNING);
        String generation = catalog.generation();
        Presenter result = find(catalog, directory, revision);
        if (!Objects.equals(generation, catalog.generation())) throw new PrintRefusal(RELEASE_UNAVAILABLE);
        return result;
    }

    private static Presenter find(FormCatalog catalog, RecordDirectory directory, ReportRevision revision) throws PrintRefusal {
        String table = revision.table();
        String digest = revision.digest();
        var problems = catalog.problems();
        if (problems.stream().anyMatch(problem -> problem.formId() == null
                && (problem.label() == null || table.equals(problem.label())))) throw new PrintRefusal(RELEASE_UNAVAILABLE);
        if (digest != null) {
            var release = catalog.presenter(digest).or(() -> catalog.release(digest));
            if (release.isPresent()) {
                FormPlan plan = release.get();
                if (!plan.id().equals(revision.form())) throw new PrintRefusal(RELEASE_MISSING);
                if (CdsExportDataSummaryRegistry.ENGINE_REVISIONS.equals(table)) {
                    return paper(plan, Objects.requireNonNullElse(revision.source(), plan.numbering()), revision);
                }
                var keys = Stream.concat(Stream.of(plan, plan.historical()).filter(Objects::nonNull), plan.alternates().values().stream())
                        .map(FormPlan::numbering).distinct()
                        .filter(key -> directory.source(key).filter(source -> isKeptIn(source, table)).isPresent()).toList();
                if (keys.size() != 1) throw new PrintRefusal(MAPPING_MISMATCH);
                if (problems.stream().anyMatch(problem -> problem.formId() == null && keys.contains(problem.label())))
                    throw new PrintRefusal(RELEASE_UNAVAILABLE);
                return paper(plan, keys.getFirst(), revision);
            }
            if (catalog.releaseProblem(digest).filter(problem -> problem.state() != HandlerState.RELEASE_MISSING).isPresent())
                throw new PrintRefusal(RELEASE_UNAVAILABLE);
            if (directory.savedReleases().containsKey(digest)
                    || catalog.installed().stream().anyMatch(entry -> digest.equals(entry.manifest())))
                throw new PrintRefusal(RELEASE_MISSING);
        }

        if (CdsExportDataSummaryRegistry.ENGINE_REVISIONS.equals(table)) throw new PrintRefusal(RELEASE_MISSING);
        return sourceReader(catalog, directory, revision);
    }

    private static Presenter sourceReader(FormCatalog catalog, RecordDirectory directory, ReportRevision revision) throws PrintRefusal {
        String table = revision.table();
        // An earlier CARLOS may have named a release that this engine has never saved with.
        // A genuine legacy row uses the same table reader, without acquiring ledger provenance.
        var sources = directory.sources().stream().filter(source -> isKeptIn(source, table)).map(HistorySource::key).toList();
        if (catalog.problems().stream().anyMatch(problem -> problem.formId() == null && (problem.label() == null || sources.contains(problem.label())))
                || catalog.nameProblem(table).isPresent())
            throw new PrintRefusal(RELEASE_UNAVAILABLE);
        var readers = new ArrayList<Presenter>();
        for (String key : sources) {
            var reader = catalog.reader(key);
            // A retired release may remain revoked alongside its approved successor.
            if (catalog.sourceProblem(key).filter(problem -> reader.isEmpty() || problem.state() != HandlerState.REVOKED).isPresent())
                throw new PrintRefusal(RELEASE_UNAVAILABLE);
            if (reader.isPresent()) {
                if (directory.source(key).filter(source -> isKeptIn(source, table)).isEmpty()) throw new PrintRefusal(MAPPING_MISMATCH);
                readers.add(paper(reader.get(), key, revision));
            }
        }
        if (readers.size() > 1) throw new PrintRefusal(MAPPING_MISMATCH);
        if (readers.isEmpty()) {
            if (catalog.sourceProblem(table).isPresent() || catalog.installed().stream().anyMatch(entry -> entry.sources().contains(table)
                    || entry.sources().stream().anyMatch(sources::contains)
                    || entry.sources().isEmpty() && directory.savedReleases().entrySet().stream()
                            .filter(saved -> saved.getValue().formKey().equals(entry.formId()))
                            .flatMap(saved -> catalog.release(saved.getKey()).stream())
                            .anyMatch(plan -> sources.contains(plan.numbering()))))
                throw new PrintRefusal(RELEASE_UNAVAILABLE);
            throw new PrintRefusal(revision.digest() == null ? PACKAGE_NOT_INSTALLED : RELEASE_MISSING);
        }
        return readers.getFirst();
    }

    private static boolean isKeptIn(HistorySource source, String table) {
        HistorySource.Relation records = source.relations().get("record");
        // This identifies candidates. The captured reader checks physical table identity before decoding.
        return records != null && Ascii.equalsIgnoreCase(records.table(), table);
    }

    private static Presenter paper(FormPlan plan, String source, ReportRevision revision) throws PrintRefusal {
        FormPlan shown = plan.readerFor(source);
        if (!source.equals(shown.numbering()) || revision.edition() != null && !revision.edition().equals(shown.edition()))
            throw new PrintRefusal(MAPPING_MISMATCH);
        var pin = revision.rendering();
        String selection = pin == null || ReportRendering.DEFAULT.equals(pin.selection()) ? null : pin.selection();
        // Multiple reports without an explicit selection leave the paper ambiguous. The
        // approved reader is still unambiguous and can supply the version's FHIR response.
        var choice = shown.chartExport(selection).orElse(null);
        if (choice == null) return new Presenter(plan, new ReportRendering(plan.id(), shown.edition(),
                plan.manifest(), source, ReportRendering.DATA_ONLY, ReportRendering.DEFAULT, null));
        return new Presenter(plan, new ReportRendering(plan.id(), shown.edition(), plan.manifest(), source,
                Objects.requireNonNullElse(choice.report(), ReportRendering.ANSWERS),
                Objects.requireNonNullElse(choice.selection(), ReportRendering.DEFAULT), null));
    }
}
