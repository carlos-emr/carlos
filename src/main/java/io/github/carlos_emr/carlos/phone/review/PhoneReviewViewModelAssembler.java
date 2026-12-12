/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.phone.PhoneStorageCheck;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.ListName;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Query;
import io.github.carlos_emr.carlos.phone.review.PhoneReviewViewModel.Row;
import java.net.URI;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** Projects raw values to the selected list, redacting before grouping and paging. */
final class PhoneReviewViewModelAssembler {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int PAGE_SIZE = 50;
    private static final Set<String> RESTRICTED = Set.of("demographic", "demographicExt", "Contact",
            "provider", "property", "professionalSpecialists");
    private final Query query;
    private final boolean write;
    private final boolean demographics;
    private final Predicate<String> chartAccess;
    private final PhoneReviewDao.Reader reader;
    private record Group(String value, String reason, String hiddenPlace) {}
    private final Map<Group, Row> groups = new LinkedHashMap<>();
    private final List<Row> rows = new ArrayList<>();
    // Canonical values such as a clinic switchboard can recur across thousands of
    // rows. Bound the cache to this page request and never cache chart permissions here.
    private final Map<String, Boolean> shownAsStored = new java.util.HashMap<>();
    private long skipped;
    private long through;
    private boolean more;

    PhoneReviewViewModelAssembler(Query query, boolean write, boolean demographics,
                                  Predicate<String> chartAccess, PhoneReviewDao.Reader reader) {
        this.query = query;
        this.write = write;
        this.demographics = demographics;
        this.chartAccess = chartAccess;
        this.reader = reader;
    }

    private boolean visible(String table, String id) throws SQLException {
        return !RESTRICTED.contains(table) || demographics && reader.chartsAllowed(table, id, chartAccess);
    }

    private static String fieldName(PhoneField field) {
        if (field.xmlTag() != null) return field.xmlTag();
        return field.key() == null ? field.column() : field.key();
    }

    private static String tag(String xml, String name) {
        if (xml == null) return null;
        String value = PhoneStorageCheck.tagText(xml, name);
        // Never display adjacent fields even if the provider XML is malformed.
        return value == null || value.indexOf('<') >= 0 ? null : value;
    }

    void live(PhoneField field, String id, String value, String title) throws SQLException {
        if (field.xmlTag() != null) value = tag(value, field.xmlTag());
        String[] parts = field.store() == PhoneField.Store.DELIMITED_LIST && value != null
                ? value.split("\\|", -1) : new String[]{value};
        for (int i = 0; i < parts.length; i++) {
            String reason = reason(field, parts[i]);
            if (reason == null && query.record() == null) continue;
            String name = fieldName(field) + (parts.length == 1 ? "" : " [" + (i + 1) + "]");
            boolean allowed = visible(field.table(), id);
            if (query.record() != null && !allowed) continue;
            Row row = allowed ? new Row(field.table(), name, id, parts[i], null, reason, title, null, 1, false)
                    : hidden(field.table(), name, reason);
            if (query.group() && query.record() == null) {
                var key = new Group(row.before(), row.reason(), allowed ? null : row.table() + "." + row.field());
                groups.merge(key, row, (first, next) -> first.another());
            } else {
                add(row, 0);
            }
        }
    }

    private static Row hidden(String table, String field, String reason) {
        return new Row(table, field, null, null, null, reason, null, null, 1, true);
    }

    private String reason(PhoneField field, String value) {
        if (PhoneStorageCheck.notStoredValue(value, field)) {
            if (field.kind() == PhoneFieldKind.EXTENSION) return "phone.error.extensionNotDigits";
            var read = PhoneNumberParser.read(value, PhoneReadContext.of(field.kind(), PhoneRoute.FORM));
            if (read.refusal() == null) return "phone.review.format";
            return switch (read.refusal()) {
                case NOTE_BESIDE_NUMBER -> "phone.review.note";
                case DIGIT_COUNT -> "phone.review.digits";
                default -> read.refusal().messageKey();
            };
        }
        if (field.kind() != PhoneFieldKind.EXTENSION && PhoneNumber.isStoredShape(value)) {
            if (shownAsStored.size() >= 2048) shownAsStored.clear();
            if (shownAsStored.computeIfAbsent(value, text -> PhoneNumber.fromStored(text).isShownAsStored())) {
                return value.contains(";ext=") ? "phone.review.extension" : "phone.review.range";
            }
        }
        return null;
    }

    private static JsonNode parse(String json) {
        if (json != null) {
            try {
                return JSON.readTree(json);
            } catch (JsonProcessingException ignored) {
                // A malformed archive must never turn into raw JSON or a logged parser diagnostic.
            }
        }
        return JSON.createObjectNode();
    }

    void archive(long id, PhoneOriginalRow row, String when) throws SQLException {
        JsonNode detail = parse(row.detailJson());
        if ("run".equals(row.kind())) {
            run(id, row.route(), when, detail);
            return;
        }
        for (PhoneField field : PhoneFields.contact()) {
            if (!field.table().equals(row.table())) continue;
            if (field.xmlTag() != null && "comments".equals(row.field())) {
                for (JsonNode part : detail.path(detail.has("tags") ? "tags" : "entries")) {
                    if (!field.xmlTag().equals(part.path("tag").asText())) continue;
                    item(id, row, field, fieldName(field), tag(row.before(), field.xmlTag()),
                            tag(row.after(), field.xmlTag()), part, part.path("fix").asText(null));
                }
            } else if (fieldName(field).equals(row.field()) && field.store() == PhoneField.Store.DELIMITED_LIST) {
                String[] before = Objects.toString(row.before(), "").split("\\|", -1);
                String[] after = Objects.toString(row.after(), "").split("\\|", -1);
                for (JsonNode part : detail.path("entries")) {
                    int position = part.path("entry").asInt() - 1;
                    if (position < 0 || position >= before.length || position >= after.length) continue;
                    item(id, row, field, fieldName(field) + " [" + (position + 1) + "]",
                            before[position], after[position], part, part.path("fix").asText(null));
                }
            } else if (fieldName(field).equals(row.field()) && field.xmlTag() == null) {
                item(id, row, field, row.field(), row.before(), row.after(), detail, row.fix());
            }
        }
    }

    private void item(long id, PhoneOriginalRow row, PhoneField field, String name, String before, String after,
                      JsonNode detail, String fix) throws SQLException {
        String kind = detail.path("kind").asText(row.kind());
        ListName list = query.list();
        boolean matches = switch (list) {
            case corrected -> "corrected".equals(kind);
            case typosFixed -> fix != null && !fix.isBlank();
            case areaCodeAdded -> ("completed".equals(kind) || detail.path("completed").asBoolean())
                    && reader.unchanged(field, row, detail.path("entry").asInt(), after);
            case notesMoved -> "text-moved".equals(kind);
            case notesNotKept -> "text-not-kept".equals(kind);
            case extensionDiffers -> detail.path("extensionDiffers").asBoolean()
                    || detail.path("extensionConflict").asBoolean();
            default -> detail.path(list.name()).asBoolean();
        };
        if (!matches) return;
        String reason = "phone.review." + list.name();
        if (!visible(row.table(), row.rowKey())) {
            add(hidden(row.table(), name, reason), id);
            return;
        }
        String text = list == ListName.typosFixed ? fix : null;
        if (list.notes()) text = moved(field, before, after, detail, row.route());
        String source = list == ListName.corrected ? source(detail.path("source").asText()) : null;
        add(new Row(row.table(), name, row.rowKey(), before, after, reason, text, source, 1, false), id);
    }

    private static String source(String url) {
        try {
            URI uri = URI.create(url);
            if ("https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null) return url;
        } catch (IllegalArgumentException ignored) {
            // Do not echo the malformed URL.
        }
        return null;
    }

    private static String moved(PhoneField field, String before, String after, JsonNode detail, String route) {
        if (detail.hasNonNull("movedText")) return detail.get("movedText").asText();
        if (after == null || after.isEmpty() || field.kind() == PhoneFieldKind.EXTENSION) return before;
        PhoneRoute origin = switch (route) {
            case "machine" -> PhoneRoute.MACHINE;
            case "cds-import" -> PhoneRoute.CDS_IMPORT;
            default -> PhoneRoute.CONVERSION;
        };
        String area = detail.path("completed").asBoolean() ? PhoneNumber.fromStored(after).areaCode() : null;
        var read = PhoneNumberParser.takeOut(before, new PhoneReadContext(field.kind(), origin, null, area));
        return Objects.toString(read.movedText(), before);
    }

    private void run(long id, String route, String when, JsonNode detail) {
        if (query.list() == ListName.clinicSql) {
            for (var finding : detail.path("clinicSqlFindings")) {
                add(new Row(finding.path("kind").asText(), finding.path("column").asText(), null,
                        finding.path("name").asText(""), finding.path("id").asText(), "phone.review.clinicSql",
                        when, null, 1, false), id);
            }
        } else if (query.list() == ListName.conversion) {
            String run = when + " · " + route + " #" + id;
            add(new Row("", "", null, run, "", "phone.review.changed", null, null,
                    detail.path("changed").asLong(), false), id);
            for (var entry : detail.path("byField")) {
                add(new Row(entry.path("table").asText(), entry.path("field").asText(), null, run,
                        entry.path("kind").asText(), "phone.review.conversion", null, null,
                        entry.path("count").asLong(), false), id);
            }
            detail.path("byFix").properties().forEach(entry -> add(new Row("", "", null, run, entry.getKey(),
                    "phone.review.typosFixed", null, null, entry.getValue().asLong(), false), id));
        }
    }

    private void add(Row row, long archiveId) {
        if (query.record() == null) {
            if (skipped++ < (long) (query.page() - 1) * PAGE_SIZE) return;
            // A single clinic or XML archive may describe several notes. Acknowledge only
            // complete archives, never silently advance across part of the next page.
            if (rows.size() >= PAGE_SIZE) {
                more = true;
                if (through == archiveId && query.list().notes()) through = 0;
                return;
            }
        }
        rows.add(row);
        through = archiveId;
    }

    boolean full() {
        return more;
    }

    PhoneReviewViewModel finish(String managedClinic) {
        for (Row row : groups.values()) add(row, 0);
        String editor = write && "clinic".equals(query.table()) && query.record() != null
                && query.record().equals(managedClinic) && Integer.parseInt(managedClinic) > 0
                ? "/admin/ManageClinic?expectedClinicId=" + managedClinic : null;
        return PhoneReviewViewModel.page(query, rows, more, through, write, editor);
    }
}
