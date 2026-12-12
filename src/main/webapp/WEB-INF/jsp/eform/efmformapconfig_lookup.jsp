<%--

    Copyright (c) 2008-2012 Indivica Inc.

    This software is made available under the terms of the
    GNU General Public License, Version 2, 1991 (GPLv2).
    License details are available via "indivica.ca/gplv2"
    and "gnu.org/licenses/gpl-2.0.html".


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page import="java.util.*, io.github.carlos_emr.carlos.eform.*, io.github.carlos_emr.carlos.eform.data.*, io.github.carlos_emr.carlos.eform.EFormUtil"
%>
<%@ page import="io.github.carlos_emr.carlos.eform.data.DatabaseAP" %>
<%@ page import="io.github.carlos_emr.carlos.eform.data.EForm" %>
<%@ page import="io.github.carlos_emr.carlos.eform.EFormLoader" %>
<%@ page import="io.github.carlos_emr.carlos.eform.ApCacheLookupParameterResolver" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LogSafe" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.ParameterizedSql" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    // Security: require _eform read privilege (consistent with all other eForm endpoints)
    SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", null)) {
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
        return;
    }

    // Validate fid: must be digits to prevent NumberFormatException in EForm constructor.
    // Accepts fid (the add/edit viewer's query string) or efmfid (the save result view's
    // form-action query string, which APCache.js forwards verbatim), or reads the form id and
    // patient from the saved row a reopened form's fdid names; see the resolver.
    String fid = ApCacheLookupParameterResolver.resolveFid(request);
    if (fid == null) {
        // An fdid naming no saved form gets the same refusal as a patient this user may not read
        // (below), so the lookup does not tell which saved-form ids exist (see the resolver).
        if (ApCacheLookupParameterResolver.namesSavedForm(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
        } else {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid fid");
        }
        return;
    }
    // The keys below read chart data for this patient: refuse the lookup, before anything is written,
    // unless this user may open that patient's chart (patient-level _eform read and record access).
    String demographic_no = ApCacheLookupParameterResolver.resolveDemographicNo(request);
    if (!ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, demographic_no)) {
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
        return;
    }
%><input type="hidden" name="oscarAPCacheLookupType" value="<carlos:encode value='<%= request.getParameter("oscarAPCacheLookupType") != null ? request.getParameter("oscarAPCacheLookupType") : "" %>' context="htmlAttribute"/>"/><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%><%
    String[] keys = request.getParameterValues("key");
    if (keys == null) {
        keys = new String[0];
    }
    EFormLoader loader = EFormLoader.getInstance();
    DatabaseAP ap;
    String provider_no = (String) session.getAttribute("user");
    // Load the eForm by its actual fid (from the URL parameter) to get the correct
    // AP configuration. Previously hardcoded to "1" which broke when the RTL eForm
    // had any other fid (e.g., after database re-seeding).
    EForm form = null;
    form = new EForm(fid, demographic_no);
    form.setProviderNo(provider_no);  //needs providers for the action
    String appointmentParam = request.getParameter("appointment");
    if (appointmentParam != null && !appointmentParam.matches("\\d+")) { appointmentParam = null; } // validate numeric to prevent SQL injection
    // appointmentParam is validated numeric above and re-validated before binding
    // into DatabaseAP SQL.
    form.setAppointmentNo(appointmentParam);
//form.setApptProvider(request.getParameter("apptProvider"));
    // Keys that could not be resolved, as opposed to keys that legitimately resolved to nothing.
    // Only the former are reported to the page: a patient with no recorded allergies is data, and
    // flagging that would fire the notice on almost every form and train clinicians to ignore it.
    java.util.List<String> unresolvedKeys = new java.util.ArrayList<String>();
    for (String key : keys) {
        ap = EFormLoader.getAP(key);
        if (ap != null) {
            try {
                String sql = ap.getApSQL();
                String output = ap.getApOutput();
                //replace ${demographic} with demogrpahicNo
                if (sql != null) {
                    ParameterizedSql query = form.parameterizeAllFields(sql);

                    ArrayList<String> names = DatabaseAP.parserGetNames(output); //a list of ${apName} --> apName
                    // getValuesOrNull, not getValues: the latter reports a failed or blocked query
                    // as an empty list, indistinguishable from a healthy query over a patient with
                    // no matching data. Read as "no data" it blanked the field silently, which is
                    // exactly the case this notice exists to surface.
                    ArrayList<String> values = EFormUtil.getValuesOrNull(names, query, demographic_no == null ? null : Integer.valueOf(demographic_no));
                    if (values == null) {
                        io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error(
                                "AP config lookup query failed for key=" + LogSafe.sanitize(key) + " fid=" + fid);
                        unresolvedKeys.add(key);
                        output = "";
                    } else if (names.isEmpty()) {
                        // Constant output: nothing to substitute and no row required, so `output`
                        // already holds the final literal and is deliberately left untouched.
                        // Ordered before the empty test below, which would otherwise blank it.
                    } else if (values.isEmpty()) {
                        // Genuinely no rows. An empty field is the correct rendering of that.
                        output = "";
                    } else if (values.size() != names.size()) {
                        io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error(
                                "AP config lookup returned an unusable result for key=" + LogSafe.sanitize(key)
                                        + " fid=" + fid + ": output declares " + names.size()
                                        + " names but the query returned " + values.size() + " values");
                        unresolvedKeys.add(key);
                        output = "";
                    } else {
                        ArrayList<String> encodedValues = new ArrayList<String>(values.size());
                        for (String value : values) {
                            encodedValues.add(SafeEncode.forHtml(value));
                        }
                        output = DatabaseAP.renderOutput(output, names, encodedValues);
                    }
                }
%><input type="hidden" name="<carlos:encode value='<%= key %>' context="htmlAttribute"/>" value="<carlos:encode value='<%= output %>' context="htmlAttribute"/>"/><%
} catch (io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException review) {
    unresolvedKeys.add(key);
%><input type="hidden" name="<carlos:encode value='<%= key %>' context="htmlAttribute"/>" value="Prevention timing requires review"/><%
} catch (Exception e) {
    io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error("AP config lookup failed for key=" + LogSafe.sanitize(key) + " fid=" + fid, e);
    unresolvedKeys.add(key);
%><input type="hidden" name="<carlos:encode value='<%= key %>' context="htmlAttribute"/>" value=""/><%
    }
} else {
    // A key the form asks for that apconfig.xml does not define. Previously the only branch here
    // with no log at all, so a misconfigured form blanked a clinical field with no trace anywhere.
    io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error(
            "AP config lookup requested an unconfigured key=" + LogSafe.sanitize(key) + " fid=" + fid);
    unresolvedKeys.add(key);
%><input type="hidden" name="<carlos:encode value='<%= key %>' context="htmlAttribute"/>" value=""/><%
        }
    }
    // Reserved name, read and skipped by APCache.js the same way oscarAPCacheLookupType is.
    if (!unresolvedKeys.isEmpty()) {
%><input type="hidden" name="oscarAPCacheLookupFailures" value="<carlos:encode value='<%= String.join(",", unresolvedKeys) %>' context="htmlAttribute"/>"/><%
    }
%>
