/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import io.github.carlos_emr.carlos.app.mvc.form.FormBinder;
import io.github.carlos_emr.carlos.app.mvc.upload.MultipartRequest;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;

/**
 * Gives a controller what the user sent: first the files, then the marked form fields.
 *
 * <p>When something cannot be used, the handler does not run. The user gets the outcome the handler
 * declares as {@link Outcome#INPUT}, with the reasons as messages, or status 400 without one.</p>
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
        HandlerMethod method = (HandlerMethod) handler;
        Object controller = method.getBean();
        boolean usable = true;
        if (controller instanceof UploadReceiver receiver) {
            usable = receive(receiver, MultipartRequest.of(request));
        }
        List<String> unreadable = FormBinder.bind(controller, request, LocaleContextHolder.getLocale());
        if (controller instanceof PageSupport page) {
            unreadable.forEach(field -> page.addFieldError(field, page.getText("typeMismatch", List.of(field))));
            usable = !page.hasErrors();
        } else if (!unreadable.isEmpty()) {
            usable = false;
        }
        if (!usable) {
            throw new RefusedInputException(
                    mapping.route(method.getMethod()).outcomes().getOrDefault(Outcome.INPUT, BAD_REQUEST));
        }
        return true;
    }

    private static boolean receive(UploadReceiver receiver, MultipartRequest form) {
        if (form == null) {
            return true;
        }
        if (!form.files().isEmpty()) {
            receiver.withUploadedFiles(form.files());
        }
        if (receiver instanceof PageSupport page) {
            for (UploadRefusal refusal : form.refusals()) {
                page.addActionError(page.getText(refusal.key(), refusal.arguments()));
            }
        }
        return form.refusals().isEmpty();
    }
}
