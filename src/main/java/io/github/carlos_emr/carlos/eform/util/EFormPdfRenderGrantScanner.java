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
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;

/**
 * Extracts referenced eForm assets, runtime provider stamps, and APCache keys using linear-time
 * $O(N)$ bounded scanning to populate {@link EFormRenderTokenService} render grants.
 *
 * @since 2026-12-18
 */
final class EFormPdfRenderGrantScanner {

    private static final String IMAGE_SERVLET_QUERY = "EFormImageViewForPdfGenerationServlet?";
    private static final int MAX_AP_KEYS = 128;
    private static final int MAX_AP_KEY_LENGTH = 128;
    private static final int MAX_VALUES_BLOCK_SCAN = 8192;
    private static final long MAX_SINGLE_SCRIPT_BYTES = 1_048_576L;
    private static final int MAX_SCANNED_SCRIPTS = 32;
    private static final long MAX_TOTAL_SCRIPT_BYTES = 4L * 1_048_576L;

    private EFormPdfRenderGrantScanner() {
    }

    /**
     * Populates asset and APCache grants for {@code renderToken}, synthesizing provider stamp
     * authorization or removing {@code #StampSignature} with the missing-stamp marker when needed.
     *
     * @return String updated HTML (may have {@code #StampSignature} stripped + missing marker appended)
     */
    static String populateGrantsAndResolveProviderStamp(
            String html,
            EForm eForm,
            List<EFormValue> formValues,
            EFormRenderTokenService.RenderToken renderToken) {
        Document doc = Jsoup.parse(html == null ? "" : html);
        doc.outputSettings()
                .syntax(Document.OutputSettings.Syntax.html)
                .escapeMode(Entities.EscapeMode.xhtml)
                .charset(StandardCharsets.UTF_8)
                .prettyPrint(false);

        Set<String> assets = new LinkedHashSet<>();
        Set<String> scriptAssets = new LinkedHashSet<>();
        collectReferencedAssets(doc, assets, scriptAssets);

        String updatedHtml = html == null ? "" : html;
        boolean hasConsultSigRef = updatedHtml.contains("consult_sig_");
        boolean alreadyHasConsultSigAsset = assets.stream().anyMatch(name -> name.startsWith("consult_sig_"));
        if (hasConsultSigRef && !alreadyHasConsultSigAsset) {
            String providerNo = resolveProviderDigits(formValues, eForm);
            if (providerNo != null) {
                String stampName = "consult_sig_" + providerNo + ".png";
                if (isExistingNonEmptyAsset(stampName)) {
                    assets.add(stampName);
                } else {
                    doc.select("#StampSignature").remove();
                    updatedHtml = doc.outerHtml() + EFormPdfDomTransformer.PROVIDER_STAMP_MISSING_MARKER;
                }
            } else {
                doc.select("#StampSignature").remove();
                updatedHtml = doc.outerHtml() + EFormPdfDomTransformer.PROVIDER_STAMP_MISSING_MARKER;
            }
        }

        if (renderToken != null) {
            EFormRenderTokenService.getInstance().authorizeAssets(renderToken, assets);
            Set<String> apKeys = new LinkedHashSet<>(referencedApCacheKeys(updatedHtml));
            collectClinicScriptApKeys(scriptAssets, apKeys);
            EFormRenderTokenService.getInstance().authorizeApKeys(renderToken, apKeys);
        }
        return updatedHtml;
    }

    private static void collectReferencedAssets(Document doc, Set<String> assets, Set<String> scriptAssets) {
        for (Element el : doc.getAllElements()) {
            String tag = el.tagName().toLowerCase(Locale.ROOT);
            for (Attribute attr : el.attributes()) {
                String lowerKey = attr.getKey().toLowerCase(Locale.ROOT);
                if ("input".equals(tag) && "value".equals(lowerKey)) {
                    continue;
                }
                String value = attr.getValue();
                if (value == null || !value.contains(IMAGE_SERVLET_QUERY)) {
                    continue;
                }
                boolean isScriptSrc = "script".equals(tag) && "src".equals(lowerKey);
                extractAssetNamesFromText(value, assets, isScriptSrc ? scriptAssets : null);
            }
        }
        for (Element el : doc.select("script, style")) {
            for (DataNode dn : el.dataNodes()) {
                String data = dn.getWholeData();
                if (data != null && data.contains(IMAGE_SERVLET_QUERY)) {
                    extractAssetNamesFromText(data, assets, null);
                }
            }
        }
    }

    private static void extractAssetNamesFromText(String text, Set<String> target, Set<String> scriptTarget) {
        int pos = 0;
        int len = text.length();
        while (pos < len) {
            int idx = text.indexOf(IMAGE_SERVLET_QUERY, pos);
            if (idx < 0) {
                break;
            }
            int queryStart = idx + IMAGE_SERVLET_QUERY.length();
            int queryEnd = queryStart;
            while (queryEnd < len) {
                char ch = text.charAt(queryEnd);
                if (ch == '"' || ch == '\'' || ch == ')' || ch == '<' || ch == '>' || ch == '#'
                        || Character.isWhitespace(ch)) {
                    break;
                }
                queryEnd++;
            }
            String query = text.substring(queryStart, queryEnd).replace("&amp;", "&");
            for (String param : query.split("&")) {
                int eq = param.indexOf('=');
                if (eq > 0 && "imagefile".equalsIgnoreCase(param.substring(0, eq).trim())) {
                    String rawEncoded = param.substring(eq + 1);
                    String decoded = decodeQueryComponent(rawEncoded);
                    if (decoded != null) {
                        try {
                            String validated = PathValidationUtils.validatePathComponent(decoded, "imagefile");
                            target.add(validated);
                            if (scriptTarget != null) {
                                scriptTarget.add(validated);
                            }
                        } catch (IllegalArgumentException | SecurityException _) {
                            // Malformed candidate names are skipped silently.
                        }
                    }
                }
            }
            pos = queryEnd;
        }
    }

    private static String decodeQueryComponent(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    private static String resolveProviderDigits(List<EFormValue> formValues, EForm eForm) {
        if (formValues != null) {
            for (EFormValue val : formValues) {
                if (val != null && "current_user_id".equals(val.getVarName())) {
                    String digits = extractAsciiDigits(val.getVarValue());
                    if (digits != null) {
                        return digits;
                    }
                }
            }
        }
        return eForm != null ? extractAsciiDigits(eForm.getProviderNo()) : null;
    }

    private static String extractAsciiDigits(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch < '0' || ch > '9') {
                return null;
            }
        }
        return trimmed;
    }

    private static boolean isExistingNonEmptyAsset(String fileName) {
        try {
            String validated = PathValidationUtils.validatePathComponent(fileName, "imagefile");
            File file = DisplayImage2Action.getImageFile(validated);
            return file != null && file.isFile() && file.length() > 0L;
        } catch (Exception _) {
            // Fail CLOSED on any validation or security error.
            return false;
        }
    }

    private static void collectClinicScriptApKeys(Set<String> scriptAssets, Set<String> apKeys) {
        int filesScanned = 0;
        long totalBytesRead = 0L;
        for (String name : scriptAssets) {
            if (apKeys.size() >= MAX_AP_KEYS || filesScanned >= MAX_SCANNED_SCRIPTS) {
                break;
            }
            if ("apcache.js".equalsIgnoreCase(name) || !name.toLowerCase(Locale.ROOT).endsWith(".js")) {
                continue;
            }
            try {
                String validated = PathValidationUtils.validatePathComponent(name, "imagefile");
                File scriptFile = DisplayImage2Action.getImageFile(validated);
                if (scriptFile == null) {
                    continue;
                }
                Path path = scriptFile.toPath();
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                long size = Files.size(path);
                if (size <= 0L || size > MAX_SINGLE_SCRIPT_BYTES || totalBytesRead + size > MAX_TOTAL_SCRIPT_BYTES) {
                    continue;
                }
                String content = Files.readString(path, StandardCharsets.UTF_8);
                filesScanned++;
                totalBytesRead += size;
                for (String key : referencedApCacheKeys(content)) {
                    if (apKeys.size() >= MAX_AP_KEYS) {
                        break;
                    }
                    apKeys.add(key);
                }
            } catch (Exception _) {
                // Never broaden the grant when a clinic script cannot be safely read.
            }
        }
    }

    /**
     * Linear-time $O(N)$ bounded APCache key scanner extracting keys from multi-argument
     * {@code .lookup('key' ...)} / {@code .lookup("key" ...)} calls and case-insensitive
     * {@code values: ['k1', ...]} arrays, capped at 128 keys.
     *
     * @param source String HTML or JavaScript source text
     * @return Set&lt;String&gt; deduplicated APCache keys
     */
    static Set<String> referencedApCacheKeys(String source) {
        Set<String> keys = new LinkedHashSet<>();
        if (source == null || source.isEmpty()) {
            return keys;
        }
        scanLookupCalls(source, keys);
        if (keys.size() < MAX_AP_KEYS) {
            scanValuesArrays(source, keys);
        }
        return keys;
    }

    private static void scanLookupCalls(String source, Set<String> keys) {
        final String anchor = ".lookup";
        int len = source.length();
        int pos = 0;
        while (pos < len && keys.size() < MAX_AP_KEYS) {
            int idx = source.indexOf(anchor, pos);
            if (idx < 0) {
                break;
            }
            int i = skipWs(source, idx + anchor.length());
            if (i >= len || source.charAt(i) != '(') {
                pos = idx + anchor.length();
                continue;
            }
            i = skipWs(source, i + 1);
            if (i >= len) {
                break;
            }
            char quote = source.charAt(i);
            if (quote != '\'' && quote != '"') {
                pos = i + 1;
                continue;
            }
            int keyStart = i + 1;
            int maxEnd = Math.min(len, keyStart + MAX_AP_KEY_LENGTH + 1);
            int keyEnd = source.indexOf(quote, keyStart);
            if (keyEnd < 0 || keyEnd >= maxEnd) {
                pos = keyStart;
                continue;
            }
            int afterQuote = skipWs(source, keyEnd + 1);
            if (afterQuote < len && (source.charAt(afterQuote) == ',' || source.charAt(afterQuote) == ')')) {
                String candidate = source.substring(keyStart, keyEnd);
                if (isValidApKey(candidate)) {
                    keys.add(candidate);
                }
                pos = afterQuote + 1;
            } else {
                pos = keyEnd + 1;
            }
        }
    }

    private static void scanValuesArrays(String source, Set<String> keys) {
        String lower = source.toLowerCase(Locale.ROOT);
        int len = lower.length();
        int pos = 0;
        while (pos < len && keys.size() < MAX_AP_KEYS) {
            int idx = lower.indexOf("values", pos);
            if (idx < 0) {
                break;
            }
            if (idx > 0 && isIdentifierChar(lower.charAt(idx - 1))) {
                pos = idx + 6;
                continue;
            }
            int i = skipWs(source, idx + 6);
            if (i >= len || source.charAt(i) != ':') {
                pos = idx + 6;
                continue;
            }
            i = skipWs(source, i + 1);
            if (i >= len || source.charAt(i) != '[') {
                pos = i + 1;
                continue;
            }
            int blockStart = i + 1;
            int blockLimit = Math.min(len, blockStart + MAX_VALUES_BLOCK_SCAN);
            int cursor = blockStart;
            while (cursor < blockLimit && keys.size() < MAX_AP_KEYS) {
                cursor = skipWs(source, cursor);
                if (cursor >= blockLimit || source.charAt(cursor) == ']') {
                    cursor++;
                    break;
                }
                char ch = source.charAt(cursor);
                if (ch == ',') {
                    cursor++;
                    continue;
                }
                if (ch == '\'' || ch == '"') {
                    int keyStart = cursor + 1;
                    int keyEnd = source.indexOf(ch, keyStart);
                    if (keyEnd < 0 || keyEnd >= blockLimit) {
                        cursor = blockLimit;
                        break;
                    }
                    String candidate = source.substring(keyStart, keyEnd);
                    if (isValidApKey(candidate)) {
                        keys.add(candidate);
                    }
                    cursor = keyEnd + 1;
                } else {
                    // Non-string token inside array; advance past token cleanly
                    cursor++;
                }
            }
            pos = cursor;
        }
    }

    private static boolean isValidApKey(String candidate) {
        if (candidate == null || candidate.isEmpty() || candidate.length() > MAX_AP_KEY_LENGTH) {
            return false;
        }
        for (int i = 0; i < candidate.length(); i++) {
            char ch = candidate.charAt(i);
            boolean ok = (ch >= 'A' && ch <= 'Z')
                    || (ch >= 'a' && ch <= 'z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '_' || ch == '$' || ch == '.' || ch == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static boolean isIdentifierChar(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '_' || ch == '$';
    }

    private static int skipWs(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i;
    }
}
