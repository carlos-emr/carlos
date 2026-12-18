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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import java.io.File;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.DocumentType;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

/**
 * Handles Step 6 ({@code .do}-first URL &amp; attribute-only {@code ${oscar_image_path}} rewrites,
 * optional {@code stamps.js} pruning) and Step 8 (render-grant asset, provider stamp, and APCache
 * key discovery) of the eForm browser PDF composition pipeline.
 *
 * @since 2026-12-18
 */
final class EFormPdfAssetRewriterAndGrantScanner {

    static final String PROVIDER_STAMP_MISSING_MARKER =
            "<div id=\"carlos-provider-stamp-missing\" style=\"display:none\"></div>";

    private static final String IMAGE_SERVLET_PATH = "/EFormImageViewForPdfGenerationServlet";
    private static final String IMAGE_PATH_MARKER = "${oscar_image_path}";
    private static final String ENCODED_IMAGE_PATH_MARKER = "$%7Boscar_image_path%7D";
    private static final String URL_HOSTILE_FILENAME_CHARACTERS = "[]{}|\\^ ()";
    private static final String CONSULT_SIG_PREFIX = "consult_sig_";
    private static final int MAX_AP_CACHE_KEYS = 128;
    private static final long MAX_CLINIC_SCRIPT_BYTES = 1_048_576L;

    private static final Pattern IMAGE_PATH_MARKER_REGEX = Pattern.compile(
            "\\$\\{oscar_image_path\\}|\\$%7Boscar_image_path%7D", Pattern.CASE_INSENSITIVE);
    private static final Pattern IMAGE_SERVLET_QUERY_REF = Pattern.compile(
            "/EFormImageViewForPdfGenerationServlet\\?([^\"'<>\\s)]+)");
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d+$");
    private static final Pattern SAFE_CLINIC_SCRIPT_NAME = Pattern.compile("^[A-Za-z0-9_.-]{1,255}$");
    private static final Pattern AP_CACHE_LOOKUP = Pattern.compile(
            "\\.lookup\\s*\\(\\s*['\"]([A-Za-z0-9_$.-]{1,128})['\"]\\s*\\)");
    private static final Pattern AP_CACHE_VALUES_ARRAY = Pattern.compile(
            "\\bvalues\\s*:\\s*\\[([^\\]]*)\\]");
    private static final Pattern QUOTED_AP_KEY = Pattern.compile("['\"]([A-Za-z0-9_$.-]{1,128})['\"]");

    private EFormPdfAssetRewriterAndGrantScanner() {
    }

    /**
     * Executes Step 6 rewrites on {@code eForm}, returning the rewritten HTML string.
     *
     * @param eForm target eForm model
     * @param contextPath application context path
     * @param projectHome configured {@code project_home} fallback
     * @return rewritten HTML string
     */
    static String rewriteLegacyUrlsAndMarkers(EForm eForm, String contextPath, String projectHome) {
        String normalizedCtx = EFormPdfSignatureSplicer.normalizeContextPath(contextPath);
        String imageBase = imageViewServletBase(projectHome, contextPath);
        String assetPrefix = imageBase + "?imagefile=";

        String html = eForm.getFormHtml();
        html = html.replace("../eform/displayImage.do", imageBase);
        html = html.replace("../eform/displayImage", imageBase);
        html = html.replace("../share/", normalizedCtx + "/share/");
        html = EFormAssetReferences.foldMarkerLeadingSlash(html);
        html = replaceImagePathMarkerInAttributes(html, assetPrefix);
        html = html.replace("<div class=\"DoNotPrint\" style=\"", "<div class=\"DoNotPrint\" style=\"display:none;");

        eForm.setFormHtml(html);
        eForm.setImagePath(contextPath);
        html = eForm.getFormHtml();

        String ctxImageServlet = normalizedCtx + IMAGE_SERVLET_PATH;
        if (!normalizedCtx.isEmpty()) {
            html = html.replace(normalizedCtx + "/eform/displayImage.do", ctxImageServlet);
            html = html.replace(normalizedCtx + "/eform/displayImage", ctxImageServlet);
        }
        html = html.replace("/eform/displayImage.do", ctxImageServlet);
        html = html.replace("/eform/displayImage", ctxImageServlet);
        html = removeAbsentOptionalStamps(html);
        return html;
    }

    static String imageViewServletBase(String projectHome, String contextPath) {
        String normalizedCtx = EFormPdfSignatureSplicer.normalizeContextPath(contextPath);
        if (!normalizedCtx.isEmpty()) {
            return normalizedCtx + IMAGE_SERVLET_PATH;
        }
        String fallback = projectHome == null ? "" : stripSlashes(projectHome.trim());
        if (fallback.isEmpty()) {
            return IMAGE_SERVLET_PATH;
        }
        return "/" + fallback + IMAGE_SERVLET_PATH;
    }

    static String stripSlashes(String value) {
        if (value == null) {
            return "";
        }
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '/') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(start, end);
    }

    /**
     * Replaces {@code ${oscar_image_path}} and {@code $%7Boscar_image_path%7D} strictly inside
     * HTML element attribute values (never inside {@code <script>} bodies) and percent-encodes
     * URL-hostile characters in referenced asset filenames.
     *
     * @param html input HTML
     * @param assetPrefix replacement prefix ending with {@code ?imagefile=}
     * @return rewritten HTML
     */
    static String replaceImagePathMarkerInAttributes(String html, String assetPrefix) {
        if (html == null || !containsImagePathMarker(html)) {
            return html;
        }
        Document document = Jsoup.parse(html);
        EFormPdfLetterProcessor.configureDocumentOutput(document);
        ensureHtmlDoctype(document);

        for (Element element : document.getAllElements()) {
            for (Attribute attribute : element.attributes()) {
                String value = attribute.getValue();
                if (!containsImagePathMarker(value)) {
                    continue;
                }
                String replaced = IMAGE_PATH_MARKER_REGEX.matcher(value)
                        .replaceAll(Matcher.quoteReplacement(assetPrefix));
                String encoded = encodeUrlHostileFileNameCharacters(replaced, assetPrefix);
                attribute.setValue(encoded);
            }
        }
        return document.html();
    }

    /**
     * Percent-encodes URL-hostile filename characters ({@value #URL_HOSTILE_FILENAME_CHARACTERS})
     * following each occurrence of {@code assetPrefix}. Whole-value references (such as
     * {@code src}) encode spaces and {@code )} until {@code &}/{@code #}/end; embedded references
     * (such as CSS {@code url(...)}) stop at {@code '}, {@code "}, {@code )}, or whitespace so
     * surrounding syntax stays intact.
     *
     * @param value attribute value containing one or more {@code assetPrefix} occurrences
     * @param assetPrefix prefix immediately preceding each filename
     * @return encoded attribute value
     */
    static String encodeUrlHostileFileNameCharacters(String value, String assetPrefix) {
        if (value == null || assetPrefix == null || assetPrefix.isEmpty()) {
            return value;
        }
        boolean wholeAttributeValue = value.startsWith(assetPrefix);
        StringBuilder out = new StringBuilder(value.length() + 16);
        int cursor = 0;
        while (cursor < value.length()) {
            int found = value.indexOf(assetPrefix, cursor);
            if (found < 0) {
                out.append(value, cursor, value.length());
                break;
            }
            out.append(value, cursor, found).append(assetPrefix);
            int nameStart = found + assetPrefix.length();
            int i = nameStart;
            while (i < value.length()) {
                char ch = value.charAt(i);
                if (isFilenameBoundary(ch, wholeAttributeValue)) {
                    break;
                }
                if (URL_HOSTILE_FILENAME_CHARACTERS.indexOf(ch) >= 0) {
                    appendPercentEncoded(out, ch);
                } else {
                    out.append(ch);
                }
                i++;
            }
            cursor = i;
        }
        return out.toString();
    }

    static Set<String> referencedImageFiles(String html) {
        if (html == null || html.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> files = new LinkedHashSet<>();
        Matcher matcher = IMAGE_SERVLET_QUERY_REF.matcher(html);
        while (matcher.find()) {
            String query = matcher.group(1);
            for (String param : query.split("&(?:amp;)?")) {
                int eq = param.indexOf('=');
                if (eq <= 0 || !"imagefile".equals(param.substring(0, eq))) {
                    continue;
                }
                String rawName = param.substring(eq + 1);
                int hash = rawName.indexOf('#');
                if (hash >= 0) {
                    rawName = rawName.substring(0, hash);
                }
                try {
                    String decoded = URLDecoder.decode(rawName.replace("+", "%2B"), StandardCharsets.UTF_8);
                    PathValidationUtils.validatePathComponent(decoded, "imagefile");
                    files.add(decoded);
                } catch (IllegalArgumentException | SecurityException ignored) {
                    // Skip malformed or unsafe asset filenames silently.
                }
            }
        }
        return files;
    }

    static Set<String> runtimeSignatureStampFiles(String html, EForm eForm, List<EFormValue> eFormValues) {
        if (html == null || !html.contains(CONSULT_SIG_PREFIX)) {
            return Collections.emptySet();
        }
        for (String existingRef : referencedImageFiles(html)) {
            if (existingRef.startsWith(CONSULT_SIG_PREFIX)) {
                return Collections.emptySet();
            }
        }
        String providerNo = resolveProviderNoForStamp(eForm, eFormValues);
        if (providerNo == null || !DIGITS_ONLY.matcher(providerNo).matches()) {
            return Collections.emptySet();
        }
        return Set.of(CONSULT_SIG_PREFIX + providerNo + ".png");
    }

    static Set<String> existingImageFiles(Set<String> fileNames) {
        if (fileNames == null || fileNames.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> present = new LinkedHashSet<>();
        for (String name : fileNames) {
            try {
                File file = DisplayImage2Action.getImageFile(name);
                if (file != null && file.isFile() && file.length() > 0) {
                    present.add(name);
                }
            } catch (Exception e) {
                // Fail-open to present on lookup exception so transient config errors don't strip stamps.
                present.add(name);
            }
        }
        return present;
    }

    static String markProviderStampMissing(String html) {
        if (html == null) {
            return PROVIDER_STAMP_MISSING_MARKER;
        }
        Document document = Jsoup.parse(html);
        EFormPdfLetterProcessor.configureDocumentOutput(document);
        document.select("#StampSignature").remove();
        document.body().append(PROVIDER_STAMP_MISSING_MARKER);
        return document.html();
    }

    static Set<String> referencedApCacheKeys(String html) {
        if (html == null || html.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> keys = new LinkedHashSet<>();
        Matcher lookupMatcher = AP_CACHE_LOOKUP.matcher(html);
        while (lookupMatcher.find() && keys.size() < MAX_AP_CACHE_KEYS) {
            keys.add(lookupMatcher.group(1));
        }
        Matcher valuesMatcher = AP_CACHE_VALUES_ARRAY.matcher(html);
        while (valuesMatcher.find() && keys.size() < MAX_AP_CACHE_KEYS) {
            Matcher keyMatcher = QUOTED_AP_KEY.matcher(valuesMatcher.group(1));
            while (keyMatcher.find() && keys.size() < MAX_AP_CACHE_KEYS) {
                keys.add(keyMatcher.group(1));
            }
        }
        return keys;
    }

    static Set<String> referencedClinicScriptApCacheKeys(String html) {
        if (html == null || html.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> keys = new LinkedHashSet<>();
        Document document = Jsoup.parse(html);
        for (Element script : document.select("script[src]")) {
            if (keys.size() >= MAX_AP_CACHE_KEYS) {
                break;
            }
            String src = script.attr("src");
            if (!src.contains(IMAGE_SERVLET_PATH + "?")) {
                continue;
            }
            String fileName = EFormPdfViewProfileTransformer.imageFileFromUrl(src);
            if (fileName == null
                    || "APCache.js".equalsIgnoreCase(fileName)
                    || !SAFE_CLINIC_SCRIPT_NAME.matcher(fileName).matches()) {
                continue;
            }
            try {
                File scriptFile = DisplayImage2Action.getImageFile(fileName);
                if (scriptFile == null || !scriptFile.isFile()
                        || scriptFile.length() <= 0 || scriptFile.length() > MAX_CLINIC_SCRIPT_BYTES) {
                    continue;
                }
                String scriptSource = Files.readString(scriptFile.toPath(), StandardCharsets.UTF_8);
                for (String key : referencedApCacheKeys(scriptSource)) {
                    if (keys.size() >= MAX_AP_CACHE_KEYS) {
                        break;
                    }
                    keys.add(key);
                }
            } catch (Exception ignored) {
                // Skip unreadable clinic scripts without widening the grant.
            }
        }
        return keys;
    }

    static String removeAbsentOptionalStamps(String html) {
        if (html == null || !html.toLowerCase(Locale.ROOT).contains("stamps.js")) {
            return html;
        }
        try {
            File stampsFile = DisplayImage2Action.getImageFile("stamps.js");
            if (stampsFile != null && stampsFile.isFile()) {
                return html;
            }
        } catch (Exception e) {
            return html;
        }
        Document document = Jsoup.parse(html);
        EFormPdfLetterProcessor.configureDocumentOutput(document);
        boolean modified = false;
        for (Element script : document.select("script[src]")) {
            String resolved = EFormPdfViewProfileTransformer.resolveScriptFilename(script.attr("src"));
            if ("stamps.js".equals(resolved)) {
                script.remove();
                modified = true;
            }
        }
        return modified ? document.html() : html;
    }

    private static String resolveProviderNoForStamp(EForm eForm, List<EFormValue> eFormValues) {
        if (eFormValues != null) {
            for (EFormValue value : eFormValues) {
                if (value != null && "current_user_id".equals(value.getVarName())
                        && value.getVarValue() != null && !value.getVarValue().isBlank()) {
                    return value.getVarValue().trim();
                }
            }
        }
        if (eForm != null && eForm.getProviderNo() != null && !eForm.getProviderNo().isBlank()) {
            return eForm.getProviderNo().trim();
        }
        return null;
    }

    private static boolean containsImagePathMarker(String value) {
        if (value == null) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains(IMAGE_PATH_MARKER) || lower.contains(ENCODED_IMAGE_PATH_MARKER.toLowerCase(Locale.ROOT));
    }

    private static void ensureHtmlDoctype(Document document) {
        for (Node child : document.childNodes()) {
            if (child instanceof DocumentType) {
                return;
            }
        }
        document.prependChild(new DocumentType("html", "", ""));
    }

    private static boolean isFilenameBoundary(char ch, boolean wholeAttributeValue) {
        if (ch == '&' || ch == '#' || ch == '"' || ch == '\'') {
            return true;
        }
        if (!wholeAttributeValue && (ch == ')' || ch == ';' || Character.isWhitespace(ch))) {
            return true;
        }
        return false;
    }

    private static void appendPercentEncoded(StringBuilder out, char ch) {
        out.append('%');
        out.append(Character.toUpperCase(Character.forDigit((ch >> 4) & 0xF, 16)));
        out.append(Character.toUpperCase(Character.forDigit(ch & 0xF, 16)));
    }
}
