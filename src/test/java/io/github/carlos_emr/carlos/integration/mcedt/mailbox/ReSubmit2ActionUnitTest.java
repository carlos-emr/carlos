/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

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
import static org.mockito.Mockito.when;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.McedtResourceIdException;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import javax.xml.datatype.DatatypeFactory;
import javax.xml.datatype.XMLGregorianCalendar;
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
 * Pins {@link ReSubmit2Action}, the action behind the MCEDT mailbox "re-submit" button: the
 * {@code _admin.billing} write right and POST rule it asks (and nothing more), the service id it chooses
 * for the submit call, the submit call itself, the success and failure messages it turns each response into,
 * and the resource list it then rebuilds into the session ({@code resourceListSent}, {@code resultSize},
 * {@code resourceTypeList}). FAKE data only; the EDT service is a recording stand-in, never a real endpoint.
 *
 * <p>The ticked ids are read as whole numbers of any size; an id that is not a number stops the request with
 * a {@link McedtResourceIdException} (answered with HTTP 400) before any service is asked.</p>
 *
 * <p>The privilege and method rules themselves are also covered by {@code McedtSecurityUnitTest} (the helper
 * asks the write right for {@code requireWrite}); this class pins that this action asks the write right and
 * not the read right, and asks it before the POST rule.</p>
 */
@Tag("unit")
@Tag("mcedt")
@DisplayName("MCEDT ReSubmit2Action: gates, service id, submit, messages and rebuilt list")
class ReSubmit2ActionUnitTest {

    private static final String DEFAULT_SERVICE_ID = "DEFAULT-SVC";

    /** A recording EDT service: each call is noted by name, and each method answers from a table. */
    private static final class FakeEdt {
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        final List<Object[]> args = Collections.synchronizedList(new ArrayList<>());
        final Map<String, Function<Object[], Object>> answers = new ConcurrentHashMap<>();

        EDTDelegate proxy() {
            return (EDTDelegate) Proxy.newProxyInstance(
                    EDTDelegate.class.getClassLoader(), new Class<?>[] {EDTDelegate.class}, (p, m, a) -> {
                        calls.add(m.getName());
                        args.add(a == null ? new Object[0] : a);
                        Function<Object[], Object> answer = answers.get(m.getName());
                        return answer == null ? null : answer.apply(a);
                    });
        }

        Object[] argsOf(String name) {
            return args.get(calls.indexOf(name));
        }
    }

    /** One request, the stand-in service and the static mocks the action reads. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final CarlosProperties properties = mock(CarlosProperties.class);
        final FakeEdt edt = new FakeEdt();
        final List<String> privilegeQuestions = Collections.synchronizedList(new ArrayList<>());
        /** One entry per ask for a delegate: {@code serviceId=<id>} or {@code default}. */
        final List<String> factoryAsks = Collections.synchronizedList(new ArrayList<>());
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        final MockedStatic<DelegateFactory> delegateFactory = mockStatic(DelegateFactory.class);
        final MockedStatic<CarlosProperties> carlosProperties = mockStatic(CarlosProperties.class);

        Scenario(String httpMethod) {
            request.setMethod(httpMethod);
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            delegateFactory.when(() -> DelegateFactory.getEDTDelegateInstance(org.mockito.ArgumentMatchers.<String>any()))
                    .thenAnswer(call -> {
                        factoryAsks.add("serviceId=" + call.getArgument(0));
                        return edt.proxy();
                    });
            delegateFactory.when(DelegateFactory::getEDTDelegateInstance).thenAnswer(call -> {
                factoryAsks.add("default");
                return edt.proxy();
            });
            carlosProperties.when(CarlosProperties::getInstance).thenReturn(properties);
            doReturn(DEFAULT_SERVICE_ID).when(properties).getProperty("mcedt.service.id");
            grant("w");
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

        /** The action as Struts builds it, with its text lookup answered by "TEXT". */
        ReSubmit2Action action() {
            ReSubmit2Action action = spy(new ReSubmit2Action());
            doReturn("TEXT").when(action).getText(anyString(), any(String[].class));
            return action;
        }

        /** The ids ticked on the page. */
        Scenario ids(String... ids) {
            request.setParameter("resourceId", ids);
            return this;
        }

        @SuppressWarnings("unchecked")
        List<DetailDataCustom> sentList() {
            return (List<DetailDataCustom>) request.getSession().getAttribute("resourceListSent");
        }

        @Override
        public void close() {
            carlosProperties.close();
            delegateFactory.close();
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    private static ResponseResult response(long id, String code, String msg) {
        ResponseResult r = new ResponseResult();
        r.setResourceID(BigInteger.valueOf(id));
        CommonResult c = new CommonResult();
        c.setCode(code);
        c.setMsg(msg);
        r.setResult(c);
        return r;
    }

    private static ResourceResult resultOf(ResponseResult... responses) {
        ResourceResult result = new ResourceResult();
        for (ResponseResult r : responses) {
            result.getResponse().add(r);
        }
        return result;
    }

    private static TypeListData typeData(String type, String descriptionEn) {
        TypeListData d = new TypeListData();
        d.setResourceType(type);
        d.setDescriptionEn(descriptionEn);
        return d;
    }

    private static TypeListResult typeListOf(TypeListData... data) {
        TypeListResult result = new TypeListResult();
        for (TypeListData d : data) {
            result.getData().add(d);
        }
        return result;
    }

    private static DetailData detailData(long id, String type, String description, ResourceStatus status) {
        DetailData d = new DetailData();
        d.setResourceID(BigInteger.valueOf(id));
        d.setResourceType(type);
        d.setDescription(description);
        d.setStatus(status);
        return d;
    }

    private static Detail detailOf(BigInteger size, DetailData... rows) {
        Detail detail = new Detail();
        detail.setResultSize(size);
        for (DetailData d : rows) {
            detail.getData().add(d);
        }
        return detail;
    }

    /** The id list the stand-in service received in its submit call. */
    @SuppressWarnings("unchecked")
    private static List<Object> idsSubmitted(Scenario scenario) {
        return (List<Object>) scenario.edt.argsOf("submit")[0];
    }

    private static final String OK_CODE = "IEDTS0001";

    // ---- rights and the method rule ----

    @Test
    @DisplayName("should refuse with the write-right message and call no service when nothing is granted")
    void shouldRefuse_whenNothingIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant("none");

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing w)");
            assertThat(scenario.edt.calls).isEmpty();
            assertThat(scenario.factoryAsks).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse when only the read right is granted: this action asks the write right")
    void shouldRefuse_whenOnlyTheReadRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant("r");

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing w)");
            assertThat(scenario.edt.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse when there is no signed-in user")
    void shouldRefuse_whenThereIsNoSignedInUser() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.noSignedInUser();

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing w)");
            assertThat(scenario.edt.calls).isEmpty();
        }
    }

    @ParameterizedTest(name = "a {0} is refused as not a POST")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("should refuse a request that is not a POST even with every right")
    void shouldRefuseWithThePostMessage_whenTheMethodIsNotPost(String httpMethod) {
        try (Scenario scenario = new Scenario(httpMethod)) {
            scenario.grant("r", "w");
            scenario.ids("5");

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("MCEDT mutation requires POST");
            assertThat(scenario.edt.calls).isEmpty();
            assertThat(scenario.factoryAsks).isEmpty();
        }
    }

    @Test
    @DisplayName("should ask the write right before the POST rule: a GET with nothing granted gets the write message")
    void shouldAskTheWriteRightFirst_whenAGetComesAndNothingIsGranted() {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant("none");

            assertThatThrownBy(() -> scenario.action().execute())
                    .hasMessage("missing required sec object (_admin.billing w)");
        }
    }

    @Test
    @DisplayName("should ask only the write right of _admin.billing, with no patient, and admit a lower-case post")
    void shouldAskOnlyTheWriteRight_whenALowerCasePostComes() throws Exception {
        try (Scenario scenario = new Scenario("post")) {
            scenario.ids("5");
            scenario.edt.answers.put("submit", args -> resultOf(response(5, OK_CODE, "done")));

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing w");
            assertThat(scenario.edt.calls).contains("submit");
        }
    }

    // ---- the service id ----

    @Test
    @DisplayName("should submit through the delegate for the posted service id, passed as given")
    void shouldAskForThePostedServiceId_whenOneIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("5");
            scenario.request.setParameter("serviceId", " SVC1 ");
            scenario.edt.answers.put("submit", args -> resultOf(response(5, OK_CODE, "done")));

            scenario.action().execute();

            assertThat(scenario.factoryAsks.get(0)).isEqualTo("serviceId= SVC1 ");
        }
    }

    @Test
    @DisplayName("should use the configured default service id when none is posted")
    void shouldUseTheDefaultServiceId_whenNoneIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("5");
            scenario.edt.answers.put("submit", args -> resultOf(response(5, OK_CODE, "done")));

            scenario.action().execute();

            assertThat(scenario.factoryAsks.get(0)).isEqualTo("serviceId=" + DEFAULT_SERVICE_ID);
        }
    }

    @ParameterizedTest(name = "service id \"{0}\" is blank and gets the default")
    @ValueSource(strings = {"", "   ", "\t"})
    @DisplayName("should use the configured default service id when the posted one is blank")
    void shouldUseTheDefaultServiceId_whenThePostedOneIsBlank(String blank) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("5");
            scenario.request.setParameter("serviceId", blank);
            scenario.edt.answers.put("submit", args -> resultOf(response(5, OK_CODE, "done")));

            scenario.action().execute();

            assertThat(scenario.factoryAsks.get(0)).isEqualTo("serviceId=" + DEFAULT_SERVICE_ID);
        }
    }

    @Test
    @DisplayName("should ask the delegate factory with no service id when none is posted and none is configured")
    void shouldAskWithNull_whenNeitherIsAvailable() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            doReturn(null).when(scenario.properties).getProperty("mcedt.service.id");
            scenario.ids("5");
            scenario.edt.answers.put("submit", args -> resultOf(response(5, OK_CODE, "done")));

            scenario.action().execute();

            assertThat(scenario.factoryAsks.get(0)).isEqualTo("serviceId=null");
        }
    }

    // ---- the submit call ----

    @Test
    @DisplayName("should submit the ticked ids as numbers, in order, once")
    void shouldSubmitTheTickedIds_whenTheyArePosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("11", "12", "13");
            scenario.edt.answers.put("submit", args -> resultOf(response(11, OK_CODE, "done")));

            scenario.action().execute();

            assertThat(scenario.edt.calls.stream().filter("submit"::equals).count()).isEqualTo(1);
            assertThat(idsSubmitted(scenario))
                    .containsExactly(BigInteger.valueOf(11), BigInteger.valueOf(12), BigInteger.valueOf(13));
        }
    }

    @Test
    @DisplayName("should refuse the request, before asking for any service, when a ticked id is not a number")
    void shouldRefuseWithoutCallingTheService_whenTheResourceIdIsNotANumber() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("12", "abc", "", "34");
            scenario.edt.answers.put("submit", args -> resultOf(response(12, OK_CODE, "done")));
            ReSubmit2Action action = scenario.action();

            // The ids are read before the try, so the parse failure leaves the action instead of becoming an error.
            assertThatThrownBy(action::execute).isInstanceOf(McedtResourceIdException.class);
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing w");
            assertThat(scenario.factoryAsks).isEmpty();
            assertThat(scenario.edt.calls).isEmpty();
            assertThat(scenario.request.getSession().getAttribute("resourceListSent")).isNull();
        }
    }

    @Test
    @DisplayName("should submit an id larger than an int unchanged")
    void shouldSubmitTheIdIntact_whenItIsLargerThanAnInt() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("3000000000");
            scenario.edt.answers.put("submit", args -> resultOf(response(3_000_000_000L, OK_CODE, "done")));

            scenario.action().execute();

            assertThat(idsSubmitted(scenario)).containsExactly(new BigInteger("3000000000"));
        }
    }

    @Test
    @DisplayName("should not call submit when no id is posted, and answer success with a failure error and no list")
    void shouldNotSubmit_whenNoIdIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            ReSubmit2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).doesNotContain("submit");
            verify(action).getText(eq("uploadAction.submit.failure"), any(String[].class));
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(action.getActionMessages()).isEmpty();
            assertThat(scenario.request.getSession().getAttribute("resourceListSent")).isNull();
        }
    }

    // ---- messages ----

    @Test
    @DisplayName("should add one success message carrying the whole result for a response with code IEDTS0001")
    void shouldAddASuccessMessage_whenTheCodeIsTheSuccessCode() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("5");
            ResourceResult submitted = resultOf(response(5, OK_CODE, "done"));
            scenario.edt.answers.put("submit", args -> submitted);
            ReSubmit2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("uploadAction.submit.success"), text.capture());
            assertThat(text.getValue()).containsExactly(McedtMessageCreator.resourceResultToString(submitted));
            assertThat(action.getActionMessages()).containsExactly("TEXT");
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    @Test
    @DisplayName("should add an error with the response's own message for any other code")
    void shouldAddAFailureError_whenTheCodeIsNotTheSuccessCode() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("5");
            scenario.edt.answers.put("submit", args -> resultOf(response(5, "IEDTE0099", "fake rejection")));
            ReSubmit2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("uploadAction.submit.failure"), text.capture());
            assertThat(text.getValue()).containsExactly("fake rejection");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(action.getActionMessages()).isEmpty();
        }
    }

    @ParameterizedTest(name = "code \"{0}\" is not the success code")
    @ValueSource(strings = {"iedts0001", "IEDTS0001 ", "IEDTS0002", ""})
    @DisplayName("should compare the success code exactly")
    void shouldCompareTheSuccessCode_exactly(String code) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("5");
            scenario.edt.answers.put("submit", args -> resultOf(response(5, code, "fake rejection")));
            ReSubmit2Action action = scenario.action();

            action.execute();

            assertThat(action.getActionMessages()).isEmpty();
            assertThat(action.getActionErrors()).containsExactly("TEXT");
        }
    }

    @Test
    @DisplayName("should add one message or error per response, and each success carries the whole result")
    void shouldAddOneMessagePerResponse_whenTheResponsesDiffer() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("5", "6", "7");
            ResourceResult submitted = resultOf(
                    response(5, OK_CODE, "done"), response(6, "IEDTE0099", "fake rejection"), response(7, OK_CODE, "done"));
            scenario.edt.answers.put("submit", args -> submitted);
            ReSubmit2Action action = scenario.action();

            action.execute();

            assertThat(action.getActionMessages()).hasSize(2);
            assertThat(action.getActionErrors()).hasSize(1);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action, org.mockito.Mockito.times(2)).getText(eq("uploadAction.submit.success"), text.capture());
            assertThat(text.getAllValues()).allSatisfy(values ->
                    assertThat(values).containsExactly(McedtMessageCreator.resourceResultToString(submitted)));
        }
    }

    @Test
    @DisplayName("should answer success with the failure as an action error when a response has no result")
    void shouldAnswerSuccessWithAnError_whenAResponseHasNoResult() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.ids("5");
            ResponseResult bare = new ResponseResult();
            bare.setResourceID(BigInteger.valueOf(5));
            scenario.edt.answers.put("submit", args -> resultOf(bare));
            ReSubmit2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(action).getText(eq("uploadAction.submit.failure"), any(String[].class));
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(scenario.request.getSession().getAttribute("resourceListSent")).isNull();
        }
    }

    @Test
    @DisplayName("should answer success with the failure as an action error, and fetch no list, when submit fails")
    void shouldAnswerSuccessWithAnError_whenTheSubmitServiceFails() throws Exception {
        try (Scenario scenario = new Scenario("POST"); LogCapture logs = LogCapture.forLogger(ReSubmit2Action.class)) {
            scenario.ids("5");
            scenario.edt.answers.put("submit", args -> {
                throw new IllegalStateException("fake failure");
            });
            ReSubmit2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("uploadAction.submit.failure"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(scenario.edt.calls).containsExactly("submit");
            assertThat(scenario.request.getSession().getAttribute("resourceListSent")).isNull();
            assertThat(logs.messages()).containsExactly("Unable to submit resource ");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(IllegalStateException.class).hasMessage("fake failure");
        }
    }

    // ---- the list rebuilt afterwards ----

    private static void answerSubmitOk(Scenario scenario) {
        scenario.ids("5");
        scenario.edt.answers.put("submit", args -> resultOf(response(5, OK_CODE, "done")));
    }

    @Test
    @DisplayName("should fetch the list and the type list after a submit, through the default delegate")
    void shouldFetchBothLists_whenNothingIsCached() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);

            scenario.action().execute();

            assertThat(scenario.edt.calls).containsExactly("submit", "list", "getTypeList");
            assertThat(scenario.factoryAsks).containsExactly("serviceId=" + DEFAULT_SERVICE_ID, "default");
        }
    }

    @Test
    @DisplayName("should map each listed row with the type description, the other fields and the sent service id")
    void shouldMapEachRow_whenTheListIsFetched() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            XMLGregorianCalendar created = DatatypeFactory.newInstance().newXMLGregorianCalendar("2026-01-02T03:04:05");
            XMLGregorianCalendar modified = DatatypeFactory.newInstance().newXMLGregorianCalendar("2026-02-03T04:05:06");
            CommonResult rowResult = new CommonResult();
            rowResult.setCode("ROW");
            DetailData row = detailData(21, "T1", "first row", ResourceStatus.DOWNLOADABLE);
            row.setCreateTimestamp(created);
            row.setModifyTimestamp(modified);
            row.setResult(rowResult);
            DetailData second = detailData(22, "T2", "second row", ResourceStatus.WIP);
            scenario.edt.answers.put("list", args -> detailOf(BigInteger.valueOf(2), row, second));
            scenario.edt.answers.put("getTypeList", args -> typeListOf(typeData("T1", "Type One"), typeData("T2", "Type Two")));
            ReSubmit2Action action = scenario.action();
            action.setServiceIdSent("SENT");

            action.execute();

            List<DetailDataCustom> sent = scenario.sentList();
            assertThat(sent).hasSize(2);
            DetailDataCustom first = sent.get(0);
            assertThat(first.getResourceID()).isEqualTo(BigInteger.valueOf(21));
            assertThat(first.getDescription()).isEqualTo("first row");
            assertThat(first.getResourceType()).isEqualTo("Type One");
            assertThat(first.getStatus()).isEqualTo(ResourceStatus.DOWNLOADABLE);
            // DetailDataCustom keeps each time stamp as its XML text, so a read answers an equal copy.
            assertThat(first.getCreateTimestamp()).isEqualTo(created);
            assertThat(first.getCreateTimestamp().toXMLFormat()).isEqualTo("2026-01-02T03:04:05");
            assertThat(first.getModifyTimestamp()).isEqualTo(modified);
            assertThat(first.getModifyTimestamp().toXMLFormat()).isEqualTo("2026-02-03T04:05:06");
            assertThat(first.getResult()).isSameAs(rowResult);
            assertThat(first.getServiceId()).isEqualTo("SENT");
            assertThat(sent.get(1).getResourceID()).isEqualTo(BigInteger.valueOf(22));
            assertThat(sent.get(1).getResourceType()).isEqualTo("Type Two");
            assertThat(sent.get(1).getServiceId()).isEqualTo("SENT");
        }
    }

    @Test
    @DisplayName("should match the type code ignoring case and surrounding spaces, and describe an unknown type as empty")
    void shouldMatchTheTypeCodeLoosely_whenTheRowsAreMapped() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            scenario.edt.answers.put("list", args -> detailOf(BigInteger.ONE,
                    detailData(21, "  t1 ", "loose", ResourceStatus.WIP), detailData(22, "ZZ", "unknown", ResourceStatus.WIP)));
            scenario.edt.answers.put("getTypeList", args -> typeListOf(typeData(" T1", "Type One")));

            scenario.action().execute();

            assertThat(scenario.sentList()).extracting(DetailDataCustom::getResourceType).containsExactly("Type One", "");
        }
    }

    @Test
    @DisplayName("should describe a row with the first matching type when two type entries match")
    void shouldTakeTheFirstMatchingType_whenTwoTypeEntriesMatch() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            scenario.edt.answers.put("list", args -> detailOf(BigInteger.ONE, detailData(21, "T1", "row", ResourceStatus.WIP)));
            scenario.edt.answers.put("getTypeList",
                    args -> typeListOf(typeData("T1", "First"), typeData("t1", "Second")));

            scenario.action().execute();

            assertThat(scenario.sentList()).extracting(DetailDataCustom::getResourceType).containsExactly("First");
        }
    }

    @Test
    @DisplayName("should keep the list size in the session")
    void shouldKeepTheResultSize_whenTheListIsFetched() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            scenario.edt.answers.put("list", args -> detailOf(BigInteger.valueOf(42)));

            scenario.action().execute();

            assertThat(scenario.request.getSession().getAttribute("resultSize")).isEqualTo(BigInteger.valueOf(42));
        }
    }

    @Test
    @DisplayName("should keep a null list size and an empty sent list when the service returns no list")
    void shouldKeepANullSizeAndAnEmptyList_whenTheServiceReturnsNoList() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            scenario.request.getSession().setAttribute("resultSize", BigInteger.TEN);

            scenario.action().execute();

            assertThat(scenario.request.getSession().getAttribute("resultSize")).isNull();
            assertThat(scenario.sentList()).isEmpty();
        }
    }

    @Test
    @DisplayName("should ask for the list with the chosen type, status and page, and a blank type as null")
    void shouldAskForTheListWithTheFilters_whenTheyAreSet() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            ReSubmit2Action action = scenario.action();
            action.setResourceType("TYPE_A");
            action.setStatus("downloadable");
            action.setPageNo(3);

            action.execute();

            Object[] args = scenario.edt.argsOf("list");
            assertThat(args[0]).isEqualTo("TYPE_A");
            assertThat(args[1]).isEqualTo(ResourceStatus.DOWNLOADABLE);
            assertThat(args[2]).isEqualTo(BigInteger.valueOf(3));
        }
    }

    @ParameterizedTest(name = "resource type \"{0}\" is sent as null")
    @ValueSource(strings = {"", "   "})
    @DisplayName("should send a blank resource type as null")
    void shouldSendNull_whenTheResourceTypeIsBlank(String type) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            ReSubmit2Action action = scenario.action();
            action.setResourceType(type);

            action.execute();

            assertThat(scenario.edt.argsOf("list")[0]).isNull();
        }
    }

    @Test
    @DisplayName("should send no type, status or page when none is chosen")
    void shouldSendNulls_whenNoFilterIsChosen() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);

            scenario.action().execute();

            Object[] args = scenario.edt.argsOf("list");
            assertThat(args[0]).isNull();
            assertThat(args[1]).isNull();
            assertThat(args[2]).isNull();
        }
    }

    @Test
    @DisplayName("should store the fetched type list under both session keys")
    void shouldStoreTheTypeList_whenItIsFetched() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            TypeListResult types = typeListOf(typeData("T1", "Type One"));
            scenario.edt.answers.put("getTypeList", args -> types);
            ReSubmit2Action action = scenario.action();

            action.execute();

            assertThat(action.getTypeListResult()).isSameAs(types);
            assertThat(scenario.request.getSession().getAttribute("resourceTypeList")).isSameAs(types);
            assertThat(scenario.request.getSession().getAttribute(McedtConstants.SESSION_KEY_TYPE_LIST)).isSameAs(types);
        }
    }

    @Test
    @DisplayName("should use the type list already kept under resourceTypeList and not ask the service for it")
    void shouldUseTheKeptTypeList_whenResourceTypeListIsInTheSession() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            TypeListResult kept = typeListOf(typeData("T1", "Kept One"));
            scenario.request.getSession().setAttribute("resourceTypeList", kept);
            scenario.edt.answers.put("list", args -> detailOf(BigInteger.ONE, detailData(21, "T1", "row", ResourceStatus.WIP)));
            ReSubmit2Action action = scenario.action();

            action.execute();

            assertThat(scenario.edt.calls).doesNotContain("getTypeList");
            assertThat(action.getTypeListResult()).isSameAs(kept);
            assertThat(scenario.sentList()).extracting(DetailDataCustom::getResourceType).containsExactly("Kept One");
        }
    }

    @Test
    @DisplayName("should reuse the type list kept under the shared MCEDT key without asking the service")
    void shouldReuseTheSharedTypeList_whenOnlyTheSharedKeyIsSet() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            TypeListResult shared = typeListOf(typeData("T1", "Shared One"));
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_TYPE_LIST, shared);
            scenario.edt.answers.put("list", args -> detailOf(BigInteger.ONE, detailData(21, "T1", "row", ResourceStatus.WIP)));

            scenario.action().execute();

            assertThat(scenario.edt.calls).doesNotContain("getTypeList");
            assertThat(scenario.request.getSession().getAttribute("resourceTypeList")).isSameAs(shared);
            assertThat(scenario.sentList()).extracting(DetailDataCustom::getResourceType).containsExactly("Shared One");
        }
    }

    @Test
    @DisplayName("should show no error and an empty list when the type list fails and there are no rows")
    void shouldShowNoError_whenTheTypeListFailsAndThereAreNoRows() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            scenario.edt.answers.put("getTypeList", args -> {
                throw new IllegalStateException("fake failure");
            });
            ReSubmit2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.sentList()).isEmpty();
            assertThat(action.getActionErrors()).isEmpty();
            assertThat(action.getTypeListResult()).isNull();
        }
    }

    @Test
    @DisplayName("should report the list fault and keep an empty list when the type list failed and there is a row")
    void shouldReportTheListFault_whenTheTypeListFailsAndThereIsARow() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            scenario.edt.answers.put("list", args -> detailOf(BigInteger.ONE, detailData(21, "T1", "row", ResourceStatus.WIP)));
            scenario.edt.answers.put("getTypeList", args -> {
                throw new IllegalStateException("fake failure");
            });
            ReSubmit2Action action = scenario.action();

            action.execute();

            verify(action).getText(eq("resourceAction.getResourceList.fault"), any(String[].class));
            assertThat(scenario.sentList()).isEmpty();
        }
    }

    @Test
    @DisplayName("should skip the whole fetch and send an empty list when the details are already in the session")
    void shouldSendAnEmptyList_whenTheDetailsAreAlreadyCached() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            scenario.request.getSession().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST,
                    detailOf(BigInteger.ONE, detailData(21, "T1", "cached", ResourceStatus.WIP)));
            scenario.request.getSession().setAttribute("resultSize", BigInteger.TEN);

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.edt.calls).containsExactly("submit");
            assertThat(scenario.sentList()).isEmpty();
            assertThat(scenario.request.getSession().getAttribute("resultSize")).isEqualTo(BigInteger.TEN);
        }
    }

    @Test
    @DisplayName("should keep the success message and add the list fault, with an empty list, when listing fails")
    void shouldKeepTheMessageAndAddTheFault_whenTheListFails() throws Exception {
        try (Scenario scenario = new Scenario("POST"); LogCapture logs = LogCapture.forLogger(ReSubmit2Action.class)) {
            answerSubmitOk(scenario);
            scenario.edt.answers.put("list", args -> {
                throw new IllegalStateException("fake failure");
            });
            ReSubmit2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getActionMessages()).containsExactly("TEXT");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(scenario.sentList()).isEmpty();
            assertThat(logs.messages()).containsExactly("Unable to load resource list ");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(IllegalStateException.class).hasMessage("fake failure");
        }
    }

    @Test
    @DisplayName("should send an empty list and keep the size when the service answers a detail whose data is null")
    void shouldSendAnEmptyList_whenTheServiceDataIsNull() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            answerSubmitOk(scenario);
            // The generated Detail never returns null data (its getData() creates an empty list), so this uses
            // a stand-in to reach the action's own null check; it pins that check as it is.
            Detail detail = mock(Detail.class);
            when(detail.getData()).thenReturn(null);
            when(detail.getResultSize()).thenReturn(BigInteger.valueOf(3));
            scenario.edt.answers.put("list", args -> detail);
            scenario.edt.answers.put("getTypeList", args -> typeListOf(typeData("T1", "Type One")));
            ReSubmit2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.sentList()).isEmpty();
            assertThat(scenario.request.getSession().getAttribute("resultSize")).isEqualTo(BigInteger.valueOf(3));
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    // ---- getters and binding ----

    @Test
    @DisplayName("should list the resource statuses as the service's enum names, in the service's order")
    void shouldListTheStatuses_asTheEnumNamesInOrder() {
        try (Scenario scenario = new Scenario("POST")) {
            // The method upper-cases the first letter of each name, and the generated names are already upper case.
            assertThat(scenario.action().getResourceStatusValues())
                    .containsExactly("UPLOADED", "SUBMITTED", "WIP", "DOWNLOADABLE", "DELETED", "APPROVED", "DENIED");
        }
    }

    @ParameterizedTest(name = "status \"{0}\" is read as WIP")
    @ValueSource(strings = {"wip", "WIP", "Wip"})
    @DisplayName("should read a status ignoring case")
    void shouldReadTheStatus_ignoringCase(String status) {
        try (Scenario scenario = new Scenario("POST")) {
            ReSubmit2Action action = scenario.action();
            action.setStatus(status);

            assertThat(action.getStatusAsResourceStatus()).isEqualTo(ResourceStatus.WIP);
        }
    }

    @Test
    @DisplayName("should read an unknown or missing status as null")
    void shouldReadNull_whenTheStatusIsUnknownOrMissing() {
        try (Scenario scenario = new Scenario("POST")) {
            ReSubmit2Action action = scenario.action();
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
        try (Scenario scenario = new Scenario("POST")) {
            ReSubmit2Action action = scenario.action();
            assertThat(action.getPageNoAsBigInt()).isNull();
            action.setPageNo(4);
            assertThat(action.getPageNoAsBigInt()).isEqualTo(BigInteger.valueOf(4));
        }
    }

    @Test
    @DisplayName("should let Struts bind the four request fields: each setter carries @StrutsParameter")
    void shouldBindTheFourFields_becauseEachSetterIsAnnotated() throws Exception {
        for (Method setter : List.of(
                ReSubmit2Action.class.getMethod("setResourceType", String.class),
                ReSubmit2Action.class.getMethod("setStatus", String.class),
                ReSubmit2Action.class.getMethod("setPageNo", Integer.class),
                ReSubmit2Action.class.getMethod("setServiceIdSent", String.class))) {
            assertThat(setter.isAnnotationPresent(StrutsParameter.class)).as(setter.getName()).isTrue();
        }
    }

    @Test
    @DisplayName("should return each field it was given")
    void shouldReturnEachField_whenItIsSet() {
        try (Scenario scenario = new Scenario("POST")) {
            ReSubmit2Action action = scenario.action();
            action.setResourceType("TYPE_A");
            action.setStatus("denied");
            action.setPageNo(9);
            action.setServiceIdSent("42");
            Detail detail = new Detail();
            action.setDetail(detail);

            assertThat(action.getResourceType()).isEqualTo("TYPE_A");
            assertThat(action.getStatus()).isEqualTo("denied");
            assertThat(action.getPageNo()).isEqualTo(9);
            assertThat(action.getServiceIdSent()).isEqualTo("42");
            assertThat(action.getDetail()).isSameAs(detail);
        }
    }
}
