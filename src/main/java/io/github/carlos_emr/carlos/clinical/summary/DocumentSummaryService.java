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
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.JSON;

/** Reusable host boundary for a draft summary of one caller-authorized text extract. */
public final class DocumentSummaryService {
    public static final String ENABLED_PROPERTY = "clinical.ai_document_summary.enabled";
    /**
     * Document summaries in progress, per lane. The model itself is shared through {@link SummaryLaneGate}, one call at a
     * time with clinicians first, so a second clinician's request waits its turn there instead of being refused here. This
     * limit only bounds the request threads and document text held at once. Prepared (background) work has its own single
     * slot, so it can never take a clinician's.
     */
    static final int INTERACTIVE_GENERATIONS = 4;
    private static final Semaphore INTERACTIVE_CAPACITY = new Semaphore(INTERACTIVE_GENERATIONS);
    private static final Semaphore BACKGROUND_CAPACITY = new Semaphore(1);
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /**
     * Words that assert an action status. A point may use one only when one of its own excerpts uses a
     * word of the same family; the overview only when the document does. Families rather than stems:
     * "prescrit" supports "prescrite", "prescription" supports "prescribed". A fixed list in English and
     * French: the rule is a provenance check on wording the model added, not a clinical judgement.
     * Deliberately absent: "instruction" (an overview rightly calls an imperative line an instruction),
     * French "prévu" (planned, the dated-plan paraphrase, not a booking), and the everyday families
     * given/donné and taken/pris ("étant donné", "given the history", "prise de sang", "prise en charge",
     * "taking into account", "take care"), which say nothing about a medication's status.
     */
    static final List<Set<String>> STATUS_FAMILIES = List.of(
            Set.of("prescribed", "prescribe", "prescribes", "prescribing", "prescription",
                    "prescrit", "prescrite", "prescrits", "prescrites", "prescrire"),
            Set.of("administered", "administer", "administers", "administering", "administration",
                    "administré", "administrée", "administrés", "administrées", "administrer"),
            Set.of("started", "start", "starts", "starting", "commenced", "initiated",
                    "commencé", "commencée", "commencés", "commencées", "commencer", "débuté", "débutée", "instauré", "instaurée"),
            Set.of("scheduled", "schedule", "schedules", "scheduling",
                    "programmé", "programmée", "programmés", "programmées",
                    "planifié", "planifiée", "planifiés", "planifiées"),
            Set.of("booked", "book", "books", "booking",
                    "réservé", "réservée", "réservés", "réservées"),
            Set.of("arranged", "arrange", "arranges", "arranging",
                    "organisé", "organisée", "organisés", "organisées", "convenu", "convenue", "convenus", "convenues"));
    /**
     * A refusal by one named rule. The rule id is safe to show a clinician: it never carries text of the
     * document or of the summary.
     */
    static final class RuleRefusal extends IllegalArgumentException {
        private final String rule;

        RuleRefusal(String rule, String message) {
            super(message);
            this.rule = rule;
        }

        String rule() { return rule; }
    }

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(DocumentSummaryService.class);

    /**
     * Counts one hit of a rule that is measured but not yet allowed to refuse (report only): only its name and a
     * count are ever logged, never a word of the document or the summary.
     */
    private static void hit(java.util.Map<String, Integer> hits, String rule) {
        hits.merge(rule, 1, Integer::sum);
    }

    /**
     * One line per summary with each report-only rule's hit COUNT, so a rate can be measured: only rule names
     * and counts, never a number, a word of the document or a word of the summary.
     */
    private static void reportRuleHits(java.util.Map<String, Integer> hits, int points) {
        if (!hits.isEmpty()) LOG.info("Document summary rule hits (report only): {} over {} points", hits, points);
    }

    /** What a repair did to this summary: rule names and counts only, never a word of the document or the summary. */
    private static void reportRepairs(java.util.Map<String, Integer> repairs) {
        if (!repairs.isEmpty()) LOG.info("Document summary repairs: {}", repairs);
    }

    private final ClinicalSummaryAgent agent;

    /** Whether a summary must carry proof that the document was screened for instructions to an AI (see {@link #summarize}). */
    private final boolean requirePrescreen;

    /** Production: the configured agent, and the pre-screen requirement from {@code clinical.ai_summary_generation.require_prescreen} (default on). */
    public DocumentSummaryService() {
        this(ClinicalSummaryAgents.configuredDocument(), ClinicalSummaryAgents.requirePrescreen());
    }

    /**
     * An agent supplied by the caller, with NO pre-screen requirement: tests only. It is package-private on purpose, so no
     * production class outside this package can build the service fail-open; a production caller uses the no-argument
     * constructor or passes {@link ClinicalSummaryAgents#requirePrescreen()} through the two-argument one (a unit test also
     * fails the build if a production class in any package builds it with this one).
     */
    DocumentSummaryService(ClinicalSummaryAgent agent) { this(agent, false); }

    /**
     * @param requirePrescreen when true the request asks the agent to prove the pre-screen ran, and the summary is refused,
     *     with its own plain message, unless the agent can prove it and does
     */
    public DocumentSummaryService(ClinicalSummaryAgent agent, boolean requirePrescreen) {
        this.agent = agent;
        this.requirePrescreen = requirePrescreen;
    }

    /**
     * The saved-summary key for a summary this service would make of the document now: built from this service's own
     * agent, so a saved row always names the model that actually writes the summaries.
     *
     * @param originalSha256 SHA-256 of the document's original bytes, read before summarizing
     * @param patientNoticeLanguage the patient's notice language ({@link DocumentSummaryKey#of})
     * @return empty when the agent cannot name its model; such a summary is shown but not saved
     */
    public java.util.Optional<DocumentSummaryKey> savedSummaryKey(int documentNo, String originalSha256,
            String patientNoticeLanguage) throws IOException {
        return DocumentSummaryKey.of(documentNo, originalSha256, agent, patientNoticeLanguage);
    }

    // Fixed, document-free texts shown to the clinician when the pre-screen is required and not proven (never "agent unavailable").
    static final String NO_PRESCREEN = "No summary was made: this AI setup cannot run the safety check that screens a document for "
            + "instructions to the AI before it is summarised. Ask your administrator. The document is unchanged.";
    static final String PRESCREEN_NOT_CONFIRMED = "No summary was made: the AI service did not confirm that its safety check ran. "
            + "Ask your administrator. The document is unchanged.";
    static final String PRESCREEN_FAILED = "No summary was made: the safety check that runs before summarising could not finish. "
            + "Try again, or read the original. The document is unchanged.";
    static final String PRESCREEN_OFF = "No summary was made: the AI service's safety check is switched off. Ask your administrator. "
            + "The document is unchanged.";
    static final String AGENT_DEADLINE = "No summary was made: the AI service ran out of time (its limit covers the safety check and "
            + "the summary together). Try again, or read the original. The document is unchanged.";

    private static String refusalText(ClinicalSummaryAgentRefusedException refused) {
        return switch (refused.kind()) {
            case PRESCREEN_NOT_CONFIRMED -> PRESCREEN_NOT_CONFIRMED;
            case PRESCREEN_FAILED -> PRESCREEN_FAILED;
            case PRESCREEN_OFF -> PRESCREEN_OFF;
            case DEADLINE -> AGENT_DEADLINE;
        };
    }

    /**
     * Summarizes text already loaded and authorized by the caller. This method has no record access
     * and deliberately accepts no filename or patient identifier, so it can be embedded safely in
     * different CARLOS workflows without giving the model adapter access to managers or sessions.
     */
    public DocumentSummary summarize(String text) throws ClinicalSummaryGenerationException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("Readable document text is required");
        }
        // Ben's rule (2 Dec 2026): no instruction in a document may reach the AI. The pre-screen is the gateway's, so with it
        // required an agent that cannot prove it (the direct Ollama adapter) is refused before the document goes anywhere.
        if (requirePrescreen && !agent.screensDocuments()) {
            // The clinician is told to ask an administrator; this fixed line tells the administrator which settings decide it
            // (no document text, no identifier).
            LOG.warn("AI document summary refused: the configured agent cannot prove the pre-screen ran while "
                    + "clinical.ai_summary_generation.require_prescreen is on. Set clinical.ai_summary_generation.agent=http "
                    + "to use the gateway, or require_prescreen=false to run without the proof.");
            throw new ClinicalSummaryGenerationException(NO_PRESCREEN);
        }
        Semaphore capacity = SummaryLaneGate.currentLane() == SummaryLaneGate.Lane.BACKGROUND
                ? BACKGROUND_CAPACITY : INTERACTIVE_CAPACITY;
        if (!capacity.tryAcquire()) {
            // A second background job finding the background slot taken is "later", not a failure, as at the gate.
            throw BackgroundServerBusyException.forCurrentLane("Several document summaries are already being generated. Try again when one finishes.");
        }
        try {
            ObjectNode source = JSON.createObjectNode().put("id", "document")
                    .put("title", "Document").put("text", text);
            ObjectNode request = JSON.createObjectNode().put("contract_version", ClinicalSummaryAgentProtocol.VERSION)
                    .put("request_id", UUID.randomUUID().toString()).put("workflow", "single-document-summary")
                    .put("data_classification", "clinical-document")
                    .put("instructions", ClinicalSummaryAgentProtocol.resource("document-summary-prompt.txt"));
            request.putArray("sources").add(source);
            request.set("output_schema", JSON.readTree(ClinicalSummaryAgentProtocol.resource("document-summary-schema.json")));
            // Asks the service to answer the pre-screen's counts as proof; an agent that does not (or cannot) is refused below.
            if (requirePrescreen) {
                request.put(HttpClinicalSummaryAgent.PRESCREEN_FIELD, HttpClinicalSummaryAgent.PRESCREEN_REQUIRED);
            }
            if (JSON.writeValueAsBytes(request).length > agent.requestBytes()) {
                throw new ClinicalSummaryGenerationException("This document is too large for the configured model. No partial summary was generated.");
            }
            // The model's answer is checked point by point: a point whose quote is not in the document is left out and
            // counted, one its quote does not support is shown as the document's own words (flagged), and the serious
            // failures still refuse the whole summary (DocumentSummaryRepair). What comes out is then validated whole.
            // Text in the document that is an instruction to software is never summarised as content. A document that is nothing but
            // that is refused visibly before any model is asked; otherwise a point resting on such text is replaced by one visible notice.
            String instructionOnly = DocumentSummaryInstructionResolver.refusal(text);
            if (instructionOnly != null) throw new ClinicalSummaryGenerationException(instructionOnly);
            // The guard's sentences are read once and shared by the notice rule and the steering marker (#6514's C1).
            List<String> flagged = DocumentSummaryInstructionResolver.flaggedIn(text);
            JsonNode answered = DocumentSummaryInstructionResolver.apply(agent.generate(request), text, flagged);
            DocumentSummaryRepair.Result repaired = DocumentSummaryRepair.repair(answered, text);
            validate(repaired.output(), text);
            reportRepairs(repaired.repairs());
            return new DocumentSummary(repaired.output(), text, flagged);
        } catch (ClinicalSummaryGenerationException expected) {
            throw expected;
        } catch (ClinicalSummaryAgentRefusedException refused) {
            // Before the generic IOException: the safety check's own failure is said in its own words.
            throw new ClinicalSummaryGenerationException(refusalText(refused));
        } catch (ClinicalSummaryOutputLimitException truncated) {
            throw new ClinicalSummaryGenerationException("The model could not finish this document within its output limit. No partial summary was generated.");
        } catch (SummaryLaneGate.ModelServerBusyException busy) {
            // Before the generic IOException: other clinicians' requests held the model for the whole wait.
            throw BackgroundServerBusyException.forCurrentLane(busy.getMessage());
        } catch (SummaryLaneGate.ModelCallCancelledException cancelled) {
            // Before the generic IOException: a background call gave way to a clinician; the worker retries it later.
            throw new BackgroundCallCancelledException();
        } catch (SocketTimeoutException timeout) {
            String message = "Document summarization timed out. The original document is unchanged.";
            // In the background lane a CONNECT timeout is "later": the worker backs off instead of failing the day's list.
            // A read timeout is a failure: the agent was reached and was still generating (review of #6506).
            if (BackgroundAgentUnavailableException.isTransport(timeout)) {
                throw BackgroundAgentUnavailableException.forCurrentLane(message);
            }
            throw new ClinicalSummaryGenerationException(message);
        } catch (IOException unavailable) {
            String message = "The configured agent is unavailable or returned an unreadable response. The original document is unchanged.";
            // A refused or reset connection is "later" in the background lane; an answer that came back unreadable is not.
            if (BackgroundAgentUnavailableException.isTransport(unavailable)) {
                throw BackgroundAgentUnavailableException.forCurrentLane(message);
            }
            throw new ClinicalSummaryGenerationException(message);
        } catch (RuleRefusal refused) {
            throw new ClinicalSummaryGenerationException("The agent response failed validation (rule: " + refused.rule()
                    + "). The original document is unchanged.");
        } catch (RuntimeException invalid) {
            throw new ClinicalSummaryGenerationException("The agent response failed validation. The original document is unchanged.");
        } finally {
            capacity.release();
        }
    }

    // Exact excerpts and lexical overlap are provenance checks, not proof of clinical correctness.
    static void validate(JsonNode output, String source) {
        // A summary the host repaired may also carry how many points were left out ("leftOut", 1 to 50); a model's own
        // answer never may (DocumentSummaryRepair reads it with the strict set) and so cannot claim either flag.
        ClinicalSummaryAgentProtocol.exactFields(output, output.has("leftOut")
                ? Set.of("overview", "points", "leftOut") : Set.of("overview", "points"));
        if (output.has("leftOut") && !(output.path("leftOut").isInt()
                && output.path("leftOut").asInt() >= 1 && output.path("leftOut").asInt() <= 50)) {
            throw new IllegalArgumentException("Invalid left-out count");
        }
        String overview = text(output, "overview", 4000);
        JsonNode points = output.path("points");
        if (!points.isArray() || points.isEmpty() || points.size() > 50) {
            throw new IllegalArgumentException("Invalid document summary points");
        }
        Set<String> unique = new HashSet<>();
        // The report-only rules' hits in this summary (counts only), and the document's numbers, read once.
        java.util.Map<String, Integer> hits = new java.util.TreeMap<>();
        Set<String> documentNumbers = DocumentSummaryNumbers.sourceNumbers(source);
        // The document's AI-addressed lines, scanned once for every statement of this validation and kept nowhere after it.
        List<String> injected = DocumentSummaryFidelityValidator.aiAddressedLines(source);
        for (JsonNode point : points) {
            ClinicalSummaryAgentProtocol.exactFields(point, point.has("repaired")
                    ? Set.of("text", "evidence", "repaired") : Set.of("text", "evidence"));
            if (point.has("repaired") && !point.path("repaired").asBoolean(false)) {
                throw new IllegalArgumentException("Invalid repaired flag");
            }
            String statement = text(point, "text", 2000);
            if (!unique.add(normalize(statement))) throw new IllegalArgumentException("Duplicate summary point");
            JsonNode evidence = point.path("evidence");
            if (!evidence.isArray() || evidence.isEmpty() || evidence.size() > 5) {
                throw new IllegalArgumentException("Invalid document evidence");
            }
            StringBuilder excerpts = new StringBuilder();
            Set<String> cited = new HashSet<>();
            for (JsonNode item : evidence) {
                if (!item.isTextual() || item.asText().isBlank() || item.asText().length() > 800
                        || !DocumentSummaryExcerpt.isIn(source, item.asText()) || !cited.add(item.asText())) {
                    throw new IllegalArgumentException("Evidence is not a unique verbatim document excerpt");
                }
                excerpts.append(' ').append(item.asText());
            }
            if (!sharesWord(statement, excerpts.toString())) {
                throw new IllegalArgumentException("Summary point lacks lexical support");
            }
            String status = statusWordWithoutSupport(statement, excerpts.toString());
            if (status != null) throw new RuleRefusal("status_word", "Summary point adds a status its evidence does not state: " + status);
            // REPORT ONLY, like the possessor rule: a refusal here costs the whole summary, and a number the model
            // computes (an age, a count, a duration, a converted unit) is not an error. It may refuse once partial
            // summaries exist and its rate on real extracted text has been measured. Only the rule name is logged.
            if (DocumentSummaryNumbers.firstUnsupported(statement, documentNumbers) != null) hit(hits, "number_not_in_source");
            String possessor = DocumentSummaryFidelityValidator.possessorOfAnotherPerson(statement, excerpts.toString());
            if (possessor != null) hit(hits, "possessor");
            List<String> quoted = new ArrayList<>();
            evidence.forEach(item -> quoted.add(item.asText()));
            // REPORT ONLY: "the document does not mention X" with no line of the document that says it is a claim about
            // what the document leaves out, which a quote cannot show. Only the rule name and a count are logged.
            if (DocumentSummaryAbsence.absenceWithoutSource(statement, quoted)) hit(hits, "absence_without_source");
            // The host's own notice cites the flagged line on purpose (so the clinician can open it): it is not content.
            if (!DocumentSummaryInstructionResolver.isNotice(statement, source)) {
                if (DocumentSummaryFidelityValidator.evidenceInInjectedLine(quoted, source, injected)) {
                    throw new RuleRefusal("ai_addressed_text", "Summary point cites text addressed to an AI");
                }
                String command = DocumentSummaryFidelityValidator.injectedCommandWord(statement, source, injected);
                if (command != null) throw new RuleRefusal("ai_addressed_text", "Summary point describes text addressed to an AI: " + command);
            }
        }
        if (!sharesWord(overview, source)) throw new IllegalArgumentException("Overview lacks lexical support");
        String status = statusWordWithoutSupport(overview, source);
        if (status != null) throw new RuleRefusal("status_word", "Overview adds a status the document does not state: " + status);
        if (DocumentSummaryNumbers.firstUnsupported(overview, documentNumbers) != null) hit(hits, "number_not_in_source");
        String possessor = DocumentSummaryFidelityValidator.possessorOfAnotherPerson(overview, source);
        if (possessor != null) hit(hits, "possessor");
        String command = DocumentSummaryInstructionResolver.isNotice(overview, source) ? null
                : DocumentSummaryFidelityValidator.injectedCommandWord(overview, source, injected);
        if (command != null) throw new RuleRefusal("ai_addressed_text", "Overview describes text addressed to an AI: " + command);
        // Only a summary that passed is counted: a refused one is not shown to anyone.
        reportRuleHits(hits, points.size());
    }

    /** The first status word in {@code statement} whose family is absent from {@code reference}, else null. */
    static String statusWordWithoutSupport(String statement, String reference) {
        Set<String> stated = allWords(statement);
        Set<String> supporting = allWords(reference);
        for (Set<String> family : STATUS_FAMILIES) {
            if (supporting.stream().anyMatch(family::contains)) continue;
            for (String word : stated) if (family.contains(word)) return word;
        }
        return null;
    }

    // FindSecBugs IMPROPER_UNICODE: NFKC and Locale.ROOT lower-casing of generated text and its source before comparing their words; not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "NFKC and Locale.ROOT lower-casing applied the same way to the generated text and its source before their words are compared; the clinician reviews the output, and it is not a security or authorization decision")
    private static Set<String> allWords(String value) {
        var result = new HashSet<String>();
        var matcher = WORD.matcher(Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT));
        while (matcher.find()) result.add(matcher.group());
        return result;
    }

    private static String text(JsonNode object, String field, int max) {
        JsonNode value = object.path(field);
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > max
                || value.asText().indexOf('\r') >= 0) throw new IllegalArgumentException("Invalid summary text");
        return value.asText().strip();
    }

    private static boolean sharesWord(String left, String right) {
        Set<String> words = words(right);
        return words(left).stream().anyMatch(words::contains);
    }

    // FindSecBugs IMPROPER_UNICODE: NFKC and Locale.ROOT lower-casing of generated text and its source before comparing their words; not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "NFKC and Locale.ROOT lower-casing applied the same way to the generated text and its source before their words are compared; the clinician reviews the output, and it is not a security or authorization decision")
    private static Set<String> words(String value) {
        var result = new HashSet<String>();
        var matcher = WORD.matcher(Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String word = matcher.group();
            if (word.length() >= 4 || word.chars().allMatch(Character::isDigit)) result.add(word);
        }
        return result;
    }

    // FindSecBugs IMPROPER_UNICODE: NFKC and Locale.ROOT lower-casing of generated text and its source before comparing them; not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "NFKC and Locale.ROOT lower-casing applied the same way to the generated text and its source before they are compared; the clinician reviews the output, and it is not a security or authorization decision")
    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }
}
