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

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import org.springframework.ui.Model;

/**
 * The page that is shown when a form cannot be. It says what cannot be opened, that nothing was lost and what to do, in
 * words for a clinician, and leads back to the chart. The technical reason is in the audit entry and the administration
 * report.
 *
 * @param form name of the form as the clinic knows it, null when unknown
 * @param patient chart whose name may be shown, 0 when access to it was not checked
 * @param patientNameAge formatted patient name, sex and age banner text, empty when omitted or inaccessible
 */
public record FormExplanation(int status, String language, String title, String form, String text, int patient, String patientNameAge, List<Link> links) {
    private static final String PAGE = "form/engine/unavailable";
    /** Request attribute with this record. */
    static final String ATTRIBUTE = "page";

    /** @param url address from the application root */
    public record Link(String label, String url) { }

    /** What happened, with its status and the name of its texts. */
    enum Reason {
        UNAVAILABLE(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "unavailable"), NOT_FOUND(HttpServletResponse.SC_NOT_FOUND, "notFound"),
        INVALID(HttpServletResponse.SC_BAD_REQUEST, "invalid"), OUTDATED(HttpServletResponse.SC_CONFLICT, "outdated"),
        FAILED(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "failed");
        private final int status;
        private final String key;

        Reason(int status, String key) {
            this.status = status;
            this.key = key;
        }
    }

    public FormExplanation {
        patientNameAge = patientNameAge == null ? "" : patientNameAge;
        links = List.copyOf(links);
    }

    public FormExplanation(int status, String language, String title, String form, String text, int patient, List<Link> links) {
        this(status, language, title, form, text, patient, "", links);
    }

    FormExplanation withPatientNameAge(String nameAge) {
        return new FormExplanation(status, language, title, form, text, patient, nameAge, links);
    }

    /** Formats the patient banner matching DemographicNameAgeTag without static bean lookups. */
    static String patientNameAge(DemographicManager demographics, LoggedInInfo user, int patient) {
        if (demographics == null || user == null || patient <= 0) return "";
        Demographic demographic = demographics.getDemographic(user, patient);
        if (demographic == null) return "";
        Locale locale = user.getLocale() != null ? user.getLocale() : Locale.getDefault();
        String age = UtilDateUtilities.calcAge(
                UtilDateUtilities.calcDate(demographic.getYearOfBirth(), demographic.getMonthOfBirth(), demographic.getDateOfBirth()),
                locale);
        return demographic.getLastName() + ", " + demographic.getFirstName() + " " + demographic.getSex() + " " + (age == null ? "" : age);
    }

    /**
     * @param sentence why the form is unavailable, already in the reader's language; null for the usual text of the reason
     * @param formKey form or source whose saved records can be listed, null when unknown
     */
    static FormExplanation of(Reason reason, Locale locale, String form, String sentence, String formKey, int patient) {
        Locale chosen = known(locale);
        ResourceBundle texts = PageTexts.bundle(chosen);
        var links = new ArrayList<Link>();
        if (patient > 0) {
            if (formKey != null) links.add(new Link(texts.getString("form.engine.page.history"), FormUrls.address(FormUrls.HISTORY, formKey, null, patient, null)));
            links.add(new Link(texts.getString("form.engine.page.forms"), FormUrls.address(FormUrls.PATIENT_FORMS, null, null, patient, null)));
        }
        return new FormExplanation(reason.status, chosen.toLanguageTag(), texts.getString("form.engine.page." + reason.key + ".title"), form,
                sentence == null ? texts.getString("form.engine.page." + reason.key + ".text") : sentence, patient, "", links);
    }

    /** The old window of a form that the engine now shows. It leads to the same form in the current version. */
    static FormExplanation outdated(Locale locale, String form, String url) {
        FormExplanation page = of(Reason.OUTDATED, locale, form, null, null, 0);
        return new FormExplanation(page.status, page.language, page.title, form, page.text, 0, "",
                List.of(new Link(PageTexts.bundle(known(locale)).getString("form.engine.page.reopen"), url)));
    }

    /** The old window of a form whose package has a fault, so that neither the old writer nor the engine can save it. */
    static FormExplanation notSaved(Locale locale, HandlerProblem problem) {
        Locale chosen = known(locale);
        HandlerProblem translated = problem.in(chosen, null);
        return of(Reason.UNAVAILABLE, chosen, translated.label(), PageTexts.bundle(chosen).getString("form.engine.page.notSaved") + ' ' + translated.clinical(), null, 0);
    }

    /** A page that is shown before anybody is signed in can lack a language. It is in English then. */
    private static Locale known(Locale locale) {
        return Objects.requireNonNullElse(locale, Locale.ENGLISH);
    }

    /**
     * The answer of a handler. The status is set, not sent as an error, so that the container does not replace the page with
     * its own.
     */
    String show(Model model, HttpServletResponse response) {
        response.setStatus(status);
        JsonReply.noStore(response);
        model.addAttribute(ATTRIBUTE, this);
        return PAGE;
    }

    /** Sends the page from a filter, which has no handler to answer for it. The status is set for the same reason. */
    public void show(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        response.resetBuffer();
        response.setStatus(status);
        response.setContentType("text/html;charset=UTF-8");
        JsonReply.noStore(response);
        request.setAttribute(ATTRIBUTE, this);
        request.getRequestDispatcher("/WEB-INF/jsp/" + PAGE + ".jsp").forward(request, response);
    }
}
