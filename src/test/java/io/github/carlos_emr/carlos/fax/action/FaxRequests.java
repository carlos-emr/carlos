/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.action;

import java.io.IOException;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Sends requests to {@link FaxController}, built with the mocks that the test has registered. The answer is the page,
 * and what the page is given stands in the attributes of the request.
 */
final class FaxRequests {

    private FaxRequests() {
    }

    /** A refusal is thrown. */
    static String queue(MockHttpServletRequest request, MockHttpServletResponse response, FaxForm form) {
        return send("queue", request, response, form);
    }

    static String prepare(MockHttpServletRequest request, MockHttpServletResponse response) {
        return answer("prepare", request, response);
    }

    static String cancel(MockHttpServletRequest request, MockHttpServletResponse response, FaxForm form) {
        return answer("cancel", request, response, form);
    }

    static void preview(MockHttpServletRequest request, MockHttpServletResponse response) {
        answer("preview", request, response);
    }

    static void previewPage(MockHttpServletRequest request, MockHttpServletResponse response) {
        answer("previewPage", request, response);
    }

    static void pageCount(MockHttpServletRequest request, MockHttpServletResponse response) {
        answer("pageCount", request, response);
    }

    /** What is thrown becomes the status that the page servlet answers with. */
    static String answer(String handler, MockHttpServletRequest request, MockHttpServletResponse response,
            Object... more) {
        try {
            return send(handler, request, response, more);
        } catch (SecurityException _) {
            response.setStatus(403);
        } catch (ResponseStatusException refused) {
            response.setStatus(refused.getStatusCode().value());
        }
        return null;
    }

    private static String send(String handler, MockHttpServletRequest request, MockHttpServletResponse response,
            Object... more) {
        try {
            return PageRequests.answer(newController(FaxController.class), handler,
                    registered(SecurityInfoManager.class), request, response, more);
        } catch (RuntimeException failure) {
            throw failure;
        } catch (IOException failure) {
            // Before the first byte the page servlet makes an error page of it.
            response.setStatus(500);
            return null;
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }
}
