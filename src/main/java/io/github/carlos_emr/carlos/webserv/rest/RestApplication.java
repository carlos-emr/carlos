/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.utility.xml.CompatibilityJaxbProvider;
import io.github.carlos_emr.carlos.webserv.rest.util.DrugXmlContextResolver;
import io.github.carlos_emr.carlos.webserv.rest.util.RestExceptionMapper;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHandlerExceptionResolver;
import io.github.carlos_emr.carlos.webserv.rest.util.RestResponseFilter;
import io.github.carlos_emr.carlos.webserv.rest.util.RestScalarArgumentResolver;
import io.github.carlos_emr.carlos.webserv.rest.util.RestStreamingHttpMessageConverter;
import io.github.carlos_emr.carlos.webserv.rest.util.SessionFormMapReader;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.MethodParameter;
import org.springframework.core.ResolvableType;
import org.springframework.format.support.DefaultFormattingConversionService;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.server.PathContainer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.accept.ContentNegotiationManager;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ValueConstants;
import org.springframework.web.bind.support.ConfigurableWebBindingInitializer;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.HandlerMethodReturnValueHandler;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.HttpEntityMethodProcessor;
import org.springframework.web.servlet.mvc.method.annotation.HttpHeadersReturnValueHandler;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor;
import org.springframework.web.util.ServletRequestPathUtils;

/** A single, explicitly configured REST surface. Spring owns all resources, advice and providers. */
public record RestApplication(List<?> resources, List<?> providers, List<RestRequestFilter> filters) {

    public static final Map<String, MediaType> MEDIA_TYPES = Map.of(
            "xml", MediaType.APPLICATION_XML, "json", MediaType.APPLICATION_JSON);

    public RestApplication {
        resources = List.copyOf(resources);
        providers = List.copyOf(providers);
        filters = List.copyOf(filters);
        if (resources.isEmpty()) throw new IllegalArgumentException("Missing REST resources");
    }

    /**
     * Compiled runtime surface for one {@link RestApplication}, completely isolated in its own
     * parentless {@link StaticWebApplicationContext}.
     */
    record Surface(
            StaticWebApplicationContext context,
            DispatcherServlet dispatcher,
            RestHandlerExceptionResolver exceptionResolver,
            List<RestResponseFilter> responseFilters,
            List<RestRequestFilter> preDispatchFilters,
            List<HttpMessageConverter<?>> converters,
            RequestMappingHandlerMapping handlerMapping) {
    }

    /**
     * Builds an isolated Spring WebMVC surface containing only this application's explicitly
     * configured resources, converters, filters, and exception mappers.
     *
     * @return Surface the initialized runtime surface
     */
    Surface createSurface() {
        List<Class<?>> targetTypes = resources.stream().map(AopUtils::getTargetClass).toList();

        DrugXmlContextResolver drugXmlResolver = null;
        for (Object provider : providers) {
            if (provider instanceof DrugXmlContextResolver resolver) {
                drugXmlResolver = resolver;
                break;
            }
        }

        List<HttpMessageConverter<?>> converters = new ArrayList<>();
        converters.add(new RestStreamingHttpMessageConverter());
        converters.add(new ByteArrayHttpMessageConverter());
        StringHttpMessageConverter stringConverter = new StringHttpMessageConverter(StandardCharsets.UTF_8) {
            @Override
            protected void addDefaultHeaders(HttpHeaders headers, String body, MediaType type) throws java.io.IOException {
                // The legacy XML string writer used UTF-8 bytes without adding a charset parameter.
                if (MediaType.APPLICATION_XML.equalsTypeAndSubtype(type) && headers.getContentType() == null) {
                    headers.setContentType(type);
                }
                super.addDefaultHeaders(headers, body, type);
            }
        };
        stringConverter.setWriteAcceptCharset(false);
        converters.add(stringConverter);

        List<RestExceptionMapper<?>> mappers = new ArrayList<>();
        List<RestResponseFilter> responseFilters = new ArrayList<>();
        List<RestRequestFilter> preDispatchFilters = new ArrayList<>(filters);
        List<RequestBodyAdvice> requestBodyAdvices = new ArrayList<>();
        boolean hasSessionFormReader = false;

        for (Object provider : providers) {
            if (provider instanceof CompatibilityJaxbProvider jaxb) {
                if (drugXmlResolver != null) {
                    jaxb.setContextResolver(drugXmlResolver);
                }
                jaxb.initialize(targetTypes);
            }
            if (provider instanceof HttpMessageConverter<?> converter) {
                converters.add(converter);
            }
            if (provider instanceof RequestBodyAdvice advice) {
                requestBodyAdvices.add(advice);
                if (provider instanceof SessionFormMapReader) {
                    hasSessionFormReader = true;
                }
            }
            if (provider instanceof RestExceptionMapper<?> mapper) {
                mappers.add(mapper);
            }
            if (provider instanceof RestResponseFilter responseFilter) {
                responseFilters.add(responseFilter);
            }
            if (provider instanceof RestRequestFilter requestFilter) {
                preDispatchFilters.add(requestFilter);
            }
        }

        // Standard form converter fallback (after SessionFormMapReader when present).
        FormHttpMessageConverter formConverter = new FormHttpMessageConverter();
        formConverter.setCharset(StandardCharsets.UTF_8);
        converters.add(formConverter);

        if (!hasSessionFormReader) {
            requestBodyAdvices.add(new EmptyFormMapBodyAdvice());
        }

        List<HttpMessageConverter<?>> immutableConverters = List.copyOf(converters);
        RestHandlerExceptionResolver exceptionResolver = new RestHandlerExceptionResolver(mappers, immutableConverters);

        // Parentless context prevents leaking beans or resolvers from the root Spring context.
        StaticWebApplicationContext webContext = new StaticWebApplicationContext();
        List<String> resourceBeanNames = new ArrayList<>(resources.size());
        for (int i = 0; i < resources.size(); i++) {
            String beanName = "restResource#" + i;
            webContext.getBeanFactory().registerSingleton(beanName, resources.get(i));
            resourceBeanNames.add(beanName);
        }

        // Refresh BEFORE attaching/initializing MVC beans so FrameworkServlet does not attach
        // the root WebApplicationContext as parent (preserving strict surface isolation).
        webContext.refresh();

        // Use the same Accept rules for handler selection and writing the response. In particular,
        // a malformed or incompatible range must not reach a handler that can change data.
        ContentNegotiationManager negotiation = new ContentNegotiationManager(request ->
                RestHandlerExceptionResolver.parseAcceptedMediaTypes(request.getNativeRequest(HttpServletRequest.class)));
        RestRequestMappingHandlerMapping handlerMapping = new RestRequestMappingHandlerMapping(resourceBeanNames);
        handlerMapping.setContentNegotiationManager(negotiation);
        handlerMapping.setApplicationContext(webContext);
        handlerMapping.afterPropertiesSet();
        webContext.getBeanFactory().registerSingleton("restHandlerMapping", handlerMapping);

        RequestMappingHandlerAdapter handlerAdapter = buildHandlerAdapter(immutableConverters, requestBodyAdvices, negotiation);
        handlerAdapter.setApplicationContext(webContext);
        handlerAdapter.afterPropertiesSet();
        webContext.getBeanFactory().registerSingleton("restHandlerAdapter", handlerAdapter);

        webContext.getBeanFactory().registerSingleton("restHandlerExceptionResolver", exceptionResolver);

        DispatcherServlet dispatcher = new RestDispatcherServlet(webContext);
        dispatcher.setDetectAllHandlerMappings(true);
        dispatcher.setDetectAllHandlerAdapters(true);
        dispatcher.setDetectAllHandlerExceptionResolvers(true);
        dispatcher.setDetectAllViewResolvers(false);
        dispatcher.setDispatchOptionsRequest(true);
        dispatcher.setPublishContext(false);
        dispatcher.setPublishEvents(false);

        return new Surface(
                webContext,
                dispatcher,
                exceptionResolver,
                List.copyOf(responseFilters),
                List.copyOf(preDispatchFilters),
                immutableConverters,
                handlerMapping);
    }

    /**
     * Returns the declared {@code produces} media types in source declaration order for a mapped
     * handler method, matching JAX-RS {@code @Produces} tie-break priority when a client sends
     * {@code Accept: *&#47;*} or omits {@code Accept}.
     */
    static List<MediaType> declaredProducesFor(Method method, Class<?> handlerType) {
        org.springframework.web.bind.annotation.RequestMapping methodMapping =
                org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                        method, org.springframework.web.bind.annotation.RequestMapping.class);
        String[] raw = methodMapping != null && methodMapping.produces().length > 0
                ? methodMapping.produces() : null;
        if (raw == null && handlerType != null) {
            org.springframework.web.bind.annotation.RequestMapping typeMapping =
                    org.springframework.core.annotation.AnnotatedElementUtils.findMergedAnnotation(
                            handlerType, org.springframework.web.bind.annotation.RequestMapping.class);
            if (typeMapping != null && typeMapping.produces().length > 0) {
                raw = typeMapping.produces();
            }
        }
        if (raw == null) {
            return List.of();
        }
        List<MediaType> ordered = new ArrayList<>(raw.length);
        for (String entry : raw) {
            if (StringUtils.hasText(entry) && !entry.startsWith("!")) {
                ordered.add(MediaType.parseMediaType(entry));
            }
        }
        return List.copyOf(ordered);
    }

    private static RequestMappingHandlerAdapter buildHandlerAdapter(
            List<HttpMessageConverter<?>> converters,
            List<RequestBodyAdvice> requestBodyAdvices, ContentNegotiationManager negotiation) {
        RequestMappingHandlerAdapter adapter = new RestRequestMappingHandlerAdapter();
        adapter.setMessageConverters(converters);
        adapter.setRequestBodyAdvice(requestBodyAdvices);

        DefaultFormattingConversionService conversionService = new DefaultFormattingConversionService();
        // Do not split comma-containing single query values into multiple list elements.
        conversionService.removeConvertible(String.class, Collection.class);
        ConfigurableWebBindingInitializer bindingInitializer = new ConfigurableWebBindingInitializer();
        bindingInitializer.setConversionService(conversionService);
        adapter.setWebBindingInitializer(bindingInitializer);

        List<Object> bodyAdvice = List.copyOf(requestBodyAdvices);
        HttpEntityMethodProcessor entityProcessor = new HttpEntityMethodProcessor(converters, negotiation, bodyAdvice);
        RequestResponseBodyMethodProcessor bodyProcessor =
                new RequestResponseBodyMethodProcessor(converters, negotiation, bodyAdvice);

        adapter.setReturnValueHandlers(List.of(
                new RestHttpEntityReturnValueHandler(entityProcessor),
                new RestOptionsReturnValueHandler(),
                new RestResponseBodyReturnValueHandler(bodyProcessor)));
        return adapter;
    }

    /** Give REST parameter binding precedence over Spring’s default query and path resolvers. */
    private static final class RestRequestMappingHandlerAdapter extends RequestMappingHandlerAdapter {
        @Override
        public void afterPropertiesSet() {
            super.afterPropertiesSet();
            var current = Objects.requireNonNull(getArgumentResolvers(), "Missing Spring argument resolvers");
            List<HandlerMethodArgumentResolver> reordered = new ArrayList<>(current.size() + 2);
            reordered.add(new RestScalarArgumentResolver());
            reordered.add(new RestListQueryParamArgumentResolver());
            reordered.addAll(current);
            setArgumentResolvers(reordered);
        }
    }

    /** DispatcherServlet that never calls response.sendError(404) on unmapped paths or overwrites 404 on OPTIONS. */
    private static final class RestDispatcherServlet extends DispatcherServlet {
        private static final long serialVersionUID = 1L;

        private RestDispatcherServlet(StaticWebApplicationContext context) {
            super(context);
        }

        // RestServlet delegates all requests (including OPTIONS) into this internal DispatcherServlet,
        // and the outer ResponseSanitizationFilter handles ServletException/IOException consistently
        // across all HTTP methods (matching MetroSoapServlet).
        @SuppressWarnings("java:S1989")
        @Override
        protected void doOptions(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, java.io.IOException {
            processRequest(request, response);
        }

        @Override
        protected void noHandlerFound(HttpServletRequest request, HttpServletResponse response) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    /**
     * HandlerMapping restricted strictly to this surface's registered resource beans, matching
     * JAX-RS {@code @Consumes} semantics (absent Content-Type matches any consumes; present
     * Content-Type is enforced strictly even on HEAD or empty writes), declared {@code @Produces}
     * priority order, and deterministic tie-breaking.
     */
    private static final class RestRequestMappingHandlerMapping extends RequestMappingHandlerMapping {
        private final List<String> resourceBeanNames;
        private final Map<String, Set<RequestMappingInfo>> literalRoutes = new HashMap<>();
        private final Map<Method, List<MediaType>> declaredProduces = new java.util.concurrent.ConcurrentHashMap<>();

        private RestRequestMappingHandlerMapping(List<String> resourceBeanNames) {
            this.resourceBeanNames = List.copyOf(resourceBeanNames);
        }

        @Override
        protected void initHandlerMethods() {
            for (String beanName : resourceBeanNames) {
                detectHandlerMethods(beanName);
            }
            // Spring has resolved the bean type for each registered method, including proxies.
            Map<RequestMappingInfo, HandlerMethod> methods = getHandlerMethods();
            methods.forEach((mapping, handler) -> {
                for (String path : mapping.getDirectPaths()) {
                    literalRoutes.computeIfAbsent(path, _ -> new LinkedHashSet<>()).add(mapping);
                }
                // Enforce a supplied Content-Type on HEAD and bodyless writes as well.
                mapping.getConsumesCondition().setBodyRequired(true);
                List<MediaType> declared = declaredProducesFor(handler.getMethod(), handler.getBeanType());
                if (!declared.isEmpty()) {
                    declaredProduces.put(handler.getMethod(), declared);
                }
            });
            handlerMethodsInitialized(methods);
        }

        @Override
        protected HandlerMethod lookupHandlerMethod(String lookupPath, HttpServletRequest request) throws Exception {
            HandlerMethod handlerMethod = lookupRoute(lookupPath, request);
            if (handlerMethod != null) {
                List<MediaType> declared = declaredProduces.get(handlerMethod.getMethod());
                // Spring skips negotiation for mappings without a produces condition.
                if (declared == null && RestHandlerExceptionResolver.parseAcceptedMediaTypes(request).isEmpty()) {
                    throw new ServletRequestBindingException("Malformed Accept header");
                }
                // Spring removes its own producible types before resolving a handler exception.
                request.setAttribute(RestHandlerExceptionResolver.MATCHED_MEDIA_TYPES, declared);
                if (declared != null && declared.size() > 1) {
                    @SuppressWarnings("unchecked")
                    Set<MediaType> current = (Set<MediaType>) request.getAttribute(
                            org.springframework.web.servlet.HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE);
                    if (current != null && current.size() > 1) {
                        Set<MediaType> ordered = new LinkedHashSet<>();
                        for (MediaType mt : declared) {
                            if (current.contains(mt)) {
                                ordered.add(mt);
                            }
                        }
                        ordered.addAll(current);
                        request.setAttribute(
                                org.springframework.web.servlet.HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE,
                                ordered);
                    }
                }
            }
            return handlerMethod;
        }

        // Jersey tries templates for another verb, but a literal handler's media mismatch
        // is final. For example, /provider/me.xml must not look up a provider named "me".
        private HandlerMethod lookupRoute(String path, HttpServletRequest request) throws Exception {
            Set<RequestMappingInfo> literal = literalRoutes.get(path);
            if (literal != null && literal.stream().noneMatch(info -> getMatchingMapping(info, request) != null)) {
                try {
                    // Also limits OPTIONS and the 405 Allow header to the literal resource.
                    return handleNoMatch(literal, path, request);
                } catch (HttpRequestMethodNotSupportedException literalMismatch) {
                    try {
                        return super.lookupHandlerMethod(path, request);
                    } catch (HttpRequestMethodNotSupportedException noTemplate) {
                        throw literalMismatch;
                    }
                }
            }
            return super.lookupHandlerMethod(path, request);
        }

        @Override
        protected RequestMappingInfo getMatchingMapping(RequestMappingInfo info, HttpServletRequest request) {
            if (RestScalarArgumentResolver.missingContentType(request) && !info.getConsumesCondition().isEmpty()) {
                info = info.mutate().consumes(new String[0]).build();
            }
            RequestMappingInfo match = super.getMatchingMapping(info, request);
            if (match != null) {
                String path = ServletRequestPathUtils.getCachedPathValue(request);
                if (path.indexOf('%') >= 0 && !matchesRawPath(match, rawPath(path))) {
                    return null;
                }
            }
            return match;
        }

        // Jersey matches literal segments before decoding variables. Only check the raw shape
        // here, leaving extraction and decoding of path variables to Spring.
        private static PathContainer rawPath(String path) {
            return PathContainer.parsePath(path, PathContainer.Options.create('/', false));
        }

        private static boolean matchesRawPath(RequestMappingInfo info, PathContainer path) {
            return info.getPathPatternsCondition().getPatterns().stream().anyMatch(pattern -> pattern.matches(path));
        }

        @Override
        protected HandlerMethod handleNoMatch(Set<RequestMappingInfo> infos, String lookupPath,
                                              HttpServletRequest request) throws ServletException {
            // Apply the same constraint to partial matches used for OPTIONS and protocol errors.
            if (lookupPath.indexOf('%') >= 0) {
                PathContainer path = rawPath(lookupPath);
                infos = infos.stream().filter(info -> matchesRawPath(info, path))
                        .collect(Collectors.toCollection(LinkedHashSet::new));
            }
            if (RestScalarArgumentResolver.missingContentType(request)) {
                Set<RequestMappingInfo> withoutConsumes = infos.stream()
                        .map(info -> info.getConsumesCondition().isEmpty()
                                ? info
                                : info.mutate().consumes(new String[0]).build())
                        .collect(Collectors.toCollection(LinkedHashSet::new));
                return super.handleNoMatch(withoutConsumes, lookupPath, request);
            }
            return super.handleNoMatch(infos, lookupPath, request);
        }

        @Override
        protected Comparator<RequestMappingInfo> getMappingComparator(HttpServletRequest request) {
            Comparator<RequestMappingInfo> delegate = super.getMappingComparator(request);
            return (info1, info2) -> {
                int cmp = delegate.compare(info1, info2);
                if (cmp != 0) {
                    return cmp;
                }
                String p1 = firstProducible(info1);
                String p2 = firstProducible(info2);
                if (p1 != null && p2 != null) {
                    return p1.compareTo(p2);
                }
                return 0;
            };
        }

        private static String firstProducible(RequestMappingInfo info) {
            Set<MediaType> producible = info.getProducesCondition().getProducibleMediaTypes();
            return producible.isEmpty() ? null : producible.iterator().next().toString();
        }
    }

    /**
     * Resolves {@code @RequestParam List<String>} parameters without splitting values on commas and
     * returning an empty list (never {@code null}) when the parameter is omitted, matching JAX-RS
     * {@code @QueryParam List<String>}.
     */
    private static final class RestListQueryParamArgumentResolver implements HandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            if (!parameter.hasParameterAnnotation(RequestParam.class)) {
                return false;
            }
            if (!List.class.isAssignableFrom(parameter.getParameterType())) {
                return false;
            }
            Class<?> elementType = ResolvableType.forMethodParameter(parameter).as(List.class).getGeneric(0).resolve();
            return elementType == null || elementType == String.class || elementType == Object.class;
        }

        @Override
        public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                      NativeWebRequest webRequest, WebDataBinderFactory binderFactory)
                throws Exception {
            // supportsParameter guarantees @RequestParam. Share the same alias and
            // inferred-name resolution used for scalar query parameters.
            RequestParam annotation = Objects.requireNonNull(parameter.getParameterAnnotation(RequestParam.class));
            String name = RestScalarArgumentResolver.name(annotation.value(), annotation.name(), parameter);
            String[] values = webRequest.getParameterValues(name);
            if (values == null) {
                if (!ValueConstants.DEFAULT_NONE.equals(annotation.defaultValue())) {
                    return new ArrayList<>(List.of(annotation.defaultValue()));
                }
                if (annotation.required()) {
                    throw new MissingServletRequestParameterException(name, "List<String>");
                }
                return new ArrayList<String>();
            }
            return new ArrayList<>(Arrays.asList(values));
        }
    }

    /** Spring synthesizes a headers-only handler for OPTIONS on a known path. */
    private static final class RestOptionsReturnValueHandler extends HttpHeadersReturnValueHandler {
        @Override
        public void handleReturnValue(Object value, MethodParameter returnType,
                                      ModelAndViewContainer container, NativeWebRequest webRequest) throws Exception {
            HttpServletRequest request = Objects.requireNonNull(webRequest.getNativeRequest(HttpServletRequest.class));
            if (!(value instanceof HttpHeaders headers) || !HttpMethod.OPTIONS.matches(request.getMethod())) {
                super.handleReturnValue(value, returnType, container, webRequest);
                return;
            }
            HttpServletResponse response = Objects.requireNonNull(webRequest.getNativeResponse(HttpServletResponse.class));
            container.setRequestHandled(true);
            MediaType preferred = RestHandlerExceptionResolver.parseAcceptedMediaTypes(request).getFirst();
            String allow = RestHandlerExceptionResolver.allowHeader(headers.getAllow());
            response.setHeader(HttpHeaders.ALLOW, allow);
            if (preferred.isCompatibleWith(MediaType.TEXT_PLAIN)) {
                byte[] body = allow.replace(",", ", ").getBytes(StandardCharsets.US_ASCII);
                response.setContentType(MediaType.TEXT_PLAIN_VALUE);
                response.setContentLength(body.length);
                response.getOutputStream().write(body);
            } else {
                // The legacy generic OPTIONS handler returns the preferred type and no entity.
                response.setContentType(preferred.toString());
                response.setContentLength(0);
            }
        }
    }

    /** Preserves JAX-RS 204 No Content semantics when a ResponseEntity-returning handler returns null. */
    private static final class RestHttpEntityReturnValueHandler implements HandlerMethodReturnValueHandler {
        private final HttpEntityMethodProcessor delegate;

        private RestHttpEntityReturnValueHandler(HttpEntityMethodProcessor delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean supportsReturnType(MethodParameter returnType) {
            return HttpEntity.class.isAssignableFrom(returnType.getParameterType());
        }

        @Override
        public void handleReturnValue(Object returnValue, MethodParameter returnType,
                                      ModelAndViewContainer mavContainer, NativeWebRequest webRequest)
                throws Exception {
            if (returnValue == null) {
                mavContainer.setRequestHandled(true);
                setNoContentIfUnwritten(webRequest);
                return;
            }
            delegate.handleReturnValue(returnValue, returnType, mavContainer, webRequest);
        }
    }

    /**
     * Treats every non-{@link HttpEntity} return value on a registered REST resource as a message-body
     * response (even on proxies/mocks without {@code @ResponseBody}) and writes {@code 204 No Content}
     * on {@code void} or {@code null} returns unless the response was already written (e.g. JSP forward).
     */
    private static final class RestResponseBodyReturnValueHandler implements HandlerMethodReturnValueHandler {
        private final RequestResponseBodyMethodProcessor delegate;

        private RestResponseBodyReturnValueHandler(RequestResponseBodyMethodProcessor delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean supportsReturnType(MethodParameter returnType) {
            return !HttpEntity.class.isAssignableFrom(returnType.getParameterType());
        }

        @Override
        public void handleReturnValue(Object returnValue, MethodParameter returnType,
                                      ModelAndViewContainer mavContainer, NativeWebRequest webRequest)
                throws Exception {
            if (returnValue == null) {
                mavContainer.setRequestHandled(true);
                setNoContentIfUnwritten(webRequest);
                return;
            }
            delegate.handleReturnValue(returnValue, returnType, mavContainer, webRequest);
        }
    }

    /** Returns an empty {@link MultiValueMap} instead of {@code null} on empty form POST bodies. */
    private static final class EmptyFormMapBodyAdvice extends RequestBodyAdviceAdapter {
        @Override
        public boolean supports(MethodParameter methodParameter, Type targetType,
                                Class<? extends HttpMessageConverter<?>> converterType) {
            return MultiValueMap.class.isAssignableFrom(methodParameter.getParameterType());
        }

        @Override
        public Object handleEmptyBody(Object body, HttpInputMessage inputMessage, MethodParameter parameter,
                                      Type targetType, Class<? extends HttpMessageConverter<?>> converterType) {
            MediaType contentType = inputMessage.getHeaders().getContentType();
            if (contentType != null && !MediaType.APPLICATION_FORM_URLENCODED.isCompatibleWith(contentType)) {
                return body;
            }
            return new LinkedMultiValueMap<String, String>();
        }
    }

    private static void setNoContentIfUnwritten(NativeWebRequest webRequest) {
        if (RestServlet.isResponseWritten()) {
            return;
        }
        HttpServletResponse response = webRequest.getNativeResponse(HttpServletResponse.class);
        if (response != null && !response.isCommitted() && response.getStatus() == HttpServletResponse.SC_OK) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        }
    }
}
