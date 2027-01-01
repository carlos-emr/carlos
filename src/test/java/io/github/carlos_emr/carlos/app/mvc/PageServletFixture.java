/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.CarlosMethodSecurity;
import io.github.carlos_emr.carlos.test.support.ControllerFactory;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotatedBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.support.GenericWebApplicationContext;

/**
 * The real page servlet with a few controllers, called without a container.
 *
 * <p>A request goes the whole way from the address to the outcome: checks, form values, uploads, the controller
 * and the error answers. The page itself is not drawn; {@link MockHttpServletResponse#getForwardedUrl()} names
 * it. To draw it as well, use {@link io.github.carlos_emr.carlos.test.web.JspRenderServer}.</p>
 *
 * <pre>{@code
 * try (PageServletFixture pages = PageServletFixture.with(AddTicklerController.class, () -> new AddTicklerController(ticklers))) {
 *     MockHttpServletRequest request = pages.signedIn("POST", "/tickler/AddTickler");
 *     request.setParameter("message", "FAKE message");
 *     assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/close.jsp");
 * }
 * }</pre>
 *
 * @since 2026-12-29
 */
public final class PageServletFixture implements AutoCloseable {

    public static final String CONTEXT_PATH = "/carlos";

    /** The bean of the application that the declared rights are asked of. */
    private static final String RIGHTS = "carlosMethodSecurity";

    private MockServletContext application = new MockServletContext();
    private GenericWebApplicationContext pages;
    private GenericApplicationContext ownedRoot;
    private PageDispatcherServlet servlet = new PageDispatcherServlet();
    private boolean servletInitialized;

    /** Controllers that need nothing from the application. */
    public PageServletFixture(Class<?>... controllers) {
        this(null, controllers);
    }

    /** Controllers that Spring builds with the beans of a root context, as in the application. */
    public PageServletFixture(ApplicationContext root, Class<?>... controllers) {
        this((GenericApplicationContext) null, application -> createContext(application, root, List.of(controllers)));
    }

    private PageServletFixture(GenericApplicationContext ownedRoot,
                               Function<ServletContext, GenericWebApplicationContext> controllers) {
        this.ownedRoot = ownedRoot;
        try {
            application.setContextPath(CONTEXT_PATH);
            pages = controllers.apply(application);
            install(application, pages);
            servlet.init(new MockServletConfig(application, PageDispatcherServlet.NAME));
            servletInitialized = true;
        } catch (ServletException failure) {
            closeAndSuppress(failure);
            throw new IllegalStateException(failure);
        } catch (RuntimeException | Error failure) {
            closeAndSuppress(failure);
            throw failure;
        }
    }

    /**
     * A controller that the test builds, for example with mocks.
     *
     * @param controller called whenever Spring needs a new one; the request is current already
     * @param others     classes that Spring builds beside it, such as a {@code @ControllerAdvice}
     */
    public static <T> PageServletFixture with(Class<T> type, Supplier<? extends T> controller, Class<?>... others) {
        return with((GenericApplicationContext) null, type, controller, others);
    }

    /**
     * A controller that the test builds and whose addresses need a right.
     *
     * @param rights decides who has it, for example a mock that grants one right
     */
    public static <T> PageServletFixture with(SecurityInfoManager rights, Class<T> type, Supplier<? extends T> controller,
                                              Class<?>... others) {
        GenericApplicationContext ownedRoot = createRoot(rights);
        return with(ownedRoot, type, controller, others);
    }

    private static PageServletFixture with(GenericApplicationContext ownedRoot, Class<?> type, Supplier<?> controller,
                                           Class<?>... others) {
        Map<Class<?>, Supplier<?>> all = new LinkedHashMap<>();
        all.put(type, controller);
        for (Class<?> other : others) {
            all.put(other, null);
        }
        return new PageServletFixture(ownedRoot, application -> createContext(application, ownedRoot, all));
    }

    /**
     * A root context in which these rights decide who may use an address.
     *
     * @param rights for example a mock that grants one right
     */
    public static ApplicationContext root(SecurityInfoManager rights) {
        return createRoot(rights);
    }

    private static GenericApplicationContext createRoot(SecurityInfoManager rights) {
        GenericApplicationContext root = new GenericApplicationContext();
        registerRights(root, () -> rights);
        root.refresh();
        return root;
    }

    private static void registerRights(GenericApplicationContext context, Supplier<SecurityInfoManager> rights) {
        // Asked for when an address needs a right, so a test without such an address needs none.
        context.registerBean(RIGHTS, CarlosMethodSecurity.class,
                () -> new CarlosMethodSecurity(rights.get()), definition -> definition.setLazyInit(true));
    }

    /**
     * Controllers that get the mocks that the test has registered; see {@link ControllerFactory}. The registered
     * {@link SecurityInfoManager} decides about the rights that the addresses declare.
     */
    public static PageServletFixture withRegisteredMocks(Class<?>... controllers) {
        Map<Class<?>, Supplier<?>> all = new LinkedHashMap<>();
        for (Class<?> controller : controllers) {
            all.put(controller, () -> ControllerFactory.newController(controller));
        }
        GenericApplicationContext ownedRoot = createRoot(ControllerFactory.registered(SecurityInfoManager.class));
        return new PageServletFixture(ownedRoot, application -> createContext(application, ownedRoot, all));
    }

    /** The context of the page servlet with controllers that Spring builds. */
    public static GenericWebApplicationContext createContext(ServletContext application, ApplicationContext root,
                                                             List<Class<?>> controllers) {
        Map<Class<?>, Supplier<?>> all = new LinkedHashMap<>();
        controllers.forEach(controller -> all.put(controller, null));
        return createContext(application, root, all);
    }

    /**
     * The context of the page servlet with these controllers only.
     *
     * @param root        the root context; where it does not say who may use an address, or without one, the
     *                    {@code SecurityInfoManager} that the test has registered with {@link SpringUtils} decides
     * @param controllers each class with what builds it; {@code null} if Spring does
     */
    public static GenericWebApplicationContext createContext(ServletContext application, ApplicationContext root,
                                                             Map<Class<?>, Supplier<?>> controllers) {
        GenericWebApplicationContext pages = PageApplication.prepare(application, root);
        if (root == null || !root.containsBean(RIGHTS)) {
            // Beside the controllers: closing the pages closes it too, which nobody would do with a root made here.
            registerRights(pages, () -> SpringUtils.getBean(SecurityInfoManager.class));
        }
        AnnotatedBeanDefinitionReader reader = new AnnotatedBeanDefinitionReader(pages);
        controllers.forEach((type, controller) -> register(reader, type, controller));
        pages.refresh();
        return pages;
    }

    /** Puts a context where the page servlet looks for it. */
    public static void install(ServletContext application, GenericWebApplicationContext pages) {
        application.setAttribute(PageContextListener.CONTEXT_ATTRIBUTE, pages);
    }

    /**
     * Removes a context from where the page servlet looks for it.
     *
     * @param application ServletContext to clear
     */
    public static void uninstall(ServletContext application) {
        if (application != null) {
            application.removeAttribute(PageContextListener.CONTEXT_ATTRIBUTE);
        }
    }

    @SuppressWarnings("unchecked") // Every caller pairs a class with a supplier of that class.
    private static <T> void register(AnnotatedBeanDefinitionReader reader, Class<T> type, Supplier<?> controller) {
        // Like the application, which creates a controller for the first request it gets.
        reader.registerBean(type, type.getName(), (Supplier<T>) controller, definition -> definition.setLazyInit(true));
    }

    GenericWebApplicationContext pages() {
        return pages;
    }

    PageDispatcherServlet servlet() {
        return servlet;
    }

    /** A request for an address, from somebody who is not signed in. */
    public MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = new MockHttpServletRequest(application, method, CONTEXT_PATH + address);
        request.setContextPath(CONTEXT_PATH);
        request.setServletPath(address);
        return request;
    }

    /** A request in the session of provider 999998. */
    public MockHttpServletRequest signedIn(String method, String address) {
        MockHttpServletRequest request = request(method, address);
        MockHttpSession session = new MockHttpSession(application);
        signIn(session);
        request.setSession(session);
        return request;
    }

    /** Provider 999998 is the user of this session from now on. */
    public static void signIn(HttpSession session) {
        session.setAttribute("user", "999998");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
    }

    /** Lets the servlet answer. */
    public MockHttpServletResponse send(HttpServletRequest request) throws ServletException, IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        send(request, response);
        return response;
    }

    /** Lets the servlet write its answer into this response, for example one that fails while it is written. */
    public void send(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        servlet.service(request, response);
    }

    private void closeAndSuppress(Throwable primary) {
        try {
            close();
        } catch (RuntimeException | Error cleanup) {
            primary.addSuppressed(cleanup);
        }
    }

    @Override
    public void close() {
        Throwable failure = null;
        try {
            if (servlet != null && servletInitialized) {
                try {
                    servlet.destroy();
                } catch (RuntimeException | Error error) {
                    failure = error;
                }
            }
            if (pages != null) {
                try {
                    pages.close();
                } catch (RuntimeException | Error error) {
                    if (failure == null) {
                        failure = error;
                    } else {
                        failure.addSuppressed(error);
                    }
                }
            }
            if (ownedRoot != null) {
                try {
                    ownedRoot.close();
                } catch (RuntimeException | Error error) {
                    if (failure == null) {
                        failure = error;
                    } else {
                        failure.addSuppressed(error);
                    }
                }
            }
        } finally {
            uninstall(application);
            servlet = null;
            servletInitialized = false;
            pages = null;
            ownedRoot = null;
            application = null;
        }
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }
}
