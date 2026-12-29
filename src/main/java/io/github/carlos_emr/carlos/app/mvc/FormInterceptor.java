/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.List;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.support.RequestContextUtils;
import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.app.MultiReadHttpServletRequest;
import io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.app.mvc.form.FormBinder;
import io.github.carlos_emr.carlos.app.mvc.upload.MultipartRequest;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadArguments;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;

/**
 * Gives a controller what the user sent: first the files, then the marked form fields.
 *
 * <p>When something cannot be used, the handler does not run. The user gets the outcome the handler
 * declares as {@link Outcome#INPUT}, with the reasons as messages, or status 400 without one. A page
 * of the handler is shown only where its right was asked before: {@link AccessInterceptor} runs first.
 * A form of which nothing can be used is refused for every handler, also for one that takes no file:
 * it would take the missing fields for empty ones.</p>
 *
 * @since 2026-12-28
 */
final class FormInterceptor implements HandlerInterceptor {

    private static final OutcomeView BAD_REQUEST = new StatusView(HttpServletResponse.SC_BAD_REQUEST, true);

    private final PageHandlerMapping mapping;

    FormInterceptor(PageHandlerMapping mapping) {
        this.mapping = mapping;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws RefusedInputException {
        if (!mapping.isFormRead(handler)) {
            return true;
        }
        HandlerMethod method = (HandlerMethod) handler;
        Object controller = method.getBean();
        List<UploadRefusal> refusals = receive(method, request);
        List<String> unreadable = FormBinder.bind(controller, request, RequestContextUtils.getLocale(request));
        boolean usable = refusals.isEmpty() && unreadable.isEmpty();
        if (controller instanceof PageSupport page) {
            refusals.forEach(refusal -> page.addActionError(page.getText(refusal.key(), refusal.arguments())));
            unreadable.forEach(field -> page.addFieldError(field, page.getText("typeMismatch", List.of(field))));
            // A setter may have found something as well.
            usable = !page.hasErrors();
        }
        if (usable) {
            return true;
        }
        OutcomeView own = mapping.route(method.getMethod()).outcomes().get(Outcome.INPUT);
        if (own == null || !(own instanceof StatusView) && !mayShowPage(method)) {
            if (!refusals.isEmpty()) {
                throw new UploadRefusedException(refusals);
            }
            own = BAD_REQUEST;
        }
        throw new RefusedInputException(own);
    }

    /**
     * A handler for everybody who is signed in, or without any mark, may check a right itself. At this point nobody
     * has asked yet whether the user may see its page.
     */
    private static boolean mayShowPage(HandlerMethod method) {
        return AccessInterceptor.mark(method.getMethod(), method.getBeanType())
                .filter(mark -> mark.getType() != RequiresSignIn.class).isPresent();
    }

    /** @return why nothing of the form can be used, or not every file the controller takes */
    private static List<UploadRefusal> receive(HandlerMethod method, HttpServletRequest request) {
        MultipartRequest form = MultipartRequest.of(request);
        if (form != null) {
            // Also after a forward: the handler that only passed the request on has not taken the files.
            form.offerFiles(UploadArguments.isTakingFiles(method));
            if (method.getBean() instanceof UploadReceiver receiver) {
                return receive(receiver, form);
            }
        }
        if (request.getDispatcherType() != DispatcherType.REQUEST) {
            // The controller or servlet that forwards or includes has dealt with it.
            return List.of();
        }
        MultiReadHttpServletRequest body = WebUtils.getNativeRequest(request, MultiReadHttpServletRequest.class);
        return body == null ? List.of() : body.texts().refusal().stream().toList();
    }

    private static List<UploadRefusal> receive(UploadReceiver receiver, MultipartRequest form) {
        List<UploadRefusal> refusals = form.refusals();
        if (refusals.isEmpty() && !form.files().isEmpty()) {
            receiver.withUploadedFiles(form.files());
        }
        return refusals;
    }
}
