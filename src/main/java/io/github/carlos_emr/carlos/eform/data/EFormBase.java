/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.eform.data;

import org.jsoup.nodes.Document;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.eform.util.EFormAssetReferences;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.util.StringBuilderUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class EFormBase {
    protected final String imageMarker = "${oscar_image_path}";
    protected final String jsMarker = "${oscar_javascript_path}";
    protected final String signatureMarker = "${oscar_signature_code}";
    protected final String sourceMarker = "${source}";
    protected final String fdidMarker = "${fdid}";

    protected String fdid;
    protected String fid;
    protected String formName;
    protected String formSubject;
    protected String formHtml;
    protected String formFileName;
    protected String formCreator;
    protected String demographicNo;
    protected String providerNo;
    protected String formDate;
    protected String formTime;
    protected boolean showLatestFormOnly = false;
    protected boolean patientIndependent = false;
    protected String roleType;
    private Document document;
    private String realPath;

    public EFormBase() {

    }

    public EFormBase(String fid, String formName, String formSubject,
                     String formFileName, String formHtml, String roleType) {
        this.fid = fid;
        this.formName = formName;
        this.formSubject = formSubject;
        this.formHtml = formHtml;
        this.formFileName = formFileName;
        this.roleType = roleType;
        dateTimeStamp();
    }

    public EFormBase(String fid, String formName, String formSubject,
                     String formFileName, String formHtml, boolean showLatestFormOnly, boolean patientIndependent, String roleType) {
        this.fid = fid;
        this.formName = formName;
        this.formSubject = formSubject;
        this.formHtml = formHtml;
        this.formFileName = formFileName;
        this.showLatestFormOnly = showLatestFormOnly;
        this.patientIndependent = patientIndependent;
        this.roleType = roleType;
        dateTimeStamp();
    }

    public void setImagePath() {
        setImagePath("/oscar");
    }

    /**
     * Substitutes the eForm asset marker with the live asset route.
     *
     * <p>Bare-filename references are folded onto the marker first, so a package authored as a
     * self-contained folder ({@code src="jSignature.min.js"}) reaches the same route as one using
     * the marker. Ordering is load-bearing and one-way: normalization must see the marker-free
     * HTML, and once the marker is substituted the value carries its own {@code ?} and {@code =}
     * and is no longer a bare name. See {@link EFormAssetReferences} for why the rewrite targets
     * the marker rather than a finished URL.</p>
     */
    public void setImagePath(String contextPath) {
        formHtml = EFormAssetReferences.normalizeBareAssetReferences(
                EFormAssetReferences.foldLiteralMarkerLeadingSlash(formHtml));
        String output = contextPath + "/eform/displayImage?imagefile=";
        List<int[]> scriptTexts = scriptTexts(formHtml);
        StringBuilder html = new StringBuilder(formHtml);
        int pointer = StringBuilderUtils.indexOfIgnoreCase(html, imageMarker, 0);
        while (pointer >= 0) {
            // Read the delimiter before rewriting: once the prefix is substituted it contains its
            // own '=' and '?', so the opening quote can no longer be found by scanning backwards.
            char openingDelimiter = pointer > 0 ? html.charAt(pointer - 1) : '\0';
            // Every change so far lies before this marker, so its place in the authored form follows from the length.
            int authored = pointer - (html.length() - formHtml.length());
            boolean inScript = scriptTexts.stream().anyMatch(text -> text[0] <= authored && authored < text[1]);
            html = html.replace(pointer, pointer + imageMarker.length(), output);
            encodeUrlHostileFileNameCharacters(html, pointer + output.length(), openingDelimiter, inScript);
            pointer = StringBuilderUtils.indexOfIgnoreCase(html, imageMarker, 0);
        }
        // Only the saved-instance constructor sets fdid. Template-based saves share this method.
        formHtml = fdid == null ? html.toString()
                : EFormAssetReferences.withoutDuplicateViewerScripts(html.toString(), output);
    }

    /** A script element's start tag. A quoted attribute value may hold a {@code >}. */
    private static final Pattern SCRIPT_START_TAG = Pattern.compile(
            "<script(?=[\\s/>])(?:[^>\"']++|\"[^\"]*+\"|'[^']*+')*+>", Pattern.CASE_INSENSITIVE);
    private static final Pattern SCRIPT_END_TAG = Pattern.compile("</script[\\s/>]", Pattern.CASE_INSENSITIVE);

    /**
     * Where the program text of the script elements lies, as {@code {start, end}} pairs in document order. The
     * attributes of a script's own tag are not part of it, and a script element that program text writes into the
     * page does not start another one.
     */
    private static List<int[]> scriptTexts(String html) {
        List<int[]> texts = new ArrayList<>();
        Matcher startTag = SCRIPT_START_TAG.matcher(html);
        Matcher endTag = SCRIPT_END_TAG.matcher(html);
        int from = 0;
        while (startTag.find(from)) {
            from = endTag.find(startTag.end()) ? endTag.start() : html.length();
            texts.add(new int[] {startTag.end(), from});
        }
        return texts;
    }

    /**
     * Characters that are legal in a filename but illegal unencoded in a request target. Tomcat
     * rejects the whole request at the HTTP parser — {@code Invalid character found in the request
     * target}, HTTP 400 — before any application code runs, so an eForm packaging an image named
     * e.g. {@code scan-1[1].png} cannot display it at all. Real OSCAR Galaxy packages ship exactly
     * such names (a Windows "(1)" duplicate-download artifact), and the ZIP importer stores them
     * verbatim.
     *
     * <p>Deliberately a small fixed set rather than general URL encoding: {@code /}, {@code ?},
     * {@code &amp;} and {@code =} are structural in these values and encoding them would break
     * references that work today. Quotes and angle brackets are excluded for a different reason —
     * they delimit the value, so treating them as both "encode this" and "the filename ends here"
     * is ambiguous, and no filename an HTML attribute can unambiguously reference contains them.</p>
     *
     * <p>Parentheses are legal in a URL but are encoded anyway, because the render grant's
     * asset-URL pattern must exclude {@code )} to avoid swallowing a CSS {@code url(...)}
     * terminator. Left raw, a name like {@code Requisition-(2021).png} was captured truncated at
     * the closing paren, so the grant held a filename that did not exist and the real request was
     * refused 403 — the asset could never render. They are only encoded where the value is quoted
     * and the closing quote delimits it; inside an unquoted {@code url(...)} the paren still
     * terminates the token.</p>
     */
    private static final String URL_HOSTILE_FILENAME_CHARACTERS = "[]{}|\\^ ()";

    /** A quote or angle bracket written as a character reference, escaped once or more often. */
    private static final Pattern ESCAPED_DELIMITER = Pattern.compile(
            "&(?:amp;)*+(?:quot|apos|lt|gt|#0*+(?:34|39|60|62)|#x0*+(?:22|27|3c|3e));", Pattern.CASE_INSENSITIVE);

    /**
     * Percent-encodes {@link #URL_HOSTILE_FILENAME_CHARACTERS} in the filename that follows a
     * just-substituted {@code imagefile=} prefix, in place.
     *
     * <p>Where the filename ends depends on how it was authored, which is why the delimiter
     * preceding the marker is passed in:</p>
     * <ul>
     *   <li><strong>Quoted</strong> ({@code src="${oscar_image_path}my scan[1].png"}) — only the
     *       matching quote ends the value, so spaces are part of the filename and get encoded.</li>
     *   <li><strong>Unquoted</strong> ({@code url(${oscar_image_path}bg.png)}) — the first quote,
     *       {@code >}, {@code )} or whitespace ends it. The {@code )} case matters for
     *       {@code style="background-image:url(…)"}, where encoding the closing paren would
     *       corrupt the CSS. A quote or angle bracket that is itself escaped ends it too: a saved
     *       letter is markup held in a text box ({@code &amp;lt;img src=&amp;quot;${oscar_image_path}logo.png&amp;quot;}),
     *       and what follows its picture is the letter's own text.</li>
     *   <li><strong>In program text</strong>, any quote or backtick ends it. Forms add the filename at
     *       runtime ({@code '${oscar_image_path}' + name}), also inside markup they write
     *       ({@code "<img src='${oscar_image_path}" + name + "'>"}): there the quote that ends the
     *       string literal is not the one before the marker, and what follows is code. A name spelled
     *       out in full is still encoded.</li>
     * </ul>
     *
     * <p>Two things end the name everywhere, because neither is part of it: a backslash that escapes a
     * quote ({@code \"}; encoded, it would no longer escape the quote and the script would not
     * parse), and <code>${</code>, which starts another marker or a template literal's expression. In
     * program text every backslash starts an escape, also the first of several before a quote.</p>
     *
     * @param html             the document being rewritten
     * @param start            index just past the substituted prefix, where the filename begins
     * @param openingDelimiter the character immediately before the marker, or {@code '\0'} if the
     *                         marker began the document
     * @param inScript         whether the marker is in the program text of a script element
     */
    private static void encodeUrlHostileFileNameCharacters(
            StringBuilder html, int start, char openingDelimiter, boolean inScript) {
        boolean quoted = isQuote(openingDelimiter, inScript);
        for (int index = start; index < html.length(); index++) {
            char current = html.charAt(index);
            char next = index + 1 < html.length() ? html.charAt(index + 1) : '\0';
            boolean closes = quoted && !inScript ? current == openingDelimiter : isQuote(current, inScript);
            boolean atEnd = closes
                    || (current == '\\' && (inScript || isQuote(next, false)))
                    || (current == '$' && next == '{')
                    || (!quoted && (current == '>' || current == ')' || Character.isWhitespace(current)
                            || (current == '&' && ESCAPED_DELIMITER.matcher(html).region(index, html.length()).lookingAt())));
            if (atEnd) {
                return;
            }
            if (URL_HOSTILE_FILENAME_CHARACTERS.indexOf(current) >= 0) {
                String encoded = String.format("%%%02X", (int) current);
                html.replace(index, index + 1, encoded);
                index += encoded.length() - 1;
            }
        }
    }

    /** Whether a character opens and closes a value: an HTML quote, or in program text also a backtick. */
    private static boolean isQuote(char character, boolean inScript) {
        return character == '"' || character == '\'' || (inScript && character == '`');
    }

    //------------getters/setters----
    public String getFormTime() {
        return formTime;
    }

    public void setFormTime(String formTime) {
        this.formTime = formTime;
    }

    public String getFormDate() {
        return formDate;
    }

    public void setFormDate(String formDate) {
        this.formDate = formDate;
    }

    public java.lang.String getFid() {
        return fid;
    }

    public String getFdid() {
        return fdid;
    }

    public void setFid(String fid) {
        this.fid = fid;
    }

    public String getFormName() {
        return formName;
    }

    public void setFormName(String formName) {
        this.formName = formName;
    }

    public String getRoleType() {
        return roleType;
    }

    public void setRoleType(String roleType) {
        this.roleType = roleType;
    }

    public String getFormHtml() {
        if (this.document != null) {
            /*
             * This ensures that HTML edited in a DOM object
             * is fetched as a required String object.
             */
            this.formHtml = document.outerHtml();
            this.document = null;
        }
        return formHtml;
    }

    public void setFormHtml(String formHtml) {
        this.formHtml = formHtml;
        /*
         * Invalidate any cached DOM. getFormHtml() re-serializes `document` whenever it is non-null,
         * so leaving a stale parse here silently discards the string just assigned. That is precisely
         * how the browser-render path lost Rich Text Letter bodies: the composer caches a Document via
         * addHeadJavascript(), then injects the stored letter with setFormHtml(), and getFormHtml()
         * handed back the pre-letter template. The render gates cannot see this -- every subresource
         * loads and the page divs still measure -- so the blank form faxes and archives as if correct.
         */
        this.document = null;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getFormSubject() {
        if (formSubject == null) {
            return "";
        }
        return formSubject;
    }

    public void setFormSubject(String formSubject) {
        this.formSubject = formSubject;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public void setFormFileName(String formFileName) {
        this.formFileName = formFileName;
    }

    public String getFormFileName() {
        return formFileName;
    }

    private void dateTimeStamp() {
        formDate = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");
        formTime = UtilDateUtilities.DateToString(new Date(), "HH:mm:ss");
    }

    public void setFormCreator(String formCreator) {
        this.formCreator = formCreator;
    }

    public String getFormCreator() {
        return this.formCreator;
    }

    public boolean isShowLatestFormOnly() {
        return this.showLatestFormOnly;
    }

    public void setShowLatestFormOnly(boolean showLatestFormOnly) {
        this.showLatestFormOnly = showLatestFormOnly;
    }

    public boolean isPatientIndependent() {
        return this.patientIndependent;
    }

    public void setPatientIndependent(boolean patientIndependent) {
        this.patientIndependent = patientIndependent;
    }

    /*
     * Parse and fetch the JSoup DOM for clean HTML and accurate editing.
     * TODO this method should be used in all of the extended classes in place of the String.replace methods
     */
    protected Document getDocument() {
        if (this.document == null && this.formHtml != null) {
            /*
             * use the ConvertToEdoc utilities for consistent use of the JSoup parser.
             */
            this.document = ConvertToEdoc.parseDocument(this.formHtml);
        }
        if (this.document == null) {
            MiscUtils.getLogger().error("There was a problem while parsing this eForm into a JSoup DOM. Exception needed?");
        }
        return document;
    }

    public String getRealPath() {
        return realPath;
    }

    public void setRealPath(String realPath) {
        this.realPath = realPath;
    }    

}
