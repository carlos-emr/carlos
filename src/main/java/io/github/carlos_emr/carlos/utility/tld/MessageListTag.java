/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import java.io.IOException;
import java.util.Collection;

import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.tagext.SimpleTagSupport;

import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * {@code <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>}: shows texts to the
 * user as a list, encoded, and draws nothing when there are none.
 *
 * @since 2026-12-29
 */
public final class MessageListTag extends SimpleTagSupport {

    private Collection<String> value;
    private String cssClass;

    public void setValue(Collection<String> value) {
        this.value = value;
    }

    public void setCssClass(String cssClass) {
        this.cssClass = cssClass;
    }

    @Override
    public void doTag() throws IOException {
        if (value == null || value.isEmpty()) {
            return;
        }
        JspWriter page = getJspContext().getOut();
        page.print("<ul class=\"" + SafeEncode.forHtmlAttribute(cssClass) + "\">");
        for (String text : value) {
            page.print("<li><span>" + SafeEncode.forHtmlContent(text) + "</span></li>");
        }
        page.println("</ul>");
    }
}
