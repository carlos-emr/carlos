/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.access;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.core.annotation.MergedAnnotations.SearchStrategy;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.PreAuthorizeAuthorizationManager;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.security.util.SimpleMethodInvocation;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Has Spring Security check what an address declares about its users, before the handler is called and
 * before its arguments and its form object are made.
 *
 * @since 2026-12-29
 */
public final class AccessInterceptor implements HandlerInterceptor {

    private static final List<Class<? extends Annotation>> MARKS =
            List.of(RequiresPrivilege.class, RequiresSignIn.class, PublicPage.class);
    private static final Pattern RIGHT = Pattern.compile("_[A-Za-z0-9_.]+");
    private static final Set<String> LEVELS = Set.of(SecurityInfoManager.READ, SecurityInfoManager.WRITE,
            SecurityInfoManager.UPDATE, SecurityInfoManager.DELETE);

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

    /**
     * The same when the application starts, with a check that the declaration can work and that it is the
     * one Spring Security goes by. That looks further up as well: for a method without a mark first at
     * the methods it overrides, then at its class, and then at the classes and interfaces above.
     *
     * @throws IllegalArgumentException if a request could end otherwise than the declaration says
     */
    public static Optional<MergedAnnotation<?>> checkedMark(Method method, Class<?> controller) {
        Optional<MergedAnnotation<?>> mark = mark(method, controller);
        if (only(MergedAnnotations.from(method)).isEmpty()
                && (isMarkedAbove(method) || mark.isEmpty() && isMarkedAbove(controller))) {
            throw new IllegalArgumentException("a superclass or interface says who may use it, not the handler or its class");
        }
        mark.filter(declared -> declared.getType() == RequiresPrivilege.class).ifPresent(AccessInterceptor::checkRight);
        return mark;
    }

    /** Whether there is a mark on what this method overrides, or on what this class extends or implements. */
    private static boolean isMarkedAbove(AnnotatedElement unmarked) {
        return MergedAnnotations.from(unmarked, SearchStrategy.TYPE_HIERARCHY).stream()
                .anyMatch(annotation -> MARKS.contains(annotation.getType()));
    }

    private static void checkRight(MergedAnnotation<?> declared) {
        String[] rights = declared.getStringArray("value");
        if (rights.length == 0) {
            throw new IllegalArgumentException("@RequiresPrivilege names no right");
        }
        for (String right : rights) {
            if (!RIGHT.matcher(right).matches()) {
                throw new IllegalArgumentException("\"" + right + "\" is not the name of a right");
            }
        }
        if (!LEVELS.contains(declared.getString("level"))) {
            throw new IllegalArgumentException("\"" + declared.getString("level") + "\" is not a level a right can have");
        }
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
