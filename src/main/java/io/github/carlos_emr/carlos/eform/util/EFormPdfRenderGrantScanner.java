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

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/**
 * Stage 8 render-grant scanner for the eForm browser PDF pipeline.
 *
 * <p>Extracts referenced template asset filenames strictly from parsed DOM resource attributes and
 * {@code <script>}/{@code <style>} {@link DataNode}s, resolves conditional provider signature
 * stamps with fail-closed validation, and performs linear-time {@code O(N)} bounded APCache key
 * extraction across inline HTML and deduplicated non-symlink clinic {@code .js} files.</p>
 *
 * @since 2026-12-19
 */
final class EFormPdfRenderGrantScanner {

    private static final String IMAGE_SERVLET_MARKER = "EFormImageViewForPdfGenerationServlet?";
    private static final String CONSULT_SIG_PREFIX = "consult_sig_";
    private static final String PROVIDER_STAMP_MISSING_MARKER =
            "<div id=\"carlos-provider-stamp-missing\" style=\"display:none\"></div>";
    private static final String APCACHE_SCRIPT_NAME = "apcache.js";

    /** A string literal of program text that can be a bare file name. */
    private static final Pattern QUOTED_FILE_NAME =
            Pattern.compile("(?<=([\"'`]))[^\"'`\\\\$<>/?:\\r\\n]{1,200}(?=\\1)");
    private static final int MAX_NAMES_IN_SCRIPTS = 256;

    private static final int MAX_AP_KEY_LENGTH = 128;
    private static final int MAX_AP_KEYS = 256;
    private static final int MAX_VALUES_ARRAY_SCAN = 4096;
    private static final int MAX_CLINIC_SCRIPT_FILES = 32;
    private static final int MAX_SINGLE_SCRIPT_BYTES = 1_048_576;
    private static final int MAX_TOTAL_SCRIPT_BYTES = 4_194_304;

    private EFormPdfRenderGrantScanner() {
    }

    /**
     * Populates asset and APCache grants for a browser render and resolves conditional provider
     * signature stamp expectations.
     *
     * @param html        current composed HTML after Stage 7
     * @param eForm       loaded eForm metadata
     * @param values      stored {@link EFormValue} entries
     * @param renderToken browser render token, or {@code null} on session renders
     * @return finalized HTML (potentially with {@code #StampSignature} removed and
     *         {@code #carlos-provider-stamp-missing} appended when an expected stamp is absent)
     */
    static String populateRenderGrants(
            String html,
            EForm eForm,
            List<EFormValue> values,
            EFormRenderTokenService.RenderToken renderToken) {
        return populateRenderGrants(html, eForm, values, Set.of(), renderToken);
    }

    /**
     * The same with {@code inputFiles}, the files whose addresses stand in input values and in the
     * blank template. An input value itself never adds a grant, because it may have been typed.
     */
    static String populateRenderGrants(
            String html,
            EForm eForm,
            List<EFormValue> values,
            Set<String> inputFiles,
            EFormRenderTokenService.RenderToken renderToken) {
        Document document = EFormRichTextLetterSanitizer.parseHtmlPreservingStructure(html);
        Set<String> assets = new LinkedHashSet<>();
        Set<String> valueAssets = new LinkedHashSet<>(inputFiles);
        Set<String> clinicScriptFiles = new LinkedHashSet<>();

        extractReferencedAssets(document, assets, valueAssets, clinicScriptFiles);
        collectNamesAddedAtRunTime(document, assets);

        // A list of doctors' stamps does not show the signer's own, so that one is still looked up.
        // When there is none, the form may show the chosen stamp of the list instead.
        boolean stampMissing = resolveConditionalProviderStamp(html, eForm, values, assets)
                && !namesProviderStamp(valueAssets);
        assets.addAll(valueAssets);
        String resultHtml = html;
        if (stampMissing) {
            document.select("#StampSignature").remove();
            resultHtml = EFormPdfSignatureSplicer.appendBeforeBodyClose(
                    document.outerHtml(), PROVIDER_STAMP_MISSING_MARKER);
        }

        if (renderToken != null) {
            EFormRenderTokenService tokenService = EFormRenderTokenService.getInstance();
            tokenService.authorizeAssets(renderToken, assets);

            Set<String> apKeys = new LinkedHashSet<>(referencedApCacheKeys(resultHtml));
            scanClinicScriptsForApKeys(clinicScriptFiles, apKeys);
            tokenService.authorizeApKeys(renderToken, apKeys);
        }
        return resultHtml;
    }

    /**
     * Extracts referenced APCache keys in strict linear time {@code O(N)} with bounded scanning.
     *
     * <p>Matches single-argument and multi-argument {@code .lookup('key' ...)} /
     * {@code .lookup("key" ...)} calls and case-insensitive {@code values: ['k1', ...]} arrays.</p>
     *
     * @param source HTML or JavaScript source text
     * @return immutable-order set of validated APCache key names
     */
    static Set<String> referencedApCacheKeys(String source) {
        Set<String> keys = new LinkedHashSet<>();
        if (source == null || source.isEmpty()) {
            return keys;
        }
        scanLookupCalls(source, keys);
        scanValuesArrays(source, keys);
        return keys;
    }

    /** The eForm files that the addresses, scripts and styles of a rewritten document name. */
    static Set<String> referencedAssets(Document document) {
        Set<String> assets = new LinkedHashSet<>();
        extractReferencedAssets(document, assets, assets, new LinkedHashSet<>());
        return assets;
    }

    private static void extractReferencedAssets(
            Document document, Set<String> assets, Set<String> valueAssets, Set<String> clinicScriptFiles) {
        for (Element element : document.getAllElements()) {
            String tag = element.tagName().toLowerCase(Locale.ROOT);
            for (Attribute attr : element.attributes()) {
                String lowerKey = attr.getKey().toLowerCase(Locale.ROOT);
                String value = attr.getValue();
                if (value == null || value.isEmpty()) {
                    continue;
                }
                boolean isAuthoredAddress = EFormPdfAssetUrlRewriter.isAuthoredAddressAttribute(element, lowerKey)
                        && EFormPdfAssetUrlRewriter.isWholeAssetAddress(value);
                if (!isAuthoredAddress && !EFormPdfAssetUrlRewriter.isResourceOrEventAttribute(lowerKey)) {
                    continue;
                }
                boolean isScriptSrc = "script".equals(tag) && "src".equals(lowerKey);
                collectAssetsFromText(value, isAuthoredAddress ? valueAssets : assets,
                        isScriptSrc ? clinicScriptFiles : null);
            }
            if ("script".equals(tag) || "style".equals(tag)) {
                for (DataNode dataNode : element.dataNodes()) {
                    collectAssetsFromText(dataNode.getWholeData(), assets, null);
                }
            }
        }
    }

    /**
     * Adds the pictures whose names a script puts behind the image address when it runs. The address
     * alone then names no file, so the names are taken from the page's own program text: a string
     * literal that is the name of a picture in the eForm folder. Field values and data blocks are not
     * read, because they may hold what a user typed. A provider's signature stamp is never taken from
     * here; {@link #resolveConditionalProviderStamp} decides about it.
     */
    private static void collectNamesAddedAtRunTime(Document document, Set<String> assets) {
        List<String> programTexts = new ArrayList<>();
        for (Element element : document.getAllElements()) {
            if ("script".equals(element.normalName()) && EFormAssetReferences.isExecutableScript(element)) {
                element.dataNodes().forEach(node -> programTexts.add(node.getWholeData()));
            }
            for (Attribute attr : element.attributes()) {
                if (EFormPdfAssetUrlRewriter.isEventHandler(attr.getKey().toLowerCase(Locale.ROOT))) {
                    programTexts.add(attr.getValue());
                }
            }
        }
        if (programTexts.stream().noneMatch(EFormPdfRenderGrantScanner::leavesFileNameOpen)) {
            return;
        }
        Set<String> names = new LinkedHashSet<>();
        for (String text : programTexts) {
            Matcher literal = QUOTED_FILE_NAME.matcher(text);
            while (literal.find() && names.size() < MAX_NAMES_IN_SCRIPTS) {
                String name = decodeQueryComponent(literal.group());
                if (name != null && !name.startsWith(CONSULT_SIG_PREFIX)
                        && EFormAssetContentType.forFilename(name).filter(type -> type.startsWith("image/")).isPresent()) {
                    names.add(name);
                }
            }
        }
        names.stream().filter(EFormAssetReferences::isServableAsset).forEach(assets::add);
    }

    private static boolean leavesFileNameOpen(String programText) {
        int searchFrom = 0;
        int idx;
        while ((idx = EFormPdfAssetUrlRewriter.indexOfIgnoreCase(
                programText, IMAGE_SERVLET_MARKER, searchFrom)) >= 0) {
            int queryStart = idx + IMAGE_SERVLET_MARKER.length();
            int queryEnd = findReferenceQueryEnd(programText, queryStart);
            String fileName = extractImageFileValue(programText.substring(queryStart, queryEnd));
            if (fileName != null && EFormAssetContentType.forFilename(fileName).isEmpty()) {
                return true;
            }
            searchFrom = queryEnd;
        }
        return false;
    }

    private static void collectAssetsFromText(
            String text, Set<String> assets, Set<String> scriptFilesOut) {
        if (text == null || text.isEmpty()) {
            return;
        }
        int searchFrom = 0;
        int idx;
        while ((idx = EFormPdfAssetUrlRewriter.indexOfIgnoreCase(
                text, IMAGE_SERVLET_MARKER, searchFrom)) >= 0) {
            int queryStart = idx + IMAGE_SERVLET_MARKER.length();
            int queryEnd = findReferenceQueryEnd(text, queryStart);
            String query = text.substring(queryStart, queryEnd);
            String rawFileName = extractImageFileValue(query);
            if (rawFileName != null && !rawFileName.isEmpty()) {
                String decoded = decodeQueryComponent(rawFileName);
                if (decoded != null) {
                    try {
                        String validated = PathValidationUtils.validatePathComponent(decoded, "imagefile");
                        if (!CONSULT_SIG_PREFIX.equals(validated)) {
                            assets.add(validated);
                            if (scriptFilesOut != null && isScannableClinicScript(validated)) {
                                scriptFilesOut.add(validated);
                            }
                        }
                    } catch (FileValidationException | IllegalArgumentException _) {
                        // Silently skip malformed asset names per specification.
                    }
                }
            }
            searchFrom = Math.max(queryEnd, queryStart);
        }
    }

    private static int findReferenceQueryEnd(String text, int start) {
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            // The backslash belongs to an escaped quote of a script's string literal, never to the name;
            // a backtick or ${ ends the literal part of a template.
            if (c == '"' || c == '\'' || c == '`' || c == '\\' || c == ')' || c == '<' || c == '>'
                    || c == '#' || Character.isWhitespace(c) || text.startsWith("${", i)) {
                return i;
            }
        }
        return text.length();
    }

    private static String extractImageFileValue(String query) {
        String normalized = query.replace("&amp;", "&").replace("&AMP;", "&");
        int start = 0;
        while (start <= normalized.length()) {
            int amp = normalized.indexOf('&', start);
            String pair = amp < 0 ? normalized.substring(start) : normalized.substring(start, amp);
            int eq = pair.indexOf('=');
            if (eq > 0 && "imagefile".equalsIgnoreCase(pair.substring(0, eq).trim())) {
                return pair.substring(eq + 1);
            }
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return null;
    }

    private static String decodeQueryComponent(String raw) {
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    private static boolean isScannableClinicScript(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        return lower.endsWith(".js") && !APCACHE_SCRIPT_NAME.equals(lower);
    }

    private static boolean resolveConditionalProviderStamp(
            String html, EForm eForm, List<EFormValue> values, Set<String> assets) {
        if (html == null || !html.contains(CONSULT_SIG_PREFIX)) {
            return false;
        }
        if (namesProviderStamp(assets)) {
            return false;
        }
        String providerDigits = resolveStampProviderDigits(eForm, values);
        if (providerDigits == null) {
            return true;
        }
        String candidateName = CONSULT_SIG_PREFIX + providerDigits + ".png";
        try {
            String validated = PathValidationUtils.validatePathComponent(candidateName, "imagefile");
            File stampFile = DisplayImage2Action.getImageFile(validated);
            if (stampFile != null && stampFile.isFile() && stampFile.length() > 0L) {
                assets.add(validated);
                return false;
            }
            return true;
        } catch (SecurityException _) {
            // Fail closed on path-validation or security errors: never authorize an unvalidated stamp.
            return true;
        } catch (Exception _) {
            return true;
        }
    }

    private static boolean namesProviderStamp(Set<String> assets) {
        return assets.stream().anyMatch(asset -> asset.startsWith(CONSULT_SIG_PREFIX)
                && asset.length() > CONSULT_SIG_PREFIX.length()
                && EFormAssetContentType.forFilename(asset).isPresent());
    }

    private static String resolveStampProviderDigits(EForm eForm, List<EFormValue> values) {
        if (values != null) {
            for (EFormValue value : values) {
                if (value != null && "current_user_id".equals(value.getVarName())) {
                    String raw = value.getVarValue();
                    if (raw != null && !raw.isBlank()) {
                        String trimmed = raw.trim();
                        return EFormRenderLoopbackSupport.isAsciiDigits(trimmed) ? trimmed : null;
                    }
                }
            }
        }
        if (eForm != null && eForm.getProviderNo() != null && !eForm.getProviderNo().isBlank()) {
            String trimmed = eForm.getProviderNo().trim();
            return EFormRenderLoopbackSupport.isAsciiDigits(trimmed) ? trimmed : null;
        }
        return null;
    }

    private static void scanClinicScriptsForApKeys(
            Set<String> clinicScriptFiles, Set<String> apKeys) {
        int scannedFiles = 0;
        long totalBytesRead = 0L;
        for (String fileName : clinicScriptFiles) {
            if (scannedFiles >= MAX_CLINIC_SCRIPT_FILES
                    || totalBytesRead >= MAX_TOTAL_SCRIPT_BYTES
                    || apKeys.size() >= MAX_AP_KEYS) {
                break;
            }
            try {
                String validated = PathValidationUtils.validatePathComponent(fileName, "imagefile");
                File scriptFile = DisplayImage2Action.getImageFile(validated);
                if (scriptFile == null) {
                    continue;
                }
                Path path = scriptFile.toPath();
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                long fileSize = Files.size(path);
                if (fileSize <= 0L || fileSize > MAX_SINGLE_SCRIPT_BYTES) {
                    continue;
                }
                if (totalBytesRead + fileSize > MAX_TOTAL_SCRIPT_BYTES) {
                    continue;
                }
                byte[] bytes;
                try (InputStream in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    bytes = in.readNBytes(MAX_SINGLE_SCRIPT_BYTES + 1);
                }
                if (bytes.length > MAX_SINGLE_SCRIPT_BYTES) {
                    continue;
                }
                scannedFiles++;
                totalBytesRead += bytes.length;
                String js = new String(bytes, StandardCharsets.UTF_8);
                for (String key : referencedApCacheKeys(js)) {
                    if (apKeys.size() >= MAX_AP_KEYS) {
                        break;
                    }
                    apKeys.add(key);
                }
            } catch (IOException | RuntimeException _) {
                // Skip unreadable/unvalidated clinic scripts without widening the grant.
            } catch (Exception _) {
                // Directory unavailable — skip without widening the grant.
            }
        }
    }

    private static void scanLookupCalls(String source, Set<String> keys) {
        int len = source.length();
        int searchFrom = 0;
        while (searchFrom < len && keys.size() < MAX_AP_KEYS) {
            int dotLookup = source.indexOf(".lookup", searchFrom);
            if (dotLookup < 0) {
                return;
            }
            int cursor = dotLookup + ".lookup".length();
            searchFrom = cursor;

            // Ensure ".lookup" is not a prefix of another identifier such as ".lookupAll".
            if (cursor < len && isJsIdentifierPart(source.charAt(cursor))) {
                continue;
            }
            cursor = skipWhitespace(source, cursor);
            if (cursor >= len || source.charAt(cursor) != '(') {
                continue;
            }
            cursor = skipWhitespace(source, cursor + 1);
            if (cursor >= len) {
                return;
            }
            char quote = source.charAt(cursor);
            if (quote != '\'' && quote != '"') {
                continue;
            }
            int keyStart = cursor + 1;
            int maxEnd = Math.min(len, keyStart + MAX_AP_KEY_LENGTH + 1);
            int keyEnd = -1;
            for (int i = keyStart; i < maxEnd; i++) {
                char c = source.charAt(i);
                if (c == quote) {
                    keyEnd = i;
                    break;
                }
                if (!isValidApKeyChar(c)) {
                    break;
                }
            }
            if (keyEnd <= keyStart) {
                continue;
            }
            int afterQuote = skipWhitespace(source, keyEnd + 1);
            if (afterQuote < len && (source.charAt(afterQuote) == ')' || source.charAt(afterQuote) == ',')) {
                keys.add(source.substring(keyStart, keyEnd));
                searchFrom = afterQuote + 1;
            }
        }
    }

    private static void scanValuesArrays(String source, Set<String> keys) {
        int len = source.length();
        int searchFrom = 0;
        while (searchFrom < len && keys.size() < MAX_AP_KEYS) {
            int match = EFormPdfAssetUrlRewriter.indexOfIgnoreCase(source, "values", searchFrom);
            if (match < 0) {
                return;
            }
            int cursor = match + "values".length();
            searchFrom = cursor;

            // Enforce identifier boundary around "values".
            if (match > 0 && isJsIdentifierPart(source.charAt(match - 1))) {
                continue;
            }
            if (cursor < len && isJsIdentifierPart(source.charAt(cursor))) {
                continue;
            }
            cursor = skipWhitespace(source, cursor);
            if (cursor >= len || source.charAt(cursor) != ':') {
                continue;
            }
            cursor = skipWhitespace(source, cursor + 1);
            if (cursor >= len || source.charAt(cursor) != '[') {
                continue;
            }
            int scanLimit = Math.min(len, cursor + MAX_VALUES_ARRAY_SCAN);
            int i = cursor + 1;
            while (i < scanLimit && keys.size() < MAX_AP_KEYS) {
                i = skipWhitespace(source, i);
                if (i >= scanLimit) {
                    break;
                }
                char c = source.charAt(i);
                if (c == ']') {
                    searchFrom = i + 1;
                    break;
                }
                if (c == ',') {
                    i++;
                    continue;
                }
                if (c == '\'' || c == '"') {
                    int keyStart = i + 1;
                    int maxKeyEnd = Math.min(scanLimit, keyStart + MAX_AP_KEY_LENGTH + 1);
                    int keyEnd = -1;
                    boolean valid = true;
                    for (int j = keyStart; j < maxKeyEnd; j++) {
                        char ch = source.charAt(j);
                        if (ch == c) {
                            keyEnd = j;
                            break;
                        }
                        if (!isValidApKeyChar(ch)) {
                            valid = false;
                        }
                    }
                    if (keyEnd < 0) {
                        // Unclosed or overly long string — advance past current scan window safely.
                        int fallbackClose = source.indexOf(c, keyStart);
                        if (fallbackClose < 0 || fallbackClose >= scanLimit) {
                            searchFrom = scanLimit;
                            break;
                        }
                        i = fallbackClose + 1;
                        continue;
                    }
                    if (valid && keyEnd > keyStart) {
                        keys.add(source.substring(keyStart, keyEnd));
                    }
                    i = keyEnd + 1;
                } else {
                    // Unexpected token inside values array — advance to next comma or bracket.
                    while (i < scanLimit && source.charAt(i) != ',' && source.charAt(i) != ']') {
                        i++;
                    }
                }
            }
        }
    }

    private static int skipWhitespace(String text, int index) {
        int i = index;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isJsIdentifierPart(char c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '_' || c == '$';
    }

    private static boolean isValidApKeyChar(char c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '_' || c == '$' || c == '.' || c == '-';
    }
}
