/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.util.function.Function;
import java.util.function.IntFunction;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * Takes a form that adds an entry to the consultation directory once, however often the page sends it: a second click, or
 * a reload of the page that confirms the first one, is answered with that page again. The same form with other values is
 * refused: only the first ones are stored, and the page must not confirm a correction that is not.
 */
final class ConsultationDirectorySubmission {

    private ConsultationDirectorySubmission() {
    }

    /**
     * @param first stores the entry and returns its page. It gets the claim of the form, or null if the form has no token,
     *              and tells {@link #saved} the number of the entry
     * @param again returns the page for the number of an entry that this form has added before; null if there is no such
     *              entry any more
     */
    static String once(HttpServletRequest request, HttpServletResponse response, FormSubmissionGuard.Scope form,
                       Function<FormSubmissionGuard.Claim, String> first, IntFunction<String> again) {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), form, null, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        return switch (attempt.verdict()) {
            case ABSENT -> first.apply(null);
            case PROCEED -> {
                try (FormSubmissionGuard.Claim claim = attempt.claim()) {
                    yield first.apply(claim);
                }
            }
            case ALREADY_SAVED -> {
                String[] stored = attempt.result().split(":");
                String page = stored[1].equals(FormSubmissionGuard.digest(request.getParameterMap()))
                        ? again.apply(Integer.parseInt(stored[0])) : null;
                yield page == null ? refuse(request, response, FormSubmissionGuard.Verdict.UNCONFIRMED) : page;
            }
            default -> refuse(request, response, attempt.verdict());
        };
    }

    /** Called after the commit. Without a number a repeated form is refused, because nobody can say what was stored. */
    static void saved(HttpServletRequest request, FormSubmissionGuard.Claim claim, Integer id) {
        if (claim != null && id != null) {
            claim.saved(id + ":" + FormSubmissionGuard.digest(request.getParameterMap()));
        }
    }

    private static String refuse(HttpServletRequest request, HttpServletResponse response,
                                 FormSubmissionGuard.Verdict verdict) {
        FormSubmissionGuard.refuse(request, response, verdict);
        return "common/formSubmissionRefused";
    }
}
