/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.util.Vector;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.codec.binary.Base64;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Entities;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderRequest;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.dto.HtmlPdfRenderSource;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * HTML-to-PDF conversion utility for Messenger and legacy callers.
 *
 * <p>Provides multiple entry points for converting HTML content (from strings, URIs, or JSP
 * output) into PDF documents. Uses Jsoup for HTML parsing and XHTML cleanup, then hands the
 * document to {@link HtmlPdfRenderService}, which renders it with Flying Saucer on US Letter
 * pages, makes no network request, and prints a plainer version of a document it cannot lay out
 * rather than none at all.</p>
 *
 * @deprecated Unsafe with potential memory leaks. Consider using
 *     {@link io.github.carlos_emr.carlos.documentManager.ConvertToEdoc} for HTML-to-PDF conversion.
 * @since 2005-07-17
 */
@Deprecated
public class Doc2PDF {
    private static Logger logger = MiscUtils.getLogger();
    /**
     * Sends an HTTP 500 error response if the response has not yet been committed.
     * Used by PDF generation methods to signal failure to the client instead of
     * returning a blank page.
     */
    private static void sendErrorIfPossible(HttpServletResponse response) {
        try {
            if (response != null && !response.isCommitted()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "PDF generation failed");
            }
        } catch (IOException ioEx) {
            logger.error("Could not send error response: {}", LogSafe.exceptionTrace(ioEx));
        }
    }

    /**
     * Configure Jsoup document for XHTML output compatible with Flying Saucer ITextRenderer.
     * This ensures consistent HTML cleaning across all PDF conversion methods.
     *
     * @param doc The Jsoup document to configure
     * @since 2026-01-29
     */
    private static void configureJsoupForXhtml(org.jsoup.nodes.Document doc) {
        doc.outputSettings()
            .syntax(org.jsoup.nodes.Document.OutputSettings.Syntax.xml)
            .escapeMode(Entities.EscapeMode.xhtml)
            .prettyPrint(false);  // Critical: prevents whitespace issues in Flying Saucer XML parser
    }

    /**
     * Renders HTML to PDF through {@link HtmlPdfRenderService}, as a Messenger document.
     *
     * <p>The service removes scripts and comments, replaces form controls and images it cannot use,
     * fetches nothing over the network and reads local files only from the web root (the base URL),
     * {@code java.io.tmpdir} and Catalina's work directory. If it cannot lay the document out it prints
     * a plainer version, with a note on the page, and only a document it cannot print at all fails.</p>
     *
     * @param html String containing the HTML content to render
     * @param os OutputStream to write the PDF to
     * @param baseUrl String optional base URL for resolving relative resources (e.g. {@code file:///path/to/webapp/}), or null
     * @throws PDFGenerationException if the HTML is blank or cannot be converted to PDF
     * @throws IOException if the PDF cannot be written to {@code os}
     * @since 2026-03-04
     */
    private static void renderWithFlyingSaucer(String html, OutputStream os, String baseUrl) throws PDFGenerationException, IOException {
        Path root = webRootOf(baseUrl);
        Set<Path> allowed = new LinkedHashSet<>();
        if (root != null) {
            allowed.add(root);
        }
        addDirectory(allowed, System.getProperty("java.io.tmpdir"));
        String catalinaBase = System.getProperty("catalina.base");
        if (catalinaBase != null && !catalinaBase.isBlank()) {
            addDirectory(allowed, Path.of(catalinaBase, "work").toString());
        }
        HtmlPdfRenderService service = SpringUtils.getBean(HtmlPdfRenderService.class);
        service.render(new HtmlPdfRenderRequest(html, root, List.copyOf(allowed), HtmlPdfRenderSource.MESSENGER)).writeTo(os);
    }

    /** The directory of a {@code file://} base URL as an absolute, normalised path; {@code null} for none or for a root. */
    private static Path webRootOf(String baseUrl) {
        String prefix = "file://";
        if (baseUrl == null || !baseUrl.startsWith(prefix)) {
            return null;
        }
        return usableDirectory(baseUrl.substring(prefix.length()));
    }

    private static void addDirectory(Set<Path> allowed, String directory) {
        Path path = usableDirectory(directory);
        if (path != null) {
            allowed.add(path);
        }
    }

    private static Path usableDirectory(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            Path path = Path.of(text).toAbsolutePath().normalize();
            return path.getParent() == null ? null : path;
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /**
     * Converts an HTML string to PDF and writes it to the HTTP response.
     * Uses Jsoup for HTML parsing with UTF-8 encoding and XHTML output.
     *
     * @param request HttpServletRequest containing request context (protocol, host, port)
     * @param response HttpServletResponse to write the PDF to (sets Content-Type: application/pdf)
     * @param docText String containing the HTML content to convert
     * @throws RuntimeException if PDF conversion fails
     * @since 2026-01-29
     */
    public static void parseString2PDF(HttpServletRequest request, HttpServletResponse response, String docText) {

        try {
            requirePrintableText(docText);

            // Parse and clean HTML with Jsoup (handles UTF-8 internally)
            org.jsoup.nodes.Document doc = Jsoup.parse(docText);
            configureJsoupForXhtml(doc);

            String cleanHtml = doc.html();

            PrintPDFFromHTMLString(response, AddAbsoluteTag(request, cleanHtml, ""), getFileBaseUrl(request));

        } catch (Exception e) {
            logger.error("Failed to convert HTML string to PDF: {}", LogSafe.exceptionTrace(e));
            sendErrorIfPossible(response);
        }

    }

    /**
     * Converts an HTML string to binary PDF format (Base64-encoded).
     * Uses Jsoup for HTML parsing with UTF-8 encoding and XHTML output.
     *
     * @param request HttpServletRequest containing request context (protocol, host, port)
     * @param response HttpServletResponse (not used but maintained for API compatibility)
     * @param docText String containing the HTML content to convert
     * @return String Base64-encoded PDF binary data, or null if conversion fails
     * @since 2026-01-29
     */
    public static String parseString2Bin(HttpServletRequest request, HttpServletResponse response, String docText) {

        try {
            requirePrintableText(docText);

            // Parse and clean HTML with Jsoup (handles UTF-8 internally)
            org.jsoup.nodes.Document doc = Jsoup.parse(docText);
            configureJsoupForXhtml(doc);

            String cleanHtml = doc.html();

            String testFile = GetPDFBin(response, AddAbsoluteTag(request, cleanHtml, ""), getFileBaseUrl(request));

            return testFile;

        } catch (Exception e) {
            logger.error("Failed to convert HTML string to Base64 PDF binary: {}", LogSafe.exceptionTrace(e));
            return null;
        }

    }

    /**
     * Jsoup turns even an empty string into a document with a head and a body, which would then print as a
     * blank page; a string with nothing in it is a failure here, as it is for the render service.
     *
     * @throws IllegalArgumentException if the text is null or only white space
     */
    private static void requirePrintableText(String docText) {
        if (docText == null || docText.isBlank()) {
            throw new IllegalArgumentException("There is no HTML to convert to PDF");
        }
    }

    /**
     * Saves binary PDF data to a file on disk.
     *
     * @param fileName String the output file path
     * @param docBin String the binary PDF data to write
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public static void SavePDF2File(String fileName, String docBin) {
        try (FileOutputStream ostream = new FileOutputStream(PathValidationUtils.resolveTrustedPath(new File(fileName)));
             ObjectOutputStream p = new ObjectOutputStream(ostream)) {
            p.writeBytes(docBin);
            p.flush();
        } catch (IOException ioe) {
            logger.error("Failed to save PDF to file: {}", LogSafe.exceptionTrace(ioe));
        }
    }

    /**
     * Converts an HTML string to a Base64-encoded PDF through {@link HtmlPdfRenderService}.
     *
     * @param response HttpServletResponse unused but maintained for API compatibility
     * @param docText String the HTML content to convert
     * @param baseUrl String optional {@code file://} base URL for resolving relative resources, or null
     * @return String Base64-encoded PDF data, or null if conversion fails
     */
    public static String GetPDFBin(HttpServletResponse response, String docText, String baseUrl) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            renderWithFlyingSaucer(docText, baos, baseUrl);
            return (new String(java.util.Base64.getEncoder().encode(baos.toByteArray())));
        } catch (Exception e) {
            logger.error("Failed to render HTML to Base64 PDF binary: {}", LogSafe.exceptionTrace(e));
        }
        return null;
    }

    /**
     * Decodes a Base64-encoded PDF string and writes it to the HTTP response.
     *
     * @param response HttpServletResponse to write the PDF to
     * @param docBin String Base64-encoded PDF data
     */
    public static void PrintPDFFromBin(HttpServletResponse response, String docBin) {

        try {

            byte[] binDecodedArray = Base64.decodeBase64(docBin.getBytes(StandardCharsets.UTF_8));

            PrintPDFFromBytes(response, binDecodedArray);
            return;

        } catch (Exception e) {
            logger.error("Failed to decode and print Base64 PDF: {}", LogSafe.exceptionTrace(e));
            sendErrorIfPossible(response);
        }

    }

    /**
     * Writes raw PDF bytes to the HTTP response with appropriate headers.
     *
     * <p>Sets no-cache headers and {@code application/pdf} content type before
     * streaming the byte array to the response output.</p>
     *
     * @param response HttpServletResponse to write the PDF to
     * @param docBytes byte[] the raw PDF document bytes
     */
    public static void PrintPDFFromBytes(HttpServletResponse response, byte[] docBytes) {

        try {
            // setting some response headers
            response.setHeader("Expires", "0");
            response.setHeader("Cache-Control", "must-revalidate, post-check=0, pre-check=0");
            response.setHeader("Pragma", "public");

            // setting the content type
            response.setContentType("application/pdf");

            OutputStream o = response.getOutputStream();
            response.setContentLength(docBytes.length);

            InputStream is = new BufferedInputStream(new ByteArrayInputStream(docBytes));

            byte[] buf = new byte[32 * 1024]; // 32k buffer

            int nRead = 0;
            while ((nRead = is.read(buf)) != -1) {
                o.write(buf, 0, nRead);
            }

            o.flush();
            o.close(); // *important* to ensure no more jsp output
            return;
        } catch (Exception e) {
            logger.error("Failed to write PDF bytes to HTTP response: {}", LogSafe.exceptionTrace(e));
            sendErrorIfPossible(response);
        }

    }

    /**
     * Converts an HTML string to PDF through {@link HtmlPdfRenderService} and writes it to the HTTP response.
     *
     * @param response HttpServletResponse to write the PDF to
     * @param docText String the HTML content to convert and serve
     * @param baseUrl String optional {@code file://} base URL for resolving relative resources, or null
     */
    public static void PrintPDFFromHTMLString(HttpServletResponse response, String docText, String baseUrl) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            renderWithFlyingSaucer(docText, baos, baseUrl);
            PrintPDFFromBytes(response, baos.toByteArray());
        } catch (Exception e) {
            logger.error("Failed to render HTML string to PDF: {}", LogSafe.exceptionTrace(e));
            sendErrorIfPossible(response);
        }
    }

    /**
     * Strips leading slashes from {@code src} attributes so they become relative paths
     * that Flying Saucer resolves against the {@code file://} base URL passed to
     * {@link #renderWithFlyingSaucer}.
     *
     * <p>Note: The method name {@code AddAbsoluteTag} is a legacy artifact. The original
     * implementation constructed absolute HTTP URLs from src attributes; the current
     * implementation strips leading slashes so paths resolve relatively against a
     * {@code file://} base URL, which avoids HTTP requests blocked by
     * the render service.</p>
     *
     * @param request HttpServletRequest unused, retained for API compatibility with existing callers
     * @param docText String the HTML content with potentially absolute src attributes
     * @param uri String the original URI (unused in current implementation)
     * @return String the HTML with src attributes cleaned for local file resolution
     */
    public static String AddAbsoluteTag(HttpServletRequest request, String docText, String uri) {

        // Strip leading slashes from src attributes so they become relative paths
        // that Flying Saucer resolves against the file:// base URL
        docText = docText.replaceAll("src='/", "src='");
        docText = docText.replaceAll("src=\"/", "src=\"");
        docText = docText.replaceAll("src=/", "src=");

        return docText;
    }

    /**
     * Builds a {@code file://} base URL from the servlet context's real path on disk.
     * Used as the base URL for Flying Saucer so it resolves relative resource paths
     * (images, CSS) from the deployed webapp directory.
     *
     * @param request HttpServletRequest providing access to the servlet context
     * @return String the {@code file://} base URL, or null if the real path cannot be determined
     */
    static String getFileBaseUrl(HttpServletRequest request) {
        String realPath = request.getServletContext().getRealPath("/");
        if (realPath == null) {
            return null;
        }
        if (!realPath.endsWith("/")) {
            realPath += "/";
        }
        return "file://" + realPath;
    }

    /**
     * Extracts all values between matching XML tags from a string.
     *
     * <p>Performs simple string-based XML parsing to find all occurrences of
     * {@code <section>value</section>} and returns the values. Does not handle
     * self-closing tags ({@code <section />}).</p>
     *
     * @param xml String the XML content to parse
     * @param section String the tag name to search for
     * @return Vector of String values found between matching tags
     * @throws Exception if a closing tag is missing or appears before the opening tag
     */
    public static Vector getXMLTagValue(String xml, String section) throws Exception {
        String xmlString = xml;

        Vector v = new Vector();
        String beginTagToSearch = "<" + section + ">";
        String endTagToSearch = "</" + section + ">";

        // Look for the first occurrence of begin tag
        int index = xmlString.indexOf(beginTagToSearch);

        while (index != -1) {
            // Look for end tag
            // DOES NOT HANDLE <section Blah />
            int lastIndex = xmlString.indexOf(endTagToSearch);

            // Make sure there is no error
            if ((lastIndex == -1) || (lastIndex < index)) throw new Exception("Parse Error");

            // extract the substring
            String subs = xmlString.substring((index + beginTagToSearch.length()), lastIndex);

            // Add it to our list of tag values
            v.addElement(subs);

            // Try it again. Narrow down to the part of string which is not 
            // processed yet.
            try {
                xmlString = xmlString.substring(lastIndex + endTagToSearch.length());
            } catch (Exception e) {
                xmlString = "";
            }

            // Start over again by searching the first occurrence of the begin tag 
            // to continue the loop.

            index = xmlString.indexOf(beginTagToSearch);
        }

        return v;
    }

}
