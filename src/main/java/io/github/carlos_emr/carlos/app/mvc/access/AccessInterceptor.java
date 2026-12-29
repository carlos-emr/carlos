/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.access;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.PreAuthorizeAuthorizationManager;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.security.util.SimpleMethodInvocation;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Has Spring Security check what an address declares about its users, before the handler is called and
 * before its arguments and its form object are made.
 *
 * @since 2026-12-29
 */
public final class AccessInterceptor implements HandlerInterceptor {

    private static final List<Class<? extends Annotation>> MARKS =
            List.of(RequiresPrivilege.class, RequiresSignIn.class, PublicPage.class);

    private final PreAuthorizeAuthorizationManager rules = new PreAuthorizeAuthorizationManager();

    /** @param application the context with the bean the rules ask */
    public AccessInterceptor(ApplicationContext application) {
        var expressions = new DefaultMethodSecurityExpressionHandler();
        expressions.setApplicationContext(application);
        rules.setExpressionHandler(expressions);
        // Puts the values of a mark into its rule.
        rules.setTemplateDefaults(new AnnotationTemplateExpressionDefaults());
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        HandlerMethod method = (HandlerMethod) handler;
        AuthorizationResult answer = rules.authorize(() -> SignedInUser.of(request),
                new SimpleMethodInvocation(method.getBean(), method.getMethod()));
        // Without an answer nothing is declared: a controller of the older form, which asks by itself.
        if (answer != null && !answer.isGranted()) {
            throw new SecurityException(refusal(method));
        }
        return true;
    }

    private static String refusal(HandlerMethod method) {
        // The form in which every refusal of CARLOS names the right, see IncidentLog.
        return mark(method.getMethod(), method.getBeanType())
                .filter(mark -> mark.getType() == RequiresPrivilege.class)
                .map(mark -> "missing required sec object (" + mark.getStringArray("value")[0] + ")")
                .orElse("this address needs a signed-in user");
    }

    /**
     * What is declared for a handler method, on itself or else on its class.
     *
     * @throws IllegalArgumentException if there is more than one mark in the same place
     */
    public static Optional<MergedAnnotation<?>> mark(Method method, Class<?> controller) {
        return only(MergedAnnotations.from(method)).or(() -> only(MergedAnnotations.from(controller)));
    }

    private static Optional<MergedAnnotation<?>> only(MergedAnnotations present) {
        List<MergedAnnotation<?>> marks = MARKS.stream().<MergedAnnotation<?>>map(present::get)
                .filter(MergedAnnotation::isDirectlyPresent).toList();
        if (marks.size() > 1) {
            throw new IllegalArgumentException("more than one mark says who may use it");
        }
        return marks.stream().findFirst();
    }
}
