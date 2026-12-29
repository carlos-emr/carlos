/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.io.StringReader;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletResponse;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Regression coverage for clearing Messenger attachments and its missing-bean redirect. Clear
 * drops only the attachments of the compose window it was pressed in (issue #4673).
 *
 * @since 2026-08-11
 */
@DisplayName("MsgClearMessageController")
@Tag("integration")
@Tag("messenger")
class MsgClearMessageControllerTest extends CarlosWebTestBase {

    private static final int MAX_PARENT_SEARCH_DEPTH = 8;
    private static final Path WEB_XML = resolveProjectPath(
            Path.of("src", "main", "webapp", "WEB-INF", "web.xml"));
    private MsgClearMessageController action;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);

        mockResponse = spy(new MockHttpServletResponse());
        setUpPageRequest();
        action = newController(MsgClearMessageController.class);
    }

    @Test
    @DisplayName("should redirect without a session identifier when the message bean is missing")
    void shouldRedirectWithoutSessionId_whenMessageBeanIsMissing() throws Exception {
        allowPrivilege("_msg", "w");
        getMockRequest().setContextPath("/carlos");
        getMockRequest().setRequestURI("/carlos/messenger/ClearMessage");
        doAnswer(invocation -> invocation.<String>getArgument(0) + ";jsessionid=simulated-url-session")
                .when(getMockResponse())
                .encodeRedirectURL(anyString());

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.NONE);
        String redirect = getMockResponse().getRedirectedUrl();
        assertThat(redirect)
                .isEqualTo("DisplayMessages")
                .doesNotContainIgnoringCase("jsessionid");
        assertThat(URI.create(getMockRequest().getRequestURL().toString()).resolve(redirect).getPath())
                .isEqualTo("/carlos/messenger/DisplayMessages");
        verify(getMockResponse(), never()).encodeRedirectURL(anyString());
    }

    @Test
    @DisplayName("should drop only this compose window's attachments when the message bean exists")
    void shouldClearOnlyThisWindowsAttachments_whenMessageBeanExists() throws Exception {
        allowPrivilege("_msg", "w");
        getMockSession().setAttribute("msgSessionBean", new MsgSessionBean());
        String thisWindow = MsgAttachmentStaging.newKey();
        String otherWindow = MsgAttachmentStaging.newKey();
        MsgAttachmentStaging.stagePdfs(getMockSession(), thisWindow, 101, "<PDF>FAKE this patient</PDF>");
        MsgAttachmentStaging.stageItems(getMockSession(), thisWindow, "<item>document</item>");
        MsgAttachmentStaging.stagePdfs(getMockSession(), otherWindow, 202, "<PDF>FAKE other patient</PDF>");
        getMockRequest().setParameter(MsgAttachmentStaging.KEY_PARAMETER, thisWindow);

        String result = executeAction(action);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(MsgAttachmentStaging.peek(getMockSession(), thisWindow)).isNull();
        // Issue #4673: Clear in one compose window used to empty the login-wide bean, discarding
        // what another window, for another patient, had attached.
        assertThat(MsgAttachmentStaging.peek(getMockSession(), otherWindow).pdfAttachment())
                .isEqualTo("<PDF>FAKE other patient</PDF>");
        assertThat(getMockResponse().getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should drop nothing when the Clear link names no compose window")
    void shouldDropNothing_whenComposeKeyMissing() throws Exception {
        allowPrivilege("_msg", "w");
        getMockSession().setAttribute("msgSessionBean", new MsgSessionBean());
        String otherWindow = MsgAttachmentStaging.newKey();
        MsgAttachmentStaging.stagePdfs(getMockSession(), otherWindow, 202, "<PDF>FAKE other patient</PDF>");

        assertThat(executeAction(action)).isEqualTo(PageSupport.SUCCESS);

        assertThat(MsgAttachmentStaging.peek(getMockSession(), otherWindow)).isNotNull();
    }

    @Test
    @DisplayName("should configure the application for cookie-only session tracking")
    void shouldUseCookieOnlySessionTracking_inDeploymentDescriptor() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setValidating(false);
        factory.setNamespaceAware(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        var builder = factory.newDocumentBuilder();
        builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
        Document webXml = builder.parse(WEB_XML.toFile());
        NodeList trackingModes = webXml.getElementsByTagName("tracking-mode");

        assertThat(trackingModes.getLength()).isEqualTo(1);
        assertThat(trackingModes.item(0).getTextContent().trim()).isEqualTo("COOKIE");
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty("basedir", System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int depth = 0; depth <= MAX_PARENT_SEARCH_DEPTH && current != null; depth++) {
            Path candidate = current.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}
