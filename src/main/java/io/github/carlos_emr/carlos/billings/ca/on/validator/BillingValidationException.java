/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.billings.ca.on.validator;

/**
 * Thrown when a validated billing-form input fails its precondition for an
 * audit-trail-sensitive write (e.g. {@code addToPatientDx} requested with a
 * non-numeric {@code demographic_no}). Distinguishable from
 * {@link IllegalArgumentException} so Struts {@code <exception-mapping>} can
 * route the failure to a specific user-facing message rather than falling
 * back to the generic CARLOS error page.
 *
 * <p>Use this for client-supplied data that the gate could not have caught
 * (form tampering, route mismatch, dev regression). For programmer-error
 * contract violations (caller passed a bad arg to an internal API), use
 * {@link IllegalArgumentException}.</p>
 *
 * @since 2026-04-25
 */
public class BillingValidationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Refusals whose reason the user must be able to read on the validation-error page. Each carries a
     * fixed public sentence that names no code, patient or value, so it can be shown as-is
     * ({@code PublicExceptionDetails}); every exception without a reason shows the generic text.
     */
    public enum PublicReason {
        /** The diagnostic code chosen for the disease registry is not offered by the clinic or is not ICD-9. */
        REGISTRY_CODE_NOT_OFFERED("The diagnostic code you chose to add to the patient's disease registry is not"
                + " one the clinic offers, or is not an ICD-9 code. Nothing was saved. Choose Cancel at the"
                + " registry prompt, or ask an administrator to check the code lists."),
        /**
         * A hospital bill reached Save with a service date it cannot be priced on: a code with no fee that
         * day or whose fee has ended, or a date that is missing, repeated or is not a date. Its
         * Confirmation page names the date and code and offers no Save, so only a stale or replayed save
         * gets here.
         */
        HOSPITAL_DATE_NOT_PRICED("Nothing was saved: a service code on this hospital bill cannot be billed on"
                + " one of its service dates, or a service date is missing, repeated or is not a date. Open"
                + " Hospital Billing again and choose Next; the Confirmation page names the date and code to"
                + " change. An administrator can add a missing fee.");

        private final String publicMessage;

        PublicReason(String publicMessage) {
            this.publicMessage = publicMessage;
        }

        /** @return the fixed sentence shown to the user for this refusal */
        public String publicMessage() {
            return publicMessage;
        }
    }

    private final PublicReason publicReason;

    /** Creates a refusal whose fixed public sentence is shown to the user. */
    public BillingValidationException(PublicReason reason) {
        super(reason.publicMessage());
        this.publicReason = reason;
    }

    /** @return the user-visible reason, or {@code null} for the generic validation failure */
    public PublicReason publicReason() {
        return publicReason;
    }

    public BillingValidationException(String message) {
        super(message);
        this.publicReason = null;
    }

    public BillingValidationException(String message, Throwable cause) {
        super(message, cause);
        this.publicReason = null;
    }
}
