/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.util.WebUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** New contents for files that the Ministry has, with a stand-in for its service. */
@Tag("unit")
@Tag("mcedt")
class UpdateControllerUnitTest extends CarlosUnitTestBase {

    private static final String DONE = "IEDTS0001";
    private static final String REFUSED = "EEDTS0056";
    /** Larger than an {@code int}. */
    private static final long OTHER = 4294967306L;

    private final UpdateController controller = new UpdateController();
    private final EDTDelegate service = mock(EDTDelegate.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messages();
    private MockedStatic<DelegateFactory> factory;

    @BeforeEach
    void connect() throws Exception {
        factory = mockStatic(DelegateFactory.class);
        factory.when(DelegateFactory::getEDTDelegateInstance).thenReturn(service);
        when(service.info(any())).thenAnswer(call -> list(call.<List<BigInteger>>getArgument(0)));
    }

    @AfterEach
    void disconnect() {
        factory.close();
    }

    @Test
    void shouldKeepTheNewContent_untilItIsSent() throws Exception {
        pick(OTHER);

        add(OTHER, "FAKE content");

        assertThat(waiting()).containsExactly(OTHER + " FAKE content");
        assertThat(model.get("waitingIds")).isEqualTo(Set.of(BigInteger.valueOf(OTHER)));
        assertThat(messages.hasErrors()).isFalse();
    }

    @Test
    void shouldReplaceTheContentThatWaits_whenAnotherOneIsAdded() throws Exception {
        pick(42);
        add(42, "FAKE first");

        add(42, "FAKE second");

        assertThat(waiting()).containsExactly("42 FAKE second");
    }

    @Test
    void shouldRefuseAContent_forAFileThatIsNotOnTheList() throws Exception {
        add(42, "FAKE without a list");
        pick(42);
        add(43, "FAKE for another file");

        assertThat(waiting()).isEmpty();
        assertThat(messages.errors()).hasSize(2).allMatch(text -> text.contains("not on the list you opened"));
    }

    @Test
    void shouldAskForAFile_whenNoneWasChosen() throws Exception {
        pick(42);

        controller.add(request, null, model, messages);

        assertThat(waiting()).isEmpty();
        assertThat(messages.errors()).containsExactly("Choose a file to upload before updating");
    }

    @Test
    void shouldListThePickedFile_togetherWithThoseThatWait() throws Exception {
        pick(41);
        pick(42);
        add(42, "FAKE content");

        pick(43);

        assertThat(listed()).containsExactly(43L, 42L);
    }

    @Test
    void shouldKeepTheListAndTellTheReason_whenTheMinistryDoesNotGiveTheDetails() throws Exception {
        pick(42);
        doThrow(new McedtNoticeException("FAKE reason")).when(service).info(any());

        pick(43);

        assertThat(messages.errors()).singleElement().asString().contains("FAKE reason");
        assertThat(listed()).containsExactly(42L);
    }

    @Test
    void shouldBeDone_whenTheMinistryConfirmsEveryFile() throws Exception {
        pick(42);
        add(42, "FAKE content");
        when(service.update(any())).thenReturn(answers("42", DONE));

        assertThat(controller.send(request, messages)).isEqualTo("forward:/mcedt/mcedt");

        assertThat(waiting()).isEmpty();
        assertThat(messages.notes()).singleElement().asString().contains("42", DONE);
        assertThat(messages.hasErrors()).isFalse();
    }

    static Stream<ResourceResult> repliesThatDoNotConfirmTheSecondFile() {
        ResourceResult odd = answers("42", DONE, null, REFUSED);
        odd.getResponse().addFirst(null);
        ResponseResult withoutResult = new ResponseResult();
        withoutResult.setResourceID(BigInteger.valueOf(43));
        odd.getResponse().add(withoutResult);
        return Stream.of(answers("42", DONE, "43", REFUSED), answers("42", DONE), odd,
                answers("43", DONE, "42", DONE, "43", REFUSED));
    }

    @ParameterizedTest
    @MethodSource("repliesThatDoNotConfirmTheSecondFile")
    void shouldLetAFileWait_untilTheMinistryConfirmsIt(ResourceResult reply) throws Exception {
        pick(42);
        add(42, "FAKE first");
        pick(43);
        add(43, "FAKE second");
        when(service.update(any())).thenReturn(reply).thenReturn(answers("43", DONE));

        controller.send(request, messages);

        assertThat(waiting()).containsExactly("43 FAKE second");
        assertThat(messages.errors()).singleElement().asString().startsWith("1 of 2 updates were not confirmed");
        assertThat(messages.notes()).isEmpty();

        controller.send(request, messages);

        assertThat(waiting()).isEmpty();
        assertThat(messages.notes()).hasSize(1);
    }

    @Test
    void shouldLetTheFileWait_whenTheReplyIsEmptyOrThereIsNone() throws Exception {
        pick(42);
        add(42, "FAKE content");
        when(service.update(any())).thenReturn(null).thenThrow(new McedtNoticeException("FAKE no connection"))
                .thenReturn(answers("42", DONE));

        controller.send(request, messages);
        controller.send(request, messages);

        assertThat(waiting()).containsExactly("42 FAKE content");
        assertThat(messages.errors()).satisfiesExactly(
                first -> assertThat(first).startsWith("1 of 1 updates were not confirmed"),
                second -> assertThat(second).contains("FAKE no connection"));

        controller.send(request, messages);

        assertThat(waiting()).isEmpty();
    }

    @Test
    void shouldSendOnceAndKeepWhatIsAddedMeanwhile_whenAnotherWindowIsUsed() throws Exception {
        pick(42, 43, 47);
        add(42, "FAKE first");
        add(43, "FAKE second");
        PageMessages other = PageRequests.messages();
        when(service.update(any())).thenAnswer(_ -> {
            assertThat(Thread.holdsLock(WebUtils.getSessionMutex(request.getSession())))
                    .as("the other window has to wait for the Ministry").isFalse();
            controller.send(request, other);
            add(42, "FAKE later");
            add(47, "FAKE third");
            return answers("42", DONE, "43", DONE);
        });

        controller.send(request, messages);

        verify(service).update(any());
        assertThat(other.errors()).singleElement().asString().startsWith("An update is already being sent.");
        assertThat(waiting()).containsExactly("42 FAKE later", "47 FAKE third");
        assertThat(messages.notes()).hasSize(1);
    }

    @Test
    void shouldForgetEverything_whenTheUserCancels() throws Exception {
        pick(42);
        add(42, "FAKE content");

        assertThat(controller.cancel(request)).isEqualTo("forward:/mcedt/mcedt");

        assertThat(listed()).isEmpty();
        assertThat(controller.send(request, messages)).isEqualTo("forward:/mcedt/mcedt");
        assertThat(messages.errors()).containsExactly("Nothing to update");
        verify(service, never()).update(any());
    }

    @Test
    void shouldStoreTheFileOfTheForm() throws Exception {
        try (PageServletFixture pages = pages(mayWrite())) {
            MockHttpServletRequest form = form(pages, "FAKE content");

            assertThat(pages.send(form).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/update.jsp");

            assertThat(waiting(form)).containsExactly("42 FAKE content");
        }
    }

    @Test
    void shouldTellOnTheListWhyAFileIsRefused() throws Exception {
        try (PageServletFixture pages = pages(mayWrite())) {
            MockHttpServletRequest form = form(pages, "");

            assertThat(pages.send(form).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/update.jsp");

            assertThat(form.getAttribute("actionErrors")).asInstanceOf(LIST).singleElement().asString()
                    .contains("FAKE-claims.txt");
            assertThat(waiting(form)).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE content", ""})
    void shouldStoreNothing_forAUserWhoMayOnlyRead(String content) throws Exception {
        try (PageServletFixture pages = pages(authorizeEndpoint("r", "_admin.billing"))) {
            assertThat(pages.send(pages.signedIn("GET", "/mcedt/update")).getStatus()).isEqualTo(200);
            MockHttpServletRequest form = form(pages, content);

            MockHttpServletResponse answer = pages.send(form);

            assertThat(answer.getStatus()).isEqualTo(403);
            assertThat(form.getAttribute("actionErrors")).as("the file is not looked at").isNull();
            assertThat(waiting(form)).isEmpty();
            verifyNoInteractions(service);
        }
    }

    private SecurityInfoManager mayWrite() {
        SecurityInfoManager rights = authorizeEndpoint("r", "_admin.billing");
        grantEndpointPrivileges(rights, "w", "_admin.billing");
        return rights;
    }

    private static PageServletFixture pages(SecurityInfoManager rights) {
        return PageServletFixture.with(rights, UpdateController.class, UpdateController::new);
    }

    /** What the browser sends for the form of {@code updateUpload.jsp}, for a file that is on the list. */
    private static MockHttpServletRequest form(PageServletFixture pages, String content) {
        MockHttpServletRequest form = pages.signedIn("POST", "/mcedt/updateAddRequest");
        form.setContentType("multipart/form-data; boundary=FAKE");
        form.setContent(String.join("\r\n", "--FAKE", "Content-Disposition: form-data; name=\"resourceId\"", "", "42",
                "--FAKE", "Content-Disposition: form-data; name=\"content\"; filename=\"FAKE-claims.txt\"",
                "Content-Type: text/plain", "", content, "--FAKE--", "").getBytes(StandardCharsets.UTF_8));
        form.getSession().setAttribute(McedtConstants.SESSION_KEY_UPLOAD_DETAILS, list(List.of(BigInteger.valueOf(42))));
        return form;
    }

    private void pick(long... ids) {
        request.setParameter("resourceId", Arrays.stream(ids).mapToObj(Long::toString).toArray(String[]::new));
        assertThat(controller.show(request, model, messages)).isEqualTo("mcedt/update");
    }

    private void add(long id, String content) throws Exception {
        request.setParameter("resourceId", Long.toString(id));
        controller.add(request, new MockMultipartFile("content", content.getBytes(StandardCharsets.UTF_8)), model, messages);
    }

    private List<String> waiting() {
        return waiting(request);
    }

    /** What the user has added and not sent: the number of each file and its new content. */
    private static List<String> waiting(MockHttpServletRequest request) {
        return ActionUtils.getUpdateList(request.getSession()).stream()
                .map(update -> update.getResourceID() + " " + new String(update.getContent(), StandardCharsets.UTF_8)).toList();
    }

    private List<Long> listed() {
        Detail list = (Detail) request.getSession().getAttribute(McedtConstants.SESSION_KEY_UPLOAD_DETAILS);
        return list == null ? List.of() : list.getData().stream().map(file -> file.getResourceID().longValue()).toList();
    }

    private static Detail list(List<BigInteger> ids) {
        var list = new Detail();
        for (BigInteger id : ids) {
            var file = new DetailData();
            file.setResourceID(id);
            list.getData().add(file);
        }
        return list;
    }

    /** @param idsAndCodes the number of a file, or {@code null}, and what became of it, in turn */
    private static ResourceResult answers(String... idsAndCodes) {
        var reply = new ResourceResult();
        for (int i = 0; i < idsAndCodes.length; i += 2) {
            var result = new CommonResult();
            result.setCode(idsAndCodes[i + 1]);
            result.setMsg("FAKE answer");
            var answer = new ResponseResult();
            answer.setResourceID(idsAndCodes[i] == null ? null : new BigInteger(idsAndCodes[i]));
            answer.setResult(result);
            reply.getResponse().add(answer);
        }
        return reply;
    }
}
