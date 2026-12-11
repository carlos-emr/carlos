/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Pins {@link Resource2Action}, the action behind {@code mcedt/mcedt} (the MCEDT resource list, and its
 * delete, submit and download buttons): the {@code _admin.billing} read right that every call needs, the
 * write right and POST rule of the three mutating methods, the dispatch on the {@code method} parameter,
 * the calls it makes to the EDT service, the two lists it caches in the session, and the ZIP it streams
 * for a download. FAKE data only; the EDT service is a recording stand-in, never a real endpoint.
 *
 * <p>The privilege and method rules themselves are also covered by {@code McedtSecurityUnitTest}
 * (the helper asks the read right for {@code requireRead} and the write right for {@code requireWrite});
 * this class pins which of them each method of this action asks, and in which order.</p>
 *
 * <p>{@code changeDisplay} and {@code reset} drop the cached resource list from the session and show the
 * list page once. {@code delete} (after its service call, whether that call succeeded or failed) and a
 * successful {@code submit} do the same before they add their success messages; a failed {@code submit}
 * adds its error and fetches no list. The list page is built once per
 * request: the privilege questions are asked once, and the type list and the resource list are each asked
 * for at most once (the type list only when the session holds none). {@code ResourceRefreshUnitTest} pins the
 * same single refresh with the security helper mocked out; this class pins the privilege questions, the order
 * of the service calls and what ends up in the session.</p>
 *
 * <p>The ticked resource ids are read as whole numbers of any size. An id that is not a number stops the
 * request with a {@link McedtResourceIdException} (answered with HTTP 400) before any service is asked.</p>
 */
@Tag("unit")
@Tag("mcedt")
@DisplayName("MCEDT Resource2Action: gates, dispatch, lists and download")
class Resource2ActionUnitTest {

    /** A recording EDT service: each call is noted by name, and each method answers from a table. */
    private static final class FakeEdt {
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        final List<Object> lastArgs = Collections.synchronizedList(new ArrayList<>());
        final Map<String, Function<Object[], Object>> answers = new ConcurrentHashMap<>();

        EDTDelegate proxy() {
            return (EDTDelegate) Proxy.newProxyInstance(
                    EDTDelegate.class.getClassLoader(), new Class<?>[] {EDTDelegate.class}, (p, m, args) -> {
                        calls.add(m.getName());
                        lastArgs.add(args == null ? new Object[0] : args);
                        Function<Object[], Object> answer = answers.get(m.getName());
                        return answer == null ? null : answer.apply(args);
                    });
        }

        Object[] argsOfCall(int index) {
            return (Object[]) lastArgs.get(index);
        }
    }

    /** A mock response whose output stream records that it was closed, which the mock itself does not show. */
    private static final class ClosingResponse extends MockHttpServletResponse {
        boolean outputClosed;
        /** The calls the action made that decide what a real container sends, in order. */
        final List<String> calls = new ArrayList<>();

        @Override
        public void setContentType(String type) {
            calls.add("setContentType");
            super.setContentType(type);
        }

        @Override
        public void setHeader(String name, String value) {
            calls.add("setHeader:" + name);
            super.setHeader(name, value);
        }

        @Override
        public void flushBuffer() {
            calls.add("flushBuffer");
            super.flushBuffer();
        }

        @Override
        public ServletOutputStream getOutputStream() {
            calls.add("getOutputStream");
            ServletOutputStream target = super.getOutputStream();
            return new ServletOutputStream() {
                @Override
                public boolean isReady() {
                    return target.isReady();
                }

                @Override
                public void setWriteListener(WriteListener listener) {
                    target.setWriteListener(listener);
                }

                @Override
                public void write(int b) throws java.io.IOException {
                    target.write(b);
                }

                @Override
                public void flush() throws java.io.IOException {
                    target.flush();
                }

                @Override
                public void close() throws java.io.IOException {
                    outputClosed = true;
                    target.close();
                }
            };
        }
    }

    /** One request, the stand-in service and the static mocks the action reads. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final ClosingResponse response = new ClosingResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final FakeEdt edt = new FakeEdt();
        final List<String> privilegeQuestions = Collections.synchronizedList(new ArrayList<>());
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        final MockedStatic<DelegateFactory> delegateFactory = mockStatic(DelegateFactory.class);

        Scenario(String httpMethod, String methodParameter) {
            request.setMethod(httpMethod);
            if (methodParameter != null) {
                request.setParameter("method", methodParameter);
            }
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            delegateFactory.when(DelegateFactory::getEDTDelegateInstance).thenReturn(edt.proxy());
            grant("r", "w");
        }

        /** Exactly these rights of {@code _admin.billing} are granted; every question is noted. */
        void grant(String... rights) {
            List<String> granted = List.of(rights);
            doAnswer(call -> {
                privilegeQuestions.add(call.getArgument(1) + " " + call.getArgument(2));
                return McedtSecurity.PRIVILEGE.equals(call.getArgument(1)) && granted.contains(call.getArgument(2));
            }).when(securityInfoManager).hasPrivilege(any(), anyString(), anyString(), isNull());
        }

        void noSignedInUser() {
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(null);
        }

        /** The action as Struts builds it, with its text lookup answered by the key and the first argument. */
        Resource2Action action() {
            Resource2Action action = spy(new Resource2Action());
            doReturn("TEXT").when(action).getText(anyString(), any(String[].class));
            return action;
        }

        @Override
        public void close() {
            delegateFactory.close();
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    /** The id list the stand-in service received in call {@code index}. */
    @SuppressWarnings("unchecked")
    private static List<Object> idsOfCall(Scenario scenario, int index) {
        return (List<Object>) scenario.edt.argsOfCall(index)[0];
    }

    private static ResourceResult resourceResult() {
        return new ResourceResult();
    }

    // ---- the read right ----

    @Test
    @DisplayName("should refuse with the read-right message and touch no service when nothing is granted")
    void shouldRefuse_whenNothingIsGranted() {
        try (Scenario scenario = new Scenario("GET", null)) {
            scenario.grant("none");
            Resource2Action action = scenario.action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing r)");
            assertThat(scenario.edt.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse when there is no signed-in user")
    void shouldRefuse_whenThereIsNoSignedInUser() {
        try (Scenario scenario = new Scenario("GET", null)) {
            scenario.noSignedInUser();
            Resource2Action action = scenario.action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing r)");
            assertThat(scenario.edt.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse the list when only the write right is granted")
    void shouldRefuseTheList_whenOnlyTheWriteRightIsGranted() {
        try (Scenario scenario = new Scenario("GET", null)) {
            scenario.grant("w");
            Resource2Action action = scenario.action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(scenario.edt.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should show the list with only the read right, asking nothing else")
    void shouldShowTheList_whenOnlyTheReadRightIsGranted() throws Exception {
        try (Scenario scenario = new Scenario("GET", null)) {
            scenario.grant("r");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r");
        }
    }

    @ParameterizedTest(name = "{0} needs the write right")
    @ValueSource(strings = {"delete", "submit", "download"})
    @DisplayName("should refuse a mutating method with only the read right")
    void shouldRefuseWithTheWriteMessage_whenOnlyTheReadRightIsGranted(String method) {
        try (Scenario scenario = new Scenario("POST", method)) {
            scenario.grant("r");
            Resource2Action action = scenario.action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing w)");
            assertThat(scenario.edt.calls).isEmpty();
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r", "_admin.billing w");
        }
    }

    @ParameterizedTest(name = "{0} by GET is refused as not a POST")
    @ValueSource(strings = {"delete", "submit", "download"})
    @DisplayName("should refuse a mutating method sent by GET even with every right")
    void shouldRefuseWithThePostMessage_whenAMutatingMethodComesByGet(String method) {
        try (Scenario scenario = new Scenario("GET", method)) {
            Resource2Action action = scenario.action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("MCEDT mutation requires POST");
            assertThat(scenario.edt.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should ask the read right before the write right when nothing is granted")
    void shouldAskTheReadRightFirst_whenAMutatingMethodComesAndNothingIsGranted() {
        try (Scenario scenario = new Scenario("POST", "delete")) {
            scenario.grant("none");
            Resource2Action action = scenario.action();

            assertThatThrownBy(action::execute).hasMessage("missing required sec object (_admin.billing r)");
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r");
        }
    }

    @Test
    @DisplayName("should ask the write right before the POST rule: a GET with only the read right gets the write message")
    void shouldAskTheWriteRightBeforeThePostRule_whenAGetComesWithOnlyTheReadRight() {
        try (Scenario scenario = new Scenario("GET", "delete")) {
            scenario.grant("r");
            Resource2Action action = scenario.action();

            assertThatThrownBy(action::execute).hasMessage("missing required sec object (_admin.billing w)");
        }
    }

    @Test
    @DisplayName("should treat a lower-case post as a POST for a mutating method")
    void shouldAdmitALowerCasePost_whenSubmitComes() throws Exception {
        try (Scenario scenario = new Scenario("post", "submit")) {
            scenario.edt.answers.put("submit", args -> {
                throw new IllegalStateException("fake failure");
            });

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("submit");
        }
    }

    @ParameterizedTest(name = "method \"{0}\" is not a mutating method: a GET with only the read right shows the list")
    @ValueSource(strings = {"other", "Delete", "DELETE", "download ", "Download", "Submit", "Reset", "ChangeDisplay", ""})
    @DisplayName("should show the list for a method name it does not recognise exactly")
    void shouldShowTheList_whenTheMethodIsNotRecognisedExactly(String method) throws Exception {
        try (Scenario scenario = new Scenario("GET", method)) {
            scenario.grant("r");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("getTypeList", "list");
        }
    }

    // ---- dispatch that drops the cached details and shows the list once ----

    @ParameterizedTest(name = "{0} drops the cached details and shows the list once")
    @ValueSource(strings = {"changeDisplay", "reset"})
    @DisplayName("should drop the cached details and show the list once, asking the read right once")
    void shouldShowTheListOnce_whenTheListIsRefreshed(String method) throws Exception {
        try (Scenario scenario = new Scenario("GET", method)) {
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, new Detail());
            TypeListResult types = new TypeListResult();
            Detail fresh = new Detail();
            scenario.edt.answers.put("getTypeList", args -> types);
            scenario.edt.answers.put("list", args -> fresh);
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r");
            assertThat(scenario.edt.calls).containsExactly("getTypeList", "list");
            assertThat(action.getTypeListResult()).isSameAs(types);
            assertThat(action.getDetail()).isSameAs(fresh);
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST))
                    .isSameAs(fresh);
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    @Test
    @DisplayName("should keep the cached type list, and not ask for it again, when the details are reset")
    void shouldKeepTheTypeList_whenTheDetailsAreReset() throws Exception {
        try (Scenario scenario = new Scenario("GET", "reset")) {
            TypeListResult types = new TypeListResult();
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_TYPE_LIST, types);
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, new Detail());
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("list");
            assertThat(action.getTypeListResult()).isSameAs(types);
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_TYPE_LIST)).isSameAs(types);
        }
    }

    @Test
    @DisplayName("should delete the ticked ids in order, then drop the cached details and show the list once")
    void shouldDeleteTheTickedIds_thenShowTheListOnce() throws Exception {
        try (Scenario scenario = new Scenario("POST", "delete")) {
            scenario.request.setParameter("resourceId", "5", "7");
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, new Detail());
            Detail fresh = new Detail();
            scenario.edt.answers.put("delete", args -> resourceResult());
            scenario.edt.answers.put("list", args -> fresh);
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("delete", "getTypeList", "list");
            assertThat(idsOfCall(scenario, 0))
                    .containsExactly(BigInteger.valueOf(5), BigInteger.valueOf(7));
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r", "_admin.billing w");
            assertThat(action.getDetail()).isSameAs(fresh);
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST))
                    .isSameAs(fresh);
        }
    }

    @Test
    @DisplayName("should still show the list once after a failed delete, with the failure as an action error")
    void shouldStillShowTheListOnce_whenTheDeleteFails() throws Exception {
        try (Scenario scenario = new Scenario("POST", "delete")) {
            scenario.request.setParameter("resourceId", "5");
            scenario.edt.answers.put("delete", args -> {
                throw new IllegalStateException("fake failure");
            });
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("delete", "getTypeList", "list");
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r", "_admin.billing w");
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.delete.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
        }
    }

    // ---- the messages added after the list is shown again ----

    private static ResourceResult twoResponses() {
        ResourceResult result = new ResourceResult();
        for (long id : new long[] {5, 6}) {
            ResponseResult r = new ResponseResult();
            r.setResourceID(BigInteger.valueOf(id));
            CommonResult c = new CommonResult();
            c.setCode("CODE" + id);
            c.setMsg("fake message " + id);
            r.setResult(c);
            result.getResponse().add(r);
        }
        return result;
    }

    @Test
    @DisplayName("should add a success message per response and answer success when the delete succeeds")
    void shouldAddAMessagePerResponse_whenTheDeleteSucceeds() throws Exception {
        try (Scenario scenario = new Scenario("POST", "delete")) {
            scenario.request.setParameter("resourceId", "5", "6");
            ResourceResult deleted = twoResponses();
            scenario.edt.answers.put("delete", args -> deleted);
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("delete", "getTypeList", "list");
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action, org.mockito.Mockito.times(2)).getText(eq("resourceAction.delete.success"), text.capture());
            assertThat(text.getAllValues().get(0))
                    .containsExactly(McedtMessageCreator.responseResultToString(deleted.getResponse().get(0)));
            assertThat(text.getAllValues().get(1))
                    .containsExactly(McedtMessageCreator.responseResultToString(deleted.getResponse().get(1)));
            assertThat(action.getActionMessages()).hasSize(2);
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    @Test
    @DisplayName("should add only the failure and answer success when the delete service fails")
    void shouldAddOnlyTheFailure_whenTheDeleteServiceFails() throws Exception {
        try (Scenario scenario = new Scenario("POST", "delete"); LogCapture logs = LogCapture.forLogger(Resource2Action.class)) {
            scenario.request.setParameter("resourceId", "5");
            scenario.edt.answers.put("delete", args -> {
                throw new IllegalStateException("fake failure");
            });
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(action.getActionMessages()).isEmpty();
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(logs.messages()).containsExactly("Unable to delete");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(IllegalStateException.class).hasMessage("fake failure");
        }
    }

    @Test
    @DisplayName("should add one success message carrying the whole result and answer success when the submit succeeds")
    void shouldAddTheSuccessMessage_whenTheSubmitSucceeds() throws Exception {
        try (Scenario scenario = new Scenario("POST", "submit")) {
            scenario.request.setParameter("resourceId", "5", "6");
            ResourceResult submitted = twoResponses();
            scenario.edt.answers.put("submit", args -> submitted);
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("submit", "getTypeList", "list");
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.submit.success"), text.capture());
            assertThat(text.getValue()).containsExactly(McedtMessageCreator.resourceResultToString(submitted));
            assertThat(action.getActionMessages()).containsExactly("TEXT");
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    // ---- submit ----

    @Test
    @DisplayName("should call the submit service with the ticked ids")
    void shouldSubmitTheTickedIds_whenSubmitComes() throws Exception {
        try (Scenario scenario = new Scenario("POST", "submit")) {
            scenario.request.setParameter("resourceId", "11", "12", "13");
            scenario.edt.answers.put("submit", args -> {
                throw new IllegalStateException("fake failure");
            });

            scenario.action().execute();

            assertThat(scenario.edt.calls).containsExactly("submit");
            assertThat(idsOfCall(scenario, 0))
                    .containsExactly(BigInteger.valueOf(11), BigInteger.valueOf(12), BigInteger.valueOf(13));
        }
    }

    @Test
    @DisplayName("should answer success with the failure as an action error when the submit service fails")
    void shouldAnswerSuccessWithAnError_whenTheSubmitServiceFails() throws Exception {
        try (Scenario scenario = new Scenario("POST", "submit"); LogCapture logs = LogCapture.forLogger(Resource2Action.class)) {
            scenario.request.setParameter("resourceId", "11");
            scenario.edt.answers.put("submit", args -> {
                throw new IllegalStateException("fake failure");
            });
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.submit.failure"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(action.getActionMessages()).isEmpty();
            assertThat(logs.messages()).containsExactly("Unable to submit");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(IllegalStateException.class).hasMessage("fake failure");
        }
    }

    @Test
    @DisplayName("should drop the cached details and show the list once after a successful submit, asking each right once")
    void shouldShowTheListOnce_whenTheSubmitSucceeds() throws Exception {
        try (Scenario scenario = new Scenario("POST", "submit")) {
            scenario.request.setParameter("resourceId", "11");
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, new Detail());
            Detail fresh = new Detail();
            scenario.edt.answers.put("submit", args -> resourceResult());
            scenario.edt.answers.put("list", args -> fresh);
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("submit", "getTypeList", "list");
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r", "_admin.billing w");
            assertThat(action.getDetail()).isSameAs(fresh);
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST))
                    .isSameAs(fresh);
            assertThat(action.getActionMessages()).containsExactly("TEXT");
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    // ---- download ----

    private static DownloadData part(long id, String description, String content) {
        DownloadData data = new DownloadData();
        data.setResourceID(BigInteger.valueOf(id));
        data.setDescription(description);
        data.setContent(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return data;
    }

    @Test
    @DisplayName("should stream a ZIP with one entry per downloaded part and return NONE")
    void shouldStreamAZip_whenTheDownloadSucceeds() throws Exception {
        try (Scenario scenario = new Scenario("POST", "download")) {
            scenario.request.setParameter("resourceId", "5", "7");
            DownloadResult downloaded = new DownloadResult();
            downloaded.getData().add(part(5, "first file", "AAA"));
            downloaded.getData().add(part(7, "second file", "BBBB"));
            scenario.edt.answers.put("download", args -> downloaded);

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(idsOfCall(scenario, 0))
                    .containsExactly(BigInteger.valueOf(5), BigInteger.valueOf(7));
            File zip = File.createTempFile("mcedt-download", ".zip");
            try {
                Files.write(zip.toPath(), scenario.response.getContentAsByteArray());
                try (ZipFile archive = new ZipFile(zip)) {
                    List<String> names = new ArrayList<>();
                    archive.stream().map(ZipEntry::getName).forEach(names::add);
                    assertThat(names).containsExactly("5", "7");
                    ZipEntry first = archive.getEntry("5");
                    assertThat(first.getComment()).isEqualTo("first file");
                    assertThat(new String(archive.getInputStream(first).readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("AAA");
                    ZipEntry second = archive.getEntry("7");
                    assertThat(second.getComment()).isEqualTo("second file");
                    assertThat(new String(archive.getInputStream(second).readAllBytes(),
                            java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("BBBB");
                }
            } finally {
                Files.deleteIfExists(zip.toPath());
            }
        }
    }

    @Test
    @DisplayName("should set the ZIP content type and an attachment name with a time stamp")
    void shouldSetTheZipHeaders_whenTheDownloadSucceeds() throws Exception {
        try (Scenario scenario = new Scenario("POST", "download")) {
            DownloadResult downloaded = new DownloadResult();
            downloaded.getData().add(part(5, "first file", "AAA"));
            scenario.edt.answers.put("download", args -> downloaded);
            long before = System.currentTimeMillis();

            scenario.action().execute();

            long after = System.currentTimeMillis();
            assertThat(scenario.response.getContentType()).isEqualTo("application/zip");
            assertThat(scenario.response.getHeader("Content-Transfer-Encoding")).isEqualTo("binary");
            // The mock response is committed by a flush of its output stream: the action flushes after each entry.
            assertThat(scenario.response.isCommitted()).isTrue();
            // The archive is closed, which closes the response stream (finishing it would leave it open).
            assertThat(scenario.response.outputClosed).isTrue();
            // The headers are set before the stream is opened (a real container drops them once the response is
            // committed, which this mock does not), and the action never commits the response itself.
            assertThat(scenario.response.calls).containsExactly("setContentType", "setHeader:Content-Transfer-Encoding",
                    "setHeader:Content-Disposition", "getOutputStream");
            String disposition = scenario.response.getHeader("Content-Disposition");
            assertThat(disposition).matches("attachment; filename=\"mcedt_download_\\d+\\.zip\"");
            long stamp = Long.parseLong(disposition.replaceAll("\\D+", ""));
            assertThat(stamp).isBetween(before, after);
        }
    }

    @Test
    @DisplayName("should stream an empty ZIP and return NONE when the service returns no parts")
    void shouldStreamAnEmptyZip_whenTheServiceReturnsNoParts() throws Exception {
        try (Scenario scenario = new Scenario("POST", "download")) {
            scenario.edt.answers.put("download", args -> new DownloadResult());

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getContentType()).isEqualTo("application/zip");
            assertThat(new java.util.zip.ZipInputStream(
                    new ByteArrayInputStream(scenario.response.getContentAsByteArray())).getNextEntry()).isNull();
        }
    }

    @Test
    @DisplayName("should answer success with an action error, and write nothing, when the download service fails")
    void shouldAnswerSuccessWithAnError_whenTheDownloadServiceFails() throws Exception {
        try (Scenario scenario = new Scenario("POST", "download")) {
            scenario.request.setParameter("resourceId", "5");
            scenario.edt.answers.put("download", args -> {
                throw new IllegalStateException("fake failure");
            });
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.download.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(scenario.response.getContentType()).isNull();
            assertThat(scenario.response.getContentAsByteArray()).isEmpty();
            // A failed download leaves the response alone, so Struts can render the page.
            assertThat(scenario.response.isCommitted()).isFalse();
            assertThat(scenario.response.getStatus()).isEqualTo(200);
            assertThat(scenario.response.getErrorMessage()).isNull();
            assertThat(scenario.response.calls).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0} is refused before any service call")
    @ValueSource(strings = {"delete", "submit", "download"})
    @DisplayName("should refuse a mutating method, before asking any service, when a ticked id is not a number")
    void shouldRefuseWithoutCallingTheService_whenTheResourceIdIsNotANumber(String method) {
        try (Scenario scenario = new Scenario("POST", method)) {
            scenario.request.setParameter("resourceId", "12", "abc", "", "34");
            scenario.edt.answers.put("delete", args -> resourceResult());
            scenario.edt.answers.put("submit", args -> resourceResult());
            scenario.edt.answers.put("download", args -> new DownloadResult());
            Resource2Action action = scenario.action();

            // The ids are read before each method's try, so the parse failure leaves the action.
            assertThatThrownBy(action::execute).isInstanceOf(McedtResourceIdException.class);
            assertThat(scenario.edt.calls).isEmpty();
            assertThat(scenario.response.calls).isEmpty();
            assertThat(scenario.response.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    @DisplayName("should send an id larger than an int to the download service unchanged")
    void shouldSendTheIdIntact_whenItIsLargerThanAnInt() throws Exception {
        try (Scenario scenario = new Scenario("POST", "download")) {
            scenario.request.setParameter("resourceId", "3000000000");
            scenario.edt.answers.put("download", args -> new DownloadResult());

            scenario.action().execute();

            assertThat(idsOfCall(scenario, 0)).containsExactly(new BigInteger("3000000000"));
        }
    }

    @Test
    @DisplayName("should ask the download service for an empty list when no id is posted")
    void shouldAskForAnEmptyList_whenNoIdIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST", "download")) {
            scenario.edt.answers.put("download", args -> new DownloadResult());

            scenario.action().execute();

            assertThat(idsOfCall(scenario, 0)).isEmpty();
        }
    }

    // ---- the list page ----

    @Test
    @DisplayName("should load the type list and the resource list once, keep both in the session and expose them")
    void shouldLoadAndCacheBothLists_whenNothingIsCached() throws Exception {
        try (Scenario scenario = new Scenario("GET", null)) {
            TypeListResult types = new TypeListResult();
            Detail details = new Detail();
            scenario.edt.answers.put("getTypeList", args -> types);
            scenario.edt.answers.put("list", args -> details);
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("getTypeList", "list");
            assertThat(action.getTypeListResult()).isSameAs(types);
            assertThat(action.getDetail()).isSameAs(details);
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_TYPE_LIST)).isSameAs(types);
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST))
                    .isSameAs(details);
        }
    }

    @Test
    @DisplayName("should not call the service when both lists are already in the session")
    void shouldNotCallTheService_whenBothListsAreCached() throws Exception {
        try (Scenario scenario = new Scenario("GET", null)) {
            TypeListResult types = new TypeListResult();
            Detail details = new Detail();
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_TYPE_LIST, types);
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, details);
            Resource2Action action = scenario.action();

            action.execute();

            assertThat(scenario.edt.calls).isEmpty();
            assertThat(action.getTypeListResult()).isSameAs(types);
            assertThat(action.getDetail()).isSameAs(details);
        }
    }

    @Test
    @DisplayName("should ask for the list with the chosen type, status and page")
    void shouldAskForTheListWithTheFilters_whenTheyAreSet() throws Exception {
        try (Scenario scenario = new Scenario("GET", null)) {
            Resource2Action action = scenario.action();
            action.setResourceType("TYPE_A");
            action.setStatus("downloadable");
            action.setPageNo(3);

            action.execute();

            Object[] args = scenario.edt.argsOfCall(1);
            assertThat(args[0]).isEqualTo("TYPE_A");
            assertThat(args[1]).isEqualTo(ResourceStatus.DOWNLOADABLE);
            assertThat(args[2]).isEqualTo(BigInteger.valueOf(3));
        }
    }

    @ParameterizedTest(name = "resource type \"{0}\" is sent as null")
    @ValueSource(strings = {"", "   "})
    @DisplayName("should send a blank resource type as null")
    void shouldSendNull_whenTheResourceTypeIsBlank(String type) throws Exception {
        try (Scenario scenario = new Scenario("GET", null)) {
            Resource2Action action = scenario.action();
            action.setResourceType(type);

            action.execute();

            assertThat(scenario.edt.argsOfCall(1)[0]).isNull();
        }
    }

    @Test
    @DisplayName("should send no type, status or page when none is chosen")
    void shouldSendNulls_whenNoFilterIsChosen() throws Exception {
        try (Scenario scenario = new Scenario("GET", null)) {
            scenario.action().execute();

            Object[] args = scenario.edt.argsOfCall(1);
            assertThat(args[0]).isNull();
            assertThat(args[1]).isNull();
            assertThat(args[2]).isNull();
        }
    }

    @Test
    @DisplayName("should answer success with an action error, and cache nothing, when the resource list fails")
    void shouldAnswerSuccessWithAnError_whenTheListFails() throws Exception {
        try (Scenario scenario = new Scenario("GET", null); LogCapture logs = LogCapture.forLogger(Resource2Action.class)) {
            scenario.edt.answers.put("list", args -> {
                throw new IllegalStateException("fake failure");
            });
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getDetail()).isNull();
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST)).isNull();
            assertThat(logs.messages()).containsExactly("Unable to load resource list ");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(IllegalStateException.class).hasMessage("fake failure");
        }
    }

    @Test
    @DisplayName("should answer success with an action error, and cache nothing, when the type list fails")
    void shouldAnswerSuccessWithAnError_whenTheTypeListFails() throws Exception {
        try (Scenario scenario = new Scenario("GET", null); LogCapture logs = LogCapture.forLogger(Resource2Action.class)) {
            scenario.edt.answers.put("getTypeList", args -> {
                throw new IllegalStateException("fake failure");
            });
            Resource2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getTypeList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getTypeListResult()).isNull();
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_TYPE_LIST)).isNull();
            assertThat(logs.messages()).containsExactly("Unable to load type list");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(IllegalStateException.class).hasMessage("fake failure");
        }
    }

    // ---- getters and binding ----

    @Test
    @DisplayName("should list the resource statuses as the service's enum names, in the service's order")
    void shouldListTheStatuses_asTheEnumNamesInOrder() {
        try (Scenario scenario = new Scenario("GET", null)) {
            // The method upper-cases the first letter of each name, and the generated names are already upper case.
            assertThat(scenario.action().getResourceStatusValues())
                    .containsExactly("UPLOADED", "SUBMITTED", "WIP", "DOWNLOADABLE", "DELETED", "APPROVED", "DENIED");
        }
    }

    @ParameterizedTest(name = "status \"{0}\" is read as WIP")
    @ValueSource(strings = {"wip", "WIP", "Wip"})
    @DisplayName("should read a status ignoring case")
    void shouldReadTheStatus_ignoringCase(String status) {
        try (Scenario scenario = new Scenario("GET", null)) {
            Resource2Action action = scenario.action();
            action.setStatus(status);

            assertThat(action.getStatusAsResourceStatus()).isEqualTo(ResourceStatus.WIP);
        }
    }

    @Test
    @DisplayName("should read an unknown or missing status as null")
    void shouldReadNull_whenTheStatusIsUnknownOrMissing() {
        try (Scenario scenario = new Scenario("GET", null)) {
            Resource2Action action = scenario.action();
            assertThat(action.getStatusAsResourceStatus()).isNull();
            action.setStatus("bogus");
            assertThat(action.getStatusAsResourceStatus()).isNull();
            action.setStatus(" wip");
            assertThat(action.getStatusAsResourceStatus()).isNull();
        }
    }

    @Test
    @DisplayName("should read the page number as a BigInteger, or null when it is missing")
    void shouldReadThePageNumber_asABigInteger() {
        try (Scenario scenario = new Scenario("GET", null)) {
            Resource2Action action = scenario.action();
            assertThat(action.getPageNoAsBigInt()).isNull();
            action.setPageNo(4);
            assertThat(action.getPageNoAsBigInt()).isEqualTo(BigInteger.valueOf(4));
        }
    }

    @Test
    @DisplayName("should let Struts bind the four request fields: each setter carries @StrutsParameter")
    void shouldBindTheFourFields_becauseEachSetterIsAnnotated() throws Exception {
        for (Method setter : List.of(
                Resource2Action.class.getMethod("setResourceType", String.class),
                Resource2Action.class.getMethod("setStatus", String.class),
                Resource2Action.class.getMethod("setPageNo", Integer.class),
                Resource2Action.class.getMethod("setServiceIdSent", String.class))) {
            assertThat(setter.isAnnotationPresent(StrutsParameter.class)).as(setter.getName()).isTrue();
        }
    }

    @Test
    @DisplayName("should return each field it was given")
    void shouldReturnEachField_whenItIsSet() {
        try (Scenario scenario = new Scenario("GET", null)) {
            Resource2Action action = scenario.action();
            action.setResourceType("TYPE_A");
            action.setStatus("denied");
            action.setPageNo(9);
            action.setServiceIdSent("42");

            assertThat(action.getResourceType()).isEqualTo("TYPE_A");
            assertThat(action.getStatus()).isEqualTo("denied");
            assertThat(action.getPageNo()).isEqualTo(9);
            assertThat(action.getServiceIdSent()).isEqualTo("42");
        }
    }
}
