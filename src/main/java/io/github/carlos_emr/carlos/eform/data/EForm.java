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
 * Modifications by CARLOS Contributors, 2026.
 */


package io.github.carlos_emr.carlos.eform.data;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.base.Ascii;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.select.Elements;
import org.owasp.encoder.Encode;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.ui.servlet.ImageRenderingServlet;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpSession;
import io.github.carlos_emr.carlos.eform.EFormChoiceState;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.util.EFormLegacyLayout;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.util.StringBuilderUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class EForm extends EFormBase {
    // Lazy lookup keeps class loading independent of Spring bean initialization.
    private static EFormDataDao eFormDataDao() { return SpringUtils.getBean(EFormDataDao.class); }
    private static Logger log = MiscUtils.getLogger();

    private String stampSigner;

    public String getStampSigner() {
        return stampSigner;
    }

    public void setStampSigner(String stampSigner) {
        this.stampSigner = stampSigner;
    }

    private String appointment_no = "-1";
    private HashMap<String, String> sql_params = new HashMap<String, String>();
    private String parentAjaxId = null;
    private String eform_link = null;
    private HashMap<String, String> fieldValues = new HashMap<String, String>();
    /**
     * The named fields of the first database-tag pass, in document order, until {@link #readFieldValues} puts their
     * values in {@link #fieldValues}. A select is kept by where it starts: its value takes the HTML parser.
     */
    private final List<FieldReading> fieldReadings = new ArrayList<>();
    /**
     * The form parsed once, for every database-tagged select of the pass under way, and its length then. A pass
     * fills its fields in document order, so the edits it has made all lie before the next select: that select's
     * place in the parse is its place now less the form's growth since (see {@link #selectEdit}).
     */
    private EFormSelectMarkup.ParsedForm selectParse;
    private boolean selectParseFailed;
    /** How many times this form was parsed for its selects (to fill them, or to read what they submit). */
    private int selectParses;
    private int needValueInForm = 0;
    private boolean setAP2nd = false;
    /** Every submitted value by field name while {@link #setValues} runs; a multiple select reads it. */
    private Map<String, List<String>> submittedSelectValues = Map.of();
    private static final String INPUT_TAG = "input";
    private static final String HIDDEN_INPUT_TYPE = "hidden";
    private static final String RADIO_INPUT_TYPE = "radio";
    private static final String CHECKBOX_INPUT_TYPE = "checkbox";
    private static final String MULTIPLE_ATTRIBUTE = "multiple";
    private static final String VALUE_ATTRIBUTE = "value";
    private static final String NAME_ATTRIBUTE = "name";
    /** The named elements a save writes submitted values into, as it always has. */
    private static final String VALUE_FIELDS = "input[name], select[name], textarea[name], div[name]";
    static final String CHECKED_ATTRIBUTE = "checked";
    private static final String SCRIPT_TAG = "script";
    private static final String LEGACY_JQUERY_SOURCE = "jquery-1.12.0.min.js";
    private static final String LEGACY_JQUERY_DISPLAY_PATH = "/eform/jquery-1.12.0.min.js";
    /**
     * A text area's end tag in every spelling a browser accepts: tag names have no case and white space may follow
     * them. A text area without one runs to the end of the form.
     */
    private static final Pattern TEXTAREA_END_TAG = Pattern.compile("</textarea[\\s/>]", Pattern.CASE_INSENSITIVE);

    /** A whole opening tag, including any {@code >} characters inside quoted attribute values. */
    private static final Pattern ALIASED_SCRIPT_TAG =
            Pattern.compile("<script(?=[\\t\\n\\f\\r />])(?:[^\"'>]++|\"[^\"]*\"|'[^']*')*+>",
                    Pattern.CASE_INSENSITIVE);

    /** jQuery build actually deployed under the webapp's library path. */
    private static final String DEPLOYED_LIBRARY_JQUERY_PATH = "/library/jquery/jquery-3.7.1.min.js";
    /**
     * Webapp-relative jQuery paths clinic forms pin that this CARLOS no longer ships. Exact
     * versions only: an unknown build must 404 visibly rather than be silently swapped.
     */
    private static final java.util.List<String> SUPERSEDED_LIBRARY_JQUERY_PATHS = java.util.List.of(
            "/library/jquery/jquery-3.6.4.min.js");

    /**
     * Webapp-relative PRE-3.x jQuery builds clinic forms pin that this CARLOS does not ship (OSCAR
     * Galaxy: FIB-4 loads {@code ${oscar_javascript_path}jquery/jquery-2.2.4.min.js} as its only
     * jQuery; the Simple Rich Text Letter loads {@code jquery-1.4.2.js}). They are aliased to the
     * bundle that carries the compat shim, like every other pre-3.x alias, not to bare 3.7.1: code
     * written for 1.x/2.x calls APIs 3.x removed. Exact versions only, matched with the context
     * path, {@code ..} or no prefix, so an unknown build still 404s visibly.
     *
     * <p>{@code /js/jquery-1.9.1.min.js} is OSCAR 19's own bundled copy: the OSCAR 19 "Rourke Baby
     * Record" eForm (Rourke 2014, script {@code rbr2014.js}) loads {@code ../js/jquery-1.9.1.min.js},
     * and without it the form's {@code start()} never hides its resource panels.</p>
     */
    private static final java.util.List<String> LEGACY_LIBRARY_JQUERY_PATHS = java.util.List.of(
            "/library/jquery/jquery-2.2.4.min.js",
            "/library/jquery/jquery-1.4.2.js",
            "/js/jquery-1.9.1.min.js");

    /** The replacement script ships beside the legacy URL used by imported templates. */
    private static final URI LEGACY_PROTOTYPE = URI.create("/share/javascript/prototype.js");

    /**
     * Webapp-relative Prototype.js paths legacy clinic eForms load. CARLOS no longer ships
     * Prototype; these are aliased to {@link #PROTOTYPE_COMPAT_PATH}, the vanilla-JS shim that
     * provides the Prototype API legacy CARLOS code still calls ({@code $}, {@code $$},
     * {@code Element#show/hide/update/setStyle/next}, {@code Enumerable#each}). Exact paths only,
     * matched with the context path, {@code ..} or no prefix: an unrecognised Prototype copy still
     * 404s visibly.
     *
     * <p>Observed in the OSCAR 19 "Rourke Baby Record" eForm (Rourke 2014), which loads
     * {@code ../share/javascript/prototype.js}.</p>
     */
    private static final java.util.List<String> LEGACY_PROTOTYPE_PATHS = java.util.List.of(
            LEGACY_PROTOTYPE.getPath());

    /**
     * Prototype compatibility shim served in place of {@link #LEGACY_PROTOTYPE_PATHS}. The
     * {@code legacyEform=1} flag makes the shim take over {@code $} the way real Prototype.js did:
     * CARLOS's eForm pages load jQuery into {@code $} ahead of the form's own scripts, and without
     * the takeover the form's {@code $('id')} calls would reach jQuery and silently do nothing.
     */
    private static final String PROTOTYPE_COMPAT_PATH =
            LEGACY_PROTOTYPE.resolve("prototype-compat.js?legacyEform=1").toString();

    /**
     * Public CDN jQuery URLs observed in the shared-eForm corpus, aliased to the local bundle by
     * {@link #rewriteLegacyRelativeJqueryReferences}. See that method for why this is an alias and
     * not an egress allowance.
     *
     * <p>EXACT full URLs only — adding a host or a prefix pattern here would silently start
     * redirecting scripts nobody has looked at. Both {@code http} and {@code https} spellings are
     * listed because corpus forms use both. Extend only with a URL seen in a real form.</p>
     */
    private static final java.util.List<String> CDN_JQUERY_URLS = java.util.List.of(
            "https://code.jquery.com/jquery-1.7.1.min.js",
            "http://code.jquery.com/jquery-1.7.1.min.js",
            "https://code.jquery.com/jquery-1.12.0.min.js",
            "http://code.jquery.com/jquery-1.12.0.min.js",
            "https://code.jquery.com/jquery-2.2.1.min.js",
            "http://code.jquery.com/jquery-2.2.1.min.js",
            "https://code.jquery.com/jquery-3.7.1.min.js",
            "http://code.jquery.com/jquery-3.7.1.min.js",
            "https://ajax.googleapis.com/ajax/libs/jquery/1.7.1/jquery.min.js",
            "http://ajax.googleapis.com/ajax/libs/jquery/1.7.1/jquery.min.js",
            "https://ajax.googleapis.com/ajax/libs/jquery/1.12.0/jquery.min.js",
            "http://ajax.googleapis.com/ajax/libs/jquery/1.12.0/jquery.min.js",
            "https://ajax.googleapis.com/ajax/libs/jquery/3.7.1/jquery.min.js",
            "http://ajax.googleapis.com/ajax/libs/jquery/3.7.1/jquery.min.js",
            // 2020-2026 OSCAR Galaxy packages: Toronto Cardiac Care and NeuPath referrals (2.2.4,
            // 3.6.4), Rich Text Letter 2020 V2 (1.12.4), Simple Rich Text Letter (cdnjs 3.3.1).
            "https://code.jquery.com/jquery-1.12.4.min.js",
            "http://code.jquery.com/jquery-1.12.4.min.js",
            "https://code.jquery.com/jquery-2.2.4.min.js",
            "http://code.jquery.com/jquery-2.2.4.min.js",
            "https://code.jquery.com/jquery-3.6.4.min.js",
            "http://code.jquery.com/jquery-3.6.4.min.js",
            "https://cdnjs.cloudflare.com/ajax/libs/jquery/3.3.1/jquery.min.js",
            "http://cdnjs.cloudflare.com/ajax/libs/jquery/3.3.1/jquery.min.js");
    private static final String LOAD_SIG_CALL = "loadSig()";
    // The guard preserves an existing loadSig implementation and supplies a no-op when absent.
    private static final String LOAD_SIG_FALLBACK = "window.loadSig = window.loadSig || function loadSig() {};";
    /**
     * Element/attribute pairs that load a subresource during a render, paired for the viewer-relative
     * re-anchoring in {@link #rewriteViewerRelativeAssetReferences(String)}. Navigation targets
     * ({@code a[href]}, {@code form[action]}) are deliberately absent: they fetch nothing during a
     * render, so rewriting them would mutate clinic-authored links for no rendering benefit.
     */
    private static final String[][] VIEWER_RELATIVE_ASSET_ATTRIBUTES = {
            {"script[src]", "src"},
            {"link[href]", "href"},
            {"img[src]", "src"},
            {"iframe[src]", "src"},
            {"embed[src]", "src"},
            {"source[src]", "src"},
            {"track[src]", "src"},
            {"video[src]", "src"},
            {"audio[src]", "src"},
            {"input[src]", "src"},
            {"object[data]", "data"},
    };

    // Captured before add*() or setValues() can synthesize a doctype. Saved forms need the blank row.
    private Boolean legacyLayout;
    private String runtimeContextPath;
    /**
     * Limits jsoup DOM normalization to callers that explicitly prepare browser-render HTML.
     */
    private boolean renderNormalizationEnabled;
    /** True once the DOM normalization pass has run for the current formHtml content. */
    private boolean runtimeAssetsNormalized;
    /** Caps normalization failure warnings to one per form HTML generation. */
    private boolean normalizationFailureLogged;

    private static final String EFORM_DEMOGRAPHIC = "eform_demographic";
    private static final String VAR_NAME = "var_name";
    private static final String VAR_VALUE = "var_value";
    private static final String REF_FID = "fid";
    private static final String REF_VAR_NAME = "ref_var_name";
    private static final String REF_VAR_VALUE = "ref_var_value";
    private static final String TABLE_NAME = "table_name";
    private static final String TABLE_ID = "table_id";
    private static final String OTHER_KEY = "other_key";
    private static final String OPENER_VALUE = "link$eform";

    public EForm() {
    }

    public EForm(String fid, String demographicNo) {
        loadEForm(fid, demographicNo);
    }

    public EForm(String fid, String demographicNo, String providerNo) {
        // Loads an uploaded eForm for the selected provider.
        loadEForm(fid, demographicNo);
        this.providerNo = providerNo;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public EForm(String fdid) {
        if (!StringUtils.isBlank(fdid) && !"null".equalsIgnoreCase(fdid)) {
            EFormData eFormData = eFormDataDao().find(Integer.valueOf(fdid));
            if (eFormData != null) {
                this.fdid = fdid;
                this.fid = eFormData.getFormId().toString();
                this.providerNo = eFormData.getProviderNo();
                this.stampSigner = eFormData.getStampSigner();
                this.demographicNo = eFormData.getDemographicId().toString();
                this.formName = eFormData.getFormName();
                this.formSubject = eFormData.getSubject();
                this.formDate = Objects.toString(eFormData.getFormDate(), "");
                this.formHtml = eFormData.getFormData();
                this.showLatestFormOnly = eFormData.isShowLatestFormOnly();
                this.patientIndependent = eFormData.isPatientIndependent();
                this.roleType = eFormData.getRoleType();
            }
        } else {
            this.formName = "";
            this.formSubject = "";
            this.formHtml = "No Such Form in Database";
        }
    }

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    public void loadEForm(String fid, String demographicNo) {
        HashMap loaded = EFormUtil.loadEForm(fid);
        this.fid = fid;
        this.formName = (String) loaded.get("formName");
        this.formHtml = (String) loaded.get("formHtml");
        this.legacyLayout = EFormLegacyLayout.needsLayer(this.formHtml);
        this.formSubject = (String) loaded.get("formSubject");
        this.formDate = (String) loaded.get("formDate");
        this.formFileName = (String) loaded.get("formFileName");
        this.formCreator = (String) loaded.get("formCreator");
        this.demographicNo = demographicNo;
        // Null-safe unboxing: Boolean.TRUE.equals() returns false for null,
        // avoiding NPE when the eForm is not found and the HashMap is missing these keys.
        // The false default is correct for both fields (show all forms, not patient-independent).
        this.showLatestFormOnly = Boolean.TRUE.equals(loaded.get("showLatestFormOnly"));
        this.patientIndependent = Boolean.TRUE.equals(loaded.get("patientIndependent"));
        this.roleType = (String) loaded.get("roleType");
    }

    /**
     * Identifies the OSCAR 19 OPR-2017 template even if the clinic renamed its catalog entry.
     * The file name is shared with the postpartum and resource forms.
     *
     * @return whether the template carries the OPR signing field and record identity
     */
    public boolean isOntarioPerinatalRecord() {
        Document template = getDocument();
        return ("OPR-2017".equals(formName) || "OPR-2017".equals(template.title()))
                && template.selectFirst("form#OPR input[type=hidden][name=frm_signSaved]") != null;
    }

    public String getAppointmentNo() {
        return this.appointment_no;
    }

    public void setAppointmentNo(String appt_no) {
        this.appointment_no = StringUtils.isBlank(appt_no) ? "-1" : appt_no;
    }

    public String getEformLink() {
        return this.eform_link;
    }

    public void setEformLink(String el) {
        this.eform_link = el;
    }

    public void setAction(String pAjaxId) {
        parentAjaxId = pAjaxId;
        setAction();
    }

    public void setAction() {
        setAction(false);
    }

    public void setAction(boolean unset) {
        var startTag = EFormSelectMarkup.firstLiveFormStartTag(this.formHtml);
        if (startTag == null) return;
        StringBuilder html = new StringBuilder(this.formHtml);
        int index = startTag.start().pos();
        int endtag = startTag.end().pos() - 1;

        int pointer, pointer2;
        while (((pointer = StringBuilderUtils.indexOfIgnoreCase(html, " action=", index)) >= 0) && (pointer < endtag)) {
            pointer2 = nextSpot(html, pointer + 1);
            html = html.delete(pointer, pointer2);
            endtag -= pointer2 - pointer;
        }
        while (((pointer = StringBuilderUtils.indexOfIgnoreCase(html, " method=", index)) >= 0) && (pointer < endtag)) {
            pointer2 = nextSpot(html, pointer + 1);
            html = html.delete(pointer, pointer2);
            endtag -= pointer2 - pointer;
        }
        pointer = StringBuilderUtils.indexOfIgnoreCase(html, " name=", index);
        String name = "name=\"saveEForm\" ";
        if ((pointer >= 0) && (pointer < endtag)) {
            name = "";
        }
        if (unset) {
            this.formHtml = html.toString();
            return;
        }
        index += 5;
        StringBuilder action = new StringBuilder("action=\"../eform/addEForm?efmfid=" + Encode.forUriComponent(this.fid) + "&efmdemographic_no=" + Encode.forUriComponent(this.demographicNo) + "&efmprovider_no=" + Encode.forUriComponent(this.providerNo));
        if (this.eform_link != null) action.append("&eform_link=" + Encode.forUriComponent(this.eform_link));
        if (this.parentAjaxId != null) action.append("&parentAjaxId=" + Encode.forUriComponent(this.parentAjaxId));

        action.append("\"");

        String method = "method=\"POST\"";
        html.insert(index, " " + action.toString() + " " + name + method);
        this.formHtml = html.toString();
    }

    /** Initial values of export controls belonging to the save form, including saved-form revisions. */
    public Map<String, String> measurementFields() {
        Map<String, String> fields = new LinkedHashMap<>();
        for (Element control : EFormSelectMarkup.submittedControls(getDocument())) {
            String name = control.attr("name");
            if (!name.startsWith("m$") || !(name.endsWith("#value") || name.endsWith("#dateObserved")
                    || name.endsWith("#comments"))) continue;
            String value = switch (submittedFieldType(control)) {
                case "select" -> EFormSelectMarkup.effectiveValue(control);
                case "textarea" -> control.wholeText();
                case "checkbox", "radio" -> control.hasAttr("checked") ? control.val() : "";
                default -> control.val();
            };
            fields.merge(name, Objects.toString(value, "").trim(), (first, next) -> first.isEmpty() ? next : first);
        }
        return fields;
    }

    /** Replaces any old submission identity on the actual save form, including saved-form revisions. */
    public void setSubmissionToken(String token) {
        String parameter = io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.PARAMETER;
        getDocument().select("input[name=" + parameter + "]").remove();
        Element form = EFormSelectMarkup.firstLiveForm(getDocument());
        if (form != null) {
            form.appendElement(INPUT_TAG).attr("type", HIDDEN_INPUT_TYPE).attr("name", parameter).attr(VALUE_ATTRIBUTE, token);
        }
    }

    /**
     * Shows the weeks of a promised follow-up tickler in the visual editor's number box. The box is found by its
     * id, because the editor once wrote it without the name that {@link #setValues} needs. A field of another
     * kind belongs to a form written by hand and is left alone.
     */
    public void setTicklerWeeks(String weeks) {
        getDocument().select("input#tickler_weeks[type=number]").attr(VALUE_ATTRIBUTE, weeks);
        // Later save steps edit the HTML string directly.
        getFormHtml();
    }

    // ------------------Saving the Form (inserting value= statements)---------------------
    public void setValues(ArrayList<String> names, ArrayList<String> values) {
        setValues(names, values, Map.of());
    }

    /**
     * Writes the submitted values into the form's controls.
     *
     * <p>{@code values} carries one value per name, which is all a text input, textarea, radio
     * group or single select can hold. A {@code <select multiple>} submits one value per chosen
     * option under the same name, so the caller may also pass every value it received in
     * {@code submittedValues}; a name missing from that map falls back to its single value. An
     * empty list clears every option of a {@code <select multiple>}; a single select given an
     * empty list still takes its single value.</p>
     *
     * <p>The form is parsed once, every value is written into the parsed document, and the
     * document becomes text again once, at the end. A field is an {@code input}, {@code select},
     * {@code textarea} or {@code div} element whose {@code name} is a submitted name, compared as
     * the browser sent it. The fields used to be found by scanning the form's text while each
     * write handed back the whole form re-serialised: the scan kept its character offset from the
     * previous text, and every field the offset jumped over kept its template content, so a saved
     * form could reopen with fields blank that the user had filled in (issue #6988). A name that
     * the parser writes differently from the template, such as one containing {@code &}, was
     * missed the same way.</p>
     *
     * <p>Checkboxes are ticked by their values ({@link EFormCheckboxGroup}). Where several other
     * fields share a name the value still goes to the first of them, written as each one's own kind
     * of control in turn; that is unchanged. A form in which no submitted name is a field keeps its
     * text exactly as it was.</p>
     *
     * @param names submitted field names
     * @param values the value of each name, in the same order
     * @param submittedValues every submitted value by field name, for {@code <select multiple>}
     * @throws NullPointerException when this eForm has no HTML, as when its template was not found
     */
    public void setValues(ArrayList<String> names, ArrayList<String> values, Map<String, List<String>> submittedValues) {
        setValues(names, values, submittedValues, EFormChoiceState.NONE);
    }

    /**
     * Writes the submitted values as {@link #setValues(ArrayList, ArrayList, Map)} does, and shows
     * the checkboxes and multiple selects as the page had them.
     *
     * <p>A browser posts nothing for a box or list the user cleared. {@code shown} names those, so
     * that they do not keep the template's ticks and choices; a control it does not name, such as one
     * the form's own script disabled or removed, stays as the template has it.</p>
     *
     * @param shown what the page reported about its checkboxes and multiple selects
     */
    public void setValues(ArrayList<String> names, ArrayList<String> values, Map<String, List<String>> submittedValues,
                          EFormChoiceState shown) {
        writeValues(names, values, submittedValues, shown, false);
    }

    /**
     * Renders REST instance fields against the controls submitted by the chart's save form.
     * @param names exact field names in submission order
     * @param values parallel list of field values
     * @param submittedValues all selected values for multiple-select controls
     */
    public void setInstanceValues(ArrayList<String> names, ArrayList<String> values, Map<String, List<String>> submittedValues) {
        writeValues(names, values, submittedValues, EFormChoiceState.NONE, true);
    }

    private void writeValues(ArrayList<String> names, ArrayList<String> values,
                             Map<String, List<String>> submittedValues, EFormChoiceState shown, boolean submittedOnly) {
        if (names.size() != values.size()) return;
        // Edits an earlier step left in the parsed document become text first, so that a form
        // with nothing to write can be put back exactly as it was.
        String unsaved = Objects.requireNonNull(super.getFormHtml(), "eForm has no HTML to write values into");
        if (unsaved.isBlank()) return;
        Map<String, String> valueByName = new HashMap<>();
        for (int i = names.size() - 1; i >= 0; i--) {
            valueByName.put(names.get(i), values.get(i)); // the first value of a repeated name stands
        }
        this.submittedSelectValues = submittedValues == null ? Map.of() : submittedValues;
        try {
            List<Element> fields = new ArrayList<>();
            Map<String, Element> firstFieldByName = new HashMap<>();
            Map<String, List<Element>> boxesByName = new HashMap<>(); // browser saves only
            Set<Element> boxesBeforeOtherField = Collections.newSetFromMap(new IdentityHashMap<>());
            List<Element> emptiedLists = new ArrayList<>();
            List<Element> eligible = submittedOnly ? EFormSelectMarkup.submittedControls(getDocument()) : getDocument().select(VALUE_FIELDS);
            for (Element field : eligible) {
                String fieldName = field.attr(NAME_ATTRIBUTE);
                boolean submitted = valueByName.containsKey(fieldName);
                if (!submittedOnly && CHECKBOX_INPUT_TYPE.equals(submittedFieldType(field))) {
                    if (submitted || shown.boxes(fieldName) != null) {
                        boxesByName.computeIfAbsent(fieldName, name -> new ArrayList<>()).add(field);
                        if (!firstFieldByName.containsKey(fieldName)) boxesBeforeOtherField.add(field);
                    }
                    continue;
                }
                if (shown.emptyLists().contains(fieldName) && field.normalName().equals("select")
                        && field.hasAttr(MULTIPLE_ATTRIBUTE)) {
                    if (EFormSelectMarkup.effectiveValue(field) != null) emptiedLists.add(field);
                    continue;
                }
                if (!submitted) continue;
                fields.add(field);
                firstFieldByName.putIfAbsent(fieldName, field);
            }
            Map<String, EFormCheckboxGroup> boxGroups =
                    checkboxGroups(boxesByName, shown, valueByName, firstFieldByName.keySet());
            if (fields.isEmpty() && emptiedLists.isEmpty()
                    && boxGroups.values().stream().noneMatch(EFormCheckboxGroup::changesTemplate)) {
                // Nothing to write. Drop the parse, or the form would be stored reformatted.
                super.setFormHtml(unsaved);
                return;
            }
            if (submittedOnly) {
                clearDisabledRadioDefaults(fields);
            }
            boxGroups.values().forEach(EFormCheckboxGroup::write);
            emptiedLists.forEach(EFormSelectMarkup::clearSelection);
            for (Element field : fields) {
                String fieldName = field.attr(NAME_ATTRIBUTE);
                String value = valueByName.get(fieldName);
                EFormCheckboxGroup boxes = boxGroups.get(fieldName);
                if (boxes != null) {
                    List<String> others = boxes.valuesOfOtherControls(boxesBeforeOtherField);
                    if (others.isEmpty()) continue; // only the box was posted
                    value = others.getFirst();
                }
                writeSubmittedValue(firstFieldByName.get(fieldName), fieldName, submittedFieldType(field),
                        value, eligible);
            }
            // Back to text: the steps that follow a save edit the text, not the document.
            super.getFormHtml();
        } finally {
            this.submittedSelectValues = Map.of();
        }
    }

    /** The checkboxes to write, by name. Boxes outside the save form count only when it has none of that name. */
    private Map<String, EFormCheckboxGroup> checkboxGroups(Map<String, List<Element>> boxesByName, EFormChoiceState shown,
            Map<String, String> valueByName, Set<String> otherFieldNames) {
        if (boxesByName.isEmpty()) return Map.of();
        Set<Element> saveFormBoxes = EFormSelectMarkup.saveFormCheckboxes(getDocument());
        Map<String, EFormCheckboxGroup> groups = new HashMap<>();
        boxesByName.forEach((name, boxes) -> {
            List<Element> owned = boxes.stream().filter(saveFormBoxes::contains).toList();
            List<String> submitted = !valueByName.containsKey(name) ? List.of()
                    : submittedSelectValues.getOrDefault(name, List.of(valueByName.get(name)));
            groups.put(name, new EFormCheckboxGroup(owned.isEmpty() ? boxes : owned, shown.boxes(name), submitted,
                    otherFieldNames.contains(name)));
        });
        return groups;
    }

    private void clearDisabledRadioDefaults(List<Element> fields) {
        Set<String> radios = new HashSet<>();
        for (Element field : fields) {
            if (RADIO_INPUT_TYPE.equals(submittedFieldType(field))) radios.add(field.attr(NAME_ATTRIBUTE));
        }
        EFormSelectMarkup.clearDisabledRadioDefaults(getDocument(), radios);
    }

    /**
     * Apply explicit clears and restore carried checkbox groups to the rendered form in one pass.
     * Group names use exact HTML submission semantics. Indices count only eligible checkboxes of that name.
     * Serializes the updated document into the saved form HTML.
     * @param clears groups to clear
     * @param values unique carried values by field name
     * @param checkedIndices positions to check in each group, taking precedence over values and clears
     */
    public void applyCheckboxSelections(Set<String> clears, Map<String, String> values,
                                        Map<String, Set<Integer>> checkedIndices) {
        if (clears.isEmpty() && values.isEmpty() && checkedIndices.isEmpty()) return;
        Document document = getDocument();
        if (document == null) return;
        Map<String, Integer> ordinals = new HashMap<>();
        for (Element box : EFormSelectMarkup.submittedControls(document)) {
            if (!CHECKBOX_INPUT_TYPE.equals(submittedFieldType(box))) continue;
            String name = box.attr(NAME_ATTRIBUTE);
            if (checkedIndices.containsKey(name)) {
                int index = ordinals.merge(name, 1, Integer::sum) - 1;
                box.attr(CHECKED_ATTRIBUTE, checkedIndices.get(name).contains(index));
            } else if (values.containsKey(name)) {
                box.attr(CHECKED_ATTRIBUTE, checkableValue(box).equals(values.get(name)));
            } else if (clears.contains(name)) {
                box.attr(CHECKED_ATTRIBUTE, false);
            }
        }
        // Later save steps edit the HTML string directly.
        getFormHtml();
    }

    // ------------------Saving the Form (inserting fdid$value= statements)---------------------
    public void setOpenerValues(ArrayList<String> names, ArrayList<String> values) {
        StringBuilder html = new StringBuilder(this.formHtml);
        EFormLoader.getInstance();
        String opener = EFormLoader.getOpener(); // default: opener: "oscarOPEN="
        int markerLoc = -1;
        while ((markerLoc = getFieldIndex(html, markerLoc + 1)) >= 0) {
            String fieldHeader = getFieldHeader(html, markerLoc);
            if (StringUtils.isBlank(EFormUtil.getAttribute(opener, fieldHeader))) continue;

            String fieldName = EFormUtil.removeQuotes(EFormUtil.getAttribute("name", fieldHeader));
            int i;
            if (StringUtils.isBlank(fieldName)) continue;
            if ((i = names.indexOf(fieldName)) < 0) continue;
            if (StringUtils.isBlank(values.get(i))) continue;

            // sets up the pointer where to write the value
            int pointer = nextSpot(html, markerLoc + EFormUtil.getAttributePos(opener, fieldHeader));
            int offset = EFormUtil.getAttributePos(OPENER_VALUE, fieldHeader);
            if (offset >= 0) {
                //delete current OPENER_VALUE
                pointer = markerLoc + offset;
                int valueEnd = nextSpot(html, pointer);
                html.delete(pointer - 1, valueEnd);
            }

                        /*
                         * TODO: Remove the use of pointer completely from this method and update values using the org.jsoup.nodes.Document
                         */
                        html = putValue(values.get(i), OPENER_VALUE, pointer, html);
        }
        formHtml = html.toString();
    }

    // --------------------------Setting APs utilities----------------------------------------
    public void setDatabaseAPs() {
        StringBuilder html = new StringBuilder(this.formHtml);
        EFormLoader.getInstance();
        String marker = EFormLoader.getMarker(); // default: marker: "oscarDB="
        for (int i = 0; i < 2; i++) { // run the following twice if "count"-type field is found
            selectParse = null; // each pass parses the form as it then stands, once, and only if it fills a select
            selectParseFailed = false;
            int markerLoc = -1;
            while ((markerLoc = getFieldIndex(html, markerLoc + 1)) >= 0) {
                log.debug("===============START CYCLE===========");
                String fieldHeader = getFieldHeader(html, markerLoc);
                String apName = EFormUtil.getAttribute(marker, fieldHeader); // gets varname from oscarDB=varname
                if (StringUtils.isBlank(apName)) {
                    if (!setAP2nd) saveFieldValue(html, markerLoc);
                    continue;
                }
                apName = EFormUtil.removeQuotes(apName);

                log.debug("AP ==== {}", LogSafe.sanitize(apName));
                if (setAP2nd && !apName.startsWith("e$")) continue; // ignore non-e$ oscarDB on 2nd run

                int needing = needValueInForm;
                String fieldType = getFieldType(fieldHeader); // textarea, text, hidden etc..
                if ((fieldType == null || fieldType.equals("")) || (apName == null || apName.equals(""))) continue;

                // Position pointer right after the oscardb attribute's closing quote
                // This works for all field types, which then handle insertion differently in putValuesFromAP():
                // - textarea: searches forward for closing > and inserts content inside the tags
                // - select: searches forward for matching option value and adds "selected" attribute
                // - input: directly inserts value="" attribute at this position
                int attributeEndPos = EFormUtil.getAttributeEndPos(marker, fieldHeader);
                if (attributeEndPos == -1) {
                    // Log the marker and its field index only — never fieldHeader, which is the raw
                    // eForm field HTML and can carry a PHI-bearing value attribute.
                    log.error("Failed to find attribute end position for marker: {} at field index: {}",
                            LogSafe.sanitize(marker), markerLoc);
                    continue;
                }
                int pointer = markerLoc + attributeEndPos;
                EFormLoader.getInstance();
                DatabaseAP curAP = EFormLoader.getAP(apName);

                if (curAP == null) curAP = getAPExtra(apName, fieldHeader);
                if (curAP == null) continue;
                if (!setAP2nd) { // 1st run
                    html = putValuesFromAP(curAP, fieldType, pointer, html);
                    saveFieldValue(html, markerLoc);
                } else { // 2nd run
                    if (needing > needValueInForm) html = putValuesFromAP(curAP, fieldType, pointer, html);
                }

                log.debug("Marker ==== {}", markerLoc);
                log.debug("FIELD TYPE ===={}", LogSafe.sanitize(fieldType));
                log.debug("=================End Cycle==============");
            }
            formHtml = html.toString();
            if (needValueInForm > 0) {
                // A database tag reads other fields ({name}): their values now, from the form as this pass left it.
                readFieldValues(html);
                setAP2nd = true;
            } else {
                fieldReadings.clear(); // no database tag reads them: a select is never parsed for its value
                break;
            }
        }
    }

    // --------------------------Setting oscarOPEN behaviours ----------------------------------------
    /**
     * Gives each {@code oscarOPEN} button the {@code onclick} that opens its eForm
     * ({@link EFormLoader#getOpenEform}).
     *
     * @param route      the page's public route, {@code <context>/eform/efmformadd_data} or
     *                   {@code <context>/eform/efmshowform_data}. Not the request URI: the page is
     *                   rendered by an internal JSP, whose URI the browser cannot open
     * @param session    the session the buttons' links are issued in
     * @param providerNo the signed-in provider
     */
    public void setOscarOPEN(String route, HttpSession session, String providerNo) {
        StringBuilder html = new StringBuilder(this.formHtml);
        EFormLoader.getInstance();
        String opener = EFormLoader.getOpener(); // default: opener: "oscarOPEN="
        int markerLoc = -1;
        while ((markerLoc = getFieldIndex(html, markerLoc + 1)) >= 0) {
            log.debug("=============START OPENER CYCLE===========");
            String fieldHeader = getFieldHeader(html, markerLoc);
            String efmName = EFormUtil.getAttribute(opener, fieldHeader); // gets eform name from oscarOPEN=rname
            if (StringUtils.isBlank(efmName)) continue;

            String fieldName = EFormUtil.removeQuotes(EFormUtil.getAttribute("name", fieldHeader));
            if (StringUtils.isBlank(fieldName)) continue;

            log.debug("OPEN ==== {}", LogSafe.sanitize(efmName));
            // sets up the pointer where to write the value
            String fdid = EFormUtil.removeQuotes(EFormUtil.getAttribute(OPENER_VALUE, fieldHeader));
            EFormLoader.getInstance();
            String onclick = EFormLoader.getOpenEform(route, fdid, EFormUtil.removeQuotes(efmName), fieldName, this, providerNo, session);
            int pointer = EFormUtil.getAttributePos("onclick", fieldHeader);
            String type = pointer < 0 ? "onclick" : "onclick_append";
            if (pointer < 0) {
                pointer = nextSpot(html, markerLoc + EFormUtil.getAttributePos(opener, fieldHeader));
            } else {
                pointer = nextSpot(html, markerLoc + pointer);
            }

                        /*
                         * TODO: Remove the use of pointer completely from this method and update values using the org.jsoup.nodes.Document
                         */
                        html = putValue(onclick, type, pointer, html);

            log.debug("Opener ==== {}", markerLoc);
            log.debug("=================End Opener Cycle==============");
        }
        formHtml = html.toString();
    }

    public void setNowDateTime() {
        this.formTime = UtilDateUtilities.DateToString(new Date(), "HH:mm:ss");
        this.formDate = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");
    }

    /**
     * Applies the active servlet context path to the runtime eForm HTML.
     *
     * <p>The supplied context path is a browser-facing servlet URL prefix (for example {@code /carlos}),
     * not a filesystem path. This method rewrites the library marker, normalizes legacy relative jQuery
     * asset references, and injects an idempotent {@code loadSig} fallback when needed. Stored
     * JavaScript source is preserved.</p>
     *
     * <p><strong>Do not route this value through {@code PathValidationUtils}.</strong> Despite the
     * project-wide rule that request-derived values feeding file operations must be path-validated,
     * this one never reaches the filesystem: it is spliced into browser-facing asset URLs. Filesystem
     * validation would inject OS separators into the URL and reject some valid context paths.</p>
     *
     * <p>A {@code null} context path (no servlet environment) is a no-op. An empty string ({@code ""})
     * is a valid root-context (ROOT.war) deployment and is normalized like any other context path.
     * Leading/trailing whitespace is stripped before use, so a whitespace-only value (never produced
     * by {@code HttpServletRequest.getContextPath()}, which only returns {@code ""} or {@code "/path"},
     * but defended against here regardless) collapses to {@code ""} and is treated as root context
     * rather than being spliced raw into a browser-facing asset URL.</p>
     *
     * @param contextPath servlet context path used to build browser-facing runtime asset URLs;
     *                     {@code ""} (or a whitespace-only value) for a root-context deployment,
     *                     {@code null} to skip normalization
     */
    public void setContextPath(String contextPath) {
        if (contextPath == null) return;
        String strippedContextPath = contextPath.strip();
        String normalizedContextPath = strippedContextPath.endsWith("/")
                ? strippedContextPath.substring(0, strippedContextPath.length() - 1)
                : strippedContextPath;
        this.runtimeContextPath = normalizedContextPath;
        this.runtimeAssetsNormalized = false;
        if (this.formHtml == null) {
            // A numeric fdid with no saved row leaves formHtml null (see the EForm(String) constructor,
            // which only substitutes the "No Such Form in Database" placeholder for a blank/"null" id).
            // Callers detect that case deliberately -- EFormRenderPdfHtmlComposer.buildPdfHtml raises a
            // descriptive IllegalStateException -- so return quietly instead of NPEing here first and
            // burying the real cause. Reachable for a root-context ("") deployment in particular, which
            // no longer short-circuits on the blank-contextPath check above.
            return;
        }
        this.formHtml = this.formHtml.replace(jsMarker, normalizedContextPath + "/library/");
        this.formHtml = rewriteLegacyRelativeJqueryReferences(this.formHtml, normalizedContextPath);
        this.formHtml = rewriteLegacyPrototypeReferences(this.formHtml, normalizedContextPath);
        this.formHtml = injectLoadSigFallback(this.formHtml);
    }

    /**
     * Points known Prototype.js references at CARLOS's Prototype compatibility shim.
     *
     * <p>Legacy OSCAR eForms load Prototype from the webapp, which CARLOS removed. The missing
     * script takes the whole form's JavaScript down with it: the OSCAR 19 Rourke Baby Record eForm
     * opens with every resource panel shown and no working Close button, because its
     * {@code start()} calls Prototype's {@code $()} before it can hide them. Saved instances keep the
     * original script tags in their stored HTML, so the alias has to run at display time, like the
     * jQuery alias above, rather than as a one-off template edit.</p>
     *
     * <p>The shim is CARLOS's own same-origin file, not a third-party script, and matching is exact
     * (see {@link #LEGACY_PROTOTYPE_PATHS}). The session-less PDF renderer reaches it through its
     * per-render grant, which covers this rewritten {@code <script src>}
     * ({@code EFormRendererRequestAuthorization.authorizeReferencedStaticResources}); it is not a
     * global {@code LoginFilter} exemption.</p>
     *
     * @param html        form HTML, possibly {@code null} or blank
     * @param contextPath normalized servlet context path ({@code ""} for a root deployment)
     * @return the HTML with every recognised Prototype reference re-pointed at the shim
     */
    private String rewriteLegacyPrototypeReferences(String html, String contextPath) {
        if (StringUtils.isBlank(html)) return html;

        String shimUrl = contextPath + PROTOTYPE_COMPAT_PATH;
        String rewritten = html;
        for (String legacyPath : LEGACY_PROTOTYPE_PATHS) {
            for (String prefix : new java.util.LinkedHashSet<>(java.util.List.of(contextPath, "..", ""))) {
                String reference = prefix + legacyPath;
                rewritten = rewritten
                        .replace(attributeReference(reference), attributeReference(shimUrl))
                        .replace(singleQuotedAttributeReference(reference), singleQuotedAttributeReference(shimUrl));
            }
        }
        return html.equals(rewritten) ? html : stripSubresourceIntegrity(rewritten, shimUrl);
    }

    /**
     * Points known jQuery references at the locally deployed bundle.
     *
     * <p>Covers two families: the legacy relative spellings a clinic form uses when it expects
     * jQuery beside itself in the eForm image directory, and the public CDN URLs that much of the
     * shared-eForm corpus loads jQuery from.</p>
     *
     * <p>The CDN case is a <em>local alias, never an egress allowance</em>. The PDF render browser
     * is deliberately unable to reach any off-origin host — a dead proxy plus a loopback-only bypass
     * list, with CSP {@code script-src 'self'} on top — because it executes clinic-authored content
     * while displaying PHI. Opening a hole for a CDN would mean loosening the proxy bypass (which is
     * {@code host:port} scoped and so cannot be narrowed to a single file), the CSP, and the network
     * gate, and would still leave a top-level-navigation exfiltration path that CSP has no directive
     * to close. Serving our own copy gives these forms the same jQuery with none of that, works
     * offline, and renders deterministically.</p>
     *
     * <p>Matching is EXACT and by full URL, never by host or prefix. An unrecognised third-party
     * script stays untouched and fails visibly at the render gate — the correct outcome for a script
     * nobody has vetted. Note the served bundle is jQuery 3.7.1 plus the compat shim (see
     * {@code EFormAssetDeployer}) regardless of the version a form asked for: the same trade the
     * legacy-filename aliasing already makes.</p>
     */
    private String rewriteLegacyRelativeJqueryReferences(String html, String contextPath) {
        if (StringUtils.isBlank(html)) return html;

        String assetUrl = contextPath + "/eform/displayImage?imagefile=jquery-1.12.0.min.js";
        // Both quoting styles for every spelling: corpus forms use them interchangeably, and a
        // single-quoted src='jquery-1.12.0.min.js' (observed in real packages) previously slipped
        // through and 404'd.
        String rewritten = html;
        for (String legacy : java.util.List.of(LEGACY_JQUERY_SOURCE, LEGACY_JQUERY_DISPLAY_PATH)) {
            rewritten = rewritten
                    .replace(attributeReference(legacy), attributeReference(assetUrl))
                    .replace(singleQuotedAttributeReference(legacy), singleQuotedAttributeReference(assetUrl));
        }
        boolean aliasedToLocalBundle = !html.equals(rewritten);
        // A webapp-relative reference to a jQuery build this CARLOS no longer ships. 28 of 199
        // shared-corpus packages pin /library/jquery/jquery-3.6.4.min.js, which 404s and takes the
        // form's scripts down with it. This is CARLOS's own library path, not a third-party host,
        // so pointing it at the deployed build is a version alias rather than a redirect to
        // unvetted code -- but it stays an exact-version match, so an unrecognised build still
        // fails visibly instead of being silently upgraded.
        for (String supersededPath : SUPERSEDED_LIBRARY_JQUERY_PATHS) {
            rewritten = rewritten.replace(supersededPath, DEPLOYED_LIBRARY_JQUERY_PATH);
        }
        // A pre-3.x build gets the compat-shim bundle, so the whole src value is replaced, with the
        // prefixes a form reaches the library by: ${oscar_javascript_path} (already expanded to the
        // context path above), a relative "..", or a root-context deployment's bare path.
        for (String legacyPath : LEGACY_LIBRARY_JQUERY_PATHS) {
            for (String prefix : new java.util.LinkedHashSet<>(java.util.List.of(contextPath, "..", ""))) {
                String reference = prefix + legacyPath;
                String before = rewritten;
                rewritten = rewritten
                        .replace(attributeReference(reference), attributeReference(assetUrl))
                        .replace(singleQuotedAttributeReference(reference), singleQuotedAttributeReference(assetUrl));
                aliasedToLocalBundle |= !before.equals(rewritten);
            }
        }
        for (String cdnUrl : CDN_JQUERY_URLS) {
            String before = rewritten;
            rewritten = rewritten
                    .replace(attributeReference(cdnUrl), attributeReference(assetUrl))
                    .replace(singleQuotedAttributeReference(cdnUrl), singleQuotedAttributeReference(assetUrl));
            aliasedToLocalBundle |= !before.equals(rewritten);
        }
        return aliasedToLocalBundle ? stripSubresourceIntegrity(rewritten, assetUrl) : rewritten;
    }

    /**
     * Drops {@code integrity}/{@code crossorigin} from script tags whose src we just re-pointed at
     * the local bundle.
     *
     * <p>Corpus forms pin their CDN or legacy jQuery with Subresource Integrity, e.g.
     * {@code integrity="sha256-gvQgAFz…" crossorigin="anonymous"}. That hash describes the original
     * bytes, so once the src points at our own bundle the browser finds no valid digest and
     * <em>refuses to execute the script at all</em> — leaving the form worse off than before the
     * alias. The integrity guarantee is not lost, only relocated: the replacement is a local file
     * we ship and serve ourselves, not something fetched over the network.</p>
     *
     * <p>Scoped to tags whose actual {@code src} equals the alias URL so a form's own SRI on any
     * other resource is left intact, even if a data attribute mentions the local bundle.</p>
     */
    private static String stripSubresourceIntegrity(String html, String assetUrl) {
        Matcher scriptTag = ALIASED_SCRIPT_TAG.matcher(html);
        StringBuilder out = new StringBuilder();
        while (scriptTag.find()) {
            String tag = scriptTag.group();
            if (!tag.contains(assetUrl) || !hasSrcAttribute(tag, assetUrl)) {
                scriptTag.appendReplacement(out, Matcher.quoteReplacement(tag));
                continue;
            }
            scriptTag.appendReplacement(out, Matcher.quoteReplacement(stripIntegrityAttributes(tag)));
        }
        scriptTag.appendTail(out);
        return out.toString();
    }

    /**
     * Walks complete attributes once, retaining the original slices between removals. Every cursor
     * advances monotonically, so large attribute values cannot trigger regex backtracking. HTML
     * names use ASCII case folding: Unicode lookalikes are different attributes and must survive.
     */
    private static String stripIntegrityAttributes(String tag) {
        StringBuilder cleaned = new StringBuilder(tag.length());
        int copyFrom = 0;
        int cursor = "<script".length();
        while (cursor < tag.length() - 1) {
            int attributeStart = cursor;
            int nameStart = skipHtmlWhitespace(tag, cursor);
            int nameEnd = nameStart;
            while (nameEnd < tag.length() && !isHtmlWhitespace(tag.charAt(nameEnd))
                    && "/=>\"'<".indexOf(tag.charAt(nameEnd)) < 0) {
                nameEnd++;
            }
            if (nameEnd == nameStart) {
                break;
            }
            String name = tag.substring(nameStart, nameEnd);
            cursor = attributeEnd(tag, nameEnd);
            if (Ascii.equalsIgnoreCase("integrity", name) || Ascii.equalsIgnoreCase("crossorigin", name)) {
                cleaned.append(tag, copyFrom, attributeStart);
                copyFrom = cursor;
            }
        }
        return cleaned.append(tag, copyFrom, tag.length()).toString();
    }

    private static int attributeEnd(String tag, int nameEnd) {
        int equals = skipHtmlWhitespace(tag, nameEnd);
        if (equals >= tag.length() || tag.charAt(equals) != '=') {
            return nameEnd;
        }
        int valueStart = skipHtmlWhitespace(tag, equals + 1);
        if (valueStart >= tag.length()) {
            return valueStart;
        }
        char quote = tag.charAt(valueStart);
        if (quote == '\'' || quote == '"') {
            int quoteEnd = tag.indexOf(quote, valueStart + 1);
            return quoteEnd < 0 ? tag.length() : quoteEnd + 1;
        }
        int end = valueStart;
        while (end < tag.length() && !isHtmlWhitespace(tag.charAt(end)) && tag.charAt(end) != '>') {
            end++;
        }
        return end;
    }

    private static int skipHtmlWhitespace(String tag, int start) {
        int end = start;
        while (end < tag.length() && isHtmlWhitespace(tag.charAt(end))) {
            end++;
        }
        return end;
    }

    private static boolean isHtmlWhitespace(char character) {
        return " \t\n\f\r".indexOf(character) >= 0;
    }

    /**
     * Reads only the opening tag's attributes, accepting HTML whitespace and either quote style.
     * The parsed fragment is never serialized: viewer markup and document.write strings stay raw.
     */
    private static boolean hasSrcAttribute(String tag, String assetUrl) {
        Element script = Jsoup.parseBodyFragment(tag).selectFirst(SCRIPT_TAG);
        return script != null && assetUrl.equals(script.attr("src"));
    }

    /** {@code src="<url>"} — built via format so no value is concatenated between quote literals. */
    private static String attributeReference(String url) {
        return String.format("src=\"%s\"", url);
    }

    /** Single-quoted variant; corpus forms use both spellings. */
    private static String singleQuotedAttributeReference(String url) {
        return String.format("src=%1$s%2$s%1$s", "'", url);
    }

    private String injectLoadSigFallback(String html) {
        if (StringUtils.isBlank(html)) return html;
        if (!html.contains(LOAD_SIG_CALL)) return html;
        String fallback = "<" + SCRIPT_TAG + ">" + LOAD_SIG_FALLBACK + "</" + SCRIPT_TAG + ">";
        int bodyClose = StringUtils.lastIndexOfIgnoreCase(html, "</body>");
        if (bodyClose >= 0) {
            return html.substring(0, bodyClose) + fallback + html.substring(bodyClose);
        }
        return html + fallback;
    }



    /**
     * Returns eForm HTML after optional render-only DOM normalization of legacy jQuery references
     * and the {@code loadSig} fallback. Normalization failures retain the string-normalized HTML and
     * emit one operator warning per content generation.
     *
     * @return the normalized eForm HTML, or {@code null} when the fdid is numeric but has no saved
     *         row. The {@code "No Such Form in Database"} placeholder covers only a blank or literal
     *         {@code "null"} fdid, so callers must still null-check -- {@code
     *         EFormRenderPdfHtmlComposer.buildPdfHtml} depends on exactly that.
     */
    @Override
    public String getFormHtml() {
        if (renderNormalizationEnabled && runtimeContextPath != null && !runtimeAssetsNormalized) {
            try {
                normalizeLegacyRuntimeAssetsInDocument(runtimeContextPath);
                runtimeAssetsNormalized = true;
            } catch (RuntimeException | LinkageError e) {
                if (!normalizationFailureLogged) {
                    normalizationFailureLogged = true;
                    log.warn("DOM-based eForm runtime normalization failed ({}); using string-level HTML fallback for this form",
                            e.getClass().getSimpleName());
                }
                log.debug("Skipping DOM-based eForm runtime normalization; falling back to string-level HTML", e);
            }
        }
        return super.getFormHtml();
    }

    @Override
    public void setFormHtml(String formHtml) {
        runtimeAssetsNormalized = false;
        normalizationFailureLogged = false;
        super.setFormHtml(formHtml);
    }

    /** Final interactive output. Keep the cached document used by getFormHtml() free of display CSS. */
    public String renderForDisplay() {
        boolean legacy = legacyLayout != null ? legacyLayout
                : EFormLegacyLayout.needsLayer(EFormLegacyLayout.templateHtml(getFid()));
        if (!legacy) {
            return getFormHtml();
        }
        Document display = getDocument().clone();
        EFormLegacyLayout.apply(display);
        return display.outerHtml();
    }

    /**
     * Enables the PDF pipeline's additional runtime asset normalization in {@link #getFormHtml()}.
     * Interactive display skips that pass, but its add*() calls still parse and reserialize the
     * document through jsoup, including the doctype supplied by {@link ConvertToEdoc#parseDocument}.
     */
    public void enableRenderNormalization() {
        this.renderNormalizationEnabled = true;
        this.runtimeAssetsNormalized = false; // force a fresh DOM pass on the next getFormHtml()
    }

    private void normalizeLegacyRuntimeAssetsInDocument(String contextPath) {
        rewriteViewerRelativeAssetReferences(contextPath);

        String assetUrl = contextPath + "/eform/displayImage?imagefile=jquery-1.12.0.min.js";
        for (Element script : getDocument().select("script[src]")) {
            String src = script.attr("src").trim();
            if (LEGACY_JQUERY_SOURCE.equals(src) || LEGACY_JQUERY_DISPLAY_PATH.equals(src)) {
                script.attr("src", assetUrl);
            }
        }

        Element body = getDocument().body();
        if (!body.attr("onload").contains(LOAD_SIG_CALL)) return;

        body.appendElement(SCRIPT_TAG).append(LOAD_SIG_FALLBACK);
    }

    /**
     * Re-anchors viewer-relative ({@code ../}) asset references to the webapp context.
     *
     * <p>Stored eForm HTML is authored against the interactive viewer URL
     * ({@code /<context>/eform/efmshowform_data}), which sits two segments below the origin, so a
     * clinic-authored {@code ../css/x.css} resolves to {@code /<context>/css/x.css}. The PDF render
     * page is served one segment below the origin ({@code /<context>/EFormViewForPdfGenerationServlet}),
     * where that same reference resolves to the origin ROOT ({@code /css/x.css}) and 404s. The render
     * then reports missing content for an asset that is present and correctly referenced.</p>
     *
     * <p>This generalizes the per-asset {@code ../share/} and {@code ../eform/displayImage} rewrites the
     * render composer already performs, but uses the viewer URL as the resolution base so every
     * parent hop has normal browser semantics. It runs only on the render/compose path (see
     * {@link #enableRenderNormalization()}), so clinic-authored HTML is never rewritten in the
     * database — the interactive viewer keeps resolving the original relative reference itself.</p>
     */
    private void rewriteViewerRelativeAssetReferences(String contextPath) {
        String base = contextPath == null ? "" : contextPath.trim();
        for (String[] selectorAndAttribute : VIEWER_RELATIVE_ASSET_ATTRIBUTES) {
            for (Element element : getDocument().select(selectorAndAttribute[0])) {
                String attribute = selectorAndAttribute[1];
                String rewritten = anchorViewerRelativePath(element.attr(attribute), base);
                if (rewritten != null) {
                    element.attr(attribute, rewritten);
                }
            }
        }
    }

    /**
     * Resolves one viewer-relative reference exactly as the interactive viewer does, or returns
     * {@code null} when the value is not a safe {@code ../} reference and must be left untouched.
     *
     * @return the rewritten path, or {@code null} to leave the attribute as authored
     */
    static String anchorViewerRelativePath(String value, String contextPath) {
        if (value == null) {
            return null;
        }
        String relative = value.trim();
        if (!relative.startsWith("../") || relative.indexOf('\\') >= 0) {
            return null;
        }
        String base = contextPath == null ? "" : contextPath.trim();
        if (!base.isEmpty() && (!base.startsWith("/") || base.indexOf('\\') >= 0)) {
            return null;
        }
        try {
            URI reference = new URI(relative);
            if (reference.isAbsolute() || reference.getRawAuthority() != null) {
                return null;
            }
            URI viewer = new URI("https", "renderer.invalid", base + "/eform/efmshowform_data", null);
            URI resolved = viewer.resolve(reference).normalize();
            if (!"https".equals(resolved.getScheme())
                    || !"renderer.invalid".equals(resolved.getHost())) {
                return null;
            }
            // RFC 3986 normalization preserves leading /../ segments, while the browser URL
            // algorithm clamps traversal above the origin root. Match the actual viewer.
            String rawPath = resolved.getRawPath();
            while (rawPath.startsWith("/../")) {
                rawPath = rawPath.substring(3);
            }
            if ("/..".equals(rawPath)) {
                rawPath = "/";
            }
            return rawPath
                    + (resolved.getRawQuery() == null ? "" : "?" + resolved.getRawQuery())
                    + (resolved.getRawFragment() == null ? "" : "#" + resolved.getRawFragment());
        } catch (URISyntaxException e) {
            return null;
        }
    }


    public void setFdid(String fdid) {
        if (this.formHtml != null && this.fdidMarker != null && fdid != null) {
            this.formHtml = this.formHtml.replace(fdidMarker, Encode.forHtmlAttribute(fdid));
        }
    }

    public void setSource(String source) {
        if (StringUtils.isBlank(source)) source = "";

        this.formHtml = this.formHtml.replace(sourceMarker, Encode.forHtmlAttribute(source));
    }


    public ArrayList<String> getOpenerNames() {
        ArrayList<String> openerNames = new ArrayList<String>();
        EFormLoader.getInstance();
        String opener = EFormLoader.getOpener(); // default: opener: "oscarOPEN="
        StringBuilder html = new StringBuilder(this.formHtml);
        int markerLoc = -1;
        while ((markerLoc = getFieldIndex(html, markerLoc + 1)) >= 0) {
            String fieldHeader = getFieldHeader(html, markerLoc);
            String efmName = EFormUtil.getAttribute(opener, fieldHeader); // gets eform name from oscarOPEN=rname
            if (StringUtils.isBlank(efmName)) continue;

            String fieldName = EFormUtil.removeQuotes(EFormUtil.getAttribute("name", fieldHeader));
            if (!StringUtils.isBlank(fieldName)) openerNames.add(fieldName);
        }
        return openerNames;
    }

    public String getTemplate() {
        // Extract <template>...</template> blocks from actual HTML comment nodes only, never from
        // attribute values or textarea text populated with submitted field values.
        if (StringUtils.isBlank(formHtml)) return "";

        Document parsed = ConvertToEdoc.parseDocument(formHtml);
        if (parsed == null) return "";

        StringBuilder text = new StringBuilder();
        collectCommentTemplates(parsed, text);
        return text.toString();
    }

    private static void collectCommentTemplates(Node node, StringBuilder out) {
        if (node instanceof Comment comment) {
            String data = comment.getData();
            String sTemplateBegin = "<template>";
            String sTemplateEnd = "</template>";
            int templateBegin = EFormUtil.findIgnoreCase(sTemplateBegin, data, 0);
            while (templateBegin != -1) {
                int contentStart = templateBegin + sTemplateBegin.length();
                int templateEnd = EFormUtil.findIgnoreCase(sTemplateEnd, data, contentStart);
                if (templateEnd == -1) break;
                out.append(data, contentStart, templateEnd);
                templateBegin = EFormUtil.findIgnoreCase(sTemplateBegin, data, templateEnd + sTemplateEnd.length());
            }
            return;
        }
        for (Node child : node.childNodes()) {
            collectCommentTemplates(child, out);
        }
    }

    // ----------------------------------private
    // -----------------------------------------
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private DatabaseAP getAPExtra(String apName, String fieldHeader) {
        // --------------------------Process extra attributes for APs --------------------------------
        Pattern p = Pattern.compile("\\b[a-z]\\$[^ \\$#]+#[^\n]+");
        Matcher m = p.matcher(apName);
        if (!m.matches()) return null;

        String module = apName.substring(0, apName.indexOf("$"));
        String type = apName.substring(apName.indexOf("$") + 1, apName.indexOf("#"));
        String field = apName.substring(apName.indexOf("#") + 1, apName.length());
        DatabaseAP curAP = null;
        if (module.equals("m")) {
            log.debug("SWITCHING TO MEASUREMENTS");
            Hashtable data = EctMeasurementsDataBeanHandler.getLast(this.demographicNo, type);
            if (!data.isEmpty()) {
                curAP = new DatabaseAP();
                curAP.setApName(apName);
                curAP.setApOutput((String) data.get(field));
            }
        } else if (module.equals("e")) {
            log.debug("SWITCHING TO EFORM_VALUES");
            String eform_name = EFormUtil.removeQuotes(EFormUtil.getAttribute("eform$name", fieldHeader));
            String var_value = EFormUtil.removeQuotes(EFormUtil.getAttribute("var$value", fieldHeader));
            String ref = EFormUtil.removeQuotes(EFormUtil.getAttribute("ref$", fieldHeader, true));

            String eform_demographic = this.demographicNo;
            if (this.patientIndependent) eform_demographic = "%";

            String ref_name = null, ref_value = null, ref_fid = fid;
            if (!StringUtils.isBlank(ref) && ref.contains("=")) {
                ref_name = ref.substring(4, ref.indexOf("="));
                ref_value = EFormUtil.removeQuotes(ref.substring(ref.indexOf("=") + 1));
            } else {
                ref_name = StringUtils.isBlank(ref) ? "" : ref.substring(4);
            }
            if (!StringUtils.isBlank(eform_name)) ref_fid = getRefFid(eform_name);
            if ((!StringUtils.isBlank(var_value) && var_value.trim().startsWith("{")) || (!StringUtils.isBlank(ref_value) && ref_value.trim().startsWith("{"))) {
                if (setAP2nd) { // 2nd run, put value in required field
                    var_value = findValueInForm(var_value);
                    ref_value = findValueInForm(ref_value);
                    needValueInForm--;
                } else { // 1st run, note the need to reference other value in form
                    needValueInForm++;
                    return null;
                }
            }

            if (type.equalsIgnoreCase("count") && var_value == null) {
                type = "countname";
            } else if ((type.equalsIgnoreCase("first") || type.equalsIgnoreCase("last")) && field.equals("*")) {
                type += "_all_json";
            }
            if (!ref_name.equals("")) {
                type += "_ref";
                if (ref_value == null) type += "name";
            }

            EFormLoader.getInstance();
            curAP = EFormLoader.getAP("_eform_values_" + type);

            if (curAP != null) {
                setSqlParams(EFORM_DEMOGRAPHIC, eform_demographic);
                setSqlParams(VAR_NAME, field);
                setSqlParams(REF_VAR_NAME, ref_name);
                setSqlParams(VAR_VALUE, var_value);
                setSqlParams(REF_VAR_VALUE, ref_value);
                setSqlParams(REF_FID, ref_fid);
            }
        } else if (module.equals("o")) {
            log.debug("SWITCHING TO OTHER_ID");
            String table_name = "", table_id = "";
            EFormLoader.getInstance();
            curAP = EFormLoader.getAP("_other_id");
            if (type.equalsIgnoreCase("patient")) {
                table_name = OtherIdManager.DEMOGRAPHIC.toString();
                table_id = this.demographicNo;
            } else if (type.equalsIgnoreCase("appointment")) {
                table_name = OtherIdManager.APPOINTMENT.toString();
                table_id = appointment_no;
                if (StringUtils.isBlank(table_id)) table_id = "-1";
            }
            setSqlParams(OTHER_KEY, field);
            setSqlParams(TABLE_NAME, table_name);
            setSqlParams(TABLE_ID, table_id);
        }
        return curAP;
    }

    /**
     * Inserts an opener attribute or an {@code onclick} handler into a field's tag, at
     * {@code pointer}. Submitted values do not come through here: {@link #setValues} writes them
     * into the parsed document.
     */
    private StringBuilder putValue(String value, String type, int pointer, StringBuilder html) {
        if (type.equals("onclick") || type.equals("onclick_append")) {
            if (type.equals("onclick_append")) {
                if (html.charAt(pointer - 1) == '"') pointer -= 1;
                if (html.charAt(pointer - 1) != ';') value = ";" + value;
            } else {
                value = "onclick=\"" + value + "\"";
            }
            html.insert(pointer, " " + value);
        } else if (type.equals(OPENER_VALUE)) {
            html.insert(pointer, " " + OPENER_VALUE + "=\"" + value + "\"");
        }
        return html;
    }

    /**
     * Whether a blank submission leaves a control's authored content alone because it carries the
     * instance-id marker. A new form has no id yet, so the page shows the marker as an empty value
     * and the browser posts the control blank; that is not a default the user cleared. Writing the
     * blank over the marker would leave the saved copy with nothing for {@link #setFdid(String)}
     * to fill in when it is reopened.
     *
     * @param authored String the control's value or text in the template
     * @param submitted String the value the browser posted for the control
     * @return boolean true when the template content must be kept
     */
    private boolean keepsFdidMarker(String authored, String submitted) {
        return submitted.isBlank() && authored != null && authored.contains(fdidMarker);
    }

    /**
     * The kind of control a field is, in the words {@link #writeSubmittedValue} knows. A browser
     * treats an input without a {@code type}, or with an empty one, as a text input, and reads
     * the attribute without regard to letter case: {@code type="TEXT"} and {@code type="Checkbox"}
     * are common in older eForms and were not saved while the case was kept. Only ASCII letters
     * are folded, as the browser folds them: a full Unicode fold would read a non-ASCII letter
     * such as the Kelvin sign as {@code k} and write a value into a control the browser does not
     * treat as that kind.
     * @param field HTML control whose submitted type is needed
     * @return normalized control type as a String
     */
    public static String submittedFieldType(Element field) {
        String tag = field.normalName();
        if ("textarea".equals(tag) || "select".equals(tag)) return tag;
        String type = field.attr("type").trim();
        return type.isEmpty() ? "text" : Ascii.toLowerCase(type);
    }

    /**
     * Writes one submitted value into a field of the parsed form.
     *
     * @param field the field that holds the value: the first field of that name
     * @param fieldName the submitted name
     * @param type the kind of control being written; buttons, file and password boxes are left alone
     * @param value the submitted value
     */
    private void writeSubmittedValue(Element field, String fieldName, String type, String value, List<Element> eligible) {
        switch (type) {
            case "textarea":
                if (keepsFdidMarker(field.wholeText(), value)) break;
                field.text(value);
                break;
            case CHECKBOX_INPUT_TYPE:
                field.attr(CHECKED_ATTRIBUTE, CHECKED_ATTRIBUTE);
                break;
            case RADIO_INPUT_TYPE:
                writeRadioGroup(fieldName, value, eligible);
                break;
            case "select":
                List<String> submitted = submittedSelectValues.get(fieldName);
                // An empty list clears a <select multiple>: the REST API sends one to clear every
                // choice. A single select still takes its single value, as the browser save has (#6284).
                boolean singleValue = submitted == null || (submitted.isEmpty() && !field.hasAttr(MULTIPLE_ATTRIBUTE));
                selectSubmittedOptions(field, singleValue ? List.of(value) : submitted);
                break;
            case "button", "submit", "reset", "image", "file", "password":
                // Buttons keep their label, and a file or password box never shows a saved value.
                break;
            default:
                // Every other input holds one line of text in its value: number, time, email, a slider
                // and so on, and any type HTML does not know, which a browser shows as a text box.
                if (keepsFdidMarker(field.attr(VALUE_ATTRIBUTE), value)) break;
                field.attr(VALUE_ATTRIBUTE, value);
        }
    }

    static String checkableValue(Element control) {
        return control.hasAttr(VALUE_ATTRIBUTE) ? control.attr(VALUE_ATTRIBUTE) : "on";
    }

    private static void writeRadioGroup(String fieldName, String value, List<Element> eligible) {
        for (Element radio : eligible) {
            if (!fieldName.equals(radio.attr(NAME_ATTRIBUTE)) || !RADIO_INPUT_TYPE.equals(submittedFieldType(radio))) continue;
            if (value.equals(checkableValue(radio))) {
                radio.attr(CHECKED_ATTRIBUTE, CHECKED_ATTRIBUTE);
            } else {
                radio.removeAttr(CHECKED_ATTRIBUTE);
            }
        }
    }

    /**
     * Marks the options a browser submitted these values for, and clears every other option.
     *
     * <p>Selection follows the HTML rules the browser applied when it built the submission. A
     * single select submits one value and its first matching option is the selected one; a
     * {@code multiple} select submits one value per selected option, so each submitted value
     * claims one option, in document order. An option that is disabled is never submitted, so an
     * enabled option with the same value is preferred to it. A value that matches no option
     * selects nothing: the template default it replaces is still cleared.</p>
     */
    private static void selectSubmittedOptions(Element select, List<String> submittedValues) {
        List<Element> options = EFormSelectMarkup.ownedOptions(select);
        List<String> wanted = select.hasAttr(MULTIPLE_ATTRIBUTE) ? submittedValues : submittedValues.subList(0, 1);
        Set<Element> chosen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (String value : wanted) {
            Element match = firstUnclaimedOption(select, options, value, chosen, true);
            if (match == null) match = firstUnclaimedOption(select, options, value, chosen, false);
            if (match != null) chosen.add(match);
        }
        for (Element option : options) {
            if (chosen.contains(option)) {
                option.attr("selected", "selected");
            } else {
                option.removeAttr("selected");
            }
        }
    }

    private static Element firstUnclaimedOption(Element select, List<Element> options, String value,
            Set<Element> claimed, boolean enabledOnly) {
        for (Element option : options) {
            if (claimed.contains(option) || (enabledOnly && EFormSelectMarkup.isDisabled(option, select))) continue;
            if (submittedOptionValue(option).equals(value)) return option;
        }
        return null;
    }

    /**
     * The value a browser submits for an option ({@link EFormSelectMarkup#submittedValue}): its {@code value}
     * attribute when it has one, otherwise its text with only HTML white space stripped and collapsed, so a
     * no-break space stays as the browser posted it. jsoup reads a missing attribute as an empty string, which
     * is why the attribute alone cannot be compared: every value-less option would then equal a blank submission.
     */
    private static String submittedOptionValue(Element option) {
        return EFormSelectMarkup.submittedValue(option);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private int nextIndex(StringBuilder text, String option1, String option2, int pointer) {
        // converts text content to lowercase
        text = new StringBuilder(text.toString().toLowerCase());
        option1 = option1.toLowerCase();
        option2 = option2.toLowerCase();

        // returns the index of option1 or option2 whichever one is closer and exists
        int index;
        int option1i = text.indexOf(option1, pointer);
        int option2i = text.indexOf(option2, pointer);
        if (option1i < 0) index = option2i;
        else if (option2i < 0 || option1i < option2i) index = option1i;
        else index = option2i;
        return index;
    }

    private int nextSpot(StringBuilder text, int pointer) {
        //nextSport: \n, \r, >, ' '
        int end = nextIndex(text, "\n", "\r", pointer);
        if (end < 0) end = text.length();
        int index = text.substring(pointer, end).indexOf('=');
        if (index >= 0) {
            index = pointer + index;
            //deal with cases of quoted values with spaces ("xx xx" / 'xx xx')
            if (text.charAt(index + 1) == '"') {
                int close = text.substring(index + 2, end).indexOf("\"") + (index + 2);
                if (close > 0) return close + 1;
            }
            if (text.charAt(index + 1) == '\'') {
                int close = text.substring(index + 2, end).indexOf("'") + (index + 2);
                if (close > 0) return close + 1;
            }
            pointer = index;
        }
        return nextIndex(text, " ", ">", pointer);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String getFieldType(String fieldHeader) {
        if (fieldHeader.substring(1, 9).equalsIgnoreCase("textarea")) return "textarea";
        if (fieldHeader.substring(1, 7).equalsIgnoreCase("select")) return "select";

        String type = EFormUtil.removeQuotes(EFormUtil.getAttribute("type", fieldHeader));

        if (null == type) {
            // Browsers should default to text if type is missing
            type = "text";
        }

        return type;
    }
/*
	private String getFieldType(StringBuilder html, int pointer) {
		// pointer can be any place in the tag - isolates tag and sends back field type
		int open = html.substring(0, pointer).lastIndexOf("<");
		int close = html.substring(pointer).indexOf(">") + pointer + 1;
		String tag = html.substring(open, close);
		log.debug("TAG ===={}", LogSafe.sanitize(tag));
		int start; // <input type="^text".....
		int end; // <input type="text^"....
		if (tag.substring(1, 9).equalsIgnoreCase("textarea")) return "textarea";
		if (tag.substring(1, 7).equalsIgnoreCase("select")) return "select";

		log.debug("TAG PROCESS ===={}", LogSafe.sanitize(tag.substring(1, 9)));
		if ((start = tag.toLowerCase().indexOf(" type=")) >= 0) {
			start += 6; // account for type=...
			if (tag.charAt(start) == '\"') { // account for type="..."
				start += 1;
				end = tag.indexOf("\"", start);
			} else {
				int nextSpace = tag.indexOf(" ", start);
				int nextBracket = tag.indexOf(">", start);
				if (nextSpace < 0) end = nextBracket;
				else if ((nextBracket < 0) || (nextSpace < nextBracket)) end = nextSpace;
				else end = nextBracket;

			}
			return tag.substring(start, end).toLowerCase();
		}
		return "";
	}
 *
 */

    private StringBuilder putValuesFromAP(DatabaseAP ap, String type, int pointer, StringBuilder html) {
        //prepare all sql & output
        String sql = ap.getApSQL();
        String output = ap.getApOutput();
        if (!StringUtils.isBlank(sql)) {
            ParameterizedSql query;
            try {
                query = parameterizeAllFields(sql);
            } catch (IllegalArgumentException e) {
                log.error("Invalid placeholder value in eForm AP query, skipping: {}", e.getMessage());
                return html;
            }
            log.debug("SQL---- [eform AP query executed]");
            ArrayList<String> names = DatabaseAP.parserGetNames(output); // a list of ${apName} --> apName
            if (ap.isJsonOutput()) {
                ArrayNode values = EFormUtil.getJsonValues(names, query);
                output = values.toString(); //in case of JsonOutput, return the whole JSONArray and let the javascript deal with it
            } else {
                ArrayList<String> values = EFormUtil.getValues(names, query);
                if (values.size() != names.size()) {
                    output = "";
                } else {
                    output = DatabaseAP.renderOutput(output, names, values);
                }
            }
        }
        //put values into according controls
        if (type.equals("textarea")) {
            pointer = html.indexOf(">", pointer) + 1;
            html.insert(pointer, SafeEncode.forHtml(output));
        } else if (type.equals("select")) {
            // The option a browser would submit as exactly the output, found with an HTML parser (see
            // EFormSelectMarkup): never a prefix of a longer value, never a pattern built from the value, an
            // entity-encoded template value ("Smith &amp; Sons") matches the raw output ("Smith & Sons"), and
            // only the select that holds this database tag is touched. A single select shows the LAST option
            // marked selected, so the template's own default after the matching option would hide the stored
            // value. Single selects with a non-empty value pick a matching option. For an empty
            // value, the first option with a value attribute retains the legacy default behavior.
            EFormSelectMarkup.SelectEdit edit = selectEdit(html, pointer, output);
            if (edit == null) return html;
            edit.applyTo(html);
        } else { //type=input
            html.insert(pointer, " value=\"" + SafeEncode.forHtmlAttribute(output) + "\"");
        }
        return (html);
    }

    /**
     * The select edit for a database tag's output, or null. A template is administrator-authored markup of any
     * quality: whatever the HTML parser makes of it, the form must still open, so a failure here leaves the
     * select exactly as the template has it (the same result as "no matching option"). Only the exception's
     * class is logged, never the markup or the value, which can hold patient data.
     */
    private EFormSelectMarkup.SelectEdit selectEdit(StringBuilder html, int pointer, String output) {
        if (selectParseFailed) return null;
        // The pass parses the form once, at its first select, and reads every later select from that parse: a
        // form of any number of database-tagged selects costs one parse, not one each. Only a failed PARSE ends
        // the pass's selects; a select that cannot be read or placed is left as the template has it, alone.
        if (selectParse == null) {
            try {
                selectParses++;
                selectParse = EFormSelectMarkup.parseForm(html);
            } catch (RuntimeException e) {
                selectParseFailed = true;
                log.warn("eForm selects left unchanged: the form's markup could not be parsed ({})",
                        e.getClass().getSimpleName());
                return null;
            }
        }
        try {
            // What the pass has changed since lies before this select, so its place in the parse is its place
            // now less the form's growth.
            int growth = html.length() - selectParse.length();
            EFormSelectMarkup.SelectEdit edit = EFormSelectMarkup.edit(selectParse, pointer - growth, output);
            if (edit == null) return null;
            EFormSelectMarkup.SelectEdit moved = edit.shifted(growth);
            if (moved.fits(html)) return moved;
            // Never an edit that does not land exactly where it was read. Nothing of the markup or the value is
            // logged: both can hold patient data.
            log.warn("eForm select left unchanged: its edit did not land where it was read");
            return null;
        } catch (RuntimeException e) {
            log.warn("eForm select left unchanged: its markup could not be read ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    /** How many times this form was parsed for its selects (the bounded-work test reads it). */
    int selectParses() {
        return selectParses;
    }

    /** A named field of the first pass: its value, or, for a select, where its start tag begins (else -1). */
    private record FieldReading(String name, String value, int selectStart) {
    }

    /**
     * Puts the first pass's field values where {@link #findValueInForm} reads them for a database tag that names
     * another field ({@code {name}}), in document order, so a later non-blank value of a name wins, as before. A
     * select's value is what a browser submits for it ({@link EFormSelectMarkup#submittedValues}), and all the
     * selects are read from one parse of the form as the pass left it: only a form with such a tag is parsed for
     * them, once. A first-pass edit changes only the field being filled, after its start, so the start kept for an
     * earlier select still holds.
     */
    private void readFieldValues(StringBuilder html) {
        List<Integer> selectStarts = new ArrayList<>();
        for (FieldReading reading : fieldReadings) {
            if (reading.selectStart() >= 0) selectStarts.add(reading.selectStart());
        }
        if (!selectStarts.isEmpty()) selectParses++; // one parse reads every select
        Map<Integer, String> submitted = submittedSelectValuesAt(html, selectStarts);
        for (FieldReading reading : fieldReadings) {
            String value = reading.selectStart() < 0 ? reading.value() : submitted.get(reading.selectStart());
            if (!StringUtils.isBlank(value)) fieldValues.put(reading.name(), value);
        }
        fieldReadings.clear();
    }

    /** What a browser submits for the selects starting at {@code selectStarts}; as {@link #selectEdit}, never throws. */
    private static Map<Integer, String> submittedSelectValuesAt(StringBuilder html, List<Integer> selectStarts) {
        try {
            return EFormSelectMarkup.submittedValues(html, selectStarts);
        } catch (RuntimeException e) {
            log.warn("eForm select values not read: the form's markup could not be read ({})", e.getClass().getSimpleName());
            return Map.of();
        }
    }

    /**
     * Converts legacy DatabaseAP placeholders that can contain request or form
     * state into JDBC bind parameters. This keeps the admin-authored SQL shape
     * intact while preventing values from being concatenated into the query text.
     */
    public ParameterizedSql parameterizeAllFields(String sql) {
        Map<String, Object> replacements = new LinkedHashMap<>();
        replacements.put("demographic", requireDigitsOnly("demographic", demographicNo));
        replacements.put("appt_no", requireDigitsOnly("appt_no", appointment_no));
        String eformDemographic = getSqlParams(EFORM_DEMOGRAPHIC);
        validateDigitsOrWildcard(EFORM_DEMOGRAPHIC, eformDemographic);
        replacements.put(EFORM_DEMOGRAPHIC, eformDemographic);
        replacements.put(REF_FID, requireDigitsOnly(REF_FID, getSqlParams(REF_FID)));
        replacements.put(TABLE_ID, requireDigitsOnly(TABLE_ID, getSqlParams(TABLE_ID)));
        replacements.put("provider", stringParam(providerNo));
        replacements.put("providers", stringParam(providerNo));
        replacements.put(VAR_NAME, stringParam(getSqlParams(VAR_NAME)));
        replacements.put(VAR_VALUE, stringParam(getSqlParams(VAR_VALUE)));
        replacements.put(REF_VAR_NAME, stringParam(getSqlParams(REF_VAR_NAME)));
        replacements.put(REF_VAR_VALUE, stringParam(getSqlParams(REF_VAR_VALUE)));
        replacements.put(TABLE_NAME, stringParam(getSqlParams(TABLE_NAME)));
        replacements.put(OTHER_KEY, stringParam(getSqlParams(OTHER_KEY)));
        return DatabaseAP.parameterizeSql(sql, replacements);
    }

    /**
     * Validates that a value intended for an unquoted numeric SQL placeholder
     * contains only digits (with optional leading minus sign for negative IDs).
     * Throws {@link IllegalArgumentException} if the value is non-numeric and non-empty,
     * preventing injection in unquoted contexts like {@code WHERE id = ${placeholder}}.
     *
     * @param placeholderName the name of the placeholder (for error messages)
     * @param value           the value to validate
     * @return the original value if valid
     * @throws IllegalArgumentException if the value contains non-numeric characters
     */
    private static String requireDigitsOnly(String placeholderName, String value) {
        if (value == null || value.isEmpty()) return value;
        if (!value.matches("-?\\d+")) {
            throw new IllegalArgumentException("Non-numeric value for placeholder: " + placeholderName);
        }
        return value;
    }

    private static void validateDigitsOrWildcard(String placeholderName, String value) {
        if (!"%".equals(value)) {
            requireDigitsOnly(placeholderName, value);
        }
    }

    private static String stringParam(String value) {
        return value == null ? "" : value;
    }

    private String getSqlParams(String key) {
        if (sql_params.containsKey(key)) {
            String val = sql_params.get(key);
            return val == null ? "" : val;
        }
        return "";
    }

    private void setSqlParams(String key, String value) {
        if (sql_params.containsKey(key)) sql_params.remove(key);
        sql_params.put(key, value);
    }

    private String findValueInForm(String name) {
        // name format = {xxx}
        if (StringUtils.isBlank(name) || !name.trim().startsWith("{") || !name.trim().endsWith("}")) return name;

        // extract content from brackets {}
        name = name.trim().substring(1, name.trim().length() - 1).toLowerCase();
        if (StringUtils.isBlank(name)) return "";

        String value = fieldValues.get(name);
        return value == null ? "" : value;
    }

    private int getFieldIndex(StringBuilder html, int from) {
        if (html == null) return -1;
        Pattern p = Pattern.compile("<input|<select|<textarea|<div");
        Matcher matcher = p.matcher(html);
        if (matcher.find(from)) {
            int start = matcher.start();
            return start;
        } else {
            return -1;
        }


		/*  Code too slow, replaced with regex
		if (html == null) return -1;

		Integer[] index = new Integer[4];
		index[0] = StringBuilderUtils.indexOfIgnoreCase(html, "<input", from);
		index[1] = StringBuilderUtils.indexOfIgnoreCase(html, "<select", from);
		index[2] = StringBuilderUtils.indexOfIgnoreCase(html, "<textarea", from);
                index[3] = StringBuilderUtils.indexOfIgnoreCase(html, "<div", from);

		ArrayList<Integer> list = new ArrayList<Integer>();
		for (int i = 0; i < index.length; i++)
			if (index[i] >= 0) list.add(index[i]);

		int min = list.isEmpty() ? -1 : list.get(0);
		for (int i = 1; i < list.size(); i++)
			min = min > list.get(i) ? list.get(i) : min;

		return min;
		*/
    }

    private String getFieldHeader(StringBuilder html, int fieldIndex) {
        //fieldHeader: <input name=... type=... ... >, <select name=... ...>, etc.
        if (html == null || fieldIndex < 0) return "";
        if (html.charAt(fieldIndex) != '<') return ""; // field header must be "<...>"

        // look for char '>' which is NOT inside quotes ("..." or '...')
        int end = fieldIndex;
        boolean quoteOpen = false, quote2Open = false;
        for (int i = fieldIndex + 1; i < html.length(); i++) {
            char c = html.charAt(i);
            if (c == '"' && !quoteOpen) quote2Open = !quote2Open;
            if (c == '\'' && !quote2Open) quoteOpen = !quoteOpen;
            if (!quoteOpen && !quote2Open && c == '>') {
                end = i + 1;
                break;
            }
        }
        return html.substring(fieldIndex, end);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void saveFieldValue(StringBuilder html, int fieldIndex) {
        String header = getFieldHeader(html, fieldIndex);
        if (StringUtils.isBlank(header)) return;

        String name = EFormUtil.removeQuotes(EFormUtil.getAttribute("name", header));
        String value = EFormUtil.removeQuotes(EFormUtil.getAttribute(VALUE_ATTRIBUTE, header));
        if (StringUtils.isBlank(name)) return;

        if (header.toLowerCase().startsWith("<input ")) {
            String type = EFormUtil.removeQuotes(EFormUtil.getAttribute("type", header));
            if (StringUtils.isBlank(type)) return;

            if (type.equalsIgnoreCase(RADIO_INPUT_TYPE)) {
                String checked = EFormUtil.removeQuotes(EFormUtil.getAttribute(CHECKED_ATTRIBUTE, header));
                if (StringUtils.isBlank(checked) || !checked.equalsIgnoreCase(CHECKED_ATTRIBUTE)) return;
            }
        } else if (header.toLowerCase().startsWith("<select ")) {
            // What a browser submits for the select (the prefill's own calculation, so a dependent database tag
            // binds the submitted value and not the markup's raw spelling) takes the HTML parser: kept by where
            // the select starts, and read only if a database tag needs it (readFieldValues).
            fieldReadings.add(new FieldReading(name.toLowerCase(), null, fieldIndex));
            return;
        } else if (header.toLowerCase().startsWith("<textarea ")) {
            int contentStart = fieldIndex + header.length();
            Matcher endTag = TEXTAREA_END_TAG.matcher(html);
            int fieldEnd = endTag.find(contentStart) ? endTag.start() : html.length();
            value = html.substring(contentStart, fieldEnd).trim();
            if (value.startsWith("\n")) value = value.substring(1); // remove 1st line break, UNIX style
            else if (value.startsWith("\r\n")) value = value.substring(2); // remove 1st line break, WINDOWS style
        }
        name = name.toLowerCase();
        if (!StringUtils.isBlank(value)) fieldReadings.add(new FieldReading(name, value, -1));
    }

    private String getRefFid(String eform_name) {
        if (StringUtils.isBlank(eform_name)) return fid;

        String refFid = EFormUtil.getEFormIdByName(eform_name);
        if (StringUtils.isBlank(refFid)) refFid = fid;
        return refFid;
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    public void setSignatureCode(String contextPath, String userAgent, String demographicNo, String providerId, HttpSession session) {
        StringBuilder html = new StringBuilder(this.formHtml);
        int signatureLoc = StringBuilderUtils.indexOfIgnoreCase(html, signatureMarker, 0);

        if (signatureLoc > -1) {
            String signatureRequestId = DigitalSignatureUtils.issue(session, providerId,
                    io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType.E_FORM, Integer.parseInt(demographicNo));
            String imageUrl = contextPath + "/imageRenderingServlet?source=" + ImageRenderingServlet.Source.signature_preview.name() + "&" + DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY + "=" + signatureRequestId;
            String storedImgUrl = contextPath + "/imageRenderingServlet?source=" + ImageRenderingServlet.Source.signature_stored.name() + "&digitalSignatureId=";
            String browserType = "";
            if (userAgent != null) {
                if (userAgent.toLowerCase().indexOf("ipad") > -1) {
                    browserType = "IPAD";
                } else {
                    browserType = "ALL";
                }
            }

            // Encode dynamic values for safe embedding into JavaScript string literals
            String jsSignatureRequestId = Encode.forJavaScript(signatureRequestId);
            String jsImageUrl = Encode.forJavaScript(imageUrl);
            String jsStoredImgUrl = Encode.forJavaScript(storedImgUrl);
            String jsContextPath = Encode.forJavaScript(contextPath);
            String jsSignatureRequestIdKey = Encode.forJavaScript(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY);
            String jsBrowserType = Encode.forJavaScript(browserType);
            String jsDemographicNo = Encode.forJavaScript(demographicNo);

            String signatureCode = "<script type='text/javascript' src='oscar/library/jquery/jquery-3.7.1.min.js'></script>" +
                    "<script type='text/javascript' src='${oscar_javascript_path}signature.js'></script>" +
                    "<script type='text/javascript'>\n" +
                    "var _signatureRequestId = '" + jsSignatureRequestId + "';\n" +
                    "var _imageUrl = '" + jsImageUrl + "';\n" +
                    "var _storedImgUrl = '" + jsStoredImgUrl + "';\n" +
                    "var _contextPath = '" + jsContextPath + "';\n" +
                    "var _digitalSignatureRequestIdKey = '" + jsSignatureRequestIdKey + "';\n" +
                    "var _browserType = '" + jsBrowserType + "';\n" +
                    "var _demographicNo = '" + jsDemographicNo + "';\n" +
                    "</script>";


            html.replace(signatureLoc, signatureLoc + signatureMarker.length(), signatureCode);
            this.formHtml = html.toString();
        }
    }

    /**
     * For overriding or adding Javascript to every eform
     * Add path to Javascript resource in OSCAR source code.
     */
    public void addHeadJavascript(String javascriptPath) {
        Element script = getDocument().createElement(SCRIPT_TAG);
        script.attr("type", "text/javascript");
        script.attr("src", javascriptPath);
        addHeadElement(script);
    }

    /**
     * Adds javascript files to the end of the body tag.
     * Useful if there is a dependency on previous javascript in the window load
     */
    public void addBodyJavascript(String javascriptPath) {
        Element script = getDocument().createElement(SCRIPT_TAG);
        script.attr("type", "text/javascript");
        script.attr("src", javascriptPath);
        addBodyElement(script);
    }

    /* For overriding or adding CSS to every eform
     * Add path to CSS resource in OSCAR source code.
     */
    public void addCSS(String cssPath, String mediaType) {
        Element link = getDocument().createElement("link");
        link.attr(ConvertToEdoc.ElementAttribute.href.name(), cssPath);
        link.attr(ConvertToEdoc.ElementAttribute.rel.name(), "stylesheet");
        link.attr(ConvertToEdoc.ElementAttribute.media.name(), mediaType);
        link.attr(ConvertToEdoc.ElementAttribute.type.name(), "text/css");
        addHeadElement(link);
    }

    /*
     * Adds use of custom font library such as
     */
    public void addFontLibrary(String fontPath) {
        String stringBuilder = "@font-face { font-family: dejavu; src: url('" + fontPath + "'); }";
        Element style = getDocument().createElement("style");
        style.text(stringBuilder);
        addHeadElement(style);
    }

	private void addHeadElement(Element element) {
		Element headElement = getDocument().head();
		Iterator<Element> iterator = headElement.children().iterator();
        if (iterator.hasNext()) {
            Element beforeElement;

            while (iterator.hasNext()) {
                beforeElement = iterator.next();

                // always after the meta and title tags.
                if (! beforeElement.nameIs("title") && ! beforeElement.nameIs("meta")
                && ! beforeElement.nameIs("style")) {
                    beforeElement.before(element);
                    break;
                } else {
                    headElement.prependChild(element);
                }

            }

        } else {
            headElement.appendChild(element);
        }
	}

    public void addHiddenAttachments(List<String> attachedDocumentIds, List<String> attachedEFormIds, List<String> attachedHRMDocumentIds, List<String> attachedLabIds, List<EctFormData.PatientForm> attachedForms) {
        for (String docId : attachedDocumentIds) {
            addHiddenInputElement("delegate_docNo" + docId, "docNo", "delegateAttachment", docId, null);
        }

        for (String eformId : attachedEFormIds) {
            addHiddenInputElement("delegate_eFormNo" + eformId, "eFormNo", "delegateAttachment", eformId, null);
        }

        for (String hrmId : attachedHRMDocumentIds) {
            addHiddenInputElement("delegate_hrmNo" + hrmId, "hrmNo", "delegateAttachment", hrmId, null);
        }

        for (String labId : attachedLabIds) {
            addHiddenInputElement("delegate_labNo" + labId.replace(":", ""), "labNo", "delegateAttachment", labId, null);
        }

        for (EctFormData.PatientForm form : attachedForms) {
            Map<String, String> additionalProperties = new HashMap<>();
            additionalProperties.put("data-formName", form.getFormName());
            additionalProperties.put("data-formDate", StringUtils.defaultString(form.getEdited()));
            addHiddenInputElement("entry_formNo" + form.getFormId(), null, "delegateOldFormAttachment", null, additionalProperties);
            addHiddenInputElement("delegate_formNo" + form.getFormId(), "formNo", "delegateAttachment", form.getFormId(), null);
        }
    }

    /**
     * Adds a hidden {@code subject} input carrying {@code subject} to the template's first form
     * when that form has no subject control of its own. The floating toolbar copies this field on
     * load and submits it on save; without it, reopening a saved form whose template lacks a
     * subject control silently clears its subject. A template's own control, including an
     * intentionally empty one, is never replaced or duplicated.
     *
     * <p>Callers pass the persisted subject only for a saved instance (loaded by {@code fdid}).
     * For a form loaded from the catalog (a new instance or the admin preview),
     * {@link #getFormSubject()} is the template's catalog description, not a subject anyone chose
     * for this letter, so those callers pass an empty value.</p>
     *
     * @param subject the subject to supply; {@code null} is treated as empty
     */
    public void ensureSubjectInput(String subject) {
        Element form = EFormSelectMarkup.firstLiveForm(getDocument());
        if (form != null && form.selectFirst("[name=subject]") == null) {
            // Jsoup escapes attribute values when serializing; keep the original text here.
            form.appendElement(INPUT_TAG).attr("type", HIDDEN_INPUT_TYPE).attr("name", "subject")
                    .attr(VALUE_ATTRIBUTE, subject == null ? "" : subject);
        }
    }

    public void addHiddenInputElement(String id, String value) {
        addHiddenInputElement(id, null, null, value, null);
    }

    /** Marks the server-added newForm fallback input for the eForm page script. */
    public static final String NEW_FORM_FALLBACK_ATTRIBUTE = "data-carlos-newform-fallback";

    /**
     * Form-level newForm default for the eForm page script, used only when a submission carries no
     * newForm at all. Set where the template already submits newForm by name but has no element
     * with {@code id="newForm"}: the pre-2026.08 code added a {@code true} input there, so a
     * template script that later disables its own control still saved {@code true}.
     */
    public static final String NEW_FORM_DEFAULT_ATTRIBUTE = "data-carlos-newform-default";

    /**
     * Preserve a template's case-sensitive newForm flag and its submitted name.
     *
     * <p>The fallback is added only when the form has no successful control named exactly
     * {@code newForm}; see {@link #hasSubmittableNewFormControl(Element)}. Templates that already
     * submit the flag would otherwise send two conflicting values, and {@code form.newForm} would
     * become a RadioNodeList whose {@code value} no longer reads the template's own flag.
     *
     * <p>An element that merely has {@code id="newForm"} (an unnamed input, a {@code div}, a
     * disabled control) submits nothing, so it does not suppress the fallback. It does keep the
     * id: the fallback is then added by name only, so template scripts that read
     * {@code getElementById("newForm")} still find their own element and the page never carries
     * a duplicate id.
     */
    public void ensureNewFormInput() {
        Element form = EFormSelectMarkup.firstLiveForm(getDocument());
        if (form == null) {
            return;
        }
        if (hasSubmittableNewFormControl(form)) {
            // No second same-named input (form.newForm would become a RadioNodeList); keep the
            // earlier true default as metadata instead, for a submission that ends up with none.
            if (getDocument().getElementById("newForm") == null) {
                form.attr(NEW_FORM_DEFAULT_ATTRIBUTE, "true");
            }
            return;
        }
        // Marked for the eForm page script (eform_floating_toolbar.js), which disables it and, at
        // serialization (formdata), appends its value only when the submission carries no other
        // newForm. Whether the template's own controls contribute can change after load, so this
        // server-side check only decides whether the element is emitted at all.
        Element fallback = form.appendElement(INPUT_TAG).attr("type", HIDDEN_INPUT_TYPE)
                .attr("name", "newForm").attr(VALUE_ATTRIBUTE, "true")
                .attr(NEW_FORM_FALLBACK_ATTRIBUTE, "");
        // getElementById is case-sensitive, matching the browser.
        if (getDocument().getElementById("newForm") == null) {
            fallback.attr("id", "newForm");
        }
    }

    /**
     * True when the form already submits a value named exactly {@code newForm}, i.e. a control it
     * owns (a descendant, or one elsewhere that names it with {@code form=}; a descendant assigned
     * to another form does not count) is successful by that name (HTML forms spec): an input
     * other than the button, reset and image types, a select that would submit at least one
     * option, or a textarea; not disabled (itself or through a disabled ancestor fieldset); and,
     * for a checkbox or radio, checked. Anything else (an {@code <a name>}, a disabled field, an
     * unchecked box, a select with nothing to submit) contributes no parameter, so it must not
     * suppress the fallback.
     *
     * <p>A submit button named {@code newForm} does not count: it submits its value only when it
     * is the submitter, and the toolbar saves through {@code form.submit()}, which has none. The
     * fallback is added beside it; the page script posts it only when the submission has no other
     * {@code newForm}, so every path posts {@code newForm} exactly once.
     */
    private static boolean hasSubmittableNewFormControl(Element form) {
        String controls = "input[name], select[name], textarea[name]";
        Document document = form.ownerDocument();
        Elements candidates = document != null ? document.select(controls) : form.select(controls);
        return candidates.stream()
                .filter(control -> "newForm".equals(control.attr("name")))
                .filter(control -> formOwner(control) == form)
                .filter(control -> !control.is(
                        "input[type=button], input[type=submit], input[type=reset], input[type=image]"))
                .filter(control -> !control.hasAttr("disabled"))
                .filter(control -> !disabledByFieldset(control))
                .filter(control -> !control.is("input[type=checkbox], input[type=radio]")
                        || control.hasAttr(CHECKED_ATTRIBUTE))
                .anyMatch(control -> !"select".equals(control.normalName()) || selectSubmitsValue(control));
    }

    /**
     * The form a control submits with (HTML "reset the form owner"): with a {@code form}
     * attribute, the first element with that id if it is a form, otherwise none (the ancestor is
     * not a fallback); without one, the nearest ancestor form.
     */
    private static Element formOwner(Element control) {
        if (control.hasAttr("form")) {
            Document document = control.ownerDocument();
            Element target = document == null ? null : document.getElementById(control.attr("form"));
            return target != null && "form".equals(target.normalName()) ? target : null;
        }
        return control.closest("form");
    }

    /**
     * A disabled fieldset disables its descendants except those inside its first legend child;
     * every disabled ancestor fieldset is checked, so nested fieldsets work as in the browser.
     */
    private static boolean disabledByFieldset(Element control) {
        for (Element ancestor : control.parents()) {
            if (!ancestor.is("fieldset[disabled]")) {
                continue;
            }
            Element firstLegend = ancestor.children().stream()
                    .filter(child -> "legend".equals(child.normalName()))
                    .findFirst().orElse(null);
            if (firstLegend == null || !control.parents().contains(firstLegend)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a select would submit at least one option: a selected option that is not disabled
     * (an option in a disabled optgroup is disabled). Only a single-line select (no
     * {@code multiple} and a display size of 1: {@code size} absent, invalid or not above 1)
     * keeps just its last explicitly selected option and, when none is selected, defaults to its
     * first enabled option. A multiple or list-box ({@code size > 1}) select submits only options
     * explicitly selected, and an empty select submits nothing.
     */
    private static boolean selectSubmitsValue(Element select) {
        List<Element> options = select.select("option");
        List<Element> selected = options.stream().filter(option -> option.hasAttr("selected")).toList();
        if (select.hasAttr(MULTIPLE_ATTRIBUTE)) {
            return selected.stream().anyMatch(option -> !optionDisabled(option));
        }
        if (!selected.isEmpty()) {
            return !optionDisabled(selected.get(selected.size() - 1));
        }
        return displaySize(select) == 1 && options.stream().anyMatch(option -> !optionDisabled(option));
    }

    /**
     * A non-multiple select's display size, classified as 1 (single-line) or 2 (list box, any
     * size above 1). Follows the HTML rules for parsing non-negative integers: leading
     * whitespace and a "+" are skipped, the leading run of digits is read (leading zeros allowed,
     * trailing text ignored), and a missing, unparsable or zero value means 1. The digits are
     * compared as text, so an arbitrarily long value cannot overflow and still counts as above 1.
     */
    private static int displaySize(Element select) {
        String size = select.attr("size").replaceFirst("^[\\t\\n\\f\\r ]+", "");
        if (size.startsWith("+")) {
            size = size.substring(1);
        }
        int end = 0;
        while (end < size.length() && size.charAt(end) >= '0' && size.charAt(end) <= '9') {
            end++;
        }
        String digits = size.substring(0, end).replaceFirst("^0+", "");
        return digits.isEmpty() || "1".equals(digits) ? 1 : 2;
    }

    private static boolean optionDisabled(Element option) {
        Element parent = option.parent();
        return option.hasAttr("disabled")
                || (parent != null && parent.is("optgroup[disabled]"));
    }

    public void addHiddenInputElement(String id, String name, String className, String value, Map<String, String> additionalProperties) {
        Element input = getDocument().createElement(INPUT_TAG);

        input.attr(ConvertToEdoc.ElementAttribute.type.name(), HIDDEN_INPUT_TYPE);

        if (id != null && !id.isEmpty()) {
            input.attr(ConvertToEdoc.ElementAttribute.id.name(), Encode.forHtmlAttribute(id));
        }

        if (name != null && !name.isEmpty()) {
            input.attr(ConvertToEdoc.ElementAttribute.name.name(), Encode.forHtmlAttribute(name));
        }

        if (value != null && !value.isEmpty()) {
            input.attr(ConvertToEdoc.ElementAttribute.value.name(), Encode.forHtmlAttribute(value));
        }

        if (className != null && !className.isEmpty()) {
            input.attr("class", Encode.forHtmlAttribute(className));
        }

        if (additionalProperties != null) {
            Set<Map.Entry<String, String>> properties = additionalProperties.entrySet();
            for (Map.Entry<String, String> property : properties) {
                input.attr(Encode.forHtmlAttribute(property.getKey()), Encode.forHtmlAttribute(property.getValue()));
            }
        }

        addBodyElement(input);
    }

    private void addBodyElement(Element element) {
        Element bodyElement = getDocument().body();

        // check if this element doesnt pre-exist first
        Element existing = null;
        String elementId = element.id();
        if (elementId != null && !elementId.isEmpty()) {
            existing = bodyElement.getElementById(elementId);
        }
        if (existing != null) {
            existing.remove();
        }
        bodyElement.appendChild(element);
    }

    /**
     * Part 3 of "counter hack for a hack" initialized in Javascript file
     * eform_floating_toolbar.js
     * This method fetches image paths stored in hidden fields and restores them
     * into empty image src values.
     * Empty image src values are the result of using Javascript in the eForm to dynamically
     * set paths for images.
     */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    public void addImagePathPlaceholders(String[] imagePathPlaceholders)
        throws JsonProcessingException, JsonMappingException {
        if (imagePathPlaceholders != null && imagePathPlaceholders.length > 0) {
            Elements imageElements = getDocument().getElementsByTag("img");
            for (String jsonString : imagePathPlaceholders) {
                JsonNode parsedNode = objectMapper.readTree(jsonString);
                if (parsedNode.isObject()) {
                    ObjectNode placeHolder = (ObjectNode) parsedNode;
                    JsonNode idNode = placeHolder.get("id");
                    JsonNode valueNode = placeHolder.get(VALUE_ATTRIBUTE);

                    if (idNode != null && valueNode != null) {
                        String id = idNode.asText();
                        String value = valueNode.asText();

                        if (!id.isEmpty() && !value.isEmpty() && !value.toLowerCase().startsWith("http")) {
                            for (Element imageElement : imageElements) {
                                if (id.equalsIgnoreCase(imageElement.id())) {
                                    imageElement.attr("src", value);
                                    break;
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
