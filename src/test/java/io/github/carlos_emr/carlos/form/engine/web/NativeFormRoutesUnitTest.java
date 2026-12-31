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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ExportedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormLifecycle;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveRequest;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.form.engine.web.WebFixture.Exchange;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpSession;

/** The JSON routes of an open form, with the lifecycle mocked: what reaches it, and what the browser gets back. */
@Tag("unit")
class NativeFormRoutesUnitTest {
    private static final String SAVE = "{'token':'t','receipt':'" + WebFixture.RECEIPT + "','submission':'save','set':{'note':'FAKE'}}";
    private static final byte[] PDF = "%PDF-1.7 FAKE".getBytes(StandardCharsets.US_ASCII);

    private final FormLifecycle forms = mock(FormLifecycle.class);
    private final FormCatalog catalog = mock(FormCatalog.class);
    private final FormAudit audit = WebFixture.audit();
    private final FormPlan plan = WebFixture.plan();

    private Exchange save(String body) throws Exception {
        Exchange exchange = Exchange.post("/form/nativeSave", body);
        assertThat(new NativeFormSaveController(forms, audit).execute(exchange.request, exchange.response)).isEqualTo("none");
        return exchange;
    }

    private Exchange report(String body) throws Exception {
        Exchange exchange = Exchange.post("/form/nativeReport", body);
        assertThat(new NativeFormReportController(forms, audit, catalog).execute(exchange.request, exchange.response)).isEqualTo("none");
        return exchange;
    }

    private Exchange invoke(String body) throws Exception {
        Exchange exchange = Exchange.post("/form/nativeInvoke", body);
        assertThat(new NativeFormInvokeController(forms, audit).execute(exchange.request, exchange.response)).isEqualTo("none");
        return exchange;
    }

    private Exchange draft(String body) throws Exception {
        Exchange exchange = Exchange.post("/form/nativeDraft", body);
        assertThat(new NativeFormDraftController(forms, audit).execute(exchange.request, exchange.response)).isEqualTo("none");
        return exchange;
    }

    private Exchange window(String body) throws Exception {
        Exchange exchange = Exchange.post("/form/nativeWindow", body);
        assertThat(new NativeFormWindowController(forms, audit).execute(exchange.request, exchange.response)).isEqualTo("none");
        return exchange;
    }

    private Exchange export(String... parameters) throws Exception {
        Exchange exchange = Exchange.get("/form/nativeExport", parameters);
        new NativeFormExportController(forms, audit).nativeExport(exchange.request, exchange.response);
        assertThat(exchange.response.getForwardedUrl()).isNull();
        assertThat(exchange.response.getRedirectedUrl()).isNull();
        return exchange;
    }

    private SaveOutcome saved(Answers answers, boolean replayed) {
        return new SaveOutcome(plan, WebFixture.record(plan, answers), "next", "stay", List.of(new SaveOutcome.EffectState("measure", "FAKE weight", "pending"),
                new SaveOutcome.EffectState("task", "FAKE task", "waiting", Set.of("complete"), List.of("note"))), List.of(new OpenedForm.Notice("warning", "FAKE notice", "/carlos/other")),
                Map.of("note", "second"), Map.of("items", List.of("1", "2")), Map.of("score", Answer.of("17"), "note", Answer.BLANK),
                new Answers(Map.of("smokes", Answer.of("false")), Map.of("items", List.of(new Answers.Row("2", Map.of("count", Answer.of("0")))))),
                List.of(new SaveOutcome.Untouched("smokes", null), new SaveOutcome.Untouched("count", "2")), List.of(new OpenedForm.Outdated("score", null), new OpenedForm.Outdated("count", "2")),
                Map.of("recent", new OperationResult(OperationResult.State.OK, List.of(Map.of("date", "2026-03-10")), "FAKE only one")), true, Map.of("chart", "/casemgmt/forward?formId=41", "site", "javascript:alert(1)"), replayed);
    }

    private static void assertRefused(Exchange exchange, int status, String code) {
        assertThat(exchange.response.getStatus()).isEqualTo(status);
        assertThat(exchange.response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(exchange.response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(exchange.reply().get("error").get("code").textValue()).isEqualTo(code);
        assertThat(exchange.reply().get("error").get("message").textValue()).isNotBlank();
    }

    // Save

    @Test
    void shouldHandTheWholeChangeToTheLifecycle_andReturnTheNewRevision() throws Exception {
        when(forms.save(any(), any(), any())).thenReturn(saved(new Answers(Map.of(), Map.of("items",
                List.of(new Answers.Row("1", Map.of()), new Answers.Row("2", Map.of())))), false));

        Exchange exchange = save("{'token':'t','receipt':'" + WebFixture.RECEIPT + "','submission':'complete','page':'second','set':{'note':' x ','seen':true,'size':null},"
                + "'rows':{'items':[{'key':'1'},{'key':'new-1','set':{'itemName':'y'}}]},'accepted':['range','calculation:score'],'refresh':['note'],'timed':true,'keepDraft':true}");

        var sent = ArgumentCaptor.forClass(SaveRequest.class);
        verify(forms).save(same(WebFixture.USER), same(exchange.request.getSession()), sent.capture());
        assertThat(sent.getValue()).isEqualTo(new SaveRequest("t", WebFixture.RECEIPT, "complete", "second",
                new AnswerPatch(Map.of("note", Answer.of(" x "), "seen", Answer.YES, "size", Answer.NULL),
                        Map.of("items", List.of(new Answers.Row("1", Map.of()), new Answers.Row("new-1", Map.of("itemName", Answer.of("y")))))),
                Set.of("range", "calculation:score"), Set.of("note"), true, true));
        assertThat(exchange.response.getStatus()).isEqualTo(200);
        JsonNode reply = exchange.reply();
        assertThat(reply.get("record").get("id").textValue()).isEqualTo("41");
        assertThat(reply.get("record").get("page").textValue()).isEqualTo("second");
        assertThat(reply.at("/urls/report").asText()).isEqualTo("/carlos/form/nativeReport?form=fake-visit&source=fake-visit&demographic_no=12");
        assertThat(reply.at("/urls/export").asText()).endsWith("&source=fake-visit&demographic_no=12&formId=41");
        assertThat(reply.get("token").textValue()).isEqualTo("next");
        assertThat(reply.get("then").textValue()).isEqualTo("stay");
        assertThat(reply.get("effects")).isEqualTo(WebFixture.json("[{'id':'measure','state':'pending','message':'FAKE weight'},{'id':'task','state':'waiting','message':'FAKE task','on':['complete'],'items':['note']}]"));
        assertThat(reply.get("notices")).isEqualTo(WebFixture.json("[{'severity':'warning','text':'FAKE notice','url':'/carlos/other'}]"));
        assertThat(reply.get("rowKeys")).isEqualTo(WebFixture.json("{'items':['1','2']}"));
        assertThat(reply.get("waiting")).isEqualTo(WebFixture.json("{'note':'second'}"));
        assertThat(reply.get("assigned")).isEqualTo(WebFixture.json("{'score':['VALUE','17'],'note':['BLANK','']}"));
        assertThat(reply.get("stored")).isEqualTo(WebFixture.json("{'values':{'smokes':['VALUE','false']},'rows':{'items':[{'key':'2','values':{'count':['VALUE','0']}}]}}"));
        assertThat(reply.get("outdated")).isEqualTo(WebFixture.json("[{'item':'score','row':null},{'item':'count','row':'2'}]"));
        assertThat(reply.get("untouched")).isEqualTo(WebFixture.json("[{'item':'smokes','row':null},{'item':'count','row':'2'}]"));
        assertThat(reply.get("results")).isEqualTo(WebFixture.json("{'recent':{'state':'ok','message':'FAKE only one','rows':[{'date':'2026-03-10'}]}}"));
        assertThat(reply.get("hasDraft").booleanValue()).isTrue();
        assertThat(reply.get("links")).isEqualTo(WebFixture.json("{'chart':{'url':'/carlos/casemgmt/forward?formId=41','width':800,'height':600}}"));
        verify(audit).write(WebFixture.USER, FormAudit.Event.SAVED, "fake-visit", "fake-visit", "41", 12, "timed");
    }

    @Test
    void shouldAuditARepeatedReceipt_asARepetition() throws Exception {
        when(forms.save(any(), any(), any())).thenReturn(saved(Answers.EMPTY, true));

        assertThat(save(SAVE).response.getStatus()).isEqualTo(200);

        verify(audit).write(WebFixture.USER, FormAudit.Event.REPLAYED, "fake-visit", "fake-visit", "41", 12, null);
    }

    /** The page takes the keys of its rows from the stored record, never from what it had sent itself. */
    @Test
    void shouldReturnTheKeysOfTheStoredRows_evenWhenTheyDifferFromThePatch() throws Exception {
        var stored = new Answers(Map.of(), Map.of("items", List.of(new Answers.Row("5", Map.of()))));
        when(forms.save(any(), any(), any())).thenReturn(new SaveOutcome(plan, WebFixture.record(plan, stored), "next", "stay", List.of(), List.of(), Map.of(),
                Map.of("items", List.of("5"), "others", List.of()), Map.of(), Answers.EMPTY, List.of(), List.of(), Map.of(), false, Map.of(), false));

        JsonNode reply = save("{'token':'t','receipt':'" + WebFixture.RECEIPT + "','submission':'save','rows':{'items':[{'key':'new-1'},{'key':'new-2'}]}}").reply();

        assertThat(reply.get("rowKeys")).isEqualTo(WebFixture.json("{'items':['5'],'others':[]}"));
        assertThat(reply.has("keys")).isFalse();
        assertThat(reply.get("hasDraft").booleanValue()).isFalse();
        assertThat(reply.get("outdated")).isEqualTo(WebFixture.json("[]"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "{'token':'t'}", "{'token':1,'receipt':'" + WebFixture.RECEIPT + "','submission':'save'}",
            "{'token':'t','receipt':'1','submission':'save'}", "{'token':'t','receipt':'3B0A4C1E-52A1-4A3E-9F0B-0D7F3A1C2B4D','submission':'save'}",
            "{'token':'t','receipt':'" + WebFixture.RECEIPT + "'}", "{'token':'t','receipt':'" + WebFixture.RECEIPT + "','submission':'save','demographicNo':'13'}",
            "{'token':'t','token':'u','receipt':'" + WebFixture.RECEIPT + "','submission':'save'}"})
    void shouldRefuseAnIncompleteOrUnknownBody_beforeTheLifecycle(String body) throws Exception {
        assertRefused(save(body), 400, "invalid");

        verifyNoInteractions(forms);
    }

    /** Even the question whether the editor belongs to this chart is asked only for a request that is whole. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "draft|{'action':'discard'}", "draft|{'token':'t'}", "draft|{'token':'t','action':'delete'}", "draft|{'token':'t','action':'keep','set':{'note':1.5}}",
            "draft|{'token':'t','action':'keep','rows':[]}", "draft|{'token':'t','action':'discard','demographicNo':'13'}",
            "invoke|{'receipt':'RECEIPT','operation':'recent'}", "invoke|{'token':'t','receipt':'RECEIPT'}", "invoke|{'token':'t','operation':'recent'}",
            "invoke|{'token':'t','receipt':'1','operation':'recent'}", "invoke|{'token':'t','receipt':'RECEIPT','operation':'recent','input':{'n':1e999999}}",
            "window|{'open':true}", "window|{'token':'t'}", "window|{'token':'t','open':'true'}", "window|{'token':'t','open':null}"})
    void shouldRefuseAnIncompleteBodyOfEveryRoute_beforeTheLifecycle(String route, String text) throws Exception {
        String body = text.replace("RECEIPT", WebFixture.RECEIPT);

        assertRefused(switch (route) {
            case "draft" -> draft(body);
            case "invoke" -> invoke(body);
            default -> window(body);
        }, 400, "invalid");

        verifyNoInteractions(forms);
    }

    @Test
    void shouldRefuseABodyThatIsTooLarge_beforeTheLifecycle() throws Exception {
        assertRefused(save("{'token':'t','receipt':'" + WebFixture.RECEIPT + "','submission':'save','set':{'note':'" + "x".repeat(4 * 1024 * 1024) + "'}}"), 413, "invalid");

        verifyNoInteractions(forms);
    }

    /** What a form on another site can send without asking the browser for permission first. */
    @ParameterizedTest
    @ValueSource(strings = {"text/plain", "application/x-www-form-urlencoded", "multipart/form-data; boundary=x"})
    void shouldRefuseEveryContentType_thatAnotherSiteCanSend(String contentType) throws Exception {
        for (FormRouteController action : List.of(new NativeFormSaveController(forms, audit), new NativeFormDraftController(forms, audit), new NativeFormInvokeController(forms, audit),
                new NativeFormReportController(forms, audit, catalog))) {
            Exchange exchange = Exchange.post("/form/x", SAVE);
            exchange.request.setContentType(contentType);

            assertThat(action.execute(exchange.request, exchange.response)).isEqualTo("none");

            assertRefused(exchange, 415, "invalid");
        }
        verifyNoInteractions(forms);
    }

    @ParameterizedTest
    @EnumSource(FormRefusal.Code.class)
    void shouldAnswerARefusal_withItsStatusAndEveryIssue(FormRefusal.Code code) throws Exception {
        when(forms.save(any(), any(), any())).thenThrow(new FormRefusal(code, "FAKE message", List.of(new FormRefusal.Issue("note", null, "Too long", false),
                new FormRefusal.Issue("itemName", "2", null, "Missing", false), new FormRefusal.Issue("score", "range", "Unusual", true))));

        Exchange exchange = save(SAVE);

        Map<String, Integer> documented = Map.of("INVALID", 400, "DENIED", 403, "NOT_FOUND", 404, "STALE", 409, "CONFLICT", 409, "CHECK", 422, "REPORT", 422, "UNCERTAIN", 500, "UNAVAILABLE", 503);
        String name = code == FormRefusal.Code.NOT_FOUND ? "notFound" : code.name().toLowerCase(java.util.Locale.ROOT);
        assertRefused(exchange, documented.get(code.name()), name);
        assertThat(exchange.reply()).isEqualTo(WebFixture.json("{'error':{'code':'" + name + "','message':'FAKE message',"
                + "'items':[{'item':'note','message':'Too long'},{'item':'itemName','row':'2','message':'Missing'}],'confirm':[{'id':'range','message':'Unusual'}]}}"));
        verify(audit).write(same(WebFixture.USER), eq(code == FormRefusal.Code.UNAVAILABLE ? FormAudit.Event.UNAVAILABLE : FormAudit.Event.REFUSED), any(FormAddress.class), eq(name));
        verify(audit, never()).write(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), any());
    }

    @Test
    void shouldDenyWithoutTheReason_whenAPrivilegeIsMissing() throws Exception {
        when(forms.save(any(), any(), any())).thenThrow(new SecurityException("missing required sec object (_form)"));

        Exchange exchange = save(SAVE);

        assertRefused(exchange, 403, "denied");
        assertThat(exchange.response.getContentAsString()).doesNotContain("_form", "sec object");
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), any(FormAddress.class), eq("denied"));
    }

    @Test
    void shouldHideAFailure_fromTheBrowserAndKeepAnswersOutOfTheLog() throws Exception {
        when(forms.save(any(), any(), any())).thenThrow(new IllegalStateException("SECRET-ANSWER"));

        try (LogCapture log = LogCapture.forLogger(NativeFormResponse.class)) {
            Exchange exchange = save(SAVE);

            assertRefused(exchange, 500, "failed");
            assertThat(exchange.response.getContentAsString()).doesNotContain("SECRET");
            assertThat(log.messages()).hasSize(1).noneMatch(message -> message.contains("SECRET"));
        }
    }

    @Test
    void shouldRefuseARequest_withoutASignedInUser() throws Exception {
        Exchange exchange = Exchange.post("/form/nativeSave", SAVE);
        exchange.request.setSession(new MockHttpSession());

        assertThatThrownBy(() -> PageRequests.answer(new NativeFormSaveController(forms, audit), "nativeSave",
                mock(SecurityInfoManager.class), exchange.request, exchange.response)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(forms);
    }

    @Test
    void shouldRefuseAParameterThatIsThereTwice_evenWithTheSameValue() throws Exception {
        for (String name : List.of("demographic_no", "form", "CSRF-TOKEN")) {
            Exchange exchange = Exchange.post("/form/nativeSave", SAVE);
            exchange.request.addParameter(name, "12");
            exchange.request.addParameter(name, "12");

            new NativeFormSaveController(forms, audit).execute(exchange.request, exchange.response);

            assertRefused(exchange, 400, "invalid");
        }
        verifyNoInteractions(forms);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "post"})
    void shouldRefuseEveryOtherMethod_beforeAnythingRuns(String method) throws Exception {
        Map<String, FormRouteController> handlers = Map.of("nativeSave", new NativeFormSaveController(forms, audit),
                "nativeDraft", new NativeFormDraftController(forms, audit),
                "nativeInvoke", new NativeFormInvokeController(forms, audit),
                "nativeWindow", new NativeFormWindowController(forms, audit),
                "nativeReport", new NativeFormReportController(forms, audit, catalog));
        for (Map.Entry<String, FormRouteController> handler : handlers.entrySet()) {
            Exchange exchange = Exchange.post("/form/x", SAVE);
            exchange.request.setMethod(method);

            DeclaredMethods.refuse(handler.getValue(), handler.getKey(), exchange.request, exchange.response);

            assertThat(exchange.response.getStatus()).isEqualTo(405);
            assertThat(exchange.response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(forms, audit, catalog);
    }

    /** The log takes the form and the patient from the address, so an address that names another chart is refused and nothing runs. */
    @Test
    void shouldRefuseTheEditorOfAnotherChart_beforeItIsUsed() throws Exception {
        doThrow(new FormRefusal(FormRefusal.Code.NOT_FOUND, "FAKE")).when(forms).requireSame(any(), any(), eq("t"), eq("fake-visit"), eq(WebFixture.PATIENT));

        for (Exchange exchange : List.of(save(SAVE), draft("{'token':'t','action':'discard'}"), window("{'token':'t','open':true}"),
                invoke("{'token':'t','receipt':'" + WebFixture.RECEIPT + "','operation':'recent'}"),
                report("{'token':'t','report':'sheet'}"))) {
            assertRefused(exchange, 404, "notFound");
        }

        verify(forms, times(5)).requireSame(same(WebFixture.USER), any(), eq("t"), eq("fake-visit"), eq(WebFixture.PATIENT));
        verifyNoMoreInteractions(forms);
    }

    /** The browser gets the answer for a record that does not exist. Only the log says that there is one that this user may not see. */
    @Test
    void shouldLogThatAHiddenFormWasRefused_withoutTellingTheBrowser() throws Exception {
        FormRefusal hidden = mock(FormRefusal.class);
        when(hidden.code()).thenReturn(FormRefusal.Code.NOT_FOUND);
        when(hidden.isHidden()).thenReturn(true);
        when(hidden.getMessage()).thenReturn("FAKE not found");
        when(forms.save(any(), any(), any())).thenThrow(hidden);

        Exchange exchange = save(SAVE);

        assertRefused(exchange, 404, "notFound");
        assertThat(exchange.response.getContentAsString()).doesNotContain("denied", "hidden");
        verify(audit).write(same(WebFixture.USER), any(FormAudit.Event.class), any(FormAddress.class), eq("denied"));
    }

    // Window

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPassOn_whetherThePageIsStillOpen(boolean open) throws Exception {
        Exchange exchange = window("{'token':'t','open':" + open + "}");

        verify(forms).window(same(WebFixture.USER), any(), eq("t"), eq(open));
        assertThat(exchange.reply()).isEqualTo(WebFixture.json("{'open':" + open + "}"));
        verifyNoInteractions(audit);
    }

    // Draft

    @Test
    void shouldKeepADraft_andSayWhen() throws Exception {
        Exchange exchange = draft("{'token':'t','action':'keep','page':'first','set':{'note':'x'}}");

        verify(forms).draft(same(WebFixture.USER), any(), eq("t"), eq(new AnswerPatch(Map.of("note", Answer.of("x")), Map.of())));
        assertThat(exchange.reply().get("saved").textValue()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2})?");
        verifyNoInteractions(audit);
    }

    /** The clinician reads which question has it, in the language of the form, and the draft keeps the text until then. */
    @Test
    void shouldNameTheQuestion_ofACharacterThatCannotBeStored() throws Exception {
        when(forms.save(any(), any(), any())).thenThrow(new FormRefusal(FormRefusal.Code.CHECK, "FAKE refus\u00e9", List.of(new FormRefusal.Issue("note", null, null, "FAKE note contient", false))));
        for (String written : List.of("FAKE \\u0000", "FAKE \\ud83e")) {
            String text = WebFixture.json("'" + written + "'").textValue();
            Exchange refused = save("{'token':'t','receipt':'" + WebFixture.RECEIPT + "','submission':'save','set':{'note':'" + written + "'}}");
            assertRefused(refused, 422, "check");
            assertThat(refused.reply().get("error").get("items")).isEqualTo(WebFixture.json("[{'item':'note','message':'FAKE note contient'}]"));

            assertThat(draft("{'token':'t','action':'keep','set':{'note':'" + written + "'}}").response.getStatus()).isEqualTo(200);
            verify(forms).draft(same(WebFixture.USER), any(), eq("t"), eq(new AnswerPatch(Map.of("note", Answer.of(text)), Map.of())));
        }
    }

    @Test
    void shouldDiscardADraft_onlyWhenAskedTo() throws Exception {
        assertThat(draft("{'token':'t','action':'discard'}").reply().get("saved").isNull()).isTrue();
        verify(forms).draft(same(WebFixture.USER), any(), eq("t"), eq(null));
        when(forms.draft(same(WebFixture.USER), any(), eq("t"), eq(AnswerPatch.NONE))).thenReturn(true);
        var cleanup = draft("{'token':'t','action':'discard','automatic':true}").reply();
        assertThat(cleanup.get("saved").isNull()).isTrue();
        assertThat(cleanup.get("hasDraft").booleanValue()).isTrue();
        verify(forms).draft(same(WebFixture.USER), any(), eq("t"), eq(AnswerPatch.NONE));

        assertRefused(draft("{'token':'t'}"), 400, "invalid");
        assertRefused(draft("{'token':'t','action':'delete'}"), 400, "invalid");
    }

    // Invoke

    @Test
    void shouldRunANamedOperation_withItsInput() throws Exception {
        when(forms.invoke(any(), any(), any(), any(), any(), any())).thenReturn(new FormLifecycle.Invoked(OperationResult.ok(List.of(Map.of("name", "FAKE"))), true));

        Exchange exchange = invoke("{'token':'t','receipt':'" + WebFixture.RECEIPT + "','operation':'recent','input':{'text':'ab'}}");

        verify(forms).invoke(same(WebFixture.USER), any(), eq("t"), eq("recent"), eq(Map.of("text", "ab")), eq(WebFixture.RECEIPT));
        assertThat(exchange.reply()).isEqualTo(WebFixture.json("{'state':'ok','rows':[{'name':'FAKE'}],'message':null,'renewed':true}"));
        verifyNoInteractions(audit);
    }

    @Test
    void shouldAuditADeniedOperation_andReturnNoRows() throws Exception {
        when(forms.invoke(any(), any(), any(), any(), any(), any())).thenReturn(new FormLifecycle.Invoked(WebFixture.result(OperationResult.State.DENIED, null), true));

        Exchange exchange = invoke("{'token':'t','receipt':'" + WebFixture.RECEIPT + "','operation':'recent'}");

        assertThat(exchange.reply()).isEqualTo(WebFixture.json("{'state':'denied','rows':[],'message':null,'renewed':true}"));
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.REFUSED), any(FormAddress.class), eq("operation"));
    }

    // Report

    @Test
    void shouldPrintASavedRecord_asACompletePdf() throws Exception {
        when(forms.report(any(), any(), any())).thenReturn(PDF);
        when(catalog.active("fake-visit")).thenReturn(Optional.of(plan));

        Exchange exchange = report("{'record':'41','report':'sheet','selection':'all'}");

        verify(forms).report(same(WebFixture.USER), any(), eq(new ReportCommand("fake-visit", 12, "41", null, null, null, "sheet", "all")));
        assertThat(exchange.response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(exchange.response.getContentType()).isEqualTo("application/pdf");
        assertThat(exchange.response.getContentLength()).isEqualTo(PDF.length);
        assertThat(exchange.response.getHeader("Content-Disposition")).isEqualTo("inline; filename=\"fake-sheet.pdf\"");
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(exchange.response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        verify(audit).write(WebFixture.USER, FormAudit.Event.PRINTED, "fake-visit", null, "41", 12, "sheet");
    }

    @Test
    void shouldPinAndAuditCorrections_onlyForSavedRecords() throws Exception {
        when(forms.report(any(), any(), any())).thenReturn(PDF);
        String hash = "ab".repeat(32);
        Exchange exchange = report("{'record':'41','report':'sheet','printCorrection':'" + hash + "'}");

        verify(forms).report(same(WebFixture.USER), any(), eq(new ReportCommand("fake-visit", 12, "41", null, null, null, List.of(), "sheet", null, hash)));
        verify(audit).write(WebFixture.USER, FormAudit.Event.PRINTED_CORRECTION, "fake-visit", null, "41", 12, "sheet manifest=" + hash);
        assertThat(exchange.response.getHeader("Content-Disposition")).contains("-corrected.pdf");
        assertRefused(report("{'token':'t','report':'sheet','printCorrection':'" + hash + "'}"), 400, "invalid");
        assertRefused(report("{'record':'41','report':'sheet','printCorrection':'x'}"), 400, "invalid");
    }

    @Test
    void shouldPrintTheOpenEditor_withItsUnsavedChanges() throws Exception {
        when(forms.report(any(), any(), any())).thenReturn(PDF);

        Exchange exchange = report("{'token':'t','report':'sheet','set':{'note':'x'},'refresh':['size','seen']}");

        verify(forms).requireSame(same(WebFixture.USER), any(), eq("t"), eq("fake-visit"), eq(12));
        verify(forms).report(same(WebFixture.USER), any(), eq(new ReportCommand("fake-visit", 12, null, null, "t", new AnswerPatch(Map.of("note", Answer.of("x")), Map.of()),
                List.of("size", "seen"), "sheet", null)));
        assertThat(exchange.response.getHeader("Content-Disposition")).isEqualTo("inline; filename=\"form.pdf\"");
        verify(audit).write(WebFixture.USER, FormAudit.Event.PRINTED_UNSAVED, "fake-visit", null, null, 12, "sheet");
    }

    @Test
    void shouldHandOverEverySelection_ofALongList() throws Exception {
        when(forms.report(any(), any(), any())).thenReturn(PDF);
        String chosen = IntStream.range(0, 64).mapToObj(number -> "%0128d".formatted(number)).collect(Collectors.joining(","));

        report("{'record':'41','report':'sheet','selection':'" + chosen + "'}");
        assertRefused(report("{'record':'41','report':'sheet','selection':'" + chosen + ",more'}"), 400, "invalid");

        verify(forms).report(any(), any(), any());
        verify(forms).report(same(WebFixture.USER), any(), eq(new ReportCommand("fake-visit", 12, "41", null, null, null, "sheet", chosen)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{'report':'sheet'}", "{'token':'t','record':'41','report':'sheet'}", "{'record':'0','report':'sheet'}", "{'record':'../1','report':'sheet'}",
            "{'record':'41'}", "{'record':'41','report':'sheet','set':{'note':'x'}}", "{'record':'41','report':'sheet','rows':{'items':[]}}", "{'record':'41','report':'sheet','refresh':['note']}",
            "{'token':'t','report':'sheet','refresh':'note'}", "{'token':'t','report':'sheet','refresh':['note','note']}"})
    void shouldRefuseAnAmbiguousReport_beforeTheLifecycle(String body) throws Exception {
        assertRefused(report(body), 400, "invalid");

        verifyNoInteractions(forms);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "%PDF", "<html>%PDF-1.7", " %PDF-1.7"})
    void shouldFailWithAMessage_whenTheReportIsNotAPdf(String document) throws Exception {
        when(forms.report(any(), any(), any())).thenReturn(document.getBytes(StandardCharsets.US_ASCII));

        Exchange exchange = report("{'record':'41','report':'sheet'}");

        assertRefused(exchange, 500, "failed");
        assertThat(exchange.response.getHeader("Content-Disposition")).isNull();
        verifyNoInteractions(audit);
    }

    // Export

    @Test
    void shouldSendARecordDirectly_onlyForASignedInRead() throws Exception {
        StoredRecord record = WebFixture.record(plan, new Answers(Map.of("closing", Answer.of("x")), Map.of()));
        when(forms.export(any(), eq("fake-visit"), eq(12), eq(41), eq(null))).thenReturn(new ExportedForm(plan, record, WebFixture.ZONE));
        String route = "/form/nativeExport";
        try (var pages = PageServletFixture.with(NativeFormExportController.class, () -> new NativeFormExportController(forms, audit))) {
            assertThat(pages.send(pages.request("GET", route)).getStatus()).isEqualTo(403);
            var refused = pages.send(pages.signedIn("POST", route));
            assertThat(refused.getStatus()).isEqualTo(405);
            assertThat(refused.getHeader("Allow")).isEqualTo("GET, HEAD");
            verifyNoInteractions(forms, audit);

            var get = pages.signedIn("GET", route);
            get.addParameter("form", "fake-visit");
            get.addParameter("demographic_no", "12");
            get.addParameter("formId", "41");
            var file = pages.send(get);
            assertThat(file.getStatus()).isEqualTo(200);
            assertThat(file.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"fake-visit-41.json\"");
            assertThat(file.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(file.getForwardedUrl()).isNull();
            assertThat(file.getContentAsString()).contains("QuestionnaireResponse");
            verify(forms).export(any(), eq("fake-visit"), eq(12), eq(41), eq(null));
        }
    }

    @Test
    void shouldExportOneSavedRecord_readOnly() throws Exception {
        StoredRecord record = WebFixture.record(plan, new Answers(Map.of("closing", Answer.of("x")), Map.of()));
        when(forms.export(any(), eq("fake-visit"), eq(12), eq(41), eq(null))).thenReturn(new ExportedForm(plan, record, WebFixture.ZONE));

        Exchange exchange = export("form", "fake-visit", "demographic_no", "12", "formId", "41");

        verify(forms).export(same(WebFixture.USER), eq("fake-visit"), eq(12), eq(41), eq(null));
        verify(forms, never()).open(any(), any(), any());
        assertThat(exchange.response.getContentType()).isEqualTo("application/fhir+json;charset=UTF-8");
        assertThat(exchange.response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"fake-visit-41.json\"");
        assertThat(exchange.reply().get("resourceType").textValue()).isEqualTo("QuestionnaireResponse");
        assertThat(exchange.reply().get("questionnaire").textValue()).endsWith("Questionnaire/fake-visit|1.2.0");
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.EXPORTED), eq(new FormAddress("fake-visit", null, 12, "41")), eq(null));
    }

    @Test
    void shouldNameTheAlternate_thatPresentsTheRecord() throws Exception {
        FormPlan alternate = WebFixture.withAlternate(plan, "old");
        var record = WebFixture.record(new RecordRef("fakeEarlier", 41), new Answers(Map.of("closing", Answer.of("alternate")), Map.of()), List.of(), true);
        when(forms.export(any(), eq("fake-visit"), eq(12), eq(41), eq("fakeEarlier")))
                .thenReturn(new ExportedForm(alternate, record, WebFixture.ZONE));

        JsonNode exported = export("form", "fake-visit", "source", "fakeEarlier", "demographic_no", "12", "formId", "41").reply();
        assertThat(exported.get("questionnaire").textValue()).endsWith("Questionnaire/fake-visit-old|1.2.0");
        assertThat(exported.at("/identifier/system").textValue()).endsWith("/record/fakeEarlier");
        assertThat(exported.at("/identifier/value").textValue()).isEqualTo("41");
        assertThat(exported.findValuesAsText("valueString")).contains("alternate");
    }

    @Test
    void shouldAnswerNotFound_forTheRecordOfAnotherPatient() throws Exception {
        when(forms.export(any(), eq("fake-visit"), eq(13), eq(41), eq(null))).thenThrow(new FormRefusal(FormRefusal.Code.NOT_FOUND, "FAKE not found"));

        assertRefused(export("form", "fake-visit", "demographic_no", "13", "formId", "41"), 404, "notFound");
    }

    @Test
    void shouldExportOnlyANamedRecord_ofANamedPatient() throws Exception {
        assertRefused(export("form", "fake-visit", "demographic_no", "12", "formId", "latest"), 400, "invalid");
        assertRefused(export("form", "fake-visit", "demographic_no", "12"), 400, "invalid");
        assertRefused(export("form", "fake-visit", "formId", "41"), 400, "invalid");
        assertRefused(export("demographic_no", "12", "formId", "41"), 400, "invalid");
        assertRefused(export("form", "../x", "demographic_no", "12", "formId", "41"), 400, "invalid");
        verifyNoInteractions(forms);
    }
}
