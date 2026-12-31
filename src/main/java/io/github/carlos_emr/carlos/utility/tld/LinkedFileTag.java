/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.DynamicAttributes;
import jakarta.servlet.jsp.tagext.SimpleTagSupport;

import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Links a script or a style sheet of the application with its integrity value, see {@link StaticFiles}:
 *
 * <pre>{@code
 * <carlos:script src="/js/admin/providerList.js" defer="defer"/>
 * <carlos:stylesheet href="/css/admin/providerList.css"/>
 * }</pre>
 *
 * <p>The path begins below the application. Every other attribute goes into the HTML as it is, encoded. A page that
 * has published a {@code cspNonce} for its policy gets it on its scripts.</p>
 *
 * @since 2026-12-31
 */
public abstract sealed class LinkedFileTag extends SimpleTagSupport implements DynamicAttributes {

    /** {@code <carlos:script>} */
    public static final class Script extends LinkedFileTag {
        public void setSrc(String src) {
            file = src;
        }

        @Override
        public void doTag() throws JspException, IOException {
            Object nonce = getJspContext().getAttribute("cspNonce", PageContext.REQUEST_SCOPE);
            if (nonce != null) {
                attributes.put("nonce", nonce);
            }
            print("<script src=\"", "></script>");
        }
    }

    /** {@code <carlos:stylesheet>} */
    public static final class Stylesheet extends LinkedFileTag {
        public void setHref(String href) {
            file = href;
        }

        @Override
        public void doTag() throws JspException, IOException {
            print("<link rel=\"stylesheet\" href=\"", ">");
        }
    }

    final Map<String, Object> attributes = new LinkedHashMap<>();
    String file;

    @Override
    public void setDynamicAttribute(String uri, String name, Object value) throws JspException {
        if (!name.matches("[a-z][a-z0-9-]*") || name.startsWith("on") || "integrity".equals(name)) {
            throw new JspException("A linked file cannot have the attribute " + name);
        }
        if (value != null) {
            attributes.put(name, value);
        }
    }

    void print(String start, String end) throws JspException, IOException {
        PageContext page = (PageContext) getJspContext();
        StringBuilder html = new StringBuilder(start).append(SafeEncode.forHtmlAttribute(StaticFiles.address(page, file)))
                .append("\" integrity=\"").append(StaticFiles.integrity(page, file)).append('"');
        attributes.forEach((name, value) -> html.append(' ').append(name).append("=\"")
                .append(SafeEncode.forHtmlAttribute(value.toString())).append('"'));
        page.getOut().print(html.append(end));
    }
}
