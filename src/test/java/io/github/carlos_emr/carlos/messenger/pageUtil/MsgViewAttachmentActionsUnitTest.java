/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What {@link MsgViewAttachment2Action} and {@link MsgViewPDFAttachment2Action} do themselves: refuse a user
 * without {@code _msg} read, answer 404 (and render nothing) when the message cannot be had or carries no
 * attachment of their kind, and otherwise hand the attachment and the id they were asked for to the page.
 *
 * <p>Who may read which message is {@link MsgAttachmentAccess}'s decision and has its own tests; here that lookup
 * is faked, so only what the actions do with its answer, and what they ask it, is pinned. The page the success
 * result forwards to is not rendered. All values are made up.</p>
 */
@Tag("unit")
@Tag("messenger")
class MsgViewAttachmentActionsUnitTest extends CarlosUnitTestBase {

    private static final String FORWARD_KEY = "A".repeat(22);

    /** One of the two actions, with what it reads off a message and where it publishes it. */
    private record Viewer(String name, Function<SecurityInfoManager, ActionSupport> factory,
                          BiConsumer<MessageTbl, String> giveAttachment, String attributeName) {
        @Override
        public String toString() {
            return name;
        }

        void setId(ActionSupport action, String id) {
            if (action instanceof MsgViewAttachment2Action view) {
                view.setAttachId(id);
            } else {
                ((MsgViewPDFAttachment2Action) action).setAttachId(id);
            }
        }

        String getId(ActionSupport action) {
            if (action instanceof MsgViewAttachment2Action view) {
                return view.getAttachId();
            }
            return ((MsgViewPDFAttachment2Action) action).getAttachId();
        }
    }

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<MsgAttachmentAccess> accessMock;

    static Stream<Viewer> viewers() {
        return Stream.of(
                new Viewer("MsgViewAttachment2Action", MsgViewAttachment2Action::new,
                        MessageTbl::setAttachment, "Attachment"),
                new Viewer("MsgViewPDFAttachment2Action", MsgViewPDFAttachment2Action::new,
                        (message, text) -> message.setPdfAttachment(text.getBytes(StandardCharsets.UTF_8)),
                        "PDFAttachment"));
    }

    static Stream<Arguments> viewersWithAnIdAndAChart() {
        return viewers().flatMap(viewer -> Stream.of(
                Arguments.of(viewer, "42", "77", 42, "77"),
                Arguments.of(viewer, "not a number", null, 0, null),
                Arguments.of(viewer, "", "", 0, "")));
    }

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("GET", "/carlos/messenger/ViewAttach");
        response = new MockHttpServletResponse();

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        accessMock = mockStatic(MsgAttachmentAccess.class);
    }

    @AfterEach
    void tearDown() {
        if (accessMock != null) {
            accessMock.close();
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletContextMock != null) {
            servletContextMock.close();
        }
    }

    private void grantMessageRead() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "r", null)).thenReturn(true);
    }

    private void lookupAnswers(MessageTbl message) {
        accessMock.when(() -> MsgAttachmentAccess.find(any(), anyInt(), any())).thenReturn(message);
    }

    // ---- the privilege ---------------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("viewers")
    void shouldThrowSecurityException_whenMessageReadIsMissing(Viewer viewer) {
        ActionSupport action = viewer.factory().apply(securityInfoManager);
        viewer.setId(action, "42");
        // The mocked manager answers false to every privilege question.

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_msg)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_msg", "r", null);
        accessMock.verifyNoInteractions();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(request.getAttribute("attId")).isNull();
    }

    // ---- 404 -----------------------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("viewers")
    void shouldAnswer404AndRenderNothing_whenTheLookupFindsNoMessage(Viewer viewer) throws Exception {
        grantMessageRead();
        lookupAnswers(null);
        ActionSupport action = viewer.factory().apply(securityInfoManager);
        viewer.setId(action, "42");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(request.getAttribute(viewer.attributeName())).isNull();
        assertThat(request.getAttribute("attId")).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("viewers")
    void shouldAnswer404AndRenderNothing_whenTheMessageCarriesNoAttachmentOfItsKind(Viewer viewer) throws Exception {
        grantMessageRead();
        // A message that has the other kind of attachment but not this one is still a 404.
        MessageTbl message = new MessageTbl();
        if (viewer.attributeName().equals("Attachment")) {
            message.setPdfAttachment("FAKE-PDF".getBytes(StandardCharsets.UTF_8));
        } else {
            message.setAttachment("FAKE-ATTACHMENT");
        }
        lookupAnswers(message);
        ActionSupport action = viewer.factory().apply(securityInfoManager);
        viewer.setId(action, "42");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(request.getAttribute(viewer.attributeName())).isNull();
        assertThat(request.getAttribute("attId")).isNull();
    }

    // ---- the id the JSP form binds -------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("viewers")
    void shouldReadAnEmptyId_whenNoneWasSet(Viewer viewer) {
        ActionSupport action = viewer.factory().apply(securityInfoManager);

        // Never null and never a placeholder number: the id is bound back into the page as it is.
        assertThat(viewer.getId(action)).isEmpty();
        assertThat(viewer.getId(action)).isNotNull();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("viewers")
    void shouldReadBackTheId_whenOneWasSet(Viewer viewer) {
        ActionSupport action = viewer.factory().apply(securityInfoManager);
        viewer.setId(action, "42");

        assertThat(viewer.getId(action)).isEqualTo("42");
    }

    // ---- the result ----------------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("viewers")
    void shouldPublishTheAttachmentAndTheId_whenTheMessageCarriesOne(Viewer viewer) throws Exception {
        grantMessageRead();
        MessageTbl message = new MessageTbl();
        viewer.giveAttachment().accept(message, "FAKE attachment text, with an accent: café");
        lookupAnswers(message);
        ActionSupport action = viewer.factory().apply(securityInfoManager);
        viewer.setId(action, "42");

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute(viewer.attributeName())).isEqualTo("FAKE attachment text, with an accent: café");
        assertThat(request.getAttribute("attId")).isEqualTo("42");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
    }

    // ---- what the lookup is asked ------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}: id \"{1}\", chart \"{2}\"")
    @MethodSource("viewersWithAnIdAndAChart")
    void shouldAskTheLookupForTheNumberedMessage_withTheChartPatientNumberOfTheRequest(
            Viewer viewer, String id, String chart, int expectedId, String expectedChart) throws Exception {
        grantMessageRead();
        lookupAnswers(null);
        if (chart != null) {
            request.setParameter("chartPatientNo", chart);
        }
        ActionSupport action = viewer.factory().apply(securityInfoManager);
        viewer.setId(action, id);

        action.execute();

        accessMock.verify(() -> MsgAttachmentAccess.find(eq(loggedInInfo), eq(expectedId), eq(expectedChart)));
    }

    // ---- the forwarding key (the plain attachment viewer only) ----------------------------------------

    @Test
    void shouldPassOnTheForwardingKey_whenItHasTheShapeOfOne() throws Exception {
        grantMessageRead();
        MessageTbl message = new MessageTbl();
        message.setAttachment("FAKE-ATTACHMENT");
        lookupAnswers(message);
        request.setParameter(MsgAttachmentStaging.KEY_PARAMETER, FORWARD_KEY);
        MsgViewAttachment2Action action = new MsgViewAttachment2Action(securityInfoManager);
        action.setAttachId("42");

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(FORWARD_KEY);
    }

    @Test
    void shouldPassOnTheForwardingKey_whenItHoldsDashesUnderscoresAndDigits() throws Exception {
        // A staging key is 22 URL-safe Base64 characters, so '-' and '_' belong to it as much as letters and digits.
        String key = "Ab0-_".repeat(4) + "Ab";
        assertThat(key).hasSize(22);
        grantMessageRead();
        MessageTbl message = new MessageTbl();
        message.setAttachment("FAKE-ATTACHMENT");
        lookupAnswers(message);
        request.setParameter(MsgAttachmentStaging.KEY_PARAMETER, key);
        MsgViewAttachment2Action action = new MsgViewAttachment2Action(securityInfoManager);
        action.setAttachId("42");

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE)).isEqualTo(key);
    }

    @Test
    void shouldNotPassOnTheForwardingKey_whenTheLookupFindsNoMessage() throws Exception {
        grantMessageRead();
        lookupAnswers(null);
        request.setParameter(MsgAttachmentStaging.KEY_PARAMETER, FORWARD_KEY);
        MsgViewAttachment2Action action = new MsgViewAttachment2Action(securityInfoManager);
        action.setAttachId("42");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        // A 404 renders no page, so it must not hand a forwarding key on either.
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(request.getAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldNotPassOnTheForwardingKey_whenTheMessageCarriesNoAttachment() throws Exception {
        grantMessageRead();
        lookupAnswers(new MessageTbl());
        request.setParameter(MsgAttachmentStaging.KEY_PARAMETER, FORWARD_KEY);
        MsgViewAttachment2Action action = new MsgViewAttachment2Action(securityInfoManager);
        action.setAttachId("42");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(request.getAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE)).isNull();
    }

    @ParameterizedTest(name = "key \"{0}\"")
    @MethodSource("keysWithoutTheShapeOfOne")
    void shouldNotPassOnTheForwardingKey_whenItLacksTheShapeOfOne(String key) throws Exception {
        grantMessageRead();
        MessageTbl message = new MessageTbl();
        message.setAttachment("FAKE-ATTACHMENT");
        lookupAnswers(message);
        if (key != null) {
            request.setParameter(MsgAttachmentStaging.KEY_PARAMETER, key);
        }
        MsgViewAttachment2Action action = new MsgViewAttachment2Action(securityInfoManager);
        action.setAttachId("42");

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE)).isNull();
    }

    static Stream<String> keysWithoutTheShapeOfOne() {
        // '+' and '/' are the standard Base64 characters a URL-safe key never holds.
        return Stream.of(null, "", "A".repeat(21), "A".repeat(23), "A".repeat(21) + "!", "<script>".repeat(3),
                "A".repeat(21) + "+", "A".repeat(21) + "/", "A".repeat(10) + "+" + "A".repeat(11), "A".repeat(10) + "/" + "A".repeat(11));
    }
}
