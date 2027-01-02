/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.gate;

import java.net.MalformedURLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;

import jakarta.servlet.ServletContext;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Resolves legacy form JSP paths to the addresses of the forms and to the
 * files below WEB-INF.
 *
 * @since 2026-04-15
 */
public final class FormViewRoutes {

    static final String FORM_ACTION_PREFIX = "form/";
    private static final String PUBLIC_FORM_PREFIX = "/form/";
    private static final String BPMH_ACTION_PATH = "/formBPMH";
    private static final String INTERNAL_FORM_PREFIX = "/WEB-INF/jsp/form/";
    private static final Pattern SAFE_RELATIVE_VIEW_PATTERN =
            Pattern.compile("[A-Za-z0-9_/-]+");
    private static final Pattern SAFE_FORM_LINK_PATTERN =
            Pattern.compile("[A-Za-z0-9_-]+\\.(?:jsp|html)");
    private static final Set<String> ALLOWED_WILDCARD_FORM_VIEWS =
            Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
                    "formcounsellorassessment",
                    "formDischargeSummary",
                    "formDischargeSummaryPrint",
                    "formreceptionassessment",
                    "formselect"
            )));
    private static final SortedSet<String> RETIRED_ORIGINAL_FORM_VIEWS =
            Collections.unmodifiableSortedSet(new TreeSet<>(Arrays.asList(
                    "addRhInjection",
                    "BCAR2020",
                    "chf",
                    "createpdf",
                    "demographicMeasurementModal",
                    "form2minwalk",
                    "formadfv2",
                    "formalpha",
                    "formannual",
                    "formannualfemale",
                    "formannualfemaleprint",
                    "formannualfemaleV2",
                    "formannualmale",
                    "formannualmaleV2",
                    "formannualV2",
                    "formbcar",
                    "formbcar2007",
                    "formbcar2007pg1",
                    "formbcar2007pg2",
                    "formbcar2007pg3",
                    "formbcar2012",
                    "formbcar2012pg1",
                    "formbcar2012pg2",
                    "formbcar2012pg3",
                    "formBCAR2020Attachments",
                    "formBCAR2020pg1",
                    "formBCAR2020pg2",
                    "formBCAR2020pg3",
                    "formBCAR2020pg4",
                    "formBCAR2020pg5",
                    "formbcarpg1",
                    "formbcarpg1namepopup",
                    "formbcarpg2",
                    "formbcarpg3",
                    "formbcbirthsummo",
                    "formbcbirthsummo2008",
                    "formbcclientchartchecklist",
                    "formbchp",
                    "formbchppg1",
                    "formbchppg2",
                    "formbcinr",
                    "formbcnewborn",
                    "formBCNewBorn2008",
                    "formBCNewBorn2008pg1",
                    "formBCNewBorn2008pg2",
                    "formBCNewBorn2008pg3",
                    "formbcnewbornpg1",
                    "formbcnewbornpg2",
                    "formbcnewbornpg3",
                    "formcaregiver",
                    "formCESD",
                    "formchf",
                    "formConsultant",
                    "formcostquestionnaire",
                    "formCounseling",
                    "formfalls",
                    "formgripstrength",
                    "formGrowth0_36",
                    "formGrowth0_36Print",
                    "formGrowthChart",
                    "formGrowthChartPrint",
                    "formhomefalls",
                    "formimmunallergy",
                    "formintakeinfo",
                    "formInternetAccess",
                    "formInvoice",
                    "formlabreq",
                    "formlabreq07",
                    "formlabreq10",
                    "formlatelifedisabilityvisualAid1",
                    "formlatelifedisabilityvisualAid2",
                    "formlatelifeFDIdisability",
                    "formlatelifeFDIfunction",
                    "formlatelifefunctionvisualAid1",
                    "formlatelifefunctionvisualAid2",
                    "formmentalhealth",
                    "formMentalHealthForm1",
                    "formMentalHealthForm14",
                    "formMentalHealthForm42",
                    "formmhassessment",
                    "formmhassessmentprint",
                    "formmhoutcome",
                    "formmhoutcomeprint",
                    "formmhreferral",
                    "formmhreferralprint",
                    "formmmse",
                    "formpalliativecare",
                    "formperimenopausal",
                    "formPositionHazard",
                    "formRhImmuneGlobulin",
                    "formrourke",
                    "formrourke1",
                    "formrourke2",
                    "formrourke2006",
                    "formRourke2006intro",
                    "formrourke2006p1",
                    "formrourke2006p2",
                    "formrourke2006p3",
                    "formrourke2006p4",
                    "formrourke2009complete",
                    "formrourke2009p1",
                    "formrourke2009p2",
                    "formrourke2009p3",
                    "formrourke2009p4",
                    "formrourke2017complete",
                    "formrourke2017p1",
                    "formrourke2017p2",
                    "formrourke2017p3",
                    "formrourke2017p4",
                    "formrourke2020complete",
                    "formRourke2020p1",
                    "formRourke2020p2",
                    "formRourke2020p3",
                    "formRourke2020p4",
                    "formrourke3",
                    "formrourkep1",
                    "formrourkep2",
                    "formrourkep3",
                    "formSatisfactionScale",
                    "formselfadministered",
                    "formSelfAssessment",
                    "formselfefficacy",
                    "formselfmanagement",
                    "formSF36",
                    "formSF36caregiver",
                    "formtreatmentpref",
                    "formVTForm",
                    "graphHeadCirc",
                    "graphLengthWeight",
                    "RhInjectionDisplay",
                    "SetupForm"
            )));
    private static final Set<String> RETIRED_SAVE_ACTIONS = Set.of(
            "BCAR2020Save",
            "BCAR2020SaveAndExit",
            "BCAR2020Print",
            "RHPrevention",
            "AddRHWorkFlow",
            "SubmitForm",
            "SubmitFormAndExit",
            "SaveFormAndPrint",
            "AutosaveForm",
            "createpdf"
    );

    private FormViewRoutes() {
    }

    /**
     * Resolves a kept wildcard view name to its internal JSP view name if present in the servlet context.
     *
     * @param view        String the relative view name beneath {@code /form/}
     * @param application ServletContext used to verify the JSP resource exists
     * @return String the name of the page of this form, or {@code null} if CARLOS has none
     */
    static String pageOf(String view, ServletContext application) {
        // The name is taken from the list, never from the address that somebody asked for.
        String page = ALLOWED_WILDCARD_FORM_VIEWS.stream().filter(known -> known.equals(view)).findFirst()
                .map(known -> FORM_ACTION_PREFIX + known).orElse(null);
        try {
            return page == null || application.getResource("/WEB-INF/jsp/" + page + ".jsp") == null ? null : page;
        } catch (MalformedURLException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * Whether a POST target beneath {@code /form/} is a retired legacy save, workflow, or print action.
     *
     * @param view String the relative action name beneath {@code /form/}
     * @return boolean {@code true} if the action belongs to the retired save/print endpoints
     */
    static boolean isRetiredSaveAction(String view) {
        return view != null && RETIRED_SAVE_ACTIONS.contains(view);
    }

    /**
     * Whether an extensionless action path belongs to a retired legacy form route.
     *
     * @param path String the application-relative path without extension
     * @return boolean {@code true} for {@code /formBPMH} or {@code /form/<retiredView>}
     */
    public static boolean isRetiredActionPath(String path) {
        if (BPMH_ACTION_PATH.equals(path)) {
            return true;
        }
        if (path == null || !path.startsWith(PUBLIC_FORM_PREFIX)) {
            return false;
        }
        return RETIRED_ORIGINAL_FORM_VIEWS.contains(path.substring(PUBLIC_FORM_PREFIX.length()));
    }

    /**
     * Whether CARLOS once had its own page at this address, also when that page was removed after an installed form
     * replaced it or the legacy form was retired. Such an address gets an explanation instead of "not found".
     *
     * @param actionName String the action name prefixed with {@code form/}
     * @return boolean {@code true} if the action is a kept or retired original form view
     */
    public static boolean isOriginalView(String actionName) {
        if (actionName == null || !actionName.startsWith(FORM_ACTION_PREFIX)) {
            return false;
        }
        String suffix = actionName.substring(FORM_ACTION_PREFIX.length());
        return ALLOWED_WILDCARD_FORM_VIEWS.contains(suffix) || RETIRED_ORIGINAL_FORM_VIEWS.contains(suffix);
    }

    /**
     * Converts a legacy public form JSP/HTML path into the address of a still-built-in form.
     * Retired legacy form paths return {@code null}.
     *
     * @param legacyPath String the legacy public path, optionally with leading {@code ../} and query string
     * @return String the resolved application-relative route, or {@code null} when retired or disallowed
     */
    public static String resolveActionPath(String legacyPath) {
        if (legacyPath == null || legacyPath.isBlank()) {
            return null;
        }

        String trimmed = legacyPath.trim();
        if (trimmed.startsWith("../")) {
            trimmed = "/" + trimmed.substring(3);
        }
        if (!trimmed.startsWith("/")) {
            trimmed = "/" + trimmed;
        }

        int queryIndex = trimmed.indexOf('?');
        String pathOnly = queryIndex >= 0 ? trimmed.substring(0, queryIndex) : trimmed;
        String query = queryIndex >= 0 ? trimmed.substring(queryIndex) : "";

        if ("/form/formXmlUpload.jsp".equals(pathOnly)) {
            return "/form/formXmlUpload" + query;
        }
        if ("/form/forwardshortcutname.jsp".equals(pathOnly)) {
            return "/form/forwardshortcutname" + query;
        }
        if ("/form/forwardname.jsp".equals(pathOnly)) {
            return "/form/forwardname" + query;
        }
        // The BC seed registers BC-WCB as "../billing/CA/BC/viewformwcb.do?demographic_no=" the same way.
        if ("/billing/CA/BC/viewformwcb.do".equals(pathOnly)) {
            return "/billing/CA/BC/viewformwcb" + query;
        }
        if (!pathOnly.startsWith(PUBLIC_FORM_PREFIX)) {
            return null;
        }
        if (!(pathOnly.endsWith(".jsp") || pathOnly.endsWith(".html"))) {
            return null;
        }

        String relativePath = pathOnly.substring(PUBLIC_FORM_PREFIX.length());
        int extensionIndex = relativePath.lastIndexOf('.');
        String viewName = relativePath.substring(0, extensionIndex);
        if (!isSafeRelativeView(viewName)
                || !ALLOWED_WILDCARD_FORM_VIEWS.contains(viewName)) {
            return null;
        }
        return PUBLIC_FORM_PREFIX + viewName + query;
    }

    /**
     * Converts a retired legacy public form JSP/HTML/action path into its extensionless MVC route
     * so callers (such as the chart form dropdown) send clinicians to the audited {@code RemovedForms}
     * explanation instead of a raw 404 on a deleted {@code .jsp} or {@code .do} URL.
     *
     * @param legacyPath String the legacy public path, optionally with leading {@code ../} and query string
     * @return String the retired action route with its original query string, or {@code null} when not retired
     */
    public static String resolveRetiredActionPath(String legacyPath) {
        if (legacyPath == null || legacyPath.isBlank()) {
            return null;
        }
        String trimmed = legacyPath.trim();
        if (trimmed.startsWith("../")) {
            trimmed = "/" + trimmed.substring(3);
        }
        if (!trimmed.startsWith("/")) {
            trimmed = "/" + trimmed;
        }
        int queryIndex = trimmed.indexOf('?');
        String pathOnly = queryIndex >= 0 ? trimmed.substring(0, queryIndex) : trimmed;
        String query = queryIndex >= 0 ? trimmed.substring(queryIndex) : "";
        if ("/formBPMH.do".equals(pathOnly) || BPMH_ACTION_PATH.equals(pathOnly)) {
            return BPMH_ACTION_PATH + query;
        }
        if (!pathOnly.startsWith(PUBLIC_FORM_PREFIX)) {
            return null;
        }
        String relativePath = pathOnly.substring(PUBLIC_FORM_PREFIX.length());
        int extensionIndex = relativePath.lastIndexOf('.');
        String viewName = extensionIndex >= 0 ? relativePath.substring(0, extensionIndex) : relativePath;
        if (extensionIndex >= 0) {
            String ext = relativePath.substring(extensionIndex);
            if (!".jsp".equals(ext) && !".html".equals(ext) && !".do".equals(ext)) {
                return null;
            }
        }
        if (!isSafeRelativeView(viewName) || !RETIRED_ORIGINAL_FORM_VIEWS.contains(viewName)) {
            return null;
        }
        return PUBLIC_FORM_PREFIX + viewName + query;
    }

    /**
     * Validates the hidden {@code form_link} value and returns its internal
     * WEB-INF target for both kept and retired original form views so retired
     * links can be explained rather than rejected as malformed.
     *
     * @param formLink String the submitted {@code form_link} parameter value
     * @return String the validated internal {@code /WEB-INF/jsp/form/...} path, or {@code null} if invalid
     */
    public static String resolveInternalViewFromFormLink(String formLink) {
        if (formLink != null
                && (ALLOWED_WILDCARD_FORM_VIEWS.contains(formLink)
                        || RETIRED_ORIGINAL_FORM_VIEWS.contains(formLink))) {
            formLink += ".jsp";
        }
        if (formLink == null || !SAFE_FORM_LINK_PATTERN.matcher(formLink).matches()) {
            return null;
        }
        // The pattern already limits form_link to one file name directly under the
        // form folder, so this never throws. Callers forward to the result, and
        // validatePathComponent is the sanitizer static analysis recognizes for a
        // single request-supplied path segment.
        return INTERNAL_FORM_PREFIX + PathValidationUtils.validatePathComponent(formLink, "form_link");
    }

    static boolean isAllowedWildcardFormView(String relativeView) {
        return relativeView != null && ALLOWED_WILDCARD_FORM_VIEWS.contains(relativeView);
    }

    private static boolean isSafeRelativeView(String relativeView) {
        return relativeView != null
                && !relativeView.isBlank()
                && !relativeView.contains("..")
                && !relativeView.startsWith("/")
                && !relativeView.endsWith("/")
                && SAFE_RELATIVE_VIEW_PATTERN.matcher(relativeView).matches();
    }
}
