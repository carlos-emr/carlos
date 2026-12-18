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

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.eform.data.EForm;
import org.jsoup.Jsoup;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

/**
 * Transforms a saved eForm DOM into the passive browser-PDF renderer profile: removes interactive
 * editor controls/scripts while preserving {@code APCache.js}, installs the guarded stripped-editor
 * JS shim, injects jQuery/jQuery UI/Bootstrap JS (omitting Bootstrap CSS) and runtime compat hooks,
 * and populates hidden renderer context inputs.
 *
 * @since 2026-12-18
 */
final class EFormPdfViewProfileTransformer {

    private static final String SIGNATURE_MARKER = "${oscar_signature_code}";
    private static final String SAVED_VIEW_PROFILE_PROP = "eform_pdf_browser_saved_view_profile_enabled";

    private static final Set<String> INTERACTIVE_SCRIPTS = Set.of(
            "editcontrol2.js",
            "editcontrol.js",
            "printcontrol.js",
            "faxcontrol.js",
            "imagecontrol.js",
            "signaturecontrol.js",
            "signaturecontrol.jsp",
            "signaturecontrol",
            "eform_floating_toolbar.js",
            "eform_floating_toolbar");

    private static final Pattern INSERT_EDIT_CONTROL_CALL = Pattern.compile("insertEditControl\\s*\\(\\s*\\)\\s*;?");
    private static final Pattern IMAGE_FILE_QUERY_PARAM = Pattern.compile("(?:\\?|&)imagefile=([^&#]+)");

    private static final String STRIPPED_EDITOR_SHIM_JS =
            "(function(w){"
                    + "if(typeof w.cache==='undefined'){"
                    + "if(typeof w.createCache==='function'){"
                    + "w.cache=w.createCache({"
                    + "defaultCacheResponseHandler:function(){},"
                    + "cacheResponseErrorHandler:function(){}"
                    + "});"
                    + "}else{"
                    + "w.cache={"
                    + "addMapping:function(){},"
                    + "put:function(){},"
                    + "isEmpty:function(){return true;},"
                    + "clear:function(){}"
                    + "};"
                    + "}"
                    + "}"
                    + "w.Start=w.Start||function(){};"
                    + "w.insertEditControl=w.insertEditControl||function(){};"
                    + "w.parseTemplate=w.parseTemplate||function(){};"
                    + "w.editControlContents=w.editControlContents||function(){return '';};"
                    + "w.seteditControlContents=w.seteditControlContents||function(){};"
                    + "w.doHtml=w.doHtml||function(){};"
                    + "w.printKey=w.printKey||function(){};"
                    + "w.checkKeyResponse=w.checkKeyResponse||function(){return false;};"
                    + "w.getMeasures=w.getMeasures||function(){};"
                    + "w.updateAttached=w.updateAttached||function(){};"
                    + "w.fetchAttached=w.fetchAttached||function(){};"
                    + "w.consultantSearch=w.consultantSearch||function(){};"
                    + "w.saveRTL=w.saveRTL||function(){};"
                    + "w.maximize=w.maximize||function(){};"
                    + "w.viewsource=w.viewsource||function(){};"
                    + "w.usecss=w.usecss||function(){};"
                    + "w.collapseFooter=w.collapseFooter||function(){};"
                    + "})(window);";

    private static final String SIGNATURE_AND_FAX_NOOP_JS =
            "(function(w){"
                    + "w.signatureControl=w.signatureControl||{};"
                    + "w.signatureControl.initialize=function(){};"
                    + "w.AddOtherFax=function(){return false;};"
                    + "})(window);";

    private EFormPdfViewProfileTransformer() {
    }

    /**
     * Applies the passive renderer view profile to {@code eForm}.
     *
     * @param eForm target eForm model
     * @param contextPath application context path
     * @param formDataId saved form data ID string
     */
    static void applyRendererViewProfile(EForm eForm, String contextPath, String formDataId) {
        if (eForm == null || eForm.getFormHtml() == null) {
            return;
        }
        String stripped = eForm.getFormHtml().replace(SIGNATURE_MARKER, "");
        Document document = Jsoup.parse(stripped);
        EFormPdfLetterProcessor.configureDocumentOutput(document);

        removeInteractiveEditorContent(document);
        installStrippedEditorShim(document);

        String normalizedCtx = EFormPdfSignatureSplicer.normalizeContextPath(contextPath);
        boolean savedViewEnabled = isSavedViewProfileEnabled();
        insertRuntimeDependencies(document, normalizedCtx, savedViewEnabled);
        ensureHiddenRendererInputs(document, eForm, normalizedCtx, formDataId, savedViewEnabled);

        eForm.setFormHtml(document.html());
    }

    private static void removeInteractiveEditorContent(Document document) {
        for (Element script : new ArrayList<>(document.select("script[src]"))) {
            String resolvedName = resolveScriptFilename(script.attr("src"));
            if (resolvedName != null && INTERACTIVE_SCRIPTS.contains(resolvedName)) {
                script.remove();
            }
        }
        for (Element inlineScript : document.select("script:not([src])")) {
            String data = inlineScript.data();
            if (data.contains("insertEditControl")) {
                String cleaned = INSERT_EDIT_CONTROL_CALL.matcher(data).replaceAll("");
                if (!cleaned.equals(data)) {
                    inlineScript.empty();
                    inlineScript.appendChild(new DataNode(cleaned));
                }
            }
        }
        document.select("#edit-controllers, .edit-controllers, #eform_floating_toolbar").remove();
    }

    private static void installStrippedEditorShim(Document document) {
        Element shimScript = inlineScript(STRIPPED_EDITOR_SHIM_JS);
        Element apCacheScript = document.selectFirst("script[src*=APCache.js]");
        if (apCacheScript != null) {
            apCacheScript.after(shimScript);
        } else {
            document.head().appendChild(shimScript);
        }
    }

    private static void insertRuntimeDependencies(
            Document document, String normalizedCtx, boolean savedViewEnabled) {
        Element head = document.head();
        int insertIndex = findIndexAfterLeadingMetaAndTitle(head);

        List<Element> deps = new ArrayList<>();
        if (savedViewEnabled) {
            deps.add(stylesheet(normalizedCtx + "/library/jquery/jquery-ui-1.14.2.min.css"));
            deps.add(script(normalizedCtx + "/library/jquery/jquery-3.7.1.min.js"));
            deps.add(script(normalizedCtx + "/library/jquery/jquery-ui-1.14.2.min.js"));
            deps.add(script(normalizedCtx + "/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"));
        }
        deps.add(inlineScript("window.__carlosEformPdfRender=true;"));
        deps.add(script(normalizedCtx + "/eform/eform-runtime-compat.js"));
        deps.add(inlineScript(SIGNATURE_AND_FAX_NOOP_JS));

        for (int i = 0; i < deps.size(); i++) {
            head.insertChildren(insertIndex + i, deps.get(i));
        }
    }

    private static int findIndexAfterLeadingMetaAndTitle(Element head) {
        List<Node> children = head.childNodes();
        int index = 0;
        while (index < children.size()) {
            Node child = children.get(index);
            if (child instanceof Element el) {
                String tag = el.normalName();
                if ("meta".equals(tag) || "title".equals(tag)) {
                    index++;
                    continue;
                }
                break;
            }
            // Skip whitespace text nodes between leading meta/title elements
            if (child.toString().isBlank()) {
                index++;
                continue;
            }
            break;
        }
        return index;
    }

    private static void ensureHiddenRendererInputs(
            Document document,
            EForm eForm,
            String normalizedCtx,
            String formDataId,
            boolean savedViewEnabled) {
        Element body = document.body();
        addHiddenRendererValue(body, "context", normalizedCtx);
        addHiddenRendererValue(body, "demographicNo", safeValue(eForm.getDemographicNo()));
        addHiddenRendererValue(body, "fid", safeValue(eForm.getFid()));
        addHiddenRendererValue(body, "fdid", safeValue(formDataId));
        if (savedViewEnabled) {
            addHiddenRendererValue(
                    body,
                    "carlosEformRendererApCacheUrl",
                    normalizedCtx + "/EFormApCacheForPdfGenerationServlet");
        }
        if (document.selectFirst("#otherFaxInput") == null) {
            Element target = document.selectFirst("form");
            if (target == null) {
                target = body;
            }
            Element faxInput = new Element("input")
                    .attr("type", "hidden")
                    .attr("id", "otherFaxInput")
                    .attr("name", "otherFaxInput")
                    .attr("value", "");
            target.appendChild(faxInput);
        }
    }

    private static void addHiddenRendererValue(Element body, String name, String value) {
        if (body.ownerDocument() != null
                && (body.ownerDocument().getElementById(name) != null
                        || body.ownerDocument().selectFirst("input[name=" + name + "]") != null)) {
            return;
        }
        Element input = new Element("input")
                .attr("type", "hidden")
                .attr("name", name)
                .attr("id", name)
                .attr("value", value);
        body.appendChild(input);
    }

    static boolean isSavedViewProfileEnabled() {
        String configured = CarlosProperties.getInstance().getProperty(SAVED_VIEW_PROFILE_PROP);
        return configured == null || "true".equalsIgnoreCase(configured.trim());
    }

    static String resolveScriptFilename(String rawSrc) {
        if (rawSrc == null || rawSrc.isBlank()) {
            return null;
        }
        String imageFile = imageFileFromUrl(rawSrc);
        if (imageFile != null && !imageFile.isBlank()) {
            return imageFile.trim().toLowerCase(Locale.ROOT);
        }
        String lastSegment = lastPathSegment(rawSrc);
        return lastSegment == null ? null : lastSegment.toLowerCase(Locale.ROOT);
    }

    static String imageFileFromUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        Matcher matcher = IMAGE_FILE_QUERY_PARAM.matcher(rawUrl);
        if (!matcher.find()) {
            return null;
        }
        String encoded = matcher.group(1);
        try {
            return URLDecoder.decode(encoded.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return encoded;
        }
    }

    static String lastPathSegment(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String cleaned = rawUrl.trim();
        int hash = cleaned.indexOf('#');
        if (hash >= 0) {
            cleaned = cleaned.substring(0, hash);
        }
        int query = cleaned.indexOf('?');
        if (query >= 0) {
            cleaned = cleaned.substring(0, query);
        }
        int slash = cleaned.lastIndexOf('/');
        String segment = slash >= 0 ? cleaned.substring(slash + 1) : cleaned;
        int semicolon = segment.indexOf(';');
        if (semicolon >= 0) {
            segment = segment.substring(0, semicolon);
        }
        return segment.isEmpty() ? null : segment;
    }

    private static Element script(String source) {
        return new Element("script").attr("src", source);
    }

    private static Element inlineScript(String body) {
        Element script = new Element("script");
        script.appendChild(new DataNode(body));
        return script;
    }

    private static Element stylesheet(String href) {
        return new Element("link").attr("rel", "stylesheet").attr("href", href);
    }

    private static String safeValue(String value) {
        return value == null ? "" : value;
    }
}
