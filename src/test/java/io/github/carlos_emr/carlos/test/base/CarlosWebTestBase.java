/**
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.test.base;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;


import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.mockito.Mock;
import org.mockito.Mockito;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Base class for testing page controllers with a Spring context.
 *
 * <p>It makes a mock request the current page request, signs a user in and replaces beans that a controller
 * looks up with {@code SpringUtils.getBean()}. The controller is called directly. What the page servlet does
 * around it (form values, method checks, outcomes) is tested with
 * {@link io.github.carlos_emr.carlos.app.mvc.PageServletFixture}.</p>
 */
public abstract class CarlosWebTestBase extends CarlosTestBase {

    @Autowired
    protected WebApplicationContext webApplicationContext;

    protected MockMvc mockMvc;

    protected MockHttpServletRequest mockRequest;
    protected MockHttpServletResponse mockResponse;
    protected MockHttpSession mockSession;

    @Mock
    protected SecurityInfoManager mockSecurityInfoManager;

    @Mock
    protected LoggedInInfo mockLoggedInInfo;

    private final Map<String, ReplacedSpringBean> replacedSpringBeans = new LinkedHashMap<>();
    /** For each bean destroyed during this test, the beans that it uses. */
    private final Map<String, Set<String>> usesOfDestroyedBeans = new LinkedHashMap<>();

    @BeforeEach
    public void setUpWeb() {
        // Initialize MockMvc
        this.mockMvc = MockMvcBuilders
            .webAppContextSetup(webApplicationContext)
            .build();

        // Initialize mock servlet objects
        this.mockRequest = new MockHttpServletRequest();
        this.mockResponse = new MockHttpServletResponse();
        this.mockSession = new MockHttpSession();
        this.mockRequest.setSession(mockSession);

        // Set up default security mocks first
        setUpSecurityMocks();
    }

    /**
     * Set up default security mocks for testing.
     * Most controllers require SecurityInfoManager privilege checks.
     */
    protected void setUpSecurityMocks() {
        // Mock SecurityInfoManager to allow all privileges by default
        when(mockSecurityInfoManager.hasPrivilege(
            any(LoggedInInfo.class),
            anyString(),
            anyString(),
            any()
        )).thenReturn(true);

        // Replace the SpringUtils bean with our mock
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);

        // Set up LoggedInInfo in session with the correct key
        // LoggedInInfo uses a specific key pattern for session storage
        String loggedInInfoKey = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
        mockSession.setAttribute(loggedInInfoKey, mockLoggedInInfo);
    }

    /**
     * Replace a bean in SpringUtils with a mock for testing.
     * This handles the anti-pattern where code uses SpringUtils.getBean().
     */
    protected <T> void replaceSpringUtilsBean(Class<T> beanClass, T mockBean) {
        // This is a workaround for the SpringUtils anti-pattern
        // We need to replace the bean in the application context
        try {
            // Get the bean factory
            var beanFactory = applicationContext.getAutowireCapableBeanFactory();

            // Register the mock as a singleton
            String beanName = beanClass.getSimpleName();
            beanName = Character.toLowerCase(beanName.charAt(0)) + beanName.substring(1);

            if (beanFactory instanceof DefaultListableBeanFactory) {
                var factory = (DefaultListableBeanFactory) beanFactory;
                rememberReplacedBean(factory, beanName);
                destroyWithDependents(factory, beanName);
                factory.registerSingleton(beanName, mockBean);
                recordUsesAgain(factory, replacedSpringBeans.keySet());
            }
        } catch (Exception e) {
            logger.warn("Could not replace SpringUtils bean: {}", beanClass.getName(), e);
        }
    }

    @AfterEach
    void restoreSpringUtilsBeans() {
        try {
            var beanFactory = applicationContext.getAutowireCapableBeanFactory();
            if (beanFactory instanceof DefaultListableBeanFactory) {
                var factory = (DefaultListableBeanFactory) beanFactory;
                for (Map.Entry<String, ReplacedSpringBean> entry : replacedSpringBeans.entrySet()) {
                    String beanName = entry.getKey();
                    ReplacedSpringBean replacedBean = entry.getValue();
                    destroyWithDependents(factory, beanName);
                    if (!replacedBean.hadBeanDefinition() && replacedBean.originalSingleton() != null) {
                        factory.registerSingleton(beanName, replacedBean.originalSingleton());
                    }
                }
                recordUsesAgain(factory, Set.of());
            }
        } finally {
            replacedSpringBeans.clear();
            usesOfDestroyedBeans.clear();
        }
    }

    private void rememberReplacedBean(DefaultListableBeanFactory factory, String beanName) {
        if (replacedSpringBeans.containsKey(beanName)) {
            return;
        }

        boolean hadBeanDefinition = factory.containsBeanDefinition(beanName);
        Object originalSingleton = null;
        if (!hadBeanDefinition && factory.containsSingleton(beanName)) {
            originalSingleton = factory.getSingleton(beanName);
        }
        replacedSpringBeans.put(beanName, new ReplacedSpringBean(hadBeanDefinition, originalSingleton));
    }

    /** Destroys a bean and with it every bean that uses it, and remembers what each of them uses. */
    private void destroyWithDependents(DefaultListableBeanFactory factory, String beanName) {
        rememberUses(factory, beanName, new HashSet<>());
        factory.destroySingleton(beanName);
    }

    private void rememberUses(DefaultListableBeanFactory factory, String beanName, Set<String> seen) {
        if (!seen.add(beanName)) {
            return;
        }
        usesOfDestroyedBeans.computeIfAbsent(beanName, name -> new LinkedHashSet<>())
                .addAll(List.of(factory.getDependenciesForBean(beanName)));
        for (String user : factory.getDependentBeans(beanName)) {
            rememberUses(factory, user, seen);
        }
    }

    /**
     * Records again which beans the destroyed ones use.
     *
     * <p>Spring forgets this when it destroys a bean. It does not write it again when a bean with
     * {@code @Autowired} fields is built a second time, because the fields are resolved from a cache then. The
     * next {@code destroySingleton} would leave such a bean alive with the stand-in of a finished test, and all
     * later tests of the JVM share it.</p>
     *
     * @param standIns names of the beans that are replaced at present; a stand-in uses no other bean
     */
    private void recordUsesAgain(DefaultListableBeanFactory factory, Set<String> standIns) {
        usesOfDestroyedBeans.forEach((user, usedBeans) -> {
            if (!standIns.contains(user)) {
                usedBeans.forEach(used -> factory.registerDependentBean(used, user));
            }
        });
    }

    private record ReplacedSpringBean(boolean hadBeanDefinition, Object originalSingleton) {
    }

    /**
     * Add a request parameter for testing
     */
    protected void addRequestParameter(String name, String value) {
        mockRequest.setParameter(name, value);
    }

    /**
     * Add multiple request parameters
     */
    protected void addRequestParameters(Map<String, String> params) {
        params.forEach(this::addRequestParameter);
    }

    /**
     * Set session attribute
     */
    protected void setSessionAttribute(String name, Object value) {
        mockSession.setAttribute(name, value);
    }

    /**
     * Configure security to deny a specific privilege
     */
    protected void denyPrivilege(String secObject, String privilege) {
        when(mockSecurityInfoManager.hasPrivilege(
            any(LoggedInInfo.class),
            eq(secObject),
            eq(privilege),
            any()
        )).thenReturn(false);
    }

    /**
     * Configure security to allow a specific privilege. As in the application, a right to write includes the
     * right to update, and that includes the right to read.
     */
    protected void allowPrivilege(String secObject, String privilege) {
        List<String> levels = switch (privilege) {
            case SecurityInfoManager.WRITE -> List.of(SecurityInfoManager.WRITE, SecurityInfoManager.UPDATE, SecurityInfoManager.READ);
            case SecurityInfoManager.UPDATE -> List.of(SecurityInfoManager.UPDATE, SecurityInfoManager.READ);
            default -> List.of(privilege);
        };
        for (String level : levels) {
            when(mockSecurityInfoManager.hasPrivilege(
                any(LoggedInInfo.class),
                eq(secObject),
                eq(level),
                any()
            )).thenReturn(true);
        }
    }

    /**
     * Calls a controller as the page servlet does: with the HTTP method and the right that it declares. When no
     * address leads to {@code execute}, all addresses of the controller must declare the same.
     *
     * @param more what the handler takes besides the request and the response, see {@link PageRequests#call}
     */
    protected String executeAction(PageSupport action, Object... more) throws Exception {
        return PageRequests.isHandler(action, "execute")
                ? executeActionMethod(action, "execute", more)
                : PageRequests.answer(action, mockSecurityInfoManager, mockRequest, mockResponse, more);
    }

    /**
     * Calls one handler method of a controller as the page servlet does: with the HTTP method and the right that it
     * declares. A method without an address is called directly.
     */
    protected String executeActionMethod(PageSupport action, String methodName, Object... more) throws Exception {
        return PageRequests.isHandler(action, methodName)
                ? PageRequests.answer(action, methodName, mockSecurityInfoManager, mockRequest, mockResponse, more)
                : PageRequests.call(action, methodName, mockRequest, mockResponse, more);
    }

    /**
     * Verify that a controller properly checks security
     */
    protected void verifySecurityCheck(String secObject, String privilege) {
        Mockito.verify(mockSecurityInfoManager, Mockito.atLeastOnce())
            .hasPrivilege(
                any(LoggedInInfo.class),
                eq(secObject),
                eq(privilege),
                any()
            );
    }

    /**
     * Get the mock request for assertions
     */
    protected MockHttpServletRequest getMockRequest() {
        return mockRequest;
    }

    /**
     * Get the mock response for assertions
     */
    protected MockHttpServletResponse getMockResponse() {
        return mockResponse;
    }

    /**
     * Get the mock session for assertions
     */
    protected MockHttpSession getMockSession() {
        return mockSession;
    }

    /**
     * Sets a private collaborator field on an action under test.
     *
     * <p>Several legacy {@code *2Action} classes resolve their collaborators through
     * {@code SpringUtils} in a field initializer, which runs before a test can stub anything.
     * Replacing the bean in {@code SpringUtils} is therefore not enough for an action that is
     * already constructed, and each such test grew an identical private reflection helper.
     * This is that helper, once, walking the hierarchy so a field declared on a superclass
     * still resolves.
     *
     * @param target    the action instance to mutate
     * @param fieldName the declared field to replace
     * @param value     the mock (or stub) to inject
     */
    protected void injectField(Object target, String fieldName, Object value) {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                java.lang.reflect.Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                type = type.getSuperclass();
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Failed to inject " + fieldName, e);
            }
        }
        throw new IllegalStateException(
                "No field '" + fieldName + "' on " + target.getClass().getName() + " or its superclasses");
    }

    @Override
    protected void cleanUp() {
        super.cleanUp();
    }
}
