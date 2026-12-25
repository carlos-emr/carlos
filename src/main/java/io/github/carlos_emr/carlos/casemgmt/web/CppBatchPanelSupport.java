/**
 * Copyright (C) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * You may redistribute it and/or modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Request/response isolation and validation helpers for batched CPP panel rendering
 * ({@code CaseManagementView?method=listNotesBatch}).
 *
 * <p>Each quadrant in a batched CPP request is rendered independently through
 * {@code /WEB-INF/jsp/casemgmt/viewNotes.jsp} with its own scoped parameter overlay
 * and hermetically buffered response wrapper, ensuring one forbidden or failing panel
 * cannot alter HTTP status, headers, or output for sibling quadrants.
 *
 * @since 2026-12-25
 */
final class CppBatchPanelSupport {

    /** Upper bound on quadrants permitted in a single {@code listNotesBatch} request. */
    static final int MAX_BATCH_PANELS = 16;

    private static final Pattern PANEL_ID_PATTERN = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Pattern PANEL_TITLE_PATTERN = Pattern.compile("[A-Za-z0-9._-]{0,128}");
    private static final Pattern PANEL_HC_PATTERN = Pattern.compile("[A-Fa-f0-9]{0,12}");

    private CppBatchPanelSupport() {
    }

    /**
     * Validates a target panel container identifier (for example {@code divR1I1}).
     *
     * @param panelId String candidate DOM element identifier
     * @return boolean {@code true} if the identifier matches the strict whitelist
     */
    static boolean isValidPanelId(String panelId) {
        return panelId != null && PANEL_ID_PATTERN.matcher(panelId).matches();
    }

    /**
     * Validates a panel i18n message key (for example {@code encounter.socHistory.title}).
     *
     * @param title String candidate resource key
     * @return boolean {@code true} if empty or matching the strict key whitelist
     */
    static boolean isValidPanelTitle(String title) {
        return title != null && PANEL_TITLE_PATTERN.matcher(title).matches();
    }

    /**
     * Validates a hex colour code passed for panel heading styling.
     *
     * @param hc String candidate hex colour without leading {@code #}
     * @return boolean {@code true} if empty or hexadecimal up to 12 characters
     */
    static boolean isValidPanelHc(String hc) {
        return hc != null && PANEL_HC_PATTERN.matcher(hc).matches();
    }

    /**
     * Builds the single-panel {@code method=listNotes} query string stored as {@code identUrl}
     * so subsequent single-box edits and saves reload only the edited CPP quadrant.
     *
     * @param hc String panel heading hex colour
     * @param chartToken String optional chart program context token
     * @param providerNo String authenticated provider number
     * @param demoNo String canonical patient demographic number
     * @param issueCode String CPP issue code
     * @param title String i18n resource key for the panel heading
     * @param cmd String panel container element id
     * @param appointmentNo String optional appointment number
     * @return String URL-encoded query string for single-panel {@code listNotes}
     */
    static String buildIdentUrl(String hc, String chartToken, String providerNo, String demoNo,
                                String issueCode, String title, String cmd, String appointmentNo) {
        StringBuilder sb = new StringBuilder(160);
        sb.append("hc=").append(SafeEncode.forUriComponent(hc == null ? "" : hc));
        if (chartToken != null && !chartToken.isEmpty()) {
            sb.append("&chartContext=").append(SafeEncode.forUriComponent(chartToken));
        }
        sb.append("&method=listNotes");
        sb.append("&providerNo=").append(SafeEncode.forUriComponent(providerNo == null ? "" : providerNo));
        sb.append("&demographicNo=").append(SafeEncode.forUriComponent(demoNo == null ? "" : demoNo));
        sb.append("&issue_code=").append(SafeEncode.forUriComponent(issueCode == null ? "" : issueCode));
        sb.append("&title=").append(SafeEncode.forUriComponent(title == null ? "" : title));
        sb.append("&cmd=").append(SafeEncode.forUriComponent(cmd == null ? "" : cmd));
        if (appointmentNo != null && !appointmentNo.isEmpty()) {
            sb.append("&appointment_no=").append(SafeEncode.forUriComponent(appointmentNo));
        }
        return sb.toString();
    }

    /**
     * Request wrapper exposing a single CPP quadrant's parameters and query string to
     * {@code viewNotes.jsp} during a batched include without mutating the outer request.
     */
    static final class ScopedPanelRequestWrapper extends HttpServletRequestWrapper {

        private final Map<String, String[]> parameters;
        private final String queryString;

        ScopedPanelRequestWrapper(HttpServletRequest delegate, Map<String, String> overrides, String queryString) {
            super(delegate);
            Map<String, String[]> merged = new LinkedHashMap<>(delegate.getParameterMap());
            // Remove batch-only and per-panel keys before applying this quadrant's exact values.
            merged.remove("panelId");
            merged.remove("panelIssueCode");
            merged.remove("panelTitle");
            merged.remove("panelHc");
            merged.remove("noheight");
            for (Map.Entry<String, String> entry : overrides.entrySet()) {
                if (entry.getValue() != null) {
                    merged.put(entry.getKey(), new String[]{entry.getValue()});
                } else {
                    merged.remove(entry.getKey());
                }
            }
            this.parameters = Collections.unmodifiableMap(merged);
            this.queryString = queryString;
        }

        @Override
        public String getParameter(String name) {
            String[] values = parameters.get(name);
            return (values != null && values.length > 0) ? values[0] : null;
        }

        @Override
        public String[] getParameterValues(String name) {
            String[] values = parameters.get(name);
            return values != null ? values.clone() : null;
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            return parameters;
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.enumeration(parameters.keySet());
        }

        @Override
        public String getQueryString() {
            return queryString;
        }
    }

    /**
     * Hermetic response wrapper capturing included JSP markup into an in-memory UTF-8 buffer
     * without mutating the outer JSON response's status, headers, content type, or stream.
     */
    static final class BufferingPanelResponseWrapper extends HttpServletResponseWrapper {

        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream(2048);
        private PrintWriter writer;
        private ServletOutputStream outputStream;
        private int capturedStatus = HttpServletResponse.SC_OK;
        private boolean redirected;

        BufferingPanelResponseWrapper(HttpServletResponse delegate) {
            super(delegate);
        }

        @Override
        public PrintWriter getWriter() {
            if (writer == null) {
                writer = new PrintWriter(new OutputStreamWriter(buffer, StandardCharsets.UTF_8), false);
            }
            return writer;
        }

        @Override
        public ServletOutputStream getOutputStream() {
            if (outputStream == null) {
                outputStream = new ServletOutputStream() {
                    @Override
                    public boolean isReady() {
                        return true;
                    }

                    @Override
                    public void setWriteListener(WriteListener writeListener) {
                        // Synchronous in-memory capture; non-blocking callbacks are unused.
                    }

                    @Override
                    public void write(int b) {
                        buffer.write(b);
                    }

                    @Override
                    public void write(byte[] b, int off, int len) {
                        buffer.write(b, off, len);
                    }
                };
            }
            return outputStream;
        }

        @Override
        public void flushBuffer() throws IOException {
            if (writer != null) {
                writer.flush();
            }
            if (outputStream != null) {
                outputStream.flush();
            }
        }

        @Override
        public void resetBuffer() {
            if (writer != null) {
                writer.flush();
            }
            buffer.reset();
        }

        @Override
        public void reset() {
            resetBuffer();
            capturedStatus = HttpServletResponse.SC_OK;
            redirected = false;
        }

        @Override
        public void setStatus(int sc) {
            this.capturedStatus = sc;
        }

        @Override
        public void sendError(int sc) {
            this.capturedStatus = sc;
        }

        @Override
        public void sendError(int sc, String msg) {
            this.capturedStatus = sc;
        }

        @Override
        public void sendRedirect(String location) {
            this.redirected = true;
            this.capturedStatus = HttpServletResponse.SC_FORBIDDEN;
        }

        @Override
        public void sendRedirect(String location, int sc, boolean clearBuffer) {
            if (clearBuffer) {
                resetBuffer();
            }
            this.redirected = true;
            this.capturedStatus = HttpServletResponse.SC_FORBIDDEN;
        }

        @Override
        public void setContentType(String type) {
            // Do not allow included HTML JSP directives to overwrite outer application/json.
        }

        @Override
        public void setCharacterEncoding(String charset) {
            // Buffer is always UTF-8; preserve outer response encoding.
        }

        @Override
        public void setContentLength(int len) {
            // Buffer length is independent of outer JSON payload length.
        }

        @Override
        public void setContentLengthLong(long len) {
            // Buffer length is independent of outer JSON payload length.
        }

        @Override
        public void setBufferSize(int size) {
            // In-memory ByteArrayOutputStream grows dynamically.
        }

        @Override
        public void setHeader(String name, String value) {
            // Suppress fragment headers so outer JSON response headers remain intact.
        }

        @Override
        public void addHeader(String name, String value) {
            // Suppress fragment headers so outer JSON response headers remain intact.
        }

        @Override
        public void setIntHeader(String name, int value) {
            // Suppress fragment headers so outer JSON response headers remain intact.
        }

        @Override
        public void addIntHeader(String name, int value) {
            // Suppress fragment headers so outer JSON response headers remain intact.
        }

        @Override
        public void setDateHeader(String name, long date) {
            // Suppress fragment headers so outer JSON response headers remain intact.
        }

        @Override
        public void addDateHeader(String name, long date) {
            // Suppress fragment headers so outer JSON response headers remain intact.
        }

        int getCapturedStatus() {
            return capturedStatus;
        }

        boolean isRedirected() {
            return redirected;
        }

        String getCapturedContent() {
            if (writer != null) {
                writer.flush();
            }
            return buffer.toString(StandardCharsets.UTF_8);
        }
    }
}
