/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.clinical.summary.web;

import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgents;
import io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryGenerationException;
import io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryReviewContext;
import io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryReviewSession;
import io.github.carlos_emr.carlos.clinical.summary.DocumentSummary;
import io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryService;
import io.github.carlos_emr.carlos.clinical.summary.Origin;
import io.github.carlos_emr.carlos.clinical.summary.SavedDocumentSummaryService;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryStatusResolver;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/** Default-off Canadian synthetic review trial. Every mutation is a CSRFGuard-protected POST. */
public final class AiReviewedDocumentSummary2Action extends ActionSupport {
    private static final String GENERATION_KEY = AiReviewedDocumentSummary2Action.class.getName() + ".generation";
    /** oscarLog.content for every DocumentSummary.* row: the record type, never summary text. */
    static final String AUDIT_CONTENT = io.github.carlos_emr.carlos.log.LogConst.CON_AI_DOCUMENT_SUMMARY;
    /** Shown when an honest correction fails provenance validation; the saved draft stays available. */
    static final String CORRECTION_NOT_SAVED_KEY = "documentSummary.review.correctionNotSaved";
    static final String REVIEW_UNAVAILABLE_KEY = "documentSummary.review.unavailable";
    private final DocumentSummaryReviewContext context;
    private final DocumentSummaryService suppliedGenerator;
    private final String suppliedModelIdentity;
    private final Supplier<String> sentToIdentity;
    /** Saved summaries (S2), for opening one prepared in the background (S4); null when not wired (tests). */
    private final SavedDocumentSummaryService saved;
    /** The background preparation labels (S4); null when not wired (tests). */
    private final ScheduledSummaryStatusResolver preparation;
    private final java.util.function.BooleanSupplier savedEnabled;

    public AiReviewedDocumentSummary2Action() {
        this(SpringUtils.getBean(DocumentSummaryReviewContext.class), null, null,
                () -> ClinicalSummaryAgents.clinicAgentConfigured() ? ClinicalSummaryAgents.clinicAuditIdentity() : null,
                SpringUtils.getBean(SavedDocumentSummaryService.class),
                SpringUtils.getBean(ScheduledSummaryStatusResolver.class), SavedDocumentSummaryService::isEnabled);
    }
    AiReviewedDocumentSummary2Action(DocumentSummaryReviewContext context, DocumentSummaryService generator, String modelIdentity) {
        this(context, generator, modelIdentity, () -> null, null, null, () -> false);
    }
    /**
     * @param sentToIdentity where a generated document is sent, for its audit row: the clinic AI machine's model, digest
     *                       prefix and pinned server key (design v2), or null for the loopback agent. Never document text.
     */
    AiReviewedDocumentSummary2Action(DocumentSummaryReviewContext context, DocumentSummaryService generator, String modelIdentity,
                                     Supplier<String> sentToIdentity) {
        this(context, generator, modelIdentity, sentToIdentity, null, null, () -> false);
    }
    AiReviewedDocumentSummary2Action(DocumentSummaryReviewContext context, DocumentSummaryService generator, String modelIdentity,
            SavedDocumentSummaryService saved, ScheduledSummaryStatusResolver preparation,
            java.util.function.BooleanSupplier savedEnabled) {
        this(context, generator, modelIdentity, () -> null, saved, preparation, savedEnabled);
    }
    AiReviewedDocumentSummary2Action(DocumentSummaryReviewContext context, DocumentSummaryService generator, String modelIdentity,
            Supplier<String> sentToIdentity, SavedDocumentSummaryService saved, ScheduledSummaryStatusResolver preparation,
            java.util.function.BooleanSupplier savedEnabled) {
        this.context = context;
        this.suppliedGenerator = generator;
        this.suppliedModelIdentity = modelIdentity;
        this.sentToIdentity = sentToIdentity;
        this.saved = saved;
        this.preparation = preparation;
        this.savedEnabled = savedEnabled;
    }
    @Override public String execute() throws Exception { return handle("view"); }
    public String generate() throws Exception { return handle("generate"); }
    public String approve() throws Exception { return handle("approve"); }
    public String revise() throws Exception { return handle("revise"); }
    public String discard() throws Exception { return handle("discard"); }
    public String original() throws Exception { return handle("original"); }

    private String handle(String operation) throws Exception {
        var request = ServletActionContext.getRequest();
        var response = ServletActionContext.getResponse();
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!DocumentSummaryReviewContext.enabled()) {
            response.sendError(404);
            return NONE;
        }
        boolean read = List.of("view", "original").contains(operation);
        if (read ? !List.of("GET", "HEAD").contains(request.getMethod()) : !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", read ? "GET, HEAD" : "POST");
            response.sendError(405);
            return NONE;
        }
        int documentId;
        UUID draftId = null;
        try {
            String value = single(request, "documentId");
            if (!value.matches("[1-9][0-9]{0,8}")) throw new IllegalArgumentException();
            documentId = Integer.parseInt(value);
            if (List.of("approve", "original", "discard", "revise").contains(operation)) {
                String token = single(request, "draftId");
                draftId = UUID.fromString(token);
                if (!draftId.toString().equals(token)) throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException invalid) {
            response.sendError(400);
            return NONE;
        }
        var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        var session = request.getSession(false);
        if (actor == null || session == null) throw new SecurityException("Authenticated clinician session required.");
        DocumentSummaryMessages.prepare(request);
        request.setAttribute("documentSummaryId", documentId);
        request.setAttribute("documentSummaryReviewWorkflow", true);
        request.setAttribute("documentSummaryAllowed", true);
        request.setAttribute("documentSummaryNotice", io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryReviewBinding.unreviewedNotice());
        DocumentSummaryReviewSession pending = null;
        DocumentSummaryReviewSession observedReview = null;
        DocumentSummaryReviewSession installedReview = null;
        UUID ownedGeneration = null;
        try {
            synchronized (sessionLock(session)) {
                // Principal lifecycle is independent of access to the requested document.
                // Refresh the server actor before any reader or generation call.
                actor = LoggedInInfo.getLoggedInInfoFromSession(request);
                var prior = session.getAttribute(DocumentSummaryReviewSession.SESSION_KEY);
                if (prior instanceof DocumentSummaryReviewSession review && !review.samePrincipal(actor)) {
                    removeReview(session);
                    response.sendError(409);
                    return NONE;
                }
                if (actor == null) throw new SecurityException("Authenticated clinician session required.");
            }
            var snapshot = context.load(actor, documentId);
            request.setAttribute("documentSummaryId", documentId);
            if (!"en".equals(snapshot.noticeLanguage())) {
                request.setAttribute("documentSummaryNotice",
                        io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryReviewBinding.unreviewedNotice(snapshot.noticeLanguage()));
            }
            request.setAttribute("documentSummaryTitle", snapshot.metadata().title());
            if ("view".equals(operation) && preparation != null) {
                // A state line only (S4): the page's Generate button opens the prepared draft, unreviewed-warning first.
                request.setAttribute("documentSummaryPrepared", preparation.forDocument(actor, documentId,
                        snapshot.scope().patientId()).filter(ScheduledSummaryStatusResolver.DocumentLabel.PREPARED::equals).isPresent());
            }
            request.setAttribute("documentSummaryReviewWorkflow", true);
            // The sender stack is an explicit integration dependency, never implied by review.
            request.setAttribute("documentSummaryDeliveryReady", false);
            if ("generate".equals(operation)) {
                UUID generation = UUID.randomUUID();
                ownedGeneration = generation;
                synchronized (sessionLock(session)) {
                    removeReview(session);
                    session.setAttribute(GENERATION_KEY, generation);
                }
                var generator = suppliedGenerator;
                String model = suppliedModelIdentity;
                if (generator == null) {
                    var agent = ClinicalSummaryAgents.configuredDocument();
                    generator = new DocumentSummaryService(agent, ClinicalSummaryAgents.requirePrescreen());
                    model = agent.displayName();
                }
                final var auditActor = actor;
                // Read after the agent is built: the clinic link it names is the one this generation uses.
                final String sentTo = sentToIdentity.get();
                final var summarizer = generator;
                // A summary prepared in the background (S4) is used only for exactly the captured bytes, this pipeline
                // and this model; it then passes the same binding.prepare source check as a fresh one. Otherwise the
                // model is called as before. The review cap still counts it: it bounds held originals, not model time.
                var preparedFrom = new java.util.concurrent.atomic.AtomicReference<String>();
                DocumentSummaryReviewSession.DraftMaker maker = (originalSha256, text) -> {
                    var prepared = preparedDraft(auditActor, snapshot, summarizer, originalSha256, preparedFrom::set);
                    if (prepared.isPresent()) return prepared.get();
                    // The one path that sends the document to a model has its own row, and only that row names where
                    // it was sent. reviewGenerate records the admitted request and the read; it is written before the
                    // prepared draft is known, so it cannot say whether anything was sent, and names no destination.
                    // With a prepared draft the trail is reviewGenerate then reviewOpenPrepared, and no
                    // reviewSummarize row: the document was sent earlier, by the background preparation, not by this request.
                    audit(auditActor, "DocumentSummary.reviewSummarize", snapshot.scope(), sentTo);
                    return summarizer.summarize(text);
                };
                try {
                    pending = DocumentSummaryReviewSession.generate(snapshot.scope(), snapshot.metadata(),
                            () -> {
                                // Called only once the cap has admitted this request, before any model call.
                                audit(auditActor, "DocumentSummary.reviewGenerate", snapshot.scope());
                                return context.read(snapshot);
                            }, maker, model, actor, snapshot.noticeLanguage());
                } catch (DocumentSummaryReviewSession.CapacityFullException refused) {
                    // A refusal is its own audit row, never a generation that did not happen.
                    audit(auditActor, "DocumentSummary.reviewGenerateRefused", snapshot.scope());
                    throw refused;
                }
                // The approval row names the saved summary this review started from.
                if (preparedFrom.get() != null) pending.markPrepared(preparedFrom.get());
                var freshActor = LoggedInInfo.getLoggedInInfoFromSession(request);
                var fresh = context.load(freshActor, documentId);
                var source = context.currentSource(fresh);
                pending.view(freshActor, fresh.scope(), source);
                synchronized (sessionLock(session)) {
                    if (!generation.equals(session.getAttribute(GENERATION_KEY))) {
                        throw new IllegalStateException("A later generation replaced this request. Reopen the current draft.");
                    }
                    installedReview = pending;
                    session.setAttribute(DocumentSummaryReviewSession.SESSION_KEY, pending);
                    pending = null;
                    session.removeAttribute(GENERATION_KEY);
                }
            }
            synchronized (sessionLock(session)) {
                var current = session.getAttribute(DocumentSummaryReviewSession.SESSION_KEY);
                if (current instanceof DocumentSummaryReviewSession swept && swept.isClosed()) {
                    // Another user's generation closes expired reviews in every session, but the closed object
                    // stayed in this one and answered 409 to every view until logout. It is no review at all.
                    removeReview(session);
                    current = null;
                }
                if (!(current instanceof DocumentSummaryReviewSession review)) {
                    if ("original".equals(operation)) {
                        // A download has no page to explain itself on: a disposed or never-made
                        // review answers like a stale draft token does, never a view result.
                        response.sendError(409);
                        return NONE;
                    }
                    if (!"view".equals(operation) && !"generate".equals(operation)) throw new IllegalStateException("No current document review is available.");
                    return SUCCESS;
                }
                var currentActor = LoggedInInfo.getLoggedInInfoFromSession(request);
                var fresh = context.load(currentActor, documentId);
                if ("generate".equals(operation) && installedReview != review) {
                    response.sendError(409);
                    return NONE;
                }
                if (!review.samePrincipal(currentActor)) {
                    // A genuine login change must dispose the previous login's patient state.
                    removeReview(session);
                    response.sendError(409);
                    return NONE;
                }
                if (!review.belongsTo(currentActor, fresh.scope(), draftId)) {
                    // The same login's stale document/tab/token never owns the newer review.
                    response.sendError(409);
                    return NONE;
                }
                // Only this exact actor/scope/displayed draft can become failure-cleanup ownership.
                observedReview = review;
                var source = context.currentSource(fresh);
                var before = review.view(currentActor, fresh.scope(), source);
                if (draftId != null && !before.draftId().equals(draftId)) {
                    response.sendError(409);
                    return NONE;
                }
                if ("revise".equals(operation)) {
                    int count = before.summary().points().size();
                    var texts = request.getParameterValues("pointText");
                    if (texts == null || texts.length != count) throw new IllegalArgumentException();
                    var corrected = new ArrayList<String>(count);
                    for (String text : texts) corrected.add(correctionText(text, 2000));
                    String overview = correctionText(single(request, "overview"), 4000);
                    Set<Integer> removed = new HashSet<>();
                    var selections = request.getParameterValues("removePoint");
                    if (selections != null) {
                        if (selections.length > count) throw new IllegalArgumentException();
                        for (String selection : selections) {
                            if (selection == null || !selection.matches("0|[1-9][0-9]?")) throw new IllegalArgumentException();
                            int index = Integer.parseInt(selection);
                            if (index >= count || !removed.add(index)) throw new IllegalArgumentException();
                        }
                    }
                    if (removed.size() == count) {
                        // Identical ownership/freshness guard as discard; never accept an empty summary.
                        removeReview(session);
                        session.removeAttribute(GENERATION_KEY);
                        audit(currentActor, "DocumentSummary.reviewDiscarded", fresh.scope());
                        return SUCCESS;
                    }
                    try {
                        review.revise(currentActor, fresh.scope(), draftId, source, overview, corrected, removed);
                        audit(currentActor, "DocumentSummary.reviewRevised", fresh.scope());
                    } catch (IllegalArgumentException unsupported) {
                        // Well-formed input that fails provenance validation keeps the saved draft; the
                        // review session rejects it atomically. Only shape-forged input above discards.
                        // This catch would also absorb the binding's own shape rejections (pointTexts size,
                        // removedPoints range); they are unreachable here only because the checks above
                        // pre-validate against the same draft under the same session lock.
                        // The posted edits go back into the form (encoded by the page) so no typing is lost.
                        request.setAttribute("documentSummaryCorrectionError", DocumentSummaryMessages.text(request, CORRECTION_NOT_SAVED_KEY));
                        request.setAttribute("documentSummaryCorrectionPending", true);
                        request.setAttribute("documentSummaryCorrectionOverview", overview);
                        request.setAttribute("documentSummaryCorrectionPoints", List.copyOf(corrected));
                        var ticks = new ArrayList<Boolean>(count);
                        for (int index = 0; index < count; index++) ticks.add(removed.contains(index));
                        request.setAttribute("documentSummaryCorrectionRemoved", List.copyOf(ticks));
                    }
                    // Ignore any submitted affirmation: only the separately rendered existing form may approve.
                }
                if ("approve".equals(operation)) {
                    boolean affirmative = Arrays.equals(request.getParameterValues("affirmReview"), new String[]{"true"});
                    review.approve(currentActor, fresh.scope(), draftId, source, affirmative);
                    // A review that started from a background summary says so, and which one: the approver reviewed a
                    // SCHEDULED draft, not one generated for them.
                    var startedFrom = review.preparedFrom();
                    var scope = fresh.scope();
                    LogAction.addLogSynchronous(currentActor, "DocumentSummary.reviewApproved", AUDIT_CONTENT,
                            Integer.toString(scope.documentId()), scope.patientId(), "documentId=" + scope.documentId()
                                    + startedFrom.map(id -> ";savedSummary=" + id + ";origin=" + Origin.SCHEDULED).orElse(""));
                }
                var view = review.view(currentActor, fresh.scope(), source);
                if ("discard".equals(operation)) {
                    if (!view.draftId().equals(draftId)) throw new IllegalStateException("The displayed review was replaced.");
                    removeReview(session);
                    session.removeAttribute(GENERATION_KEY);
                    audit(currentActor, "DocumentSummary.reviewDiscarded", fresh.scope());
                    return SUCCESS;
                }
                if ("original".equals(operation)) {
                    byte[] bytes = review.copyOriginalForReview(currentActor, fresh.scope(), draftId, source);
                    try {
                        // The original leaves CARLOS here, so it is audited for GET and HEAD alike, before any
                        // header (a precondition before real patients, local-route design v2 §3). Unlike the other
                        // rows, whose addLogSynchronous swallows a failed write, this one must be persisted before
                        // anything is sent: addLogSynchronousOrThrow propagates. No header is written yet, the
                        // review is kept (no clearOwned for a download) and the clinician gets the error page.
                        auditOrThrow(currentActor, "DocumentSummary.reviewOriginal", fresh.scope());
                        String type = fresh.metadata().contentType().split(";", 2)[0];
                        response.setContentType(type);
                        response.setHeader("Content-Disposition", "attachment; filename=\"reviewed-original"
                                + ("application/pdf".equals(type) ? ".pdf" : "text/html".equals(type) ? ".html" : ".txt") + "\"");
                        response.setContentLength(bytes.length);
                        if (!"HEAD".equals(request.getMethod())) response.getOutputStream().write(bytes);
                        return NONE;
                    } finally { Arrays.fill(bytes, (byte) 0); }
                }
                request.setAttribute("documentSummaryGenerated", true);
                request.setAttribute("documentSummaryOverview", view.summary().overview());
                request.setAttribute("documentSummaryPoints", view.summary().points());
                request.setAttribute("documentSummarySteeringMatches", view.summary().steeringMatches());
                request.setAttribute("documentSummaryLeftOut", view.summary().leftOut());
                request.setAttribute("documentSummaryDraftId", view.draftId().toString());
                request.setAttribute("documentSummaryNotice", view.notice());
                request.setAttribute("documentSummaryReviewed", view.approved());
                request.setAttribute("documentSummaryGeneratedAt", view.generatedAt().toString());
                request.setAttribute("documentSummaryRevisedAt", view.revisedAt() == null ? null : view.revisedAt().toString());
                request.setAttribute("documentSummaryExtraction", view.extractionDisclosure());
            }
            return SUCCESS;
        } catch (ClinicalSummaryGenerationException | IOException | IllegalArgumentException | IllegalStateException unavailable) {
            // A download only reads the review: a cancelled transfer (ClientAbortException is an IOException) or
            // a source read that failed must not destroy the draft and its approval. The next view re-checks
            // the source and decides. A revoked authorization (SecurityException, below) still disposes it.
            clearOwned(session, ownedGeneration, "original".equals(operation) ? null : observedReview);
            if ("original".equals(operation)) {
                // The download mapping has no view result; an uncommitted failure is a plain 409.
                if (response.isCommitted()) throw unavailable;
                response.sendError(409);
                return NONE;
            }
            if (unavailable instanceof io.github.carlos_emr.carlos.clinical.summary.SavedDocumentSummaryService.SummariesRefusedException) {
                // The clinician is told why: the patient's opt-out, in the page's own wording, not "unavailable".
                request.setAttribute("documentSummaryOptedOut", true);
                request.setAttribute("documentSummaryAllowed", false);
                return SUCCESS;
            }
            // Never include model output, patient details, file paths or upstream diagnostics here.
            request.setAttribute("documentSummaryError", DocumentSummaryMessages.text(request, REVIEW_UNAVAILABLE_KEY));
            return SUCCESS;
        } catch (SecurityException denied) {
            clearOwned(session, ownedGeneration, observedReview);
            throw denied;
        } finally { if (pending != null) pending.close(); }
    }

    /**
     * The summary prepared in the background for exactly the captured bytes, if saved summaries are on and one exists
     * (S4). Only {@link Origin#SCHEDULED} rows: an interactive one is the plain route's. {@code findCurrent} checks the
     * owner, the viewer's rights and the opt-out and writes its own view row; this adds one naming the reviewed route.
     * {@code used} gets the saved row's id when one is returned. Any failure but a denial falls back to a model call: it
     * can cost time, never show the wrong summary.
     */
    private java.util.Optional<DocumentSummary> preparedDraft(LoggedInInfo actor,
            DocumentSummaryReviewContext.Snapshot snapshot, DocumentSummaryService summarizer, String originalSha256,
            java.util.function.Consumer<String> used) {
        if (saved == null || !savedEnabled.getAsBoolean()) return java.util.Optional.empty();
        try {
            var key = summarizer.savedSummaryKey(snapshot.scope().documentId(), originalSha256, snapshot.noticeLanguage());
            if (key.isEmpty()) return java.util.Optional.empty();
            var current = saved.findCurrent(actor, key.get(), java.util.EnumSet.of(Origin.SCHEDULED));
            if (current.isEmpty()) return java.util.Optional.empty();
            var scope = snapshot.scope();
            LogAction.addLogSynchronous(actor, "DocumentSummary.reviewOpenPrepared", AUDIT_CONTENT,
                    Integer.toString(scope.documentId()), scope.patientId(),
                    "documentId=" + scope.documentId() + ";savedSummary=" + current.get().id() + ";origin=" + current.get().origin());
            var summary = current.get().shown().toSummary();
            used.accept(current.get().id());
            return java.util.Optional.of(summary);
        } catch (SecurityException denied) {
            throw denied;
        } catch (IOException | RuntimeException unavailable) {
            org.apache.logging.log4j.LogManager.getLogger(AiReviewedDocumentSummary2Action.class)
                    .warn("No prepared summary for a review; summarising now ({})", unavailable.getClass().getSimpleName());
            return java.util.Optional.empty();
        }
    }

    /** The audit row names the document and the patient; the note carries no document text. */
    private static void audit(LoggedInInfo actor, String action, io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryReviewBinding.Scope scope) {
        audit(actor, action, scope, null);
    }
    /** {@code sentTo}, when present, records which clinic AI machine and model received the document (design v2). */
    private static void audit(LoggedInInfo actor, String action, io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryReviewBinding.Scope scope,
                              String sentTo) {
        LogAction.addLogSynchronous(actor, action, AUDIT_CONTENT, Integer.toString(scope.documentId()),
                scope.patientId(), "documentId=" + scope.documentId() + (sentTo == null ? "" : "," + sentTo));
    }
    /** The same row as {@link #audit}, but a failed write is thrown, never only logged. */
    private static void auditOrThrow(LoggedInInfo actor, String action, io.github.carlos_emr.carlos.clinical.summary.DocumentSummaryReviewBinding.Scope scope) {
        LogAction.addLogSynchronousOrThrow(actor, action, AUDIT_CONTENT, Integer.toString(scope.documentId()),
                scope.patientId(), "documentId=" + scope.documentId());
    }
    private static void clearOwned(HttpSession session, UUID generation, DocumentSummaryReviewSession observed) {
        try {
            synchronized (sessionLock(session)) {
                if (observed != null && session.getAttribute(DocumentSummaryReviewSession.SESSION_KEY) == observed) {
                    removeReview(session);
                }
                if (generation != null && generation.equals(session.getAttribute(GENERATION_KEY))) {
                    session.removeAttribute(GENERATION_KEY);
                }
            }
        } catch (IllegalStateException invalidated) { /* Session invalidation already invokes valueUnbound. */ }
    }
    /**
     * The one lock every read-modify-write of this action's session attributes takes: Spring's session mutex, the same
     * lock {@code BoundedSessionAttributes} and {@code FormSubmissionGuard} use (the container's session object is not
     * guaranteed to be the same object on every request, so it is never locked directly).
     */
    private static Object sessionLock(HttpSession session) {
        return org.springframework.web.util.WebUtils.getSessionMutex(session);
    }
    private static void removeReview(HttpSession session) {
        var current = session.getAttribute(DocumentSummaryReviewSession.SESSION_KEY);
        if (current instanceof DocumentSummaryReviewSession review) review.close();
        session.removeAttribute(DocumentSummaryReviewSession.SESSION_KEY);
    }
    private static String correctionText(String value, int maximum) {
        // Browser textarea form encoding uses CRLF. Canonicalize those transport line endings and the
        // surrounding whitespace so stored text and the draft version fingerprint stay canonical.
        if (value == null || value.length() > maximum * 2) throw new IllegalArgumentException();
        String text = value.replace("\r\n", "\n").strip();
        if (text.length() > maximum) throw new IllegalArgumentException();
        return text;
    }
    private static String single(HttpServletRequest request, String name) {
        var values = request.getParameterValues(name);
        if (values == null || values.length != 1 || values[0] == null) throw new IllegalArgumentException();
        return values[0];
    }
}
