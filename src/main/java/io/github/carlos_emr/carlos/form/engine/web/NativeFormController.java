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

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenRequest;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * {@code form/native}: the page of one form of one patient. When the form or record cannot be opened, the answer is a
 * page that explains it, with the matching HTTP status. An address that names only the source of a record opens it with
 * whatever is installed for that source, or explains why nothing is.
 */
@Controller
public class NativeFormController {
    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String EDIT = "edit";
    private static final String HISTORY = "history";
    private static final Set<String> VIEWS = Set.of(EDIT, "print", HISTORY);

    private final FormLifecycle forms;
    private final FormPageAssembler pages;
    private final FormHistory history;
    private final FormCatalog catalog;
    private final FormAccess access;
    private final SecurityInfoManager security;
    private final DemographicManager demographics;
    private final FormAudit audit;

    public NativeFormController(FormLifecycle forms, FormPageAssembler pages, FormHistory history, FormCatalog catalog, FormAccess access,
                             SecurityInfoManager security, DemographicManager demographics, FormAudit audit) {
        this.forms = forms;
        this.pages = pages;
        this.history = history;
        this.catalog = catalog;
        this.access = access;
        this.security = security;
        this.demographics = demographics;
        this.audit = audit;
    }

    @GetMapping("/form/native")
    @RequiresSignIn("checks _demographic and the right of the form for the patient")
    public String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        PageHeaders.send(response);
        FormAddress address = FormAddress.NONE;
        FormExplanation explanation;
        try {
            address = FormAddress.of(request);
            if (address.patient() == 0) throw new RequestRefused("The address does not name a patient.");
            // Enforces host chart privileges and locks the session on blocked patients before source lookup or explanations.
            requireAccess(user, address);
            if (address.form() == null) return openBySource(address, user, request, response, model);
            model.addAttribute("page", open(address, user, request));
            return "form/engine/form";
        } catch (RequestRefused _) {
            audit.write(user, FormAudit.Event.REFUSED, address, "invalid");
            explanation = explain(FormExplanation.Reason.INVALID, null, null, address, user, request);
        } catch (FormRefusal refusal) {
            audit.write(user, FormAudit.Event.of(refusal), address, FormAudit.detail(refusal));
            explanation = explain(refusal, address, user, request);
        } catch (HistoryUnavailable failure) {
            audit.write(user, FormAudit.Event.UNAVAILABLE, address, HISTORY);
            explanation = explain(FormExplanation.Reason.UNAVAILABLE, failure.problem().label(), failure.problem().clinical(), address, user, request);
        } catch (SecurityException denied) {
            audit.write(user, FormAudit.Event.REFUSED, address, "denied");
            throw denied;
        } catch (RuntimeException failure) {
            LOGGER.error("A form could not be opened ({})", LogSafe.exceptionTrace(failure));
            audit.write(user, FormAudit.Event.REFUSED, address, "failed");
            explanation = explain(FormExplanation.Reason.FAILED, null, null, address, user, request);
        }
        return explanation.show(model, response);
    }

    private FormPage open(FormAddress address, LoggedInInfo user, HttpServletRequest request) throws RequestRefused, FormRefusal {
        String view = view(request);
        // Without a number this would be a new form or another record than the one that was meant.
        if (view.equals(HISTORY) && address.record() == null) throw new RequestRefused("The address does not name a saved record.");
        OpenedForm opened = forms.open(user, request.getSession(false), new OpenRequest(address.form(), address.patient(), address.record(),
                address.source(), text(request, "entry"), text(request, "page"), FormAddress.positive(request, "appointmentNo"),
                parameters(request), !view.equals(EDIT)));
        FormPage page = pages.page(opened, ContainerRequestPath.contextPath(request), view)
                .withPatientNameAge(FormExplanation.patientNameAge(demographics, user, opened.demographicNo()));
        StoredRecord record = opened.record();
        audit.write(user, FormAudit.Event.OPENED, address.form(), record == null ? null : record.ref().source(),
                record == null ? null : Integer.toString(record.ref().id()), opened.demographicNo(), view);
        return page;
    }

    /** An address of a list for a record whose handler was missing when the list was made. It may be installed by now. */
    private String openBySource(FormAddress address, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model)
            throws RequestRefused, FormRefusal {
        if (address.source() == null || !address.namesRecord()) throw new RequestRefused("The address does not name a form.");
        HistoryEntry entry = entry(address, address.source(), user)
                .orElseThrow(() -> new FormRefusal(FormRefusal.Code.NOT_FOUND, "There is no such saved form for this patient."));
        HandlerProblem problem = entry.problem();
        if (problem == null) return "redirect:" + entry.url();
        audit.write(user, FormAudit.Event.UNAVAILABLE, address, problem.state().name().toLowerCase(Locale.ROOT));
        return explain(FormExplanation.Reason.UNAVAILABLE, entry.label(), problem.clinical(), address, user, request).show(model, response);
    }

    private Optional<HistoryEntry> entry(FormAddress address, String formOrSource, LoggedInInfo user) {
        int id = Integer.parseInt(address.record());
        List<HistoryEntry> records = history.form(user, address.patient(), formOrSource).records();
        return records.stream().filter(entry -> entry.ref().id() == id && entry.ref().source().equals(formOrSource)).findFirst();
    }

    /** Name under which the clinic knows a form that cannot be opened, null when this user is not meant to know the form or the record. */
    private String name(FormAddress address, LoggedInInfo user) {
        try {
            // The list has only what this user may see. What is not in it is not named either.
            if (address.namesRecord()) return entry(address, address.source() == null ? address.form() : address.source(), user).map(HistoryEntry::label).orElse(null);
            FormPlan plan = catalog.active(address.form()).orElse(null);
            if (plan == null) return catalog.problem(address.form()).map(HandlerProblem::label).orElse(null);
            if (!access.chart(user, address.patient()).mayList(plan)) return null;
            return FormPageAssembler.title(plan, user.getLocale() == null ? "" : user.getLocale().getLanguage());
        } catch (RuntimeException unknown) {
            LOGGER.warn("The name of a form could not be found ({})", LogSafe.exceptionTrace(unknown));
            return null;
        }
    }

    private void requireAccess(LoggedInInfo user, FormAddress address) {
        String patient = Integer.toString(address.patient());
        PatientRecordAccess.require(security, user, patient, "_demographic", SecurityInfoManager.READ);
        PatientRecordAccess.require(security, user, patient, address.right(catalog), SecurityInfoManager.READ);
    }

    private FormExplanation explain(FormRefusal refusal, FormAddress address, LoggedInInfo user, HttpServletRequest request) {
        return switch (refusal.code()) {
            case DENIED -> throw new SecurityException("missing required sec object (" + address.right(catalog) + ")");
            case UNAVAILABLE -> explain(FormExplanation.Reason.UNAVAILABLE, name(address, user), refusal.getMessage(), address, user, request);
            // Who asked for the newest record is told where it is. About a number the answer is always the same.
            case NOT_FOUND -> explain(FormExplanation.Reason.NOT_FOUND, null, address.namesRecord() ? null : refusal.getMessage(), address, user, request);
            default -> explain(FormExplanation.Reason.INVALID, null, null, address, user, request);
        };
    }

    private FormExplanation explain(FormExplanation.Reason reason, String form, String sentence, FormAddress address, LoggedInInfo user, HttpServletRequest request) {
        // Only somebody who may see this form of this patient gets the name of the patient and the way to the chart.
        boolean visible = address.patient() > 0 && access.chart(user, address.patient()).readable(address.right(catalog));
        int visiblePatient = visible ? address.patient() : 0;
        String nameAge = visiblePatient > 0 ? FormExplanation.patientNameAge(demographics, user, visiblePatient) : "";
        return FormExplanation.of(reason, PageTexts.locale(user, request), form, sentence, address.source() == null ? address.form() : address.source(),
                visiblePatient).withPatientNameAge(nameAge);
    }

    private static String view(HttpServletRequest request) throws RequestRefused {
        String view = text(request, "view");
        if (view == null) return EDIT;
        if (!VIEWS.contains(view)) throw new RequestRefused("The view is not valid.");
        return view;
    }

    private static String text(HttpServletRequest request, String name) {
        String value = request.getParameter(name);
        return value == null || value.isEmpty() ? null : value;
    }

    /** Everything that is not part of the address itself. The lifecycle takes only what the form declares and checks it. */
    private static Map<String, String> parameters(HttpServletRequest request) {
        var parameters = new LinkedHashMap<String, String>();
        request.getParameterMap().forEach((name, values) -> {
            if (!NativeFormRouter.RESERVED.contains(name)) parameters.put(name, values[0]);
        });
        return parameters;
    }
}
