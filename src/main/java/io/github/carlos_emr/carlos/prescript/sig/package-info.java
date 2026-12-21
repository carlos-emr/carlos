/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
/**
 * The prescription-directions (SIG) parser: reads the free-text directions of a prescription
 * ({@code Take 1 tab PO BID x 7 days}) with the product's form, strength and units into an
 * immutable {@link io.github.carlos_emr.carlos.prescript.sig.ParsedSig}: dose, method, route,
 * frequency, course, the eye sites a dose is for, the suggested quantity, and the question, if
 * any, the prescriber must answer before saving. {@code RxUtil} is the only caller outside the
 * package; the package imports only {@code java.*}.
 *
 * <h2>The pipeline</h2>
 * {@link io.github.carlos_emr.carlos.prescript.sig.SigParser#parse} runs these stages in order:
 * <ol>
 *   <li><b>Normalise and bound.</b> {@link io.github.carlos_emr.carlos.prescript.sig.SigText}
 *       collapses whitespace runs and line ends, so pasted text with long blank runs reads like the
 *       tidy text. Directions longer than
 *       {@link io.github.carlos_emr.carlos.prescript.sig.SigText#MAX_LENGTH} characters after that
 *       are not parsed: they are saved as written, with no quantity and no save question.</li>
 *   <li><b>Administration text.</b>
 *       {@link io.github.carlos_emr.carlos.prescript.sig.SigClauseSplitter#administrationText} sets
 *       aside a leading monitoring, follow-up or supply note, closed monitoring asides, test-supply
 *       use and an inline dispensing schedule.</li>
 *   <li><b>Words.</b> {@link io.github.carlos_emr.carlos.prescript.sig.SigLexer} reads what each
 *       word is (a number, a unit, a route code, an eye site, the French "or", a plain word), told
 *       what is known of the direction and product by a
 *       {@link io.github.carlos_emr.carlos.prescript.sig.LexContext}.</li>
 *   <li><b>Steps, clauses and sentences.</b>
 *       {@link io.github.carlos_emr.carlos.prescript.sig.SigClauseSplitter} splits the
 *       administration text into taper steps ({@code then}, {@code followed by}), takes each step's
 *       dosing clause, and finds where a sentence ends and whether a later sentence adds a dose. The
 *       answers are kept in a {@link io.github.carlos_emr.carlos.prescript.sig.SigDocument} and its
 *       {@link io.github.carlos_emr.carlos.prescript.sig.SigStep}s, built once per parse by
 *       {@code SigParser}; each step of a taper is then parsed as a document of its own.</li>
 *   <li><b>Clause readers.</b> {@link io.github.carlos_emr.carlos.prescript.sig.EyeSiteResolver}
 *       decides whether the direction is an eye direction and how many eye sites a dose is for;
 *       {@link io.github.carlos_emr.carlos.prescript.sig.ScheduleParser} reads the frequency, an
 *       intermittent course and the duration, and the route through
 *       {@link io.github.carlos_emr.carlos.prescript.sig.RouteResolver};
 *       {@link io.github.carlos_emr.carlos.prescript.sig.DoseParser} reads the dose and method,
 *       converting a mass dose by the strength;
 *       {@link io.github.carlos_emr.carlos.prescript.sig.DoseConditionParser},
 *       {@link io.github.carlos_emr.carlos.prescript.sig.DailyLimitParser} and
 *       {@link io.github.carlos_emr.carlos.prescript.sig.DispenseCountParser} find holds and dose
 *       changes, daily ceilings and written dispense counts. {@code ScheduleParser} (frequency,
 *       range of frequencies, course and cycle), {@code DoseParser} (the amounts that decided the
 *       dose), {@code DoseConditionParser} (measurement conditions and additional doses),
 *       {@code DailyLimitParser} (each ceiling) and {@code EyeSiteResolver} (a course drop count)
 *       report where they read it as a
 *       {@link io.github.carlos_emr.carlos.prescript.sig.TextSpan}; {@code RouteResolver} and
 *       {@code DispenseCountParser} report no span.</li>
 *   <li><b>Arithmetic.</b> {@link io.github.carlos_emr.carlos.prescript.sig.DispenseCalculator}
 *       turns dose, frequency, course and sites into a course total, exactly
 *       ({@link io.github.carlos_emr.carlos.prescript.sig.ExactAmount}).</li>
 *   <li><b>Result.</b> {@code SigParser} builds the {@code ParsedSig} through its builder, with
 *       the save question ({@code saveBlocker}, a
 *       {@link io.github.carlos_emr.carlos.prescript.sig.SigClarification}) and the suggestion
 *       multiplier ({@code suggestionSites}) answered from the same parse.</li>
 * </ol>
 * Regular expressions remain, as phrase grammar inside the class that owns them; word lists and
 * the pattern fragments two classes share are declared once, in {@code SigVocabulary}.
 *
 * <h2>Rules, each held by a test</h2>
 * <ol>
 *   <li><b>R1. Outputs change only on purpose.</b> {@code SigPinnedOutputUnitTest} (in
 *       {@code prescript.util}) pins the answers {@code RxUtil} gives on a fixed input set by
 *       digest. Every input whose answers differ from the 2026.08 base parser is claimed by a rule of
 *       the behaviour ledger, {@code docs/rx/sig-parser-behaviour-changes.md}, which
 *       {@code scripts/rx/sig-base-diff.py --check} verifies. A change that alters an answer on
 *       purpose regenerates the digests ({@code -Dcarlos.sig.writePinned=true}), dumps the outputs
 *       ({@code -Dcarlos.sig.dumpTo=<file>}) and regenerates the ledger with
 *       {@code sig-base-diff.py --write}, in the same change, with a ledger rule that explains it.</li>
 *   <li><b>R2. Input is normalised and bounded before any scan.</b> {@code SigTextUnitTest};
 *       the time budgets at the bound and for long whitespace runs in
 *       {@code RxUtilComprehensiveParserUnitTest.WhitespaceRunsAndLengthBound}.</li>
 *   <li><b>R3. What a word is, is decided in {@code SigLexer}.</b> Whether {@code ou},
 *       {@code os}, {@code o.u.} or {@code o.s.} is an eye site, the French "or" or a plain word is
 *       read once by the lexer, and both text views of a document carry that one answer.
 *       {@code SigArchitectureUnitTest.shouldDecideEyeAbbreviations_inSigLexerOnly} and
 *       {@code shouldReadEveryEyeAbbreviation_asASiteOrOrInAnEyeContext}. Two readings, both
 *       inherited from the base parser, ask the question again of a token the lexer already read as
 *       an eye site. The route reading takes an {@code ou} that stands between two amounts only once
 *       round brackets are blanked ({@code 1/2 ou (28)}) as "or"
 *       ({@link io.github.carlos_emr.carlos.prescript.sig.SigLexer#isFrenchOrInRouteText}, asked by
 *       {@code ScheduleParser}); and the blank-form eye check asks the same of the text with the
 *       oral route wording ({@code per os}, {@code p.o.}) set aside, so {@code 1 OU per os 2 BID}
 *       does not make the direction an eye direction ({@code EyeSiteResolver.hasCapitalSite}). The
 *       rule both apply is the lexer's; only the text it is asked of differs.</li>
 *   <li><b>R4. Where a sentence, step or clause ends is decided in
 *       {@code SigClauseSplitter}.</b> There is one sentence rule,
 *       {@link io.github.carlos_emr.carlos.prescript.sig.SigClauseSplitter#firstSentenceBreak}, and
 *       only {@code SigClauseSplitter} names its parts
 *       ({@code shouldNameTheSentenceRule_inSigClauseSplitterOnly}). Only {@code SigParser} asks the
 *       splitter where a step or clause ends, at the methods
 *       {@code shouldSegmentOncePerDocument_inSigParserOnly} lists. A sentence is not lexed again: it
 *       takes its words from the document's lexer passes and holds the kinds, texts and spans that
 *       lexing it alone would give. A document is lexed a small fixed number of times (the
 *       administration text, then the text as written and the single-step reading where they
 *       differ, each once per context), and every place the package lexes is pinned, with its count,
 *       by {@code shouldLexOnlyAtThePinnedSites_forEveryPackageSource}.</li>
 *   <li><b>R5. Every answer a caller acts on is a field of {@code ParsedSig}.</b> Within one
 *       parse the save question and the suggestion multiplier are read from the same reading, so
 *       they cannot disagree with it. The guarantee is held by
 *       {@code ParsedSigInvariantUnitTest.shouldOfferNoSuggestion_whileSavingIsBlocked}, which parses
 *       every pinned input and checks that no suggestion is offered while saving is blocked and that
 *       the question {@code RxUtil} shows is that parse's save blocker;
 *       {@code shouldSuggestAQuantity_onlyWithDoseFrequencyAndCourse} checks that a quantity comes
 *       only with a dose, a frequency and a course.
 *       {@code shouldAnswerEveryFacadeQuestionFromParse_forSigParser} only checks that
 *       {@code SigParser} has no method named for either question outside {@code parse}.
 *       <p>"One parse" holds per question, not per save: {@code RxUtil} parses once for each
 *       question it answers, each with its own product context.
 *       {@code instrucParser}, which sets the saved dose, method, route, frequency, course and
 *       quantity, parses the directions as written against the full product context (form,
 *       strength, units, dispense unit, quantity, route and custom-note flag).
 *       {@code eyeDirectionClarification} (the save question) parses the directions against the
 *       form alone, and {@code quantitySuggestionSites} parses the trimmed directions against the
 *       form alone. The saved fields and the save question can therefore come from different
 *       readings of the same directions; a mass dose, for one, is converted by the strength only in
 *       the full reading. A reading's save question depends only on the directions, the form and the
 *       strength ({@code ParsedSigInvariantUnitTest}), so the full reading's question and the one
 *       shown differ only where the strength changes it: on 2 of the 40,388 pinned inputs, both tapers
 *       with a step in {@code mcg}, the full reading asks for every step's dose (that question is
 *       saved with the policy violations) while the form-only save question asks nothing.</li>
 *   <li><b>R6. No {@code Pattern}, {@code Matcher} or {@code MatchResult} crosses a class
 *       boundary, and results are built by the builder.</b> Parsers hand each other
 *       {@code TextSpan}s and typed records: {@code shouldKeepRegexTypesInsideEachClass_forEveryNonPrivateMember},
 *       {@code shouldKeepPatternFieldsPrivate_outsideSigVocabulary},
 *       {@code shouldBuildResultsThroughTheBuilder_forEverySource}.</li>
 *   <li><b>R7. One class, one concept, and no dependency cycle.</b> Each parser holds only the
 *       collaborators a fixed table allows, and the table has no cycle
 *       ({@code shouldHoldOnlyAllowedCollaborators_forEveryParserClass}); each word list is declared
 *       once ({@code shouldDeclareEachWordListOnce_inSigVocabulary}); the calculator scans no text
 *       ({@code shouldKeepArithmeticFreeOfTextScanning_inDispenseCalculator}); the package imports
 *       only the JDK ({@code shouldImportOnlyTheJdk_forEveryPackageSource}).</li>
 * </ol>
 * The architecture tests are in {@code SigArchitectureUnitTest} unless another class is named.
 *
 * <h2>Known limit: a number no parser read</h2>
 * Nothing checks that every number in the dosing clause was read by some parser. In
 * {@code Take 1 tab 9 BID x 7 days} the dose read is {@code 9}, no parser reads the {@code 1}
 * before {@code tab}, and 126 tablets are suggested. A check that withheld the suggestion in
 * that case was built and measured, and removed under owner decision D2: it withheld quantities on
 * directions the parsers read correctly and still missed second doses written in later sentences.
 * The parsers' own spans, which such a check would need, are kept.
 *
 * <h2>Owner decisions</h2>
 * <ul>
 *   <li><b>D1.</b> Two routes written in one step ({@code SC or IM}): the route saved is the
 *       first in the base parser's priority order ({@code IM}), not the first written.</li>
 *   <li><b>D2.</b> A number in the dosing clause that no parser read does not withhold the
 *       suggestion (see the known limit above).</li>
 *   <li><b>D3.</b> Directions longer than {@code SigText.MAX_LENGTH} (8,000 characters) are saved
 *       as written, nothing in them is parsed, and the save is not blocked.</li>
 *   <li><b>D4.</b> An amount in units or IU with no {@code Take}, {@code Apply} or
 *       {@code Rub well in} before it is not read as the dose: unchanged here, and pending
 *       issue #7335.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
package io.github.carlos_emr.carlos.prescript.sig;
