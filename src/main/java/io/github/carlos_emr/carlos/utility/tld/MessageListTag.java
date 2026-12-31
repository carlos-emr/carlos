/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.tagext.SimpleTagSupport;

import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * {@code <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>}: shows texts to the
 * user as a list, encoded, and draws nothing when there are none. With {@code fields="${fieldErrors}"}
 * the texts of the fields follow in the same list.
 *
 * @since 2026-12-29
 */
public final class MessageListTag extends SimpleTagSupport {

    private Collection<String> value;
    private Map<String, List<String>> fields;
    private String cssClass;

    public void setValue(Collection<String> value) {
        this.value = value;
    }

    public void setFields(Map<String, List<String>> fields) {
        this.fields = fields;
    }

    public void setCssClass(String cssClass) {
        this.cssClass = cssClass;
    }

    @Override
    public void doTag() throws IOException {
        List<String> texts = Stream.concat(value == null ? Stream.empty() : value.stream(),
                fields == null ? Stream.empty() : fields.values().stream().flatMap(List::stream)).toList();
        if (texts.isEmpty()) {
            return;
        }
        JspWriter page = getJspContext().getOut();
        page.print("<ul class=\"" + SafeEncode.forHtmlAttribute(cssClass) + "\">");
        for (String text : texts) {
            page.print("<li><span>" + SafeEncode.forHtmlContent(text) + "</span></li>");
        }
        page.println("</ul>");
    }
}
