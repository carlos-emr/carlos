/**
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.DynamicAttributes;
import jakarta.servlet.jsp.tagext.SimpleTagSupport;
import org.apache.logging.log4j.Logger;

/**
 * {@code <carlos:inboxItem page="/..." segmentID="..."/>}: includes the viewer of one inbox item in the
 * preview, so that an item which cannot be shown leaves the other items of the page alone.
 *
 * <p>With a plain {@code <jsp:include>} a viewer that answers with an error, a redirect or the error page
 * takes the whole preview with it: the response filters read the call as the end of the answer and send an
 * empty page, and a forward to the error page clears what earlier items wrote. Here each viewer writes to a
 * response of its own. If it refuses, fails or shows nothing, the tag writes nothing and throws, and the page
 * puts its notice in the item's place.</p>
 *
 * <p>{@code page} is a fixed path inside the application. Every other attribute is sent to it as a request
 * parameter.</p>
 *
 * @since 2026-12-24
 */
public final class InboxItemIncludeTag extends SimpleTagSupport implements DynamicAttributes {

    private static final Logger logger = MiscUtils.getLogger();

    private final Map<String, String> parameters = new LinkedHashMap<>();
    private String page;

    public void setPage(String page) {
        this.page = page;
    }

    @Override
    public void setDynamicAttribute(String uri, String name, Object value) {
        parameters.put(name, value == null ? "" : value.toString());
    }

    @Override
    public void doTag() throws JspException, IOException {
        PageContext context = (PageContext) getJspContext();
        ServletRequest request = context.getRequest();
        ItemResponse item = new ItemResponse((HttpServletResponse) context.getResponse());
        Exception failure = null;
        try {
            request.getRequestDispatcher(target(request.getCharacterEncoding())).include(request, item);
        } catch (ServletException | IOException | RuntimeException thrown) {
            failure = thrown;
        }
        // An exception that a viewer leaves here makes the server answer the whole page with an error.
        request.removeAttribute(RequestDispatcher.ERROR_EXCEPTION);
        String html = item.html();
        if (failure != null || item.refused || html.isBlank()) {
            logger.warn("Inbox preview: {} did not show item {} (status {}){}", page,
                    LogSafe.sanitize(parameters.get("segmentID")), item.status, LogSafe.exceptionTrace(failure));
            throw new JspException("An inbox item could not be shown", failure);
        }
        // The markup of a CARLOS page, which encodes its own values.
        context.getOut().write(html);
    }

    /** The container reads the parameters of an include in the character set of the request itself. */
    private String target(String requestEncoding) throws IOException {
        String encoding = requestEncoding == null ? StandardCharsets.UTF_8.name() : requestEncoding;
        StringBuilder target = new StringBuilder(page);
        char separator = '?';
        for (Map.Entry<String, String> parameter : parameters.entrySet()) {
            target.append(separator).append(URLEncoder.encode(parameter.getKey(), encoding)).append('=')
                    .append(URLEncoder.encode(parameter.getValue(), encoding));
            separator = '&';
        }
        return target.toString();
    }

    /** Holds one item's output and keeps every call that would end or clear the answer to that item. */
    private static final class ItemResponse extends HttpServletResponseWrapper {

        private final StringWriter buffer = new StringWriter();
        private final PrintWriter writer = new PrintWriter(buffer);
        private int status = SC_OK;
        private boolean refused;

        private ItemResponse(HttpServletResponse response) {
            super(response);
        }

        private String html() {
            writer.flush();
            return buffer.toString();
        }

        private void refuse(int code) {
            status = code;
            refused = true;
        }

        @Override
        public PrintWriter getWriter() {
            return writer;
        }

        @Override
        public ServletOutputStream getOutputStream() {
            throw new IllegalStateException("An inbox item is shown as text");
        }

        @Override
        public void setStatus(int code) {
            if (code >= SC_BAD_REQUEST) {
                refuse(code);
            } else {
                status = code;
            }
        }

        @Override
        public int getStatus() {
            return status;
        }

        @Override
        public void sendError(int code) {
            refuse(code);
        }

        @Override
        public void sendError(int code, String message) {
            refuse(code);
        }

        @Override
        public void sendRedirect(String location) {
            refuse(SC_FOUND);
        }

        @Override
        public void sendRedirect(String location, int code, boolean clearBuffer) {
            refuse(code);
        }

        @Override
        public void flushBuffer() {
            writer.flush();
        }

        @Override
        public void resetBuffer() {
            writer.flush();
            buffer.getBuffer().setLength(0);
        }

        @Override
        public void reset() {
            resetBuffer();
        }

        @Override
        public boolean isCommitted() {
            return refused;
        }
    }
}
