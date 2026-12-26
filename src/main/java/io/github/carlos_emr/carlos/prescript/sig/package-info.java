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
 * ({@code Take 1 tab PO BID x 7 days}) for a product into a
 * {@link io.github.carlos_emr.carlos.prescript.sig.ParsedSig}: dose, method, route, frequency, length, the dispensing
 * quantity or the reason there is none, and the question, if any, to answer before saving.
 *
 * <p>The quantity is right or it is not given. Every word of the directions has to be read as part of the dosing or
 * recognised as a remark; one word that is neither, or one contradiction, withholds the quantity, and the card says
 * why. Only after a complete direction, or after {@code for}, is an unknown word a remark by its place. The other
 * fields are filled as far as they are certain.
 *
 * <h2>The stages</h2>
 * {@link io.github.carlos_emr.carlos.prescript.sig.SigParser#parse} runs them in this order. Each works on the result
 * of the one before and never goes back to the text.
 * <ol>
 *   <li><b>Text.</b> {@code SigText} brings white space into one form. Directions over 8,000 characters are saved as
 *       written and not read.</li>
 *   <li><b>Tokens.</b> {@code SigLexer} splits the text into tokens and settles what each word is: it joins
 *       abbreviations ({@code b.i.d.}, {@code w/o}), reads French words as English ones ({@code FrenchWords}) and makes
 *       one number of every way a number is written ({@code WrittenNumbers}: {@code 1,000}, {@code one and a half},
 *       {@code 2 (two)}, {@code 250/50}). {@code ProductNames} takes the product's own name out,
 *       {@code CombinedStrengths} makes one strength of {@code 875 mg/125 mg}, and {@code MisspeltWords} reads dosing
 *       words that are one slip away from the right spelling.</li>
 *   <li><b>Phrases.</b> {@code SigPhraseParser} goes through the tokens once, from left to right. At each position
 *       {@code PhraseRuleTable} dispatches via precomputed {@code (Kind, word)} buckets to the first rule that knows
 *       the text into a {@code SigPhrase}: a dose, a schedule, a place, a length, a limit, a count for the pharmacy, a
 *       remark, or a doubt. The order of the rules in its two tables is part of the grammar. Rules are grouped by
 *       subject in the {@code *Rules} classes and share the readers ({@code SigReaders}, including
 *       {@code AsideAmountParser}, {@code NoteTimingParser}, and {@code NoteParser}), phrase ledger
 *       ({@code PhraseBuffer}), and scanner state ({@code ScanState}) through the {@code SigPhraseScan} facade.</li>
 *   <li><b>Steps.</b> {@code SigStepComposer} coordinates putting phrases together as a {@code SigReading} through
 *       {@code ComposerCursor}, {@code ComposerState}, {@code DoseMerger}, {@code ScheduleMerger}, and
 *       {@code CourseStepFinalizer}: the steps of a taper, what a later step takes over from an earlier one
 *       ({@code ImpliedPartResolver}), and which doses are one dose said twice ({@code RepeatedDoseResolver}).
 *       Schedule code formatting ({@code ScheduleCodes}) and schedule combination ({@code ScheduleCombiner}) keep
 *       {@code Schedule} focused on immutable value semantics. The product plays no part up to here, except that its
 *       form decides the meaning of a few words, such as {@code OD} and {@code os}.</li>
 *   <li><b>Answer.</b> {@code SigAnswerComposer} makes the {@code ParsedSig}: {@code ProductDoseResolver} turns an
 *       amount of drug into units of the product ({@code CombinationDoseResolver} for a product with several
 *       ingredients), {@code CourseCalculator} adds up the course in exact fractions,
 *       {@code MaximumDoseValidator} compares it with the written limits, {@code RouteResolver} and
 *       {@code QuestionResolver} choose the saved route and the question.</li>
 * </ol>
 * {@code SigDispense} (converting quantity to length from a saved frequency code directly via {@code ScheduleParser}
 * and {@code ScheduleCombiner}, single-step legacy quantity previews, and product/dispensing-unit helpers) and
 * {@code DispenseCountParser} (checking a written pharmacy count against a quantity) are called through {@code RxUtil}
 * alongside {@code SigParser}.
 *
 * <h2>Rules, each held by a test</h2>
 * <ol>
 *   <li><b>A word's class is decided in the lexer, the meaning of a phrase in one reader.</b> There is no regular
 *       expression in the package, and the package uses the JDK only.</li>
 *   <li><b>The classes form layers:</b> values, words, product, readers, rules, reading, answer. A class uses its own
 *       layer and those below it, and there is no cycle ({@code SigArchitectureUnitTest} holds the table).</li>
 *   <li><b>Doubt is a value.</b> A reader that sees something it cannot count records a {@code SigDoubt}. Nothing is
 *       skipped in silence, and no exception is used.</li>
 *   <li><b>A question that stops the save is the exception.</b> It is asked where 2026.08 asked one, and for eye
 *       directions that cannot be counted (issue #7223). Every other doubt shows its reason and lets the prescriber
 *       type the quantity.</li>
 *   <li><b>What can reasonably be read two ways has no quantity,</b> even where one reading is the usual one
 *       ({@code BID, 1 tab at bedtime}; {@code biweekly}). This is an owner decision for every direction.</li>
 *   <li><b>Reading takes time in proportion to the length of the text,</b> whatever it contains
 *       ({@code SigRobustnessUnitTest}).</li>
 *   <li><b>Answers are reviewed one by one.</b> The answer key under {@code src/test/resources/prescript/sig} has a
 *       row for each direction with its arithmetic, source and reviewer. An answer changes only together with its row.
 *       Where it differs from 2026.08, {@code docs/rx/sig-parser-behaviour-changes.md} lists it for clinical
 *       sign-off.</li>
 * </ol>
 *
 * <h2>To teach it new wording</h2>
 * {@code docs/sig-parser.md} has the steps. Add the direction to the answer key first. A new spelling of a known word
 * belongs in the reader that owns the word, a word that never changes a dose in {@code SigVocabulary} or
 * {@code ComplaintWords}, a new kind of phrase in a reader with a rule. Then compare every row of the key and of the
 * published texts: an answer that moved without intent shows there.
 *
 * <h2>Owner decisions</h2>
 * <ul>
 *   <li><b>D1.</b> Two routes in one direction ({@code SC or IM}): the first in the order of {@code RouteResolver} is
 *       saved, not the first written.</li>
 *   <li><b>D2.</b> A number that nothing explains withholds the quantity ({@code Take 1 tab 9 BID x 7 days}). This
 *       reverses the earlier decision to calculate with it.</li>
 *   <li><b>D3.</b> Directions of more than 8,000 characters are saved as written, without a quantity and without a
 *       question.</li>
 *   <li><b>D4.</b> A dose in units of insulin and the like has no quantity and leaves the dose fields empty until issue
 *       #7335 is settled, because later screens read a saved dose as a count of tablets.</li>
 *   <li><b>D5 (owner decision 5).</b> An amount of drug (such as {@code 500 mg}) on a product whose strength is not
 *       known on file or in its name withholds the quantity ({@code NoQuantityReason.STRENGTH_UNKNOWN}), unless the
 *       directions explicitly state the unit count ({@code 2 x 500 mg}) or the typed name carries a bare number
 *       ({@code Lipitor 20}). A known strength in mass cannot establish an equivalent dose in IU without verified
 *       ingredient information.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
package io.github.carlos_emr.carlos.prescript.sig;
