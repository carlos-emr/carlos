/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ActionInvocation;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins when ONE ID hears about a provider or role edit: after the result page that writes it.
 *
 * @since 2026-12-10
 */
@DisplayName("ONE ID provider-change interceptor")
@Tag("unit")
@Tag("admin")
@Tag("security")
class OneIdProviderChangeInterceptorUnitTest {

    private static final String PROVIDER_NO = "999001";
    private static final String ADMIN_NO = "999998";

    private MockedStatic<ServletActionContext> servletActionContext;
    private MockHttpServletRequest request;
    private OneIdLifecycleInvalidationService lifecycle;
    private ActionInvocation invocation;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/admin/ProviderUpdate");
        request.setRemoteAddr("192.0.2.10");
        lifecycle = mock(OneIdLifecycleInvalidationService.class);
        invocation = mock(ActionInvocation.class);
        servletActionContext = mockStatic(ServletActionContext.class);
        servletActionContext.when(ServletActionContext::getRequest).thenReturn(request);
    }

    @AfterEach
    void tearDown() {
        servletActionContext.close();
    }

    @Test
    void shouldTellOneIdAfterTheResultPage_whenTheActionScheduledAChange() throws Exception {
        ResultPage page = mock(ResultPage.class);
        when(invocation.invoke()).thenAnswer(call -> {
            OneIdProviderChangeInterceptor.schedule(request, admin(), PROVIDER_NO);
            page.write();
            verifyNoInteractions(lifecycle);
            return ActionSupport.SUCCESS;
        });

        String result = new OneIdProviderChangeInterceptor(() -> lifecycle).intercept(invocation);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        InOrder order = inOrder(page, lifecycle);
        order.verify(page).write();
        order.verify(lifecycle).onProviderOrRoleChanged(PROVIDER_NO, ADMIN_NO, "192.0.2.10");
        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldSendNothing_whenTheActionScheduledNoChange() throws Exception {
        when(invocation.invoke()).thenReturn(ActionSupport.NONE);

        assertThat(new OneIdProviderChangeInterceptor(() -> lifecycle).intercept(invocation))
                .isEqualTo(ActionSupport.NONE);

        verifyNoInteractions(lifecycle);
    }

    @Test
    void shouldStillTellOneId_whenTheResultPageFailsPartWay() throws Exception {
        IllegalStateException pageFailure = new IllegalStateException("page failed");
        when(invocation.invoke()).thenAnswer(call -> {
            OneIdProviderChangeInterceptor.schedule(request, admin(), PROVIDER_NO);
            throw pageFailure;
        });

        assertThatThrownBy(() -> new OneIdProviderChangeInterceptor(() -> lifecycle).intercept(invocation))
                .isSameAs(pageFailure);

        verify(lifecycle).onProviderOrRoleChanged(PROVIDER_NO, ADMIN_NO, "192.0.2.10");
    }

    @Test
    void shouldLogOnlyTheFailureClass_whenOneIdRevocationFails() throws Exception {
        doThrow(new IllegalStateException("provider " + PROVIDER_NO + " could not be revoked"))
                .when(lifecycle).onProviderOrRoleChanged(any(), any(), any());
        when(invocation.invoke()).thenAnswer(call -> {
            OneIdProviderChangeInterceptor.schedule(request, admin(), PROVIDER_NO);
            return ActionSupport.SUCCESS;
        });

        try (LogCapture log = LogCapture.forLogger(OneIdProviderChangeInterceptor.class)) {
            assertThat(new OneIdProviderChangeInterceptor(() -> lifecycle).intercept(invocation))
                    .isEqualTo(ActionSupport.SUCCESS);

            assertThat(log.messages()).singleElement().satisfies(message -> assertThat(message)
                    .contains(IllegalStateException.class.getName())
                    .doesNotContain(PROVIDER_NO));
        }
    }

    @Test
    void shouldSendNothing_whenOneIdIsNotWired() throws Exception {
        when(invocation.invoke()).thenAnswer(call -> {
            OneIdProviderChangeInterceptor.schedule(request, admin(), PROVIDER_NO);
            return ActionSupport.SUCCESS;
        });

        assertThat(new OneIdProviderChangeInterceptor(() -> null, () -> null).intercept(invocation))
                .isEqualTo(ActionSupport.SUCCESS);

        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldRevokeSmartGrantsAcrossAllProvinces_whenOneIdIsNotWired() throws Exception {
        var smartRevocation = mock(
                io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator.class);
        when(invocation.invoke()).thenAnswer(call -> {
            OneIdProviderChangeInterceptor.schedule(request, admin(), PROVIDER_NO);
            return ActionSupport.SUCCESS;
        });

        assertThat(new OneIdProviderChangeInterceptor(() -> null, () -> smartRevocation).intercept(invocation))
                .isEqualTo(ActionSupport.SUCCESS);

        verify(smartRevocation).revokeByProviderNo(PROVIDER_NO, "PROVIDER_OR_ROLE_CHANGED");
    }

    @Test
    void shouldSendNothing_whenTheResultPageWithdrawsTheChange() throws Exception {
        // providerRole.jsp withdraws the notice when it refuses a change and writes nothing.
        when(invocation.invoke()).thenAnswer(call -> {
            OneIdProviderChangeInterceptor.schedule(request, admin(), PROVIDER_NO);
            OneIdProviderChangeInterceptor.withdraw(request);
            return ActionSupport.SUCCESS;
        });

        assertThat(new OneIdProviderChangeInterceptor(() -> lifecycle).intercept(invocation))
                .isEqualTo(ActionSupport.SUCCESS);

        verifyNoInteractions(lifecycle);
        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldIgnoreAMissingRequest_whenWithdrawing() {
        OneIdProviderChangeInterceptor.withdraw(null);

        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldSendTheChangeOnce_whenAskedToSendTwice() {
        OneIdProviderChangeInterceptor.schedule(request, admin(), PROVIDER_NO);
        OneIdProviderChangeInterceptor interceptor = new OneIdProviderChangeInterceptor(() -> lifecycle);

        interceptor.sendPending(request);
        interceptor.sendPending(request);

        verify(lifecycle).onProviderOrRoleChanged(PROVIDER_NO, ADMIN_NO, "192.0.2.10");
    }

    @Test
    void shouldScheduleNothing_forABlankProviderNumber() {
        OneIdProviderChangeInterceptor.schedule(request, admin(), " ");
        OneIdProviderChangeInterceptor.schedule(request, admin(), null);

        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldRunAfterTheDefaultStack_onBothProviderEditActions() throws Exception {
        Document admin = parse(Path.of(System.getProperty("basedir", System.getProperty("user.dir")))
                .resolve("src/main/webapp/WEB-INF/classes/struts-admin.xml"));

        List<String> declared = new ArrayList<>();
        NodeList interceptors = admin.getElementsByTagName("interceptor");
        for (int i = 0; i < interceptors.getLength(); i++) {
            Element interceptor = (Element) interceptors.item(i);
            if ("oneIdProviderChange".equals(interceptor.getAttribute("name"))) {
                declared.add(interceptor.getAttribute("class"));
            }
        }
        assertThat(declared).containsExactly(OneIdProviderChangeInterceptor.class.getName());

        NodeList actions = admin.getElementsByTagName("action");
        List<String> checked = new ArrayList<>();
        for (int i = 0; i < actions.getLength(); i++) {
            Element action = (Element) actions.item(i);
            String name = action.getAttribute("name");
            List<String> refs = new ArrayList<>();
            NodeList refNodes = action.getElementsByTagName("interceptor-ref");
            for (int r = 0; r < refNodes.getLength(); r++) {
                refs.add(((Element) refNodes.item(r)).getAttribute("name"));
            }
            if ("admin/ProviderUpdate".equals(name) || "admin/ProviderRole".equals(name)) {
                // Innermost, so the stack's own refusals never reach the action and schedule nothing.
                assertThat(refs).as(name).containsExactly("carlosDefaultStack", "oneIdProviderChange");
                checked.add(name);
            } else {
                assertThat(refs).as(name).doesNotContain("oneIdProviderChange");
            }
        }
        assertThat(checked).containsExactlyInAnyOrder("admin/ProviderUpdate", "admin/ProviderRole");
    }

    private static LoggedInInfo admin() {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(ADMIN_NO);
        return loggedInInfo;
    }

    private static Document parse(Path path) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        return factory.newDocumentBuilder().parse(path.toFile());
    }

    /** Stands in for the JSP that writes the provider or role change. */
    interface ResultPage {
        void write();
    }
}
