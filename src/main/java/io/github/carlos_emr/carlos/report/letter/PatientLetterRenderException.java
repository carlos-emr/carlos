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

import java.util.Objects;

/**
 * Thrown when rendering a composed patient letter or template preview through
 * {@link PatientLetterPdfService} fails or exceeds the per-letter page limit.
 *
 * @since 2026-12-04
 */
public final class PatientLetterRenderException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Categorized failure modes at the patient-letter print boundary.
     *
     * @since 2026-12-04
     */
    public enum Reason {
        BUSY,
        NOT_PRINTABLE,
        TOO_MANY_PAGES
    }

    private final Reason reason;

    /**
     * Constructs an exception carrying only the reason constant name as its message.
     *
     * @param reason Reason non-null failure reason
     */
    public PatientLetterRenderException(Reason reason) {
        super(Objects.requireNonNull(reason, "reason").name());
        this.reason = reason;
    }

    /**
     * Returns the categorized failure reason.
     *
     * @return Reason failure category
     */
    public Reason reason() {
        return reason;
    }
}
