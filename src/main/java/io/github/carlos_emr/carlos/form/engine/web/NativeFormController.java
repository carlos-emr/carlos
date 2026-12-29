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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code form/native}: the page of one form of one patient. When the form or record cannot be opened, the answer is a
 * page that explains it, with the matching HTTP status. An address that names only the source of a record opens it with
 * whatever is installed for that source, or explains why nothing is.
 */
@PageController
public class NativeFormController extends PageSupport {
    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final Set<String> VIEWS = Set.of("edit", "print", "history");
    /**
     * The page has no inline script, handler or style of its own, so an answer that became markup could still do nothing.
     * The one inline style that is allowed, by its hash, belongs to PrivacyStatementAppendingFilter, for a page that does not
     * print the statement itself. Without it the statement would stand on the screen as well. A test compares the hash.
     */
    static final String POLICY = "default-src 'self'; script-src 'self'; script-src-attr 'none'; style-src 'self' "
            + "'sha256-66gyIALw/qAv+0lCS4d9NejhO225bwd8BPdyCXK7svA='; img-src 'self' blob: data:; "
            + "font-src 'self' data:; connect-src 'self'; frame-src 'self' blob:; object-src 'none'; base-uri 'self'; form-action 'self'; "
            + "frame-ancestors 'self'";

    private final transient FormLifecycle forms;
    private final transient FormPageAssembler pages;
    private final transient FormHistory history;
    private final transient FormCatalog catalog;
    private final transient FormAccess access;
    private final transient SecurityInfoManager security;
    private final transient FormAudit audit;

    public NativeFormController(FormLifecycle forms, FormPageAssembler pages, FormHistory history, FormCatalog catalog, FormAccess access,
                             SecurityInfoManager security, FormAudit audit) {
        this.forms = forms;
        this.pages = pages;
        this.history = history;
        this.catalog = catalog;
        this.access = access;
        this.security = security;
        this.audit = audit;
    }

    @RequestMapping(path = "/form/native", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/form/engine/form.jsp")
    public String execute() throws IOException, ServletException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!FormRouteController.reads(request)) {
            JsonReply.allowOnly(response, "GET, HEAD");
            return NONE;
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (user == null) throw new SecurityException("missing required sec object (_form)");
        response.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, POLICY);
        JsonReply.noStore(response);

        FormAddress address = FormAddress.NONE;
        try {
            address = FormAddress.of(request);
            if (address.patient() == 0) throw new RequestRefused("The address does not name a patient.");
            // Enforces host chart privileges and locks the session on blocked patients before source lookup or explanations.
            requireAccess(user, address);
            if (address.form() == null) return openBySource(address, user, request, response);
            String view = view(request);
            // Without a number this would be a new form or another record than the one that was meant.
            if (view.equals("history") && address.record() == null) throw new RequestRefused("The address does not name a saved record.");
            OpenedForm opened = forms.open(user, request.getSession(false), new OpenRequest(address.form(), address.patient(), address.record(),
                    address.source(), text(request, "entry"), text(request, "page"), FormAddress.positive(request, "appointmentNo"),
                    parameters(request), !view.equals("edit")));
            request.setAttribute("nativeForm", pages.page(opened, ContainerRequestPath.contextPath(request), view));
            request.setAttribute(PageTexts.CONFIDENTIALITY, PageTexts.confidentiality());
            StoredRecord record = opened.record();
            audit.write(user, FormAudit.Event.OPENED, address.form(), record == null ? null : record.ref().source(),
                    record == null ? null : Integer.toString(record.ref().id()), opened.demographicNo(), view);
            return SUCCESS;
        } catch (RequestRefused refusal) {
            audit.write(user, FormAudit.Event.REFUSED, address, "invalid");
            explain(FormExplanation.Reason.INVALID, null, null, address, user, request, response);
        } catch (FormRefusal refusal) {
            audit.write(user, FormAudit.Event.of(refusal), address, FormAudit.detail(refusal));
            switch (refusal.code()) {
                case DENIED -> throw new SecurityException("missing required sec object (" + address.right(catalog) + ")");
                case UNAVAILABLE -> explain(FormExplanation.Reason.UNAVAILABLE, name(address, user), refusal.getMessage(), address, user, request, response);
                // Who asked for the newest record is told where it is. About a number the answer is always the same.
                case NOT_FOUND -> explain(FormExplanation.Reason.NOT_FOUND, null, address.namesRecord() ? null : refusal.getMessage(), address, user, request, response);
                default -> explain(FormExplanation.Reason.INVALID, null, null, address, user, request, response);
            }
        } catch (HistoryUnavailable failure) {
            audit.write(user, FormAudit.Event.UNAVAILABLE, address, "history");
            explain(FormExplanation.Reason.UNAVAILABLE, failure.problem().label(), failure.problem().clinical(), address, user, request, response);
        } catch (SecurityException denied) {
            audit.write(user, FormAudit.Event.REFUSED, address, "denied");
            throw denied;
        } catch (RuntimeException failure) {
            LOGGER.error("A form could not be opened ({})", LogSafe.exceptionTrace(failure));
            if (response.isCommitted()) throw failure;
            audit.write(user, FormAudit.Event.REFUSED, address, "failed");
            explain(FormExplanation.Reason.FAILED, null, null, address, user, request, response);
        }
        return NONE;
    }

    // FindSecBugs UNVALIDATED_REDIRECT: the target is a route of CARLOS that the history composed with URI-encoded parameters. See docs/static-analysis-workflows.md
    /** An address of a list for a record whose handler was missing when the list was made. It may be installed by now. */
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "the target is a route of CARLOS that the history composed with URI-encoded parameters")
    private String openBySource(FormAddress address, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws RequestRefused, FormRefusal, IOException, ServletException {
        if (address.source() == null || !address.namesRecord()) throw new RequestRefused("The address does not name a form.");
        HistoryEntry entry = entry(address, address.source(), user)
                .orElseThrow(() -> new FormRefusal(FormRefusal.Code.NOT_FOUND, "There is no such saved form for this patient."));
        HandlerProblem problem = entry.problem();
        if (problem == null) {
            response.sendRedirect(ContainerRequestPath.localPath(request, entry.url()));
            return NONE;
        }
        audit.write(user, FormAudit.Event.UNAVAILABLE, address, problem.state().name().toLowerCase(Locale.ROOT));
        explain(FormExplanation.Reason.UNAVAILABLE, entry.label(), problem.clinical(), address, user, request, response);
        return NONE;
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

    private void explain(FormExplanation.Reason reason, String form, String sentence, FormAddress address, LoggedInInfo user, HttpServletRequest request,
                         HttpServletResponse response) throws ServletException, IOException {
        // Only somebody who may see this form of this patient gets the name of the patient and the way to the chart.
        boolean visible = address.patient() > 0 && access.chart(user, address.patient()).readable(address.right(catalog));
        FormExplanation.of(reason, PageTexts.locale(user, request), form, sentence, address.source() == null ? address.form() : address.source(),
                visible ? address.patient() : 0).show(request, response);
    }

    private static String view(HttpServletRequest request) throws RequestRefused {
        String view = text(request, "view");
        if (view == null) return "edit";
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
