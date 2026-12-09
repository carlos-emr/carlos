/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.util.regex.Pattern;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The page a clinician reads when an eForm asked CARLOS for something it could not give.
 *
 * <p>An eForm is clinic data written for OSCAR. Its script opens follow-up forms by name and
 * asks for charts drawn on files in the eForm image library, usually in a window of its own. When
 * the named form is not installed or a file was never uploaded, the answer used to be a bare 404
 * or 500 in that window, which reads as "my save failed". This page says, in the clinician's
 * language, what was asked for, why it was not done, and what to do; it keeps the failing HTTP
 * status so scripts and monitors still see the request as refused.</p>
 *
 * <p>The status is set with {@code setStatus}, never {@code sendError}: {@code sendError} hands
 * the response to the container's error page, which would replace the explanation.</p>
 *
 * @since 2026-12-09
 */
public final class EFormNotice {

    /** The JSP that renders a notice. Reached by a Struts result or by {@link #forward}. */
    public static final String VIEW = "/WEB-INF/jsp/eform/efmNotice.jsp";

    /** Request attribute: resource key of the heading. */
    public static final String TITLE_KEY = "eformNoticeTitleKey";
    /** Request attribute: resource key of the sentence that says what could not be done. */
    public static final String MESSAGE_KEY = "eformNoticeMessageKey";
    /** Request attribute: the thing the sentence is about (a form or file name), or {@code null}. */
    public static final String DETAIL = "eformNoticeDetail";
    /** Request attribute: resource key of the sentence that says what to do next, or {@code null}. */
    public static final String ADVICE_KEY = "eformNoticeAdviceKey";

    /** The longest form or file name the page repeats. */
    static final int MAX_SHOWN_DETAIL_LENGTH = 100;

    /**
     * What a form or file name the page repeats may contain: letters, digits, spaces and the
     * punctuation names use ("Summary Report: Well Baby Visit", which the Rourke form chains to,
     * "NDDS 4 Months", "GrowthChartRourke2009Boys.pdf"). No line breaks, no {@code ;/} (so no
     * {@code https://} address or path), no {@code <>"!?=@}, no full stop followed by a space (so no
     * second sentence) and nothing over {@link #MAX_SHOWN_DETAIL_LENGTH} characters.
     */
    private static final Pattern SHOWN_DETAIL =
            Pattern.compile("(?!.*\\.\\s)[\\p{L}\\p{N} .,:()'&+#_-]{1," + MAX_SHOWN_DETAIL_LENGTH + "}");

    private EFormNotice() {
    }

    /**
     * Sets the response status and the request attributes {@link #VIEW} renders. The caller then
     * renders the page: a Struts action returns a result mapped to {@link #VIEW}; a servlet calls
     * {@link #forward} instead.
     *
     * @param request    HttpServletRequest the request being answered
     * @param response   HttpServletResponse its response, not yet committed
     * @param status     int the HTTP status the page is served with (a 4xx)
     * @param titleKey   String resource key of the heading
     * @param messageKey String resource key of the sentence that says what could not be done
     * @param detail     String the form or file name the sentence is about; the page encodes it,
     *                   and shows it only when it reads as a name ({@link #shownDetail});
     *                   {@code null} for none
     * @param adviceKey  String resource key of the sentence that says what to do next;
     *                   {@code null} for none
     */
    public static void describe(HttpServletRequest request, HttpServletResponse response, int status,
            String titleKey, String messageKey, String detail, String adviceKey) {
        response.setStatus(status);
        request.setAttribute(TITLE_KEY, titleKey);
        request.setAttribute(MESSAGE_KEY, messageKey);
        request.setAttribute(DETAIL, shownDetail(detail));
        request.setAttribute(ADVICE_KEY, adviceKey);
    }

    /**
     * The name the page may repeat, or {@code null} to leave the detail line out.
     *
     * <p>The detail can come straight from a link anyone could send a clinician
     * ({@code efmOpenEformByName?eform_name=...}), and the page shows it under CARLOS's own heading.
     * Encoding stops markup, not wording: "Session expired. Sign in again at https://..." would
     * still be displayed as trusted text. Only one short phrase made of the characters form and
     * file names use is repeated, so there is no room for an {@code https://} address, a path or a
     * second sentence; anything else leaves the line out, and the heading and message still say
     * what was not done. A character rule cannot judge wording, so a short name-shaped phrase is
     * still shown as given.</p>
     *
     * @param detail String the requested form or file name, or {@code null}
     * @return String {@code detail} unchanged when it reads as a name, otherwise {@code null}
     */
    static String shownDetail(String detail) {
        return detail != null && !detail.isBlank() && SHOWN_DETAIL.matcher(detail).matches() ? detail : null;
    }

    /**
     * {@link #describe Describes} the notice and renders it by forwarding to {@link #VIEW}, for
     * callers that write their own response (a servlet, or an action that returns {@code NONE}).
     *
     * @param request    HttpServletRequest the request being answered
     * @param response   HttpServletResponse its response, not yet committed
     * @param status     int the HTTP status the page is served with (a 4xx)
     * @param titleKey   String resource key of the heading
     * @param messageKey String resource key of the sentence that says what could not be done
     * @param detail     String the form or file name the sentence is about, or {@code null}
     * @param adviceKey  String resource key of the sentence that says what to do next, or {@code null}
     * @throws ServletException if the page cannot be rendered
     * @throws IOException      if the response cannot be written
     */
    public static void forward(HttpServletRequest request, HttpServletResponse response, int status,
            String titleKey, String messageKey, String detail, String adviceKey)
            throws ServletException, IOException {
        describe(request, response, status, titleKey, messageKey, detail, adviceKey);
        request.getRequestDispatcher(VIEW).forward(request, response);
    }
}
