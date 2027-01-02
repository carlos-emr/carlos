/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.context.MessageSource;
import org.springframework.core.MethodParameter;
import org.springframework.util.Assert;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * Gives a handler new {@link PageMessages}, which its page will show.
 *
 * @since 2026-12-29
 */
final class PageMessagesArgumentResolver implements HandlerMethodArgumentResolver {

    private final MessageSource texts;

    PageMessagesArgumentResolver(MessageSource texts) {
        this.texts = texts;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == PageMessages.class;
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        Assert.state(container != null, "PageMessages need the model of the page that shows them");
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        Assert.state(request != null, "PageMessages need the request of the user who reads them");
        PageMessages messages = new PageMessages(texts, RequestContextUtils.getLocale(request));
        if (request.getDispatcherType() == DispatcherType.FORWARD) {
            messages.takeOver(request);
        }
        messages.publish(container.getModel());
        return messages;
    }
}
