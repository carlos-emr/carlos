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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.eform.data.EForm;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Stage 6 passive renderer view profile and interactive-control stripping for the eForm browser
 * PDF composition pipeline.
 *
 * @since 2026-12-19
 */
final class EFormPdfPassiveViewProfile {

    private static final String SAVED_VIEW_PROFILE_PROPERTY =
            "eform_pdf_browser_saved_view_profile_enabled";
    private static final String SIGNATURE_CODE_MARKER = "${oscar_signature_code}";
    private static final String APCACHE_SCRIPT_NAME = "apcache.js";
    private static final String APCACHE_SERVLET_PATH = "/EFormApCacheForPdfGenerationServlet";

    /**
     * The interactive library scripts, by exact file name in lower case. A clinic's own script may
     * begin with the same word, and what it fills in belongs in the PDF. The signature control is
     * served with and without its extension.
     */
    private static final Set<String> STRIPPED_SCRIPTS = Set.of(
            "editcontrol.js",
            "editcontrol2.js",
            "eform_floating_toolbar.js",
            "faxcontrol.js",
            "imagecontrol.js",
            "printcontrol.js",
            "signaturecontrol",
            "signaturecontrol.jsp");

    /**
     * Matches standalone {@code insertEditControl()} invocations without consuming a trailing
     * semicolon so control-flow statements ({@code if (cond) insertEditControl(); else init();})
     * remain valid JavaScript.
     */
    private static final Pattern INSERT_EDIT_CONTROL_CALL = Pattern.compile(
            "(?<![\\w$])(?:window\\s*\\.\\s*)?insertEditControl\\s*\\(\\s*\\)");

    private static final String EDITOR_GLOBALS_SHIM_JS =
            "window.signatureControl=window.signatureControl||{};"
            + "window.signatureControl.initialize=function(){};"
            + "window.AddOtherFax=window.AddOtherFax||function(){return false;};"
            + "window.checkKeyResponse=window.checkKeyResponse||function(){return false;};"
            + "window.collapseFooter=window.collapseFooter||function(){};"
            + "window.consultantSearch=window.consultantSearch||function(){};"
            + "window.doHtml=window.doHtml||function(){};"
            + "window.editControlContents=window.editControlContents||function(){return \"\";};"
            + "window.fetchAttached=window.fetchAttached||function(){};"
            + "window.getMeasures=window.getMeasures||function(){};"
            + "window.insertEditControl=window.insertEditControl||function(){};"
            + "window.maximize=window.maximize||function(){};"
            + "window.parseTemplate=window.parseTemplate||function(){};"
            + "window.printKey=window.printKey||function(){};"
            + "window.saveRTL=window.saveRTL||function(){};"
            + "window.seteditControlContents=window.seteditControlContents||function(){};"
            + "window.Start=window.Start||function(){};"
            + "window.updateAttached=window.updateAttached||function(){};"
            + "window.usecss=window.usecss||function(){};"
            + "window.viewsource=window.viewsource||function(){};";

    private static final String CACHE_FALLBACK_SHIM_JS =
            "if(typeof window.cache===\"undefined\"){"
            + "window.cache=(typeof createCache===\"function\")"
            + "?createCache({defaultCacheResponseHandler:function(){},"
            + "cacheResponseErrorHandler:function(){}})"
            + ":{addMapping:function(){},put:function(){},isEmpty:function(){return true;}};"
            + "}";

    private EFormPdfPassiveViewProfile() {
    }

    /**
     * Applies Stage 6 passive view-profile transformations onto a parsed eForm {@link Document}
     * after Stage 5 asset/URL rewrites have run.
     *
     * @param document             parsed eForm document
     * @param eForm                loaded {@link EForm} providing metadata for hidden controls
     * @param effectiveContextPath normalized effective context path
     */
    static void apply(Document document, EForm eForm, int formDataId, String effectiveContextPath) {
        stripSignatureCodeMarker(document);
        Element apCacheScript = stripInteractiveScriptsAndLocateApCache(document);
        stripInlineInsertEditControlCalls(document);
        document.select("#edit-controllers, .edit-controllers, #eform_floating_toolbar").remove();

        boolean savedViewProfileEnabled = isSavedViewProfileEnabled();

        injectRuntimeHeadDependencies(document, effectiveContextPath, savedViewProfileEnabled, apCacheScript);
        appendMissingHiddenControls(document, eForm, formDataId, effectiveContextPath, savedViewProfileEnabled);
    }

    private static boolean isSavedViewProfileEnabled() {
        String configured = CarlosProperties.getInstance().getProperty(SAVED_VIEW_PROFILE_PROPERTY);
        if (configured == null || configured.isBlank()) {
            return true;
        }
        return CarlosProperties.getInstance().getBooleanProperty(SAVED_VIEW_PROFILE_PROPERTY, "true");
    }

    private static void stripSignatureCodeMarker(Document document) {
        for (Element element : document.getAllElements()) {
            for (var attr : element.attributes()) {
                String value = attr.getValue();
                if (value != null && value.contains(SIGNATURE_CODE_MARKER)) {
                    element.attr(attr.getKey(), value.replace(SIGNATURE_CODE_MARKER, ""));
                }
            }
            for (TextNode textNode : element.textNodes()) {
                String whole = textNode.getWholeText();
                if (whole.contains(SIGNATURE_CODE_MARKER)) {
                    textNode.text(whole.replace(SIGNATURE_CODE_MARKER, ""));
                }
            }
            for (DataNode dataNode : element.dataNodes()) {
                String whole = dataNode.getWholeData();
                if (whole.contains(SIGNATURE_CODE_MARKER)) {
                    dataNode.setWholeData(whole.replace(SIGNATURE_CODE_MARKER, ""));
                }
            }
        }
    }

    private static Element stripInteractiveScriptsAndLocateApCache(Document document) {
        Element apCacheScript = null;
        List<Element> toRemove = new ArrayList<>();
        for (Element script : document.select("script[src]")) {
            String scriptName = extractScriptNameLowercase(script.attr("src"));
            if (scriptName == null || scriptName.isEmpty()) {
                continue;
            }
            if (APCACHE_SCRIPT_NAME.equals(scriptName)) {
                if (apCacheScript == null) {
                    apCacheScript = script;
                }
                continue;
            }
            if (STRIPPED_SCRIPTS.contains(scriptName)) {
                toRemove.add(script);
            }
        }
        for (Element script : toRemove) {
            script.remove();
        }
        return apCacheScript;
    }

    /** The name of the script file, without the folder that an eForm may keep it in. */
    static String extractScriptNameLowercase(String rawSrc) {
        String name = extractFileName(rawSrc);
        return name == null ? null : EFormAssetResolver.fileNameOf(name).toLowerCase(Locale.ROOT);
    }

    /** The file an address loads: its {@code imagefile} value, or else the last part of its path. */
    static String extractFileName(String rawSrc) {
        if (rawSrc == null || rawSrc.isBlank()) {
            return null;
        }
        String src = rawSrc.trim().replace("&amp;", "&");
        String imageFile = extractImageFileParam(src);
        String candidate;
        if (imageFile != null) {
            candidate = imageFile;
        } else {
            String stripped = stripRemainingMarkers(src);
            int queryIdx = stripped.indexOf('?');
            if (queryIdx >= 0) {
                stripped = stripped.substring(0, queryIdx);
            }
            int hashIdx = stripped.indexOf('#');
            if (hashIdx >= 0) {
                stripped = stripped.substring(0, hashIdx);
            }
            int lastSlash = Math.max(stripped.lastIndexOf('/'), stripped.lastIndexOf('\\'));
            candidate = lastSlash >= 0 ? stripped.substring(lastSlash + 1) : stripped;
        }
        return candidate.trim();
    }

    private static String extractImageFileParam(String src) {
        int queryStart = src.indexOf('?');
        if (queryStart < 0) {
            return null;
        }
        String query = src.substring(queryStart + 1);
        int hashIdx = query.indexOf('#');
        if (hashIdx >= 0) {
            query = query.substring(0, hashIdx);
        }
        int start = 0;
        while (start <= query.length()) {
            int amp = query.indexOf('&', start);
            String pair = amp < 0 ? query.substring(start) : query.substring(start, amp);
            int eq = pair.indexOf('=');
            if (eq > 0 && "imagefile".equalsIgnoreCase(pair.substring(0, eq).trim())) {
                String rawVal = pair.substring(eq + 1);
                try {
                    return URLDecoder.decode(rawVal, StandardCharsets.UTF_8);
                } catch (IllegalArgumentException _) {
                    return rawVal;
                }
            }
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return null;
    }

    private static String stripRemainingMarkers(String src) {
        String result = src;
        String lower = result.toLowerCase(Locale.ROOT);
        int markerIdx = lower.indexOf("${oscar_image_path}");
        if (markerIdx >= 0) {
            result = result.substring(markerIdx + "${oscar_image_path}".length());
            lower = result.toLowerCase(Locale.ROOT);
        }
        int encodedIdx = lower.indexOf("$%7boscar_image_path%7d");
        if (encodedIdx >= 0) {
            result = result.substring(encodedIdx + "$%7boscar_image_path%7d".length());
        }
        return result;
    }

    private static void stripInlineInsertEditControlCalls(Document document) {
        for (Element script : document.select("script:not([src])")) {
            for (DataNode dataNode : script.dataNodes()) {
                String data = dataNode.getWholeData();
                if (data != null && data.contains("insertEditControl")) {
                    String cleaned = INSERT_EDIT_CONTROL_CALL.matcher(data).replaceAll("");
                    if (!cleaned.equals(data)) {
                        dataNode.setWholeData(cleaned);
                    }
                }
            }
        }
    }

    private static void injectRuntimeHeadDependencies(
            Document document,
            String effectiveContextPath,
            boolean savedViewProfileEnabled,
            Element apCacheScript) {
        Element head = document.head();
        int insertIndex = findHeadInsertionIndex(head);

        List<Node> nodes = new ArrayList<>();
        if (savedViewProfileEnabled) {
            nodes.add(new Element("link")
                    .attr("rel", "stylesheet")
                    .attr("href", effectiveContextPath + "/library/jquery/jquery-ui-1.14.2.min.css"));
            nodes.add(new Element("script")
                    .attr("src", effectiveContextPath + "/library/jquery/jquery-3.7.1.min.js"));
            nodes.add(new Element("script")
                    .attr("src", effectiveContextPath + "/library/jquery/jquery-ui-1.14.2.min.js"));
            nodes.add(new Element("script")
                    .attr("src", effectiveContextPath + "/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"));
        }

        Element renderFlagScript = new Element("script");
        renderFlagScript.appendChild(new DataNode("window.__carlosEformPdfRender=true;"));
        nodes.add(renderFlagScript);

        nodes.add(new Element("script")
                .attr("src", effectiveContextPath + "/eform/eform-runtime-compat.js"));

        Element globalsShimScript = new Element("script");
        globalsShimScript.appendChild(new DataNode(EDITOR_GLOBALS_SHIM_JS));
        nodes.add(globalsShimScript);

        Element cacheShimScript = new Element("script");
        cacheShimScript.appendChild(new DataNode(CACHE_FALLBACK_SHIM_JS));
        if (apCacheScript == null) {
            nodes.add(cacheShimScript);
        }

        head.insertChildren(insertIndex, nodes);

        if (apCacheScript != null && apCacheScript.hasParent()) {
            apCacheScript.after(cacheShimScript);
        }
    }

    private static int findHeadInsertionIndex(Element head) {
        int index = 0;
        List<Node> children = head.childNodes();
        while (index < children.size()) {
            Node child = children.get(index);
            if (child instanceof Element el) {
                String tag = el.tagName().toLowerCase(Locale.ROOT);
                if ("meta".equals(tag) || "title".equals(tag)) {
                    index++;
                    continue;
                }
                break;
            }
            index++;
        }
        return index;
    }

    private static void appendMissingHiddenControls(
            Document document,
            EForm eForm,
            int formDataId,
            String effectiveContextPath,
            boolean savedViewProfileEnabled) {
        Element body = document.body();
        appendHiddenInputIfAbsent(document, body, "context", effectiveContextPath);
        appendHiddenInputIfAbsent(document, body, "demographicNo", nullToEmpty(eForm.getDemographicNo()));
        appendHiddenInputIfAbsent(document, body, "fid", nullToEmpty(eForm.getFid()));
        String fdidValue = (eForm.getFdid() != null && !eForm.getFdid().isBlank())
                ? eForm.getFdid()
                : String.valueOf(formDataId);
        appendHiddenInputIfAbsent(document, body, "fdid", fdidValue);
        if (savedViewProfileEnabled) {
            appendHiddenInputIfAbsent(
                    document,
                    body,
                    "carlosEformRendererApCacheUrl",
                    effectiveContextPath + APCACHE_SERVLET_PATH);
        }

        if (!hasOtherFaxControl(document)) {
            Element firstForm = document.selectFirst("form");
            Element container = firstForm != null ? firstForm : body;
            container.appendChild(new Element("input")
                    .attr("type", "hidden")
                    .attr("id", "otherFaxInput")
                    .attr("name", "otherFaxInput")
                    .attr("value", ""));
        }
    }

    private static void appendHiddenInputIfAbsent(
            Document document, Element container, String name, String value) {
        if (hasNamedFormControl(document, name)) {
            return;
        }
        container.appendChild(new Element("input")
                .attr("type", "hidden")
                .attr("id", name)
                .attr("name", name)
                .attr("value", value));
    }

    private static boolean hasNamedFormControl(Document document, String name) {
        for (Element control : document.select("input[name], select[name], textarea[name]")) {
            if (name.equals(control.attr("name"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasOtherFaxControl(Document document) {
        for (Element control : document.select("input, select, textarea")) {
            if ("otherFaxInput".equals(control.attr("id"))
                    || "otherFaxInput".equals(control.attr("name"))) {
                return true;
            }
        }
        return false;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
