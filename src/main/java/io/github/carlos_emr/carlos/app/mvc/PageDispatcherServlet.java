/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.context.ApplicationContext;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.view.UrlBasedViewResolver;

import io.github.carlos_emr.carlos.app.mvc.upload.MultipartRequest;
import io.github.carlos_emr.carlos.utility.ClientAbort;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Answers every address that is not a file, a web service or another servlet, with the
 * {@link PageController}s of the application. The package documentation follows a request through it.
 *
 * <p>It is Spring's servlet with everything taken out that would work without being declared: no
 * default strategies, no view names, no model, no flash attributes. What Spring does with a failure
 * is replaced as well, because it empties the response first, and inside an include that would erase
 * part of the page around it.</p>
 *
 * @since 2026-12-28
 */
public final class PageDispatcherServlet extends DispatcherServlet {

    /** The name of this servlet in {@code web.xml}. */
    public static final String NAME = "pages";

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = LogManager.getLogger(PageDispatcherServlet.class);

    /** What a controller has announced about its file. None of it is true of an error page. */
    private static final List<String> FILE_HEADERS = List.of("Accept-Ranges", "Content-Disposition",
            "Content-Encoding", "Content-Length", "Content-Range", "ETag", "Last-Modified");

    private transient PageHandlerMapping mapping;
    private transient PageExceptionResolver failures;
    private transient LocaleResolver languages;

    /** For {@code web.xml}; the controllers come from the {@link PageContextListener}. */
    public PageDispatcherServlet() {
        setContextAttribute(PageContextListener.CONTEXT_ATTRIBUTE);
        setPublishContext(false);
        // The event would carry the address, the session id and the user's name.
        setPublishEvents(false);
        setCleanupAfterInclude(false);
        setDetectAllHandlerMappings(false);
        setDetectAllHandlerAdapters(false);
        setDetectAllHandlerExceptionResolvers(false);
        setDetectAllViewResolvers(false);
    }

    /** Sets the fields once, before the first request. */
    @Override
    public void init(ServletConfig config) throws ServletException {
        super.init(config);
        WebApplicationContext pages = Objects.requireNonNull(getWebApplicationContext(), "No context for the pages");
        mapping = pages.getBean(HANDLER_MAPPING_BEAN_NAME, PageHandlerMapping.class);
        failures = pages.getBean(HANDLER_EXCEPTION_RESOLVER_BEAN_NAME, PageExceptionResolver.class);
        languages = pages.getBean(LOCALE_RESOLVER_BEAN_NAME, LocaleResolver.class);
    }

    /** A missing bean stops the start. Spring would put its own default in its place without a word. */
    @Override
    protected <T> List<T> getDefaultStrategies(ApplicationContext context, Class<T> strategy) {
        throw new IllegalStateException("No " + strategy.getSimpleName() + " is configured for pages");
    }

    @Override
    @SuppressWarnings("java:S1989") // The container answers what the error pages of this servlet could not.
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        if (MultipartRequest.isNeededFor(request)) {
            try (MultipartRequest form = MultipartRequest.around(request)) {
                processRequest(form, response);
            }
        } else {
            processRequest(request, response);
        }
    }

    /**
     * The thread keeps the language of the server, as in a web service or a job. Code that all of them share finds
     * it in Spring's {@code LocaleContextHolder}, and some of it writes texts into the record and sends them to
     * others: the age of a patient, for example. That must not depend on the browser of the user. What a page
     * shows takes the language of the user from the request.
     */
    @Override
    protected LocaleContext buildLocaleContext(HttpServletRequest request) {
        return null;
    }

    @Override
    protected void doService(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String utf8 = StandardCharsets.UTF_8.name();
        if (!Strings.CI.equals(utf8, request.getCharacterEncoding())) {
            request.setCharacterEncoding(utf8);
        }
        // Before the language: the container picks a character set for a language if none is set.
        response.setCharacterEncoding(utf8);
        // The user's own choice, if there is one; the request can still bring another.
        response.setLocale(languages.resolveLocale(request));
        boolean included = PagePath.isIncluded(request);
        HttpServletResponse answer = included ? new IncludedResponse(request, response) : response;
        Map<String, Object> outerValues = included ? PageAttributes.remember(request) : Map.of();
        try (PageRequestContext _ = PageRequestContext.open(request, answer, getServletContext())) {
            super.doService(request, answer);
        } finally {
            if (included) {
                PageAttributes.restore(request, outerValues);
            }
        }
    }

    @Override
    protected HandlerExecutionChain getHandler(HttpServletRequest request) throws Exception {
        HandlerExecutionChain chain = super.getHandler(request);
        if (chain != null) {
            PageRequestContext.current().handler((HandlerMethod) chain.getHandler());
        }
        return chain;
    }

    @Override
    protected void noHandlerFound(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getDispatcherType() != jakarta.servlet.DispatcherType.REQUEST) {
            // An address in our own code or pages, not one a user can mistype.
            LOGGER.warn("A {} leads to {}, which no controller answers", request.getDispatcherType(),
                    LogSafe.sanitize(PagePath.of(request)));
        }
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    /** Shows the outcome. A page that fails gets the same answer as a controller that fails. */
    @Override
    protected void render(ModelAndView answer, HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        HandlerMethod handler = PageRequestContext.current().handler();
        try {
            show(answer, handler, request, response);
        } catch (Exception failure) {
            answerFailure(request, response, handler, failure);
        }
    }

    private void show(ModelAndView answer, HandlerMethod handler, HttpServletRequest request,
                      HttpServletResponse response) throws Exception {
        View view = answer.getView();
        if (view == null) {
            view = Objects.requireNonNull(resolveViewName(answer.getViewName(), answer.getModel(),
                    languages.resolveLocale(request), request), "No view for the answer");
        } else if (handler != null && view instanceof OutcomeView outcome && outcome.handsOver()) {
            PageAttributes.publish(handler.getBean(), request);
        }
        PageAttributes.expose(answer.getModel(), request);
        if (PagePath.isIncluded(request)) {
            renderIncluded(view, answer.getModel(), request, response);
        } else {
            view.render(answer.getModel(), request, response);
        }
    }

    /** The page around an include finds its own values again, whatever the included handler called its own. */
    private static void renderIncluded(View view, Map<String, Object> model, HttpServletRequest request,
                                       HttpServletResponse response) throws Exception {
        Map<String, Object> outerValues = new HashMap<>();
        model.keySet().forEach(name -> outerValues.put(name, request.getAttribute(name)));
        try {
            view.render(model, request, response);
        } finally {
            outerValues.forEach(request::setAttribute);
        }
    }

    /** Called by Spring when an interceptor or a controller fails. */
    @Override
    protected ModelAndView processHandlerException(HttpServletRequest request, HttpServletResponse response,
                                                   Object handler, Exception failure) throws Exception {
        boolean bare = handler instanceof HandlerMethod method && mapping.route(method.getMethod()).bare();
        if (!bare) {
            BrowserPolicyInterceptor.reportOnly(request, response);
        }
        if (failure instanceof RefusedInputException refused) {
            return new ModelAndView(refused.answer());
        }
        answerFailure(request, response, handler, failure);
        return null;
    }

    private void answerFailure(HttpServletRequest request, HttpServletResponse response, Object handler,
                               Exception failure) throws Exception {
        if (ClientAbort.isClientAbort(failure) || ExceptionUtils.indexOfType(failure, CutOffException.class) >= 0) {
            // The connection is closed or about to be. Nobody reads an answer; the outermost filter takes note.
            throw failure;
        }
        boolean included = PagePath.isIncluded(request);
        // Before anybody answers: a refusal or a redirect must not carry what was meant for a file either.
        boolean fresh = included || startOver(response);
        HttpServletResponse target = fresh ? response : new SentResponse(response);
        ModelAndView answer = Objects.requireNonNull(failures.resolveException(request, target, handler, failure),
                "No answer to a failure");
        if (!fresh && (answer.isEmpty() ? !isWhole(response) : !isHtml(response))) {
            // Half an answer is on its way. Without a word, or with an error page at the end of a file, it would look
            // complete; leaving with an exception makes the container cut the connection.
            throw new CutOffException();
        }
        if (answer.isEmpty()) {
            return;
        }
        if (fresh && !included && isPage(answer) && isStreamOpen(response)) {
            // No page can be written any more. The container can, because it starts from scratch.
            sendError(response);
            return;
        }
        // The values of the controller belong on the page it declares for its failures, not on a general one.
        boolean isOwnPage = handler instanceof HandlerMethod method
                && mapping.route(method.getMethod()).failurePage() == answer.getView();
        try {
            show(answer, isOwnPage ? (HandlerMethod) handler : null, request, target);
        } catch (Exception second) {
            if (ClientAbort.isClientAbort(second)) {
                throw second;
            }
            LOGGER.error("The error page failed as well: {}", second.getClass().getName());
            if (!included && !target.isCommitted()) {
                sendError(response);
            }
        }
    }

    /**
     * Discards what a failed controller has written and announced.
     *
     * @return false when a part of the answer has already left
     */
    private static boolean startOver(HttpServletResponse response) {
        if (response.isCommitted()) {
            return false;
        }
        try {
            response.resetBuffer();
        } catch (IllegalStateException sent) {
            // The filter that holds text back for inspection lets go of a long one without saying so.
            return false;
        }
        FILE_HEADERS.forEach(header -> response.setHeader(header, null));
        return true;
    }

    /**
     * Whether what has left is a redirect or an error, to which nothing is missing. The status is enough to tell: an
     * answer that begins with the status of an error does not leave in part. {@code ResponseSanitizationFilter} holds
     * it back, and sends a short page of its own instead if it becomes too long. A handler must therefore set such a
     * status before it opens the stream. If it does so afterwards and fails later, its cut answer looks complete.
     */
    private static boolean isWhole(HttpServletResponse response) {
        return response.getStatus() >= HttpServletResponse.SC_MULTIPLE_CHOICES;
    }

    /** Whether the controller has opened the stream for its file. A page needs the writer, and only one is given. */
    private static boolean isStreamOpen(HttpServletResponse response) throws IOException {
        response.setContentType("text/html;charset=UTF-8");
        try {
            response.getWriter();
            return false;
        } catch (IllegalStateException open) {
            return true;
        }
    }

    /** Whether a page belongs to the answer, and not only a status or an address for the browser. */
    private static boolean isPage(ModelAndView answer) {
        return answer.getView() instanceof OutcomeView outcome ? outcome.handsOver()
                : !String.valueOf(answer.getViewName()).startsWith(UrlBasedViewResolver.REDIRECT_URL_PREFIX);
    }

    private static void sendError(HttpServletResponse response) throws IOException {
        int status = response.getStatus();
        response.sendError(status < HttpServletResponse.SC_BAD_REQUEST
                ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : status);
    }

    private static boolean isHtml(HttpServletResponse response) {
        String type = response.getContentType();
        return type != null && type.toLowerCase(Locale.ROOT).startsWith("text/html");
    }

    /**
     * Ends a half-sent file. The dispatches around the one that failed pass it on: the failure is
     * logged, and an incident number of theirs would lead nowhere.
     */
    private static final class CutOffException extends ServletException {

        private static final long serialVersionUID = 1L;

        CutOffException() {
            super("The answer was cut off by a failure that is already logged");
        }
    }

    /** A page of which a part has left, so that the error page is added to it instead of replacing it. */
    private static final class SentResponse extends HttpServletResponseWrapper {

        SentResponse(HttpServletResponse response) {
            super(response);
        }

        @Override
        public boolean isCommitted() {
            return true;
        }
    }
}
