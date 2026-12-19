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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The absence filter (report only; the CARLOS summary-lessons plan, item 3), from myCarlos's
 * {@code is_absence_sentence}. A model fills space with sentences about what the document does NOT say ("The
 * document does not mention allergies.", "Le document ne précise pas la durée."). Such a sentence has no line of
 * its own to quote: a quote can show what the document says, not what it leaves out.
 *
 * <ul>
 * <li>{@link #isAbsenceSentence}: the statement says the document does not mention, state, list, give… something,
 * in English or French. It is about the DOCUMENT being silent: "The patient does not smoke." and "No known
 * allergies." are clinical statements, not absence sentences.</li>
 * <li>{@link #absenceWithoutSource}: such a sentence whose own evidence states no absence. When the quote carries
 * one ("No known allergies"), the document does say it, and nothing is flagged. In myCarlos the test is that the
 * model's quote is not in the document; in CARLOS the evidence is already an exact excerpt, so the question is
 * whether the excerpt itself says "no", "not", "none", "without", "aucun", "pas", "sans"…, which is the closest
 * test a quote allows.</li>
 * </ul>
 *
 * The host only REPORTS a hit (rule name {@code absence_without_source} and a count, never a word of the document
 * or the summary): it may drop such a point once partial summaries exist and its rate is measured. English and
 * French only; another language is never flagged, so a silence is not a verdict. Deliberately narrow, like the
 * other rules: it fires on phrases nothing but an absence claim produces.
 */
final class DocumentSummaryAbsence {
    private DocumentSummaryAbsence() {}

    /** The document, in the words a model uses for it. */
    private static final String SUBJECT = "(?:the\\s+)?(?:document|letter|report|note|notes|record|records|text|referral|file|summary|"
            + "discharge\\s+summary|source)";
    /** What a document may fail to do: say it. */
    private static final String VERB = "(?:mention|mentions|state|states|say|says|list|lists|give|gives|include|includes|specify|specifies|"
            + "provide|provides|describe|describes|explain|explains|document|documents|record|records|contain|contains|indicate|indicates|"
            + "report|reports|note|notes|address|addresses)";

    private static final List<Pattern> ABSENCE = List.of(
            // "The document does not mention/state/list ...", "doesn't", "did not", "has not"
            Pattern.compile("\\b" + SUBJECT + "\\s+(?:does\\s+not|doesn'?t|did\\s+not|didn'?t|do\\s+not|has\\s+not|hasn'?t|is\\s+not|isn'?t"
                    + "|fails\\s+to|failed\\s+to|never)\\s+" + VERB + "\\b"),
            // "The document says nothing about ...", "is silent on ..."
            Pattern.compile("\\b" + SUBJECT + "\\s+(?:says|states|gives|mentions|tells\\s+us)\\s+(?:nothing|no\\s+\\w+)\\b"),
            Pattern.compile("\\b" + SUBJECT + "\\s+is\\s+silent\\b"),
            // "No mention of ...", "There is no mention of ...", "Nothing is said about ...", "No information is given ..."
            // (Not "no record of" or "no information available": those are also what a note says about a patient.)
            Pattern.compile("\\b(?:there\\s+is\\s+|there\\s+was\\s+)?no\\s+(?:mention|statement|reference|information|details?)\\s+"
                    + "(?:of|about|on|regarding|is\\s+(?:given|provided|stated|specified))\\b"),
            Pattern.compile("\\bnothing\\s+(?:is|was)\\s+(?:said|stated|mentioned|recorded)\\s+(?:about|on|regarding)\\b"),
            Pattern.compile("\\bno\\s+(?:instructions?|information|details?)\\s+(?:is|are)\\s+(?:given|provided|stated|specified)\\b"),
            // French: "Le document ne mentionne pas ...", "ne précise pas", "n'indique pas", "ne dit rien"
            Pattern.compile("\\b(?:le\\s+|la\\s+|l')?(?:document|lettre|rapport|note|notes|dossier|texte|compte[- ]rendu|source)\\s+"
                    + "(?:ne\\s+|n')(?:mentionne|precise|specifie|indique|donne|dit|decrit|explique|contient|fournit|inclut|liste|rapporte|"
                    + "signale|note|fait)\\s*(?:pas|rien|aucun|aucune|mention)\\b"),
            // French: "aucune mention de/d'...", "pas de mention de", "il n'est pas fait mention de ...", "n'est pas mentionné/précisé"
            Pattern.compile("\\baucune\\s+(?:mention|indication|information|precision|reference)\\s+(?:de|d'|du|des|sur|quant)\\b"),
            Pattern.compile("\\bpas\\s+de\\s+(?:mention|precision|information|details?)\\s+(?:de|d'|du|des|sur|quant)\\b"),
            Pattern.compile("\\bil\\s+n'?est\\s+pas\\s+fait\\s+(?:mention|etat)\\s+(?:de|d'|du|des)\\b"),
            Pattern.compile("\\bn'?est\\s+(?:pas|nulle(?:ment)?)\\s+(?:mentionne|mentionnee|precise|precisee|indique|indiquee|specifie|specifiee|"
                    + "decrit|decrite|renseigne|renseignee)\\b"));

    /** Words that make an excerpt itself a statement of absence (a negation or "none"). */
    private static final Pattern NEGATION = Pattern.compile("\\b(?:no|not|none|never|nil|without|denies|denied|deny|negative|absent|absence|"
            + "nothing|neither|nor|cannot|isn'?t|doesn'?t|didn'?t|wasn'?t|aren'?t|haven'?t|hasn'?t|can'?t|won'?t|"
            + "aucun|aucune|pas|sans|jamais|nie|nul|nulle|rien|absente|negatif|ni|"
            // Charting shorthand that states a negative finding: no known (drug) allergies, within normal limits,
            // "rien a signaler" (RAS). Counted so the measured rate is not inflated by sourced negatives.
            + "nkda|nka|wnl|ras)\\b");

    /** Lower-case, accents and typographic apostrophes folded, white space collapsed. */
    // IMPROPER_UNICODE: text folding for comparing clinical wording, not a security or authorization decision
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "text folding for comparing clinical wording, not a security or authorization decision")
    private static String fold(String value) {
        String lowered = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replace('’', '\'').replace('‘', '\'').replace('`', '\'');
        String stripped = Normalizer.normalize(lowered, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return stripped.replaceAll("\\s+", " ").strip();
    }

    /** Whether {@code statement} says the document does not mention, state or give something (English or French). */
    static boolean isAbsenceSentence(String statement) {
        String text = fold(statement);
        for (Pattern pattern : ABSENCE) {
            if (pattern.matcher(text).find()) return true;
        }
        return false;
    }

    /**
     * Whether {@code statement} is an absence sentence and none of its {@code excerpts} states an absence itself.
     * An excerpt with a negation ("No known allergies.") is the document saying it, so nothing is flagged.
     */
    static boolean absenceWithoutSource(String statement, List<String> excerpts) {
        if (!isAbsenceSentence(statement)) return false;
        for (String excerpt : excerpts) {
            if (NEGATION.matcher(fold(excerpt)).find()) return false;
        }
        return true;
    }
}
