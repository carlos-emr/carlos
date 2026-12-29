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

import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.JsonControl;
import io.github.carlos_emr.carlos.form.engine.plan.Message;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Reports;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ServletActionContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/** A FAKE form with every question type and a repeating group, one saved record of it, and a signed-in user. */
final class WebFixture {
    static final ObjectMapper JSON = new ObjectMapper();
    static final String MANIFEST = "ab".repeat(32);
    static final String RECEIPT = "3b0a4c1e-52a1-4a3e-9f0b-0d7f3a1c2b4d";
    static final int PATIENT = 12;
    static final ZoneId ZONE = ZoneId.of("America/Toronto");
    static final LoggedInInfo USER = new LoggedInInfo();

    static {
        USER.setLoggedInProvider(new Provider("101"));
        USER.setLocale(Locale.ENGLISH);
    }

    private WebFixture() { }

    static JsonNode json(String text) {
        try {
            return JSON.readTree(text.replace('\'', '"'));
        } catch (JsonProcessingException wrong) {
            throw new IllegalArgumentException(wrong);
        }
    }

    static FormPlan plan() {
        return plan("fake-visit", MANIFEST, null, Map.of());
    }

    static FormPlan plan(String id, String manifest, String source, Map<String, FormPlan> alternates) {
        var questions = new LinkedHashMap<String, Question>();
        add(questions, "note", Question.Type.TEXT, "first", null, 500);
        questions.put("seen", yesNo("yesno"));
        add(questions, "visitDate", Question.Type.DATE, "first", null, 0);
        add(questions, "score", Question.Type.DECIMAL, "first", null, 0);
        questions.put("size", new Question("size", Question.Type.CHOICE, "FAKE size", "first", null,
                List.of(new Question.Option("urn:fake:size", "s", "Small"), new Question.Option("urn:fake:size", "l", "Large")), true, false, 0, control()));
        add(questions, "itemName", Question.Type.STRING, "second", "items", 80);
        add(questions, "itemScore", Question.Type.DECIMAL, "second", "items", 0);
        add(questions, "closing", Question.Type.STRING, "second", null, 255);
        var groups = Map.of("items", new FormPlan.Group("items", "FAKE items", "second", List.of("itemName", "itemScore"), 5));
        var pages = List.of(new FormPlan.Page("first", null, null), new FormPlan.Page("second", null, null));
        var registration = new Registration(Map.of("en", "FAKE visit", "fr", "Visite FAKE"),
                List.of(new Registration.Entry("visit", "FAKE visit", Set.of(), null, Map.of(), null, Map.of()),
                        new Registration.Entry("second", "FAKE second", Set.of(), null, Map.of(), null, Map.of())), Set.of("FAKE visit", "Visit FAKE"), Set.of("FakeVisit"),
                List.of(), Map.of("reason", new Registration.Parameter("text", 40, Set.of()), "weeks", new Registration.Parameter("integer", 0, Set.of()),
                        "page", new Registration.Parameter("text", 40, Set.of())), null, false, List.of(), Set.of(), null, null);
        var behaviour = new Behaviour(List.of(), Map.of(), null, Map.of(), Map.of(), List.of(), List.of(), List.of(), List.of(),
                Map.of("recent", new Behaviour.OperationUse("recent", "fake.recent@1", Map.of(), true, null, null)), List.of(), Map.of(), null,
                Map.of("chart", new Behaviour.Link("chart", Map.of(), null, 800, 600), "site", new Behaviour.Link("site", Map.of(), null, 0, 0),
                        "view", new Behaviour.Link("form.view", Map.of(), null, 0, 0)), List.of(),
                json("{'checks':[]}"), List.of());
        var report = json("{'title':{'text':'printTitle'},'selections':{'all':{'label':'All','sheets':['a'],'when':{'isNew':true}},'one':{'label':{'text':'printOne'},'sheets':['a']}}}");
        var reports = new Reports(Map.of("sheet", new Reports.Report("sheet", new Message(null, "printTitle", null, Map.of()), "fake-sheet", true, report, Map.of())),
                json("{'plot':{}}"), Map.of());
        var storage = new Storage(source == null ? Storage.Backend.GENERIC : Storage.Backend.MAPPED, source, null, Map.of(), Map.of(), Map.of(), List.of(), false);
        return new FormPlan(id, "2026", "1.2.0", "1.0.0", "FAKE visit form", "en", null, manifest, questions, groups, pages, json("{'pages':[]}"), Map.of(),
                registration, behaviour, storage, reports, Map.of("en", Map.of("printTitle", "Print", "form.engine.page.history", "FAKE own wording"),
                "fr", Map.of("printTitle", "Imprimer")), alternates, Set.of(), Map.of());
    }

    /** The same form presentation labelled with its alternate key. */
    static FormPlan withAlternate(FormPlan plan, String alternate) {
        return new FormPlan(plan.id(), plan.edition(), plan.release(), plan.specification(), plan.title(), plan.language(), plan.region(), plan.manifest(), plan.questions(),
                plan.groups(), plan.pages(), plan.layout(), plan.layoutExpressions(), plan.registration(), plan.behaviour(), plan.storage(), plan.reports(), plan.locales(),
                plan.alternates(), plan.operations(), plan.settings(), plan.assets(), alternate);
    }

    /** The same form, opened with another security object. */
    static FormPlan withRight(FormPlan plan, String right) {
        Registration old = plan.registration();
        var registration = new Registration(old.names(), old.entries(), old.aliasNames(), old.aliasClasses(), old.aliasPaths(), old.parameters(), old.access(), old.longitudinal(),
                old.presentations(), old.historySources(), old.badgeOperation(), old.attachableReport(), right);
        return new FormPlan(plan.id(), plan.edition(), plan.release(), plan.specification(), plan.title(), plan.language(), plan.region(), plan.manifest(), plan.questions(),
                plan.groups(), plan.pages(), plan.layout(), plan.layoutExpressions(), registration, plan.behaviour(), plan.storage(), plan.reports(), plan.locales(),
                plan.alternates(), plan.operations(), plan.settings(), plan.assets());
    }

    /** The same form with one more link. */
    static FormPlan withLink(FormPlan plan, String name, Behaviour.Link link) {
        Behaviour old = plan.behaviour();
        var links = new LinkedHashMap<>(old.links());
        links.put(name, link);
        var behaviour = new Behaviour(old.prefill(), old.live(), old.chartRefresh(), old.derived(), old.calculations(), old.choices(), old.dependencies(), old.copies(),
                old.checks(), old.operations(), old.effects(), old.submissions(), old.lifecycle(), links, old.order(), old.browser(), old.lookups(), old.commandTargets());
        return new FormPlan(plan.id(), plan.edition(), plan.release(), plan.specification(), plan.title(), plan.language(), plan.region(), plan.manifest(), plan.questions(),
                plan.groups(), plan.pages(), plan.layout(), plan.layoutExpressions(), plan.registration(), behaviour, plan.storage(), plan.reports(), plan.locales(),
                plan.alternates(), plan.operations(), plan.settings(), plan.assets());
    }

    private static Question yesNo(String control) {
        return new Question("seen", Question.Type.BOOLEAN, "FAKE seen", "first", null, List.of(), false, false, 0, new JsonControl(control, json("{}")));
    }

    /** The same form with one box to tick instead of a question with a yes and a no. */
    static FormPlan withTick(FormPlan plan) {
        var questions = new LinkedHashMap<>(plan.questions());
        questions.put("seen", yesNo("checkbox"));
        return new FormPlan(plan.id(), plan.edition(), plan.release(), plan.specification(), plan.title(), plan.language(), plan.region(), plan.manifest(), questions,
                plan.groups(), plan.pages(), plan.layout(), plan.layoutExpressions(), plan.registration(), plan.behaviour(), plan.storage(), plan.reports(), plan.locales(),
                plan.alternates(), plan.operations(), plan.settings(), plan.assets());
    }

    private static void add(Map<String, Question> questions, String id, Question.Type type, String page, String group, int length) {
        questions.put(id, new Question(id, type, "FAKE " + id, page, group, List.of(), false, false, length, control()));
    }

    private static JsonControl control() {
        return new JsonControl("text", json("{}"));
    }

    static StoredRecord record(FormPlan plan, Answers answers) {
        return record(new RecordRef(plan.id(), 41), answers, List.of(), true);
    }

    static StoredRecord record(RecordRef ref, Answers answers, List<StoredRecord.Undisplayed> undisplayed, Boolean complete) {
        return new StoredRecord(ref, PATIENT, "101", LocalDateTime.of(2026, 1, 30, 9, 5), LocalDateTime.of(2026, 1, 31, 10, 15, 7), MANIFEST, "carlos", answers,
                undisplayed, "f".repeat(64), true, false, complete, new StoredRecord.Beginning(MANIFEST, "1.0.0"));
    }

    /** Half past nine in the morning in Toronto, with the fraction that a real clock has. */
    static final Instant NOW = Instant.parse("2026-01-31T14:30:00.987Z");

    static OpenedForm opened(FormPlan plan, StoredRecord record) {
        return new OpenedForm(plan, "visit", "first", PATIENT, record, Map.of("note", Answer.of("FAKE prefill")), Map.of(), List.of(), Set.of(), "editor-token", null,
                Map.of(), Map.of(), Set.of(), Map.of(),
                Map.of(), List.of(), List.of(), null, LocalDate.of(2026, 1, 31), NOW, ZONE, "en");
    }

    static OperationResult result(OperationResult.State state, String message) {
        return new OperationResult(state, List.of(Map.of("name", "FAKE")), message);
    }

    static ValueType factType(String name) {
        return switch (name) {
            case "fake.weight" -> ValueType.DECIMAL;
            case "fake.birthDate" -> ValueType.DATE;
            default -> ValueType.TEXT;
        };
    }

    /** One request to an action, with its response. */
    static final class Exchange {
        final MockHttpServletRequest request;
        final MockHttpServletResponse response = new MockHttpServletResponse();

        private Exchange(String method, String path) {
            request = new MockHttpServletRequest(method, "/carlos" + path);
            request.setContextPath("/carlos");
            request.setServletPath(path);
            var session = new MockHttpSession();
            LoggedInInfo.setLoggedInInfoIntoSession(session, USER);
            request.setSession(session);
            ActionContext.of().bind();
            ServletActionContext.setRequest(request);
            ServletActionContext.setResponse(response);
        }

        static Exchange get(String path, String... parameters) {
            var exchange = new Exchange("GET", path);
            for (int i = 0; i < parameters.length; i += 2) exchange.request.addParameter(parameters[i], parameters[i + 1]);
            return exchange;
        }

        static Exchange post(String path, String body) {
            var exchange = new Exchange("POST", path);
            exchange.request.setContentType("application/json");
            exchange.request.setContent(body.replace('\'', '"').getBytes(java.nio.charset.StandardCharsets.UTF_8));
            exchange.request.addParameter("form", "fake-visit");
            exchange.request.addParameter("demographic_no", Integer.toString(PATIENT));
            return exchange;
        }

        JsonNode reply() {
            try {
                return JSON.readTree(response.getContentAsByteArray());
            } catch (java.io.IOException wrong) {
                throw new IllegalStateException(wrong);
            }
        }
    }

    static FormAudit audit() {
        return mock(FormAudit.class);
    }
}
