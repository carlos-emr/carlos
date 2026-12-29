/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import io.github.carlos_emr.carlos.app.mvc.form.FormDataBinderFactory;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.BeanUtils;
import org.springframework.context.MessageSource;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.util.StringUtils;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.annotation.ModelFactory;
import org.springframework.web.method.annotation.RequestParamMethodArgumentResolver;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What a test of a page controller needs that calls it without the servlet: the arguments a handler takes besides
 * the request and the response, and a request made the current page request. End the latter with {@link #clear()}.
 *
 * @since 2026-12-29
 */
public final class PageRequests {

    private static final MessageSource KEYS = new Keys();

    private PageRequests() {
    }

    /** What a handler says is added to this, in English. Read it when the handler has returned. */
    public static PageMessages messages() {
        return new PageMessages(PageTexts.TEXTS, Locale.ENGLISH);
    }

    /** The same in another language. */
    public static PageMessages messages(Locale language) {
        return new PageMessages(PageTexts.TEXTS, language);
    }

    /** Messages that show their keys instead of the texts: {@code key}, or {@code key:first,second} with values. */
    public static PageMessages messageKeys() {
        return new PageMessages(KEYS, Locale.ENGLISH);
    }

    /** What a handler gets beside a form whose values could all be read. */
    public static BindingResult noProblems() {
        return new BeanPropertyBindingResult(new Object(), "form");
    }

    /** Replaces both. Like the page servlet, this makes the request known to Spring as well. */
    public static void open(HttpServletRequest request, HttpServletResponse response) {
        clear();
        PageRequestContext.open(request, response, contextOf(request));
        if (request != null) {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
        }
    }

    /** Replaces the request and keeps the response. */
    public static void request(HttpServletRequest request) {
        PageRequestContext page = PageRequestContext.current();
        open(request, page == null ? null : page.response());
    }

    /** Replaces the response and keeps the request. */
    public static void response(HttpServletResponse response) {
        PageRequestContext page = PageRequestContext.current();
        open(page == null ? null : page.request(), response);
    }

    /** Leaves the thread without a page request. */
    public static void clear() {
        for (PageRequestContext page = PageRequestContext.current(); page != null; page = PageRequestContext.current()) {
            page.close();
        }
        RequestContextHolder.resetRequestAttributes();
    }

    /**
     * Calls a handler of a controller with what it takes. What the handler hands to its page (the model with the
     * messages and the form) is found in the attributes of the request afterwards, as the page finds it.
     *
     * @param handler the name of the method, usually {@code execute}
     * @param more    messages, a form and the like that the test fills or reads; the handler gets an empty one of
     *                its own for what is not here, single values from the parameters of the request, and the user
     *                of its session
     * @return the outcome
     */
    public static String call(Object controller, String handler, HttpServletRequest request,
                              HttpServletResponse response, Object... more) throws Exception {
        Method method = handler(controller.getClass(), handler);
        ExtendedModelMap model = Arrays.stream(more).filter(ExtendedModelMap.class::isInstance)
                .map(ExtendedModelMap.class::cast).findFirst().orElseGet(ExtendedModelMap::new);
        Object[] arguments = new Object[method.getParameterCount()];
        for (int i = 0; i < arguments.length; i++) {
            Parameter taken = method.getParameters()[i];
            Class<?> type = taken.getType();
            arguments[i] = type == HttpServletRequest.class ? request : type == HttpServletResponse.class ? response
                    : type == Model.class ? model
                    : isValue(taken, more) ? value(request, method, i)
                    : Arrays.stream(more).filter(type::isInstance).findFirst()
                            .orElseGet(() -> type == LoggedInInfo.class ? LoggedInInfo.getLoggedInInfoFromSession(request)
                                    : empty(taken));
            if (arguments[i] instanceof PageMessages messages) {
                messages.publish(model);
            } else if (taken.isAnnotationPresent(ModelAttribute.class)) {
                model.addAttribute(ModelFactory.getNameForParameter(new MethodParameter(method, i)), arguments[i]);
            }
        }
        String outcome;
        try {
            outcome = (String) method.invoke(controller, arguments);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error error) {
                throw error;
            }
            throw (Exception) failure.getCause();
        }
        if (outcome != null && !outcome.equals(PageSupport.NONE)) {
            model.forEach(request::setAttribute);
        }
        return outcome;
    }

    /** Whether the request has it. A method that several handlers share takes a value without the annotation. */
    private static boolean isValue(Parameter taken, Object... more) {
        return taken.isAnnotationPresent(RequestParam.class)
                || BeanUtils.isSimpleProperty(taken.getType()) && Arrays.stream(more).noneMatch(taken.getType()::isInstance);
    }

    /** A single value, read from the parameters of the request as the page servlet does it. */
    public static Object value(HttpServletRequest request, Method method, int i) throws Exception {
        MethodParameter taken = new MethodParameter(method, i);
        taken.initParameterNameDiscovery(new DefaultParameterNameDiscoverer());
        return new RequestParamMethodArgumentResolver(null, false).resolveArgument(taken, null,
                new ServletWebRequest(request), new FormDataBinderFactory(List.of()));
    }

    private static Object empty(Parameter taken) {
        Class<?> type = taken.getType();
        if (type == PageMessages.class) {
            return messages();
        }
        if (type == BindingResult.class) {
            return noProblems();
        }
        if (taken.isAnnotationPresent(ModelAttribute.class) || isForm(type)) {
            return type.isRecord() ? Forms.of(type.asSubclass(Record.class), Map.of()) : BeanUtils.instantiateClass(type);
        }
        throw new IllegalArgumentException("The test has to give the " + type.getSimpleName());
    }

    /** Also a method that several handlers share takes the form, without the annotation of a handler. */
    private static boolean isForm(Class<?> type) {
        return type.getName().startsWith("io.github.carlos_emr.") && type.getSimpleName().endsWith("Form")
                && !Modifier.isAbstract(type.getModifiers());
    }

    /**
     * Answers a request as the page servlet does: refuses an HTTP method that the handler does not declare, asks for
     * the right that it declares, and then calls it. A request that names no HTTP method, as a new mock request does,
     * is one whose test does not care: it is let through.
     *
     * @param handler the name of the handler method, usually {@code execute}
     * @param rights  who has which right, for example a mock
     * @param more    as in {@link #call}
     * @return the outcome; {@link PageSupport#NONE} if the HTTP method was refused
     * @throws SecurityException if the user may not use the address
     */
    public static String answer(Object controller, String handler, SecurityInfoManager rights,
                                HttpServletRequest request, HttpServletResponse response, Object... more)
            throws Exception {
        if (StringUtils.hasLength(request.getMethod())
                && !DeclaredMethods.of(DeclaredRights.typeOf(controller), handler).contains(request.getMethod())) {
            DeclaredMethods.refuse(controller, handler, request, response);
            return PageSupport.NONE;
        }
        DeclaredRights.check(controller, handler, rights, request);
        return call(controller, handler, request, response, more);
    }

    /**
     * The same for a controller with one handler, or with several that declare the same right and the same HTTP
     * methods: for a test that asks one thing of many controllers.
     */
    public static String answer(Object controller, SecurityInfoManager rights, HttpServletRequest request,
                                HttpServletResponse response, Object... more) throws Exception {
        String handler = DeclaredRights.anyHandler(DeclaredRights.typeOf(controller)).getName();
        return answer(controller, handler, rights, request, response, more);
    }

    /** Whether the page servlet can call this method: it has an address. */
    public static boolean isHandler(Object controller, String name) {
        return Arrays.stream(DeclaredRights.typeOf(controller).getMethods())
                .anyMatch(method -> method.getName().equals(name)
                        && AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class));
    }

    /** The only public method of this name. */
    public static Method handler(Class<?> controller, String name) {
        List<Method> found = Arrays.stream(controller.getMethods())
                .filter(method -> method.getName().equals(name) && !method.isBridge()).toList();
        if (found.size() != 1) {
            throw new AssertionError(found.size() + " methods " + name + " in " + controller.getName());
        }
        return found.getFirst();
    }

    private static ServletContext contextOf(HttpServletRequest request) {
        return request == null ? null : request.getServletContext();
    }

    private static final class Keys implements MessageSource {

        @Override
        public String getMessage(String key, Object[] values, String otherwise, Locale language) {
            return getMessage(key, values, language);
        }

        @Override
        public String getMessage(String key, Object[] values, Locale language) {
            return values == null || values.length == 0 ? key
                    : key + ":" + Arrays.stream(values).map(String::valueOf).collect(Collectors.joining(","));
        }

        @Override
        public String getMessage(MessageSourceResolvable message, Locale language) {
            String[] keys = message.getCodes();
            return keys == null || keys.length == 0 ? message.getDefaultMessage()
                    : getMessage(keys[keys.length - 1], message.getArguments(), language);
        }
    }
}
