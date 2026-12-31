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
package io.github.carlos_emr.carlos.form.engine.web;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.SerializableString;
import com.fasterxml.jackson.core.io.CharacterEscapes;
import com.fasterxml.jackson.core.io.SerializedString;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.io.Serial;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Turns an opened form into the page data of the specification (runtime.md, "Page data"). It decides nothing. */
@Component
public class FormPageAssembler {
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
    private static final DateTimeFormatter MOMENT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ObjectMapper SCRIPT = new ObjectMapper(new JsonFactory().setCharacterEscapes(new ScriptEscapes()));

    private final FactSource facts;
    private final OperationCatalogue operations;

    private final FormCatalog catalog;

    public FormPageAssembler(FactSource facts, OperationCatalogue operations) {
        this(facts, operations, null);
    }

    @Autowired
    public FormPageAssembler(FactSource facts, OperationCatalogue operations, FormCatalog catalog) {
        this.catalog = catalog;
        this.facts = facts;
        this.operations = operations;
    }

    /**
     * @param context context path of this application
     * @param view {@code edit}, {@code print} or {@code history}
     */
    public FormPage page(OpenedForm opened, String context, String view) {
        FormPlan plan = opened.plan();
        ResourceBundle texts = PageTexts.bundle(Locale.forLanguageTag(opened.language()));
        return new FormPage(title(plan, opened.language()), opened.language(), opened.demographicNo(), plan.printsPatientLine(),
                texts.getString("form.engine.page.noscript"),
                script(data(opened, context, view)), PageTexts.confidentiality());
    }

    ObjectNode data(OpenedForm opened, String context, String view) {
        FormPlan plan = opened.plan();
        ResourceBundle texts = PageTexts.bundle(Locale.forLanguageTag(opened.language()));
        ObjectNode data = JSON.objectNode().put("contract", 1).put("view", view);
        data.putObject("form").put("id", plan.id()).put("edition", plan.edition()).put("release", plan.release())
                .put("title", title(plan, opened.language())).put("language", opened.language()).put("manifest", plan.manifest())
                .put("entry", opened.entry());
        data.putObject("chart").put("demographicNo", Integer.toString(opened.demographicNo()));
        data.set("record", opened.record() == null ? newRecord(opened) : openRecord(opened));
        data.putObject("editor").put("token", opened.token()).put("readingToken", opened.readingToken());
        data.set("urls", urls(plan, opened.record(), opened.demographicNo(), context));
        data.set("questions", questions(plan));
        data.set("groups", groups(plan));
        data.set("layout", plan.layout());
        data.set("behaviour", plan.behaviour().browser());
        data.set("plots", plan.reports() == null || plan.reports().plots() == null ? JSON.objectNode() : plan.reports().plots());
        data.set("reports", reports(plan.reports()));
        if (catalog != null && opened.record() != null && opened.record().edited() != null && plan.manifest().equals(opened.record().manifest())) {
            catalog.printCorrection(plan.manifest()).ifPresent(target -> data.putObject("printCorrection")
                    .put("release", target.release()).put("manifest", target.manifest()));
        }
        if (opened.record() == null) data.putObject("answers").set("values", JSON.objectNode());
        else data.set("answers", AnswerCodec.answers(opened.record().answers()));
        data.withObjectProperty("answers").withObjectProperty("rows");
        data.set("initial", AnswerCodec.values(opened.initial()));
        data.set("waiting", texts(opened.waiting()));
        data.set("outdated", outdated(opened.outdated()));
        ArrayNode unavailable = data.putArray("unavailable");
        opened.unavailable().stream().sorted().forEach(unavailable::add);
        ArrayNode unreadable = data.putArray("unreadable");
        if (opened.record() != null) opened.record().unreadable().stream().sorted().forEach(unreadable::add);
        ObjectNode storedTexts = data.putObject("storedTexts");
        if (opened.record() != null) new TreeMap<>(opened.record().oneDigitTexts()).forEach(storedTexts::put);
        data.set("facts", value(opened.facts()));
        ObjectNode results = data.putObject("results");
        opened.results().forEach((name, result) -> results.set(name, result(result)));
        data.set("parameters", value(opened.parameters()));
        data.set("types", types(opened));
        data.set("links", links(plan, opened.links(), context));
        ArrayNode denied = data.putArray("denied");
        opened.denied().stream().sorted().forEach(denied::add);
        ArrayNode refresh = data.putArray("chartRefresh");
        opened.chartRefresh().forEach(change -> refresh.addObject().put("item", change.item()).put("label", change.label())
                .put("stored", change.stored()).put("chart", change.chart()).set("answer", AnswerCodec.values(Map.of(change.item(), change.answer())).get(change.item())));
        ArrayNode undisplayed = data.putArray("undisplayed");
        if (opened.record() != null) {
            String noDate = texts.getString("form.engine.value.noDate");
            opened.record().undisplayed().forEach(kept -> undisplayed.addObject().put("label", kept.label() == null ? kept.column() : kept.label())
                    .put("text", kept.noDate() ? noDate.replace("{0}", kept.text()) : kept.text()).put("group", kept.group().name().toLowerCase(Locale.ROOT)));
        }
        var notices = new ArrayList<OpenedForm.Notice>();
        if (view.equals("history") && opened.record() != null) notices.add(new OpenedForm.Notice("info", viewed(opened.record().edited(), texts)));
        notices.addAll(opened.notices());
        data.set("notices", notices(notices, context));
        OpenedForm.OfferedDraft draft = opened.draft();
        if (draft == null) data.putNull("draft");
        else data.set("draft", AnswerCodec.changes(draft.patch()).put("saved", moment(draft.saved())).put("page", draft.page()).put("isOlder", draft.isOlder())
                .put("notice", draft.notice()));
        ObjectNode messages = data.putObject("messages");
        messages(plan, opened.language(), messages);
        data.putObject("clinic").put("today", opened.today().toString())
                .put("now", opened.now().truncatedTo(ChronoUnit.SECONDS).toString()).put("timeZone", opened.zone().getId());
        return data;
    }

    /** The window looks like the one in which the form is edited, and both can be open. So it says what it is and which save it shows. */
    private static String viewed(LocalDateTime saved, ResourceBundle texts) {
        if (saved == null) return texts.getString("form.engine.notice.viewUndated");
        // Many original tables keep only the day of a save.
        String when = saved.toLocalTime().equals(LocalTime.MIDNIGHT) ? saved.toLocalDate().toString() : MINUTE.format(saved);
        return texts.getString("form.engine.notice.view").replace("{0}", when);
    }

    static ArrayNode notices(List<OpenedForm.Notice> notices) {
        return notices(notices, "");
    }

    static ArrayNode notices(List<OpenedForm.Notice> notices, String context) {
        ArrayNode list = JSON.arrayNode();
        notices.forEach(notice -> list.addObject()
                .put("severity", notice.severity())
                .put("text", notice.text())
                .put("url", notice.url() == null ? null : address(notice.url(), context)));
        return list;
    }

    static ArrayNode outdated(List<OpenedForm.Outdated> places) {
        ArrayNode list = JSON.arrayNode();
        places.forEach(place -> list.addObject().put("item", place.item()).put("row", place.row()));
        return list;
    }

    static ObjectNode texts(Map<String, String> texts) {
        ObjectNode node = JSON.objectNode();
        texts.forEach(node::put);
        return node;
    }

    static String title(FormPlan plan, String language) {
        return plan.registration().names().getOrDefault(language, plan.title());
    }

    private static ObjectNode newRecord(OpenedForm opened) {
        ObjectNode node = JSON.objectNode().putNull("id").put("isNew", true).put("isReadOnly", opened.token() == null).put("isLatest", true);
        return node.putNull("created").putNull("edited").putNull("author").put("origin", "carlos").putNull("complete").put("page", opened.page())
                .put("firstRelease", opened.plan().release());
    }

    private static ObjectNode openRecord(OpenedForm opened) {
        ObjectNode node = record(opened.record(), opened.page());
        // Without an editor token nothing can be saved, whatever the record itself allows.
        return opened.token() == null ? node.put("isReadOnly", true) : node;
    }

    static ObjectNode record(StoredRecord record, String page) {
        return JSON.objectNode().put("id", Integer.toString(record.ref().id())).put("isNew", false).put("isReadOnly", record.readOnly())
                .put("isLatest", record.latest()).put("created", moment(record.created())).put("edited", moment(record.edited()))
                .put("author", record.author()).put("origin", record.origin()).put("complete", record.complete()).put("page", page)
                .put("firstRelease", record.beginning().release());
    }

    /** Every address that the page uses, with the patient and form that the request log and the audit need. */
    static ObjectNode urls(FormPlan plan, StoredRecord record, int patient, String context) {
        String form = plan.id();
        // An alternate reader can number its records differently from the active primary release.
        String source = record == null ? null : record.ref().source();
        String id = record == null ? null : Integer.toString(record.ref().id());
        ObjectNode urls = JSON.objectNode();
        urls.put("save", context + FormUrls.address("/form/nativeSave", form, null, patient, null));
        urls.put("draft", context + FormUrls.address("/form/nativeDraft", form, null, patient, null));
        urls.put("invoke", context + FormUrls.address("/form/nativeInvoke", form, null, patient, null));
        urls.put("window", context + FormUrls.address("/form/nativeWindow", form, null, patient, null));
        urls.put("report", context + FormUrls.address("/form/nativeReport", form, source, patient, null));
        // The page appends the encoded path of the asset.
        urls.put("asset", context + asset(plan) + "&path=");
        urls.put("history", context + FormUrls.address(FormUrls.HISTORY, form, null, patient, null));
        urls.put("form", context + FormUrls.address(FormUrls.FORM, form, source, patient, id));
        urls.put("latest", context + FormUrls.address(FormUrls.FORM, form, null, patient, "latest"));
        urls.put("export", id == null ? null : context + FormUrls.address("/form/nativeExport", form, source, patient, id));
        return urls;
    }

    /** Files of this release. The path of one file follows. */
    private static String asset(FormPlan plan) {
        return FormUrls.add("/form/nativeAsset", "manifest", plan.manifest());
    }

    private static ObjectNode questions(FormPlan plan) {
        ObjectNode questions = JSON.objectNode();
        for (Question question : plan.questions().values()) {
            ObjectNode node = questions.putObject(question.linkId()).put("type", question.type().name().toLowerCase(Locale.ROOT))
                    .put("text", question.text()).put("page", question.page()).put("group", question.group());
            ArrayNode options = node.putArray("options");
            question.options().forEach(option -> options.addObject().put("code", option.code()).put("display", option.display()));
            node.put("required", question.required()).put("readOnly", question.readOnly());
            if (question.maxLength() > 0) node.put("maxLength", question.maxLength());
            else node.putNull("maxLength");
        }
        return questions;
    }

    private static ObjectNode groups(FormPlan plan) {
        ObjectNode groups = JSON.objectNode();
        for (FormPlan.Group group : plan.groups().values()) {
            ObjectNode node = groups.putObject(group.linkId()).put("text", group.text()).put("page", group.page());
            ArrayNode items = node.putArray("items");
            group.items().forEach(items::add);
            node.put("min", 0).put("max", group.maximum());
        }
        return groups;
    }

    /** Titles and conditions as the package wrote them: a text, a locale key or an expression that the browser evaluates. */
    private static ObjectNode reports(Reports reports) {
        ObjectNode node = JSON.objectNode();
        if (reports == null) return node;
        for (Reports.Report report : reports.reports().values()) {
            ObjectNode entry = node.putObject(report.id());
            entry.set("title", report.source().get("title"));
            entry.put("shows", report.showsUnsaved() ? "current" : "saved");
            ArrayNode selections = entry.putArray("selections");
            for (var selection : report.source().path("selections").properties()) {
                ObjectNode choice = selections.addObject().put("id", selection.getKey());
                choice.set("label", selection.getValue().get("label"));
                if (selection.getValue().has("when")) choice.set("when", selection.getValue().get("when"));
            }
        }
        return node;
    }

    /** A date and a number are text on the wire, so the browser is told which is which. */
    private ObjectNode types(OpenedForm opened) {
        ObjectNode types = JSON.objectNode();
        ObjectNode factTypes = types.putObject("facts");
        opened.facts().keySet().forEach(name -> type(factTypes, name, facts.type(name)));
        ObjectNode resultTypes = types.putObject("results");
        for (Behaviour.OperationUse use : opened.plan().behaviour().operations().values()) {
            ObjectNode fields = resultTypes.putObject(use.name());
            operations.find(use.operation()).ifPresent(operation -> operation.output().forEach((name, type) -> type(fields, name, type)));
        }
        ObjectNode parameterTypes = types.putObject("parameters");
        opened.plan().registration().parameters().forEach((name, parameter) -> type(parameterTypes, name, switch (parameter.type()) {
            case "integer" -> ValueType.DECIMAL;
            case "boolean" -> ValueType.BOOLEAN;
            case "date" -> ValueType.DATE;
            default -> ValueType.TEXT;
        }));
        return types;
    }

    private static void type(ObjectNode target, String name, ValueType type) {
        if (type != null && type != ValueType.TEXT) target.put(name, type.name().toLowerCase(Locale.ROOT));
    }

    /** @param addresses address by link name, as the engine gives it for this user and record. A link to a file of the package gets its address here. */
    static ObjectNode links(FormPlan plan, Map<String, String> addresses, String context) {
        ObjectNode links = JSON.objectNode();
        var all = new LinkedHashMap<>(addresses);
        plan.behaviour().links().forEach((name, link) -> {
            if (link.asset() != null) all.put(name, FormUrls.add(asset(plan), "path", link.asset()));
        });
        all.forEach((name, url) -> {
            String address = address(url, context);
            if (address == null) return;
            ObjectNode node = links.putObject(name).put("url", address);
            Behaviour.Link link = plan.behaviour().links().get(name);
            if (link != null && link.width() > 0) node.put("width", link.width());
            if (link != null && link.height() > 0) node.put("height", link.height());
        });
        return links;
    }

    /** An address of CARLOS or a published reference of the site. Anything else, such as a script address, gets no link. */
    static String address(String url, String context) {
        if (url == null) return null;
        if (url.startsWith("/")) return url.startsWith("//") || url.startsWith("/\\") ? null : context + url;
        return url.startsWith("https://") || url.startsWith("http://") ? url : null;
    }

    static ObjectNode result(OperationResult result) {
        ObjectNode node = JSON.objectNode().put("state", result.state().name().toLowerCase(Locale.ROOT));
        // Rows of a call that failed half way must not look like a complete answer.
        node.set("rows", result.state() == OperationResult.State.OK ? value(result.rows()) : JSON.arrayNode());
        return node.put("message", result.message());
    }

    private static JsonNode value(Object value) {
        return switch (value) {
            case null -> JSON.nullNode();
            case String text -> JSON.textNode(text);
            case Boolean flag -> JSON.booleanNode(flag);
            // A JSON number would be rounded by the browser.
            case BigDecimal number -> JSON.textNode(number.toPlainString());
            case Integer number -> JSON.textNode(number.toString());
            case Long number -> JSON.textNode(number.toString());
            case BigInteger number -> JSON.textNode(number.toString());
            case LocalDate date -> JSON.textNode(date.toString());
            case LocalDateTime moment -> JSON.textNode(moment(moment));
            case Map<?, ?> map -> {
                ObjectNode node = JSON.objectNode();
                map.forEach((name, entry) -> node.set((String) name, value(entry)));
                yield node;
            }
            case List<?> list -> {
                ArrayNode node = JSON.arrayNode();
                list.forEach(entry -> node.add(value(entry)));
                yield node;
            }
            default -> throw new IllegalStateException("A value of type " + value.getClass().getSimpleName() + " has no wire form");
        };
    }

    private static String moment(LocalDateTime moment) {
        return moment == null ? null : MOMENT.format(moment);
    }

    /** Wording of the package in its own language, then in the language of this page. The engine's own wording is written last, so no package can replace it. */
    private static void messages(FormPlan plan, String language, ObjectNode target) {
        ResourceBundle bundle = PageTexts.bundle(Locale.forLanguageTag(language));
        plan.locales().getOrDefault(plan.language(), Map.of()).forEach(target::put);
        plan.locales().getOrDefault(language, Map.of()).forEach(target::put);
        bundle.keySet().stream().filter(key -> key.startsWith(PageTexts.PREFIX)).sorted().forEach(key -> target.put(key, bundle.getString(key)));
    }

    static String script(JsonNode data) {
        try {
            return SCRIPT.writeValueAsString(data);
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("The page data cannot be written", impossible);
        }
    }

    /**
     * {@code <}, {@code >} and {@code &} never appear as themselves, so no answer or label can end the script element or
     * open a comment in it. U+2028 and U+2029 are line ends in older scripts.
     */
    private static final class ScriptEscapes extends CharacterEscapes {
        @Serial
        private static final long serialVersionUID = 1L;
        private static final SerializedString LINE = new SerializedString("\\u2028");
        private static final SerializedString PARAGRAPH = new SerializedString("\\u2029");
        private static final int[] ASCII = standardAsciiEscapesForJSON();

        static {
            ASCII['<'] = ESCAPE_STANDARD;
            ASCII['>'] = ESCAPE_STANDARD;
            ASCII['&'] = ESCAPE_STANDARD;
        }

        @Override
        public int[] getEscapeCodesForAscii() {
            return ASCII;
        }

        @Override
        public SerializableString getEscapeSequence(int character) {
            return switch (character) {
                case 0x2028 -> LINE;
                case 0x2029 -> PARAGRAPH;
                // A draft can have half of a pair, for which UTF-8 has no bytes. The page would show and send another character.
                default -> character >= Character.MIN_SURROGATE && character <= Character.MAX_SURROGATE ? new SerializedString(String.format("\\u%04x", character)) : null;
            };
        }
    }
}
