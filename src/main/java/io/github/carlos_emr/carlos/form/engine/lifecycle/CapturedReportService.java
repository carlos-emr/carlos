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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.report.ReportRefused;
import io.github.carlos_emr.carlos.form.engine.report.ReportRenderer;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecord;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecordReader;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Prints an authenticated capture under the current permissions. An export has no editor and never opens the
 * chart for data: no operations, default answers, demographic refresh, corrections or changes to the ledger.
 */
@Service
public class CapturedReportService {
    private final FormAccess access;
    private final FormCatalog catalog;
    private final RecordDirectory directory;
    private final ReportRenderer renderer;
    private final MessageComposer messages;
    private final CapturedRecordReader records;
    private final ProviderDao providers;

    /**
     * Create a reader for authenticated mapped rows and engine snapshots.
     *
     * @param access FormAccess checking current chart and form permissions
     * @param catalog FormCatalog supplying approved releases and source grants
     * @param directory RecordDirectory for storage metadata and saved access rules
     * @param renderer ReportRenderer for the requested paper or ordered answers
     * @param messages MessageComposer resolving localized wording
     * @param records CapturedRecordReader validating captured rows
     * @param providers ProviderDao verifying a delegated operator
     */
    public CapturedReportService(FormAccess access, FormCatalog catalog, RecordDirectory directory, ReportRenderer renderer,
                                 MessageComposer messages, CapturedRecordReader records, ProviderDao providers) {
        this.access = access;
        this.catalog = catalog;
        this.directory = directory;
        this.renderer = renderer;
        this.messages = messages;
        this.records = records;
        this.providers = providers;
    }

    /**
     * Authorize and print an authenticated capture. The caller resolves the presentation and
     * selection against the rendering pin. Interactive edits and refreshes are refused.
     *
     * @param user LoggedInInfo chart operator or delegation
     * @param plan FormPlan approved for the writing release
     * @param command ReportCommand identifying the patient, record, source and selected paper
     * @param capture CapturedRecord holding complete mapped rows or an engine snapshot
     * @return byte[] containing a PDF of the authorized record
     * @throws FormRefusal for denied access, changed approval, invalid input or refused rendering
     */
    public byte[] render(LoggedInInfo user, FormPlan plan, ReportCommand command, CapturedRecord capture) throws FormRefusal {
        String generation = catalog.generation();
        var record = read(user, plan, command, capture, generation, true);
        var shown = plan.readerFor(command.source());
        byte[] pdf = paper(user, new ExportedForm(shown, record, ZoneId.systemDefault()),
                new Registration.ChartExport(command.report(), command.selection()));
        requireInstalled(plan, command.source(), generation);
        return pdf;
    }

    /**
     * Render the package default for a standalone record already authorized by FormLifecycle.export.
     * This method performs no additional authorization.
     *
     * @param user LoggedInInfo supplying the reader's locale
     * @param exported ExportedForm previously read and authorized by the lifecycle
     * @return byte[] containing the selected PDF
     * @throws FormRefusal when the presentation is ambiguous or rendering is refused
     */
    public byte[] paper(LoggedInInfo user, ExportedForm exported) throws FormRefusal {
        return paper(user, exported, exported.plan().chartExport().orElseThrow(CapturedReportService::invalid));
    }

    private byte[] paper(LoggedInInfo user, ExportedForm exported, Registration.ChartExport print) throws FormRefusal {
        var shown = exported.plan();
        var record = exported.record();
        String language = messages.language(shown, user.getLocale());
        var known = new FormContext.Known(shown, record.answers(), Map.of(), Map.of(), Map.of(),
                FormContext.fields(record, true, record.page()), null, exported.zone(), language, Set.of(), new WorkLimit());
        var context = new FormContext(known, new AnswerState(record.answers()));
        var kept = record.undisplayed().stream().map(value -> ReportService.kept(value, language, messages)).toList();
        var unavailable = new HashMap<String, String>();
        shown.behaviour().operations().keySet().forEach(name -> unavailable.put(name, messages.engine(language, "operation.failed")));
        try {
            return renderer.render(new ReportRequest(shown, print.report(), print.selection(), record.answers(), context,
                    kept, unavailable, Map.of(), Set.of(), Set.of(), language, null, true));
        } catch (ReportRefused refused) {
            throw new FormRefusal(Code.REPORT, refused.getMessage());
        }
    }

    /**
     * Authorize and convert a captured revision even if its paper cannot be drawn.
     *
     * @param user LoggedInInfo chart operator or delegation
     * @param plan FormPlan approved for the writing release
     * @param command ReportCommand identifying the patient, record and source without edits
     * @param capture CapturedRecord holding mapped rows or an engine snapshot and its preceding completion
     * @param zone ZoneId of the clinical timestamps
     * @return byte[] containing UTF-8 R4 QuestionnaireResponse JSON with release provenance
     * @throws FormRefusal for denied access, changed approval or invalid captured input
     */
    public byte[] answers(LoggedInInfo user, FormPlan plan, ReportCommand command, CapturedRecord capture, ZoneId zone) throws FormRefusal {
        String generation = catalog.generation();
        var record = read(user, plan, command, capture, generation, false);
        ExportedForm exported;
        try {
            exported = new ExportedForm(plan.readerFor(command.source()), record, zone, CapturedRecordReader.amended(capture));
        } catch (StorageMismatch mismatch) {
            throw new FormRefusal(Code.INVALID, mismatch.getMessage());
        }
        byte[] answer = QuestionnaireResponseComposer.captured(exported);
        requireInstalled(plan, command.source(), generation);
        return answer;
    }

    /**
     * Check a historical record without an installed reader. The caller authenticates
     * the capture, checks its patient and confirms the table is still unclaimed.
     * Every site policy for the table applies, including restrictions on authorship.
     *
     * @param user LoggedInInfo for the job, including any delegating web account
     * @param patient int patient number from the captured record
     * @param capture CapturedRecord containing the original author columns
     * @throws FormRefusal if either identity lacks access
     */
    public void requireSourceAccess(LoggedInInfo user, int patient, CapturedRecord capture) throws FormRefusal {
        var readers = readers(user, patient);
        for (var reader : readers) {
            if (!reader.readable(Registration.FORM)) throw denied();
        }
        for (var source : directory.sources()) {
            var root = source.relations().get("record");
            if (!root.table().equalsIgnoreCase(capture.table())) continue;
            var site = source.access();
            var right = Objects.requireNonNullElse(site.right(), Registration.FORM);
            String author = root.author() == null ? null : capture.record().get(root.author());
            for (var reader : readers) {
                if (!reader.mayRead(site, right, author)) throw denied();
            }
        }
    }

    private StoredRecord read(LoggedInInfo user, FormPlan plan, ReportCommand command, CapturedRecord capture,
                              String generation, boolean printing) throws FormRefusal {
        int patient = command.demographicNo();
        if (patient <= 0 || user == null || user.getLoggedInProviderNo() == null || user.getLoggedInProviderNo().isBlank()) throw denied();
        if (command.token() != null || command.patch() != null || !command.refresh().isEmpty() || command.printCorrection() != null
                || !plan.id().equals(command.formId()) || command.source() == null || command.record() == null
                || !command.record().matches("[1-9][0-9]{0,9}") || Long.parseLong(command.record()) > Integer.MAX_VALUE) throw invalid();
        requireInstalled(plan, command.source(), generation);
        FormPlan shown = plan.readerFor(command.source());
        if (printing) {
            var paper = shown.chartExport(command.selection()).orElseThrow(CapturedReportService::invalid);
            if (!Objects.equals(command.report(), paper.report()) || !Objects.equals(command.selection(), paper.selection())) throw invalid();
        }
        boolean generic = shown.storage().backend() == Storage.Backend.GENERIC;
        if (generic && (!capture.engineSnapshot() || !shown.numbering().equals(command.source()))) throw invalid();
        HistorySource source = generic ? null : directory.source(command.source()).orElseThrow(CapturedReportService::invalid);
        var readers = readers(user, patient);
        String authorColumn = capture.engineSnapshot() ? "provider_no" : source.relations().get("record").author();
        String author = authorColumn == null ? null : capture.record().get(authorColumn);
        // A site-approved replacement cannot relax the original release's stored restrictions.
        var savedAccess = capture.manifest() == null || capture.manifest().equals(plan.manifest()) ? null
                : directory.releaseAccess(plan.id(), capture.manifest()).orElse(null);
        requireAccess(readers, plan, source, savedAccess, author);
        StoredRecord record;
        try {
            record = records.read(shown, source, patient, Integer.parseInt(command.record()), mappedRows(source, capture));
        } catch (StorageMismatch mismatch) {
            throw new FormRefusal(mismatch.reason() == StorageMismatch.Reason.UNAVAILABLE ? Code.UNAVAILABLE : Code.INVALID, mismatch.getMessage());
        }
        // The package can name an author column different from the site's history index.
        requireAccess(readers, plan, source, savedAccess, record.author());
        if (shown != plan) requireAccess(readers, shown, source, savedAccess, record.author());
        return record;
    }

    /** The summary can also own related planner records outside the form inventory.
     * Never pass them to a package. A missing mapped relation must still fail the reader. */
    private static CapturedRecord mappedRows(HistorySource source, CapturedRecord capture) {
        if (capture.engineSnapshot() || capture.children().isEmpty()) return capture;
        var children = new HashMap<>(capture.children());
        children.keySet().removeIf(table -> source.relations().values().stream().noneMatch(relation -> table.equals(relation.table())));
        return new CapturedRecord(capture.table(), capture.manifest(), capture.record(), children);
    }

    /** The plan itself owns the verified artwork. A reload must not replace either it or the source grant during the print. */
    private void requireInstalled(FormPlan plan, String source, String generation) throws FormRefusal {
        // A failed reload retains the previous generation and the same plan objects.
        boolean mapped = plan.readerFor(source).storage().backend() != Storage.Backend.GENERIC;
        if (catalog.release(plan.manifest()).orElse(null) != plan
                || mapped && !catalog.grantedSources(plan.manifest()).contains(source)
                || catalog.problems().stream().anyMatch(problem -> problem.formId() == null
                        && (problem.label() == null || source.equals(problem.label())))
                || !Objects.equals(generation, catalog.generation())) {
            throw new FormRefusal(Code.UNAVAILABLE, "The selected form package is no longer available");
        }
    }

    /** A CLI delegation has a provider and no web account. A delegated web export must satisfy both providers' rules. */
    private List<FormAccess.Chart> readers(LoggedInInfo user, int patient) throws FormRefusal {
        var effective = access.chart(user, patient);
        var account = user.getLoggedInSecurity();
        if (account == null) return List.of(effective);
        Editors.account(user);
        if (account.getProviderNo() == null || account.getProviderNo().isBlank()) throw denied();
        if (user.getLoggedInProviderNo().equals(account.getProviderNo())) return List.of(effective);
        var provider = providers.getProvider(account.getProviderNo());
        if (provider == null || !Objects.equals(provider.getProviderNo(), account.getProviderNo()) || !"1".equals(provider.getStatus())) throw denied();
        var operator = new LoggedInInfo();
        operator.setLoggedInProvider(provider);
        operator.setLoggedInSecurity(account);
        return List.of(effective, access.chart(operator, patient));
    }

    private void requireAccess(List<FormAccess.Chart> readers, FormPlan plan, HistorySource source,
                               HistorySource.Access saved, String author) throws FormRefusal {
        var current = catalog.current(plan.id());
        String right = current.map(FormPlan::right).orElse(Registration.FORM);
        var site = source == null ? null : source.access();
        for (var reader : readers) {
            if (!reader.readable(Registration.FORM) || !reader.readable(right) || !reader.mayRead(plan, author)
                    || current.isPresent() && !reader.mayRead(current.get(), author)
                    || saved != null && !reader.mayRead(saved, Objects.requireNonNullElse(saved.right(), Registration.FORM), author)
                    || site != null && !reader.mayRead(site, Objects.requireNonNullElse(site.right(), plan.right()), author))
                throw denied();
        }
    }

    private static FormRefusal denied() {
        return new FormRefusal(Code.DENIED, "Access to the form was denied");
    }

    private static FormRefusal invalid() {
        return new FormRefusal(Code.INVALID, "The captured record and report do not match");
    }
}
