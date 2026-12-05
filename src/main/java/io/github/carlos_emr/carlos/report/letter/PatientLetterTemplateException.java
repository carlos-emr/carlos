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
package io.github.carlos_emr.carlos.report.letter;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Thrown when an uploaded or stored patient letter template fails validation against
 * {@link PatientLetterTemplateParser}.
 *
 * <p>Each {@link Problem} holds a structured {@link Reason}, a strictly bounded safe detail token
 * (never arbitrary template text), and an i18n message key.</p>
 *
 * @since 2026-12-04
 */
public final class PatientLetterTemplateException extends Exception {

    private static final long serialVersionUID = 1L;

    /** Maximum number of problems reported from a single template parse. */
    public static final int MAX_REPORTED_PROBLEMS = 20;

    private static final Pattern SAFE_DETAIL = Pattern.compile("[A-Za-z0-9_.:#${} -]{1,64}");

    /**
     * Categorized reasons a patient letter template was refused.
     *
     * @since 2026-12-04
     */
    public enum Reason {
        TOO_LARGE,
        TOO_COMPLEX,
        NOT_HTML,
        LEGACY_FORMAT,
        UNSUPPORTED_ELEMENT,
        UNSUPPORTED_ATTRIBUTE,
        UNSUPPORTED_VALUE,
        UNSUPPORTED_STYLE,
        UNSUPPORTED_IMAGE,
        UNKNOWN_PLACEHOLDER,
        MALFORMED_PLACEHOLDER,
        CANNOT_PRINT
    }

    /**
     * One validation refusal discovered in a template.
     *
     * @param reason Reason refusal category
     * @param detail String safe short identifier (at most 64 chars of {@code [A-Za-z0-9_.:#${} -]}); anything else becomes {@code ""}
     * @since 2026-12-04
     */
    public record Problem(Reason reason, String detail) {

        /**
         * Normalizes {@code detail} to {@code ""} unless it strictly matches the safe detail alphabet and length cap.
         */
        public Problem {
            Objects.requireNonNull(reason, "reason");
            detail = (detail != null && SAFE_DETAIL.matcher(detail).matches()) ? detail : "";
        }

        /**
         * Returns the i18n bundle key explaining this problem to a reporting administrator.
         *
         * @return String message key in {@code oscarResources}
         */
        public String messageKey() {
            return switch (reason) {
                case TOO_LARGE, TOO_COMPLEX -> "report.ManageLetters.refused.tooLarge";
                case NOT_HTML -> "report.ManageLetters.refused.notATemplate";
                case LEGACY_FORMAT -> "report.ManageLetters.refused.legacyFormat";
                case UNSUPPORTED_ELEMENT, UNSUPPORTED_ATTRIBUTE, UNSUPPORTED_VALUE ->
                        "report.ManageLetters.refused.unsupportedContent";
                case UNSUPPORTED_STYLE -> "report.ManageLetters.refused.unsupportedStyle";
                case UNSUPPORTED_IMAGE -> "report.ManageLetters.refused.unsupportedImage";
                case UNKNOWN_PLACEHOLDER -> "report.ManageLetters.refused.unknownPlaceholder";
                case MALFORMED_PLACEHOLDER -> "report.ManageLetters.refused.malformedPlaceholder";
                case CANNOT_PRINT -> "report.ManageLetters.refused.cannotPrint";
            };
        }
    }

    private final List<Problem> problems;

    /**
     * Constructs an exception describing one or more problems in document order.
     *
     * @param problems List&lt;Problem&gt; non-empty list of validation problems
     * @throws IllegalArgumentException if {@code problems} is {@code null} or empty
     */
    public PatientLetterTemplateException(List<Problem> problems) {
        super(requireNonEmpty(problems).get(0).reason().name());
        this.problems = List.copyOf(problems);
    }

    private static List<Problem> requireNonEmpty(List<Problem> problems) {
        if (problems == null || problems.isEmpty()) {
            throw new IllegalArgumentException("problems must not be empty");
        }
        return problems;
    }

    /**
     * Returns the non-empty list of problems discovered in document order.
     *
     * @return List&lt;Problem&gt; unmodifiable list of problems
     */
    public List<Problem> problems() {
        return problems;
    }
}
