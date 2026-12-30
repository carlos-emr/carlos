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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import java.io.File;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * Stage 5 DOM-scoped legacy URL and image-marker rewriter for the eForm browser PDF pipeline.
 *
 * <p>Preserves document DOCTYPE (Quirks Mode vs Standards Mode) and rewrites asset markers and
 * legacy display-image routes strictly inside HTML resource attributes and {@code <script>}/{@code <style>}
 * {@link DataNode}s — never inside clinical text nodes, {@code <textarea>} bodies, or clinical
 * {@code <input value>} fields. Encoded {@code $%7Boscar_image_path%7D} tokens inside
 * {@code <script>} blocks are deliberately preserved for clinic JS replacement routines.</p>
 *
 * @since 2026-12-19
 */
final class EFormPdfAssetUrlRewriter {

    static final String IMAGE_SERVLET_PATH = "/EFormImageViewForPdfGenerationServlet";
    private static final String LITERAL_IMAGE_MARKER = "${oscar_image_path}";
    private static final String ENCODED_IMAGE_MARKER = "$%7Boscar_image_path%7D";
    private static final String IMAGEFILE_QUERY = "imagefile=";
    private static final String OPTIONAL_STAMPS_SCRIPT = "stamps.js";

    /**
     * Resource-bearing attributes rewritten by Stage 5. Clinical form-value attributes such as
     * {@code value} are deliberately excluded so patient data can never inject asset URLs into
     * render grants; see {@link #isAuthoredAddressAttribute} and {@link #rewriteTemplateInputValues}
     * for the values that the form's author wrote.
     */
    static final Set<String> RESOURCE_ATTRIBUTES = Set.of(
            "background", "data", "href", "poster", "src", "style", "xlink:href");

    /**
     * Filename characters percent-encoded after {@code ?imagefile=} so Tomcat request-target
     * parsing and CSS {@code url(...)} parsing round-trip cleanly. A {@code +} is a space there, as
     * in the viewer, unless {@link #plusBelongsToFileName} finds a file whose name holds the plus.
     */
    private static final String HOSTILE_FILENAME_CHARS = "[]{}|\\^ ()\"'";

    private static final Pattern RELATIVE_DISPLAY_IMAGE_DO =
            Pattern.compile("\\.\\./eform/displayImage\\.do", Pattern.CASE_INSENSITIVE);
    private static final Pattern RELATIVE_DISPLAY_IMAGE =
            Pattern.compile("\\.\\./eform/displayImage(?![A-Za-z0-9._-])", Pattern.CASE_INSENSITIVE);
    private static final Pattern RELATIVE_SHARE =
            Pattern.compile("\\.\\./share/", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEGACY_CONTEXT_DISPLAY_IMAGE = Pattern.compile(
            "(?<![A-Za-z0-9._~:/-])(?:/[A-Za-z0-9._~-]+)?/eform/displayImage(?:\\.do)?(?=\\?|$|[\"'\\s)&;#])",
            Pattern.CASE_INSENSITIVE);
    /** The viewer's own image route, relative to the viewer page; the PDF page has another path. */
    private static final String PAGE_RELATIVE_DISPLAY_IMAGE = "(?:\\./)?displayImage(?:\\.do)?(?=\\?imagefile=)";
    private static final Pattern PAGE_RELATIVE_ADDRESS =
            Pattern.compile("(?<=[\"'`]|(?i:url)\\(\\s{0,9})" + PAGE_RELATIVE_DISPLAY_IMAGE);
    private static final Pattern PAGE_RELATIVE_ADDRESS_AT_START =
            Pattern.compile("^(\\s*)" + PAGE_RELATIVE_DISPLAY_IMAGE);
    private static final Pattern LITERAL_MARKER_PATTERN =
            Pattern.compile("\\$\\{oscar_image_path\\}", Pattern.CASE_INSENSITIVE);
    private static final Pattern ENCODED_MARKER_PATTERN =
            Pattern.compile("\\$%7Boscar_image_path%7D", Pattern.CASE_INSENSITIVE);

    /** A rewritten value that holds the address of one file and nothing else. */
    private static final Pattern WHOLE_ASSET_ADDRESS = Pattern.compile(
            "(?:/[^?#\\s\"'<>]*)?" + IMAGE_SERVLET_PATH + "\\?" + IMAGEFILE_QUERY + "([^&#\\s\"'<>]+)(?:[&#]\\S*)?");

    private EFormPdfAssetUrlRewriter() {
    }

    /**
     * Applies Stage 5 DOM-scoped rewrites, {@code .DoNotPrint} hiding, and optional missing
     * {@code stamps.js} pruning onto a parsed JSoup {@link Document}.
     *
     * @param document             parsed eForm document (preserving original DOCTYPE presence)
     * @param effectiveContextPath normalized effective context path ({@code ""} or {@code "/ctx"})
     */
    static void rewriteDocument(Document document, String effectiveContextPath) {
        String imageServletBase = effectiveContextPath + IMAGE_SERVLET_PATH;
        String imageServletPrefix = imageServletBase + "?" + IMAGEFILE_QUERY;
        String shareBase = effectiveContextPath + "/share/";

        // Before the rewrite, which gives both spellings of the marker the same address.
        EFormAssetReferences.removeEncodedMarkerTwins(document);
        for (Element element : document.getAllElements()) {
            rewriteResourceAttributes(element, imageServletBase, imageServletPrefix, shareBase);
            String tag = element.tagName().toLowerCase(Locale.ROOT);
            if ("script".equals(tag) || "style".equals(tag)) {
                boolean isStyle = "style".equals(tag);
                rewriteDataNodes(element, imageServletBase, imageServletPrefix, shareBase, isStyle);
            }
        }

        // Compare the resolved servlet addresses after legacy routes have been rewritten.
        EFormAssetReferences.duplicateRouteScripts(document, imageServletPrefix).forEach(Element::remove);
        hideDoNotPrintElements(document);
        pruneMissingStampsScript(document);
    }

    /**
     * Rewrites the values of {@code input} elements that hold only the address of a file which the
     * clinic's blank template names as well, for example in a list whose choice a script copies into
     * a hidden field. Any other value may have been typed, so it stays as it is.
     *
     * @param document             parsed eForm document after {@link #rewriteDocument}
     * @param effectiveContextPath normalized effective context path ({@code ""} or {@code "/ctx"})
     * @param blankTemplate        reads the HTML of the blank template, {@code null} when there is
     *                             none; asked only when an input value holds an address
     * @return the files of the rewritten values, for the render grant
     */
    static Set<String> rewriteTemplateInputValues(
            Document document, String effectiveContextPath, Supplier<String> blankTemplate) {
        Set<String> rewrittenFiles = new LinkedHashSet<>();
        Set<String> filesOfTemplate = null;
        for (Element input : document.select("input[value]")) {
            String address = wholeAssetAddress(input.attr("value"), effectiveContextPath);
            if (address == null) {
                continue;
            }
            if (filesOfTemplate == null) {
                filesOfTemplate = templateFiles(blankTemplate.get(), effectiveContextPath);
            }
            String file = EFormPdfPassiveViewProfile.extractFileName(address);
            if (filesOfTemplate.contains(file)) {
                input.attr("value", address);
                rewrittenFiles.add(file);
            }
        }
        return rewrittenFiles;
    }

    /** The files that a blank template names in its addresses, scripts, styles and own field values. */
    private static Set<String> templateFiles(String templateHtml, String effectiveContextPath) {
        if (templateHtml == null || templateHtml.isBlank()) {
            return Set.of();
        }
        Document template = EFormRichTextLetterSanitizer.parseHtmlPreservingStructure(templateHtml);
        rewriteDocument(template, effectiveContextPath);
        Set<String> files = EFormPdfRenderGrantScanner.referencedAssets(template);
        for (Element input : template.select("input[value]")) {
            String address = wholeAssetAddress(input.attr("value"), effectiveContextPath);
            if (address != null) {
                files.add(EFormPdfPassiveViewProfile.extractFileName(address));
            }
        }
        return files;
    }

    /** The render address of a value that is the address of one eForm file, otherwise {@code null}. */
    private static String wholeAssetAddress(String value, String effectiveContextPath) {
        String address = rewriteAddress(value.strip(), effectiveContextPath + IMAGE_SERVLET_PATH,
                effectiveContextPath + "/share/");
        return isWholeAssetAddress(address) ? address : null;
    }

    static boolean isWholeAssetAddress(String value) {
        Matcher address = WHOLE_ASSET_ADDRESS.matcher(value);
        return address.matches() && EFormAssetContentType.forFilename(address.group(1)).isPresent();
    }

    /**
     * Attributes that only the form's author fills and that a script reads an address from. A save
     * writes no submitted text into them.
     */
    static boolean isAuthoredAddressAttribute(Element element, String lowerKey) {
        return lowerKey.startsWith("data-") || ("value".equals(lowerKey) && "option".equals(element.normalName()));
    }

    static boolean isResourceOrEventAttribute(String lowerKey) {
        return RESOURCE_ATTRIBUTES.contains(lowerKey) || isEventHandler(lowerKey);
    }

    static boolean isEventHandler(String lowerKey) {
        return lowerKey.length() > 2 && lowerKey.startsWith("on");
    }

    private static void rewriteResourceAttributes(
            Element element, String imageServletBase, String imageServletPrefix, String shareBase) {
        for (Attribute attr : element.attributes()) {
            String key = attr.getKey();
            String lowerKey = key.toLowerCase(Locale.ROOT);
            String original = attr.getValue();
            if (original == null || original.isEmpty()) {
                continue;
            }
            if (isAuthoredAddressAttribute(element, lowerKey)) {
                String address = rewriteAddress(original.strip(), imageServletBase, shareBase);
                if (isWholeAssetAddress(address)) {
                    element.attr(key, address);
                }
                continue;
            }
            if (!isResourceOrEventAttribute(lowerKey)) {
                continue;
            }
            String rewritten;
            if (isEventHandler(lowerKey)) {
                rewritten = EFormAssetReferences.foldLiteralMarkerLeadingSlash(original);
                rewritten = replaceRelativePaths(rewritten, imageServletBase, shareBase);
                rewritten = LITERAL_MARKER_PATTERN.matcher(rewritten)
                        .replaceAll(Matcher.quoteReplacement(imageServletPrefix));
                rewritten = replaceLegacyDisplayImagePaths(rewritten, imageServletBase);
                rewritten = encodeImageFileParametersInScript(rewritten, imageServletBase);
            } else if ("style".equals(lowerKey)) {
                rewritten = encodeImageFileParametersInCss(
                        expandAddresses(original, imageServletBase, shareBase), imageServletBase);
            } else {
                rewritten = rewriteAddress(original, imageServletBase, shareBase);
            }
            if (!rewritten.equals(original)) {
                element.attr(key, rewritten);
            }
        }
    }

    /** Rewrites an attribute value that is one address. */
    private static String rewriteAddress(String value, String imageServletBase, String shareBase) {
        return encodeImageFileParametersInUrl(expandAddresses(value, imageServletBase, shareBase), imageServletBase);
    }

    private static String expandAddresses(String value, String imageServletBase, String shareBase) {
        String imageServletPrefix = imageServletBase + "?" + IMAGEFILE_QUERY;
        String expanded = EFormAssetReferences.foldMarkerLeadingSlash(value);
        expanded = replaceRelativePaths(expanded, imageServletBase, shareBase);
        expanded = LITERAL_MARKER_PATTERN.matcher(expanded)
                .replaceAll(Matcher.quoteReplacement(imageServletPrefix));
        expanded = ENCODED_MARKER_PATTERN.matcher(expanded)
                .replaceAll(Matcher.quoteReplacement(imageServletPrefix));
        expanded = replaceLegacyDisplayImagePaths(expanded, imageServletBase);
        return PAGE_RELATIVE_ADDRESS_AT_START.matcher(expanded)
                .replaceFirst("$1" + Matcher.quoteReplacement(imageServletBase));
    }

    private static void rewriteDataNodes(
            Element element,
            String imageServletBase,
            String imageServletPrefix,
            String shareBase,
            boolean isStyle) {
        for (DataNode dataNode : element.dataNodes()) {
            String original = dataNode.getWholeData();
            if (original == null || original.isEmpty()) {
                continue;
            }
            // Deliberately use literal-only leading-slash folding and literal-only marker rewriting:
            // $%7Boscar_image_path%7D inside <script> must stay intact for clinic JS routines.
            String rewritten = EFormAssetReferences.foldLiteralMarkerLeadingSlash(original);
            rewritten = replaceRelativePaths(rewritten, imageServletBase, shareBase);
            rewritten = LITERAL_MARKER_PATTERN.matcher(rewritten)
                    .replaceAll(Matcher.quoteReplacement(imageServletPrefix));
            rewritten = replaceLegacyDisplayImagePaths(rewritten, imageServletBase);
            if (isStyle) {
                rewritten = encodeImageFileParametersInCss(rewritten, imageServletBase);
            } else {
                rewritten = encodeImageFileParametersInScript(rewritten, imageServletBase);
            }
            if (!rewritten.equals(original)) {
                dataNode.setWholeData(rewritten);
            }
        }
    }

    private static String replaceRelativePaths(String input, String imageServletBase, String shareBase) {
        String out = RELATIVE_DISPLAY_IMAGE_DO.matcher(input)
                .replaceAll(Matcher.quoteReplacement(imageServletBase));
        out = RELATIVE_DISPLAY_IMAGE.matcher(out)
                .replaceAll(Matcher.quoteReplacement(imageServletBase));
        // Only at the start of an address: "displayImage ? a : b" is program text.
        out = PAGE_RELATIVE_ADDRESS.matcher(out)
                .replaceAll(Matcher.quoteReplacement(imageServletBase));
        out = RELATIVE_SHARE.matcher(out)
                .replaceAll(Matcher.quoteReplacement(shareBase));
        return out;
    }

    private static String replaceLegacyDisplayImagePaths(String input, String imageServletBase) {
        return LEGACY_CONTEXT_DISPLAY_IMAGE.matcher(input)
                .replaceAll(Matcher.quoteReplacement(imageServletBase));
    }

    /**
     * Percent-encodes hostile filename characters following {@code imagefile=} in a whole-URL
     * attribute ({@code src}, {@code href}, {@code background}, etc.), stopping at {@code &} or
     * {@code #}.
     */
    static String encodeImageFileParametersInUrl(String url, String imageServletBase) {
        String marker = imageServletBase + "?";
        int idx = indexOfIgnoreCase(url, marker, 0);
        if (idx < 0) {
            return url;
        }
        StringBuilder out = new StringBuilder(url);
        int searchFrom = 0;
        while ((idx = indexOfIgnoreCase(out, marker, searchFrom)) >= 0) {
            int paramStart = findImageFileValueStart(out, idx + marker.length(), out.length());
            if (paramStart < 0) {
                searchFrom = idx + marker.length();
                continue;
            }
            int paramEnd = findUrlValueEnd(out, paramStart);
            int delta = encodeHostileSlice(out, paramStart, paramEnd, true);
            searchFrom = paramEnd + delta;
        }
        return out.toString();
    }

    /**
     * Percent-encodes hostile filename characters following {@code imagefile=} inside CSS
     * {@code url(...)} values, respecting quoted vs unquoted delimiters.
     */
    static String encodeImageFileParametersInCss(String css, String imageServletBase) {
        String marker = imageServletBase + "?";
        if (indexOfIgnoreCase(css, marker, 0) < 0) {
            return css;
        }
        StringBuilder out = new StringBuilder(css);
        int searchFrom = 0;
        int idx;
        while ((idx = indexOfIgnoreCase(out, marker, searchFrom)) >= 0) {
            char quote = detectOpeningQuote(out, idx, false);
            int paramStart = findImageFileValueStart(out, idx + marker.length(), out.length());
            if (paramStart < 0) {
                searchFrom = idx + marker.length();
                continue;
            }
            int paramEnd = findCssValueEnd(out, paramStart, quote);
            int delta = encodeHostileSlice(out, paramStart, paramEnd, quote != 0);
            searchFrom = paramEnd + delta;
        }
        return out.toString();
    }

    /**
     * Percent-encodes hostile filename characters following {@code imagefile=} in program text, where
     * the text up to the end of the name is the whole name of a file. A form may instead add the name
     * when it runs ({@code '...imagefile=' + name}, <code>`...imagefile=${name}`</code>), also inside
     * markup that it writes; such program text stays as authored.
     */
    private static String encodeImageFileParametersInScript(String script, String imageServletBase) {
        String marker = imageServletBase + "?";
        if (indexOfIgnoreCase(script, marker, 0) < 0) {
            return script;
        }
        StringBuilder out = new StringBuilder(script);
        int searchFrom = 0;
        int idx;
        while ((idx = indexOfIgnoreCase(out, marker, searchFrom)) >= 0) {
            char quote = detectOpeningQuote(out, idx, true);
            int paramStart = findImageFileValueStart(out, idx + marker.length(), out.length());
            if (paramStart < 0) {
                searchFrom = idx + marker.length();
                continue;
            }
            int paramEnd = findScriptValueEnd(out, paramStart, quote);
            int delta = 0;
            if (EFormAssetContentType.forFilename(out.substring(paramStart, paramEnd)).isPresent()) {
                delta = encodeHostileSlice(out, paramStart, paramEnd, quote != 0);
            }
            searchFrom = paramEnd + delta;
        }
        return out.toString();
    }

    private static char detectOpeningQuote(CharSequence text, int markerIndex, boolean inScript) {
        for (int i = markerIndex - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == '"' || c == '\'' || (inScript && c == '`')) {
                return c;
            }
            if (c == '(' || c == '=' || c == ';' || c == '\n' || c == '\r') {
                return 0;
            }
        }
        return 0;
    }

    private static int findImageFileValueStart(CharSequence text, int queryStart, int limit) {
        int pos = queryStart;
        while (pos < limit) {
            if (regionMatchesIgnoreCase(text, pos, IMAGEFILE_QUERY)) {
                return pos + IMAGEFILE_QUERY.length();
            }
            char c = text.charAt(pos);
            if (c == '#' || c == '"' || c == '\'' || c == ')' || Character.isWhitespace(c)) {
                return -1;
            }
            if (c == '&') {
                if (regionMatchesIgnoreCase(text, pos, "&amp;")) {
                    pos += 5;
                } else {
                    pos += 1;
                }
            } else {
                pos++;
            }
        }
        return -1;
    }

    private static int findUrlValueEnd(CharSequence text, int start) {
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&' || c == '#') {
                return i;
            }
        }
        return text.length();
    }

    private static int findCssValueEnd(CharSequence text, int start, char quote) {
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote || c == '&' || c == '#') {
                    return i;
                }
            } else {
                if (c == '"' || c == '\'' || c == ')' || c == '&' || c == '#'
                        || Character.isWhitespace(c)) {
                    return i;
                }
            }
        }
        return text.length();
    }

    /**
     * Where a file name ends in program text: at any quote or backtick, a backslash or
     * <code>${</code>. The first quote need not be the one before the address, because the address
     * may lie in markup inside a string literal. An apostrophe belongs to a name such as
     * {@code O'Neil.png} when no apostrophe opened the value and the eForm folder has that file.
     */
    private static int findScriptValueEnd(CharSequence text, int start, char quote) {
        int end = findScriptNameEnd(text, start, quote, false);
        if ((quote == '"' || quote == '`') && end < text.length() && text.charAt(end) == '\'') {
            int endWithApostrophe = findScriptNameEnd(text, start, quote, true);
            if (namesServableFile(text.subSequence(start, endWithApostrophe).toString())) {
                return endWithApostrophe;
            }
        }
        return end;
    }

    private static int findScriptNameEnd(CharSequence text, int start, char quote, boolean apostropheInName) {
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            char next = i + 1 < text.length() ? text.charAt(i + 1) : '\0';
            if (c == '"' || (c == '\'' && !apostropheInName) || c == '`' || c == '\\' || (c == '$' && next == '{')
                    || c == '&' || c == '#' || c == '<' || c == '>' || c == '\n' || c == '\r'
                    || (quote == 0 && (c == ')' || Character.isWhitespace(c)))) {
                return i;
            }
        }
        return text.length();
    }

    private static int encodeHostileSlice(
            StringBuilder out, int start, int end, boolean encodeParens) {
        boolean encodePlus = plusBelongsToFileName(out.substring(start, end));
        int delta = 0;
        for (int i = start; i < end + delta; i++) {
            char c = out.charAt(i);
            if (!encodeParens && (c == '(' || c == ')')) {
                continue;
            }
            if (HOSTILE_FILENAME_CHARS.indexOf(c) >= 0 || (c == '+' && encodePlus)) {
                String encoded = String.format(Locale.ROOT, "%%%02X", (int) c);
                out.replace(i, i + 1, encoded);
                delta += encoded.length() - 1;
                i += encoded.length() - 1;
            }
        }
        return delta;
    }

    /**
     * Whether the {@code +} of an address stands for itself. In a query it means a space, and the
     * viewer reads it so. A picture whose own name holds a plus is found only when the plus is
     * encoded, so that is done when the eForm folder has that file and none with the space.
     */
    private static boolean plusBelongsToFileName(String authoredName) {
        return authoredName.indexOf('+') >= 0
                && !namesServableFile(authoredName)
                && namesServableFile(authoredName.replace("+", "%2B"));
    }

    /** Whether the eForm folder has the file that a query value names, as the viewer reads it. */
    private static boolean namesServableFile(String queryValue) {
        try {
            return EFormAssetReferences.isServableAsset(URLDecoder.decode(queryValue, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException _) {
            // A malformed escape names no file.
            return false;
        }
    }

    private static void hideDoNotPrintElements(Document document) {
        for (Element element : document.select(".DoNotPrint")) {
            String existing = element.attr("style").trim();
            if (existing.isEmpty()) {
                element.attr("style", "display:none !important;");
            } else if (!existing.toLowerCase(Locale.ROOT).contains("display:none")) {
                String sep = existing.endsWith(";") ? " " : "; ";
                element.attr("style", existing + sep + "display:none !important;");
            }
        }
    }

    /**
     * Drops the optional {@code stamps.js} of the eForm folder when the clinic has none. Other
     * scripts stay, also when their name or query contains those words.
     */
    private static void pruneMissingStampsScript(Document document) {
        for (Element script : document.select("script[src]")) {
            String src = script.attr("src");
            String name = EFormPdfPassiveViewProfile.extractFileName(src);
            boolean inEFormFolder = src.indexOf('/') < 0 || indexOfIgnoreCase(src, IMAGE_SERVLET_PATH + "?", 0) >= 0;
            if (!inEFormFolder || !OPTIONAL_STAMPS_SCRIPT.equalsIgnoreCase(name)) {
                continue;
            }
            try {
                File stampsFile = DisplayImage2Action.getImageFile(name);
                if (stampsFile != null && !stampsFile.isFile()) {
                    script.remove();
                }
            } catch (Exception _) {
                // Directory absent or lookup unavailable — leave HTML untouched per specification.
            }
        }
    }

    static int indexOfIgnoreCase(CharSequence haystack, String needle, int fromIndex) {
        int max = haystack.length() - needle.length();
        for (int i = Math.max(0, fromIndex); i <= max; i++) {
            if (regionMatchesIgnoreCase(haystack, i, needle)) {
                return i;
            }
        }
        return -1;
    }

    static boolean regionMatchesIgnoreCase(CharSequence text, int offset, String needle) {
        if (offset < 0 || offset + needle.length() > text.length()) {
            return false;
        }
        for (int i = 0; i < needle.length(); i++) {
            char a = text.charAt(offset + i);
            char b = needle.charAt(i);
            if (a != b && Character.toLowerCase(a) != Character.toLowerCase(b)) {
                return false;
            }
        }
        return true;
    }
}
