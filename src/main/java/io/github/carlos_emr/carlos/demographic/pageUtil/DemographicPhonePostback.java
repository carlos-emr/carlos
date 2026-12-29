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
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.jsp.JspException;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.SimpleTagSupport;
import org.owasp.csrfguard.CsrfGuard;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.jsoup.parser.Parser;

/** Restores the submitted controls in the authorized patient editor's own rendered HTML.
 * Source positions keep the surrounding legacy page, scripts and other forms byte-for-byte intact. */
public final class DemographicPhonePostback extends SimpleTagSupport {
    private record Edit(int start, int end, String html) {}
    private static final Map<String, String> PREFERRED_NUMBERS = Map.of(
            "homePreferred", "phone", "workPreferred", "phone2", "cellPreferred", "demo_cell");
    private static final Set<String> FIXED = Set.of("demographic_no", "homePhoneBinding",
            FormSubmissionGuard.PARAMETER, DemographicEditVersion.PARAMETER, "dboperation");
    // These hidden parts are the submitted backing values for the patient editors' date controls.
    private static final Pattern EDITABLE_DATE_PART = Pattern.compile(
            "(year|month|date)_of_birth|(roster_date|date_joined|end_date|eff_date|hc_renew_date)_(year|month|date)");
    /** Lists that a script fills, or replays from data-phone-postback, after the page has loaded. */
    private static final Set<String> SCRIPTED_LISTS = Set.of("province", "residentialProvince",
            "country", "residentialCountry", "fNationCom", "paper_chart_archived");
    private static final Pattern DISPLAY = Pattern.compile("(?i)(?:^|;)\\s*display\\s*:[^;]*;?");
    /**
     * Only a server-selected patient JSP supplies the page markup. The tag takes no body,
     * path or HTML attribute from its caller. Submitted fields are restored at their controls.
     */
    @Override
    @SuppressWarnings("unchecked")
    public void doTag() throws JspException, IOException {
        PageContext page = (PageContext) getJspContext();
        HttpServletRequest request = (HttpServletRequest) page.getRequest();
        boolean edit = Boolean.TRUE.equals(request.getAttribute("patientPhoneEdit"));
        String html;
        var editor = page.pushBody();
        try {
            page.include(edit ? "/WEB-INF/jsp/demographic/edit.jsp" : "/WEB-INF/jsp/demographic/add.jsp", false);
            html = editor.getString();
        } catch (ServletException ex) {
            throw new JspException("Could not render the patient editor", ex);
        } finally {
            page.popBody();
        }
        var messages = (Map<String, String>) request.getAttribute("phoneMessagesByInput");
        page.getOut().write(restore(html, request, edit ? "updatedelete" : "adddemographic", // nosemgrep: java.jsp.jsp-jspwriter-xss-taint.jsp-jspwriter-xss-taint -- fixed server-rendered form; jsoup serializes attributes and SafeEncode encodes text
                CsrfGuard.getInstance().getTokenName(), messages));
    }

    // Only an active type rendered with its own radio group may carry a clear
    // request through a phone refusal. Never copy arbitrary hidden fields.
    private static boolean isConsentClear(FormElement form, Element control, String name, String[] values) {
        if (!name.startsWith("deleteConsent_") || !name.equals(control.id())
                || values.length != 1 || !"1".equals(values[0])) return false;
        String type = name.substring("deleteConsent_".length());
        return !type.isBlank() && form.elements().stream().anyMatch(input ->
                type.equals(input.attr("name")) && "radio".equalsIgnoreCase(input.attr("type"))
                        && input.closest("[disabled]") == null);
    }

    static String restore(String html, HttpServletRequest request, String formId, String csrfName,
                                 Map<String, String> errors) {
        var doc = Jsoup.parse(html, "", Parser.htmlParser().setTrackPosition(true));
        if (!(doc.getElementById(formId) instanceof FormElement form)) {
            throw new IllegalStateException("Missing patient editor on refusal");
        }
        List<Edit> edits = new ArrayList<>();
        boolean hasPreference = PREFERRED_NUMBERS.keySet().stream().anyMatch(key -> request.getParameter(key) != null);
        boolean preferenceErrorShown = false;
        for (Element control : form.elements()) {
            String name = control.attr("name");
            if (name.isEmpty() || name.equals(csrfName) || FIXED.contains(name)
                    || control.hasAttr("readonly") || control.closest("[disabled]") != null) continue;
            String[] values = request.getParameterValues(name);
            if (control.normalName().equals("select")) {
                if (values != null || control.hasAttr("multiple")) {
                    // The ISO lists are populated asynchronously. Keep an explicit blank
                    // distinct from an absent control so the configured default stays cleared.
                    if (values != null && values.length > 0 && SCRIPTED_LISTS.contains(name)) {
                        // Replaying an unchanged Yes would replace the original archive program
                        // with the current user's program when record-actions.js runs.
                        if ("paper_chart_archived".equals(name) && "YES".equals(values[0])
                                && control.selectFirst("option[value=YES][selected]") != null) continue;
                        control.attr("data-phone-postback", values[0]);
                        replaceOpening(edits, control, "");
                    }
                    List<String> selected = values == null ? List.of() : Arrays.asList(values);
                    for (Element option : control.select("option")) {
                        if (option.closest("[disabled]") != null) continue;
                        String value = option.hasAttr("value") ? option.val() : option.text();
                        option.attr("selected", selected.contains(value));
                        replaceOpening(edits, option, "");
                    }
                    if (!SCRIPTED_LISTS.contains(name)) keepAddedChoices(edits, control, selected);
                }
                continue;
            }
            String message = errors.get(name);
            String numberInput = PREFERRED_NUMBERS.get(name);
            if (numberInput != null) {
                // A partial or older form omitted the preference controls. Absence in that case
                // is not an explicit uncheck of the current preference.
                if (!hasPreference && (request.getParameter("phonePreferenceControls") == null
                        || request.getParameter(numberInput) == null)) continue;
                if (message == null && values != null) {
                    message = errors.get(DemographicPhoneForm.PREFERENCE);
                    preferenceErrorShown |= message != null;
                }
            }
            if (control.normalName().equals("textarea") && values != null) {
                // In jsoup the textarea end range spans the whole RCDATA element.
                edits.add(new Edit(control.sourceRange().endPos(), control.endSourceRange().endPos(),
                        SafeEncode.forHtmlContent(values[0]) + "</textarea>"));
            } else if (control.normalName().equals("input")) {
                switch (control.attr("type").toLowerCase(java.util.Locale.ROOT)) {
                    case "radio", "checkbox" -> control.attr("checked", values != null
                            && Arrays.asList(values).contains(control.hasAttr("value") ? control.val() : "on"));
                    case "submit", "button", "reset", "image", "file", "password" -> { continue; }
                    default -> {
                        if (values == null || (control.attr("type").equalsIgnoreCase("hidden")
                                && !EDITABLE_DATE_PART.matcher(name).matches()
                                && !isConsentClear(form, control, name, values))) continue;
                        control.val(values[0]);
                    }
                }
                String error = "";
                if (message != null) {
                    String id = "patient-phone-postback-" + control.sourceRange().startPos();
                    String described = control.attr("aria-describedby");
                    control.attr("aria-describedby", described.isBlank() ? id : described + " " + id);
                    control.attr("data-carlos-phone-server-error", id);
                    control.attr("aria-invalid", "true");
                    error = "<span id=\"" + id + "\" role=\"alert\" class=\"text-danger\">"
                            + SafeEncode.forHtmlContent(message) + "</span>";
                }
                replaceOpening(edits, control, error);
            }
        }
        // A typed star selects a preference even when the browser script did not tick its box.
        String preferenceError = errors.get(DemographicPhoneForm.PREFERENCE);
        if (preferenceError != null && !preferenceErrorShown) {
            int position = form.sourceRange().endPos();
            edits.add(new Edit(position, position, "<div role=\"alert\" class=\"text-danger\">"
                    + SafeEncode.forHtmlContent(preferenceError) + "</div>"));
        }
        if ("updatedelete".equals(formId)) {
            Map.of("editDemographic", "table", "viewDemographics2", "none", "updateButton", "block",
                    "editBtn", "none", "closeBtn", "inline", "swipeButton", "block").forEach((id, display) -> {
                Element element = doc.getElementById(id);
                if (element != null) {
                    element.attr("style", DISPLAY.matcher(element.attr("style")).replaceAll("") + ";display:" + display);
                    replaceOpening(edits, element, "");
                }
            });
        }
        StringBuilder restored = new StringBuilder(html);
        edits.sort(Comparator.comparingInt(Edit::start).reversed());
        for (Edit edit : edits) restored.replace(edit.start(), edit.end(), edit.html());
        return restored.toString();
    }

    /** A status typed at the Add New button is an option of the user's page only, not yet of the server's list. */
    private static void keepAddedChoices(List<Edit> edits, Element select, List<String> submitted) {
        List<String> offered = select.select("option").stream()
                .map(option -> option.hasAttr("value") ? option.val() : option.text()).toList();
        StringBuilder added = new StringBuilder();
        for (String value : submitted) {
            if (!value.isBlank() && !offered.contains(value)) {
                added.append("<option value=\"").append(SafeEncode.forHtmlAttribute(value)).append("\" selected>")
                        .append(SafeEncode.forHtmlContent(value)).append("</option>");
            }
        }
        var opening = select.sourceRange();
        if (!added.isEmpty() && opening.isTracked()) {
            edits.add(new Edit(opening.endPos(), opening.endPos(), added.toString()));
        }
    }

    private static void replaceOpening(List<Edit> edits, Element element, String afterOpening) {
        var location = element.sourceRange();
        if (!location.isTracked()) return;
        // A shallow element contains only its opening tag and, for a container, its closing tag.
        String tag = element.shallowClone().outerHtml();
        if (!element.tag().isEmpty()) tag = tag.substring(0, tag.lastIndexOf("</"));
        edits.add(new Edit(location.startPos(), location.endPos(), tag + afterOpening));
    }
}
