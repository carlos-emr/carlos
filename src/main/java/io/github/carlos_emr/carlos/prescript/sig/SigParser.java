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
package io.github.carlos_emr.carlos.prescript.sig;

import io.github.carlos_emr.carlos.prescript.sig.DoseParser.DoseResult;
import io.github.carlos_emr.carlos.prescript.sig.EyeSiteResolver.EyeDoseClause;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.DosingStep;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.IntermittentCourse;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.QuantityEligibility;
import io.github.carlos_emr.carlos.prescript.sig.ScheduleParser.DurationResult;
import io.github.carlos_emr.carlos.prescript.sig.ScheduleParser.ScheduleResult;
import io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.FractionText;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigScan.*;
import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Stateless top-level orchestrator for CARLOS prescription SIG parsing.
 *
 * <p>Reads the {@link SigText} normal form of the directions and coordinates {@link SigLexer},
 * {@link SigClauseSplitter}, {@link ScheduleParser}, {@link DoseParser}, {@link RouteResolver},
 * {@link EyeSiteResolver}, and {@link DispenseCalculator} to transform
 * free-text directions and an immutable {@link ProductContext} into an immutable {@link ParsedSig}
 * AST with zero mutation of prescription beans.
 *
 * <p>The administration text, its taper steps and their dosing clauses are derived once per parse,
 * as a {@link SigDocument}; no other stage asks the clause splitter where a step or clause ends.
 *
 * @since 2026-12-15
 */
public final class SigParser {

    /** Shared stateless default SIG parser instance. */
    public static final SigParser DEFAULT = new SigParser(
            SigLexer.DEFAULT,
            SigClauseSplitter.DEFAULT,
            EyeSiteResolver.DEFAULT,
            ScheduleParser.DEFAULT,
            DoseParser.DEFAULT,
            DoseConditionParser.DEFAULT,
            DailyLimitParser.DEFAULT,
            DispenseCountParser.DEFAULT,
            ResidualNumberValidator.DEFAULT);

    /** The course left where a dispensing schedule was set aside: {@code  for 5 days}. */
    private static final Pattern DISPENSED_COURSE = Pattern.compile("\\h++for\\h++\\d++(?:\\.\\d++)?+");

    private static final Pattern AS_NEEDED = Pattern.compile(
            "\\b(?:p\\.?r\\.?n|as\\s++(?:needed|required)|when\\s++needed)\\b", Pattern.CASE_INSENSITIVE);

    private final SigLexer lexer;
    private final SigClauseSplitter splitter;
    private final EyeSiteResolver eyeResolver;
    private final ScheduleParser scheduleParser;
    private final DoseParser doseParser;
    private final DoseConditionParser doseConditions;
    private final DailyLimitParser dailyLimits;
    private final DispenseCountParser dispenseCounts;
    private final ResidualNumberValidator residualNumbers;

    /**
     * Constructs a parser from its collaborating components.
     *
     * @param lexer          SigLexer lexer, which reads what each word of a document is
     * @param splitter       SigClauseSplitter clause splitter
     * @param eyeResolver    EyeSiteResolver ophthalmic site resolver
     * @param scheduleParser ScheduleParser schedule and duration parser
     * @param doseParser     DoseParser dose and strength-conversion parser
     * @param doseConditions DoseConditionParser holds, dose changes and thresholds
     * @param dailyLimits    DailyLimitParser written daily ceilings
     * @param dispenseCounts DispenseCountParser written dispensing counts
     * @param residualNumbers ResidualNumberValidator the numbers of the dosing clause no parser read
     * @throws NullPointerException when any component is {@code null}
     */
    public SigParser(SigLexer lexer, SigClauseSplitter splitter, EyeSiteResolver eyeResolver,
            ScheduleParser scheduleParser, DoseParser doseParser, DoseConditionParser doseConditions,
            DailyLimitParser dailyLimits, DispenseCountParser dispenseCounts, ResidualNumberValidator residualNumbers) {
        this.lexer = Objects.requireNonNull(lexer, "lexer");
        this.splitter = Objects.requireNonNull(splitter, "splitter");
        this.eyeResolver = Objects.requireNonNull(eyeResolver, "eyeResolver");
        this.scheduleParser = Objects.requireNonNull(scheduleParser, "scheduleParser");
        this.doseParser = Objects.requireNonNull(doseParser, "doseParser");
        this.doseConditions = Objects.requireNonNull(doseConditions, "doseConditions");
        this.dailyLimits = Objects.requireNonNull(dailyLimits, "dailyLimits");
        this.dispenseCounts = Objects.requireNonNull(dispenseCounts, "dispenseCounts");
        this.residualNumbers = Objects.requireNonNull(residualNumbers, "residualNumbers");
    }

    /**
     * Parses free-text prescription directions against {@code product} into an immutable {@link ParsedSig}.
     *
     * <p>Every stage reads the {@link SigText} normal form of the directions; the result's
     * {@code rawText} is the text as written. Directions above {@link SigText#MAX_LENGTH} are not
     * parsed: the result is {@link ParsedSig#unparsed}.
     *
     * @param rawText String raw prescription directions, possibly {@code null}
     * @param product ProductContext immutable product metadata, possibly {@code null}
     * @return ParsedSig immutable parse result
     */
    public ParsedSig parse(String rawText, ProductContext product) {
        ProductContext ctx = product == null ? ProductContext.EMPTY : product;
        SigText sigText = SigText.of(rawText);
        if (sigText.tooLong()) {
            return ParsedSig.unparsed(sigText.raw(), ctx.customNote());
        }
        return withRawText(parseNormalised(document(sigText, ctx, null), ctx), sigText.raw());
    }

    /**
     * The document {@link #parse} reads {@code rawText} as, for the package's tests of what the
     * lexer decides; {@code null} directions read as empty.
     */
    SigDocument documentOf(String rawText, ProductContext product) {
        return document(SigText.of(rawText), product == null ? ProductContext.EMPTY : product, null);
    }

    /**
     * Derives the text views of one parse once: the administration text, its tokens, its taper
     * steps with their dosing clauses, end markers, later-sentence doses and eye sites, the eye
     * context, and the classified clauses of the directions. This is the only place the clause
     * splitter is asked where a step, sentence or clause ends, and the only place the lexer reads
     * the document; every later stage reads the document. A taper step is parsed as its own document.
     *
     * <p>The lexer reads the administration text once, with written fractions as numbers, and
     * decides what each {@code ou}, {@code os}, {@code o.u.} and {@code o.s.} is. A French {@code ou}
     * ({@code 1 ou 2 comprimes}) is then written {@code or} in both views, and each step carries
     * the eye sites the lexer read in it, so the route, the eye context and the eye checks all read
     * one answer. A taper step is read with what the whole direction ({@code direction}) says of its
     * abbreviations: a step of an ophthalmic direction is read as on an eye product, and a step of a
     * direction that has eye wording or writes a site spelling is read as having it.
     *
     * <p>The sentences of each step take their words from one lexer pass over the whole text they
     * belong to ({@link #lexed}), never from a pass over a piece of it. Those texts are not always
     * the one the lexer read first: the steps' sentences are read in the administration text as
     * written (a French {@code ou} written {@code or}, fractions as written) and the single-step
     * reading's in {@link SigDocument#administration()}, each in the clause context. A text is read
     * again only when it or its context differs from a pass already made. In these texts a sentence
     * holds what reading it alone gives: a word the lexer reads by the rest of its input (an
     * {@code ou} or {@code os} beside an eye site on a blank form, an {@code ou} after a written
     * number on the line before) reads the same: the blank-form eye rule runs in the clause context
     * only when the first pass found no eye site and no capital "or" in the same words, so it turns
     * on the direction's site spelling alone, the same for a sentence as for the whole text; and
     * every French {@code ou} the first pass read is already written {@code or}. The clauses of the
     * directions, whose notes the first pass never read, are lexed clause by clause instead
     * ({@link #clauseTokens}).
     *
     * @param text      SigText the directions, or a taper step handed on as it was derived
     * @param product   ProductContext the product, whose form decides the eye context
     * @param direction SigDocument the document of the direction {@code text} is a taper step of, or
     *                  {@code null} when {@code text} is the whole direction
     * @return SigDocument the document of {@code text}
     */
    private SigDocument document(SigText text, ProductContext product, SigDocument direction) {
        String admin = splitter.administrationText(text.text());
        FractionText fractions = normalizeFractions(admin);
        LexContext lex = lexContext(admin, text.text(), product.drugForm(), direction);
        Map<Lexing, List<SigToken>> lexings = new HashMap<>();
        List<SigToken> tokens = lexed(lexings, fractions.text(), lex);
        LexContext clauses = clauseContext(lex, tokens);
        // Both views carry the lexer's one answer: a French "ou" is written "or", and the eye sites
        // are the lexer's, at their offsets in each view.
        StringBuilder administration = new StringBuilder(fractions.text());
        StringBuilder written = new StringBuilder(admin);
        List<SigToken> readingSites = new ArrayList<>();
        List<SigToken> writtenSites = new ArrayList<>();
        for (SigToken token : tokens) {
            int writtenStart = fractions.writtenOffset(token.start());
            if (isFrenchOr(token)) {
                writeOr(administration, token.start(), token.end());
                writeOr(written, writtenStart, writtenStart + token.length());
            } else if (token.kind() == SigToken.Kind.EYE_SITE) {
                readingSites.add(token);
                writtenSites.add(new SigToken(token.kind(), token.text(), token.normalized(),
                        writtenStart, writtenStart + token.length()));
            }
        }
        String writtenText = written.toString();
        List<SigToken> writtenWords = lexed(lexings, writtenText, clauses);
        List<String> segments = splitter.splitTaperSteps(writtenText);
        List<SigStep> steps = new ArrayList<>(segments.size());
        int segmentStart = 0;
        for (String segment : segments) {
            int segmentEnd = segmentStart + segment.length();
            steps.add(step(steps.size() + 1, segment, tokensWithin(writtenSites, segmentStart, segmentEnd),
                    tokensWithin(writtenWords, segmentStart, segmentEnd)));
            segmentStart = segmentEnd + taperJoinLength(writtenText, segmentEnd);
        }
        SigStep first = steps.get(0);
        SigStep writtenStep = segments.size() == 1
                ? withIndex(first, 0)
                : step(0, writtenText, splitter.dosingClause(writtenText), first.dosing(), writtenSites,
                        writtenWords);
        // Fractions are rewritten for the single-step reading only: the eye context, the schedule
        // questions and the taper reading have always read the text as written (see SigDocument).
        String administrationText = administration.toString();
        SigStep reading = administrationText.equals(writtenText) ? writtenStep
                : step(0, administrationText, readingSites, lexed(lexings, administrationText, clauses));
        boolean eyeContext = (direction != null && direction.eyeContext())
                || eyeResolver.isEyeDirection(writtenStep, steps, product.drugForm());
        // The clauses of a document read as an eye direction are read with eye evidence; decided here,
        // once, so a taper step never rebuilds the context from the whole text again.
        LexContext documentClauses = eyeContext ? lex.withEyeEvidence() : clauses;
        List<SigClause> sourceClauses = splitter.splitClauses(text.text(), clauseTokens(text.text(), documentClauses));
        return new SigDocument(text, administrationText, tokens, eyeContext, steps, writtenStep, reading,
                documentClauses, sourceClauses);
    }

    /**
     * The tokens of {@code text} read clause by clause: each span of
     * {@link SigClauseSplitter#clauseSpans(String)} lexed alone in {@code context}, its tokens' spans
     * counted from the start of {@code text}. The clauses of the directions are read this way, as
     * the base parser read them, because the lexer reads some words by what else stands in its input
     * (on a blank form an eye site anywhere makes every plain {@code ou} and {@code os} a site; a
     * written number on the line before can make a lower-case {@code ou} "or"), so a pass over the
     * whole directions would read a clause's words by what other clauses say. Each character is
     * read once, so this is one pass over the text, not one per step.
     */
    private List<SigToken> clauseTokens(String text, LexContext context) {
        List<SigToken> tokens = new ArrayList<>();
        for (SigClauseSplitter.ClauseSpan span : splitter.clauseSpans(text)) {
            int start = span.start();
            for (SigToken token : lexer.tokenize(text.substring(start, span.end()), context)) {
                tokens.add(new SigToken(token.kind(), token.text(), token.normalized(),
                        start + token.start(), start + token.end()));
            }
        }
        return tokens;
    }

    /** One lexer pass a document asks for: a text it holds, read in a context. */
    private record Lexing(String text, LexContext context) {}

    /**
     * The tokens of {@code text} read in {@code context}, read by the lexer only the first time
     * {@code lexings}, the passes of one document, is asked for that text in that context.
     */
    private List<SigToken> lexed(Map<Lexing, List<SigToken>> lexings, String text, LexContext context) {
        return lexings.computeIfAbsent(new Lexing(text, context),
                pass -> lexer.tokenize(pass.text(), pass.context()));
    }

    /**
     * What the lexer is told of a text it reads, each fact from the place the base parser had it:
     * <ul>
     *   <li>{@code eyeForm}: the product is an eye product, or {@code direction}, the direction a
     *       taper step belongs to, is read as an eye direction.</li>
     *   <li>{@code eyeWording}: {@code administration}, the text the lexer reads, has eye wording.
     *       Only this and {@code eyeForm} keep a capital {@code OU} between two amounts from being
     *       "or" ({@link LexContext#ophthalmic()}), as the base parser asked the administration
     *       text before it wrote the French alternatives.</li>
     *   <li>{@code eyeWordingElsewhere}: {@code whole}, the directions the administration text was
     *       taken from, has eye wording outside it ({@code Dispense 30 drops.}), or
     *       {@code direction} has eye wording anywhere. With the two above it makes a spelling an
     *       eye site, not a word ({@link LexContext#eyeEvidence()}): the base parser read every
     *       spelling as a route.</li>
     *   <li>{@code siteSpelling}: on a blank form, {@code whole} or {@code direction} writes a site
     *       spelling.</li>
     * </ul>
     * A taper step is read with what the whole direction says of its abbreviations.
     */
    private LexContext lexContext(String administration, String whole, String drugForm, SigDocument direction) {
        boolean blankForm = drugForm == null || drugForm.isBlank();
        LexContext inherited = direction == null ? LexContext.NONE : direction.clauseContext();
        boolean eyeWording = eyeResolver.hasEyeWording(administration);
        return new LexContext((direction != null && direction.eyeContext()) || eyeResolver.isEyeProduct(drugForm),
                eyeWording, blankForm,
                blankForm && (inherited.siteSpelling() || SigLexer.hasSiteSpelling(whole)),
                inherited.directionEyeWording() || (!eyeWording && eyeResolver.hasEyeWording(whole)));
    }

    /**
     * The lexing context the clauses of a document are read in: as on an eye product once the
     * abbreviations of the direction are eye sites, which is when it has eye evidence, or when its
     * tokens hold, on a blank form, an eye site or an {@code ou} that is not all lower case read as
     * {@code or}. The lexer then reads no eye abbreviation of the text as a word (see
     * {@link SigLexer#tokenize(String, LexContext)}), and a clause read alone keeps that reading:
     * every spelling a site, and only a lower-case {@code ou} between two amounts "or", as the base
     * lexer read every clause. Otherwise the clauses are read in the document's own context.
     */
    private static LexContext clauseContext(LexContext lex, List<SigToken> tokens) {
        if (lex.eyeEvidence()) {
            return lex.withEyeEvidence();
        }
        if (!lex.blankForm()) {
            return lex;
        }
        for (SigToken token : tokens) {
            if (token.kind() == SigToken.Kind.EYE_SITE || (token.kind() == SigToken.Kind.CONNECTOR
                    && token.length() == 2 && token.text().equalsIgnoreCase("ou") && !"ou".equals(token.text()))) {
                return lex.withEyeEvidence();
            }
        }
        return lex;
    }

    /** Whether the lexer read {@code token}, an {@code ou} or {@code os}, as the French "or". */
    private static boolean isFrenchOr(SigToken token) {
        return token.kind() == SigToken.Kind.CONNECTOR && "or".equals(token.normalized())
                && !"or".equals(token.lower());
    }

    /** Writes {@code or} over {@code [start, end)}, padded with spaces, so every offset is kept. */
    private static void writeOr(StringBuilder text, int start, int end) {
        for (int i = start; i < end; i++) {
            text.setCharAt(i, i == start ? 'o' : i == start + 1 ? 'r' : ' ');
        }
    }

    /** The length of the taper join ({@code then} or {@code followed by}) at {@code offset}, or {@code 0} at the end. */
    private static int taperJoinLength(String text, int offset) {
        if (offset >= text.length()) {
            return 0;
        }
        return text.regionMatches(true, offset, "then", 0, 4) ? 4 : "followed by".length();
    }

    /** The tokens of {@code tokens} inside {@code [start, end)}, with their spans counted from {@code start}. */
    private static List<SigToken> tokensWithin(List<SigToken> tokens, int start, int end) {
        List<SigToken> within = new ArrayList<>();
        for (SigToken token : tokens) {
            if (token.start() >= start && token.end() <= end) {
                within.add(new SigToken(token.kind(), token.text(), token.normalized(),
                        token.start() - start, token.end() - start));
            }
        }
        return within;
    }

    /**
     * The text a taper step after the first is parsed as: {@code segment}, the text of
     * {@code docStep} with its surrounding blanks and trailing commas set aside, with the method and
     * route it inherits ({@link EyeSiteResolver#inheritTaperContext}), or {@code null} when it cannot
     * inherit them. The step's dosing clause is the document's unless setting the blanks and commas
     * aside left a different text; its eye sites are the document's, counted from where
     * {@code segment} starts.
     */
    private String inheritTaperContext(SigStep docStep, String segment, String method, String route) {
        String dosing = segment.equals(docStep.text()) ? docStep.dosing() : splitter.dosingClause(segment);
        int start = docStep.text().indexOf(segment);
        return eyeResolver.inheritTaperContext(segment, dosing,
                tokensWithin(docStep.eyeSites(), start, start + segment.length()), method, route);
    }

    /**
     * The eye sites of {@code text}, a step text this parse composed (a taper step with the route
     * and method it inherits) rather than one a document holds: the lexer reads it as the step's own
     * document will.
     */
    private List<SigToken> eyeSitesOf(String text, ProductContext ctx, SigDocument parent) {
        List<SigToken> sites = new ArrayList<>();
        LexContext context = lexContext(splitter.administrationText(text), text, ctx.drugForm(), parent);
        for (SigToken token : lexer.tokenize(text, context)) {
            if (token.kind() == SigToken.Kind.EYE_SITE) {
                sites.add(token);
            }
        }
        return sites;
    }

    /**
     * Reads {@code text} as one step: its dosing clause, the eye-dose clause of its first taper
     * segment (the whole text when it holds no taper join), whether it only closes a course, and
     * where its first sentence ends when a later sentence adds a dose. {@code eyeSites} are the
     * lexer's eye sites of {@code text}; {@code words} are the tokens its sentences are read with.
     */
    private SigStep step(int index, String text, List<SigToken> eyeSites, List<SigToken> words) {
        String dosing = splitter.dosingClause(text);
        return step(index, text, dosing, firstSegmentDosing(text, dosing), eyeSites, words);
    }

    private SigStep step(int index, String text, String dosing, String firstSegmentDosing,
            List<SigToken> eyeSites, List<SigToken> words) {
        EyeDoseClause eyeDose = eyeResolver.eyeDoseClause(firstSegmentDosing, eyeSites);
        return new SigStep(index, text, dosing, eyeDose, splitter.isTaperEndMarker(text),
                splitter.laterDoseSentenceBreak(dosing, words), splitter.laterDoseSentenceBreak(eyeDose.text(), words),
                eyeSites);
    }

    /** The dosing clause of the first taper segment of {@code text}, whose own dosing clause is {@code dosing}. */
    private String firstSegmentDosing(String text, String dosing) {
        List<String> segments = splitter.splitTaperSteps(text);
        return segments.size() == 1 ? dosing : splitter.dosingClause(segments.get(0));
    }

    private static SigStep withIndex(SigStep step, int index) {
        return new SigStep(index, step.text(), step.dosing(), step.eyeDose(), step.endMarker(),
                step.doseSentenceBreak(), step.eyeDoseSentenceBreak(), step.eyeSites());
    }

    /**
     * Parses normalised directions once and answers every question a caller acts on from that one
     * reading: the result, its save blocker ({@link ParsedSig#saveBlocker()}) and its suggestion
     * multiplier ({@link ParsedSig#suggestionSites()}), so the three cannot disagree.
     */
    private ParsedSig parseNormalised(SigDocument doc, ProductContext ctx) {
        String written = doc.source().text();
        SigClarification scheduleClarification = scheduleClarification(doc);
        Reading reading = readInstructions(doc, ctx, scheduleClarification);
        ParsedSig parsed = reading.parsed();

        SigClarification blocker = saveBlocker(doc, scheduleClarification, reading);
        int sites = blocker != null || withholdsSuggestion(doc) ? 0 : parsed.suggestionSites();
        ParsedSig.Builder answered = parsed.toBuilder().saveBlocker(blocker).suggestionSites(sites);

        // A custom note keeps no quantity, so a count written in it has nothing to disagree with.
        if (!ctx.customNote() && parsed.suggestedQuantity() != null && parsed.suggestedQuantity() > 0) {
            String recordedUnit = ctx.hasQuantityUnit() ? ctx.unitName().strip() : null;
            if (dispenseCounts.conflicts(
                    written, BigDecimal.valueOf(parsed.suggestedQuantity()), recordedUnit)) {
                List<SigClarification> updated = new ArrayList<>(parsed.clarifications());
                updated.add(SigClarification.DISPENSING);
                answered.suggestedQuantity(0)
                        .eligibility(QuantityEligibility.CLARIFY_REQUIRED)
                        .clarifications(updated);
            }
        }
        ParsedSig result = answered.build();
        // R8: while a number in the dosing clause is unread, no quantity is suggested and the page
        // gets no multiplier to compute one. Nothing else changes, and a question already asked
        // (CLARIFY_REQUIRED) stays the stronger answer.
        if (!result.residualNumericTokens().isEmpty()) {
            return result.toBuilder()
                    .suggestedQuantity(null)
                    .eligibility(result.eligibility() == QuantityEligibility.CLARIFY_REQUIRED
                            ? QuantityEligibility.CLARIFY_REQUIRED : QuantityEligibility.MANUAL_ONLY)
                    .suggestionSites(0)
                    .build();
        }
        return result;
    }

    /**
     * Returns the question that must be answered before the directions are saved, read from the
     * parse of the whole directions: a schedule that needs clarification in any step; for an eye
     * direction, a course of two or more steps whose steps could not be read as a taper, or a
     * written course drop count with no written course total to agree with it.
     *
     * <p>Whether the directions may be saved depends on the directions and the drug form, not on
     * whether a quantity is offered: the taper reading and the written course total are kept
     * whether or not a typed dispense unit keeps the prescriber's own quantity.
     *
     * @param doc                   SigDocument the document of the whole directions
     * @param scheduleClarification SigClarification the first schedule question a dosing step asks, or {@code null}
     * @param reading               Reading the parse of {@code doc}
     * @return SigClarification the blocking question, or {@code null} when saving is not blocked
     */
    private SigClarification saveBlocker(SigDocument doc, SigClarification scheduleClarification, Reading reading) {
        if (scheduleClarification != null) {
            return scheduleClarification;
        }
        if (!doc.eyeContext()) {
            return null;
        }
        if (doc.hasMultipleDosingSteps()) {
            // Two or more steps are one course only when every step was readable as a taper step.
            return reading.taperRead() ? null : SigClarification.TAPER;
        }
        if (doc.written().eyeDose().courseCount() != null
                && writtenCourseTotal(reading.parsed()) == null) {
            return SigClarification.COURSE;
        }
        return null;
    }

    /**
     * Returns {@code true} when something written across the whole directions withholds a quantity
     * suggestion whatever the step reading gave: two or more dosing steps, a daily limit, a written
     * dispense count, or a schedule that is not the same every day.
     */
    private boolean withholdsSuggestion(SigDocument doc) {
        String written = doc.source().text();
        return doc.hasMultipleDosingSteps()
                || dailyLimits.hasLimit(written)
                || dispenseCounts.hasWrittenCount(written)
                || scheduleParser.hasNonUniformSuggestionMarker(doc.written().dosing());
    }

    /** Returns {@code parsed} with {@code rawText} as its raw text, so the result keeps the directions as written. */
    private static ParsedSig withRawText(ParsedSig parsed, String rawText) {
        if (parsed.rawText().equals(rawText)) {
            return parsed;
        }
        return parsed.toBuilder().rawText(rawText).build();
    }

    /**
     * Parses one taper step as its own document. The step's text was derived from normalised
     * directions and is read as it is, not normalised again.
     */
    private ParsedSig parseStep(String stepText, ProductContext ctx, SigDocument parent) {
        SigDocument doc = document(new SigText(stepText, stepText), ctx, parent);
        SigClarification clarification = doc.hasTaperJoin() ? scheduleClarification(doc) : null;
        return readInstructions(doc, ctx, clarification).parsed();
    }

    /**
     * The parse of one administration text, and whether its steps were readable as a taper
     * ({@code taperRead}) whether or not the taper was the result: a typed dispense unit keeps the
     * prescriber's own quantity, so a readable taper is not offered as one then.
     */
    private record Reading(ParsedSig parsed, boolean taperRead) {}

    /**
     * Parses {@code doc}: refused when a step's schedule needs clarification
     * ({@code scheduleClarification}, read only for directions with a taper join), else as a taper
     * (only without a typed dispense unit), a sequence of unit doses or a single step.
     */
    private Reading readInstructions(SigDocument doc, ProductContext ctx, SigClarification scheduleClarification) {
        String written = doc.source().text();
        boolean taperRead = false;
        if (doc.hasTaperJoin()) {
            if (scheduleClarification != null) {
                return new Reading(ParsedSig.refused(written, scheduleClarification, ctx.customNote()), false);
            }
            ParsedSig taper = readTaper(doc, ctx);
            taperRead = taper != null;
            if (taperRead && !ctx.hasQuantityUnit()) {
                return new Reading(taper, true);
            }
            if (!ctx.hasQuantityUnit() && doc.hasMultipleDosingSteps()) {
                ParsedSig unitDoses = parseUnitDoseSequence(doc, ctx);
                return new Reading(unitDoses != null
                        ? unitDoses : ParsedSig.refused(written, SigClarification.TAPER, ctx.customNote()), false);
            }
        }
        return new Reading(parseSingleStep(doc, ctx), taperRead);
    }

    /**
     * The total of the course a single-step parse read as written, whether or not it is offered as
     * a quantity: {@code null} when no course total was calculated or the step was refused.
     */
    private static ExactAmount writtenCourseTotal(ParsedSig step) {
        return step.steps().size() == 1 ? step.steps().get(0).writtenCourseTotal() : null;
    }

    /**
     * Reads a sequence in which a step states an amount in units or IU and no dose was read from
     * it: "10 units SC QHS x 7 days then 12 units SC QHS x 7 days", "Inject 10 units SC QHS x 1
     * week, then increase by 2 units every 3 days". The prescriber wrote every step, so the
     * sequence is not refused for a missing dose. As in OSCAR 19, it is saved as written with no
     * dose and no quantity, and the prescriber enters the quantity (see {@code DoseParser} on typed
     * units). The course is the sum of the steps when every step states one. A frequency is saved
     * only when every step reads that frequency; a sequence whose steps read different frequencies,
     * or none, is refused like any other taper. Call it only for a direction with two or more dosing
     * steps ({@code hasMultipleDosingSteps}).
     *
     * @return ParsedSig the reading without a dose, or {@code null} when no step is such a step or
     *         the steps do not share the frequency the whole directions read
     */
    private ParsedSig parseUnitDoseSequence(SigDocument doc, ProductContext ctx) {
        boolean eyeContext = doc.eyeContext();
        ProductContext stepCtx = stepContext(ctx);
        // The caller has established two or more dosing steps, so there is a step before any end marker.
        List<SigStep> segments = doc.dosingSteps();
        int segmentCount = segments.size();
        String firstMethod = "";
        String firstRoute = "";
        boolean unitDoseStep = false;
        List<String> stepFrequencies = new ArrayList<>(segmentCount);
        BigDecimal totalDays = BigDecimal.ZERO;
        for (int i = 0; i < segmentCount; i++) {
            SigStep docStep = segments.get(i);
            String segment = stripTrailingCommas(docStep.text());
            String stepText = i == 0 || segment.isEmpty()
                    ? segment : inheritTaperContext(docStep, segment, firstMethod, firstRoute);
            if (stepText == null || stepText.isEmpty()) {
                // An empty step, or one whose eye site cannot be inherited, stays refused.
                return null;
            }
            ParsedSig step = parseStep(stepText, stepCtx, doc);
            unitDoseStep |= step.maxDose().isZero() && UNIT_AMOUNT.matcher(stepText).find();
            stepFrequencies.add(step.frequencyCode());
            if (i == 0) {
                firstMethod = step.method();
                firstRoute = step.route();
            }
            totalDays = totalDays == null ? null : plusStepDays(totalDays, step);
        }
        if (!unitDoseStep) {
            return null;
        }
        ParsedSig whole = parseSingleStep(doc, ctx);
        if (whole.eligibility() == QuantityEligibility.CLARIFY_REQUIRED) {
            // The question the whole reading asks stays, but a step's amount in units is not a dose,
            // so no dose is kept from that reading either.
            return withoutDose(whole)
                    .eligibility(QuantityEligibility.CLARIFY_REQUIRED)
                    .build();
        }
        // One frequency is saved for the whole sequence only when every step reads it: a frequency
        // written in one step alone ("at bedtime, then 2 tabs OD") is not the course's.
        for (String stepFrequency : stepFrequencies) {
            if (!whole.frequencyCode().isEmpty() && !whole.frequencyCode().equalsIgnoreCase(stepFrequency)) {
                return null;
            }
        }
        boolean summed = totalDays != null;
        return withoutDose(whole)
                .duration(summed ? totalDays.stripTrailingZeros().toPlainString() : whole.duration())
                .durationUnit(summed ? "D" : whole.durationUnit())
                .durationSpecifiedByUser(summed || whole.durationSpecifiedByUser())
                .eligibility(QuantityEligibility.MANUAL_ONLY)
                .build();
    }

    /**
     * Returns a builder of {@code whole} with no steps, dose, course total or quantity, and neither
     * a reversed range nor a taper: the reading of a sequence whose amounts in units are not doses.
     */
    private static ParsedSig.Builder withoutDose(ParsedSig whole) {
        return whole.toBuilder()
                .steps(List.of())
                .minDose(ExactAmount.ZERO)
                .maxDose(ExactAmount.ZERO)
                .courseTotal(null)
                .suggestedQuantity(null)
                .reversedBounds(false)
                .tapered(false);
    }

    /**
     * Adds the step's written course in days, or returns {@code null} when it states none. A
     * duration a step reports as written has already been read as a number by the step's own parse.
     */
    private static BigDecimal plusStepDays(BigDecimal totalDays, ParsedSig step) {
        if (!step.durationSpecifiedByUser()) {
            return null;
        }
        return totalDays.add(new BigDecimal(step.duration())
                .multiply(BigDecimal.valueOf(DispenseCalculator.findNDays(step.durationUnit()))))
                .min(BigDecimal.valueOf(Integer.MAX_VALUE));
    }

    private static ProductContext stepContext(ProductContext ctx) {
        return new ProductContext(
                ctx.drugForm(), ctx.dosage(), ctx.unit(), ctx.unitName(), "0", "", ctx.customNote());
    }

    /**
     * Reads {@code doc} as one step, from its administration text with written fractions as
     * numbers ({@link SigDocument#reading()}): every span read here indexes that one string.
     */
    private ParsedSig parseSingleStep(SigDocument doc, ProductContext ctx) {
        String written = doc.source().text();
        boolean eyeContext = doc.eyeContext();
        SigStep reading = doc.reading();
        String instructions = reading.text();
        boolean prn = AS_NEEDED.matcher(reading.dosing()).find();

        ScheduleResult schedule = scheduleParser.readSchedule(reading, eyeContext);
        List<SigClarification> clarifications = new ArrayList<>();
        if (schedule.clarification() != null) {
            clarifications.add(schedule.clarification());
        }

        boolean separateDose = !eyeContext && scheduleParser.hasSeparateParenthesizedDose(reading, schedule, ctx);
        TextSpan frequency = separateDose ? null : schedule.frequencySpan();
        String frequencyCode = frequency == null ? "" : schedule.frequencyCode();
        int frequencyStart = frequency == null ? -1 : frequency.start();
        int frequencyEnd = frequency == null ? -1 : frequency.end();

        String dosing = splitter.dosingClause(instructions, Math.max(0, frequencyEnd));
        // A withheld schedule saves no frequency, but the dose is still read where it is written.
        TextSpan doseFrequency = separateDose ? null : schedule.doseFrequencySpan();
        DoseResult dose = doseParser.parse(instructions, dosing, schedule.doseRoute(),
                doseFrequency == null ? -1 : doseFrequency.start(), doseFrequency == null ? -1 : doseFrequency.end(),
                separateDose, ctx);

        int sites = eyeResolver.dispensingSites(reading.eyeDose(), eyeContext);
        // The step's schedule reading withholds a suggestion when it needs clarification, when a
        // schedule is written but none was read, or when a separate dose is written in parentheses.
        // An eye direction is answered by its save blocker instead (see saveBlocker).
        boolean scheduleWithholds = !eyeContext && (schedule.clarification() != null || separateDose
                || (schedule.frequencySpan() == null && hasSchedule(written)));
        int suggestionSites = scheduleWithholds ? 0 : sites;

        if (dose.reversedBounds()) {
            clarifications.add(SigClarification.REVERSED_BOUNDS);
            return ParsedSig.builder(written, ctx.customNote())
                    .minDose(dose.minDose())
                    .maxDose(dose.maxDose())
                    .suggestedQuantity(0)
                    .eligibility(QuantityEligibility.CLARIFY_REQUIRED)
                    .clarifications(clarifications)
                    .reversedBounds(true)
                    .suggestionSites(suggestionSites)
                    .build();
        }

        IntermittentCourse intermittent = schedule.intermittent();
        DurationResult dur = scheduleParser.readDuration(dosing, frequencyCode, frequencyStart, frequencyEnd, intermittent);
        ExactAmount dispensePerAdministration = dose.maxDose().times(sites);

        boolean unitNameUsed = ctx.hasQuantityUnit();
        boolean durationSpecified = new BigDecimal(dur.duration()).signum() != 0;
        String finalDuration = dur.duration();
        ExactAmount writtenCourseTotal = null;
        ExactAmount courseTotal = null;
        Integer suggestedQuantity = null;

        if (!durationSpecified) {
            finalDuration = "0";
        } else if (!dose.minDose().isZero() && !frequencyCode.isEmpty()
                && dailyLimits.within(written, dispensePerAdministration, frequencyCode)) {
            BigDecimal dosingDays = intermittent != null
                    ? intermittent.treatmentDays()
                    : new BigDecimal(finalDuration).multiply(BigDecimal.valueOf(DispenseCalculator.findNDays(dur.durationUnit())));
            writtenCourseTotal = DispenseCalculator.exactDispenseTotal(dispensePerAdministration, dosingDays, frequencyCode);
            // A typed dispense unit (bottle, box) keeps the prescriber's own quantity: the total of the
            // written course still checks a stated drop count below, but is never offered as a quantity.
            if (!unitNameUsed) {
                courseTotal = writtenCourseTotal;
                suggestedQuantity = courseTotal.ceilingUnits();
            }
        }

        String courseDropCount = eyeContext ? reading.eyeDose().courseCount() : null;
        if (eyeContext && courseDropCount != null && (writtenCourseTotal == null
                || ExactAmount.parse(courseDropCount).compareValueTo(writtenCourseTotal) != 0)) {
            return ParsedSig.refused(written, SigClarification.COURSE, ctx.customNote());
        }

        String finalRoute = resolveFinalRoute(schedule.route(), ctx.route());
        QuantityEligibility eligibility = !clarifications.isEmpty()
                ? QuantityEligibility.CLARIFY_REQUIRED
                : (suggestedQuantity != null && suggestedQuantity > 0
                        ? QuantityEligibility.CALCULABLE
                        : QuantityEligibility.MANUAL_ONLY);

        DosingStep step = new DosingStep(
                1, dose.minDose(), dose.maxDose(), dose.method(), finalRoute, frequencyCode,
                finalDuration, dur.durationUnit(), durationSpecified, prn, sites,
                courseTotal, intermittent, courseDropCount, writtenCourseTotal);

        return ParsedSig.builder(written, ctx.customNote())
                .steps(List.of(step))
                .minDose(dose.minDose())
                .maxDose(dose.maxDose())
                .method(dose.method())
                .route(finalRoute)
                .frequencyCode(frequencyCode)
                .duration(finalDuration)
                .durationUnit(dur.durationUnit())
                .durationSpecifiedByUser(durationSpecified)
                .prn(prn)
                .dispensingSites(sites)
                .courseTotal(courseTotal)
                .suggestedQuantity(suggestedQuantity)
                .eligibility(eligibility)
                .clarifications(clarifications)
                .residualNumericTokens(unreadNumbers(doc, dosing, readSpans(schedule, dur, dose, reading),
                        setAsideSpans(doc, dosing, dose)))
                .suggestionSites(suggestionSites)
                .build();
    }

    /**
     * The numbers of {@code dosing} no parser read ({@link ResidualNumberValidator}). A later
     * sentence of the clause that opens with a word and from which no dose, schedule or course was
     * read ({@code Hold breath for 10 seconds.}, {@code Max. 4 tabs/day, 1 tab at a time},
     * {@code Total: 1,000 tablets}) is a note about the course, not a part of the dose, and is set
     * aside as spaces of the same length first; an amount set aside in it as a ceiling or a count
     * does not make it a dose. The first sentence, and a later one that opens with a number, are
     * always read. The sentences are walked once and the read spans swept once with them.
     *
     * @param read     the spans a dose, a schedule or a course was read from
     * @param setAside the spans the parsers read and set aside: amounts that are not a dose, the
     *                 daily ceilings and the measurement condition
     */
    private List<SigToken> unreadNumbers(SigDocument doc, String dosing, List<TextSpan> read, List<TextSpan> setAside) {
        List<TextSpan> consumed = new ArrayList<>(read.size() + setAside.size());
        consumed.addAll(read);
        consumed.addAll(setAside);
        List<TextSpan> readSorted = new ArrayList<>(read.size());
        for (TextSpan span : read) {
            if (span != null) {
                readSorted.add(span);
            }
        }
        readSorted.sort(Comparator.comparingInt(TextSpan::start));
        StringBuilder examined = null;
        int length = dosing.length();
        int sentenceBreak = splitter.firstSentenceBreak(dosing, 0, length);
        int next = 0;
        while (sentenceBreak >= 0 && sentenceBreak < length) {
            int start = sentenceBreak + 1;
            int found = splitter.firstSentenceBreak(dosing, start, length);
            int end = found < 0 ? length : found;
            while (next < readSorted.size() && readSorted.get(next).end() <= start) {
                next++;
            }
            boolean readHere = next < readSorted.size() && readSorted.get(next).start() < end;
            int opening = start;
            while (opening < end && Character.isWhitespace(dosing.charAt(opening))) {
                opening++;
            }
            if (!readHere && opening < end && Character.isLetter(dosing.charAt(opening))) {
                if (examined == null) {
                    examined = new StringBuilder(dosing);
                }
                for (int i = start; i < end; i++) {
                    examined.setCharAt(i, ' ');
                }
            }
            sentenceBreak = found;
        }
        String examinedText = examined == null ? dosing : examined.toString();
        List<SigToken> unread = residualNumbers.unexplainedNumbers(doc, examinedText, consumed);
        if (!unread.isEmpty()) {
            TextSpan dispensed = dispensedCourse(doc, dosing);
            if (dispensed != null) {
                consumed.add(dispensed);
                unread = residualNumbers.unexplainedNumbers(doc, examinedText, consumed);
            }
        }
        return unread;
    }

    /**
     * {@code residual}, the unread numbers of a taper step, without those in the course a dispensing
     * schedule set aside in the direction was written for ({@link #dispensedCourse}), found in
     * {@code stepText} by its text: the step's administration text is the step as composed, so the
     * course is where that text holds it.
     */
    private static List<SigToken> outsideDispensedCourse(List<SigToken> residual, String stepText, String dispensedText) {
        if (dispensedText == null || residual.isEmpty()) {
            return residual;
        }
        int start = stepText.indexOf(dispensedText);
        if (start < 0) {
            return residual;
        }
        int end = start + dispensedText.length();
        List<SigToken> outside = new ArrayList<>(residual.size());
        for (SigToken token : residual) {
            if (token.start() < start || token.end() > end) {
                outside.add(token);
            }
        }
        return outside;
    }

    /**
     * The course a dispensing schedule was written for, when the administration text set the
     * schedule aside and kept the course ({@code (dispense 8 tablets for 5 days)} is read as
     * {@code (  for 5 days)}, {@link SigClauseSplitter#dispensedCourseStart}): part of the supply
     * note, not of the dose. Its offset is moved from the administration text as written to the
     * document's administration text, whose fractions are written as numbers. Asked only once a
     * number is otherwise left over.
     *
     * @return TextSpan the course in {@code dosing}, or {@code null} when there is none
     */
    private TextSpan dispensedCourse(SigDocument doc, String dosing) {
        String written = doc.source().text();
        int at = splitter.dispensedCourseStart(written);
        if (at < 0) {
            return null;
        }
        // The written step reads the administration text as written (a French "ou" is written "or",
        // the same length), so its fractions give the offsets of the document's administration text.
        FractionText fractions = normalizeFractions(doc.written().text());
        int start = -1;
        for (int i = 0; i <= fractions.text().length() && start < 0; i++) {
            if (fractions.writtenOffset(i) == at) {
                start = i;
            }
        }
        if (start < 0 || start >= dosing.length()) {
            return null;
        }
        Matcher course = DISPENSED_COURSE.matcher(dosing).region(start, dosing.length());
        return course.lookingAt() ? new TextSpan(start, course.end()) : null;
    }

    /**
     * The spans of the administration text a dose, a schedule or a course was read from in the
     * single-step reading: the frequency (saved, or the one the dose was read against), a frequency
     * range the schedule read and withheld, the course or intermittent cycle, the dose with the
     * strength or concentration it was read by, and the drop counts of the eye reading. Every span
     * indexes the document's administration text: the schedule spans index the step's schedule
     * clause, the course span {@code dosing}, the dose spans the administration text itself, and the
     * eye spans the eye-dose clause, all of which are prefixes of it. {@code null} spans are kept.
     */
    private static List<TextSpan> readSpans(ScheduleResult schedule, DurationResult duration, DoseResult dose,
            SigStep reading) {
        List<TextSpan> read = new ArrayList<>(dose.spans());
        read.add(schedule.frequencySpan());
        read.add(schedule.doseFrequencySpan());
        read.add(schedule.frequencyRangeSpan());
        read.add(duration.span());
        read.addAll(reading.eyeDose().spans());
        return read;
    }

    /**
     * The spans of the administration text the parsers read and set aside: every amount the dose
     * parser read as not a dose, every daily ceiling, and the measurement condition of
     * {@code dosing} with the threshold written after it. Same offsets as {@link #readSpans}.
     */
    private List<TextSpan> setAsideSpans(SigDocument doc, String dosing, DoseResult dose) {
        List<TextSpan> setAside = new ArrayList<>(dose.setAside());
        for (DailyLimitParser.DailyLimit limit : dailyLimits.limits(doc.administration())) {
            setAside.add(limit.span());
        }
        setAside.add(doseConditions.findMeasurementConditionWithThreshold(dosing));
        return setAside;
    }

    /**
     * Reads {@code doc} as a taper: every step states a dose, a frequency and a course whose total
     * was calculated. The reading does not depend on a typed dispense unit (each step's written
     * course total is summed); the caller offers it as the result only without one.
     *
     * @return ParsedSig the taper, or {@code null} when a step cannot be read as a taper step
     */
    private ParsedSig readTaper(SigDocument doc, ProductContext ctx) {
        String written = doc.source().text();
        boolean eyeContext = doc.eyeContext();
        List<SigStep> segments = doc.dosingSteps();
        int segmentCount = segments.size();
        if (segmentCount < 2 || doseConditions.findMeasurementCondition(doc.written().text()) != null) {
            return null;
        }
        ExactAmount courseTotal = ExactAmount.ZERO;
        BigDecimal totalDays = BigDecimal.ZERO;
        List<DosingStep> steps = new ArrayList<>(segmentCount);
        String firstMethod = "";
        String firstRoute = "";
        String inheritedRoute = "";
        boolean coursePrn = false;
        List<SigToken> residual = new ArrayList<>();
        ProductContext stepCtx = stepContext(ctx);
        // A dispensing schedule the direction's administration text set aside leaves its course in
        // the step that held it ("(dispense 8 tablets for 5 days)" is read as "(  for 5 days)"); the
        // step's own document never saw the schedule, so the course is found here, by its text.
        TextSpan dispensed = dispensedCourse(doc, doc.administration());
        String dispensedText = dispensed == null ? null : doc.administration().substring(dispensed.start(), dispensed.end());

        for (int i = 0; i < segmentCount; i++) {
            SigStep docStep = segments.get(i);
            String segment = stripTrailingCommas(docStep.text());
            if (segment.isEmpty()) {
                return null;
            }
            String stepText = i == 0 ? segment : inheritTaperContext(docStep, segment, firstMethod, inheritedRoute);
            if (stepText == null) {
                return null;
            }
            ParsedSig stepParsed = parseStep(stepText, stepCtx, doc);
            ExactAmount stepTotal = writtenCourseTotal(stepParsed);
            if (stepTotal == null || !stepParsed.durationSpecifiedByUser()
                    || stepParsed.frequencyCode().isEmpty() || stepParsed.maxDose().isZero()) {
                return null;
            }
            courseTotal = courseTotal.plus(stepTotal);
            BigDecimal stepDays = new BigDecimal(stepParsed.duration())
                    .multiply(BigDecimal.valueOf(DispenseCalculator.findNDays(stepParsed.durationUnit())));
            totalDays = totalDays.add(stepDays).min(BigDecimal.valueOf(Integer.MAX_VALUE));
            coursePrn |= stepParsed.prn();
            // Each step's unread numbers, as offsets in that step's own document.
            residual.addAll(outsideDispensedCourse(stepParsed.residualNumericTokens(), stepText, dispensedText));
            if (i == 0) {
                firstMethod = stepParsed.method();
                firstRoute = stepParsed.route();
            }
            if (i == 0 || eyeResolver.isEyeSite(inheritedRoute) || eyeResolver.isEyeSite(stepParsed.route())) {
                String stepDosing = splitter.dosingClause(stepText);
                EyeDoseClause stepEyeDose = eyeResolver.eyeDoseClause(firstSegmentDosing(stepText, stepDosing),
                        eyeSitesOf(stepText, stepCtx, doc));
                inheritedRoute = eyeResolver.dispensingSites(stepEyeDose, eyeContext) == 2
                        ? "each eye" : stepParsed.route();
            }
            DosingStep base = stepParsed.steps().get(0);
            steps.add(new DosingStep(
                    i + 1, base.minDose(), base.maxDose(), base.method(), base.route(),
                    base.frequencyCode(), base.duration(), base.durationUnit(), true,
                    base.prn(), base.dispensingSites(), base.courseTotal(), base.intermittent(), base.courseDropCount(),
                    base.writtenCourseTotal()));
        }

        DosingStep first = steps.get(0);
        int suggestedQty = courseTotal.ceilingUnits();
        return ParsedSig.builder(written, ctx.customNote())
                .steps(steps)
                .minDose(first.minDose())
                .maxDose(first.maxDose())
                .method(firstMethod)
                .route(firstRoute)
                .frequencyCode(first.frequencyCode())
                .duration(totalDays.stripTrailingZeros().toPlainString())
                .durationUnit("D")
                .durationSpecifiedByUser(true)
                .prn(coursePrn)
                .dispensingSites(first.dispensingSites())
                .courseTotal(courseTotal)
                .suggestedQuantity(suggestedQty)
                .eligibility(QuantityEligibility.CALCULABLE)
                .residualNumericTokens(residual)
                .tapered(true)
                .build();
    }

    /** Returns the first schedule question a step of {@code doc} asks, or {@code null}. */
    private SigClarification scheduleClarification(SigDocument doc) {
        for (SigStep step : doc.steps()) {
            SigClarification clarification = scheduleParser.readSchedule(step, doc.eyeContext()).clarification();
            if (clarification != null) {
                return clarification;
            }
        }
        return null;
    }

    private static String resolveFinalRoute(String parsedRoute, String existingRoute) {
        if (parsedRoute != null && !parsedRoute.isEmpty()) {
            return parsedRoute;
        }
        return "";
    }
}
