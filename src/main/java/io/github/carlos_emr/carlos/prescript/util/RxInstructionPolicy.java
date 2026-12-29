/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.utility.AsciiStrings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validates prescription instruction text for prohibited abbreviations
 * based on configurable hospital policies.
 *
 * <p>Currently implements the St. Joseph's Healthcare Hamilton policy,
 * which enforces the ISMP "Do Not Use" abbreviation list to prevent
 * medication errors from misread shorthand notations.</p>
 *
 * <p>All regex patterns are pre-compiled as class-level constants to avoid
 * repeated compilation overhead and to eliminate polynomial-complexity
 * backtracking (ReDoS) vulnerabilities that existed in the original
 * per-invocation pattern compilation approach.</p>
 *
 * <h3>Boundary strategy</h3>
 * <ul>
 *   <li>{@code (?:^|\s)} is the common leading boundary, ensuring the
 *       abbreviation is preceded by whitespace or appears at the start of
 *       the string.</li>
 *   <li>Trailing matching varies by abbreviation form: {@code (?=[\s/,;:]|$)}
 *       is used for dot-terminated abbreviations (e.g. {@code I.U.}, {@code C.C.})
 *       where the token may be followed by punctuation such as {@code /mL} or
 *       {@code ,}; {@code (?=\s|$)} is used for optional-dot abbreviations;
 *       {@code \b} is used for letter-ending tokens where a word boundary
 *       works correctly.</li>
 *   <li>Some symbol-based patterns ({@code µg}, {@code <}, {@code >},
 *       {@code @}) intentionally omit explicit boundary assertions when
 *       they must match adjacent punctuation or symbols.</li>
 *   <li>{@code \b\d+} prefix handles number-adjacent forms like "100I.U."
 *       or "5CC".</li>
 * </ul>
 *
 * @since 2006 (OSCAR McMaster)
 */
public class RxInstructionPolicy {

    /* -- Pre-compiled pattern arrays for each prohibited abbreviation -- */

    /** U (units) — misread as '0', causing 10× overdose. */
    private static final Pattern[] PATTERNS_U = compile(
            "(?:^|\\s)(?i)U\\b",
            "\\b\\d++(?i)U\\b"
    );

    /** I.U. (international units) — misread as 'IV', causing route error. */
    private static final Pattern[] PATTERNS_IU = compile(
            "(?:^|\\s)(?i)I\\.U\\.(?=[\\s/,;:]|$)",
            "\\b\\d++(?i)I\\.U\\.(?=[\\s/,;:]|$)"
    );

    /** S.C. (subcutaneous, with dots) — confused with SL (sublingual). */
    private static final Pattern[] PATTERNS_SC_DOT = compile(
            "(?:^|\\s)(?i)S\\.C\\.(?=[\\s/,;:]|$)"
    );

    /** SC (subcutaneous, no dots) — confused with SL (sublingual). */
    private static final Pattern[] PATTERNS_SC = compile(
            "(?:^|\\s)(?i)SC\\b"
    );

    /** CC (cubic centimeters) — should use ml/mL. */
    private static final Pattern[] PATTERNS_CC = compile(
            "(?:^|\\s)(?i)CC\\b",
            "\\b\\d++(?i)CC\\b"
    );

    /** C.C. (cubic centimeters, with dots) — should use ml/mL. */
    private static final Pattern[] PATTERNS_CC_DOT = compile(
            "(?:^|\\s)(?i)C\\.C\\.(?=[\\s/,;:]|$)",
            "\\b\\d++(?i)C\\.C\\.(?=[\\s/,;:]|$)"
    );

    /** µg / μg (microgram symbol, U+00B5 micro sign or U+03BC Greek mu) — misread as mg, causing 1000× overdose. */
    private static final Pattern[] PATTERNS_UG = compile("[\\u00B5\\u03BC][gG]");

    /** Greater-than symbol — misread as a digit on handwritten prescriptions. */
    private static final Pattern[] PATTERNS_GT = compile(">");

    /** Less-than symbol — misread as a digit on handwritten prescriptions. */
    private static final Pattern[] PATTERNS_LT = compile("<");

    /** At symbol — ambiguous in prescription context. */
    private static final Pattern[] PATTERNS_AT = compile("@");

    /** A.S. (auris sinistra, left ear) — easily confused with A.D./A.U. */
    private static final Pattern[] PATTERNS_AS = compile(
            "(?:^|\\s)(?i)(?:A\\.S\\.?|A\\.?S\\.)(?=\\s|$)"
    );

    /** A.D. (auris dextra, right ear) — easily confused with A.S./A.U. */
    private static final Pattern[] PATTERNS_AD = compile(
            "(?:^|\\s)(?i)A\\.?D\\.?(?=\\s|$)"
    );

    /** A.U. (auris uterque, both ears) — easily confused with A.S./A.D. */
    private static final Pattern[] PATTERNS_AU = compile(
            "(?:^|\\s)(?i)A\\.?U\\.?(?=\\s|$)"
    );

    /** Capture the whole integer, including thousands separators, so 1,000.0 never suggests 000. */
    private static final Pattern TRAILING_ZERO = Pattern.compile("(?<![.,])\\b(\\d++(?:,\\d{3})*+)\\.0\\b(?!\\.\\d)");

    /** A decimal at the start of the instructions or after whitespace, excluding the whitespace itself. */
    private static final Pattern LEADING_DECIMAL = Pattern.compile("(?<!\\S)\\.\\d++(?!\\.\\d)");

    /** O.S. (oculus sinister, left eye) — easily confused with O.D./O.U. */
    private static final Pattern[] PATTERNS_OS = compile(
            "(?:^|\\s)(?i)O\\.?S\\.?(?=\\s|$)"
    );

    /** O.D. / o.d. (right eye or once daily) — ambiguous between route and frequency. */
    private static final Pattern[] PATTERNS_OD = compile(
            "(?:^|\\s)[Oo]\\.?[Dd]\\.?(?=\\s|$)"
    );

    /** O.U. (oculus uterque, both eyes) — easily confused with O.S./O.D. */
    private static final Pattern[] PATTERNS_OU = compile(
            "(?:^|\\s)(?i)O\\.?U\\.?(?=\\s|$)"
    );

    /** q.o.d. (every other day) — misread as q.d. (daily), causing 2× dose. */
    private static final Pattern[] PATTERNS_QOD = compile(
            "(?:^|\\s)(?i)q\\.?o\\.?d\\.?(?=\\s|$)"
    );

    /** q.d. (daily) — should spell out 'daily'. */
    private static final Pattern[] PATTERNS_QD = compile(
            "(?:^|\\s)(?i)q\\.?d\\.?(?=\\s|$)"
    );

    /**
     * Compiles one or more regex strings into an array of {@link Pattern} objects.
     *
     * @param regexes one or more regex strings to compile
     * @return array of compiled patterns
     */
    private static Pattern[] compile(String... regexes) {
        Pattern[] patterns = new Pattern[regexes.length];
        for (int i = 0; i < regexes.length; i++) {
            patterns[i] = Pattern.compile(regexes[i]);
        }
        return patterns;
    }

    /**
     * Validates prescription instruction text against configured policies.
     *
     * <p>Reads the {@code prescript.policy} property, or the older {@code rx.policy} ({@link RxSettings}).
     * If the value contains "stjoes" (comma-separated), the St. Joseph's
     * ISMP "Do Not Use" abbreviation policy is applied.</p>
     *
     * @param instr the prescription instruction text to validate
     * @return a list of policy violation messages (empty if no violations)
     */
    public static List<String> checkInstructions(String instr) {
        return checkInstructions(instr, (Locale) null);
    }

    /**
     * Validates prescription instruction text against configured policies, localizing messages for the request's
     * language when a request is available (S22).
     *
     * @param instr   the prescription instruction text to validate
     * @param request optional servlet request providing the user's locale; {@code null} uses English
     * @return a list of policy violation messages (empty if no violations)
     */
    public static List<String> checkInstructions(String instr, jakarta.servlet.ServletRequest request) {
        Locale locale = request == null
                ? null : io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request);
        return checkInstructions(instr, locale);
    }

    /**
     * Validates prescription instruction text against configured policies, localizing messages for
     * {@code locale} when provided (S22).
     *
     * @param instr  the prescription instruction text to validate
     * @param locale optional negotiated bundle locale; {@code null} uses English default wording
     * @return a list of policy violation messages (empty if no violations)
     */
    public static List<String> checkInstructions(String instr, Locale locale) {
        List<String> errors = new ArrayList<>();
        if (instr == null || instr.isEmpty()) {
            return errors;
        }

        String policies = RxSettings.get("policy");
        if (policies != null) {
            String[] policiesArray = policies.split(",");
            for (String policy : policiesArray) {
                if (AsciiStrings.equalsIgnoreCase(policy.trim(), "stjoes")) {
                    applyStJoesPolicy(instr, errors, locale);
                    break;
                }
            }
        }

        return errors;
    }

    /**
     * Applies the St. Joseph's Healthcare Hamilton prescription instruction policy.
     *
     * <p>Checks for ISMP "Do Not Use" abbreviations that are known to cause
     * medication errors when misread (e.g., 'U' misread as '0' causing 10× overdose,
     * 'µg' misread as 'mg' causing 1000× overdose).</p>
     *
     * @param instr  the prescription instruction text to validate
     * @param errors list to which policy violation messages are added
     */
    public static void applyStJoesPolicy(String instr, List<String> errors) {
        applyStJoesPolicy(instr, errors, (Locale) null);
    }

    /**
     * Applies the St. Joseph's Healthcare Hamilton prescription instruction policy in the request's locale.
     *
     * @param instr   the prescription instruction text to validate
     * @param errors  list to which policy violation messages are added
     * @param request optional servlet request providing the user's locale; {@code null} uses English
     */
    public static void applyStJoesPolicy(String instr, List<String> errors, jakarta.servlet.ServletRequest request) {
        Locale locale = request == null
                ? null : io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request);
        applyStJoesPolicy(instr, errors, locale);
    }

    /**
     * Applies the St. Joseph's Healthcare Hamilton prescription instruction policy in {@code locale}.
     *
     * @param instr  the prescription instruction text to validate
     * @param errors list to which policy violation messages are added
     * @param locale optional negotiated bundle locale; {@code null} uses English default wording
     */
    public static void applyStJoesPolicy(String instr, List<String> errors, Locale locale) {
        if (instr == null || instr.isEmpty() || errors == null) {
            return;
        }
        // Unit abbreviations
        addPolicy(PATTERNS_U, instr, errors, "U", "WriteScript.policy.replace.unit", "Unit", locale);
        addPolicy(PATTERNS_IU, instr, errors, "I.U.", "WriteScript.policy.replace.unit", "Unit", locale);

        // Subcutaneous
        addPolicy(PATTERNS_SC_DOT, instr, errors, "S.C.", "WriteScript.policy.replace.subcutaneous",
                "Subcutaneous or subcut", locale);
        addPolicy(PATTERNS_SC, instr, errors, "SC", "WriteScript.policy.replace.subcutaneous",
                "Subcutaneous or subcut", locale);

        // Cubic centimeters
        addPolicy(PATTERNS_CC, instr, errors, "CC", "WriteScript.policy.replace.ml", "ml or mL", locale);
        addPolicy(PATTERNS_CC_DOT, instr, errors, "C.C.", "WriteScript.policy.replace.ml", "ml or mL", locale);

        // Microgram symbol
        addPolicy(PATTERNS_UG, instr, errors, "\u00B5g", "WriteScript.policy.replace.microgram",
                "microgram or mcg", locale);

        // Symbols that can be misread
        addPolicy(PATTERNS_GT, instr, errors, ">", "WriteScript.policy.replace.greaterThan", "greater than", locale);
        addPolicy(PATTERNS_LT, instr, errors, "<", "WriteScript.policy.replace.lessThan", "less than", locale);
        addPolicy(PATTERNS_AT, instr, errors, "@", "WriteScript.policy.replace.at", "at", locale);

        // Ear abbreviations (ISMP "Do Not Use")
        addPolicy(PATTERNS_AS, instr, errors, "A.S.", "WriteScript.policy.replace.leftEar", "left ear", locale);
        addPolicy(PATTERNS_AD, instr, errors, "A.D.", "WriteScript.policy.replace.rightEar", "right ear", locale);
        addPolicy(PATTERNS_AU, instr, errors, "A.U.", "WriteScript.policy.replace.bothEars", "both ears", locale);

        // Correct the notation of the matched amount without rounding or substituting an example dose.
        var trailing = TRAILING_ZERO.matcher(instr);
        if (trailing.find()) {
            errors.add(formatPolicyMessage(trailing.group(), trailing.group(1), locale));
        }
        var leading = LEADING_DECIMAL.matcher(instr);
        if (leading.find()) {
            errors.add(formatPolicyMessage(leading.group(), "0" + leading.group(), locale));
        }

        // Eye abbreviations (ISMP "Do Not Use") and ambiguous OD
        addPolicy(PATTERNS_OS, instr, errors, "O.S.", "WriteScript.policy.replace.leftEye", "left eye", locale);
        addPolicy(PATTERNS_OD, instr, errors, "O.D. / o.d.", "WriteScript.policy.replace.rightEyeOrDaily",
                "right eye or daily", locale);
        addPolicy(PATTERNS_OU, instr, errors, "O.U.", "WriteScript.policy.replace.bothEyes", "both eyes", locale);

        // Frequency abbreviations
        addPolicy(PATTERNS_QOD, instr, errors, "q.o.d", "WriteScript.policy.replace.everyOtherDay",
                "every other day", locale);
        addPolicy(PATTERNS_QD, instr, errors, "q.d", "WriteScript.policy.replace.daily", "daily", locale);
    }

    /**
     * Tests pre-compiled patterns against instruction text and adds a violation
     * message if any pattern matches. Returns after the first match to avoid
     * duplicate violations for the same abbreviation rule.
     */
    private static void addPolicy(Pattern[] patterns, String instructions, List<String> errors, String violation,
            String replacementKey, String englishReplacement, Locale locale) {
        for (Pattern p : patterns) {
            if (p.matcher(instructions).find()) {
                String replacement = locale != null && replacementKey != null
                        ? io.github.carlos_emr.carlos.utility.LocaleUtils.getMessage(locale, replacementKey)
                        : englishReplacement;
                errors.add(formatPolicyMessage(violation, replacement, locale));
                return;
            }
        }
    }

    static String formatPolicyMessage(String violation, String replacement, Locale locale) {
        if (locale != null) {
            String key = replacement != null ? "WriteScript.policy.doNotUse" : "WriteScript.policy.violation";
            String template = io.github.carlos_emr.carlos.utility.LocaleUtils.getMessage(locale, key);
            return substitutePlaceholders(template, violation, replacement);
        }
        String message = "Policy Violation: '" + violation + "'";
        return replacement != null ? message + "\nPlease use: " + replacement : message;
    }

    static String substitutePlaceholders(String template, String arg0, String arg1) {
        StringBuilder out = new StringBuilder(template.length() + arg0.length() + (arg1 == null ? 0 : arg1.length()));
        int i = 0;
        int len = template.length();
        while (i < len) {
            if (i + 2 < len && template.charAt(i) == '{' && template.charAt(i + 2) == '}') {
                char slot = template.charAt(i + 1);
                if (slot == '0') {
                    out.append(arg0);
                    i += 3;
                    continue;
                }
                if (slot == '1' && arg1 != null) {
                    out.append(arg1);
                    i += 3;
                    continue;
                }
            }
            out.append(template.charAt(i++));
        }
        return out.toString();
    }

}
