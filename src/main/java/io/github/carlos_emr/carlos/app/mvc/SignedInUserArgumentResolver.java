/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.util.Assert;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import io.github.carlos_emr.carlos.app.mvc.access.AccessInterceptor;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.SignedInUser;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Gives a handler the signed-in user, or {@code null} on a public page without one. The session can end after the
 * right was checked, for example when another window signs out; then the handler does not run.
 *
 * @since 2026-12-29
 */
final class SignedInUserArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == LoggedInInfo.class;
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        Assert.state(request != null, "LoggedInInfo is in the session of a servlet request");
        return isForEverybody(parameter) ? LoggedInInfo.getLoggedInInfoFromSession(request) : SignedInUser.require(request);
    }

    /** A method for exceptions has no mark of its own, so there the mark of the class counts. */
    private static boolean isForEverybody(MethodParameter parameter) {
        return AccessInterceptor.mark(parameter.getMethod(), parameter.getContainingClass())
                .filter(mark -> mark.getType() == PublicPage.class).isPresent();
    }
}
