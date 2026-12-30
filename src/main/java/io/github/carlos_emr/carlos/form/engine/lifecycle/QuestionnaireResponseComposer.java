/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import ca.uhn.fhir.context.FhirContext;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.hl7.fhir.r4.model.Base64BinaryType;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.DecimalType;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.QuestionnaireResponse.QuestionnaireResponseItemComponent;
import org.hl7.fhir.r4.model.QuestionnaireResponse.QuestionnaireResponseStatus;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Type;

/**
 * One saved revision as a FHIR R4 QuestionnaireResponse that names the exact Questionnaire and release. Items follow the
 * Questionnaire: a group for each page, repeating groups once for each row, questions without an answer left out. A stored
 * value that has no answer in the Questionnaire is not dropped: it is disclosed in an extension.
 */
public final class QuestionnaireResponseComposer {
    static final String BASE = "https://carlos-emr.github.io/native-forms/";
    /**
     * On an item: the exact stored text of a value that the question type cannot express. The item then has no answer.
     * Blank text and text XML cannot carry use {@code valueBase64Binary}, here and in {@link #UNDISPLAYED_VALUE}.
     */
    static final String STORED_VALUE = BASE + "StructureDefinition/stored-value";
    /** On the response: a recorded value without a question, with {@code field}, {@code label} and {@code value}. */
    static final String UNDISPLAYED_VALUE = BASE + "StructureDefinition/undisplayed-value";
    /** On the response: true when the source of an older record does not say whether the form was completed. */
    static final String COMPLETION_UNKNOWN = BASE + "StructureDefinition/completion-unknown";
    private static final FhirContext FHIR = FhirContext.forR4Cached();

    private QuestionnaireResponseComposer() { }

    /**
     * Encode a validated chart capture with separate presenting and saving checksums.
     * The caller is responsible for authorization and capture validation.
     *
     * @param exported ExportedForm from the authorized mapped record or engine snapshot
     * @return byte[] containing the UTF-8 R4 QuestionnaireResponse JSON
     */
    public static byte[] captured(ExportedForm exported) {
        return FhirJsonCompatibility.encode(FHIR, capturedResponse(exported)).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Encode the same authorized revision and release checksums as {@link #captured(ExportedForm)} in FHIR XML.
     *
     * @param exported ExportedForm from the authorized mapped record or engine snapshot
     * @return byte[] containing the UTF-8 R4 QuestionnaireResponse XML
     */
    public static byte[] capturedXml(ExportedForm exported) {
        return FHIR.newXmlParser().encodeResourceToString(capturedResponse(exported)).getBytes(StandardCharsets.UTF_8);
    }

    private static QuestionnaireResponse capturedResponse(ExportedForm exported) {
        var plan = exported.plan();
        var record = exported.record();
        var response = compose(plan, plan.alternate(), record, exported.zone(), exported.amended());
        var source = new Extension(BASE + "StructureDefinition/exported-form");
        source.addExtension("name", new StringType(plan.title()));
        source.addExtension("edition", new StringType(plan.edition()));
        source.addExtension("manifestSha256", new StringType(plan.manifest()));
        if (record.manifest() != null) source.addExtension("savedManifestSha256", new StringType(record.manifest()));
        response.addExtension(source);
        return response;
    }

    /**
     * Encode one already authorized form for its single-record download.
     *
     * @param exported ExportedForm with the presentation plan and amendment status
     * @return String containing the FHIR R4 QuestionnaireResponse JSON
     */
    public static String json(ExportedForm exported) {
        return FhirJsonCompatibility.encode(FHIR, compose(exported.plan(), exported.plan().alternate(), exported.record(), exported.zone(), exported.amended()));
    }

    /**
     * Encode a revision with no known amendment.
     *
     * @param plan FormPlan presenting the authorized record
     * @param alternate String id of the alternate or null for the primary definition
     * @param record StoredRecord containing the authorized answers
     * @param zone ZoneId of the clinical timestamps
     * @return String containing the FHIR R4 QuestionnaireResponse JSON
     */
    public static String json(FormPlan plan, String alternate, StoredRecord record, ZoneId zone) {
        return FhirJsonCompatibility.encode(FHIR, compose(plan, alternate, record, zone, false));
    }

    private static QuestionnaireResponse compose(FormPlan plan, String alternate, StoredRecord record, ZoneId zone, boolean amended) {
        var response = new QuestionnaireResponse();
        response.setQuestionnaire(BASE + "Questionnaire/" + plan.id() + (alternate == null ? "" : "-" + alternate) + "|" + plan.release());
        response.setIdentifier(new Identifier().setSystem(BASE + "record/" + record.ref().source()).setValue(Integer.toString(record.ref().id())));
        // R4 requires a status. A saved record of an older form is a finished chart entry even when nothing says so.
        if (Boolean.FALSE.equals(record.complete())) response.setStatus(QuestionnaireResponseStatus.INPROGRESS);
        else if (amended && Boolean.TRUE.equals(record.complete())) response.setStatus(QuestionnaireResponseStatus.AMENDED);
        else response.setStatus(QuestionnaireResponseStatus.COMPLETED);
        if (record.complete() == null) response.addExtension(new Extension(COMPLETION_UNKNOWN, new BooleanType(true)));
        response.setSubject(new Reference("Patient/" + record.demographicNo()));
        LocalDateTime authored = record.edited() == null ? record.created() : record.edited();
        if (authored != null) response.setAuthoredElement(new DateTimeType(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(authored.withNano(0).atZone(zone))));
        if (record.author() != null && record.author().matches("[A-Za-z0-9.-]{1,64}")) response.setAuthor(new Reference("Practitioner/" + record.author()));

        int number = 0;
        for (FormPlan.Page page : plan.pages()) {
            // The Questionnaire numbers its pages. The id of the page is a name of the layout, which no other program reads.
            var item = new QuestionnaireResponseItemComponent().setLinkId("page-" + ++number);
            children(plan, page.id(), record.answers(), item.getItem());
            if (item.hasItem()) response.addItem(item);
        }
        for (StoredRecord.Undisplayed kept : record.undisplayed()) {
            var disclosed = new Extension(UNDISPLAYED_VALUE);
            disclosed.addExtension(new Extension("field", new StringType(kept.column())));
            if (kept.label() != null && !kept.label().isBlank()) disclosed.addExtension(new Extension("label", new StringType(kept.label())));
            disclosed.addExtension(new Extension("value", stored(kept.text())));
            response.addExtension(disclosed);
        }
        return response;
    }

    /** Questions and groups of one page in Questionnaire order. A repeating group is where its first question is. */
    private static void children(FormPlan plan, String page, Answers answers, List<QuestionnaireResponseItemComponent> target) {
        var groups = new LinkedHashSet<String>();
        for (Question question : plan.questions().values()) {
            if (!page.equals(question.page())) continue;
            if (question.group() == null) {
                QuestionnaireResponseItemComponent item = item(question, answers.values().get(question.linkId()));
                if (item != null) target.add(item);
            } else if (groups.add(question.group())) {
                target.addAll(rows(plan, plan.groups().get(question.group()), answers));
            }
        }
    }

    /** One item for each row in the recorded order. A row without any answer still counts: it was recorded. */
    private static List<QuestionnaireResponseItemComponent> rows(FormPlan plan, FormPlan.Group group, Answers answers) {
        var items = new ArrayList<QuestionnaireResponseItemComponent>();
        for (Answers.Row row : answers.rows().getOrDefault(group.linkId(), List.of())) {
            var item = new QuestionnaireResponseItemComponent().setLinkId(group.linkId());
            if (group.text() != null && !group.text().isBlank()) item.setText(group.text());
            for (String linkId : group.items()) {
                QuestionnaireResponseItemComponent answer = item(plan.questions().get(linkId), row.values().get(linkId));
                if (answer != null) item.addItem(answer);
            }
            items.add(item);
        }
        return items;
    }

    private static QuestionnaireResponseItemComponent item(Question question, Answer answer) {
        if (answer == null || !answer.isRecorded()) return null;
        var item = new QuestionnaireResponseItemComponent().setLinkId(question.linkId());
        if (question.text() != null && !question.text().isBlank()) item.setText(question.text());
        // A box without its tick was never answered, so its stored zero must not reach another system as a No.
        boolean isAnswer = answer.state() == Answer.State.VALUE && !(question.isTick() && answer.equals(Answer.NO));
        Type value = isAnswer ? value(question, answer.text()) : null;
        if (value == null) item.addExtension(new Extension(STORED_VALUE, stored(answer.text())));
        else item.addAnswer().setValue(value);
        return item;
    }

    /** Null when the text is not a value of the question type, so that nothing is ever converted silently. */
    private static Type value(Question question, String text) {
        if (needsBinary(text)) return null;
        return switch (question.type()) {
            case BOOLEAN -> Map.<String, Type>of("true", new BooleanType(true), "false", new BooleanType(false)).get(text);
            case STRING, TEXT -> new StringType(text);
            case DATE -> date(text);
            case DECIMAL -> decimal(text);
            case CHOICE -> question.options().stream().filter(option -> option.code().equals(text)).findFirst()
                    .map(option -> new Coding(option.system(), option.code(), option.display())).orElse(null);
        };
    }

    /** Older database text can contain characters forbidden in XML 1.0. JSON also omits blank primitives. */
    private static boolean needsBinary(String text) {
        return text.isBlank() || text.codePoints().anyMatch(ch ->
                ch < 0x20 && ch != '\t' && ch != '\n' && ch != '\r' || ch == 0xfffe || ch == 0xffff);
    }

    private static Type stored(String text) {
        return needsBinary(text) ? new Base64BinaryType(text.getBytes(StandardCharsets.UTF_8)) : new StringType(text);
    }

    private static Type date(String text) {
        try {
            return LocalDate.parse(text).toString().equals(text) ? new DateType(text) : null;
        } catch (DateTimeParseException other) {
            return null;
        }
    }

    /** Keeps trailing zeros: 7.0 and 7 were not measured alike. */
    private static Type decimal(String text) {
        if (!text.matches("-?(0|[1-9][0-9]{0,30})([.][0-9]{1,30})?")) return null;
        return new DecimalType(new BigDecimal(text));
    }
}
