/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.lang.reflect.Method;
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

import org.apache.commons.lang3.ArrayUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Controller;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.form.FormShape;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Finds the one handler method that declares an address.
 *
 * <p>An address belongs to the method it is written on and to nothing else: not to the class, not
 * to a subclass that inherits the method. A request is told apart by its address and HTTP method
 * only; {@link PageDeclaration} has the rules.</p>
 *
 * @since 2026-12-28
 */
final class PageHandlerMapping extends RequestMappingInfoHandlerMapping {

    private static final Logger LOGGER = LogManager.getLogger(PageHandlerMapping.class);

    /** Every method an address without a declared method accepts. TRACE never reaches a page. */
    private static final Set<RequestMethod> ANY_METHOD =
            Collections.unmodifiableSet(EnumSet.complementOf(EnumSet.of(RequestMethod.TRACE, RequestMethod.OPTIONS)));

    private final RequestMappingInfo.BuilderConfiguration options = new RequestMappingInfo.BuilderConfiguration();
    private final Map<Method, PageRoute> routes =
            new ConcurrentHashMap<>(Map.of(AddressAnswer.HANDLER, PageRoute.of(AddressAnswer.HANDLER)));
    private final Map<RequestMappingInfo, Set<RequestMethod>> accepted = new ConcurrentHashMap<>();
    private final Map<RequestMappingInfo, Province> provinces = new ConcurrentHashMap<>();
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
     * Whether the interceptors look at what the user sent. A refused request is not read at all, and
     * a bare page may have to read the body itself, before anybody asks for a parameter.
     */
    boolean isFormRead(Object handler) {
        Method method = ((HandlerMethod) handler).getMethod();
        return !method.equals(AddressAnswer.HANDLER) && !route(method).bare();
    }

    /**
     * The methods an address accepts, for the {@code Allow} header; empty for an unknown address.
     */
    Set<String> allowedMethods(HttpServletRequest request) {
        String path = initLookupPath(request);
        Set<RequestMethod> allowed = EnumSet.noneOf(RequestMethod.class);
        for (RequestMappingInfo info : candidates(getHandlerMethods().keySet(), path)) {
            if (info.getActivePatternsCondition().getMatchingCondition(request) != null) {
                allowed.addAll(accepted.get(info));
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
        return beanType.isAnnotationPresent(Controller.class) || beanType.isAnnotationPresent(PageController.class);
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
        PageDeclaration.check(method, handlerType, declared);
        routes.put(method, PageRoute.of(method));
        Set<RequestMethod> supported = methods(method, declared);
        // Without a method Spring's condition would let everything through, TRACE as well.
        RequestMethod[] methods = declared.method().length == 0
                ? supported.toArray(RequestMethod[]::new) : declared.method();
        RequestMappingInfo address = RequestMappingInfo.paths(declared.path()).methods(methods)
                .params(declared.params()).options(options).build();
        accepted.put(address, supported);
        OnlyInProvince only = handlerType.getAnnotation(OnlyInProvince.class);
        if (only != null) {
            provinces.put(address, only.value());
        }
        return address;
    }

    @Override
    protected void handlerMethodsInitialized(Map<RequestMappingInfo, HandlerMethod> handlers) {
        Map<String, Map<RequestMethod, HandlerMethod>> claimed = new HashMap<>();
        Set<String> exact = new HashSet<>();
        handlers.forEach((info, handler) -> {
            exact.addAll(info.getDirectPaths());
            for (String address : info.getPatternValues()) {
                Map<RequestMethod, HandlerMethod> owners = claimed.computeIfAbsent(address, unused -> new HashMap<>());
                for (RequestMethod method : accepted.get(info)) {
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
        ServletRequestPathUtils.setParsedRequestPath(PagePath.parse(request), request);
        // Spring looks this up among the addresses as they are declared, which is not in escaped form.
        return PagePath.of(request);
    }

    /**
     * A wildcard answers only for addresses nobody declares. A declared address that does not accept
     * the request's method is a 405, not a visit to the wildcard's handler.
     */
    @Override
    protected RequestMappingInfo getMatchingMapping(RequestMappingInfo info, HttpServletRequest request) {
        // Spring would otherwise match HEAD to every GET and run the handler's access and form checks.
        if (!isCandidate(info, PagePath.of(request))
                || HttpMethod.HEAD.matches(request.getMethod()) && !accepted.get(info).contains(RequestMethod.HEAD)) {
            return null;
        }
        RequestMappingInfo match = super.getMatchingMapping(info, request);
        return match == null || hasRetiredValue(info, request) ? null : match;
    }

    /** Spring looks only at the first value, but an address and its form can each bring one. */
    private static boolean hasRetiredValue(RequestMappingInfo info, HttpServletRequest request) {
        return info.getParamsCondition().getExpressions().stream().anyMatch(retired -> retired.getValue() != null
                && ArrayUtils.contains(request.getParameterValues(retired.getName()), retired.getValue()));
    }

    /**
     * OPTIONS asks what an address accepts, which needs no controller. Spring would create one for a
     * browser that asks before it sends the request of another web site.
     */
    @Override
    protected HandlerMethod getHandlerInternal(HttpServletRequest request) throws Exception {
        return HttpMethod.OPTIONS.matches(request.getMethod())
                ? withoutController(request) : super.getHandlerInternal(request);
    }

    /** No page is open to the scripts of other web sites, so there is no such request to prepare. */
    @Override
    protected HandlerExecutionChain getCorsHandlerExecutionChain(HttpServletRequest request, HandlerExecutionChain chain,
                                                                 CorsConfiguration config) {
        return chain;
    }

    @Override
    protected HandlerMethod handleNoMatch(Set<RequestMappingInfo> infos, String lookupPath, HttpServletRequest request) {
        return withoutController(request);
    }

    /**
     * An address that exists gets a handler even if no controller will run, so that every interceptor
     * has its say before the answer.
     */
    private HandlerMethod withoutController(HttpServletRequest request) {
        return allowedMethods(request).isEmpty() ? null : new HandlerMethod(new AddressAnswer(), AddressAnswer.HANDLER);
    }

    /** Says what the address accepts, or refuses a request that it does not accept. */
    private final class AddressAnswer {

        private static final Method HANDLER = ReflectionUtils.findMethod(AddressAnswer.class, "answer",
                HttpServletRequest.class, HttpServletResponse.class);

        public void answer(HttpServletRequest request, HttpServletResponse response) throws IOException {
            Set<String> allowed = allowedMethods(request);
            if (HttpMethod.OPTIONS.matches(request.getMethod())) {
                response.setHeader("Allow", String.join(", ", allowed) + ", OPTIONS");
            } else if (allowed.contains(request.getMethod())) {
                // Address and method are right, so the request has a parameter that is declared as
                // retired. Going on without it would do something else than the caller meant.
                LOGGER.warn("Refused a request to {} with a parameter the address no longer takes",
                        LogSafe.sanitize(PagePath.of(request)));
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            } else {
                response.setHeader("Allow", String.join(", ", allowed));
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            }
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
        return (!exactAddresses.contains(path) || info.getDirectPaths().contains(path)) && existsHere(info);
    }

    /** An address of another province is a 404 for every HTTP method, before anybody asks for a right. */
    private boolean existsHere(RequestMappingInfo info) {
        Province only = provinces.get(info);
        return only == null || only.isHere();
    }

    /** The same HTTP methods govern dispatch, duplicate declarations and the Allow header. */
    static Set<RequestMethod> methods(Method handler, RequestMapping declared) {
        if (declared.method().length == 0) {
            return ANY_METHOD;
        }
        Set<RequestMethod> methods = EnumSet.copyOf(List.of(declared.method()));
        if (methods.contains(RequestMethod.GET) && !handler.isAnnotationPresent(NoHead.class)) {
            methods.add(RequestMethod.HEAD);
        }
        return Collections.unmodifiableSet(methods);
    }
}
