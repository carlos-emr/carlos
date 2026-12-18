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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.actions.DisplayImage2Action;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.SafeEncode;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.Node;
import org.jsoup.select.Elements;

/**
 * Performs DOM-scoped URL/marker rewriting, linear-time signature splicing, and passive view
 * profile transformation for loopback eForm PDF rendering while preserving document DOCTYPE
 * (Quirks vs Standards Mode).
 *
 * @since 2026-12-18
 */
final class EFormPdfDomTransformer {

    static final String IMAGE_SERVLET_PATH = "/EFormImageViewForPdfGenerationServlet";
    static final String SIGNATURE_UNRENDERED_MARKER =
            "<div id=\"carlos-signature-unrendered\" style=\"display:none\"></div>";
    static final String PROVIDER_STAMP_MISSING_MARKER =
            "<div id=\"carlos-provider-stamp-missing\" style=\"display:none\"></div>";

    private static final String IMAGE_MARKER = "${oscar_image_path}";
    private static final String ENCODED_IMAGE_MARKER = "$%7Boscar_image_path%7D";
    private static final String SIGNATURE_CODE_MARKER = "${oscar_signature_code}";
    private static final String SIGNATURE_PLACEHOLDER = "<div id=\"signatureDisplay\"></div>";
    private static final String SAVED_VIEW_PROFILE_PROP = "eform_pdf_browser_saved_view_profile_enabled";

    private static final Pattern LEGACY_DISPLAY_IMAGE_PATTERN =
            Pattern.compile("(?:(?<![A-Za-z0-9_.-])/[A-Za-z0-9_.-]+)?/eform/displayImage(?:\\.do)?");
    private static final Pattern INSERT_EDIT_CONTROL_CALL =
            Pattern.compile("\\binsertEditControl\\s*\\(\\s*\\)");

    private static final Set<String> INTERACTIVE_SCRIPTS = Set.of(
            "editcontrol2.js",
            "editcontrol.js",
            "printcontrol.js",
            "faxcontrol.js",
            "imagecontrol.js",
            "signaturecontrol.js",
            "signaturecontrol.jsp",
            "signaturecontrol.do",
            "signaturecontrol",
            "eform_floating_toolbar.js",
            "eform_floating_toolbar");

    private static final String STRIPPED_EDITOR_SHIM =
            "(function(){"
                    + "if(typeof window.cache==='undefined'){"
                    + "if(typeof window.createCache==='function'){"
                    + "window.cache=window.createCache({"
                    + "defaultCacheResponseHandler:function(){},"
                    + "cacheResponseErrorHandler:function(){}"
                    + "});"
                    + "}else{"
                    + "window.cache={"
                    + "addMapping:function(){},"
                    + "put:function(){},"
                    + "isEmpty:function(){return true;},"
                    + "clear:function(){}"
                    + "};"
                    + "}"
                    + "}"
                    + "window.Start=window.Start||function(){};"
                    + "window.insertEditControl=window.insertEditControl||function(){};"
                    + "window.parseTemplate=window.parseTemplate||function(){};"
                    + "window.editControlContents=window.editControlContents||function(){return '';};"
                    + "window.seteditControlContents=window.seteditControlContents||function(){};"
                    + "window.doHtml=window.doHtml||function(){};"
                    + "window.printKey=window.printKey||function(){};"
                    + "window.checkKeyResponse=window.checkKeyResponse||function(){return false;};"
                    + "window.getMeasures=window.getMeasures||function(){};"
                    + "window.updateAttached=window.updateAttached||function(){};"
                    + "window.fetchAttached=window.fetchAttached||function(){};"
                    + "window.consultantSearch=window.consultantSearch||function(){};"
                    + "window.saveRTL=window.saveRTL||function(){};"
                    + "window.maximize=window.maximize||function(){};"
                    + "window.viewsource=window.viewsource||function(){};"
                    + "window.usecss=window.usecss||function(){};"
                    + "window.collapseFooter=window.collapseFooter||function(){};"
                    + "})();";

    record SignatureGeometry(String height, String width, String top, String left) {
    }

    private EFormPdfDomTransformer() {
    }

    /**
     * Splices stored {@code signatureValue} entries into {@code <div id="signatureDisplay"></div>}
     * with explicit {@code px} units, failing closed with {@link IllegalStateException} when
     * geometry or URL normalization is invalid.
     */
    static String spliceSignatures(String html, List<EFormValue> formValues, String effectiveContextPath) {
        String current = html;
        for (EFormValue value : formValues) {
            if (value == null || !"signatureValue".equals(value.getVarName())) {
                continue;
            }
            String storedSignature = value.getVarValue();
            if (storedSignature == null || storedSignature.isBlank()) {
                continue;
            }
            SignatureGeometry geometry = findSignatureGeometry(current);
            if (geometry == null) {
                throw new IllegalStateException("Missing signatureControl.initialize geometry for signed eForm");
            }
            String normalizedUrl = EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                    storedSignature, effectiveContextPath);
            if (normalizedUrl == null) {
                throw new IllegalStateException("Invalid stored signature URL for signed eForm");
            }
            String replacement = "<div id=\"signatureDisplay\"><img src=\""
                    + SafeEncode.forHtmlAttribute(normalizedUrl)
                    + "\" style=\"position:absolute;left:" + geometry.left()
                    + "px;top:" + geometry.top()
                    + "px;width:" + geometry.width()
                    + "px;height:" + geometry.height()
                    + "px;\" /> </div>";
            int placeholderIdx = current.indexOf(SIGNATURE_PLACEHOLDER);
            if (placeholderIdx < 0) {
                current = current + SIGNATURE_UNRENDERED_MARKER;
            } else {
                current = current.substring(0, placeholderIdx)
                        + replacement
                        + current.substring(placeholderIdx + SIGNATURE_PLACEHOLDER.length());
            }
        }
        return current;
    }

    /**
     * Linear-time $O(N)$ bounded scanner for
     * {@code signatureControl.initialize({ eform:true, height:<h>, width:<w>, top:<t>, left:<l> })}.
     */
    static SignatureGeometry findSignatureGeometry(String html) {
        if (html == null || html.isEmpty()) {
            return null;
        }
        final String anchor = "signatureControl.initialize";
        int searchFrom = 0;
        int len = html.length();
        while (searchFrom < len) {
            int idx = html.indexOf(anchor, searchFrom);
            if (idx < 0) {
                return null;
            }
            int pos = skipWhitespace(html, idx + anchor.length());
            if (pos >= len || html.charAt(pos) != '(') {
                searchFrom = idx + anchor.length();
                continue;
            }
            pos = skipWhitespace(html, pos + 1);
            if (pos >= len || html.charAt(pos) != '{') {
                searchFrom = idx + anchor.length();
                continue;
            }
            int objStart = pos + 1;
            int scanLimit = Math.min(len, objStart + 2048);
            int objEnd = html.indexOf('}', objStart);
            if (objEnd < 0 || objEnd > scanLimit) {
                searchFrom = objStart;
                continue;
            }
            int afterBrace = skipWhitespace(html, objEnd + 1);
            if (afterBrace >= len || html.charAt(afterBrace) != ')') {
                searchFrom = objEnd + 1;
                continue;
            }
            SignatureGeometry parsed = parseGeometryObject(html.substring(objStart, objEnd));
            if (parsed != null) {
                return parsed;
            }
            searchFrom = afterBrace + 1;
        }
        return null;
    }

    private static SignatureGeometry parseGeometryObject(String body) {
        Map<String, String> fields = new HashMap<>();
        String[] entries = body.split(",");
        for (String entry : entries) {
            int colon = entry.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = stripQuotes(entry.substring(0, colon).trim());
            String val = stripQuotes(entry.substring(colon + 1).trim());
            fields.put(key, val);
        }
        if (!"true".equals(fields.get("eform"))) {
            return null;
        }
        String height = fields.get("height");
        String width = fields.get("width");
        String top = fields.get("top");
        String left = fields.get("left");
        if (isDigitsOnly(height) && isDigitsOnly(width) && isDigitsOnly(top) && isDigitsOnly(left)) {
            return new SignatureGeometry(height, width, top, left);
        }
        return null;
    }

    private static String stripQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '\'' && last == '\'') || (first == '"' && last == '"')) {
                return value.substring(1, value.length() - 1).trim();
            }
        }
        return value;
    }

    private static boolean isDigitsOnly(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    private static int skipWhitespace(String text, int start) {
        int i = start;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }

    /**
     * Executes Steps 5 and 6 of the composition pipeline: DOM-scoped URL/marker rewrites,
     * DoNotPrint hiding, optional {@code stamps.js} pruning, interactive script stripping,
     * stripped-editor shim injection, saved-view dependencies, and hidden form inputs.
     */
    static String rewriteDomAndApplyPassiveProfile(String html, EForm eForm, String effectiveContextPath) {
        String ctx = effectiveContextPath == null ? "" : effectiveContextPath;
        String imageServletBase = ctx + IMAGE_SERVLET_PATH;

        // Pre-DOM relative rewrites (.do before non-.do) & marker leading-slash fold
        String working = html
                .replace("../eform/displayImage.do", imageServletBase)
                .replace("../eform/displayImage", imageServletBase)
                .replace("../share/", ctx + "/share/");
        working = EFormAssetReferences.foldMarkerLeadingSlash(working);
        working = working.replace(SIGNATURE_CODE_MARKER, "");

        Document doc = Jsoup.parse(working);
        doc.outputSettings()
                .syntax(Document.OutputSettings.Syntax.html)
                .escapeMode(Entities.EscapeMode.xhtml)
                .charset(StandardCharsets.UTF_8)
                .prettyPrint(false);

        // Step 5: DOM-scoped attribute & script/style DataNode rewrites
        rewriteElementAttributes(doc, imageServletBase);
        rewriteScriptAndStyleDataNodes(doc, imageServletBase);
        hideDoNotPrintBlocks(doc);
        pruneMissingStampsScript(doc);

        // Step 6: Interactive script stripping, shim injection & saved-view profile
        stripInteractiveScriptsAndControls(doc);
        injectStrippedEditorShim(doc);
        injectRuntimeDependencies(doc, ctx);
        appendMissingHiddenInputs(doc, eForm, ctx);

        return doc.outerHtml();
    }

    private static void rewriteElementAttributes(Document doc, String imageServletBase) {
        String markerReplacement = imageServletBase + "?imagefile=";
        for (Element el : doc.getAllElements()) {
            String tag = el.tagName().toLowerCase(Locale.ROOT);
            for (Attribute attr : el.attributes()) {
                String key = attr.getKey();
                String lowerKey = key.toLowerCase(Locale.ROOT);
                // Never rewrite clinical field values in <input value="...">
                if ("input".equals(tag) && "value".equals(lowerKey)) {
                    continue;
                }
                String orig = attr.getValue();
                if (orig == null || orig.isEmpty()) {
                    continue;
                }
                String updated = orig;
                if (updated.contains(IMAGE_MARKER)) {
                    updated = updated.replace(IMAGE_MARKER, markerReplacement);
                }
                if (updated.contains(ENCODED_IMAGE_MARKER)) {
                    updated = updated.replace(ENCODED_IMAGE_MARKER, markerReplacement);
                }
                if (updated.contains("/eform/displayImage")) {
                    updated = LEGACY_DISPLAY_IMAGE_PATTERN.matcher(updated).replaceAll(
                            Matcher.quoteReplacement(imageServletBase));
                }
                if (updated.contains(markerReplacement)) {
                    boolean wholeUrlAttr = "src".equals(lowerKey) || "href".equals(lowerKey);
                    updated = encodeImageFileValues(updated, markerReplacement, wholeUrlAttr);
                }
                if (!updated.equals(orig)) {
                    attr.setValue(updated);
                }
            }
        }
    }

    static String encodeImageFileValues(String attrValue, String prefix, boolean wholeUrlAttr) {
        String trimmedLeading = attrValue.stripLeading();
        if (wholeUrlAttr && trimmedLeading.startsWith(prefix)) {
            int prefixIdx = attrValue.indexOf(prefix);
            int valStart = prefixIdx + prefix.length();
            int valEnd = attrValue.length();
            for (int i = valStart; i < attrValue.length(); i++) {
                char ch = attrValue.charAt(i);
                if (ch == '&' || ch == '#') {
                    valEnd = i;
                    break;
                }
            }
            String rawName = attrValue.substring(valStart, valEnd);
            return attrValue.substring(0, valStart)
                    + percentEncodeHostileFilenameChars(rawName)
                    + attrValue.substring(valEnd);
        }

        // Embedded CSS/attribute occurrences such as background-image:url('...') or url(...)
        StringBuilder out = new StringBuilder(attrValue.length() + 16);
        int pos = 0;
        while (pos < attrValue.length()) {
            int idx = attrValue.indexOf(prefix, pos);
            if (idx < 0) {
                out.append(attrValue, pos, attrValue.length());
                break;
            }
            out.append(attrValue, pos, idx + prefix.length());
            char enclosingQuote = idx > 0 && (attrValue.charAt(idx - 1) == '\'' || attrValue.charAt(idx - 1) == '"')
                    ? attrValue.charAt(idx - 1)
                    : 0;
            int valStart = idx + prefix.length();
            int valEnd = valStart;
            while (valEnd < attrValue.length()) {
                char ch = attrValue.charAt(valEnd);
                if (enclosingQuote != 0) {
                    if (ch == enclosingQuote || ch == '&' || ch == '#') {
                        break;
                    }
                } else {
                    if (ch == '\'' || ch == '"' || ch == ')' || ch == '&' || ch == '#' || Character.isWhitespace(ch)) {
                        break;
                    }
                }
                valEnd++;
            }
            out.append(percentEncodeHostileFilenameChars(attrValue.substring(valStart, valEnd)));
            pos = valEnd;
        }
        return out.toString();
    }

    static String percentEncodeHostileFilenameChars(String filename) {
        StringBuilder sb = new StringBuilder(filename.length() + 8);
        for (int i = 0; i < filename.length(); i++) {
            char ch = filename.charAt(i);
            switch (ch) {
                case '+' -> sb.append("%2B");
                case ' ' -> sb.append("%20");
                case '[' -> sb.append("%5B");
                case ']' -> sb.append("%5D");
                case '{' -> sb.append("%7B");
                case '}' -> sb.append("%7D");
                case '|' -> sb.append("%7C");
                case '\\' -> sb.append("%5C");
                case '^' -> sb.append("%5E");
                case '(' -> sb.append("%28");
                case ')' -> sb.append("%29");
                default -> sb.append(ch);
            }
        }
        return sb.toString();
    }

    private static void rewriteScriptAndStyleDataNodes(Document doc, String imageServletBase) {
        String markerReplacement = imageServletBase + "?imagefile=";
        for (Element el : doc.select("script, style")) {
            for (DataNode dataNode : el.dataNodes()) {
                String orig = dataNode.getWholeData();
                if (orig == null || orig.isEmpty()) {
                    continue;
                }
                // IMPORTANT: rewrite ONLY literal ${oscar_image_path} and /eform/displayImage(.do).
                // NEVER rewrite $%7Boscar_image_path%7D inside <script> DataNodes!
                String updated = orig.replace(IMAGE_MARKER, markerReplacement);
                if (updated.contains("/eform/displayImage")) {
                    updated = LEGACY_DISPLAY_IMAGE_PATTERN.matcher(updated).replaceAll(
                            Matcher.quoteReplacement(imageServletBase));
                }
                if ("script".equalsIgnoreCase(el.tagName())) {
                    // Remove insertEditControl() while preserving any trailing ';'
                    updated = INSERT_EDIT_CONTROL_CALL.matcher(updated).replaceAll("");
                }
                if (!updated.equals(orig)) {
                    dataNode.setWholeData(updated);
                }
            }
        }
    }

    private static void hideDoNotPrintBlocks(Document doc) {
        for (Element el : doc.select("div.DoNotPrint[style]")) {
            String style = el.attr("style");
            if (!style.toLowerCase(Locale.ROOT).contains("display:none")
                    && !style.toLowerCase(Locale.ROOT).contains("display: none")) {
                el.attr("style", "display:none;" + style);
            }
        }
    }

    private static void pruneMissingStampsScript(Document doc) {
        List<Element> stampScripts = new ArrayList<>();
        for (Element script : doc.select("script[src]")) {
            String src = script.attr("src");
            if (src.toLowerCase(Locale.ROOT).contains("stamps.js")) {
                stampScripts.add(script);
            }
        }
        if (stampScripts.isEmpty()) {
            return;
        }
        try {
            File stampsFile = DisplayImage2Action.getImageFile("stamps.js");
            if (stampsFile == null || !stampsFile.isFile()) {
                for (Element script : stampScripts) {
                    script.remove();
                }
            }
        } catch (Exception _) {
            // Leave HTML untouched when directory lookup fails.
        }
    }

    private static void stripInteractiveScriptsAndControls(Document doc) {
        List<Element> scriptsToRemove = new ArrayList<>();
        for (Element script : doc.select("script[src]")) {
            String targetName = extractScriptTargetName(script.attr("src"));
            if (targetName != null && !"apcache.js".equals(targetName) && INTERACTIVE_SCRIPTS.contains(targetName)) {
                scriptsToRemove.add(script);
            }
        }
        for (Element script : scriptsToRemove) {
            script.remove();
        }
        doc.select("#edit-controllers, .edit-controllers, #eform_floating_toolbar").remove();
    }

    static String extractScriptTargetName(String rawSrc) {
        if (rawSrc == null || rawSrc.isBlank()) {
            return null;
        }
        String src = rawSrc.trim();
        if (src.startsWith(IMAGE_MARKER)) {
            src = src.substring(IMAGE_MARKER.length());
        } else if (src.startsWith(ENCODED_IMAGE_MARKER)) {
            src = src.substring(ENCODED_IMAGE_MARKER.length());
        }
        String lower = src.toLowerCase(Locale.ROOT);
        int queryIdx = lower.indexOf('?');
        if (queryIdx >= 0) {
            String query = src.substring(queryIdx + 1).replace("&amp;", "&");
            for (String param : query.split("&")) {
                int eq = param.indexOf('=');
                if (eq > 0 && "imagefile".equalsIgnoreCase(param.substring(0, eq).trim())) {
                    String val = param.substring(eq + 1).trim();
                    int hash = val.indexOf('#');
                    if (hash >= 0) {
                        val = val.substring(0, hash);
                    }
                    int slash = Math.max(val.lastIndexOf('/'), val.lastIndexOf('\\'));
                    if (slash >= 0) {
                        val = val.substring(slash + 1);
                    }
                    return val.toLowerCase(Locale.ROOT);
                }
            }
        }
        String pathOnly = queryIdx >= 0 ? src.substring(0, queryIdx) : src;
        int hash = pathOnly.indexOf('#');
        if (hash >= 0) {
            pathOnly = pathOnly.substring(0, hash);
        }
        int slash = pathOnly.lastIndexOf('/');
        String segment = slash >= 0 ? pathOnly.substring(slash + 1) : pathOnly;
        return segment.isEmpty() ? null : segment.toLowerCase(Locale.ROOT);
    }

    private static void injectStrippedEditorShim(Document doc) {
        Element shimScript = new Element("script");
        shimScript.appendChild(new DataNode(STRIPPED_EDITOR_SHIM));

        Element apCacheScript = null;
        for (Element script : doc.select("script[src]")) {
            if (script.attr("src").contains("APCache.js")) {
                apCacheScript = script;
                break;
            }
        }
        if (apCacheScript != null) {
            apCacheScript.after(shimScript);
        } else {
            doc.head().appendChild(shimScript);
        }
    }

    private static void injectRuntimeDependencies(Document doc, String ctx) {
        boolean savedViewEnabled = CarlosProperties.getInstance()
                .getBooleanProperty(SAVED_VIEW_PROFILE_PROP, "true");

        List<Node> nodesToInsert = new ArrayList<>();
        if (savedViewEnabled) {
            Element jqueryUiCss = new Element("link")
                    .attr("rel", "stylesheet")
                    .attr("type", "text/css")
                    .attr("href", ctx + "/library/jquery/jquery-ui-1.14.2.min.css");
            Element jqueryJs = new Element("script")
                    .attr("src", ctx + "/library/jquery/jquery-3.7.1.min.js");
            Element jqueryUiJs = new Element("script")
                    .attr("src", ctx + "/library/jquery/jquery-ui-1.14.2.min.js");
            Element bootstrapJs = new Element("script")
                    .attr("src", ctx + "/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js");
            nodesToInsert.add(jqueryUiCss);
            nodesToInsert.add(jqueryJs);
            nodesToInsert.add(jqueryUiJs);
            nodesToInsert.add(bootstrapJs);
        }

        Element renderFlagScript = new Element("script");
        renderFlagScript.appendChild(new DataNode("window.__carlosEformPdfRender=true;"));
        Element compatScript = new Element("script")
                .attr("src", ctx + "/eform/eform-runtime-compat.js");
        Element guardScript = new Element("script");
        guardScript.appendChild(new DataNode(
                "window.signatureControl=window.signatureControl||{};"
                        + "window.signatureControl.initialize=function(){};"
                        + "window.AddOtherFax=window.AddOtherFax||function(){return false;};"));

        nodesToInsert.add(renderFlagScript);
        nodesToInsert.add(compatScript);
        nodesToInsert.add(guardScript);

        Element head = doc.head();
        int insertIndex = 0;
        List<Node> headChildren = head.childNodes();
        while (insertIndex < headChildren.size()) {
            Node child = headChildren.get(insertIndex);
            if (child instanceof Element el) {
                String tag = el.tagName().toLowerCase(Locale.ROOT);
                if ("meta".equals(tag) || "title".equals(tag)) {
                    insertIndex++;
                    continue;
                }
            }
            break;
        }
        head.insertChildren(insertIndex, nodesToInsert);
    }

    private static void appendMissingHiddenInputs(Document doc, EForm eForm, String ctx) {
        boolean savedViewEnabled = CarlosProperties.getInstance()
                .getBooleanProperty(SAVED_VIEW_PROFILE_PROP, "true");
        Element body = doc.body();

        appendHiddenInputIfMissing(doc, body, "context", ctx);
        appendHiddenInputIfMissing(doc, body, "demographicNo", nullSafe(eForm.getDemographicNo()));
        appendHiddenInputIfMissing(doc, body, "fid", nullSafe(eForm.getFid()));
        appendHiddenInputIfMissing(doc, body, "fdid", nullSafe(eForm.getFdid()));
        if (savedViewEnabled) {
            appendHiddenInputIfMissing(
                    doc, body, "carlosEformRendererApCacheUrl", ctx + "/EFormApCacheForPdfGenerationServlet");
        }

        if (doc.getElementById("otherFaxInput") == null) {
            Element faxContainer = doc.selectFirst("form");
            if (faxContainer == null) {
                faxContainer = body;
            }
            faxContainer.appendChild(new Element("input")
                    .attr("type", "hidden")
                    .attr("id", "otherFaxInput")
                    .attr("name", "otherFaxInput")
                    .attr("value", ""));
        }
    }

    private static void appendHiddenInputIfMissing(Document doc, Element target, String name, String value) {
        Elements existing = doc.select("input[name=" + name + "], select[name=" + name + "], textarea[name=" + name + "]");
        if (!existing.isEmpty()) {
            return;
        }
        target.appendChild(new Element("input")
                .attr("type", "hidden")
                .attr("name", name)
                .attr("value", value));
    }

    private static String nullSafe(String val) {
        return val == null ? "" : val;
    }
}
