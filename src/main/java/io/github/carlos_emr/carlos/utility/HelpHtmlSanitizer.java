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
 */
package io.github.carlos_emr.carlos.utility;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

/**
 * Sanitizes administrator-configured rich help HTML ({@code resource_helpHtml})
 * using a strict Jsoup tag and protocol allowlist before persistence or display.
 *
 * <p>Preserves safe rich-text formatting produced by the Help Link Setting editor
 * (paragraphs, headings, emphasis, strikethrough, lists, relative links, and
 * {@code http}/{@code https}/{@code mailto} links) while stripping scripts, embedded
 * objects, images, inline event handlers, {@code style} attributes, and unsafe URI
 * schemes such as {@code javascript:} and {@code data:}.</p>
 *
 * @see io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager
 * @since 2026-12-04
 */
public final class HelpHtmlSanitizer {

    /** Character capacity of the clinic help property in the database. */
    public static final int MAX_STORED_CHARACTERS = 2_000;

    private static final String RELATIVE_LINK_BASE_URI = "https://carlos.invalid/";

    private static final Safelist STORED_HTML_SAFELIST = Safelist.basic()
            .removeTags("img")
            .removeProtocols("a", "href", "ftp")
            .removeEnforcedAttribute("a", "rel")
            .addTags("s", "del", "hr", "h1", "h2", "h3", "h4", "h5", "h6", "div")
            .preserveRelativeLinks(true);
    private static final Safelist DISPLAY_HTML_SAFELIST = new Safelist(STORED_HTML_SAFELIST)
            .addEnforcedAttribute("a", "rel", "noopener noreferrer");

    private HelpHtmlSanitizer() {
        // Utility class
    }

    /**
     * Sanitizes the supplied help HTML markup against the allowed rich-text safelist.
     *
     * @param html String the raw HTML markup to sanitize (may be {@code null})
     * @return String sanitized HTML safe for rendering inside the clinic help panel,
     * or an empty string if {@code html} is {@code null} or blank
     */
    public static String sanitize(String html) {
        return clean(html, DISPLAY_HTML_SAFELIST);
    }

    /**
     * Returns sanitized editor markup without adding display-only link attributes.
     *
     * @param html the editor markup, which may be {@code null}
     * @return markup ready for the storage size check
     */
    public static String sanitizeForStorage(String html) {
        return clean(html, STORED_HTML_SAFELIST);
    }

    /**
     * Checks whether sanitized markup fits the database column.
     *
     * @param html the non-null result of {@link #sanitizeForStorage(String)}
     * @return whether the markup can be stored without truncation
     */
    public static boolean fitsInStorage(String html) {
        return html.codePointCount(0, html.length()) <= MAX_STORED_CHARACTERS;
    }

    private static String clean(String html, Safelist safelist) {
        if (html == null || html.isBlank()) {
            return "";
        }
        return Jsoup.clean(html, RELATIVE_LINK_BASE_URI, safelist,
                new Document.OutputSettings().prettyPrint(false));
    }
}
