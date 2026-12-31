/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from ManageDocument2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager;

import java.io.IOException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.HtmlResponse;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sends a stored document so that nothing in it can act as a page of CARLOS. A document can come from anywhere: a fax,
 * an upload, another system.
 *
 * @since 2026-12-31
 */
public final class StoredDocumentResponse {

    private static final String POLICY = "Content-Security-Policy";

    /**
     * Every "JavaScript MIME type essence" of the WHATWG MIME Sniffing standard. A browser runs a
     * same-origin {@code <script src>} served with any of them, {@code nosniff} included.
     */
    private static final Set<String> SCRIPTS = Set.of(
            "application/ecmascript", "application/javascript", "application/x-ecmascript",
            "application/x-javascript", "text/ecmascript", "text/javascript", "text/javascript1.0",
            "text/javascript1.1", "text/javascript1.2", "text/javascript1.3", "text/javascript1.4",
            "text/javascript1.5", "text/jscript", "text/livescript", "text/x-ecmascript",
            "text/x-javascript");

    /** Other types that a browser shows as a page of their own, besides all that end in {@code +xml}. */
    private static final Set<String> MARKUP = Set.of("text/xml", "application/xml", "text/xsl", "multipart/related",
            "message/rfc822", "application/html");

    private StoredDocumentResponse() {
    }

    /** Whether the document is a text that is stored with its description, so that it can be shown without a file. */
    public static boolean hasTextOfItsOwn(Document document) {
        return StringUtils.isNotBlank(document.getDocxml()) && !Document.isEconsultImportMarker(document.getDocxml());
    }

    /**
     * @param content what is in the file of the document; is not needed if the document
     *                {@link #hasTextOfItsOwn has a text of its own}
     */
    public static void write(Document document, byte[] content, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (hasTextOfItsOwn(document)) {
            writeText(document, request, response);
            return;
        }
        String type = StringUtils.defaultIfBlank(document.getContenttype(), "application/octet-stream").trim();
        String mediaType = mediaType(type);
        boolean active = mediaType.endsWith("+xml") || MARKUP.contains(mediaType) || SCRIPTS.contains(mediaType);
        if (active) {
            response.setHeader(POLICY, "sandbox");
        }
        // Active markup is offered as a download; everything else keeps its inline display.
        // A filed incoming PDF is stored under a unique name; offer the name it arrived with.
        response.setHeader("Content-Disposition", ContentDispositionHeader.build(active ? "attachment" : "inline",
                IncomingDocumentStorageName.displayName(document.getDocfilename()), "document"));
        if ("text/html".equals(mediaType)) {
            writeInFrame(response, HtmlResponse.decodeStoredHtml(type, content));
            return;
        }
        response.setContentType(type);
        response.setContentLength(content.length);
        response.getOutputStream().write(content); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- a stored document with its own type, nosniff, and a sandbox for active markup
    }

    /** A page written in CARLOS, or an address that was stored as a document. */
    private static void writeText(Document document, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String html = document.getDocxml();
        // Generated Add Link pages contain only a validated top-level redirect, which the frame would refuse.
        // The stored name carries EDoc's save timestamp in front of "link".
        if (DocumentLink.isStoredLinkFileName(document.getDocfilename())) {
            String stored = html;
            Optional<String> upgraded = DocumentLink.upgradeLegacyRedirectHtml(stored);
            // A former link page's script cannot run in the sandboxed viewer, so one whose
            // address cannot be made a redirect would open blank: show its address instead.
            html = upgraded.or(() -> DocumentLink.legacyLinkNoticeHtml(stored,
                    LocaleUtils.getMessage(request, "dms.link.legacyUnopenable"))).orElse(stored);
            if (DocumentLink.isGeneratedRedirectHtml(html)) {
                response.setHeader(POLICY, DocumentLink.LINK_REDIRECT_CSP);
                request.setAttribute(EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE, Boolean.TRUE);
                HtmlResponse.writeStoredHtml(response, HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, html);
                return;
            }
        }
        writeInFrame(response, html);
    }

    /**
     * Keeps the popup in the application origin so the logout listener can close it.
     *
     * <p>The stored body runs in an iframe whose sandbox grants only {@code allow-same-origin}:
     * no scripts, forms, popups, plugins or top-level navigation, so stored markup stays inert.
     * Same-origin access exists only so this viewer's own script can size the frame to the
     * document. A fixed viewport-sized frame prints as a single clipped page; a frame as tall
     * as its document prints every page. Sandbox flags persist across navigations inside the
     * frame, so a link followed from the document is just as inert.</p>
     */
    private static void writeInFrame(HttpServletResponse response, String storedHtml) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        String viewer = """
                <!doctype html><html><head><meta charset="utf-8"><title>Document</title>
                <link rel="icon" href="../images/favicon.ico">
                <style>html,body{margin:0;height:100%}#storedDocument{display:block;width:100%;height:100%;border:0}
                @media print{html,body{height:auto}}</style></head><body>
                <iframe id="storedDocument" sandbox="allow-same-origin" title="Document" srcdoc="\
                """ + SafeEncode.forHtmlAttribute(storedHtml) + """
                "></iframe>
                <script>(function () {
                  var frame = document.getElementById('storedDocument');
                  function fit() {
                    try {
                      var doc = frame.contentDocument;
                      if (!doc || !doc.documentElement) { return; }
                      var height = Math.max(doc.documentElement.scrollHeight, doc.body ? doc.body.scrollHeight : 0);
                      frame.style.height = Math.max(height, window.innerHeight) + 'px';
                    } catch (e) { /* the frame stays viewport-sized */ }
                  }
                  frame.addEventListener('load', fit);
                  window.addEventListener('beforeprint', fit);
                  window.addEventListener('resize', fit);
                }());</script></body></html>""";
        HtmlResponse.writeStoredHtml(response, HtmlResponse.DEFAULT_HTML_CONTENT_TYPE_WITH_CHARSET, viewer);
    }

    /** The type in lower case without what follows it, such as {@code charset=UTF-8}. */
    // FindSecBugs IMPROPER_UNICODE: Locale.ROOT; compared with closed ASCII lists of media types
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Locale.ROOT; compared with closed ASCII lists of media types")
    private static String mediaType(String contentType) {
        return StringUtils.substringBefore(contentType, ";").trim().toLowerCase(Locale.ROOT);
    }
}
