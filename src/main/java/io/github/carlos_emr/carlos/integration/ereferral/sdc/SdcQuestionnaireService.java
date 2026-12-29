/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.sdc;

import ca.uhn.fhir.context.FhirContext;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.hl7.fhir.r4.model.Attachment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.CanonicalType;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.DecimalType;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.IntegerType;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Questionnaire;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Type;

/**
 * Ontario eForms HL7 FHIR Structured Data Capture (SDC) v1.2.0 service implementing:
 * <ul>
 *   <li>Strict parsing and structural validation of {@link Questionnaire} and
 *       {@link QuestionnaireResponse}.</li>
 *   <li><strong>Population Engine:</strong> pre-populates a {@link QuestionnaireResponse} from
 *       {@link SdcPatientPopulationContext} (demographics, active problems, medications, allergies).</li>
 *   <li><strong>Extraction Engine:</strong> extracts structured key/value summary answers and
 *       observation entries from a {@link QuestionnaireResponse} for referral display and PDF rendering.</li>
 *   <li><strong>EN/FR Translation &amp; XSS-Safe Narrative Generation:</strong> renders deterministic
 *       XHTML strictly encoding every label and respondent value via {@link SafeEncode#forHtmlContent}
 *       and rejecting unsafe script/event-handler payloads — never evaluating templates.</li>
 * </ul>
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII BCP-47 language tag and FHIR linkId normalization using Locale.ROOT")
public class SdcQuestionnaireService {

    /** Standard HL7 FHIR translation extension URI for bilingual EN/FR Questionnaire labels. */
    public static final String TRANSLATION_EXTENSION_URL =
            "http://hl7.org/fhir/StructureDefinition/translation";

    private static final FhirContext FHIR_R4 = EReferralMessageBundleBuilder.FHIR_R4;
    private static final int MAX_NESTING_DEPTH = 16;
    private static final int MAX_RESPONDENT_TEXT_LENGTH = 65_536;
    private static final int MAX_TOTAL_ITEMS = 500;
    private static final String UCUM_SYSTEM = "http://unitsofmeasure.org";
    /** UCUM writes "no unit" as 1; a remark in braces, such as {score}, has no meaning as a unit. */
    private static final Pattern UCUM_NO_UNIT = Pattern.compile("1?(?:\\{[^{}]*\\})?");
    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    /**
     * Partners send this text, up to many megabytes in one answer, so the search must take time in proportion to its
     * length. Hence the spaces after {@code <} are never given back, a tag is read only from its last {@code <}, and
     * {@code (?=on)} stands before each {@code \b}: to answer {@code \b}, Java walks back over all combining marks.
     */
    private static final Pattern UNSAFE_CONTENT_PATTERN = Pattern.compile(
            "(?i)<\\s*+(?:/\\s*+)?(?:script|iframe|object|embed|svg|math|form|style)\\b"
                    + "|javascript\\s*:|vbscript\\s*:|data\\s*:\\s*text/html"
                    + "|<[^<>]*(?=on)\\bon[a-z]{2,24}\\s*="
                    + "|(?=on)\\bon(?:error|load|click|mouseover|mouseout|mouseenter|mouseleave|focus|blur"
                    + "|input|change|submit|keydown|keyup|keypress|animationstart|toggle|pointerenter)\\s*=");

    /**
     * Structured extracted answer row suitable for referral summaries and PDF rendering.
     *
     * @param incomplete whether the sender also gave a file or other content that {@code answers} cannot
     *                   hold; whoever shows the row says so
     */
    public record ExtractedAnswer(String linkId, String questionText, List<String> answers, boolean incomplete) {
        public ExtractedAnswer {
            answers = answers == null ? List.of() : List.copyOf(answers);
        }
    }

    /**
     * Parses and validates a FHIR R4 {@link Questionnaire} JSON payload.
     */
    public Questionnaire parseQuestionnaire(String json) {
        if (json == null || json.isBlank()) {
            throw new EReferralMessageValidationException(
                    400, "required", "EMPTY_QUESTIONNAIRE", "Questionnaire payload is required");
        }
        Questionnaire q;
        try {
            q = FHIR_R4.newJsonParser().parseResource(Questionnaire.class, json);
        } catch (RuntimeException ex) {
            throw new EReferralMessageValidationException(
                    400, "structure", "INVALID_QUESTIONNAIRE", "Malformed FHIR R4 Questionnaire JSON");
        }
        if (q.getItem().isEmpty()) {
            throw new EReferralMessageValidationException(
                    422, "required", "EMPTY_QUESTIONNAIRE_ITEMS", "Questionnaire must contain at least one item");
        }
        return q;
    }

    /**
     * Parses and validates a FHIR R4 {@link QuestionnaireResponse} JSON payload.
     */
    public QuestionnaireResponse parseQuestionnaireResponse(String json) {
        if (json == null || json.isBlank()) {
            throw new EReferralMessageValidationException(
                    400, "required", "EMPTY_QUESTIONNAIRE_RESPONSE", "QuestionnaireResponse payload is required");
        }
        QuestionnaireResponse qr;
        try {
            qr = FHIR_R4.newJsonParser().parseResource(QuestionnaireResponse.class, json);
        } catch (RuntimeException ex) {
            throw new EReferralMessageValidationException(
                    400, "structure", "INVALID_QUESTIONNAIRE_RESPONSE", "Malformed FHIR R4 QuestionnaireResponse JSON");
        }
        validateResponse(qr);
        return qr;
    }

    /**
     * Validates mandatory SDC fields on a {@link QuestionnaireResponse}.
     */
    public void validateResponse(QuestionnaireResponse response) {
        Objects.requireNonNull(response, "response");
        if (response.getStatus() == null) {
            throw new EReferralMessageValidationException(
                    422, "required", "MISSING_QR_STATUS", "QuestionnaireResponse.status is required");
        }
        if (response.getItem().isEmpty()) {
            throw new EReferralMessageValidationException(
                    422, "required", "EMPTY_QR_ITEMS", "QuestionnaireResponse must include at least one item");
        }
    }

    /**
     * Older messages were filed without checking the response subject against the referral.
     * A missing subject can inherit the parent. An explicit subject must identify that local
     * patient because the original bundle and its external identifiers are no longer available.
     */
    public static boolean hasCompatibleSubject(QuestionnaireResponse response, Integer demographicNo) {
        if (!response.hasSubject()) {
            return true;
        }
        Reference subject = response.getSubject();
        return demographicNo != null && demographicNo > 0 && subject.hasReference() && !subject.hasIdentifier()
                && (!subject.hasType() || "Patient".equals(subject.getType()))
                && ("Patient/" + demographicNo).equals(subject.getReferenceElement().toVersionless().getValue());
    }

    /**
     * Removes partner narrative, contained resources and the subject that CARLOS will replace.
     * Every remaining local reference would be dangling, even if it resolved on input.
     *
     * @param response parsed partner response, modified in place
     * @return the stripped response, or empty if a retained field needs a contained target
     */
    public static Optional<QuestionnaireResponse> stripPartnerContent(QuestionnaireResponse response) {
        response.setText(null);
        response.setSubject(null);
        response.getContained().clear();
        // Attachment.url can point to a contained Binary, including in nested answers and extensions.
        var terser = FHIR_R4.newTerser();
        boolean local = terser.getAllPopulatedChildElementsOfType(response, Reference.class)
                .stream().anyMatch(ref -> isLocalReference(ref.getReference()))
                || terser.getAllPopulatedChildElementsOfType(response, CanonicalType.class)
                        .stream().anyMatch(canonical -> isLocalReference(canonical.getValue()))
                || terser.getAllPopulatedChildElementsOfType(response, Attachment.class)
                        .stream().anyMatch(attachment -> isLocalReference(attachment.getUrl()));
        return local ? Optional.empty() : Optional.of(response);
    }

    /** Only a fragment on its own needs a target contained in this resource. */
    public static boolean isLocalReference(String value) {
        return value != null && value.strip().startsWith("#");
    }

    /**
     * Pre-populates an SDC {@link QuestionnaireResponse} from a {@link Questionnaire} definition
     * and clean patient context DTO.
     */
    public QuestionnaireResponse populate(
            Questionnaire questionnaire,
            SdcPatientPopulationContext context,
            Locale locale) {
        Objects.requireNonNull(questionnaire, "questionnaire");
        Objects.requireNonNull(context, "context");
        String lang = normalizeLanguage(locale);

        QuestionnaireResponse response = new QuestionnaireResponse();
        response.setId("qr-" + UUID.randomUUID());
        response.setQuestionnaire(questionnaire.getUrl());
        response.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.INPROGRESS);
        response.setSubject(new Reference("Patient/" + context.demographicNo()));
        response.setAuthored(new Date());

        int[] visited = new int[1];
        for (Questionnaire.QuestionnaireItemComponent qItem : questionnaire.getItem()) {
            QuestionnaireResponse.QuestionnaireResponseItemComponent rItem =
                    populateItem(qItem, context, lang, 0, visited);
            if (rItem != null) {
                response.addItem(rItem);
            }
        }
        return response;
    }

    /**
     * Extracts flat, ordered clinical summary answers from a {@link QuestionnaireResponse}.
     */
    public List<ExtractedAnswer> extractAnswers(QuestionnaireResponse response) {
        return extractAnswers(response, Map.of());
    }

    private List<ExtractedAnswer> extractAnswers(
            QuestionnaireResponse response, Map<String, String> translatedLabels) {
        Objects.requireNonNull(response, "response");
        List<ExtractedAnswer> extracted = new ArrayList<>();
        collectExtracted(response.getItem(), translatedLabels, extracted, 0, new int[1]);
        return List.copyOf(extracted);
    }

    /**
     * Validates every stored response before releasing answers for a referral PDF. Older responses
     * may predate the subject checks or extraction limits. An empty optional means the packet needs
     * review. A referral with no responses can still be printed with an empty answer list.
     */
    public Optional<List<ExtractedAnswer>> extractStoredAnswers(
            List<EReferralQuestionnaireResponse> rows, Integer demographicNo) {
        List<ExtractedAnswer> answers = new ArrayList<>();
        try {
            for (EReferralQuestionnaireResponse row : rows) {
                QuestionnaireResponse response = parseQuestionnaireResponse(row.getResponseJson());
                if (!hasCompatibleSubject(response, demographicNo)) {
                    return Optional.empty();
                }
                answers.addAll(extractAnswers(response));
            }
        } catch (EReferralMessageValidationException invalidResponse) {
            return Optional.empty();
        }
        return Optional.of(List.copyOf(answers));
    }

    /**
     * Extracts a deterministic {@code linkId -> joined answer} summary map from a
     * {@link QuestionnaireResponse} for referral summary indexing.
     */
    public Map<String, String> extractSummaryMap(QuestionnaireResponse response) {
        Map<String, String> summary = new LinkedHashMap<>();
        for (ExtractedAnswer row : extractAnswers(response)) {
            if (!row.answers().isEmpty() && row.linkId() != null && !row.linkId().isBlank()) {
                summary.put(row.linkId(), String.join("; ", row.answers()));
            }
        }
        return summary;
    }

    /**
     * Renders a deterministic, XSS-safe XHTML narrative ({@code <div xmlns="http://www.w3.org/1999/xhtml">})
     * in English ({@code en}) or French ({@code fr}) with optional translated labels from the
     * source {@link Questionnaire}.
     *
     * <p>Throws {@link EReferralMessageValidationException} if any respondent answer contains
     * active HTML/script/event-handler payloads, and strictly encodes all labels and answers
     * via {@link SafeEncode#forHtmlContent(String)}.</p>
     */
    public String renderSafeNarrative(
            QuestionnaireResponse response,
            Questionnaire optionalQuestionnaire,
            Locale locale) {
        Objects.requireNonNull(response, "response");
        String lang = normalizeLanguage(locale);
        Map<String, String> translatedLabels = new LinkedHashMap<>();
        if (optionalQuestionnaire != null) {
            indexTranslatedLabels(optionalQuestionnaire.getItem(), lang, translatedLabels, 0, new int[1]);
        }

        String heading = "fr".equals(lang)
                ? "R\u00e9sum\u00e9 du formulaire \u00e9lectronique"
                : "eForm Questionnaire Summary";

        StringBuilder html = new StringBuilder(512);
        html.append("<div xmlns=\"http://www.w3.org/1999/xhtml\" lang=\"")
                .append(SafeEncode.forHtmlAttribute(lang))
                .append("\"><h3>")
                .append(SafeEncode.forHtmlContent(heading))
                .append("</h3><dl>");

        for (ExtractedAnswer row : extractAnswers(response, translatedLabels)) {
            html.append("<dt>").append(SafeEncode.forHtmlContent(row.questionText())).append("</dt><dd>")
                    .append(SafeEncode.forHtmlContent(String.join(", ", row.answers())))
                    .append("</dd>");
        }
        html.append("</dl></div>");
        return html.toString();
    }

    /**
     * Resolves a translated label from a {@link Questionnaire.QuestionnaireItemComponent}'s
     * {@code _text} translation extension for {@code en} or {@code fr}.
     */
    public static String resolveItemLabel(Questionnaire.QuestionnaireItemComponent item, String language) {
        if (item == null) {
            return "";
        }
        if (item.getTextElement() != null && !"en".equals(language)) {
            for (Extension ext : item.getTextElement().getExtensionsByUrl(TRANSLATION_EXTENSION_URL)) {
                Extension langExt = ext.getExtensionByUrl("lang");
                Extension contentExt = ext.getExtensionByUrl("content");
                if (langExt != null && contentExt != null
                        && langExt.getValue() != null && contentExt.getValue() != null) {
                    String extLang = langExt.getValue().primitiveValue();
                    if (extLang != null && extLang.toLowerCase(Locale.ROOT).startsWith(language)) {
                        return contentExt.getValue().primitiveValue();
                    }
                }
            }
        }
        return item.getText() != null ? item.getText() : Objects.toString(item.getLinkId(), "");
    }

    /**
     * Validates that respondent text is bounded in length and does not contain active script or
     * event-handler markup.
     */
    public static void assertSafeRespondentText(String value) {
        if (value == null) {
            return;
        }
        if (value.length() > MAX_RESPONDENT_TEXT_LENGTH) {
            throw new EReferralMessageValidationException(
                    422, "security", "SDC_TEXT_TOO_LONG",
                    "QuestionnaireResponse respondent text exceeds maximum length");
        }
        if (UNSAFE_CONTENT_PATTERN.matcher(value).find()) {
            throw new EReferralMessageValidationException(
                    422, "security", "UNSAFE_SDC_NARRATIVE_CONTENT",
                    "Unsafe HTML or script markup rejected in QuestionnaireResponse");
        }
    }

    private QuestionnaireResponse.QuestionnaireResponseItemComponent populateItem(
            Questionnaire.QuestionnaireItemComponent qItem,
            SdcPatientPopulationContext ctx,
            String lang,
            int depth,
            int[] visited) {
        if (depth > MAX_NESTING_DEPTH) {
            throw new EReferralMessageValidationException(
                    422, "security", "SDC_DEPTH_LIMIT_EXCEEDED",
                    "Questionnaire exceeds maximum nesting depth");
        }
        if (++visited[0] > MAX_TOTAL_ITEMS) {
            throw new EReferralMessageValidationException(
                    422, "security", "SDC_ITEM_LIMIT_EXCEEDED",
                    "Questionnaire exceeds maximum allowed item count");
        }
        QuestionnaireResponse.QuestionnaireResponseItemComponent rItem =
                new QuestionnaireResponse.QuestionnaireResponseItemComponent();
        rItem.setLinkId(qItem.getLinkId());
        String label = resolveItemLabel(qItem, lang);
        assertSafeRespondentText(label);
        rItem.setText(label);

        List<String> populatedValues = matchPopulationValues(qItem.getLinkId(), ctx);
        for (String val : populatedValues) {
            if (val != null && !val.isBlank()) {
                assertSafeRespondentText(val);
                if (qItem.getType() == Questionnaire.QuestionnaireItemType.DATE
                        && ISO_DATE_PATTERN.matcher(val.trim()).matches()) {
                    // Use ISO date string directly to avoid JVM timezone shifting calendar dates by -1 day.
                    rItem.addAnswer().setValue(new DateType(val.trim()));
                } else {
                    rItem.addAnswer().setValue(new StringType(val));
                }
            }
        }
        for (Questionnaire.QuestionnaireItemComponent child : qItem.getItem()) {
            QuestionnaireResponse.QuestionnaireResponseItemComponent childResp =
                    populateItem(child, ctx, lang, depth + 1, visited);
            if (childResp != null) {
                rItem.addItem(childResp);
            }
        }
        return rItem;
    }

    private static List<String> matchPopulationValues(String linkId, SdcPatientPopulationContext ctx) {
        if (linkId == null || linkId.isBlank()) {
            return List.of();
        }
        String key = linkId.trim().toLowerCase(Locale.ROOT);
        if (key.contains("given") || key.contains("firstname") || "patient.name.given".equals(key)) {
            return nonEmptyList(ctx.givenName());
        }
        if (key.contains("family") || key.contains("lastname") || "patient.name.family".equals(key)) {
            return nonEmptyList(ctx.familyName());
        }
        if (key.contains("hin") || key.contains("hcn") || key.contains("healthcard")) {
            return nonEmptyList(ctx.healthCardNumber());
        }
        if (key.contains("birth") || key.contains("dob")) {
            return ctx.birthDate() != null ? List.of(ctx.birthDate().toString()) : List.of();
        }
        if (key.contains("gender") || key.equals("patient.sex")) {
            return nonEmptyList(ctx.gender());
        }
        if (key.contains("problem") || key.contains("condition") || key.contains("diagnosis")) {
            return ctx.activeProblems();
        }
        if (key.contains("medication") || key.contains("meds")) {
            return ctx.currentMedications();
        }
        if (key.contains("allerg")) {
            return ctx.allergies();
        }
        return List.of();
    }

    private static List<String> nonEmptyList(String value) {
        return (value == null || value.isBlank()) ? List.of() : List.of(value.trim());
    }

    private void collectExtracted(
            List<QuestionnaireResponse.QuestionnaireResponseItemComponent> items,
            Map<String, String> translatedLabels,
            List<ExtractedAnswer> out,
            int depth,
            int[] visited) {
        if (items == null || items.isEmpty()) {
            return;
        }
        if (depth > MAX_NESTING_DEPTH) {
            throw new EReferralMessageValidationException(
                    422, "security", "SDC_DEPTH_LIMIT_EXCEEDED",
                    "QuestionnaireResponse exceeds maximum nesting depth");
        }
        for (QuestionnaireResponse.QuestionnaireResponseItemComponent item : items) {
            if (++visited[0] > MAX_TOTAL_ITEMS) {
                throw new EReferralMessageValidationException(
                        422, "security", "SDC_ITEM_LIMIT_EXCEEDED",
                        "QuestionnaireResponse exceeds maximum allowed item count");
            }
            String linkId = item.getLinkId();
            String label = linkId != null && translatedLabels.containsKey(linkId)
                    ? translatedLabels.get(linkId)
                    : (item.getText() != null ? item.getText() : Objects.toString(linkId, ""));
            assertSafeRespondentText(label);
            List<String> values = new ArrayList<>();
            boolean incomplete = false;
            List<QuestionnaireResponse.QuestionnaireResponseItemComponent> nestedAnswerItems = new ArrayList<>();
            for (QuestionnaireResponse.QuestionnaireResponseItemAnswerComponent ans : item.getAnswer()) {
                String formatted = formatAnswerValue(ans.getValue());
                boolean isText = formatted != null && !formatted.isBlank();
                if (isText) {
                    assertSafeRespondentText(formatted);
                    values.add(formatted);
                }
                // The title of a file is among the values, the file itself is not. A number may lack its unit.
                incomplete |= ans.hasValue() && (!isText || ans.getValue() instanceof Attachment
                        || ans.getValue() instanceof Quantity q && unitOf(q) == null);
                if (!ans.getItem().isEmpty()) {
                    nestedAnswerItems.addAll(ans.getItem());
                }
            }
            if (!values.isEmpty() || incomplete) {
                out.add(new ExtractedAnswer(linkId, label, values, incomplete));
            }
            if (!nestedAnswerItems.isEmpty()) {
                collectExtracted(nestedAnswerItems, translatedLabels, out, depth + 1, visited);
            }
            if (!item.getItem().isEmpty()) {
                collectExtracted(item.getItem(), translatedLabels, out, depth + 1, visited);
            }
        }
    }

    private void indexTranslatedLabels(
            List<Questionnaire.QuestionnaireItemComponent> items,
            String lang,
            Map<String, String> out,
            int depth,
            int[] visited) {
        if (items == null) {
            return;
        }
        if (depth > MAX_NESTING_DEPTH) {
            throw new EReferralMessageValidationException(
                    422, "security", "SDC_DEPTH_LIMIT_EXCEEDED",
                    "Questionnaire exceeds maximum nesting depth");
        }
        for (Questionnaire.QuestionnaireItemComponent item : items) {
            if (++visited[0] > MAX_TOTAL_ITEMS) {
                throw new EReferralMessageValidationException(
                        422, "security", "SDC_ITEM_LIMIT_EXCEEDED",
                        "Questionnaire exceeds maximum allowed item count");
            }
            if (item.getLinkId() != null && !item.getLinkId().isBlank()) {
                out.put(item.getLinkId(), resolveItemLabel(item, lang));
            }
            if (!item.getItem().isEmpty()) {
                indexTranslatedLabels(item.getItem(), lang, out, depth + 1, visited);
            }
        }
    }

    private static String formatAnswerValue(Type value) {
        if (value == null) {
            return null;
        }
        if (value instanceof StringType s) {
            return s.getValue();
        }
        if (value instanceof BooleanType b) {
            return b.getValueAsString();
        }
        if (value instanceof IntegerType i) {
            return i.getValueAsString();
        }
        if (value instanceof DecimalType d) {
            BigDecimal bd = d.getValue();
            return bd != null ? bd.toPlainString() : null;
        }
        if (value instanceof DateType dt) {
            return dt.getValueAsString();
        }
        if (value instanceof DateTimeType dtt) {
            return dtt.getValueAsString();
        }
        if (value instanceof Coding c) {
            return c.getDisplay() != null && !c.getDisplay().isBlank() ? c.getDisplay() : c.getCode();
        }
        if (value instanceof Quantity q) {
            // The comparator changes what the number means: "< 15" is not "15".
            String comparator = q.getComparator() != null ? q.getComparator().toCode() + " " : "";
            String unit = Objects.toString(unitOf(q), "");
            return q.getValue() != null
                    ? comparator + q.getValue().toPlainString() + (unit.isEmpty() ? "" : " " + unit) : null;
        }
        if (value instanceof Reference r) {
            return r.getDisplay() != null && !r.getDisplay().isBlank() ? r.getDisplay() : r.getReference();
        }
        if (value instanceof Attachment a) {
            // Only a name: one that looks like markup is left out and must not stop the whole referral.
            String title = Objects.toString(a.getTitle(), "");
            return UNSAFE_CONTENT_PATTERN.matcher(title).find() ? null : title;
        }
        return value.primitiveValue();
    }

    /**
     * The unit to write behind a number: the text of the sender or, without one, a UCUM code. It is empty when the
     * number has no unit, because "3 1" would be read as another number, and {@code null} when the unit has only a
     * code that CARLOS cannot read.
     */
    private static String unitOf(Quantity q) {
        String text = Objects.toString(q.getUnit(), "").trim();
        if (!text.isEmpty() && !"1".equals(text)) {
            return text;
        }
        String code = Objects.toString(q.getCode(), "");
        if (UCUM_NO_UNIT.matcher(code).matches()) {
            return "";
        }
        return UCUM_SYSTEM.equals(q.getSystem()) ? code : null;
    }

    private static String normalizeLanguage(Locale locale) {
        if (locale != null && "fr".equals(locale.getLanguage().toLowerCase(Locale.ROOT))) {
            return "fr";
        }
        return "en";
    }
}
