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

    /** The caller resolves the approved presentation and explicit selection against the export's rendering pin. */
    public byte[] render(LoggedInInfo user, FormPlan plan, ReportCommand command, CapturedRecord capture) throws FormRefusal {
        int patient = command.demographicNo();
        if (patient <= 0 || user == null || user.getLoggedInProviderNo() == null || user.getLoggedInProviderNo().isBlank()) throw denied();
        String generation = catalog.generation();
        if (command.token() != null || command.patch() != null || !command.refresh().isEmpty() || command.printCorrection() != null
                || !plan.id().equals(command.formId()) || command.source() == null || command.record() == null
                || !command.record().matches("[1-9][0-9]{0,9}") || Long.parseLong(command.record()) > Integer.MAX_VALUE) throw invalid();
        requireInstalled(plan, command.source(), generation);
        FormPlan shown = plan.readerFor(command.source());
        var report = shown.reports() == null || command.report() == null ? null : shown.reports().reports().get(command.report());
        if (report == null || command.selection() == null || report.chosen(command.selection()).isEmpty()) throw invalid();
        HistorySource source = directory.source(command.source()).orElseThrow(CapturedReportService::invalid);
        var readers = readers(user, patient);
        String author = capture.record().get(source.relations().get("record").author());
        requireAccess(readers, plan, source, author);
        StoredRecord record;
        try {
            record = records.read(shown, source, patient, Integer.parseInt(command.record()), capture);
        } catch (StorageMismatch mismatch) {
            throw new FormRefusal(mismatch.reason() == StorageMismatch.Reason.UNAVAILABLE ? Code.UNAVAILABLE : Code.INVALID, mismatch.getMessage());
        }
        // The package can name an author column different from the site's history index.
        requireAccess(readers, plan, source, record.author());
        if (shown != plan) requireAccess(readers, shown, source, record.author());
        String language = messages.language(shown, user.getLocale());
        var known = new FormContext.Known(shown, record.answers(), Map.of(), Map.of(), Map.of(),
                FormContext.fields(record, true, record.page()), null, ZoneId.systemDefault(), language, Set.of(), new WorkLimit());
        var context = new FormContext(known, new AnswerState(record.answers()));
        var kept = record.undisplayed().stream().map(value -> ReportService.kept(value, language, messages)).toList();
        var unavailable = new HashMap<String, String>();
        shown.behaviour().operations().keySet().forEach(name -> unavailable.put(name, messages.engine(language, "operation.failed")));
        try {
            byte[] pdf = renderer.render(new ReportRequest(shown, command.report(), command.selection(), record.answers(), context,
                    kept, unavailable, Map.of(), Set.of(), Set.of(), language, null, true));
            requireInstalled(plan, command.source(), generation);
            return pdf;
        } catch (ReportRefused refused) {
            throw new FormRefusal(Code.REPORT, refused.getMessage());
        }
    }

    /** The plan itself owns the verified artwork. A reload must not replace either it or the source grant during the print. */
    private void requireInstalled(FormPlan plan, String source, String generation) throws FormRefusal {
        // A failed reload retains the previous generation and the same plan objects.
        if (catalog.release(plan.manifest()).orElse(null) != plan || !catalog.grantedSources(plan.manifest()).contains(source)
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

    private void requireAccess(List<FormAccess.Chart> readers, FormPlan plan, HistorySource source, String author) throws FormRefusal {
        String right = catalog.current(plan.id()).map(FormPlan::right).orElse(Registration.FORM);
        for (var reader : readers) {
            if (!reader.readable(right) || !reader.mayRead(plan, author) || !reader.mayRead(source.access(), plan.right(), author)) throw denied();
        }
    }

    private static FormRefusal denied() {
        return new FormRefusal(Code.DENIED, "Access to the form was denied");
    }

    private static FormRefusal invalid() {
        return new FormRefusal(Code.INVALID, "The captured record and report do not match");
    }
}
