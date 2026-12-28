/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.http.server.RequestPath;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

import io.github.carlos_emr.carlos.app.mvc.form.FormShape;

/**
 * Finds the one handler method that declares an address.
 *
 * <p>An address belongs to the method it is written on and to nothing else: not to the class, not
 * to a subclass that inherits the method. A request is told apart by its address and HTTP method
 * only. Spring can also choose by parameter, header or media type, but a refusal of that kind puts
 * every parameter of the request into the log, so a declaration that uses them is not accepted.</p>
 *
 * @since 2026-12-28
 */
final class PageHandlerMapping extends RequestMappingInfoHandlerMapping {

    /** Every method an address without a declared method accepts. TRACE never reaches a page. */
    private static final Set<RequestMethod> ANY_METHOD =
            Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(RequestMethod.TRACE, RequestMethod.OPTIONS)));

    private final RequestMappingInfo.BuilderConfiguration options = new RequestMappingInfo.BuilderConfiguration();
    private final Map<Method, PageRoute> routes =
            new ConcurrentHashMap<>(Map.of(MethodRefusal.HANDLER, PageRoute.of(MethodRefusal.HANDLER)));
    private Set<String> exactAddresses = Set.of();

    @Override
    public void afterPropertiesSet() {
        options.setPatternParser(getPatternParser());
        super.afterPropertiesSet();
    }

    /** What a handler method declares about its answers. */
    PageRoute route(Method handler) {
        PageRoute route = routes.get(handler);
        if (route == null) {
            throw new IllegalStateException("Not a page handler: " + handler);
        }
        return route;
    }

    /**
     * The methods an address accepts, for the {@code Allow} header; empty for an unknown address.
     */
    Set<String> allowedMethods(HttpServletRequest request) {
        String path = initLookupPath(request);
        Set<RequestMethod> allowed = EnumSet.noneOf(RequestMethod.class);
        for (RequestMappingInfo info : candidates(getHandlerMethods().keySet(), path)) {
            if (info.getPathPatternsCondition().getMatchingCondition(request) != null) {
                allowed.addAll(methods(info));
            }
        }
        if (allowed.isEmpty()) {
            return Set.of();
        }
        Set<String> names = new LinkedHashSet<>();
        allowed.forEach(method -> names.add(method.name()));
        return names;
    }

    @Override
    protected boolean isHandler(Class<?> beanType) {
        return beanType.isAnnotationPresent(PageController.class);
    }

    @Override
    protected RequestMappingInfo getMappingForMethod(Method method, Class<?> handlerType) {
        MergedAnnotation<RequestMapping> annotation = MergedAnnotations.from(method).get(RequestMapping.class);
        // A method inherited from another controller answers for that controller alone; without this
        // the subclass would claim the same addresses a second time.
        if (!annotation.isPresent() || method.getDeclaringClass() != handlerType) {
            return null;
        }
        RequestMapping declared = annotation.synthesize();
        check(method, handlerType, declared);
        routes.put(method, PageRoute.of(method));
        return RequestMappingInfo.paths(declared.path()).methods(declared.method()).options(options).build();
    }

    @Override
    protected void handlerMethodsInitialized(Map<RequestMappingInfo, HandlerMethod> handlers) {
        Map<String, Map<RequestMethod, HandlerMethod>> claimed = new HashMap<>();
        Set<String> exact = new HashSet<>();
        handlers.forEach((info, handler) -> {
            exact.addAll(info.getDirectPaths());
            for (String address : info.getPatternValues()) {
                Map<RequestMethod, HandlerMethod> owners = claimed.computeIfAbsent(address, unused -> new HashMap<>());
                for (RequestMethod method : methods(info)) {
                    HandlerMethod other = owners.put(method, handler);
                    if (other != null) {
                        throw new InvalidPageException(handler.getShortLogMessage(), "answers " + method + " "
                                + address + ", which already belongs to " + other.getShortLogMessage());
                    }
                }
            }
        });
        exactAddresses = Set.copyOf(exact);
        // Read once now, so that a mistake in a declaration stops the start instead of a request.
        for (HandlerMethod handler : handlers.values()) {
            FormShape.of(handler.getBeanType());
            PageAttributes.names(handler.getBeanType());
        }
        super.handlerMethodsInitialized(handlers);
    }

    @Override
    protected String initLookupPath(HttpServletRequest request) {
        RequestPath path = PagePath.parse(request);
        ServletRequestPathUtils.setParsedRequestPath(path, request);
        return path.pathWithinApplication().value();
    }

    /**
     * A wildcard answers only for addresses nobody declares. A declared address that does not accept
     * the request's method is a 405, not a visit to the wildcard's handler.
     */
    @Override
    protected RequestMappingInfo getMatchingMapping(RequestMappingInfo info, HttpServletRequest request) {
        String path = ServletRequestPathUtils.getParsedRequestPath(request).pathWithinApplication().value();
        return isCandidate(info, path) ? super.getMatchingMapping(info, request) : null;
    }

    /**
     * An address that exists but does not accept the method still gets a handler, so that every
     * interceptor has its say before the answer is a 405.
     */
    @Override
    protected HandlerMethod handleNoMatch(Set<RequestMappingInfo> infos, String lookupPath, HttpServletRequest request) {
        return allowedMethods(request).isEmpty() ? null : new HandlerMethod(new MethodRefusal(), MethodRefusal.HANDLER);
    }

    /** Answers a request whose method the address does not accept. */
    private final class MethodRefusal {

        private static final Method HANDLER =
                ReflectionUtils.findMethod(MethodRefusal.class, "refuse", HttpServletRequest.class, HttpServletResponse.class);

        public void refuse(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setHeader("Allow", String.join(", ", allowedMethods(request)));
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }

    private Set<RequestMappingInfo> candidates(Collection<RequestMappingInfo> infos, String path) {
        Set<RequestMappingInfo> candidates = new LinkedHashSet<>();
        for (RequestMappingInfo info : infos) {
            if (isCandidate(info, path)) {
                candidates.add(info);
            }
        }
        return candidates;
    }

    private boolean isCandidate(RequestMappingInfo info, String path) {
        return !exactAddresses.contains(path) || info.getDirectPaths().contains(path);
    }

    /** The methods a declaration covers; a declared GET also answers HEAD, as Spring does it. */
    private static Set<RequestMethod> methods(RequestMappingInfo info) {
        Set<RequestMethod> declared = info.getMethodsCondition().getMethods();
        if (declared.isEmpty()) {
            return ANY_METHOD;
        }
        Set<RequestMethod> methods = EnumSet.copyOf(declared);
        if (declared.contains(RequestMethod.GET)) {
            methods.add(RequestMethod.HEAD);
        }
        return methods;
    }

    private static void check(Method method, Class<?> handlerType, RequestMapping declared) {
        List<String> mistakes = new ArrayList<>();
        if (MergedAnnotations.from(handlerType).isPresent(RequestMapping.class)) {
            mistakes.add("write the whole address on the method, not a part of it on the class");
        }
        if (declared.path().length == 0) {
            mistakes.add("no address");
        }
        for (String address : declared.path()) {
            if (!address.startsWith("/") || address.startsWith("//")) {
                mistakes.add("the address \"" + address + "\" must start with one slash");
            }
        }
        if (declared.params().length + declared.headers().length + declared.consumes().length
                + declared.produces().length > 0 || !declared.version().isEmpty()) {
            mistakes.add("a page is chosen by address and HTTP method only");
        }
        if (Set.of(declared.method()).contains(RequestMethod.OPTIONS)) {
            mistakes.add("OPTIONS is answered for every address by the page servlet");
        }
        if (!Modifier.isPublic(method.getModifiers()) || Modifier.isStatic(method.getModifiers())) {
            mistakes.add("a handler is a public instance method");
        }
        if (method.getReturnType() != String.class && method.getReturnType() != void.class) {
            mistakes.add("a handler returns the name of an outcome, or nothing");
        }
        for (Annotation annotation : method.getAnnotations()) {
            if (!isUnderstood(annotation.annotationType())) {
                mistakes.add("nothing acts on @" + annotation.annotationType().getSimpleName() + " on a page handler");
            }
        }
        for (Annotation annotation : handlerType.getAnnotations()) {
            if (annotation.annotationType() != PageController.class && annotation.annotationType() != Deprecated.class) {
                mistakes.add("nothing acts on @" + annotation.annotationType().getSimpleName() + " on a page controller");
            }
        }
        for (Class<?> parameter : method.getParameterTypes()) {
            if (parameter != HttpServletRequest.class && parameter != HttpServletResponse.class) {
                mistakes.add("a handler takes the request and the response, not a " + parameter.getSimpleName());
            }
        }
        if (!mistakes.isEmpty()) {
            throw new InvalidPageException(handlerType.getName() + "." + method.getName(), String.join("; ", mistakes));
        }
    }

    /**
     * An annotation nobody reads is worse than none: {@code @PreAuthorize} or {@code @Transactional}
     * would promise something here that does not happen.
     */
    private static boolean isUnderstood(Class<? extends Annotation> type) {
        return type == RequestMapping.class || type.isAnnotationPresent(RequestMapping.class) || type == Outcome.class
                || type == Outcomes.class || type == BarePage.class || type == Deprecated.class;
    }
}
