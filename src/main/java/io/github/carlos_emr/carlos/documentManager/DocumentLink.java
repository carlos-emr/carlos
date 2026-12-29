/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Colcamex Resources Inc, GPL-3.0-or-later.
 */
package io.github.carlos_emr.carlos.documentManager;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * URL normalization and stored-HTML generation for Document Manager "Add Link" documents.
 *
 * <p>An Add Link document is stored as a small HTML page in {@code document.docxml} and served
 * back through {@code ManageDocumentController} as stored HTML. The URL the user typed therefore ends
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

    /**
     * The {@code http://} the former Add Link put in front of an address that did not contain it,
     * which turned every {@code https://} link into {@code http://https://...} (issue #3949). It
     * was added before any trimming, so stray leading whitespace may sit between the two.
     */
    private static final Pattern LEGACY_ADDED_PREFIX =
            Pattern.compile("^http://[\\x00-\\x20]*(?=https?:[/\\\\])", Pattern.CASE_INSENSITIVE);

    /** A web scheme and the slashes or backslashes browsers skip after it (ASCII-only matching). */
    private static final Pattern WEB_SCHEME_AND_SLASHES = Pattern.compile("^(https?:)[/\\\\]+", Pattern.CASE_INSENSITIVE);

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

    private static final String HEX_DIGITS = "0123456789ABCDEF";

    /** Percent-encodes UTF-8 bytes without Unicode normalization or double-encoding existing escapes. */
    private static String encodeNonAscii(String value) {
        StringBuilder encoded = new StringBuilder(value.length());
        for (byte octet : value.getBytes(StandardCharsets.UTF_8)) {
            int unsigned = octet & 0xff;
            if (unsigned < 128) {
                encoded.append((char) unsigned);
            } else {
                encoded.append('%').append(HEX_DIGITS.charAt(unsigned >>> 4)).append(HEX_DIGITS.charAt(unsigned & 15));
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

    private static final String LEGACY_NOTICE_PREFIX = "<!DOCTYPE html>\n"
            + "<html><head>\n"
            + "<meta charset=\"UTF-8\">\n"
            + "</head><body>\n"
            + "<p>";
    private static final String LEGACY_NOTICE_MIDDLE = "</p>\n<p><code>";
    private static final String LEGACY_NOTICE_SUFFIX = "</code></p>\n</body></html>";

    /**
     * Rewrites the former Add Link format as a validated, script-free redirect.
     *
     * <p>The former page navigated with {@code window.location='...'}, so the stored text is the
     * body of a JavaScript string literal, and the browser finished the job: it decoded the
     * literal's escapes, dropped tabs and line breaks, read a backslash in the path as a slash and
     * percent-encoded spaces, quotes, braces and the like. {@link #normalizeUrl(String)} refuses
     * those characters in what a user types, so the stored address is first given the browser's
     * treatment, and the {@code http://} the former action put in front of every {@code https://}
     * address is removed. The result is then validated like any new link.</p>
     *
     * @param html String a stored {@code docxml} (may be {@code null})
     * @return the redirect page, or empty when {@code html} is not the whole former format or its
     *         address is not an acceptable web link; see {@link #legacyLinkNoticeHtml}
     */
    public static Optional<String> upgradeLegacyRedirectHtml(String html) {
        return legacyLiteral(html)
                .map(DocumentLink::decodeLegacyStringLiteral)
                .map(DocumentLink::repairLegacyAddress)
                .flatMap(DocumentLink::normalizeUrl)
                .map(DocumentLink::toRedirectHtml);
    }

    /**
     * Builds the page shown for a former Add Link page whose address cannot be made a redirect.
     *
     * <p>Its script cannot run in the sandboxed document viewer, so without this the link would
     * open as a blank page. The page states {@code message} and shows the saved address as text;
     * it is not made a link, because it did not pass {@link #normalizeUrl(String)}.</p>
     *
     * @param html String a stored {@code docxml} (may be {@code null})
     * @param message String the explanation to show, in the user's language
     * @return the script-free page, or empty when {@code html} is not the whole former format
     */
    public static Optional<String> legacyLinkNoticeHtml(String html, String message) {
        return legacyLiteral(html).map(literal -> {
            String decoded = decodeLegacyStringLiteral(literal);
            return LEGACY_NOTICE_PREFIX + SafeEncode.forHtmlContent(message) + LEGACY_NOTICE_MIDDLE
                    + SafeEncode.forHtmlContent(decoded != null ? decoded : literal) + LEGACY_NOTICE_SUFFIX;
        });
    }

    /** The string literal body of a whole former Add Link page, or empty for any other text. */
    private static Optional<String> legacyLiteral(String html) {
        if (html == null || !html.startsWith(LEGACY_REDIRECT_PREFIX) || !html.endsWith(LEGACY_REDIRECT_SUFFIX)
                || html.length() < LEGACY_REDIRECT_PREFIX.length() + LEGACY_REDIRECT_SUFFIX.length()) {
            return Optional.empty();
        }
        return Optional.of(html.substring(LEGACY_REDIRECT_PREFIX.length(),
                html.length() - LEGACY_REDIRECT_SUFFIX.length()));
    }

    /**
     * Decodes a single-quoted JavaScript string literal body as the browser did, or answers
     * {@code null} when the former script could not have run it (an unescaped quote or line
     * break, or a dangling backslash) or it uses an octal escape, which is not decoded here.
     */
    private static String decodeLegacyStringLiteral(String literal) {
        StringBuilder decoded = new StringBuilder(literal.length());
        int length = literal.length();
        int index = 0;
        while (index < length) {
            char current = literal.charAt(index++);
            if (current == '\'' || current == '\n' || current == '\r') {
                return null;
            }
            if (current != '\\') {
                decoded.append(current);
                continue;
            }
            if (index == length) {
                return null;
            }
            char escape = literal.charAt(index++);
            switch (escape) {
                case 'b' -> decoded.append('\b');
                case 'f' -> decoded.append('\f');
                case 'n' -> decoded.append('\n');
                case 'r' -> decoded.append('\r');
                case 't' -> decoded.append('\t');
                case 'v' -> decoded.append('\u000B');
                case '0' -> {
                    if (index < length && literal.charAt(index) >= '0' && literal.charAt(index) <= '9') {
                        return null;
                    }
                    decoded.append('\0');
                }
                case '1', '2', '3', '4', '5', '6', '7', '8', '9' -> {
                    return null;
                }
                case 'x' -> {
                    int value = hexValue(literal, index, index + 2);
                    if (value < 0) {
                        return null;
                    }
                    decoded.append((char) value);
                    index += 2;
                }
                case 'u' -> {
                    if (index < length && literal.charAt(index) == '{') {
                        int close = literal.indexOf('}', index + 1);
                        int value = close < 0 ? -1 : hexValue(literal, index + 1, close);
                        if (value < 0) {
                            return null;
                        }
                        decoded.appendCodePoint(value);
                        index = close + 1;
                    } else {
                        int value = hexValue(literal, index, index + 4);
                        if (value < 0) {
                            return null;
                        }
                        decoded.append((char) value);
                        index += 4;
                    }
                }
                // A backslash before a line break continues the literal on the next line.
                case '\n', '\u2028', '\u2029' -> { }
                case '\r' -> {
                    if (index < length && literal.charAt(index) == '\n') {
                        index++;
                    }
                }
                default -> decoded.append(escape);
            }
        }
        return decoded.toString();
    }

    /** The code point spelled by hex digits {@code [from, to)}, or -1 when absent, not hex or past U+10FFFF. */
    private static int hexValue(String text, int from, int to) {
        if (from >= to || to > text.length()) {
            return -1;
        }
        int value = 0;
        for (int index = from; index < to; index++) {
            char current = text.charAt(index);
            int digit = current < 128 ? Character.digit(current, 16) : -1;
            if (digit < 0) {
                return -1;
            }
            value = value * 16 + digit;
            if (value > Character.MAX_CODE_POINT) {
                return -1;
            }
        }
        return value;
    }

    /**
     * Gives a decoded former address the treatment the browser gave it on navigation: leading and
     * trailing control characters and spaces are dropped, tabs and line breaks removed, the
     * {@code http://} the former action added in front of a web address removed, the slashes after
     * a web scheme made two, a backslash in the path read as a slash, and every character a
     * {@link URI} refuses after the host percent-encoded as UTF-8. The host is left as it is.
     * Answers {@code null} for text that cannot be encoded as UTF-8, such as a lone surrogate a
     * stored Unicode escape can spell. It is applied through {@link Optional#map}, so it never sees
     * {@code null}.
     */
    private static String repairLegacyAddress(String address) {
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(address)) {
            return null;
        }
        int start = 0;
        int end = address.length();
        while (start < end && address.charAt(start) <= ' ') {
            start++;
        }
        while (end > start && address.charAt(end - 1) <= ' ') {
            end--;
        }
        StringBuilder trimmed = new StringBuilder(end - start);
        for (int index = start; index < end; index++) {
            char current = address.charAt(index);
            if (current != '\t' && current != '\n' && current != '\r') {
                trimmed.append(current);
            }
        }
        String candidate = LEGACY_ADDED_PREFIX.matcher(trimmed).replaceFirst("");
        candidate = WEB_SCHEME_AND_SLASHES.matcher(candidate).replaceFirst("$1//");

        Matcher scheme = EXPLICIT_SCHEME.matcher(candidate);
        int hostStart = scheme.find() && candidate.startsWith("//", scheme.end()) ? scheme.end() + 2
                : candidate.startsWith("//") ? 2 : 0;
        int hostEnd = hostStart;
        while (hostEnd < candidate.length() && "/\\?#".indexOf(candidate.charAt(hostEnd)) < 0) {
            hostEnd++;
        }

        StringBuilder repaired = new StringBuilder(candidate.length() + 16).append(candidate, 0, hostEnd);
        char part = 'p'; // p: path, q: query, f: fragment
        for (int index = hostEnd; index < candidate.length(); ) {
            int codePoint = candidate.codePointAt(index);
            index += Character.charCount(codePoint);
            if (codePoint == '?' && part == 'p') {
                part = 'q';
                repaired.append('?');
            } else if (codePoint == '#' && part != 'f') {
                part = 'f';
                repaired.append('#');
            } else if (codePoint == '\\' && part == 'p') {
                repaired.append('/');
            } else if (codePoint == '%' && hexValue(candidate, index, index + 2) >= 0) {
                repaired.append('%');
            } else if (codePoint > 0x20 && codePoint < 0x7F && " \"<>\\^`{|}%#".indexOf(codePoint) < 0
                    && !(part == 'p' && (codePoint == '[' || codePoint == ']'))) {
                repaired.append((char) codePoint);
            } else {
                for (byte octet : new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8)) {
                    repaired.append('%').append(HEX_DIGITS.charAt((octet & 0xff) >>> 4))
                            .append(HEX_DIGITS.charAt(octet & 15));
                }
            }
        }
        return repaired.toString();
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
