<%--

    Copyright (c) 2024-2026. CARLOS EMR Project. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    Maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    Modifications by CARLOS Contributors, 2026.

--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.managers.FormsManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.EFormDataDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.EFormData" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.EDoc" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.EDocUtil" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.data.AttachmentLabResultData" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.data.EctFormData" %>
<%@ page import="io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable" %>
<%@ page import="io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil" %>
<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType" %>
<%@ page import="java.util.ArrayList" %>
<%@ page import="java.util.Arrays" %>
<%@ page import="java.util.Collections" %>
<%@ page import="java.util.HashMap" %>
<%@ page import="java.util.HashSet" %>
<%@ page import="java.util.List" %>
<%@ page import="java.util.Map" %>
<%@ page import="java.util.Set" %>
<%@ page contentType="text/html; charset=UTF-8" %>
<%!
    private String buildDomId(String prefix, String... parts) {
        StringBuilder builder = new StringBuilder(prefix);
        for (String part : parts) {
            if (part == null || part.isEmpty()) {
                continue;
            }
            builder.append('-');
            for (int i = 0; i < part.length(); i++) {
                char ch = part.charAt(i);
                builder.append(Character.isLetterOrDigit(ch) || ch == '-' || ch == '_' || ch == ':' || ch == '.' ? ch : '_');
            }
        }
        return builder.toString();
    }
%>
<%
    SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    if (!securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", null)) {
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
        return;
    }

    String demoNo = request.getParameter("demo");
    String requestId = request.getParameter("requestId");
    if (!StringUtils.isInteger(demoNo)) {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic number");
        return;
    }

    Integer demographicNo = Integer.valueOf(demoNo);
    Integer fdid = StringUtils.isInteger(requestId) ? Integer.valueOf(requestId) : null;
    if (demographicNo <= 0 || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)
            || !securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", demographicNo)) {
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
        return;
    }
    if (fdid == null || fdid <= 0) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        out.print("Save the letter before attaching chart documents.");
        return;
    }
    EFormData owner = SpringUtils.getBean(EFormDataDao.class).find(fdid.intValue());
    if (owner == null || !demographicNo.equals(owner.getDemographicId())) {
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
        return;
    }

    DocumentAttachmentManager attachmentManager = SpringUtils.getBean(DocumentAttachmentManager.class);
    FormsManager formsManager = SpringUtils.getBean(FormsManager.class);

    List<EDoc> allDocuments = securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)
            ? EDocUtil.listDocs(loggedInInfo, "demographic", demoNo, null, EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE)
            : new ArrayList<>();
    ArrayList<HashMap<String, ? extends Object>> allHRMDocuments = securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)
            ? HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, demoNo, true)
            : new ArrayList<>();
    boolean canReadLabs = securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)
            && securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", demographicNo);
    List<AttachmentLabResultData> allLabsSortedByVersions = canReadLabs
            ? attachmentManager.getAllLabsSortedByVersions(loggedInInfo, demoNo)
            : new ArrayList<>();
    boolean canReadForms = securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", null);
    List<EctFormData.PatientForm> allForms = new ArrayList<>();
    List<EctFormData.PatientForm> allFormVersions = new ArrayList<>();
    String formsUnavailableWarning = null;
    if (canReadForms) {
        try {
            List<EctFormData.PatientForm> loadedForms = formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, demographicNo, false, true);
            if (loadedForms != null) {
                for (EctFormData.PatientForm form : loadedForms) {
                    if (form.problem != null) {
                        if (formsUnavailableWarning == null) formsUnavailableWarning = form.problem;
                        continue;
                    }
                    allForms.add(form);
                }
            }
            List<EctFormData.PatientForm> loadedVersions = formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, demographicNo, true, true);
            if (loadedVersions != null) {
                for (EctFormData.PatientForm form : loadedVersions) {
                    if (form.problem != null) {
                        if (formsUnavailableWarning == null) formsUnavailableWarning = form.problem;
                        continue;
                    }
                    allFormVersions.add(form);
                }
            }
        } catch (HistoryUnavailable unavailable) {
            MiscUtils.getLogger().warn("Encounter forms unavailable for eForm attachment picker (state={})", unavailable.problem().state());
            formsUnavailableWarning = unavailable.problem().clinical();
        }
    }
    List<EFormData> allEForms = securityInfoManager.hasPrivilege(loggedInInfo, "_eform", "r", null)
            ? (fdid != null ? attachmentManager.getAllEFormsExpectFdid(loggedInInfo, demographicNo, fdid) : io.github.carlos_emr.carlos.eform.EFormUtil.listPatientEformsCurrent(demographicNo, true))
            : new ArrayList<>();

    Set<String> attachedDocIds = fdid != null ? new HashSet<>(attachmentManager.getEFormAttachments(loggedInInfo, fdid, DocumentType.DOC, demographicNo)) : Collections.emptySet();
    Set<String> attachedLabIds = canReadLabs && fdid != null && fdid > 0
            ? new HashSet<>(attachmentManager.getEFormAttachments(loggedInInfo, fdid, DocumentType.LAB, demographicNo))
            : Collections.emptySet();
    Set<String> offeredLabIds = new HashSet<>();
    for (AttachmentLabResultData lab : allLabsSortedByVersions) {
        offeredLabIds.add(lab.getLabType() + ":" + lab.getSegmentID());
        for (String versionId : lab.getLabVersionIds().keySet()) offeredLabIds.add(lab.getLabType() + ":" + versionId);
    }
    Set<String> unavailableLabIds = new HashSet<>(attachedLabIds);
    unavailableLabIds.removeAll(offeredLabIds);
    pageContext.setAttribute("unavailableLabIds", unavailableLabIds);
    pageContext.setAttribute("shownLabIds", attachedLabIds);
    pageContext.setAttribute("attachmentLocale", LocaleUtils.resolveBundleLocale(request));
    Set<String> attachedHrmIds = fdid != null ? new HashSet<>(attachmentManager.getEFormAttachments(loggedInInfo, fdid, DocumentType.HRM, demographicNo)) : Collections.emptySet();
    Set<String> attachedEFormIds = fdid != null ? new HashSet<>(attachmentManager.getEFormAttachments(loggedInInfo, fdid, DocumentType.EFORM, demographicNo)) : Collections.emptySet();
    Set<String> attachedFormIds = new HashSet<>();
    Set<String> currentFormIds = new HashSet<>();
    List<EctFormData.PatientForm> attachedOlderForms = new ArrayList<>();
    Map<String, EctFormData.PatientForm> allFormVersionsById = new HashMap<>();
    for (EctFormData.PatientForm form : allForms) {
        currentFormIds.add(form.getFormId());
    }
    for (EctFormData.PatientForm form : allFormVersions) {
        allFormVersionsById.put(form.getFormId(), form);
    }
    if (fdid != null) {
        try {
            for (EctFormData.PatientForm form : attachmentManager.getFormsAttachedToEForms(loggedInInfo, fdid, DocumentType.FORM, demographicNo)) {
                String attachedFormId = form.getFormId();
                attachedFormIds.add(attachedFormId);
                if (!currentFormIds.contains(attachedFormId)) {
                    EctFormData.PatientForm attachedOlderForm = allFormVersionsById.get(attachedFormId);
                    if (attachedOlderForm != null) {
                        attachedOlderForms.add(attachedOlderForm);
                    }
                }
            }
        } catch (HistoryUnavailable unavailable) {
            MiscUtils.getLogger().warn("Attached encounter forms unavailable for eForm attachment picker (state={})", unavailable.problem().state());
            if (formsUnavailableWarning == null) formsUnavailableWarning = unavailable.problem().clinical();
        }
    }
    pageContext.setAttribute("formsUnavailableWarning", formsUnavailableWarning);
%>
<fmt:setLocale value="${attachmentLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title>Attach Files to Letter</title>
    <script defer src="../eform/attachEform.js"></script>
    <style>
        body { font-family: Helvetica, Arial, sans-serif; font-size: 12px; margin: 10px; }
        h3 { margin: 0 0 8px; }
        h4 { margin: 12px 0 4px; }
        .section { margin-bottom: 12px; }
        .list { border: 1px solid #ccc; max-height: 180px; overflow-y: auto; padding: 6px; }
        .item { padding: 2px 0; }
        .muted { color: #666; }
        .actions { margin-top: 12px; text-align: center; }
        .btn { padding: 4px 12px; margin: 0 4px; cursor: pointer; }
        .doc { color: blue; }
        .lab { color: #cc0099; }
        .hrm { color: red; }
        .eform { color: green; }
        .form { color: #8a5b00; }
        .alert-warning { background: #fff3cd; border: 1px solid #ffeeba; color: #856404; padding: 6px 8px; margin-bottom: 6px; border-radius: 3px; }
    </style>
</head>
<body>
    <h3>Attach Files to Letter</h3>
    <p>Patient Demographic: <carlos:encode value='<%= demoNo %>' context="html"/></p>

    <form method="post" action="../eform/attachDoc">
        <input type="hidden" name="demoNo" value="<carlos:encode value='<%= demoNo %>' context="htmlAttribute"/>">
        <input type="hidden" name="requestId" value="<%= fdid %>">

        <div class="section">
            <h4 class="doc">Documents</h4>
            <div class="list">
                <% if (allDocuments.isEmpty()) { %>
                <em class="muted">No documents available</em>
                <% } else { for (EDoc document : allDocuments) { String documentId = String.valueOf(document.getDocId()); String documentCheckboxId = buildDomId("docNo", documentId); %>
                <div class="item">
                    <label for="<%= SafeEncode.forHtmlAttribute(documentCheckboxId) %>">
                        <input type="checkbox" id="<%= SafeEncode.forHtmlAttribute(documentCheckboxId) %>" name="docNo" value="<%= SafeEncode.forHtmlAttribute(documentId) %>" <%= attachedDocIds.contains(documentId) ? "checked" : "" %>>
                        <carlos:encode value='<%= document.getDescription() %>' context="html"/>
                        <% if (document.getObservationDate() != null) { %>
                        <span class="muted"><carlos:encode value='<%= document.getObservationDate() %>' context="html"/></span>
                        <% } %>
                    </label>
                </div>
                <% } } %>
            </div>
        </div>

        <div class="section">
            <h4 class="lab">Labs</h4>
            <c:forEach items="${shownLabIds}" var="shownLab">
                <input type="hidden" name="shownLabNo" value="${carlos:forHtmlAttribute(shownLab)}">
            </c:forEach>
            <div class="list">
                <% if (allLabsSortedByVersions.isEmpty()) { %>
                <em class="muted">No labs available</em>
                <% } else { for (AttachmentLabResultData lab : allLabsSortedByVersions) { String labSegmentId = lab.getLabType() + ":" + lab.getSegmentID(); String labCheckboxId = buildDomId("labNo", labSegmentId); String labLabelId = buildDomId("labLabel", labSegmentId); String labDateId = buildDomId("labDate", labSegmentId); %>
                <div class="item">
                    <label for="<%= SafeEncode.forHtmlAttribute(labCheckboxId) %>">
                        <input type="checkbox" id="<%= SafeEncode.forHtmlAttribute(labCheckboxId) %>" name="labNo" value="<%= SafeEncode.forHtmlAttribute(labSegmentId) %>" aria-labelledby="<%= SafeEncode.forHtmlAttribute(labLabelId + " " + labDateId) %>" <%= attachedLabIds.contains(labSegmentId) ? "checked" : "" %>>
                        <span id="<%= SafeEncode.forHtmlAttribute(labLabelId) %>"><%= SafeEncode.forHtml(lab.getLabName()) %> (<carlos:encode value='<%= labSegmentId %>' context="html"/>)</span>
                        <span id="<%= SafeEncode.forHtmlAttribute(labDateId) %>" class="muted"><%= SafeEncode.forHtml(lab.getLabDateFormated()) %></span>
                    </label>
                </div>
                <% for (Map.Entry<String, String> version : lab.getLabVersionIds().entrySet()) { String labVersionId = lab.getLabType() + ":" + version.getKey(); String labVersionCheckboxId = buildDomId("labNo", labSegmentId, labVersionId); String labVersionLabelId = buildDomId("labLabel", labSegmentId, labVersionId); String labVersionDateId = buildDomId("labDate", labSegmentId, labVersionId); %>
                <div class="item" style="padding-left: 18px;">
                    <label for="<%= SafeEncode.forHtmlAttribute(labVersionCheckboxId) %>">
                        <input type="checkbox" id="<%= SafeEncode.forHtmlAttribute(labVersionCheckboxId) %>" name="labNo" value="<%= SafeEncode.forHtmlAttribute(labVersionId) %>" aria-labelledby="<%= SafeEncode.forHtmlAttribute(labVersionLabelId + " " + labVersionDateId) %>" <%= attachedLabIds.contains(labVersionId) ? "checked" : "" %>>
                        <span id="<%= SafeEncode.forHtmlAttribute(labVersionDateId) %>" class="muted">Earlier version</span>
                        <span id="<%= SafeEncode.forHtmlAttribute(labVersionLabelId) %>"><%= SafeEncode.forHtml(version.getValue()) %> (<carlos:encode value='<%= labVersionId %>' context="html"/>)</span>
                    </label>
                </div>
                <% } } } %>
                <c:forEach items="${unavailableLabIds}" var="missingLab">
                <div class="item">
                    <label><input type="checkbox" name="labNo" value="${carlos:forHtmlAttribute(missingLab)}" checked>
                        <fmt:message var="unavailableLab" key="eform.attachment.unavailableLab">
                            <fmt:param value="${fn:replace(missingLab, 'UNRESOLVED:', '')}"/>
                        </fmt:message>
                        ${carlos:forHtmlContent(unavailableLab)}
                    </label>
                </div>
                </c:forEach>
            </div>
        </div>

        <div class="section">
            <h4 class="hrm">HRM</h4>
            <div class="list">
                <% if (allHRMDocuments.isEmpty()) { %>
                <em class="muted">No HRM documents available</em>
                <% } else { for (HashMap<String, ? extends Object> hrm : allHRMDocuments) { String id = String.valueOf(hrm.get("id")); String hrmCheckboxId = buildDomId("hrmNo", id); String hrmLabelId = buildDomId(hrmCheckboxId, "label"); String hrmDateId = buildDomId(hrmCheckboxId, "date"); %>
                <div class="item">
                    <input type="checkbox" id="<%= SafeEncode.forHtmlAttribute(hrmCheckboxId) %>" name="hrmNo" value="<%= SafeEncode.forHtmlAttribute(id) %>" aria-labelledby="<%= SafeEncode.forHtmlAttribute(hrmLabelId + " " + hrmDateId) %>" <%= attachedHrmIds.contains(id) ? "checked" : "" %>>
                    <span id="<%= SafeEncode.forHtmlAttribute(hrmLabelId) %>">
                        <carlos:encode value='<%= String.valueOf(hrm.get("name")) %>' context="html"/>
                    </span>
                    <span class="muted" id="<%= SafeEncode.forHtmlAttribute(hrmDateId) %>"><carlos:encode value='<%= String.valueOf(hrm.get("report_date")) %>' context="html"/></span>
                </div>
                <% if (hrm.get("duplicateLabIds") != null && !String.valueOf(hrm.get("duplicateLabIds")).isEmpty()) {
                       java.util.List<io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.Version> hrmVersions =
                           (java.util.List<io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService.Version>) hrm.get("versions");
                       String[] hrmVersionIds = hrmVersions.stream().map(v -> String.valueOf(v.id())).toArray(String[]::new);
                       boolean hasAttachedHrmVersion = Arrays.stream(hrmVersionIds).anyMatch(attachedHrmIds::contains); %>
                <details <%= hasAttachedHrmVersion ? "open" : "" %>>
                    <summary><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.earlierVersions"/></summary>
                    <% for (int versionIndex = 0; versionIndex < hrmVersionIds.length; versionIndex++) {
                           String hrmVersionId = hrmVersionIds[versionIndex];
                           String hrmVersionCheckboxId = buildDomId("hrmNo", hrmVersionId); %>
                    <div class="item" style="padding-left: 18px;">
                        <label for="<%= SafeEncode.forHtmlAttribute(hrmVersionCheckboxId) %>"
                               aria-label="<%= SafeEncode.forHtmlAttribute(hrmVersions.get(versionIndex).label()) %>">
                            <input type="checkbox" id="<%= SafeEncode.forHtmlAttribute(hrmVersionCheckboxId) %>" name="hrmNo"
                                   value="<%= SafeEncode.forHtmlAttribute(hrmVersionId) %>" <%= attachedHrmIds.contains(hrmVersionId) ? "checked" : "" %>>
                            <carlos:encode value='<%= hrmVersions.get(versionIndex).label() %>' context="html"/>
                        </label>
                    </div>
                    <% } %>
                </details>
                <% } } } %>
            </div>
        </div>

        <div class="section">
            <h4 class="eform">eForms</h4>
            <div class="list">
                <% if (allEForms.isEmpty()) { %>
                <em class="muted">No eForms available</em>
                <% } else { for (EFormData eForm : allEForms) { String eformId = String.valueOf(eForm.getId()); String eformCheckboxId = buildDomId("eFormNo", eformId); String eformLabelId = buildDomId(eformCheckboxId, "label"); String displayName = eForm.getSubject() == null || eForm.getSubject().isEmpty() ? eForm.getFormName() : eForm.getSubject(); %>
                <div class="item">
                    <input type="checkbox" id="<%= SafeEncode.forHtmlAttribute(eformCheckboxId) %>" name="eFormNo" value="<%= SafeEncode.forHtmlAttribute(eformId) %>" aria-labelledby="<%= SafeEncode.forHtmlAttribute(eformLabelId) %>" <%= attachedEFormIds.contains(eformId) ? "checked" : "" %>>
                    <span id="<%= SafeEncode.forHtmlAttribute(eformLabelId) %>">
                        <carlos:encode value='<%= displayName %>' context="html"/>
                    </span>
                </div>
                <% } } %>
            </div>
        </div>

        <div class="section">
            <h4 class="form">Forms Current Only</h4>
            <div class="list">
                <% if (formsUnavailableWarning != null && !formsUnavailableWarning.isBlank()) { %>
                <div class="alert-warning" role="alert"><carlos:encode value='<%= formsUnavailableWarning %>' context="html"/></div>
                <% } %>
                <% if (allForms.isEmpty() && attachedOlderForms.isEmpty()) { %>
                <em class="muted">No encounter forms available</em>
                <% } else { for (EctFormData.PatientForm form : allForms) { String formId = form.getFormId(); String formCheckboxId = buildDomId("formNo", formId); String formLabelId = buildDomId(formCheckboxId, "label"); String formDateId = buildDomId(formCheckboxId, "date"); %>
                <div class="item">
                    <input type="checkbox" id="<%= SafeEncode.forHtmlAttribute(formCheckboxId) %>" name="formNo" value="<%= SafeEncode.forHtmlAttribute(formId) %>" aria-labelledby="<%= SafeEncode.forHtmlAttribute(formLabelId + " " + formDateId) %>" <%= attachedFormIds.contains(formId) ? "checked" : "" %>>
                    <span id="<%= SafeEncode.forHtmlAttribute(formLabelId) %>">
                        <carlos:encode value='<%= form.getFormName() %>' context="html"/>
                    </span>
                    <span class="muted" id="<%= SafeEncode.forHtmlAttribute(formDateId) %>"><carlos:encode value='<%= form.getEdited() %>' context="html"/></span>
                </div>
                <% }
                   for (EctFormData.PatientForm form : attachedOlderForms) { String formId = form.getFormId(); String formCheckboxId = buildDomId("formNo", formId); String formLabelId = buildDomId(formCheckboxId, "label"); String formDateId = buildDomId(formCheckboxId, "date"); %>
                <div class="item">
                    <input type="checkbox" id="<%= SafeEncode.forHtmlAttribute(formCheckboxId) %>" name="formNo" value="<%= SafeEncode.forHtmlAttribute(formId) %>" aria-labelledby="<%= SafeEncode.forHtmlAttribute(formLabelId + " " + formDateId) %>" checked>
                    <span class="muted">Earlier version</span>
                    <span id="<%= SafeEncode.forHtmlAttribute(formLabelId) %>">
                        <carlos:encode value='<%= form.getFormName() %>' context="html"/>
                    </span>
                    <span class="muted" id="<%= SafeEncode.forHtmlAttribute(formDateId) %>"><carlos:encode value='<%= form.getEdited() %>' context="html"/></span>
                </div>
                <% } } %>
            </div>
        </div>

        <div class="actions">
            <p id="attachmentStatus" role="alert"></p>
            <input type="submit" class="btn" value="Attach Selected">
            <input type="button" class="btn" value="Close" onclick="window.close();">
        </div>
    </form>
</body>
</html>
