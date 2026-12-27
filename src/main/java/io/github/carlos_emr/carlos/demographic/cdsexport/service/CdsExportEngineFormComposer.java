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

import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryOccurrenceService.PrintRefusal;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * The printed form of a revision that an installed form package saved. The form engine prints it, with the release that the
 * ledger names for the revision, and checks the rights of the reader itself. Nothing here knows a form.
 *
 * <p>A revision of a release that is no longer installed is refused by name. Another edition has other questions, so its
 * paper would show the answers beside the wrong words. A revision that an earlier CARLOS saved names a package that was never
 * installed here. As in the chart, the package that reads its table prints it, with the words for a record of unknown origin.
 */
@Service
public class CdsExportEngineFormComposer {
    static final String ENGINE_NOT_RUNNING = "FORM_ENGINE_NOT_RUNNING";
    static final String RELEASE_MISSING = "FORM_RELEASE_MISSING";
    static final String RELEASE_UNAVAILABLE = "FORM_RELEASE_UNAVAILABLE";
    static final String REPORT_REFUSED = "FORM_REPORT_REFUSED";

    private final ObjectProvider<FormLifecycle> forms;
    private final ObjectProvider<FormCatalog> catalogs;
    private final ObjectProvider<RecordDirectory> directories;

    /** A command-line process has no form engine. */
    public CdsExportEngineFormComposer(ObjectProvider<FormLifecycle> forms, ObjectProvider<FormCatalog> catalogs, ObjectProvider<RecordDirectory> directories) {
        this.forms = forms;
        this.catalogs = catalogs;
        this.directories = directories;
    }

    boolean isRunning() {
        return directories.getIfAvailable() != null;
    }

    /** Whether a release of this engine saved the revision, also when that release is no longer installed. */
    boolean saved(ReportRevision revision) {
        RecordDirectory directory = directories.getIfAvailable();
        return directory != null && revision.digest() != null && directory.savedReleases().containsKey(revision.digest());
    }

    /** The package that prints a revision, and its name for the table of the revision. */
    private record Presenter(FormPlan plan, String source) { }

    /**
     * @param reader the effective provider of the export
     * @param revision one whose release the ledger names
     */
    byte[] print(LoggedInInfo reader, ReportRevision revision) throws PrintRefusal {
        if (!isRunning()) throw new PrintRefusal(ENGINE_NOT_RUNNING);
        Presenter presenter = presenter(revision);
        FormPlan plan = presenter.plan();
        try {
            return forms.getObject().report(reader, null, new ReportCommand(plan.id(), revision.patient(), Integer.toString(revision.record()), presenter.source(),
                    null, null, report(plan), null));
        } catch (FormRefusal refused) {
            throw new PrintRefusal(switch (refused.code()) {
                case UNAVAILABLE -> RELEASE_UNAVAILABLE;
                case REPORT, CHECK -> REPORT_REFUSED;
                case DENIED -> CdsExportDataSummaryOccurrenceService.NOT_AUTHORIZED;
                default -> CdsExportRourkeChartComposer.MAPPING_MISMATCH;
            });
        }
    }

    /** As in the chart: the release itself, the one with which the site opens its records, or for an earlier CARLOS the one that reads the table. */
    private Presenter presenter(ReportRevision revision) throws PrintRefusal {
        FormCatalog catalog = catalogs.getObject();
        Optional<FormPlan> release = catalog.presenter(revision.digest()).or(() -> catalog.release(revision.digest()));
        if (release.isPresent() || saved(revision)) {
            FormPlan plan = release.filter(found -> found.id().equals(revision.form())).orElseThrow(() -> new PrintRefusal(RELEASE_MISSING));
            RecordDirectory directory = directories.getObject();
            return only(Stream.concat(Stream.of(plan), plan.alternates().values().stream()).map(FormPlan::numbering).distinct()
                    .filter(key -> directory.source(key).filter(source -> isKeptIn(source, revision.table())).isPresent())
                    .map(key -> new Presenter(plan, key)).toList());
        }
        List<String> sources = directories.getObject().sources().stream().filter(source -> isKeptIn(source, revision.table())).map(HistorySource::key).toList();
        List<Presenter> readers = sources.stream().flatMap(key -> catalog.reader(key).map(plan -> new Presenter(plan, key)).stream()).toList();
        if (readers.isEmpty()) {
            throw new PrintRefusal(sources.stream().anyMatch(key -> catalog.sourceProblem(key).isPresent()) ? RELEASE_UNAVAILABLE : RELEASE_MISSING);
        }
        return only(readers);
    }

    private static boolean isKeptIn(HistorySource source, String table) {
        HistorySource.Relation records = source.relations().get("record");
        return records != null && records.table().equalsIgnoreCase(table);
    }

    private static Presenter only(List<Presenter> found) throws PrintRefusal {
        if (found.size() != 1) throw new PrintRefusal(CdsExportRourkeChartComposer.MAPPING_MISMATCH);
        return found.getFirst();
    }

    /** The report that the package names for a record that leaves the chart, or the only one. */
    private static String report(FormPlan plan) throws PrintRefusal {
        Set<String> reports = plan.reports() == null ? Set.of() : plan.reports().reports().keySet();
        String named = plan.registration().attachableReport();
        if (named != null && reports.contains(named)) return named;
        if (reports.size() != 1) throw new PrintRefusal(REPORT_REFUSED);
        return reports.iterator().next();
    }
}
