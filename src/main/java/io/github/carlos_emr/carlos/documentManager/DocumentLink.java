/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Portions adapted from open-osp/Open-O commit cbc04aa297 ("filter only valid URL's"),
 * Colcamex Resources Inc, GPL-2.0-or-later.
 */
package io.github.carlos_emr.carlos.documentManager;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * URL normalization and stored-HTML generation for Document Manager "Add Link" documents.
 *
 * <p>An Add Link document is stored as a small HTML page in {@code document.docxml} and served
 * back through {@code ManageDocument2Action} as stored HTML. The URL the user typed therefore ends
 * up inside markup that the browser executes, so it must be restricted to web schemes and encoded
 * for the context it lands in.</p>
 *
 * <p>Historically the action prepended {@code http://} to anything that did not contain
 * {@code http://} (turning every {@code https://} link into {@code http://https://...}) and
 * concatenated the raw value into {@code window.location='...'}, which allowed quote break-out and
 * {@code javascript:} URLs. See GitHub issue #3949.</p>
 *
 * @since 2026-09-26
 */
public final class DocumentLink {

    /** Suffix appended to the document description so link documents are recognisable in lists. */
    public static final String DESCRIPTION_SUFFIX = " (link)";

    /**
     * The file name Add Link gives the page it stores. {@code EDoc} saves every non-empty file name
     * behind the save's {@code yyyyMMddHHmmss}, so a stored link row is named like
     * {@code 20261207161206link}; see {@link #isStoredLinkFileName(String)}.
     */
    public static final String FILE_NAME = "link";

    private static final Pattern STORED_FILE_NAME = Pattern.compile("(?:\\d{14})?" + FILE_NAME);

    /**
     * Whether {@code filename} is a {@code docfilename} that Add Link stores: {@link #FILE_NAME},
     * with or without {@code EDoc}'s fourteen-digit save timestamp in front. Add HTML pages
     * ({@code ...html}) and any other name are not link pages, whatever their content.
     *
     * @param filename String the document's stored file name (may be {@code null})
     * @return boolean {@code true} only for an Add Link file name
     */
    public static boolean isStoredLinkFileName(String filename) {
        return filename != null && STORED_FILE_NAME.matcher(filename).matches();
    }

    /** ASCII scheme syntax; numeric opaque payloads are still explicit schemes. */
    private static final Pattern EXPLICIT_SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.\\-]*:");

    /** ASCII-only case matching avoids Unicode case folding in the scheme allowlist. */
    private static final Pattern WEB_SCHEME = Pattern.compile("https?", Pattern.CASE_INSENSITIVE);

    /** Localhost shorthand uses the same ASCII-only matching as the scheme allowlist. */
    private static final Pattern LOCALHOST = Pattern.compile("localhost", Pattern.CASE_INSENSITIVE);

    private DocumentLink() {
    }

    /**
     * Normalizes a user-entered link to an absolute {@code http}/{@code https} URL.
     *
     * <p>Rules:</p>
     * <ul>
     *   <li>Surrounding whitespace is trimmed; a blank value is rejected.</li>
     *   <li>A value with no scheme gets {@code https://} prepended ({@code //host} gets
     *       {@code https:}); an existing {@code http} or {@code https} URL is preserved rather than prefixed.</li>
     *   <li>Any other scheme ({@code javascript:}, {@code data:}, {@code file:}, {@code mailto:}...)
     *       is rejected. Dotted hosts and localhost with numeric ports are accepted as
     *       address shorthand; other single-label hosts with ports need an explicit web scheme.</li>
     *   <li>The result must parse as a server {@link URI} with a host and a valid port, so characters that
     *       are illegal in a URI (spaces, double quotes, angle brackets, control characters) are
     *       rejected rather than silently rewritten.</li>
     * </ul>
     *
     * @param rawUrl the value from the Add Link form; may be {@code null}
     * @return the normalized ASCII URL, or empty when the value is not an acceptable web link
     */
    public static Optional<String> normalizeUrl(String rawUrl) {
        if (rawUrl == null) {
            return Optional.empty();
        }
        String candidate = rawUrl.strip();
        if (candidate.isEmpty() || !StandardCharsets.UTF_8.newEncoder().canEncode(candidate)) {
            return Optional.empty();
        }
        if (candidate.startsWith("//")) {
            candidate = "https:" + candidate;
        } else if (!EXPLICIT_SCHEME.matcher(candidate).find() || hasHostAndNumericPort(candidate)) {
            candidate = "https://" + candidate;
        }

        URI uri;
        try {
            uri = new URI(candidate).parseServerAuthority();
        } catch (URISyntaxException e) {
            return Optional.empty();
        }

        String scheme = uri.getScheme();
        if (scheme == null || !WEB_SCHEME.matcher(scheme).matches()
                || uri.isOpaque() || uri.getHost() == null || uri.getPort() > 65535) {
            return Optional.empty();
        }

        // Use fixed ASCII schemes. Do not case-fold untrusted Unicode or normalize
        // Unicode path/query text: canonically equivalent spellings can name distinct resources.
        String normalizedScheme = scheme.length() == 5 ? "https" : "http";
        return Optional.of(normalizedScheme + encodeNonAscii(candidate.substring(scheme.length())));
    }

    /**
     * Recognizes dotted-host/localhost port shorthand in linear time and constant stack space.
     * URI's server parser remains responsible for validating host labels and the port range.
     * Other single-label prefixes remain explicit schemes; a port cannot contain user info.
     */
    private static boolean hasHostAndNumericPort(String candidate) {
        int colon = candidate.indexOf(':');
        if (colon < 1) return false;
        String host = candidate.substring(0, colon);
        if (!LOCALHOST.matcher(host).matches() && host.indexOf('.') < 0) return false;
        int index = colon + 1;
        int portStart = index;
        while (index < candidate.length()) {
            char current = candidate.charAt(index);
            if (current == '/' || current == '?' || current == '#') break;
            if (current < '0' || current > '9') return false;
            index++;
        }
        return index > portStart;
    }

    /** Percent-encodes UTF-8 bytes without Unicode normalization or double-encoding existing escapes. */
    private static String encodeNonAscii(String value) {
        StringBuilder encoded = new StringBuilder(value.length());
        final String hex = "0123456789ABCDEF";
        for (byte octet : value.getBytes(StandardCharsets.UTF_8)) {
            int unsigned = octet & 0xff;
            if (unsigned < 128) {
                encoded.append((char) unsigned);
            } else {
                encoded.append('%').append(hex.charAt(unsigned >>> 4)).append(hex.charAt(unsigned & 15));
            }
        }
        return encoded.toString();
    }

    /**
     * Strict no-script Content-Security-Policy for unmodified {@link #toRedirectHtml(String)} pages.
     * Bare {@code sandbox} disables {@code <meta http-equiv="refresh">} in Chromium; this policy
     * blocks all scripts, styles, subresources, forms, and base-URI overrides while permitting
     * top-level meta-refresh link navigation.
     */
    public static final String LINK_REDIRECT_CSP =
            "default-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'self'";

    private static final String REDIRECT_HTML_PREFIX = "<!DOCTYPE html>\n"
            + "<html><head>\n"
            + "<meta charset=\"UTF-8\">\n"
            + "<meta name=\"referrer\" content=\"no-referrer\">\n"
            + "<meta http-equiv=\"refresh\" content=\"0; url=";
    private static final String REDIRECT_HTML_MIDDLE = "\">\n"
            + "</head><body>\n"
            + "<p><a href=\"";
    private static final String LEGACY_REDIRECT_PREFIX =
            "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='";
    private static final String LEGACY_REDIRECT_SUFFIX = "'\n</script>";

    /** Rewrites the former Add Link format as a validated, script-free redirect. */
    public static Optional<String> upgradeLegacyRedirectHtml(String html) {
        if (html == null || !html.startsWith(LEGACY_REDIRECT_PREFIX) || !html.endsWith(LEGACY_REDIRECT_SUFFIX)) {
            return Optional.empty();
        }
        String url = html.substring(LEGACY_REDIRECT_PREFIX.length(), html.length() - LEGACY_REDIRECT_SUFFIX.length());
        if (url.indexOf('\'') >= 0) {
            return Optional.empty();
        }
        return normalizeUrl(url).map(DocumentLink::toRedirectHtml);
    }

    /**
     * Builds the stored HTML page for a normalized link.
     *
     * <p>The page navigates with a meta refresh rather than inline script, so it works under a
     * Content-Security-Policy without {@code 'unsafe-inline'}, and it shows a plain anchor as a
     * fallback. The URL is HTML-attribute encoded in both places. {@code no-referrer} keeps the
     * CARLOS document URL (which carries the document id) out of the external site's logs.</p>
     *
     * @param normalizedUrl a value returned by {@link #normalizeUrl(String)}
     * @return the HTML to store as the link document's content
     */
    public static String toRedirectHtml(String normalizedUrl) {
        String attrUrl = SafeEncode.forHtmlAttribute(normalizedUrl);
        String textUrl = SafeEncode.forHtmlContent(normalizedUrl);
        return REDIRECT_HTML_PREFIX + attrUrl
                + REDIRECT_HTML_MIDDLE + attrUrl + "\" rel=\"noopener noreferrer\">" + textUrl + "</a></p>\n"
                + "</body></html>";
    }

    /**
     * Checks whether {@code html} is an exact, unmodified redirect document produced by
     * {@link #toRedirectHtml(String)} for a valid web URL accepted by {@link #normalizeUrl(String)}.
     *
     * @param html String stored {@code docxml} body (may be {@code null})
     * @return boolean {@code true} only when {@code html} matches {@link #toRedirectHtml(String)} byte-for-byte
     */
    public static boolean isGeneratedRedirectHtml(String html) {
        if (html == null || !html.startsWith(REDIRECT_HTML_PREFIX)) {
            return false;
        }
        int endOfUrl = html.indexOf(REDIRECT_HTML_MIDDLE, REDIRECT_HTML_PREFIX.length());
        if (endOfUrl < 0) {
            return false;
        }
        String rawAttrUrl = html.substring(REDIRECT_HTML_PREFIX.length(), endOfUrl);
        String unescapedUrl = rawAttrUrl.replace("&amp;", "&").replace("&#39;", "'");
        Optional<String> normalized = normalizeUrl(unescapedUrl);
        return normalized.isPresent() && toRedirectHtml(normalized.get()).equals(html);
    }
}
