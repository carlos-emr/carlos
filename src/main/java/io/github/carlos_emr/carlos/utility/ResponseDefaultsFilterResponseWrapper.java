/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.utility;

import org.apache.logging.log4j.Logger;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

/**
 * Response wrapper used by {@link ResponseDefaultsFilter} to intercept and optionally
 * modify outgoing headers before they reach the client.
 *
 * <p>Two behaviours are controlled by constructor flags:
 * <ul>
 *   <li><b>forceStrongETag</b> — strips the {@code W/} prefix from weak ETags so that
 *       intermediate proxies treat them as strong validators. This works around reverse
 *       proxies that refuse to cache responses with weak ETags.</li>
 *   <li><b>warnCharsetCacheChange</b> — logs a warning (with stack trace) whenever
 *       downstream code changes the character encoding or cache-control headers after
 *       {@link ResponseDefaultsFilter} has already set them. Useful for diagnosing
 *       encoding conflicts in JSPs and actions.</li>
 * </ul>
 *
 * @since 2012 (OSCAR McMaster heritage)
 * @see ResponseDefaultsFilter
 */
public class ResponseDefaultsFilterResponseWrapper extends HttpServletResponseWrapper {
    private static Logger logger = MiscUtils.getLogger();
    private boolean forceStrongETag;
    private boolean warnCharsetCacheChange;
    private final String baselineCsp;
    private final String invariantCsp;
    private final Runnable onReset;

    /**
     * Wraps the given response with optional ETag and charset-change monitoring.
     *
     * @param response              HttpServletResponse the original response to wrap
     * @param forceStrongETag       boolean if {@code true}, weak ETag prefixes ({@code W/}) are stripped
     * @param warnCharsetCacheChange boolean if {@code true}, log warnings on encoding/cache changes
     */
    public ResponseDefaultsFilterResponseWrapper(HttpServletResponse response, boolean forceStrongETag, boolean warnCharsetCacheChange) {
        this(response, forceStrongETag, warnCharsetCacheChange, null, null, null);
    }

    /**
     * Wraps the given response with ETag/charset monitoring plus baseline CSP and reset protection.
     *
     * @param response               HttpServletResponse the original response to wrap
     * @param forceStrongETag        boolean if {@code true}, weak ETag prefixes ({@code W/}) are stripped
     * @param warnCharsetCacheChange boolean if {@code true}, log warnings on encoding/cache changes
     * @param baselineCsp            String initial baseline CSP header value, or {@code null}
     * @param invariantCsp           String invariant CSP directives retained alongside downstream policies, or {@code null}
     * @param onReset                Runnable callback invoked after {@link #reset()} to restore security headers, or {@code null}
     */
    ResponseDefaultsFilterResponseWrapper(
            HttpServletResponse response,
            boolean forceStrongETag,
            boolean warnCharsetCacheChange,
            String baselineCsp,
            String invariantCsp,
            Runnable onReset) {
        super(response);
        this.forceStrongETag = forceStrongETag;
        this.warnCharsetCacheChange = warnCharsetCacheChange;
        this.baselineCsp = baselineCsp;
        this.invariantCsp = invariantCsp;
        this.onReset = onReset;
    }

    /**
     * Logs a warning with a synthetic stack trace to identify the caller.
     *
     * @param message String the warning message to log
     */
    private static void warnWithStackTrace(String message) {
        logger.warn(message, new Exception(message));
    }

    /** {@inheritDoc} */
    public void setCharacterEncoding(String encoding) {
        super.setCharacterEncoding(encoding);
        if (this.warnCharsetCacheChange) {
            warnWithStackTrace("Someone is switching the encoding on me!: " +encoding);
        }

    }

    /** {@inheritDoc} */
    public void setContentType(String contentType) {
        super.setContentType(contentType);
        if (this.warnCharsetCacheChange && contentType != null && contentType.contains("charset")) {
            warnWithStackTrace("Someone is switching the encoding on me!: " +contentType);
        }

    }

    @Override
    public void setIntHeader(String key, int value) {
        if (!hasFixedRobotsHeader(key)) {
            super.setIntHeader(key, value);
        }
    }

    @Override
    public void addIntHeader(String key, int value) {
        if (!hasFixedRobotsHeader(key)) {
            super.addIntHeader(key, value);
        }
    }

    @Override
    public void setDateHeader(String key, long value) {
        if (!hasFixedRobotsHeader(key)) {
            super.setDateHeader(key, value);
        }
    }

    @Override
    public void addDateHeader(String key, long value) {
        if (!hasFixedRobotsHeader(key)) {
            super.addDateHeader(key, value);
        }
    }

    // A download or redirect can commit before the filter reapplies its fixed headers.
    private boolean hasFixedRobotsHeader(String key) {
        return ResponseDefaultsFilter.isRobotsHeader(key) && containsHeader(key);
    }

    /**
     * Intercepts header writes to strip weak ETag prefixes, preserve the invariant baseline
     * {@code Content-Security-Policy} alongside downstream policies, and warn on encoding/cache changes.
     *
     * @param key   String the header name
     * @param value String the header value
     */
    public void setHeader(String key, String value) {
        if (hasFixedRobotsHeader(key)) {
            return;
        }
        if (this.forceStrongETag && "ETag".equals(key) && value != null && value.startsWith("W/")) {
            value = value.substring(2);
        }

        if (this.invariantCsp != null
                && ResponseDefaultsFilter.isContentSecurityPolicyHeader(key)) {
            handleContentSecurityPolicyHeader(key, value);
            return;
        }

        super.setHeader(key, value);
        if (this.warnCharsetCacheChange) {
            warnOnHeaderChange(key, value);
        }
    }

    private void handleContentSecurityPolicyHeader(String key, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        super.setHeader(key, value);
        boolean isScopedFormActionRoute = !this.invariantCsp.equals(this.baselineCsp);
        if (isScopedFormActionRoute) {
            if (!value.startsWith(this.invariantCsp + "; form-action ") && !value.equals(this.baselineCsp)) {
                super.addHeader(key, this.baselineCsp);
            }
            return;
        }
        if (!value.equals(this.baselineCsp)) {
            super.addHeader(key, this.invariantCsp);
        }
    }

    private static void warnOnHeaderChange(String key, String value) {
        if ("Content-Type".equals(key) && value != null && value.contains("charset") && !value.contains("charset=UTF-8")) {
            warnWithStackTrace("Someone is switching the encoding: " + value);
        } else if ("Cache-Control".equals(key)) {
            warnWithStackTrace("Someone is setting the cache control: " + value);
        }
    }

    /**
     * Prevents blank {@code Content-Security-Policy} headers from being added when CSP protection is active.
     *
     * @param key   String the header name
     * @param value String the header value
     */
    @Override
    public void addHeader(String key, String value) {
        if (hasFixedRobotsHeader(key)) {
            return;
        }
        if (this.invariantCsp != null
                && ResponseDefaultsFilter.isContentSecurityPolicyHeader(key)
                && (value == null || value.isBlank())) {
            return;
        }
        super.addHeader(key, value);
    }

    /** {@inheritDoc} */
    @Override
    public void reset() {
        super.reset();
        if (this.onReset != null) {
            this.onReset.run();
        }
    }
}
