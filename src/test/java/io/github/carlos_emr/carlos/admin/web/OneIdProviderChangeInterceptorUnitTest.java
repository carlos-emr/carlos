/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.MethodRefEntry;
import java.lang.constant.ClassDesc;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.gate.ViewProviderSearchResultsController;
import io.github.carlos_emr.carlos.app.mvc.ChangesProvider;
import io.github.carlos_emr.carlos.app.mvc.PageControllers;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockRequestDispatcher;
import org.springframework.web.method.HandlerMethod;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doAnswer;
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

    private MockHttpServletRequest request;
    private OneIdLifecycleInvalidationService lifecycle;
    private ResultPage page;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/admin/ProviderUpdate");
        request.setRemoteAddr("192.0.2.10");
        lifecycle = mock(OneIdLifecycleInvalidationService.class);
        page = mock(ResultPage.class);
    }

    @ParameterizedTest
    @ValueSource(classes = {ProviderUpdateController.class, ProviderRoleController.class})
    void shouldTellOneIdAfterTheResultPage_whenTheActionScheduledAChange(Class<? extends PageSupport> controller)
            throws Exception {
        MockHttpServletResponse response = answer(controller, this::scheduleAChange);

        assertThat(response.getForwardedUrl()).isEqualTo(resultPage(controller));
        InOrder order = inOrder(page, lifecycle);
        order.verify(page).write();
        order.verify(lifecycle).onProviderOrRoleChanged(PROVIDER_NO, ADMIN_NO, "192.0.2.10");
        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldSendNothing_whenTheActionScheduledNoChange() throws Exception {
        answer(ProviderUpdateController.class, () -> PageSupport.NONE);

        verifyNoInteractions(page, lifecycle);
    }

    @Test
    void shouldStillTellOneId_whenTheResultPageFailsPartWay() throws Exception {
        doThrow(new IllegalStateException("page failed")).when(page).write();

        MockHttpServletResponse response = answer(ProviderUpdateController.class, this::scheduleAChange);

        assertThat(response.getStatus()).isEqualTo(500);
        verify(lifecycle).onProviderOrRoleChanged(PROVIDER_NO, ADMIN_NO, "192.0.2.10");
    }

    @Test
    void shouldLogOnlyTheFailureClass_whenOneIdRevocationFails() throws Exception {
        doThrow(new IllegalStateException("provider " + PROVIDER_NO + " could not be revoked"))
                .when(lifecycle).onProviderOrRoleChanged(any(), any(), any());

        try (LogCapture log = LogCapture.forLogger(OneIdProviderChangeInterceptor.class)) {
            MockHttpServletResponse response = answer(ProviderUpdateController.class, this::scheduleAChange);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(log.messages()).singleElement().satisfies(message -> assertThat(message)
                    .contains(IllegalStateException.class.getName())
                    .doesNotContain(PROVIDER_NO));
        }
    }

    @Test
    void shouldSendNothing_whenOneIdIsNotWired() throws Exception {
        scheduleAChange();

        end(new OneIdProviderChangeInterceptor(() -> null, () -> null), ProviderUpdateController.class);

        assertThat(request.getAttribute(OneIdProviderChangeInterceptor.PENDING_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldRevokeSmartGrantsAcrossAllProvinces_whenOneIdIsNotWired() throws Exception {
        var smartRevocation = mock(SmartGrantRevocationCollaborator.class);
        scheduleAChange();

        end(new OneIdProviderChangeInterceptor(() -> null, () -> smartRevocation), ProviderUpdateController.class);

        verify(smartRevocation).revokeByProviderNo(PROVIDER_NO, "PROVIDER_OR_ROLE_CHANGED");
    }

    @Test
    void shouldSendNothing_whenTheResultPageWithdrawsTheChange() throws Exception {
        // providerRole.jsp withdraws the notice when it refuses a change and writes nothing.
        doAnswer(call -> {
            OneIdProviderChangeInterceptor.withdraw(request);
            return null;
        }).when(page).write();

        answer(ProviderRoleController.class, this::scheduleAChange);

        verify(page).write();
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
    void shouldScheduleNothing_whenTheServletRefusesTheRequest() throws Exception {
        // The servlet's own refusals never reach the action.
        request.addHeader("Sec-Fetch-Site", "cross-site");

        MockHttpServletResponse response = answer(ProviderUpdateController.class, this::scheduleAChange);

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(page, lifecycle);
    }

    @Test
    void shouldKeepTheNotice_whenAnotherPageEndsFirst() throws Exception {
        OneIdProviderChangeInterceptor interceptor = new OneIdProviderChangeInterceptor(() -> lifecycle, () -> null);
        scheduleAChange();

        // A page that the result page includes before it writes.
        end(interceptor, ViewProviderSearchResultsController.class);
        verifyNoInteractions(lifecycle);

        end(interceptor, ProviderUpdateController.class);
        verify(lifecycle).onProviderOrRoleChanged(PROVIDER_NO, ADMIN_NO, "192.0.2.10");
    }

    @Test
    void shouldReadTheMarkOfTheHandler_whenItsControllerHasNone() throws Exception {
        OneIdProviderChangeInterceptor interceptor = new OneIdProviderChangeInterceptor(() -> lifecycle, () -> null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        scheduleAChange();

        interceptor.afterCompletion(request, response, new HandlerMethod(new OneMarkedHandler(), "show"), null);
        verifyNoInteractions(lifecycle);

        interceptor.afterCompletion(request, response, new HandlerMethod(new OneMarkedHandler(), "save"), null);
        verify(lifecycle).onProviderOrRoleChanged(PROVIDER_NO, ADMIN_NO, "192.0.2.10");
    }

    /** Without the mark nobody would hear about the change that the controller scheduled. */
    @Test
    void shouldFindTheMark_onEveryControllerThatSchedulesAChange() throws Exception {
        List<Class<?>> scheduling = new ArrayList<>();
        for (Class<?> controller : PageControllers.all()) {
            if (schedulesAChange(controller)) {
                scheduling.add(controller);
            }
        }

        assertThat(scheduling).contains(ProviderUpdateController.class, ProviderRoleController.class)
                .allMatch(controller -> controller.isAnnotationPresent(ChangesProvider.class)
                        || Stream.of(controller.getMethods()).anyMatch(handler -> handler.isAnnotationPresent(ChangesProvider.class)));
    }

    private static boolean schedulesAChange(Class<?> controller) throws IOException {
        ClassDesc interceptor = ClassDesc.of(OneIdProviderChangeInterceptor.class.getName());
        try (InputStream compiled = controller.getResourceAsStream(controller.getSimpleName() + ".class")) {
            return StreamSupport.stream(ClassFile.of().parse(compiled.readAllBytes()).constantPool().spliterator(), false)
                    .anyMatch(entry -> entry instanceof MethodRefEntry called && called.name().equalsString("schedule")
                            && called.owner().asSymbol().equals(interceptor));
        }
    }

    private String scheduleAChange() {
        OneIdProviderChangeInterceptor.schedule(request, admin(), PROVIDER_NO);
        return PageSupport.SUCCESS;
    }

    /** The end of a request, as the page servlet tells its interceptors about it. */
    private void end(OneIdProviderChangeInterceptor interceptor, Class<?> controller) throws Exception {
        interceptor.afterCompletion(request, new MockHttpServletResponse(),
                new HandlerMethod(mock(controller), PageRequests.handler(controller, "execute")), null);
    }

    /**
     * Sends a request through the page servlet, which holds the interceptor as the application does.
     *
     * @param handler what the controller does instead of its own work
     */
    private <T extends PageSupport> MockHttpServletResponse answer(Class<T> type, Handler handler) throws Exception {
        String address = PageRoutes.of(type).getFirst().address();
        T controller = mock(type, call -> call.getMethod().getName().equals("execute")
                ? handler.run() : RETURNS_DEFAULTS.answer(call));
        request = withPage(resultPage(type), address, request);
        BeanFactory beans = mock(BeanFactory.class);
        when(beans.containsBean(OneIdProviderChangeInterceptor.LIFECYCLE_BEAN)).thenReturn(true);
        CarlosProperties properties = CarlosProperties.getInstance();
        String region = properties.getProperty("billregion", "");
        properties.setProperty("billregion", "ON");
        SecurityInfoManager everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), nullable(String.class))).thenReturn(true);
        try (MockedStatic<SpringUtils> application = mockStatic(SpringUtils.class);
             PageServletFixture pages = PageServletFixture.with(everyRight, type, () -> controller)) {
            request.setSession(pages.signedIn("POST", address).getSession());
            application.when(SpringUtils::getBeanFactory).thenReturn(beans);
            application.when(() -> SpringUtils.getBean(OneIdLifecycleInvalidationService.class)).thenReturn(lifecycle);
            return pages.send(request);
        } finally {
            properties.setProperty("billregion", region);
        }
    }

    private static String resultPage(Class<?> controller) {
        return PageRoutes.of(controller).getFirst().page(PageSupport.SUCCESS);
    }

    /** The same request with a result page that can be watched. */
    private MockHttpServletRequest withPage(String shown, String address, MockHttpServletRequest original) {
        MockHttpServletRequest watched =
                new MockHttpServletRequest(original.getMethod(), PageServletFixture.CONTEXT_PATH + address) {
                    @Override
                    public RequestDispatcher getRequestDispatcher(String path) {
                        return new MockRequestDispatcher(path) {
                            @Override
                            public void forward(ServletRequest forwarded, ServletResponse response) {
                                super.forward(forwarded, response);
                                if (path.equals(shown)) {
                                    page.write();
                                }
                            }
                        };
                    }
                };
        watched.setContextPath(PageServletFixture.CONTEXT_PATH);
        watched.setServletPath(address);
        watched.setRemoteAddr(original.getRemoteAddr());
        original.getHeaderNames().asIterator()
                .forEachRemaining(name -> watched.addHeader(name, original.getHeader(name)));
        return watched;
    }

    private static LoggedInInfo admin() {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(ADMIN_NO);
        return loggedInInfo;
    }

    /** A controller that shows a provider with one handler and changes it with another. */
    static class OneMarkedHandler {
        public String show() {
            return PageSupport.SUCCESS;
        }

        @ChangesProvider
        public String save() {
            return PageSupport.SUCCESS;
        }
    }

    /** Stands in for the JSP that writes the provider or role change. */
    interface ResultPage {
        void write();
    }

    /** Stands in for the work of a controller; returns its outcome. */
    interface Handler {
        String run();
    }
}
