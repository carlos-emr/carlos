/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.clinical.summary.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.clinical.summary.ChartUpdateContext;
import io.github.carlos_emr.carlos.clinical.summary.ChartUpdateProposals;
import io.github.carlos_emr.carlos.clinical.summary.ChartUpdateReview;
import io.github.carlos_emr.carlos.clinical.summary.ChartUpdateSections;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgents;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryGenerationException;
import io.github.carlos_emr.carlos.clinical.summary.ReviewedChartUpdateService;
import io.github.carlos_emr.carlos.clinical.summary.SyntheticSummaryScope;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.web.util.WebUtils;

/** Explicit generation and per-item approval. The session owns all proposal identity and evidence. */
public final class AiChartUpdates2Action extends ActionSupport {
    private final ChartUpdateContext context;
    private final ReviewedChartUpdateService writer;
    private final ProviderDao providers;
    private final ChartUpdateProposals generator;
    private final PatientScope scope;

    /** Whether proposals may be generated for this patient with the configured agent. */
    @FunctionalInterface
    interface PatientScope {
        boolean mayGenerate(LoggedInInfo user, int patientId);
    }

    static final String FIXTURE_ONLY = "With the clinic AI machine, chart updates can be generated for the synthetic test"
            + " patients only. For a real patient, use the clinician-reviewed document summary.";

    public AiChartUpdates2Action() {
        this(SpringUtils.getBean(ChartUpdateContext.class), SpringUtils.getBean(ReviewedChartUpdateService.class),
                SpringUtils.getBean(ProviderDao.class), null, fixtureOnlyWithClinicAgent(SpringUtils.getBean(DemographicManager.class)));
    }
    AiChartUpdates2Action(ChartUpdateContext context, ReviewedChartUpdateService writer, ProviderDao providers,
            ChartUpdateProposals generator) {
        this(context, writer, providers, generator, (user, patientId) -> true);
    }
    AiChartUpdates2Action(ChartUpdateContext context, ReviewedChartUpdateService writer, ProviderDao providers,
            ChartUpdateProposals generator, PatientScope scope) {
        this.context = context;
        this.writer = writer;
        this.providers = providers;
        this.generator = generator;
        this.scope = scope;
    }

    /**
     * Design v2 D1: Ben approved real patient text for the clinician-reviewed DOCUMENT route only. With the clinic AI
     * machine configured (the one agent whose gateway accepts real text), chart-update proposals stay on the synthetic
     * fixture patients, checked here in CARLOS and not left to the gateway's own synthetic check alone. Other agents keep
     * today's behaviour: their gateways refuse anything that is not a committed synthetic note.
     */
    static PatientScope fixtureOnlyWithClinicAgent(DemographicManager demographics) {
        return (user, patientId) -> {
            if (!ClinicalSummaryAgents.clinicAgentConfigured()) return true;
            var demographic = demographics.getDemographic(user, Integer.valueOf(patientId));
            return demographic != null && !SyntheticSummaryScope.fixtureId(demographic).isEmpty();
        };
    }

    @Override public String execute() throws Exception { return handle("view"); }
    public String generate() throws Exception { return handle("generate"); }
    public String apply() throws Exception { return handle("apply"); }
    public String dismiss() throws Exception { return handle("dismiss"); }

    private String handle(String operation) throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        // A switched-off feature answers 404 to every method, before anything else is read.
        try { ChartUpdateContext.requireEnabled(); }
        catch (IllegalStateException disabled) {
            response.sendError(404);
            return NONE;
        }
        boolean view = "view".equals(operation);
        if (view ? !List.of("GET", "HEAD").contains(request.getMethod()) : !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", view ? "GET, HEAD" : "POST");
            response.sendError(405);
            return NONE;
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (user == null) throw new SecurityException("missing required sec object (_edoc)");
        int document;
        try {
            String id = single(request, "documentId");
            if (!id.matches("[1-9][0-9]{0,8}")) throw new IllegalArgumentException();
            document = Integer.parseInt(id);
        } catch (IllegalArgumentException invalid) {
            response.sendError(400);
            return NONE;
        }
        var session = request.getSession(false);
        if (session == null) throw new SecurityException("missing required sec object (_edoc)");
        String chartContext = ChartProgramContext.token(request);
        request.setAttribute("chartUpdateContextToken", chartContext);
        // The document list checks this same authorized read boundary before navigating.
        // It receives no source/chart text and never generates proposals or changes review state.
        // The Accept header only picks the representation (this JSON answer or the page); both are reached through the same
        // context.load() authorization below, so a forged header can change the format of what the caller may read, never what.
        if (view && RequestNegotiation.acceptsJson(request)) {
            Map<String, Object> availability = new LinkedHashMap<>();
            try {
                context.load(user, document, request);
                availability.put("available", true);
            } catch (IllegalStateException unavailable) {
                availability.put("available", false);
                availability.put("message", unavailable.getMessage());
                availability.put("originalAvailable", !(unavailable instanceof ChartUpdateContext.OriginalDocumentMissingException));
            }
            writeAvailability(response, availability);
            return NONE;
        }
        try {
            var snapshot = context.load(user, document, request);
            if ("generate".equals(operation) && !scope.mayGenerate(user, snapshot.patientId())) {
                // Refused before any agent is built or any text leaves CARLOS; the refusal is its own audit row.
                LogAction.addLogSynchronous(user, "ChartUpdates.generateRejected", LogConst.CON_AI_CHART_UPDATE,
                        Integer.toString(document), snapshot.patientId(), "documentId=" + document + ",reason=fixture_only");
                throw new IllegalStateException(FIXTURE_ONLY);
            }
            if ("generate".equals(operation)) {
                LogAction.addLogSynchronous(user, "ChartUpdates.generate", LogConst.CON_AI_CHART_UPDATE,
                        Integer.toString(document), snapshot.patientId(), "documentId=" + document);
                var engine = generator == null ? new ChartUpdateProposals() : generator;
                var proposals = engine.generateReport(snapshot.source());
                var after = context.load(user, document, request);
                if (!snapshot.fingerprint().equals(after.fingerprint())) {
                    throw new IllegalStateException("The source or chart changed during generation. Generate proposals again.");
                }
                synchronized (sessionLock(session)) {
                    session.setAttribute(ChartUpdateReview.SESSION_KEY,
                            new ChartUpdateReview(user.getLoggedInProviderNo(), after, proposals, engine.displayName(),
                                    providers.getActiveProviders().stream().anyMatch(provider ->
                                            user.getLoggedInProviderNo().equals(provider.getProviderNo()))
                                            ? user.getLoggedInProviderNo() : ""));
                }
            }
            synchronized (sessionLock(session)) {
                ChartUpdateReview review = ChartUpdateReview.current(session.getAttribute(ChartUpdateReview.SESSION_KEY));
                // The suggestion just saved or dismissed: the review reopens after it.
                String reviewed = "";
                if (!view && !"generate".equals(operation)) {
                    if (review == null || review.getDocument() != document) throw new IllegalStateException("Generate proposals before reviewing an update.");
                    review.authorize(user.getLoggedInProviderNo(), single(request, "reviewToken"));
                    review.requireProgram(snapshot);
                    String key = single(request, "proposalKey");
                    review.proposal(key);
                    reviewed = key;
                    rememberDrafts(request, review, key);
                    if (!review.hasOutcome(key)) {
                        if ("dismiss".equals(operation)) {
                            review.record(key, "review".equals(review.proposal(key).kind())
                                    ? "Review item closed. This action did not save a record." : "Dismissed. Nothing saved.");
                        } else {
                            var approval = new ReviewedChartUpdateService.Approval(single(request, "entryText"),
                                    single(request, "dueDate"), single(request, "assignee"), single(request, "destination"),
                                    "true".equals(single(request, "confirmed")), single(request, "chartFingerprint"));
                            var result = writer.apply(user, review, single(request, "reviewToken"), key, approval, request);
                            review.recordSaved(key, result);
                            LogAction.addLogSynchronous(user, "ChartUpdates.accept", LogConst.CON_AI_CHART_UPDATE,
                                    Integer.toString(document), snapshot.patientId(),
                                    "documentId=" + document + ",kind=" + result.kind()
                                            + (result.target() > 0 ? ",targetId=" + result.target() : ""));
                        }
                    }
                }
                if (view) {
                    // Read under the session lock so the rendered fingerprint cannot predate a concurrent approval.
                    render(request, user, context.load(user, document, request), review);
                } else {
                    // Refreshing the result page must never repeat inference or a chart mutation.
                    response.setStatus(HttpServletResponse.SC_SEE_OTHER);
                    // A key only once the session's review has it (proposal() above), and encoded all the same.
                    response.setHeader("Location", request.getContextPath() + "/documentManager/AiChartUpdates?documentId=" + document
                            + (chartContext == null ? "" : "&chartContext=" + URLEncoder.encode(chartContext, StandardCharsets.UTF_8))
                            + (reviewed.isEmpty() ? "" : "#after-" + URLEncoder.encode(reviewed, StandardCharsets.UTF_8)));
                    return NONE;
                }
            }
        // SecurityException deliberately propagates to the document package's securityError
        // mapping: CarlosExceptionMappingInterceptor records the refusal and returns HTTP 403.
        } catch (IllegalArgumentException | IllegalStateException | ClinicalSummaryGenerationException expected) {
            request.setAttribute("chartUpdateError", expected.getMessage());
            // The refused suggestion stays on screen. Only compared with the rendered keys, never trusted.
            request.setAttribute("chartUpdateCurrent", request.getParameter("proposalKey"));
            try {
                synchronized (sessionLock(session)) {
                    render(request, user, context.load(user, document, request),
                            ChartUpdateReview.current(session.getAttribute(ChartUpdateReview.SESSION_KEY)));
                }
            } catch (IllegalStateException unavailable) {
                request.setAttribute("chartUpdateError", unavailable.getMessage());
            }
        }
        request.setAttribute("chartUpdateDocumentId", document);
        return SUCCESS;
    }

    private void render(HttpServletRequest request, LoggedInInfo user, ChartUpdateContext.Snapshot snapshot, ChartUpdateReview review) {
        request.setAttribute("chartUpdateTitle", snapshot.title());
        request.setAttribute("chartUpdateDate", snapshot.date());
        request.setAttribute("chartUpdatePatient", snapshot.patientId());
        request.setAttribute("chartUpdatePatientLabel", snapshot.patientLabel());
        request.setAttribute("chartUpdateSource", snapshot.source());
        request.setAttribute("chartUpdateReady", true);
        request.setAttribute("chartUpdateEntries", snapshot.entries());
        request.setAttribute("chartUpdateProviders", providers.getActiveProviders());
        request.setAttribute("chartUpdateSections", context.writableSections(user, snapshot.patientId()));
        if (review == null || review.getDocument() != snapshot.documentId()) return;
        review.authorize(user.getLoggedInProviderNo(), review.getToken());
        review.requireProgram(snapshot);
        if (!review.matchesSource(snapshot)) {
            throw new IllegalStateException("The source changed. Generate proposals again.");
        }
        // Every response renders the fresh chart alongside the proposals before accepting another approval.
        review.refresh(snapshot.fingerprint());
        List<Map<String, Object>> rows = new ArrayList<>();
        review.getProposals().forEach((key, proposal) -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", key);
            row.put("kind", proposal.kind());
            row.put("recordDestination", proposal.destination());
            row.put("nativeUrl", "review".equals(proposal.kind())
                    ? context.nativeReviewUrl(user, snapshot.patientId(), proposal.destination()) : "");
            row.put("evidence", proposal.evidence());
            row.put("outcome", review.outcome(key, snapshot));
            var draft = review.draft(key);
            row.put("text", draft.text());
            row.put("dueDate", draft.dueDate());
            row.put("assignee", draft.assignee());
            row.put("destination", draft.destination());
            var suggestion = review.suggestion(key);
            row.put("suggestedDate", suggestion.draft().dueDate());
            row.put("dateBasis", suggestion.dateBasis());
            row.put("dateAnchor", suggestion.anchor());
            row.put("suggestedDestination", suggestion.draft().destination());
            row.put("suggestedAssignee", suggestion.draft().assignee());
            row.put("pastDue", !suggestion.draft().dueDate().isEmpty()
                    // "Today" in the server's zone, the one a tickler's due date is read in.
                    && java.time.LocalDate.parse(suggestion.draft().dueDate()).isBefore(java.time.LocalDate.now(java.time.ZoneId.systemDefault())));
            rows.add(row);
        });
        request.setAttribute("chartUpdateReview", review);
        request.setAttribute("chartUpdateRows", rows);
        if (review.getCoverage() != null) {
            request.setAttribute("chartUpdateCoverage", review.getCoverage().sections(snapshot.source(),
                    List.copyOf(review.getProposals().values())));
            request.setAttribute("chartUpdateRejected", review.getCoverage().getRejected());
        }
        request.setAttribute("chartUpdateRemaining", review.remaining());
    }

    private static void rememberDrafts(HttpServletRequest request, ChartUpdateReview review, String submittedKey) {
        // Read only fields for this authorized review's proposals. No client-supplied identity or approval is retained.
        Map<String, ChartUpdateReview.Draft> drafts = new LinkedHashMap<>();
        for (String key : review.getProposals().keySet()) {
            String prefix = key.equals(submittedKey) ? "" : "draft." + key + ".";
            if (request.getParameter(prefix + "entryText") == null) continue;
            // A kept section is rendered later, including as part of a message key: only a known code is kept.
            String destination = single(request, prefix + "destination");
            if (!destination.isEmpty() && !ChartUpdateSections.CODES.contains(destination)) {
                throw new IllegalArgumentException("Invalid review draft.");
            }
            drafts.put(key, new ChartUpdateReview.Draft(single(request, prefix + "entryText"),
                    single(request, prefix + "dueDate"), single(request, prefix + "assignee"), destination));
        }
        drafts.forEach(review::remember);
    }

    /**
     * The lock for one user's session: Spring's session mutex, the one object every request of the session shares. The
     * container may hand out different wrapper objects for the same session, so locking the session object itself does not
     * exclude another request.
     */
    private static Object sessionLock(HttpSession session) {
        return WebUtils.getSessionMutex(session);
    }

    // The value written is a map of two booleans and the message of the IllegalStateException load() raised: the sentences
    // ChartUpdateContext throws are fixed (no document, chart or request text), but the catch takes any IllegalStateException,
    // so the safety here does not rest on that. Jackson escapes the text into a JSON string and the response is
    // application/json with nosniff, so a browser never parses it as HTML whatever the message holds.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "JSON string written by Jackson (escaped) and served as application/json with nosniff, never as HTML; the message is the text of an IllegalStateException from load()")
    private static void writeAvailability(HttpServletResponse response, Map<String, Object> availability) throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getWriter().write(new ObjectMapper().writeValueAsString(availability));
    }

    private static String single(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        if (values == null) return "";
        if (values.length != 1 || values[0] == null) throw new IllegalArgumentException("Invalid review form.");
        return values[0];
    }
}
