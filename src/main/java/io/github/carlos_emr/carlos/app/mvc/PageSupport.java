/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.web.servlet.support.RequestContextUtils;

/**
 * Base class for a controller that shows messages to the user or looks up translated texts. A
 * controller that does neither does not need it.
 *
 * <p>The messages reach the page as the request attributes {@code actionErrors},
 * {@code actionMessages} and {@code fieldErrors}. A page shows them with
 * {@code <carlos:messages>}, which encodes them: never add HTML here.</p>
 *
 * @since 2026-12-28
 */
public class PageSupport {

    /** The handler has written the response, or an empty response is the answer. */
    public static final String NONE = PageRoute.HANDLED;
    public static final String SUCCESS = Outcome.SUCCESS;
    public static final String INPUT = Outcome.INPUT;
    public static final String ERROR = "error";
    /** Returned in front of a {@link LocalAddress} that depends on the request. */
    public static final String REDIRECT = PageRoute.REDIRECT;

    private PageMessages messages;

    // Created on demand: a partial mock runs neither a constructor nor a field initialiser.
    private PageMessages messages() {
        if (messages == null) {
            messages = new PageMessages(PageTexts.TEXTS, language());
        }
        return messages;
    }

    public void addActionError(String text) {
        messages().addErrorText(text);
    }

    public void addActionMessage(String text) {
        messages().addNoteText(text);
    }

    public void addFieldError(String field, String text) {
        messages().addFieldErrorText(field, text);
    }

    public List<String> getActionErrors() {
        return messages().errors();
    }

    public List<String> getActionMessages() {
        return messages().notes();
    }

    public Map<String, List<String>> getFieldErrors() {
        return messages().fieldErrors();
    }

    public boolean hasActionErrors() {
        return !messages().errors().isEmpty();
    }

    public boolean hasErrors() {
        return messages().hasErrors();
    }

    /** The text in the user's language, or the key itself when no file has it. */
    public String getText(String key) {
        return getText(key, key, (Object[]) null);
    }

    public String getText(String key, String fallback) {
        return getText(key, fallback, (Object[]) null);
    }

    public String getText(String key, List<?> arguments) {
        return getText(key, key, arguments.toArray());
    }

    public String getText(String key, String[] arguments) {
        return getText(key, key, (Object[]) arguments);
    }

    private static String getText(String key, String fallback, Object[] arguments) {
        return PageTexts.TEXTS.getMessage(key, arguments, fallback, language());
    }

    /** The user's language; the server's where nobody asks for a page. */
    private static Locale language() {
        PageRequestContext page = PageRequestContext.current();
        return page == null ? Locale.getDefault() : RequestContextUtils.getLocale(page.request());
    }
}
