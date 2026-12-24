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
package io.github.carlos_emr.carlos.eform;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Restores clinical prose that an eForm page moved into {@value #PARAMETER} back into the
 * eForm's author-named fields when the eForm is saved (#7058).
 *
 * <p><b>Why the values travel separately.</b> An eForm's free-text inputs and textareas are named
 * by whoever authored the form, so the front-door WAF cannot enumerate them by name. Ordinary
 * clinical prose ({@code "day 3 post op\nSutures out"}, {@code "the patient; find attached"},
 * {@code "head CT"}, {@code "<?>"}, pasted internal IP links) matches CRS paranoia-level-1 rules
 * (921110, 931100, 932100/932110/932150, 933100, 930110) and returns nginx's 403, losing the
 * clinician's form. Following the same pattern as {@link EFormDataUriCarrier} (#3552),
 * {@code eform_floating_toolbar.js} moves non-structural prose values into the fixed
 * {@value #PARAMETER} argument while building the POST to {@code /eform/addEForm} and leaves
 * {@value #REFERENCE_PREFIX}{@code <nonce>:<n>} in the original field, with the per-submission
 * nonce in {@value #NONCE_PARAMETER}.</p>
 *
 * <p><b>Security boundary.</b> WAF rule 1168 unhooks only the six clinical-prose families on
 * {@value #PARAMETER} and keeps {@code attack-xss} fully enabled on every carried value. All
 * structural CARLOS parameters (form id, patient id, workflow flags, attachment ids, fax fields,
 * CSRF token, carrier metadata) stay in their own arguments, are read before this class runs, and
 * are explicitly rejected if referenced by this carrier. {@link EFormDataUriCarrier#restore} runs
 * before this class, so carried prose can never forge a data-URI reference.</p>
 *
 * @since 2026-12-13
 */
public final class EFormProseCarrier {

    /** The request argument the eForm page moves author-field prose into. Must match WAF rule 1168. */
    public static final String PARAMETER = "carlos-eform-prose";

    /** The argument holding the submission's nonce, which binds references to this request. */
    public static final String NONCE_PARAMETER = "carlos-eform-prose-nonce";

    /**
     * The prefix of the value left in a field whose prose was moved; followed by the submission's
     * nonce, a colon and the carried value's index.
     */
    public static final String REFERENCE_PREFIX = "carlos-eform-prose:";

    /** Maximum number of carried prose values accepted in a single eForm submission. */
    static final int MAX_VALUES = 512;

    /** Maximum character length of a single carried prose value. */
    static final int MAX_VALUE_CHARS = 256 * 1024;

    private static final Pattern NONCE = Pattern.compile("[0-9a-f]{32}");
    private static final Pattern INDEX = Pattern.compile("0|[1-9]\\d{0,2}");

    /** Lower-case names of CARLOS structural parameters that may never be restored from carried prose. */
    private static final Set<String> RESERVED_PARAMETERS = Set.of(
            "efmfid",
            "efmdemographic_no",
            "efmprovider_no",
            "eform_link",
            "parentajaxid",
            "newform",
            "subject",
            "letter",
            "faxeform",
            "print",
            "skipsave",
            "saveasedoc",
            "saveanddownloadeform",
            "emaileform",
            "docno",
            "labno",
            "formno",
            "eformno",
            "hrmno",
            "recipient",
            "recipientfaxnumber",
            "letterheadfax",
            "csrf-token",
            EFormSubmissionGuard.PARAMETER.toLowerCase(Locale.ROOT),
            "carlos-image-link",
            EFormDataUriCarrier.PARAMETER,
            EFormDataUriCarrier.NONCE_PARAMETER,
            EFormChoiceState.PARAMETER,
            PARAMETER,
            NONCE_PARAMETER
    );

    private EFormProseCarrier() {
    }

    /**
     * Why a submission's carried prose values were refused. The message names only the rule that
     * failed, never the carried text, which is PHI.
     */
    public static final class InvalidCarriedProseException extends Exception {
        private static final long serialVersionUID = 1L;

        InvalidCarriedProseException(String reason) {
            super(reason);
        }
    }

    /**
     * Returns {@code true} if {@code fieldName} is a structural CARLOS eForm parameter that must
     * remain directly inspected and may never be populated via {@value #PARAMETER}.
     *
     * @param fieldName String parameter name to check (may be {@code null})
     * @return boolean {@code true} when reserved
     */
    public static boolean isReservedParameter(String fieldName) {
        return fieldName != null && RESERVED_PARAMETERS.contains(fieldName.toLowerCase(Locale.ROOT));
    }

    /**
     * Replaces each author-field value referencing a carried prose entry with that entry, in place.
     *
     * @param fieldNames      List of posted eForm field names, parallel with {@code fieldValues}
     * @param fieldValues     List of posted eForm field values, modified in place
     * @param submittedValues Map of multi-valued field submissions, modified in place (may be {@code null})
     * @param carried         String[] the {@value #PARAMETER} values in posting order, or {@code null}/empty
     * @param nonce           String the {@value #NONCE_PARAMETER} value; required when anything is carried
     * @return int the number of field values restored
     * @throws InvalidCarriedProseException when the carrier list, nonce, target field, or reference is invalid
     */
    public static int restore(List<String> fieldNames, List<String> fieldValues,
                              Map<String, List<String>> submittedValues,
                              String[] carried, String nonce)
            throws InvalidCarriedProseException {
        if (fieldNames.size() != fieldValues.size()) {
            throw new InvalidCarriedProseException("field name and value lists differ in size");
        }
        if (carried == null || carried.length == 0) {
            rejectUncarriedReferences(fieldValues, submittedValues, nonce);
            return 0;
        }
        requireValidCarrier(carried, nonce);
        String bound = REFERENCE_PREFIX + nonce + ":";
        int restored = restoreFieldValues(fieldNames, fieldValues, carried, bound);
        restoreSubmittedValues(submittedValues, carried, bound);
        return restored;
    }

    private static void rejectUncarriedReferences(List<String> fieldValues,
                                                  Map<String, List<String>> submittedValues,
                                                  String nonce)
            throws InvalidCarriedProseException {
        if (nonce != null && !nonce.isEmpty()) {
            throw new InvalidCarriedProseException("prose carrier nonce supplied without carried values");
        }
        for (String value : fieldValues) {
            if (isProseReference(value)) {
                throw new InvalidCarriedProseException("prose carrier reference missing carried values");
            }
        }
        if (submittedValues == null) {
            return;
        }
        for (List<String> values : submittedValues.values()) {
            rejectUncarriedValueList(values);
        }
    }

    private static void rejectUncarriedValueList(List<String> values) throws InvalidCarriedProseException {
        if (values == null) {
            return;
        }
        for (String value : values) {
            if (isProseReference(value)) {
                throw new InvalidCarriedProseException("prose carrier reference missing carried values");
            }
        }
    }

    private static int restoreFieldValues(List<String> fieldNames, List<String> fieldValues,
                                          String[] carried, String bound)
            throws InvalidCarriedProseException {
        int restored = 0;
        for (int i = 0; i < fieldValues.size(); i++) {
            String value = fieldValues.get(i);
            if (!isProseReference(value)) {
                continue;
            }
            fieldValues.set(i, resolveBoundReference(fieldNames.get(i), value, carried, bound));
            restored++;
        }
        return restored;
    }

    private static void restoreSubmittedValues(Map<String, List<String>> submittedValues,
                                               String[] carried, String bound)
            throws InvalidCarriedProseException {
        if (submittedValues == null) {
            return;
        }
        for (Map.Entry<String, List<String>> entry : submittedValues.entrySet()) {
            List<String> values = entry.getValue();
            if (values == null) {
                continue;
            }
            List<String> updated = restoreValueList(entry.getKey(), values, carried, bound);
            if (updated != null) {
                entry.setValue(updated);
            }
        }
    }

    private static List<String> restoreValueList(String fieldName, List<String> values,
                                                 String[] carried, String bound)
            throws InvalidCarriedProseException {
        List<String> updated = null;
        for (int i = 0; i < values.size(); i++) {
            String value = values.get(i);
            if (!isProseReference(value)) {
                continue;
            }
            if (updated == null) {
                updated = new ArrayList<>(values);
            }
            updated.set(i, resolveBoundReference(fieldName, value, carried, bound));
        }
        return updated == null ? null : List.copyOf(updated);
    }

    private static boolean isProseReference(String value) {
        return value != null && value.startsWith(REFERENCE_PREFIX);
    }

    private static String resolveBoundReference(String fieldName, String value,
                                                String[] carried, String bound)
            throws InvalidCarriedProseException {
        if (!value.startsWith(bound)) {
            throw new InvalidCarriedProseException("prose carrier reference nonce mismatch");
        }
        if (isReservedParameter(fieldName)) {
            throw new InvalidCarriedProseException("reserved parameter cannot carry prose reference");
        }
        return resolveReference(value.substring(bound.length()), carried);
    }

    private static void requireValidCarrier(String[] carried, String nonce) throws InvalidCarriedProseException {
        if (carried.length > MAX_VALUES) {
            throw new InvalidCarriedProseException("too many carried prose values");
        }
        if (nonce == null || !NONCE.matcher(nonce).matches()) {
            throw new InvalidCarriedProseException("missing or malformed prose carrier nonce");
        }
        for (String value : carried) {
            if (value == null) {
                throw new InvalidCarriedProseException("missing carried prose value");
            }
            if (value.length() > MAX_VALUE_CHARS) {
                throw new InvalidCarriedProseException("carried prose value exceeds size limit");
            }
        }
    }

    private static String resolveReference(String position, String[] carried) throws InvalidCarriedProseException {
        if (!INDEX.matcher(position).matches()) {
            throw new InvalidCarriedProseException("malformed prose carrier reference");
        }
        int index = Integer.parseInt(position);
        if (index >= carried.length) {
            throw new InvalidCarriedProseException("prose carrier reference out of range");
        }
        return carried[index];
    }
}
