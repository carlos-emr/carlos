/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.SimpleTagSupport;

/**
 * {@code <carlos:scriptPolicy/>}, before the first output of a page: the page and everything that it shows, now or
 * later, has its scripts in files of the application, and the browser is told to run no other.
 *
 * <p>The policy comes in addition to the one that {@code ResponseDefaultsFilter} gives to every answer. The browser
 * keeps to both.</p>
 *
 * @since 2026-12-31
 */
public final class ScriptPolicyTag extends SimpleTagSupport {

    /** The scripts of this application only, and no script in an attribute. Without a word on eval there is none. */
    public static final String POLICY = "script-src 'self'; script-src-attr 'none'";

    @Override
    public void doTag() throws JspException {
        HttpServletResponse response = (HttpServletResponse) ((PageContext) getJspContext()).getResponse();
        if (response.isCommitted()) {
            throw new JspException("The page has declared its script policy after the first output was sent");
        }
        response.addHeader("Content-Security-Policy", POLICY);
    }
}
