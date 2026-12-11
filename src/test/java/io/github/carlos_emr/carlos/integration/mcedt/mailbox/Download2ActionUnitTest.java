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
import static org.mockito.ArgumentMatchers.nullable;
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
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import io.github.carlos_emr.carlos.integration.mcedt.McedtResourceIdException;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Pins {@link Download2Action}, the MCEDT mailbox download: the {@code _admin.billing} read right every call
 * needs, the write right and POST rule of the two methods that fetch files, the dispatch on the {@code method}
 * parameter, the calls made to the EDT service, the files written into the configured inbox directory (under
 * the ministry's own file names), the durable "last downloaded id" file, the lists and statuses kept in the
 * session, and the error answers. FAKE data only; the EDT service is a recording stand-in and every file is
 * written under a private temporary directory, never a real endpoint or inbox.
 *
 * <p>The resource ids of the page list are sorted as numbers. The ticked ids are read as whole numbers of
 * any size, and an id that is not a number stops {@code download} and {@code userDownload} with a
 * {@link McedtResourceIdException} (answered with HTTP 400) before any service is asked. {@code changeDisplay} always replaces the rows
 * kept under {@code resourceListDL}: with an empty list, and the service's own message or the failure as an
 * action error, when the service refuses the list or fails.</p>
 *
 * <p>Pinned as it is, for a maintainer to judge: the {@code getLastDownloadedID} method value answers the
 * stored id itself as the Struts result name; {@code download} reads the session list outside its
 * {@code try}, so a missing list throws; and a name the file validator refuses stops the run after the
 * earlier files were written.</p>
 */
@Tag("unit")
@Tag("mcedt")
@DisplayName("MCEDT mailbox Download2Action: gates, dispatch, inbox files and checkpoint")
class Download2ActionUnitTest {

    private static final String LIST_KEY = "resourceList";
    private static final String ID_KEY = "resourceID";
    private static final String TYPE_LIST_KEY = "resourceTypeList";
    private static final String CHECKPOINT_NAME = "last_downloaded_id.txt";

    @TempDir
    Path temp;

    /** A recording EDT service: each call is noted by name, and each method answers from a table. */
    private static final class FakeEdt {
        final String name;
        final List<String> calls;
        final List<Object[]> argsSeen = Collections.synchronizedList(new ArrayList<>());
        final Map<String, Function<Object[], Object>> answers = new ConcurrentHashMap<>();

        FakeEdt(String name, List<String> calls) {
            this.name = name;
            this.calls = calls;
        }

        EDTDelegate proxy() {
            return (EDTDelegate) Proxy.newProxyInstance(
                    EDTDelegate.class.getClassLoader(), new Class<?>[] {EDTDelegate.class}, (p, m, args) -> {
                        calls.add(name + "." + m.getName());
                        argsSeen.add(args == null ? new Object[0] : args);
                        Function<Object[], Object> answer = answers.get(m.getName());
                        return answer == null ? null : answer.apply(args);
                    });
        }
    }

    /** One request, the stand-in services, a private inbox and the static mocks the action reads. */
    private static final class Scenario implements AutoCloseable {
        final Path inbox;
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final CarlosProperties carlosProperties = mock(CarlosProperties.class);
        final Map<String, String> properties = new ConcurrentHashMap<>();
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());
        final List<String> serviceIdsAsked = Collections.synchronizedList(new ArrayList<>());
        final List<String> privilegeQuestions = Collections.synchronizedList(new ArrayList<>());
        final Map<String, FakeEdt> edts = new ConcurrentHashMap<>();
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        final MockedStatic<DelegateFactory> delegateFactory = mockStatic(DelegateFactory.class);
        final MockedStatic<CarlosProperties> propertiesStatic = mockStatic(CarlosProperties.class);

        Scenario(Path temp, String httpMethod, String methodParameter) throws IOException {
            inbox = Files.createDirectory(temp.resolve("inbox"));
            properties.put("ONEDT_INBOX", inbox.toString());
            properties.put("mcedt.last.downloadedID.file", CHECKPOINT_NAME);
            properties.put("mcedt.service.id", "SVC1");
            properties.put("mcedt.service.designated.ids", "SVC2");
            when(carlosProperties.getProperty(anyString())).thenAnswer(call -> properties.get(call.<String>getArgument(0)));
            propertiesStatic.when(CarlosProperties::getInstance).thenReturn(carlosProperties);

            request.setMethod(httpMethod);
            if (methodParameter != null) {
                request.setParameter("method", methodParameter);
            }
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            delegateFactory.when(DelegateFactory::getEDTDelegateInstance).thenAnswer(call -> edt("default").proxy());
            delegateFactory.when(() -> DelegateFactory.getEDTDelegateInstance(nullable(String.class)))
                    .thenAnswer(call -> {
                        String serviceId = call.getArgument(0);
                        serviceIdsAsked.add(serviceId);
                        return edt(String.valueOf(serviceId)).proxy();
                    });
            grant("r", "w");
        }

        FakeEdt edt(String name) {
            return edts.computeIfAbsent(name, n -> new FakeEdt(n, calls));
        }

        HttpSession session() {
            return request.getSession();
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
        Download2Action action() {
            Download2Action action = spy(new Download2Action());
            doReturn("TEXT").when(action).getText(anyString(), any(String[].class));
            doReturn("TEXT").when(action).getText(anyString(), anyString());
            return action;
        }

        /** Every file in the inbox directory, name to text content. */
        Map<String, String> inboxFiles() throws IOException {
            Map<String, String> files = new TreeMap<>();
            try (var stream = Files.list(inbox)) {
                for (Path path : (Iterable<Path>) stream::iterator) {
                    files.put(path.getFileName().toString(), Files.readString(path));
                }
            }
            return files;
        }

        void writeCheckpoint(String text) throws IOException {
            Files.writeString(inbox.resolve(CHECKPOINT_NAME), text);
        }

        @SuppressWarnings("unchecked")
        List<DetailDataCustom> sessionList() {
            return (List<DetailDataCustom>) session().getAttribute(LIST_KEY);
        }

        @Override
        public void close() {
            propertiesStatic.close();
            delegateFactory.close();
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    private static DownloadData part(long id, String description, String content) {
        DownloadData data = new DownloadData();
        data.setResourceID(BigInteger.valueOf(id));
        data.setDescription(description);
        data.setContent(content.getBytes(StandardCharsets.UTF_8));
        return data;
    }

    private static DownloadResult downloaded(DownloadData... parts) {
        DownloadResult result = new DownloadResult();
        for (DownloadData part : parts) {
            result.getData().add(part);
        }
        return result;
    }

    private static DetailDataCustom listed(long id, String serviceId, String downloadStatus) {
        DetailDataCustom row = new DetailDataCustom();
        row.setResourceID(BigInteger.valueOf(id));
        row.setServiceId(serviceId);
        row.setDownloadStatus(downloadStatus);
        return row;
    }

    private static TypeListResult typeList() {
        TypeListData type = new TypeListData();
        type.setResourceType("TY ");
        type.setDescriptionEn("Type description");
        TypeListResult result = new TypeListResult();
        result.getData().add(type);
        return result;
    }

    /** Rows whose type code (" ty") only matches the type list ("TY ") after trimming and ignoring case. */
    private static Detail detail(long... ids) throws Exception {
        Detail detail = new Detail();
        javax.xml.datatype.DatatypeFactory dates = javax.xml.datatype.DatatypeFactory.newInstance();
        for (long id : ids) {
            DetailData row = new DetailData();
            row.setResourceID(BigInteger.valueOf(id));
            row.setResourceType(" ty");
            row.setDescription("file " + id);
            row.setStatus(ResourceStatus.DOWNLOADABLE);
            row.setCreateTimestamp(dates.newXMLGregorianCalendar("2026-01-02T03:04:05Z"));
            row.setModifyTimestamp(dates.newXMLGregorianCalendar("2026-02-03T04:05:06Z"));
            CommonResult ok = new CommonResult();
            ok.setCode("OK" + id);
            row.setResult(ok);
            detail.getData().add(row);
        }
        detail.setResultSize(BigInteger.valueOf(ids.length));
        return detail;
    }

    private interface ThrowingSupplier<T> {
        T get() throws Exception;
    }

    private static <T> T unchecked(ThrowingSupplier<T> supplier) {
        try {
            return supplier.get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<BigInteger> idsOfDownloadCall(Scenario scenario, String service) {
        return (List<BigInteger>) scenario.edt(service).argsSeen.get(0)[0];
    }

    // ---- the read right and the dispatch ----

    @Test
    @DisplayName("should refuse with the read-right message and touch no service when nothing is granted")
    void shouldRefuse_whenNothingIsGranted() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.grant("none");

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing r)");
            assertThat(scenario.calls).isEmpty();
            assertThat(scenario.inboxFiles()).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse when there is no signed-in user")
    void shouldRefuse_whenThereIsNoSignedInUser() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.noSignedInUser();

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing r)");
            assertThat(scenario.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should refuse the list when only the write right is granted")
    void shouldRefuseTheList_whenOnlyTheWriteRightIsGranted() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.grant("w");

            assertThatThrownBy(() -> scenario.action().execute()).isInstanceOf(SecurityException.class);
            assertThat(scenario.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should show the list with only the read right, asking nothing else")
    void shouldShowTheList_whenOnlyTheReadRightIsGranted() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.grant("r");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r");
        }
    }

    @Test
    @DisplayName("should show the list, asking only the read right, when the method value is not one it knows")
    void shouldShowTheList_whenTheMethodIsUnknown() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "bogus")) {
            scenario.grant("r");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r");
            assertThat(scenario.calls).containsExactly("default.getTypeList", "SVC1.list", "SVC2.list");
        }
    }

    @ParameterizedTest(name = "{0} needs the write right")
    @ValueSource(strings = {"download", "userDownload"})
    @DisplayName("should refuse a file-fetching method with only the read right")
    void shouldRefuseWithTheWriteMessage_whenOnlyTheReadRightIsGranted(String method) throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", method)) {
            scenario.grant("r");
            scenario.request.setParameter("resourceId", "5");

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing w)");
            assertThat(scenario.calls).isEmpty();
            assertThat(scenario.inboxFiles()).isEmpty();
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r", "_admin.billing w");
        }
    }

    @ParameterizedTest(name = "{0} by GET is refused as not a POST")
    @ValueSource(strings = {"download", "userDownload"})
    @DisplayName("should refuse a file-fetching method sent by GET even with every right")
    void shouldRefuseWithThePostMessage_whenTheMethodComesByGet(String method) throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", method)) {
            scenario.request.setParameter("resourceId", "5");

            assertThatThrownBy(() -> scenario.action().execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("MCEDT mutation requires POST");
            assertThat(scenario.calls).isEmpty();
            assertThat(scenario.inboxFiles()).isEmpty();
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r", "_admin.billing w");
        }
    }

    // ---- cancel ----

    @Test
    @DisplayName("should remove the list and the resource id from the session and answer cancel")
    void shouldRemoveBothSessionAttributes_whenCancelled() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "cancel")) {
            scenario.grant("r");
            scenario.session().setAttribute(LIST_KEY, new ArrayList<DetailDataCustom>());
            scenario.session().setAttribute(ID_KEY, BigInteger.TEN);
            scenario.session().setAttribute(TYPE_LIST_KEY, typeList());

            String result = scenario.action().execute();

            assertThat(result).isEqualTo("cancel");
            assertThat(scenario.session().getAttribute(LIST_KEY)).isNull();
            assertThat(scenario.session().getAttribute(ID_KEY)).isNull();
            assertThat(scenario.session().getAttribute(TYPE_LIST_KEY)).isNotNull();
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r");
            assertThat(scenario.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should answer cancel when the session holds nothing")
    void shouldAnswerCancel_whenTheSessionIsEmpty() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "cancel")) {
            scenario.grant("r");

            assertThat(scenario.action().execute()).isEqualTo("cancel");
        }
    }

    // ---- the checkpoint, read through the getLastDownloadedID method value ----

    @Test
    @DisplayName("should create the checkpoint file and answer 0 when it does not exist yet")
    void shouldCreateTheCheckpointAndAnswerZero_whenItIsMissing() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "getLastDownloadedID");
                LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.grant("r");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo("0");
            assertThat(logs.messages()).isEmpty();
            assertThat(scenario.inboxFiles()).containsOnly(Map.entry(CHECKPOINT_NAME, ""));
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r");
        }
    }

    @Test
    @DisplayName("should answer the first line of the checkpoint file when it is a number")
    void shouldAnswerTheFirstLine_whenItIsNumeric() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "getLastDownloadedID")) {
            scenario.writeCheckpoint("123\n456\n");

            assertThat(scenario.action().execute()).isEqualTo("123");
            assertThat(scenario.inboxFiles()).containsOnly(Map.entry(CHECKPOINT_NAME, "123\n456\n"));
        }
    }

    @Test
    @DisplayName("should answer 0 and leave the file alone when the first line is not a number")
    void shouldAnswerZero_whenTheFirstLineIsNotNumeric() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "getLastDownloadedID")) {
            scenario.writeCheckpoint("abc\n7\n");

            assertThat(scenario.action().execute()).isEqualTo("0");
            assertThat(scenario.inboxFiles()).containsOnly(Map.entry(CHECKPOINT_NAME, "abc\n7\n"));
        }
    }

    @Test
    @DisplayName("should answer 0 and log the failure when the inbox directory is not configured")
    void shouldAnswerZeroAndLog_whenTheInboxIsNotConfigured() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "getLastDownloadedID");
                LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.properties.put("ONEDT_INBOX", "");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo("0");
            assertThat(logs.messages()).containsExactly("Unable to get Last Download ID ");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(SecurityException.class);
        }
    }

    @Test
    @DisplayName("should answer 0, log it and write nothing outside the inbox when the checkpoint name has a directory")
    void shouldAnswerZero_whenTheCheckpointNameHasADirectory() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "getLastDownloadedID");
                LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.properties.put("mcedt.last.downloadedID.file", "../outside.txt");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo("0");
            assertThat(temp.resolve("outside.txt")).doesNotExist();
            assertThat(scenario.inboxFiles()).isEmpty();
            assertThat(logs.messages()).containsExactly("Unable to get Last Download ID ");
            assertThat(logs.events().get(0).getThrown()).isNotNull();
        }
    }

    // ---- download ----

    @Test
    @DisplayName("should answer success with an error and call nothing when no resource is selected")
    void shouldAnswerSuccessWithAnError_whenNoResourceIsSelected() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("No resource selected for download.");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(scenario.calls).isEmpty();
            assertThat(scenario.inboxFiles()).isEmpty();
        }
    }

    @Test
    @DisplayName("should write the file under its ministry name, record the checkpoint and finish the list")
    void shouldWriteTheFileAndTheCheckpoint_whenTheDownloadSucceeds() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "5");
            List<DetailDataCustom> list = new ArrayList<>(List.of(listed(5, "SVC1", "Downloading")));
            scenario.session().setAttribute(LIST_KEY, list);
            scenario.edt("SVC1").answers.put("download", args -> downloaded(part(5, "OU12345.001", "AAA")));
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC1");
            assertThat(scenario.calls).containsExactly("SVC1.download");
            assertThat(idsOfDownloadCall(scenario, "SVC1")).containsExactly(BigInteger.valueOf(5));
            assertThat(scenario.inboxFiles())
                    .containsOnly(Map.entry(CHECKPOINT_NAME, "5"), Map.entry("OU12345.001", "AAA"));
            assertThat(list.get(0).getDownloadStatus()).isEqualTo("Download Completed");
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.ZERO);
            assertThat(scenario.session().getAttribute(LIST_KEY)).isNull();
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    @Test
    @DisplayName("should write every part, keep the last part's id as the checkpoint and sort the ids first")
    void shouldWriteEveryPart_whenTheServiceAnswersSeveral() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "7", "5");
            List<DetailDataCustom> list = new ArrayList<>(
                    List.of(listed(5, "SVC5", "Downloading"), listed(7, "SVC7", "Waiting")));
            scenario.session().setAttribute(LIST_KEY, list);
            scenario.edt("SVC5").answers.put("download",
                    args -> downloaded(part(5, "FIRST.TXT", "AAA"), part(7, "SECOND.TXT", "BBBB")));

            String result = scenario.action().execute();

            assertThat(list).extracting(DetailDataCustom::getDownloadStatus)
                    .containsExactly("Download Completed", "Downloading");

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC5");
            assertThat(idsOfDownloadCall(scenario, "SVC5")).containsExactly(BigInteger.valueOf(5), BigInteger.valueOf(7));
            assertThat(scenario.inboxFiles()).containsOnly(
                    Map.entry(CHECKPOINT_NAME, "7"), Map.entry("FIRST.TXT", "AAA"), Map.entry("SECOND.TXT", "BBBB"));
        }
    }

    @Test
    @DisplayName("should ask for an empty service id when no listed resource has the first selected id")
    void shouldAskForAnEmptyServiceId_whenNoListedResourceMatches() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "5");
            scenario.session().setAttribute(LIST_KEY, new ArrayList<>(List.of(listed(9, "SVC9", "Downloading"))));
            scenario.edt("").answers.put("download", args -> downloaded());

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.serviceIdsAsked).containsExactly("");
        }
    }

    @Test
    @DisplayName("should use the first listed service when the same id is listed for two services")
    void shouldUseTheFirstListedService_whenTheIdIsListedTwice() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "5");
            scenario.session().setAttribute(LIST_KEY, new ArrayList<>(
                    List.of(listed(5, "SVC1", "Downloading"), listed(5, "SVC2", "Waiting"))));
            scenario.edt("SVC1").answers.put("download", args -> downloaded());

            scenario.action().execute();

            assertThat(scenario.serviceIdsAsked).containsExactly("SVC1");
        }
    }

    @Test
    @DisplayName("should throw, before any service call, when the session holds no list")
    void shouldThrow_whenTheSessionHoldsNoList() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "5");

            assertThatThrownBy(() -> scenario.action().execute()).isInstanceOf(NullPointerException.class);
            assertThat(scenario.calls).isEmpty();
            assertThat(scenario.inboxFiles()).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0} is refused before any service call")
    @ValueSource(strings = {"download", "userDownload"})
    @DisplayName("should refuse the download, before asking any service, when a ticked id is not a number")
    void shouldRefuseWithoutCallingTheService_whenTheResourceIdIsNotANumber(String method) throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", method)) {
            scenario.request.setParameter("resourceId", "abc");
            List<DetailDataCustom> list = new ArrayList<>(List.of(listed(5, "SVC5", "Downloading")));
            scenario.session().setAttribute(LIST_KEY, list);
            scenario.edt("SVC5").answers.put("download", args -> downloaded(part(5, "A.TXT", "AAA")));
            Download2Action action = scenario.action();

            // The ids are read before each method's try, so the parse failure leaves the action.
            assertThatThrownBy(action::execute).isInstanceOf(McedtResourceIdException.class);
            assertThat(scenario.serviceIdsAsked).isEmpty();
            assertThat(scenario.calls).isEmpty();
            assertThat(scenario.inboxFiles()).isEmpty();
            assertThat(scenario.session().getAttribute(LIST_KEY)).isSameAs(list);
            assertThat(list).extracting(DetailDataCustom::getDownloadStatus).containsExactly("Downloading");
        }
    }

    @Test
    @DisplayName("should find the listed resource and send an id larger than an int unchanged")
    void shouldSendTheIdIntact_whenItIsLargerThanAnInt() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "3000000000");
            scenario.session().setAttribute(LIST_KEY,
                    new ArrayList<>(List.of(listed(3_000_000_000L, "SVC3", "Downloading"))));
            scenario.edt("SVC3").answers.put("download", args -> downloaded());

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC3");
            assertThat(idsOfDownloadCall(scenario, "SVC3")).containsExactly(new BigInteger("3000000000"));
        }
    }

    @Test
    @DisplayName("should mark the next waiting resource as downloading and keep the list in the session")
    void shouldMarkTheNextWaitingResource_whenOneIsDone() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "5");
            List<DetailDataCustom> list = new ArrayList<>(List.of(
                    listed(5, "SVC1", "Downloading"), listed(6, "SVC1", "Waiting"), listed(7, "SVC1", "Waiting")));
            scenario.session().setAttribute(LIST_KEY, list);
            scenario.edt("SVC1").answers.put("download", args -> downloaded(part(5, "A.TXT", "AAA")));

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(list).extracting(DetailDataCustom::getDownloadStatus)
                    .containsExactly("Download Completed", "Downloading", "Waiting");
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.valueOf(6));
            assertThat(scenario.session().getAttribute(LIST_KEY)).isSameAs(list);
        }
    }

    @Test
    @DisplayName("should write nothing, and no checkpoint, when the service answers no parts")
    void shouldWriteNothing_whenTheServiceAnswersNoParts() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "5");
            List<DetailDataCustom> list = new ArrayList<>(List.of(listed(5, "SVC1", "Downloading")));
            scenario.session().setAttribute(LIST_KEY, list);
            scenario.edt("SVC1").answers.put("download", args -> downloaded());

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.inboxFiles()).isEmpty();
            assertThat(list.get(0).getDownloadStatus()).isEqualTo("Download Completed");
        }
    }

    @Test
    @DisplayName("should answer error, clear the session list and write nothing when the download service fails")
    void shouldAnswerErrorAndClearTheSession_whenTheServiceFails() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download");
                LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.request.setParameter("resourceId", "5");
            scenario.session().setAttribute(LIST_KEY, new ArrayList<>(List.of(listed(5, "SVC1", "Downloading"))));
            scenario.session().setAttribute(ID_KEY, BigInteger.valueOf(5));
            scenario.session().setAttribute(TYPE_LIST_KEY, typeList());
            scenario.edt("SVC1").answers.put("download", args -> {
                throw new IllegalStateException("fake failure");
            });
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.ERROR);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat(scenario.session().getAttribute(LIST_KEY)).isNull();
            assertThat(scenario.session().getAttribute(ID_KEY)).isNull();
            assertThat(scenario.session().getAttribute(TYPE_LIST_KEY)).isNotNull();
            assertThat(scenario.inboxFiles()).isEmpty();
            assertThat(logs.messages()).containsExactly("Unable to load resource list ");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(IllegalStateException.class).hasMessage("fake failure");
        }
    }

    @Test
    @DisplayName("should keep the ministry name inside the inbox when it names a directory")
    void shouldConfineTheFileToTheInbox_whenTheDownloadNamesADirectory() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.request.setParameter("resourceId", "5");
            scenario.session().setAttribute(LIST_KEY, new ArrayList<>(List.of(listed(5, "SVC1", "Downloading"))));
            scenario.edt("SVC1").answers.put("download", args -> downloaded(part(5, "../escape.txt", "AAA")));

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(temp.resolve("escape.txt")).doesNotExist();
            assertThat(scenario.inboxFiles())
                    .containsOnly(Map.entry(CHECKPOINT_NAME, "5"), Map.entry("escape.txt", "AAA"));
        }
    }

    @Test
    @DisplayName("should keep the first file and its checkpoint, and answer error, when a later name is refused")
    void shouldKeepTheEarlierFile_whenALaterNameIsRefused() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download");
                LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.request.setParameter("resourceId", "5", "6");
            scenario.session().setAttribute(LIST_KEY, new ArrayList<>(List.of(listed(5, "SVC1", "Downloading"))));
            scenario.edt("SVC1").answers.put("download",
                    args -> downloaded(part(5, "GOOD.TXT", "AAA"), part(6, "bad.jsp", "BBB")));

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.ERROR);
            assertThat(scenario.inboxFiles())
                    .containsOnly(Map.entry(CHECKPOINT_NAME, "5"), Map.entry("GOOD.TXT", "AAA"));
            assertThat(scenario.session().getAttribute(LIST_KEY)).isNull();
            assertThat(logs.messages()).containsExactly("Unable to load resource list ");
        }
    }

    @Test
    @DisplayName("should answer error after writing the file when the checkpoint cannot be written")
    void shouldAnswerErrorAfterWritingTheFile_whenTheCheckpointCannotBeWritten() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download");
                LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.properties.put("mcedt.last.downloadedID.file", "a/b.txt");
            scenario.request.setParameter("resourceId", "5");
            scenario.session().setAttribute(LIST_KEY, new ArrayList<>(List.of(listed(5, "SVC1", "Downloading"))));
            scenario.edt("SVC1").answers.put("download", args -> downloaded(part(5, "A.TXT", "AAA")));
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.ERROR);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("Failed to persist the MCEDT last-downloaded checkpoint");
            assertThat(scenario.inboxFiles()).containsOnly(Map.entry("A.TXT", "AAA"));
            assertThat(logs.messages()).containsExactly(
                    "Unable to update the MCEDT last-downloaded checkpoint", "Unable to load resource list ");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
        }
    }

    @Test
    @DisplayName("should answer error, after calling the service, when the inbox directory is not configured")
    void shouldAnswerError_whenTheInboxIsNotConfigured() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "download")) {
            scenario.properties.put("ONEDT_INBOX", "");
            scenario.request.setParameter("resourceId", "5");
            scenario.session().setAttribute(LIST_KEY, new ArrayList<>(List.of(listed(5, "SVC1", "Downloading"))));
            scenario.edt("SVC1").answers.put("download", args -> downloaded(part(5, "A.TXT", "AAA")));
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.ERROR);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("Invalid configured directory");
            assertThat(scenario.calls).containsExactly("SVC1.download");
            assertThat(scenario.inboxFiles()).isEmpty();
        }
    }

    // ---- userDownload ----

    @Test
    @DisplayName("should answer error with a message and call nothing when no resource is selected for the user download")
    void shouldAnswerError_whenNoResourceIsSelectedForTheUserDownload() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "userDownload")) {
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo("error");
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("No resource selected for download.");
            assertThat(scenario.calls).isEmpty();
        }
    }

    @Test
    @DisplayName("should write the files without a checkpoint and add a success message for the user download")
    void shouldWriteTheFilesWithoutACheckpoint_whenTheUserDownloadSucceeds() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "userDownload")) {
            scenario.request.setParameter("resourceId", "5");
            scenario.edt("SVC9").answers.put("download", args -> downloaded(part(5, "A.TXT", "AAA")));
            Download2Action action = scenario.action();
            action.setServiceId("SVC9");

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC9");
            assertThat(idsOfDownloadCall(scenario, "SVC9")).containsExactly(BigInteger.valueOf(5));
            assertThat(scenario.inboxFiles()).containsOnly(Map.entry("A.TXT", "AAA"));
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.submit.success"), text.capture());
            assertThat(text.getValue()).hasSize(1);
            assertThat(text.getValue()[0]).contains("5").contains("A.TXT");
            assertThat(action.getActionMessages()).containsExactly("TEXT");
            assertThat(action.getActionErrors()).isEmpty();
            assertThat(scenario.session().getAttribute(LIST_KEY)).isNull();
            assertThat(scenario.session().getAttribute(ID_KEY)).isNull();
        }
    }

    @Test
    @DisplayName("should ask for the configured default service when the user download names none")
    void shouldUseTheDefaultService_whenTheUserDownloadNamesNone() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "userDownload")) {
            scenario.request.setParameter("resourceId", "5");
            scenario.edt("SVC1").answers.put("download", args -> downloaded());

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC1");
        }
    }

    @Test
    @DisplayName("should send the selected ids of the user download in ascending order")
    void shouldSortTheIds_whenTheUserDownloadSelectsSeveral() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "userDownload")) {
            scenario.request.setParameter("resourceId", "7", "5");
            scenario.edt("SVC1").answers.put("download", args -> downloaded());

            scenario.action().execute();

            assertThat(idsOfDownloadCall(scenario, "SVC1")).containsExactly(BigInteger.valueOf(5), BigInteger.valueOf(7));
        }
    }

    @Test
    @DisplayName("should answer error with the failure, and write nothing, when the user download fails")
    void shouldAnswerError_whenTheUserDownloadFails() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "userDownload");
                LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.request.setParameter("resourceId", "5");
            scenario.edt("SVC1").answers.put("download", args -> {
                throw new IllegalStateException("fake failure");
            });
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo("error");
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getActionMessages()).isEmpty();
            assertThat(scenario.inboxFiles()).isEmpty();
            assertThat(logs.messages()).containsExactly("Unable to load resource list ");
            assertThat(logs.events().get(0).getLevel()).isEqualTo(org.apache.logging.log4j.Level.ERROR);
            assertThat(logs.events().get(0).getThrown()).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    @DisplayName("should keep the ministry name inside the inbox when the user download names a directory")
    void shouldConfineTheFileToTheInbox_whenTheUserDownloadNamesADirectory() throws Exception {
        try (Scenario scenario = new Scenario(temp, "POST", "userDownload")) {
            scenario.request.setParameter("resourceId", "5");
            scenario.edt("SVC1").answers.put("download", args -> downloaded(part(5, "../escape.txt", "AAA")));

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(temp.resolve("escape.txt")).doesNotExist();
            assertThat(scenario.inboxFiles()).containsOnly(Map.entry("escape.txt", "AAA"));
        }
    }

    // ---- changeDisplay ----

    @Test
    @DisplayName("should keep the listed downloadable resources in the session and answer success")
    void shouldKeepTheListedResources_whenChangeDisplayGetsAnAnswer() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "changeDisplay")) {
            scenario.grant("r");
            scenario.edt("SVC1").answers.put("list", args -> unchecked(() -> detail(5, 6)));
            scenario.edt("SVC1").answers.put("getTypeList", args -> typeList());
            Download2Action action = scenario.action();
            action.setServiceId("SVC1");
            action.setResourceType("TY");
            action.setPageNo(2);

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC1");
            assertThat(scenario.calls).containsExactly("SVC1.list", "SVC1.getTypeList");
            assertThat(scenario.edt("SVC1").argsSeen.get(0))
                    .containsExactly("TY", ResourceStatus.DOWNLOADABLE, BigInteger.valueOf(2));
            @SuppressWarnings("unchecked")
            List<DetailDataCustom> shown = (List<DetailDataCustom>) scenario.session().getAttribute("resourceListDL");
            assertThat(shown).extracting(DetailDataCustom::getResourceID)
                    .containsExactly(BigInteger.valueOf(5), BigInteger.valueOf(6));
            assertThat(shown).extracting(DetailDataCustom::getServiceId).containsOnly("SVC1");
            assertThat(shown).extracting(DetailDataCustom::getResourceType).containsOnly("Type description");
            assertThat(scenario.session().getAttribute("resultSize")).isEqualTo(BigInteger.valueOf(2));
            // The re-submit page's list is left alone.
            assertThat(scenario.session().getAttribute("resourceListSent")).isNull();
            assertThat(scenario.session().getAttribute(TYPE_LIST_KEY)).isNotNull();
            assertThat(scenario.privilegeQuestions).containsExactly("_admin.billing r");
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    @Test
    @DisplayName("should pass no resource type to the service when the type is blank")
    void shouldPassNoResourceType_whenTheTypeIsBlank() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "changeDisplay")) {
            scenario.edt("null").answers.put("list", args -> unchecked(() -> detail(5)));
            scenario.edt("null").answers.put("getTypeList", args -> typeList());
            Download2Action action = scenario.action();
            action.setResourceType("   ");

            action.execute();

            assertThat(scenario.edt("null").argsSeen.get(0)).containsExactly(null, ResourceStatus.DOWNLOADABLE, null);
        }
    }

    @Test
    @DisplayName("should reuse the type list the session holds when changing the display")
    void shouldReuseTheCachedTypeList_whenChangeDisplayFindsOne() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "changeDisplay")) {
            scenario.session().setAttribute(TYPE_LIST_KEY, typeList());
            scenario.edt("null").answers.put("list", args -> unchecked(() -> detail(5)));

            scenario.action().execute();

            assertThat(scenario.calls).containsExactly("null.list");
            assertThat(scenario.session().getAttribute("resourceListDL")).isInstanceOf(List.class);
            assertThat((List<?>) scenario.session().getAttribute("resourceListDL")).hasSize(1);
        }
    }

    /** Rows an earlier display left in the session, which each changeDisplay replaces. */
    private static void keepEarlierDisplayRows(Scenario scenario) {
        scenario.session().setAttribute("resourceListDL", new ArrayList<>(List.of(listed(1, "SVC1", "Waiting"))));
        scenario.session().setAttribute("resultSize", BigInteger.ONE);
    }

    @Test
    @DisplayName("should replace the display rows with an empty list when the answer holds no rows")
    void shouldStoreAnEmptyList_whenChangeDisplayGetsNoRows() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "changeDisplay")) {
            keepEarlierDisplayRows(scenario);
            scenario.session().setAttribute(TYPE_LIST_KEY, typeList());
            scenario.edt("null").answers.put("list", args -> unchecked(() -> detail()));
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat((List<?>) scenario.session().getAttribute("resourceListDL")).isEmpty();
            assertThat(scenario.session().getAttribute("resultSize")).isEqualTo(BigInteger.ZERO);
            assertThat(scenario.session().getAttribute("resourceListSent")).isNull();
            assertThat(action.getActionErrors()).isEmpty();
        }
    }

    @Test
    @DisplayName("should call no service and store an empty list when the session already holds the details")
    void shouldCallNothing_whenTheSessionAlreadyHoldsTheDetails() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "changeDisplay")) {
            scenario.session().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, new Detail());

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.calls).isEmpty();
            assertThat(scenario.serviceIdsAsked).isEmpty();
            assertThat((List<?>) scenario.session().getAttribute("resourceListDL")).isEmpty();
            assertThat(scenario.session().getAttribute("resultSize")).isNull();
            assertThat(scenario.session().getAttribute("resourceListSent")).isNull();
        }
    }

    @Test
    @DisplayName("should add the service's own message and store an empty list when the answer has no size")
    void shouldAddTheServiceMessage_whenTheAnswerHasNoSize() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "changeDisplay")) {
            keepEarlierDisplayRows(scenario);
            scenario.session().setAttribute(TYPE_LIST_KEY, typeList());
            Detail refused = detail(5);
            refused.setResultSize(null);
            CommonResult denied = new CommonResult();
            denied.setMsg("fake denied");
            refused.getData().get(0).setResult(denied);
            scenario.edt("null").answers.put("list", args -> refused);
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake denied");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat((List<?>) scenario.session().getAttribute("resourceListDL")).isEmpty();
            assertThat(scenario.session().getAttribute("resultSize")).isNull();
        }
    }

    @Test
    @DisplayName("should log the failure, add it as an action error and store an empty list when the service fails")
    void shouldAnswerSuccessWithAnError_whenTheServiceFailsBeforeAnswering() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", "changeDisplay");
                LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            keepEarlierDisplayRows(scenario);
            scenario.edt("null").answers.put("list", args -> {
                throw new IllegalStateException("fake failure");
            });
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.calls).containsExactly("null.list");
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(action.getActionErrors()).containsExactly("TEXT");
            assertThat((List<?>) scenario.session().getAttribute("resourceListDL")).isEmpty();
            assertThat(scenario.session().getAttribute("resultSize")).isNull();
            assertThat(logs.messages()).containsExactly("Unable to load resource list ");
        }
    }

    // ---- the list page ----

    @Test
    @DisplayName("should list the new resources of every service, mark the first downloading and keep them in the session")
    void shouldListTheNewResourcesOfEveryService_whenThePageIsOpened() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.edt("default").answers.put("getTypeList", args -> typeList());
            scenario.edt("SVC1").answers.put("list", args -> unchecked(() -> detail(11, 13)));
            Detail unmatched = detail(12);
            unmatched.getData().get(0).setResourceType("ZZ");
            scenario.edt("SVC2").answers.put("list", args -> unmatched);
            Download2Action action = scenario.action();
            action.setResourceType("  ");
            action.setPageNo(3);

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC1", "SVC2");
            assertThat(scenario.edt("SVC1").argsSeen.get(0))
                    .containsExactly(null, ResourceStatus.DOWNLOADABLE, BigInteger.valueOf(3));
            List<DetailDataCustom> rows = action.getData();
            assertThat(rows).extracting(DetailDataCustom::getResourceID)
                    .containsExactly(BigInteger.valueOf(11), BigInteger.valueOf(12), BigInteger.valueOf(13));
            assertThat(rows).extracting(DetailDataCustom::getServiceId).containsExactly("SVC1", "SVC2", "SVC1");
            assertThat(rows).extracting(DetailDataCustom::getDownloadStatus)
                    .containsExactly("Downloading", "Waiting", "Waiting");
            assertThat(rows).extracting(DetailDataCustom::getResourceType)
                    .containsExactly("Type description", "", "Type description");
            assertThat(rows).extracting(DetailDataCustom::getDescription)
                    .containsExactly("file 11", "file 12", "file 13");
            assertThat(rows).extracting(DetailDataCustom::getStatus).containsOnly(ResourceStatus.DOWNLOADABLE);
            assertThat(rows).extracting(row -> row.getCreateTimestamp().toString())
                    .containsOnly("2026-01-02T03:04:05Z");
            assertThat(rows).extracting(row -> row.getModifyTimestamp().toString())
                    .containsOnly("2026-02-03T04:05:06Z");
            assertThat(rows).extracting(row -> row.getResult().getCode()).containsExactly("OK11", "OK12", "OK13");
            assertThat(scenario.session().getAttribute(LIST_KEY)).isSameAs(rows);
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.valueOf(11));
            assertThat(scenario.session().getAttribute(TYPE_LIST_KEY)).isNotNull();
            assertThat(action.getDetail()).isSameAs(unmatched);
            assertThat(action.getActionErrors()).isEmpty();
            assertThat(scenario.inboxFiles()).containsOnly(Map.entry(CHECKPOINT_NAME, ""));
        }
    }

    @Test
    @DisplayName("should take the description of the first type that matches when two types share a code")
    void shouldTakeTheFirstMatchingType_whenTwoTypesShareACode() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            TypeListResult types = typeList();
            TypeListData second = new TypeListData();
            second.setResourceType("ty");
            second.setDescriptionEn("Second description");
            types.getData().add(second);
            scenario.edt("default").answers.put("getTypeList", args -> types);
            scenario.edt("SVC1").answers.put("list", args -> unchecked(() -> detail(5)));
            Download2Action action = scenario.action();

            action.execute();

            assertThat(action.getData()).extracting(DetailDataCustom::getResourceType).containsExactly("Type description");
        }
    }

    @Test
    @DisplayName("should hide the resources at or below the stored checkpoint")
    void shouldHideTheResourcesAtOrBelowTheCheckpoint_whenThePageIsOpened() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.writeCheckpoint("10");
            scenario.edt("default").answers.put("getTypeList", args -> typeList());
            scenario.edt("SVC1").answers.put("list", args -> unchecked(() -> detail(9, 10, 11)));
            Download2Action action = scenario.action();

            action.execute();

            assertThat(action.getData()).extracting(DetailDataCustom::getResourceID)
                    .containsExactly(BigInteger.valueOf(11));
            assertThat(action.getData()).extracting(DetailDataCustom::getDownloadStatus).containsExactly("Downloading");
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.valueOf(11));
            assertThat(scenario.session().getAttribute(LIST_KEY)).isSameAs(action.getData());
        }
    }

    @Test
    @DisplayName("should sort the resource ids as numbers, so 9 comes before 10")
    void shouldSortTheIdsAsNumbers_whenThePageIsOpened() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.edt("default").answers.put("getTypeList", args -> typeList());
            // Listed as 10 then 9: sorting as text would keep this order, sorting as numbers reverses it.
            scenario.edt("SVC1").answers.put("list", args -> unchecked(() -> detail(10, 9)));
            Download2Action action = scenario.action();

            action.execute();

            assertThat(action.getData()).extracting(DetailDataCustom::getResourceID)
                    .containsExactly(BigInteger.valueOf(9), BigInteger.valueOf(10));
            assertThat(action.getData()).extracting(DetailDataCustom::getDownloadStatus)
                    .containsExactly("Downloading", "Waiting");
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.valueOf(9));
        }
    }

    @Test
    @DisplayName("should zero the resource id and store no list when nothing is new")
    void shouldZeroTheResourceId_whenNothingIsNew() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.writeCheckpoint("20");
            scenario.edt("default").answers.put("getTypeList", args -> typeList());
            Detail old = detail(19, 20);
            scenario.edt("SVC1").answers.put("list", args -> old);
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(action.getData()).isEmpty();
            assertThat(action.getActionErrors()).isEmpty();
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.ZERO);
            assertThat(scenario.session().getAttribute(LIST_KEY)).isNull();
        }
    }

    @Test
    @DisplayName("should ignore the rows of an answer that has no size")
    void shouldIgnoreTheRows_whenTheAnswerHasNoSize() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.edt("default").answers.put("getTypeList", args -> typeList());
            Detail unsized = detail(5);
            unsized.setResultSize(null);
            scenario.edt("SVC1").answers.put("list", args -> unsized);
            Download2Action action = scenario.action();

            action.execute();

            assertThat(action.getData()).isEmpty();
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.ZERO);
        }
    }

    @Test
    @DisplayName("should answer success with the failure as an action error when a service's list fails")
    void shouldAnswerSuccessWithAnError_whenAServiceListFails() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null); LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.edt("default").answers.put("getTypeList", args -> typeList());
            scenario.edt("SVC1").answers.put("list", args -> {
                throw new IllegalStateException("fake failure");
            });
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getResourceList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC1", "SVC2");
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.ZERO);
            assertThat(logs.messages()).contains("Unable to load resource list ");
        }
    }

    @Test
    @DisplayName("should reuse the type list the session holds when the page is opened")
    void shouldReuseTheCachedTypeList_whenThePageIsOpened() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            TypeListResult cached = typeList();
            scenario.session().setAttribute(TYPE_LIST_KEY, cached);
            Download2Action action = scenario.action();

            action.execute();

            assertThat(scenario.calls).doesNotContain("default.getTypeList");
            assertThat(action.getTypeListResult()).isSameAs(cached);
        }
    }

    @Test
    @DisplayName("should show the type list failure as an action error and still answer success")
    void shouldAnswerSuccessWithAnError_whenTheTypeListFails() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null); LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.edt("default").answers.put("getTypeList", args -> {
                throw new IllegalStateException("fake failure");
            });
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<String[]> text = ArgumentCaptor.forClass(String[].class);
            verify(action).getText(eq("resourceAction.getTypeList.fault"), text.capture());
            assertThat(text.getValue()).containsExactly("fake failure");
            assertThat(scenario.session().getAttribute(TYPE_LIST_KEY)).isNull();
            assertThat(logs.messages()).containsExactly("Unable to load type list");
        }
    }

    @Test
    @DisplayName("should call no list service when the session already holds the details")
    void shouldCallNoListService_whenThePageFindsTheDetailsInTheSession() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            scenario.session().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, new Detail());
            scenario.edt("default").answers.put("getTypeList", args -> typeList());

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.calls).containsExactly("default.getTypeList");
            assertThat(scenario.session().getAttribute(ID_KEY)).isNull();
        }
    }

    @Test
    @DisplayName("should list only the main service, with no error, when the designated services are not configured")
    void shouldListOnlyTheMainService_whenTheDesignatedServicesAreNotConfigured() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null); LogCapture logs = LogCapture.forLogger(Download2Action.class)) {
            scenario.properties.remove("mcedt.service.designated.ids");
            scenario.edt("default").answers.put("getTypeList", args -> typeList());
            scenario.edt("SVC1").answers.put("list", args -> unchecked(() -> detail(5)));
            Download2Action action = scenario.action();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(action.getActionErrors()).isEmpty();
            assertThat(scenario.serviceIdsAsked).containsExactly("SVC1");
            assertThat(action.getData()).extracting(DetailDataCustom::getResourceID)
                    .containsExactly(BigInteger.valueOf(5));
            assertThat(scenario.session().getAttribute(ID_KEY)).isEqualTo(BigInteger.valueOf(5));
            assertThat(logs.messages()).isEmpty();
        }
    }

    // ---- the form values ----

    @Test
    @DisplayName("should mark the four request-bound setters for Struts")
    void shouldMarkTheSetters_forStruts() throws Exception {
        for (var setter : List.of(
                Download2Action.class.getMethod("setResourceType", String.class),
                Download2Action.class.getMethod("setStatus", String.class),
                Download2Action.class.getMethod("setPageNo", Integer.class),
                Download2Action.class.getMethod("setServiceId", String.class))) {
            assertThat(setter.isAnnotationPresent(org.apache.struts2.interceptor.parameter.StrutsParameter.class))
                    .as(setter.getName())
                    .isTrue();
        }
    }

    @Test
    @DisplayName("should read the status ignoring case, and null for an unknown or missing status")
    void shouldReadTheStatus_ignoringCase() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            Download2Action action = scenario.action();

            assertThat(action.getStatusAsResourceStatus()).isNull();
            action.setStatus("downloadable");
            assertThat(action.getStatusAsResourceStatus()).isEqualTo(ResourceStatus.DOWNLOADABLE);
            action.setStatus("nonsense");
            assertThat(action.getStatusAsResourceStatus()).isNull();
        }
    }

    @Test
    @DisplayName("should turn the page number into a big integer, and null into null")
    void shouldTurnThePageNumber_intoABigInteger() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            Download2Action action = scenario.action();

            assertThat(action.getPageNoAsBigInt()).isNull();
            action.setPageNo(3);
            assertThat(action.getPageNoAsBigInt()).isEqualTo(BigInteger.valueOf(3));
        }
    }

    @Test
    @DisplayName("should list every resource status by name for the form")
    void shouldListEveryResourceStatus_forTheForm() throws Exception {
        try (Scenario scenario = new Scenario(temp, "GET", null)) {
            assertThat(scenario.action().getResourceStatusValues())
                    .containsExactly("UPLOADED", "SUBMITTED", "WIP", "DOWNLOADABLE", "DELETED", "APPROVED", "DENIED");
        }
    }
}
