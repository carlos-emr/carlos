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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.SavedRelease;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Builds the page that lists the saved records of one form of one patient. */
@Component
public class HistoryPageAssembler {
    static final int PAGE_SIZE = 50;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final FormHistory history;
    private final FormCatalog catalog;
    private final RecordDirectory directory;
    private final FormAccess access;
    private final ProviderDao providers;
    private final DemographicManager demographics;

    public HistoryPageAssembler(FormHistory history, FormCatalog catalog, RecordDirectory directory, FormAccess access, ProviderDao providers, DemographicManager demographics) {
        this.history = history;
        this.catalog = catalog;
        this.directory = directory;
        this.access = access;
        this.providers = providers;
        this.demographics = demographics;
    }

    /**
     * @param form form id or source key
     * @param wanted page number from 1; a number after the last page is the last page
     * @throws SecurityException when the user may not see forms of this patient
     */
    HistoryPage page(LoggedInInfo user, Locale locale, int patient, String form, int wanted) {
        ChartForms found = history.form(user, patient, form);
        List<HistoryEntry> records = found.records();
        int pages = Math.max(1, (records.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int page = Math.clamp(wanted, 1, pages);
        List<HistoryEntry> shown = records.subList((page - 1) * PAGE_SIZE, Math.min(records.size(), page * PAGE_SIZE));
        Map<String, String> releases = releases(shown);
        Map<String, String> authors = new HashMap<>();
        String url = FormUrls.address(FormUrls.HISTORY, form, null, patient, null);
        String patientNameAge = FormExplanation.patientNameAge(demographics, user, patient);
        return new HistoryPage(locale.toLanguageTag(), patient, patientNameAge, name(user, patient, form, records),
                shown.stream().map(entry -> row(entry, patient, releases, authors.computeIfAbsent(entry.author() == null ? "" : entry.author(), this::author))).toList(),
                found.problems().stream().map(problem -> new HistoryPage.Problem(problem.label(), problem.clinical())).toList(),
                records.size(), page, pages, page == 1 ? null : FormUrls.add(url, "page", Integer.toString(page - 1)),
                page == pages ? null : FormUrls.add(url, "page", Integer.toString(page + 1)),
                FormUrls.address(FormUrls.PATIENT_FORMS, null, null, patient, null), PageTexts.confidentiality());
    }

    private static HistoryPage.Row row(HistoryEntry entry, int patient, Map<String, String> releases, String author) {
        boolean readable = entry.problem() == null && entry.formId() != null;
        String id = Integer.toString(entry.ref().id());
        String source = entry.ref().source();
        return new HistoryPage.Row(entry.ref().id(), entry.label(), text(entry.created(), DAY), text(entry.edited(), MINUTE), author,
                entry.manifest() == null ? "" : releases.getOrDefault(entry.manifest(), ""), entry.complete(),
                // A merged chart has a latest record too. On this page it would look like a second answer.
                entry.latest() && entry.demographicNo() == patient,
                entry.problem() == null ? null : entry.problem().clinical(), entry.url(),
                readable ? FormUrls.add(entry.url(), "view", "print") : null,
                readable ? FormUrls.address("/form/nativeExport", entry.formId(), source, entry.demographicNo(), id) : null);
    }

    private static String text(LocalDateTime moment, DateTimeFormatter format) {
        return moment == null ? "" : format.format(moment);
    }

    /** Release numbers of the shown records, also of releases that are no longer installed. */
    private Map<String, String> releases(List<HistoryEntry> shown) {
        Map<String, String> releases = new HashMap<>();
        Map<String, SavedRelease> saved = null;
        for (String manifest : shown.stream().map(HistoryEntry::manifest).filter(Objects::nonNull).distinct().toList()) {
            String release = catalog.release(manifest).map(FormPlan::release).orElse(null);
            if (release == null) {
                if (saved == null) saved = savedReleases();
                release = saved.containsKey(manifest) ? saved.get(manifest).release() : "";
            }
            releases.put(manifest, release);
        }
        return releases;
    }

    /** The list is worth more than the release numbers in it. */
    private Map<String, SavedRelease> savedReleases() {
        try {
            return directory.savedReleases();
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("The releases of saved forms could not be read: {}", LogSafe.exceptionTrace(failure));
            return Map.of();
        }
    }

    /** A provider who is not registered any more is shown with the number in the record. */
    private String author(String number) {
        if (number.isBlank()) return "";
        String name = providers.getProviderName(number);
        return name == null || name.isBlank() ? number : name.trim();
    }

    /** Right that opens the form of this address. */
    String right(FormAddress address) {
        return address.right(catalog);
    }

    /** A form that the user may not see is not named, not even when somebody guesses its id. */
    private String name(LoggedInInfo user, int patient, String form, List<HistoryEntry> records) {
        if (!records.isEmpty()) return records.getFirst().label();
        return catalog.current(form).filter(plan -> access.chart(user, patient).mayList(plan))
                .map(plan -> FormPageAssembler.title(plan, user.getLocale() == null ? "en" : user.getLocale().getLanguage())).orElse(null);
    }
}
