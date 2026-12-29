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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportFieldAssessmentDto.Outcome;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportMappingReviewException;
import java.io.IOException;
import java.time.*;
import java.util.*;

/**
 * A native chart document retains its own dates, source author, reviewer and complete metadata.
 * Its content is the attached stored file, or for an Add HTML or Add Link document the HTML the
 * chart renders from {@code document.docxml}, exported as Content/TextContent.
 */
public final class CdsExportNativeReportMapper {
    private static final Set<String> CLASSES =
            Set.of(
                    "Diagnostic Imaging Report",
                    "Diagnostic Test Report",
                    "Cardio Respiratory Report",
                    "Medical Records Report",
                    "Consultant Report",
                    "Lab Report",
                    "Other Letter");

    /** Reports/Notes: text32K in the schema, 32,000 characters in the migration dictionary. */
    static final int NOTES_LENGTH = CdsExportReportContext.NOTES_LENGTH;

    /**
     * @param companion the text of the report's companion record when its source context is
     *     longer than Notes ({@link CdsExportReportContext}), otherwise null
     */
    public record Result(
            Map<String, String> text,
            Map<String, CdsExportDateDto> dates,
            CdsExportPublicProviderDto reviewer,
            CdsExportDateDto reviewDate,
            Map<CdsExportNativeFieldKeyDto, CdsExportFieldAssessmentDto> fields,
            List<CdsExportCapturedTextRowDto> rows,
            List<Reviewed> additionalReviewers,
            String companion) {
        public Result {
            text = Map.copyOf(text);
            dates = Map.copyOf(dates);
            fields = Map.copyOf(fields);
            rows = List.copyOf(rows);
            additionalReviewers = List.copyOf(additionalReviewers);
        }

        public Result(
                Map<String, String> text,
                Map<String, CdsExportDateDto> dates,
                CdsExportPublicProviderDto reviewer,
                CdsExportDateDto reviewDate,
                Map<CdsExportNativeFieldKeyDto, CdsExportFieldAssessmentDto> fields,
                List<CdsExportCapturedTextRowDto> rows,
                List<Reviewed> additionalReviewers) {
            this(text, dates, reviewer, reviewDate, fields, rows, additionalReviewers, null);
        }

        public Result(
                Map<String, String> text,
                Map<String, CdsExportDateDto> dates,
                CdsExportPublicProviderDto reviewer,
                CdsExportDateDto reviewDate,
                Map<CdsExportNativeFieldKeyDto, CdsExportFieldAssessmentDto> fields,
                List<CdsExportCapturedTextRowDto> rows) {
            this(text, dates, reviewer, reviewDate, fields, rows, List.of());
        }

        @Override
        public String toString() {
            return "CdsExportNativeReportMapper.Result[protected]";
        }
    }

    /** One more ReportReviewed after the document's first reviewer: who, and on which date. */
    public record Reviewed(CdsExportPublicProviderDto provider, CdsExportDateDto date) {
        @Override
        public String toString() {
            return "Reviewed[protected]";
        }
    }

    /**
     * The report's own content: the attached stored file, or the HTML the chart renders from
     * {@code document.docxml} (an Add HTML or Add Link document), which is exported as text.
     */
    public record Content(String filePath, String extension, boolean storedHtml) {
        /** A stored file attached at {@code filePath}, declared as {@code extension}. */
        public static Content file(String filePath, String extension) {
            return new Content(filePath, extension, false);
        }

        /** The document's stored HTML, exported as Content/TextContent. */
        public static Content html() {
            return new Content(null, "html", true);
        }
    }

    public Result map(
            int patient,
            CdsExportCapturedTextRowDto document,
            CdsExportCapturedTextRowDto link,
            Content content,
            Map<String, CdsExportCapturedTextRowDto> providers,
            ZoneId zone)
            throws IOException {
        return map(
                patient,
                document,
                link,
                content,
                providers,
                zone,
                CdsExportInboxReviewMapper.Reviews.NONE);
    }

    /**
     * Maps one document with the reviews recorded beside it ({@code document_review},
     * {@code DocumentExtraReviewer}) and the acknowledgements of its inbox routes, decided by
     * {@link CdsExportInboxReviewMapper#report()}. Each becomes one more ReportReviewed after
     * the first reviewer ({@code document.reviewer}); a review naming the same provider on the
     * same date as an earlier one would repeat that element and is not written again. Those rows
     * travel whole in Notes, which keeps the exact review times the date-only element cannot,
     * and every inbox comment.
     */
    public Result map(
            int patient,
            CdsExportCapturedTextRowDto document,
            CdsExportCapturedTextRowDto link,
            Content content,
            Map<String, CdsExportCapturedTextRowDto> providers,
            ZoneId zone,
            CdsExportInboxReviewMapper.Reviews reviews)
            throws IOException {
        // Without a live program check, a document restricted to a program is held.
        return map(patient, document, link, content, providers, zone, reviews, program -> false);
    }

    /**
     * As {@link #map(int, CdsExportCapturedTextRowDto, CdsExportCapturedTextRowDto, Content, Map,
     * ZoneId, CdsExportInboxReviewMapper.Reviews)}, for a document the chart may show only inside
     * a program. {@code readableProgram} is a fresh answer to whether every exporting identity
     * works in that program; the document is held when it is false.
     */
    public Result map(
            int patient,
            CdsExportCapturedTextRowDto document,
            CdsExportCapturedTextRowDto link,
            Content content,
            Map<String, CdsExportCapturedTextRowDto> providers,
            ZoneId zone,
            CdsExportInboxReviewMapper.Reviews reviews,
            java.util.function.Predicate<String> readableProgram)
            throws IOException {
        java.util.Objects.requireNonNull(reviews);
        java.util.Objects.requireNonNull(readableProgram);
        if (patient < 1
                || content == null
                || !document.table().equals("document")
                || !link.table().equals("ctl_document")
                || !Integer.toString(patient).equals(link.fields().get("module_id"))
                || !"demographic".equals(link.fields().get("module"))
                || !Objects.equals(
                        document.fields().get("document_no"), link.fields().get("document_no"))
                || content.extension() == null
                || !content.extension().matches("[a-z0-9]{1,12}")
                || (content.storedHtml()
                        ? content.filePath() != null
                        : content.filePath() == null
                                || !content.filePath()
                                        .matches("Reports/[0-9a-f]{64}\\.[a-z0-9]{1,12}"))) invalid();
        var source = document.fields();
        var representation = CdsExportDocumentRepresentation.of(source, link.fields());
        // A removed document never reaches the mapper: it is accounted as not exported.
        if (representation == CdsExportDocumentRepresentation.REMOVED
                || representation == CdsExportDocumentRepresentation.FILE && content.storedHtml()
                || representation == CdsExportDocumentRepresentation.STORED_HTML
                        && !content.storedHtml()) invalid();
        // Every link that is not deleted is the chart's own link, whatever its status says (the
        // chart's list reads only the document's status), and a document status other than D
        // is shown as any other: both statuses stay exact in Notes with their rows.
        String html = content.storedHtml() ? source.get("docxml") : null;
        // Stored HTML is exported exactly as it is stored, blank included. The Add HTML form
        // refuses only an empty body, so a body of spaces or line breaks is a document a user
        // saved: it has a description, a type and dates in the chart's list even though opening
        // it shows nothing (ManageDocumentController.display renders docxml only when it is not
        // blank). A character XML cannot carry is written in TextContent as U+FFFD
        // (CdsExportXmlText) and the exact HTML then stays in the Notes context as well.
        String shown = html == null ? null : CdsExportXmlText.element(html);
        boolean exactInContext = html != null && !shown.equals(html);
        // Its restriction and program travel in Notes with every other document column.
        String program = restrictedProgram(source);
        if (program != null && !readableProgram.test(program))
            review(CdsExportDocumentSourceReader.PROGRAM_HOLD);
        // A content precision on a document no applied import accounts for (the REST document
        // API stores whatever precision its caller sends) is exported as the chart shows the
        // document: the chart shows contentdatetime when there is one and the precision only in
        // its place (EDoc.getContentDateTimeDisplay). The importer stores no content time for a
        // partial date, so none is invented; the precision stays exact in Notes with its row.
        var text = new LinkedHashMap<String, String>();
        var dates = new LinkedHashMap<String, CdsExportDateDto>();
        var fields = new LinkedHashMap<CdsExportNativeFieldKeyDto, CdsExportFieldAssessmentDto>();
        var rows = new ArrayList<CdsExportCapturedTextRowDto>(List.of(document, link));
        for (var row : rows) {
            var state = new CdsExportNativeFieldAssessments(row, fields);
            for (var entry : row.fields().entrySet()) {
                if (html != null && row == document && entry.getKey().equals("docxml")) {
                    state.set(
                            "docxml",
                            Outcome.MAPPED,
                            exactInContext ? "Reports/Notes" : "Reports/Content",
                            exactInContext
                                    ? "STORED_HTML_IN_CONTENT_WITH_U_FFFD_EXACT_IN_SOURCE_CONTEXT"
                                    : "EXACT_STORED_HTML_DOCUMENT_CONTENT");
                    continue;
                }
                // No column is refused for its size or characters: every one of them is a short
                // varchar, and Notes writes a character XML cannot carry as its JSON escape.
                state.set(
                        entry.getKey(),
                        Outcome.MAPPED,
                        "Reports/Notes",
                        "EXACT_NATIVE_DOCUMENT_SOURCE_CONTEXT");
            }
        }
        // Media is left out: nothing in the document row records how it was received (a
        // scanned paper letter, a fax and an upload look alike). report_media, which only the
        // REST document API writes and which has no defined code list, stays in Notes.
        if (html != null) {
            text.put("Format", "Text");
            text.put("FileExtensionAndVersion", content.extension());
            text.put("TextContent", shown);
        } else {
            text.put("Format", "Binary");
            text.put("FileExtensionAndVersion", content.extension());
            text.put("FilePath", content.filePath());
        }
        String classification = source.get("docClass");
        if (classification == null || classification.isEmpty() || !CLASSES.contains(classification))
            classification = classify(source.get("doctype"));
        text.put("Class", classification);
        String subclass = source.get("docSubClass");
        if (subclass == null || subclass.isEmpty()) subclass = source.get("doctype");
        if (subclass != null
                && !subclass.isEmpty()
                && CdsExportNativeFieldAssessments.legal(subclass, 60))
            text.put("SubClass", subclass);
        var details = new LinkedHashMap<String, Object>();
        details.put("version", 1);
        if (html == null) details.put("document", source);
        else {
            // The stored HTML is the report's Content; the rest of the row is its context.
            var context = new LinkedHashMap<>(source);
            if (!exactInContext) context.remove("docxml");
            details.put("document", context);
            details.put(
                    "content",
                    exactInContext
                            ? "document.docxml, with U+FFFD for each character XML cannot carry"
                            : "document.docxml");
        }
        details.put("link", link.fields());
        for (var entry :
                Map.of("receivedDate", "ReceivedDateTime", "sent_date_time", "SentDateTime")
                        .entrySet()) {
            String value = source.get(entry.getKey());
            var time = CdsExportNativeHistoryMapper.storedClock(value, zone);
            if (time != null) dates.put(entry.getValue(), time);
        }
        // The report's event is the date the clinician recorded (observationdate), as the legacy
        // exporter wrote it. contentdatetime is the instant the file entered CARLOS
        // (EDoc.preliminaryProcessing), which for a scanned or faxed letter is days or years
        // later: it is the receipt time, never the clinical event, and a difference between the
        // two is normal rather than a conflict. Both stay in the document source context.
        String observed = source.get("observationdate");
        var eventTime = CdsExportNativeHistoryMapper.storedClock(observed, zone);
        if (eventTime != null) dates.put("EventDateTime", eventTime);
        String filed = source.get("contentdatetime");
        var filedTime = CdsExportNativeHistoryMapper.storedClock(filed, zone);
        if (filedTime != null) dates.putIfAbsent("ReceivedDateTime", filedTime);
        for (var entry :
                Map.of("source", "SourceAuthorPhysician", "sourceFacility", "SourceFacility")
                        .entrySet()) {
            String value = source.get(entry.getKey());
            // AuthorFreeText and SourceFacility are text120. The columns are no longer than that,
            // so only a character XML cannot carry keeps a value out of its element; it stays
            // exact in Notes with the rest of the row and holds nothing.
            if (value != null
                    && !value.isEmpty()
                    && CdsExportNativeFieldAssessments.legal(value, 120))
                text.put(entry.getValue(), value);
        }
        CdsExportPublicProviderDto reviewer = null;
        CdsExportDateDto reviewDate = null;
        String reviewerId = source.get("reviewer"), reviewed = source.get("reviewdatetime");
        // A migrated reviewer number without a provider row stays exact in the document
        // context; it cannot assert a named reviewer, and must not hold the chart.
        if (reviewerId != null && !reviewerId.isEmpty() && !reviewerId.equals("0")
                && providers.containsKey(reviewerId)) {
            var provider = providers.get(reviewerId);
            var mapped =
                    new CdsExportPublicProviderMapper()
                            .map(provider, CdsExportPublicProviderMapper.Target.REPORT_REVIEWER);
            if (!mapped.representable())
                review("CDS_EXPORT_NATIVE_REPORT_REVIEWER_REQUIRES_REVIEW");
            fields.putAll(mapped.fields());
            rows.add(provider);
            reviewer = mapped.value();
            var publicReviewer = new LinkedHashMap<String, String>();
            publicReviewer.put("firstName", reviewer.firstName());
            publicReviewer.put("lastName", reviewer.lastName());
            if (reviewer.ohipNumber() != null) publicReviewer.put("ohip", reviewer.ohipNumber());
            details.put("publicReviewer", publicReviewer);
            var clock = CdsExportNativeHistoryMapper.storedClock(reviewed, zone);
            if (clock != null) {
                reviewDate =
                        new CdsExportDateDto(
                                CdsExportDateDto.Precision.DATE, clock.lexical().substring(0, 10));
            } else {
                // The standard reviewer requires a date; retain undated public reviewer details
                // in Notes instead of inventing a review date or claiming a missing wire field.
                mapped.fields()
                        .forEach(
                                (key, assessment) ->
                                        fields.put(
                                                key,
                                                new CdsExportFieldAssessmentDto(
                                                        assessment.presence(),
                                                        assessment.outcome(),
                                                        "Reports/Notes",
                                                        "UNDATED_PUBLIC_REVIEWER_IN_SOURCE_CONTEXT")));
            }
        }
        // The first reviewer's element is written first; a later review of the same provider on
        // the same date would repeat it.
        var additional = new ArrayList<Reviewed>();
        var written = new HashSet<String>();
        if (reviewer != null && reviewDate != null)
            written.add(reviewerId + "\u0000" + reviewDate.lexical());
        for (var review : reviews.reviewers()) {
            var date =
                    new CdsExportDateDto(
                            CdsExportDateDto.Precision.DATE,
                            review.reviewed().lexical().substring(0, 10));
            if (written.add(review.providerNo() + "\u0000" + date.lexical()))
                additional.add(new Reviewed(review.provider(), date));
        }
        fields.putAll(reviews.fields());
        var present = new HashSet<String>();
        for (var row : rows) present.add(row.table() + "/" + row.recordKey());
        for (var row : reviews.rows())
            if (present.add(row.table() + "/" + row.recordKey())) rows.add(row);
        if (!reviews.carried().isEmpty()) {
            var carried = new ArrayList<Map<String, Object>>();
            for (var row : reviews.carried()) {
                // Fixed key order, so an unchanged chart produces the same Notes bytes.
                var entry = new LinkedHashMap<String, Object>();
                entry.put(
                        "table",
                        row.table().equals(CdsExportDocumentRouteSourceReader.TABLE)
                                ? "providerLabRouting"
                                : row.table());
                entry.put("fields", new TreeMap<>(row.fields()));
                carried.add(entry);
            }
            details.put("reviews", carried);
            var named = new LinkedHashMap<String, Object>();
            reviews.providers()
                    .forEach(
                            (number, value) -> {
                                var publicReviewer = new LinkedHashMap<String, String>();
                                publicReviewer.put("firstName", value.firstName());
                                publicReviewer.put("lastName", value.lastName());
                                if (value.ohipNumber() != null)
                                    publicReviewer.put("ohip", value.ohipNumber());
                                named.put(number, publicReviewer);
                            });
            if (!named.isEmpty()) details.put("reviewers", named);
        }
        // Notes is the only free text of a Reports record and the category has no ResidualInfo,
        // so the dictionary's 32,000 characters are the room there is. The document and link rows
        // always fit (short varchars); the review rows of a document routed to dozens of
        // providers can pass it. Nothing is cut and nobody is held: the complete context then
        // travels in the report's companion record (CdsExportReportContext).
        var notes =
                CdsExportReportContext.notes(
                        "",
                        "[CARLOS native report source context]\n"
                                + CdsExportResidualJson.text(
                                        JsonMapper.builder().build().writeValueAsString(details)),
                        CdsExportReportContext.id("document", source.get("document_no")));
        text.put("Notes", notes.notes());
        return new Result(
                text, dates, reviewer, reviewDate, fields, rows, additional, notes.companion());
    }

    public void write(Result result, CdsExportXmlComposer.ContentWriter xml) throws IOException {
        for (String name :
                List.of(
                        "Format",
                        "FileExtensionAndVersion",
                        "FilePath")) text(result, xml, name);
        if (result.text().containsKey("TextContent")) {
            xml.start("cds", "Content");
            xml.element("cds_dt", "TextContent", result.text().get("TextContent"));
            xml.end();
        }
        for (String name : List.of("Class", "SubClass")) text(result, xml, name);
        date(result, xml, "EventDateTime");
        date(result, xml, "ReceivedDateTime");
        if (result.text().containsKey("SourceAuthorPhysician")) {
            xml.start("cds", "SourceAuthorPhysician");
            xml.element("cds", "AuthorFreeText", result.text().get("SourceAuthorPhysician"));
            xml.end();
        }
        text(result, xml, "SourceFacility");
        if (result.reviewer() != null && result.reviewDate() != null)
            reviewed(xml, new Reviewed(result.reviewer(), result.reviewDate()));
        for (var review : result.additionalReviewers()) reviewed(xml, review);
        text(result, xml, "Notes");
        date(result, xml, "SentDateTime");
    }

    private static void reviewed(CdsExportXmlComposer.ContentWriter xml, Reviewed review)
            throws IOException {
        xml.start("cds", "ReportReviewed");
        reviewedContent(xml, review);
        xml.end();
    }

    /** The content of one ReportReviewed: the provider's public name, OHIP number and date. */
    static void reviewedContent(CdsExportXmlComposer.ContentWriter xml, Reviewed review)
            throws IOException {
        xml.start("cds", "Name");
        xml.element("cds_dt", "FirstName", review.provider().firstName());
        xml.element("cds_dt", "LastName", review.provider().lastName());
        xml.end();
        if (review.provider().ohipNumber() != null)
            xml.element("cds", "ReviewingOHIPPhysicianId", review.provider().ohipNumber());
        xml.start("cds", "DateTimeReportReviewed");
        CdsExportNativeHistoryXmlWriter.dateContents(xml, review.date());
        xml.end();
    }

    private static void text(Result result, CdsExportXmlComposer.ContentWriter xml, String name)
            throws IOException {
        if (result.text().containsKey(name)) xml.element("cds", name, result.text().get(name));
    }

    private static void date(Result result, CdsExportXmlComposer.ContentWriter xml, String name)
            throws IOException {
        if (result.dates().containsKey(name)) {
            xml.start("cds", name);
            CdsExportNativeHistoryXmlWriter.dateContents(xml, result.dates().get(name));
            xml.end();
        }
    }

    // FindSecBugs IMPROPER_UNICODE: Lower-cases a stored document type to choose the CDS report class, defaulting to Medical Records Report; a display classification, not an identity or authorization decision.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "lower-cases a stored document type to choose the CDS report class, defaulting to Medical Records Report; a display classification, not an identity or authorization decision")
    private static String classify(String type) {
        if (type == null) return "Medical Records Report";
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "consult", "consultation", "consultant" -> "Consultant Report";
            case "lab", "laboratory" -> "Lab Report";
            case "imaging", "radiology" -> "Diagnostic Imaging Report";
            case "diagnostic", "diagnostic test" -> "Diagnostic Test Report";
            case "cardiology", "cardio respiratory" -> "Cardio Respiratory Report";
            case "letter" -> "Other Letter";
            default -> "Medical Records Report";
        };
    }

    private static void invalid() throws IOException {
        throw new IOException("CDS_EXPORT_NATIVE_REPORT_SCOPE_INVALID");
    }

    /**
     * The program a document is shown only inside, or null when the chart shows it to every
     * provider who may read the chart: the flag clear, or no program ({@code NULL} or {@code -1}),
     * as EDocUtil program filtering and DocumentPatientLink decide. A legacy NULL flag beside a
     * program counts as restricted. Anything else is malformed and held.
     */
    static String restrictedProgram(Map<String, String> document)
            throws CdsExportMappingReviewException {
        String flag = document.get("restrictToProgram");
        String program = document.get("program_id");
        if (flag != null && !flag.equals("0") && !flag.equals("1"))
            review("CDS_EXPORT_NATIVE_REPORT_PROGRAM_REQUIRES_REVIEW");
        if ("0".equals(flag) || program == null || program.equals("-1")) return null;
        if (!program.matches("0|-?[1-9][0-9]{0,9}")
                || Long.parseLong(program) < Integer.MIN_VALUE
                || Long.parseLong(program) > Integer.MAX_VALUE)
            review("CDS_EXPORT_NATIVE_REPORT_PROGRAM_REQUIRES_REVIEW");
        return program;
    }

    private static void review(String code) throws CdsExportMappingReviewException {
        throw new CdsExportMappingReviewException(code);
    }
}
