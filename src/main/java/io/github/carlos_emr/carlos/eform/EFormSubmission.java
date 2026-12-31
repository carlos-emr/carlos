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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.eform;

import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.util.EFormRenderPdfHtmlComposer;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * What a filled-in eForm has posted: its fields in the order of the request, without what the page sends for CARLOS
 * itself. Values that the page has moved into arguments of a fixed name, because the firewall cannot name the fields of
 * an author, are back in their fields.
 */
public final class EFormSubmission {

    private static final String SIGNATURE = "signatureValue";
    private static final String SIGNED_PERINATAL_RECORD = "frm_signSaved";
    private static final String DATA_REFUSED = "eform.submitDataUriRefused";
    private static final String TEXT_REFUSED = "eform.submitProseRefused";

    /** Not fields of the form. The CSRF token would otherwise be stored in the record of the patient. */
    private static final Set<String> OF_THE_PAGE = Set.of(EFormSubmissionGuard.PARAMETER, "CSRF-TOKEN",
            EFormDataUriCarrier.PARAMETER, EFormDataUriCarrier.NONCE_PARAMETER, EFormProseCarrier.PARAMETER,
            EFormProseCarrier.NONCE_PARAMETER, EFormChoiceState.PARAMETER);
    private static final String IMAGE_LINKS = "carlos-image-link";
    private static final Set<String> OF_THE_PAGE_IN_ANY_CASE = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    static {
        Collections.addAll(OF_THE_PAGE_IN_ANY_CASE, "parentAjaxId", IMAGE_LINKS);
    }

    /** The form cannot be read. Nothing has been stored. */
    public static final class RefusedException extends Exception {
        private final String messageKey;

        private RefusedException(String messageKey, String rule) {
            super(rule);
            this.messageKey = messageKey;
        }

        /** What it broke, for the log. It never holds a value of the form. */
        public String rule() {
            return getMessage();
        }

        /** What the user reads. */
        public String messageKey() {
            return messageKey;
        }
    }

    // EForm and EFormUtil take lists of this class.
    private final ArrayList<String> names = new ArrayList<>();
    private final ArrayList<String> values = new ArrayList<>();
    private final Map<String, List<String>> severalValues = new HashMap<>();
    private final String[] imageLinks;
    private EFormChoiceState shownChoices;

    private EFormSubmission(HttpServletRequest request) {
        imageLinks = request.getParameterValues(IMAGE_LINKS);
        for (String name : Collections.list(request.getParameterNames())) {
            if (OF_THE_PAGE.contains(name) || OF_THE_PAGE_IN_ANY_CASE.contains(name)) {
                continue;
            }
            // A field that was sent empty is kept: it clears what the template prefills.
            String[] sent = request.getParameterValues(name);
            names.add(name);
            values.add(sent[0]);
            // Stored values and templates of the chart take one value for a field, the page shows all of a list.
            if (sent.length > 1) {
                severalValues.put(name, List.of(sent));
            }
        }
    }

    public static EFormSubmission read(HttpServletRequest request) throws RefusedException {
        EFormSubmission submission = new EFormSubmission(request);
        try {
            // First, so that everything after it sees the signature itself and not the reference that the page left.
            EFormDataUriCarrier.restore(submission.values, request.getParameterValues(EFormDataUriCarrier.PARAMETER),
                    request.getParameter(EFormDataUriCarrier.NONCE_PARAMETER));
        } catch (EFormDataUriCarrier.InvalidCarriedValueException refused) {
            throw new RefusedException(DATA_REFUSED, refused.getMessage());
        }
        try {
            // After the signatures, so that a text can never pass for a reference to one.
            EFormProseCarrier.restore(submission.names, submission.values, submission.severalValues,
                    request.getParameterValues(EFormProseCarrier.PARAMETER),
                    request.getParameter(EFormProseCarrier.NONCE_PARAMETER));
            submission.shownChoices = EFormChoiceState.read(request.getParameterValues(EFormChoiceState.PARAMETER));
        } catch (EFormProseCarrier.InvalidCarriedProseException | EFormChoiceState.InvalidChoiceStateException refused) {
            throw new RefusedException(TEXT_REFUSED, refused.getMessage());
        }
        submission.replace("Letter", letter -> withoutOwnServer(request, letter));
        submission.requireLocalSignature(request.getContextPath());
        return submission;
    }

    public ArrayList<String> names() { // NOSONAR java:S1319 EForm and EFormUtil take this class.
        return names;
    }

    public ArrayList<String> values() { // NOSONAR java:S1319 EForm and EFormUtil take this class.
        return values;
    }

    /** Every value of the fields that were sent more than once. */
    public Map<String, List<String>> severalValues() {
        return severalValues;
    }

    /**
     * The provider whose stamp the form shows.
     *
     * @return {@code null} if the form has no such field
     */
    public String stampSigner() {
        int field = names.indexOf(EFormStampSigner.FIELD);
        if (field < 0) {
            return null;
        }
        if (severalValues.getOrDefault(EFormStampSigner.FIELD, List.of()).stream().distinct().count() > 1) {
            throw new SecurityException("Ambiguous eForm signature stamp");
        }
        return values.get(field);
    }

    /**
     * Fills the form. After that only the fields with a value are left: these are stored one by one and go into the
     * chart, whereas the form itself must show what was cleared.
     */
    public void fill(EForm form) {
        form.setValues(names, values, severalValues, shownChoices);
        for (int i = values.size() - 1; i >= 0; i--) {
            if (values.get(i).trim().isEmpty()) {
                names.remove(i);
                values.remove(i);
            }
        }
    }

    /** The addresses of the pictures that the page has shown, for the pictures of the form. */
    public String[] imageLinks() {
        return imageLinks == null ? new String[0] : imageLinks.clone();
    }

    /**
     * A draft of the Ontario Perinatal Record (OPR-2017 v1.55) changes only the subject and posts the mark of the signed
     * record that it was copied from (#7405).
     */
    public void clearSignedMark() {
        replace(SIGNED_PERINATAL_RECORD, signed -> "");
        severalValues.remove(SIGNED_PERINATAL_RECORD);
    }

    private void replace(String name, UnaryOperator<String> change) {
        int field = names.indexOf(name);
        if (field >= 0) {
            values.set(field, change.apply(values.get(field)));
        }
    }

    private void requireLocalSignature(String contextPath) throws RefusedException {
        int field = names.indexOf(SIGNATURE);
        if (field >= 0 && (severalValues.containsKey(SIGNATURE)
                || !values.get(field).isBlank() && !isLocalSignatureReference(values.get(field), contextPath))) {
            throw new RefusedException(DATA_REFUSED, "not the address of a stored signature");
        }
    }

    /**
     * Whether a value is the address of a stored signature. It is accepted exactly when the PDF can use it: the address of
     * the signature pad of this server, or the same below another application path, which an imported OSCAR 19 eForm keeps
     * ({@code /oscar/imageRenderingServlet?...digitalSignatureId=N}). A scheme, a host, a fragment, a character of HTML or
     * a number that is none is refused.
     */
    public static boolean isLocalSignatureReference(String value, String contextPath) {
        return EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(value, contextPath) != null;
    }

    /**
     * Drops the name of this server from the addresses of stored signatures and pictures of the clinic in a Rich Text
     * Letter. A browser writes the whole address when a picture of the letter is copied or dragged, and such an address
     * stops working for the PDF, for a copied database or for a renamed server.
     */
    private static String withoutOwnServer(HttpServletRequest request, String letter) {
        String host = request.getServerName();
        if (host == null) {
            return letter;
        }
        int port = request.getServerPort();
        String bareHost = host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
        String ownServer = "https?://" + Pattern.quote(bareHost.contains(":") ? "[" + bareHost + "]" : bareHost)
                + (port == 80 || port == 443 ? "(?::" + port + ")?" : ":" + port);
        // The editor stores its markup with escaped quotes; the context path keeps its case.
        return Pattern.compile("((?i:src=(?:&quot;|&#39;|[\"'])))(?i:" + ownServer + ")(?="
                        + Pattern.quote(request.getContextPath()) + "/(?:imageRenderingServlet|eform/displayImage(?:\\.do)?)\\?)")
                .matcher(letter).replaceAll("$1");
    }
}
