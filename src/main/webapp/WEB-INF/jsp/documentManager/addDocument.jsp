<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_edoc" rights="w" reverse="<%=true%>">
    <%authed = false; %>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib prefix="c" uri="jakarta.tags.core" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.CarlosProperties, io.github.carlos_emr.carlos.utility.SpringUtils, io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.EDocUtil" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.DocumentLink" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Document" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.utility.ScheduleNav" %>
<%--This is included in documentReport.jsp - wasn't meant to be displayed as a separate page --%>
<%
    String user_no = (String) session.getAttribute("user");
    String appointment = request.getParameter("appointmentNo");

    String module = "";
    String moduleid = "";
    if (request.getParameter("function") != null) {
        module = request.getParameter("function");
        moduleid = request.getParameter("functionid");
    } else if (request.getAttribute("function") != null) {
        module = (String) request.getAttribute("function");
        moduleid = (String) request.getAttribute("functionid");
    }

    String curUser = user_no != null ? user_no : "";

    CarlosProperties props = CarlosProperties.getInstance();

    AddEditDocument2Form formdata = new AddEditDocument2Form();
    formdata.setAppointmentNo(appointment);
    String defaultType = (String) props.getProperty("eDocAddTypeDefault", "");
    String defaultDesc = "Enter Title"; //if defaultType isn't defined, this value is used for the title/description
    String defaultHtml = "Enter Link URL";

    if (request.getParameter("defaultDocType") != null) {
        defaultType = request.getParameter("defaultDocType");
    }

//for "add document" link from the patient master page - the "mode" variable allows the add div to open up
    String mode = "";
    if (request.getAttribute("mode") != null) {
        mode = (String) request.getAttribute("mode");
    } else if (request.getParameter("mode") != null) {
        mode = request.getParameter("mode");
    }

//Retrieve encounter id for updating encounter navbar if info this page changes anything
    String parentAjaxId;
    if (request.getParameter("parentAjaxId") != null)
        parentAjaxId = request.getParameter("parentAjaxId");
    else if (request.getAttribute("parentAjaxId") != null)
        parentAjaxId = (String) request.getAttribute("parentAjaxId");
    else
        parentAjaxId = "";

    if (request.getAttribute("completedForm") != null) {
        formdata = (AddEditDocument2Form) request.getAttribute("completedForm");
    } else {
        formdata.setFunction(module);  //"module" and "function" are the same
        formdata.setFunctionId(moduleid);
        formdata.setDocType(defaultType);
        formdata.setDocDesc(defaultType.equals("") ? defaultDesc : defaultType);
        formdata.setDocCreator(user_no);
        formdata.setObservationDate(UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd"));
        formdata.setHtml(defaultHtml);
        formdata.setAppointmentNo(appointment);
    }
    String selectedDocType = formdata.getDocType() == null ? "" : formdata.getDocType();
    formdata.setDocType(selectedDocType);
    ArrayList doctypes = EDocUtil.getActiveDocTypes(formdata.getFunction());
    if (request.getAttribute("completedForm") != null && !selectedDocType.isEmpty() && !doctypes.contains(selectedDocType)) {
        doctypes.add(0, selectedDocType);
    }

    CtlDocClassDao docClassDao = (CtlDocClassDao) SpringUtils.getBean(CtlDocClassDao.class);
    List<String> reportClasses = docClassDao.findUniqueReportClasses();
    ArrayList<String> subClasses = new ArrayList<String>();
    ArrayList<String> consultA = new ArrayList<String>();
    ArrayList<String> consultB = new ArrayList<String>();
    for (String reportClass : reportClasses) {
        List<String> subClassList = docClassDao.findSubClassesByReportClass(reportClass);
        if (reportClass.equals("Consultant ReportA")) consultA.addAll(subClassList);
        else if (reportClass.equals("Consultant ReportB")) consultB.addAll(subClassList);
        else subClasses.addAll(subClassList);

        if (!consultA.isEmpty() && !consultB.isEmpty()) {
            for (String partA : consultA) {
                for (String partB : consultB) {
                    subClasses.add(partA + " " + partB);
                }
            }
        }
    }

// Schedule navigation shell. documentReport.jsp renders the shared header only when the request
// carries scheduleNav=1, and every submit below LEAVES the current request (a forward on a
// validation failure, a redirect on success), so the flag has to travel with the form or the
// provider lands back on the document list with the navigation header tabs gone.
    boolean showScheduleNav = ScheduleNav.isActive(request);
    String scheduleNavQuerySuffix = showScheduleNav ? "&" + ScheduleNav.PARAM + "=" + ScheduleNav.ENABLED : "";

    // Determine which panel to open on load based on errors or mode
    boolean openDocPanel = (request.getAttribute("docerrors") != null) || "add".equals(mode);
    boolean openLinkPanel = (request.getAttribute("linkhtmlerrors") != null);

    // document.docdesc holds Document.DESCRIPTION_MAX_LENGTH characters (code points); Add Link stores
    // the typed text with DocumentLink.DESCRIPTION_SUFFIX after it, so a link description holds less.
    int descriptionMaxLength = Document.DESCRIPTION_MAX_LENGTH;
    int linkDescriptionMaxLength = Document.DESCRIPTION_MAX_LENGTH - DocumentLink.DESCRIPTION_SUFFIX.length();
    request.setAttribute("retryDocClass", formdata.getDocClass() == null ? "" : formdata.getDocClass());
    request.setAttribute("retryRestrictToProgram", formdata.isRestrictToProgram());
%>
<fmt:message key="dms.error.descriptionTooLong" var="msgDescriptionTooLongText"/>
<fmt:message key="dms.error.linkDescriptionTooLong" var="msgLinkDescriptionTooLongText"/>
<script type="text/javascript">
    /* i18n strings for JavaScript use */
    var msgDescriptionTooLong = '${carlos:forJavaScript(msgDescriptionTooLongText)}';
    var msgLinkDescriptionTooLong = '${carlos:forJavaScript(msgLinkDescriptionTooLongText)}';
    var msgInvalidDate = '<fmt:message key="dms.addDocument.errorInvalidDate"/>';
    var msgInvalidEntry = '<fmt:message key="dms.addDocument.errorInvalidEntry"/>';
    var msgEnterNewDocType = '<fmt:message key="dms.addDocument.msgEnterNewDocType"/>';

    /**
     * Displays a dismissable Bootstrap alert-danger in the specified container element.
     * The message text is encoded via DOM textContent to prevent XSS.
     *
     * @param {string} containerId - The ID of the container element
     * @param {string} message     - The plain-text message to display
     */
    function showDocAlert(containerId, message) {
        var container = document.getElementById(containerId);
        if (!container) return;
        // Use textContent assignment to encode the message safely
        var msgNode = document.createTextNode(message);
        var alertDiv = document.createElement('div');
        alertDiv.className = 'alert alert-danger alert-dismissible fade show';
        alertDiv.setAttribute('role', 'alert');
        alertDiv.appendChild(msgNode);
        var closeBtn = document.createElement('button');
        closeBtn.type = 'button';
        closeBtn.className = 'btn-close';
        closeBtn.setAttribute('data-bs-dismiss', 'alert');
        closeBtn.setAttribute('aria-label', 'Close');
        alertDiv.appendChild(closeBtn);
        container.innerHTML = '';
        container.appendChild(alertDiv);
    }

    /**
     * Opens the correct accordion panel on page load based on server-side error flags or the 'mode' parameter.
     */
    document.addEventListener('DOMContentLoaded', function () {
        <% if (openLinkPanel) { %>
        bootstrap.Collapse.getOrCreateInstance(document.getElementById('addLinkDiv')).show();
        <% } %>
        <% if (openDocPanel) { %>
        bootstrap.Collapse.getOrCreateInstance(document.getElementById('addDocDiv')).show();
        <% } %>
    });

    function checkSel(sel) {
        theForm = sel.form;
        if ((theForm.docDesc.value === "") || (theForm.docDesc.value === "<carlos:encode value='<%= defaultDesc %>' context="javaScriptBlock"/>")) {
            theForm.docDesc.value = theForm.docType.value;
            theForm.docDesc.focus();
            theForm.docDesc.select();
        }
    }

    function checkDefaultValue(object) {
        if ((object.value === "<carlos:encode value='<%= defaultDesc %>' context="javaScriptBlock"/>")
                || (object.value === "<carlos:encode value='<%= defaultType %>' context="javaScriptBlock"/>")
                || (object.value === "<carlos:encode value='<%= defaultHtml %>' context="javaScriptBlock"/>")) {
            object.value = "";
        }
    }

    /**
     * Validates the observation date field before document form submission.
     * Shows a dismissable Bootstrap alert on invalid date format.
     *
     * @returns {boolean} true if the date is valid, false otherwise
     */
    function submitUpload(object) {
        object.Submit.disabled = true;
        if (!validDate("observationDate")) {
            showDocAlert('docAlertContainer', msgInvalidDate);
            object.Submit.disabled = false;
            return false;
        }
        if (descriptionTooLong(object.docDesc, <%= descriptionMaxLength %>)) {
            showDocAlert('docAlertContainer', msgDescriptionTooLong);
            object.Submit.disabled = false;
            return false;
        }
        return true;
    }

    function submitUploadLink(object) {
        object.Submit.disabled = true;
        if (descriptionTooLong(object.docDesc, <%= linkDescriptionMaxLength %>)) {
            showDocAlert('linkAlertContainer', msgLinkDescriptionTooLong);
            object.Submit.disabled = false;
            return false;
        }
        return true;
    }

    /**
     * Whether a description is longer than the document.docdesc column holds, counted as the column
     * counts it: in code points (utf8mb4), as Array.from does, so an emoji is one character. The
     * server refuses a longer description too; this only saves the upload round trip.
     */
    function descriptionTooLong(field, limit) {
        if (!field || Array.from(field.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '')).length <= limit) {
            return false;
        }
        field.classList.add('is-invalid');
        field.focus();
        return true;
    }

    // Clears default placeholder value from date field on focus
    function checkDefaultDate(object, defaultValue) {
        if (object.value === defaultValue) {
            object.value = "";
        }
    }

    /**
     * Prompts the user to enter a new document type and appends it to the docType select.
     * Shows a dismissable Bootstrap alert if the entry is blank.
     */
    function newDocType() {
        var newOpt = prompt(msgEnterNewDocType, "");
        if (newOpt == null)
            return;
        if (newOpt !== "") {
            document.getElementById("docType").options[document.getElementById("docType").length] = new Option(newOpt, newOpt);
            document.getElementById("docType").options[document.getElementById("docType").length - 1].selected = true;
        } else {
            showDocAlert('docAlertContainer', msgInvalidEntry);
        }
    }

    /**
     * Prompts the user to enter a new document type for the link form and appends it to docType1.
     * Shows a dismissable Bootstrap alert if the entry is blank.
     */
    function newDocTypeLink() {
        var newOpt = prompt(msgEnterNewDocType, "");
        if (newOpt == null)
            return;
        if (newOpt !== "") {
            document.getElementById("docType1").options[document.getElementById("docType1").length] = new Option(newOpt, newOpt);
            document.getElementById("docType1").options[document.getElementById("docType1").length - 1].selected = true;
        } else {
            showDocAlert('linkAlertContainer', msgInvalidEntry);
        }
    }
</script>

<div class="add-document-wrapper mb-2" id="addDocAccordion">

    <div class="docHeading btn-group mb-2">
        <button type="button" class="btn btn-secondary"
                data-bs-toggle="collapse" data-bs-target="#addDocDiv"
                aria-expanded="false" aria-controls="addDocDiv">
            <fmt:message key="dms.addDocument.msgAddDocument"/>
        </button>
        <button type="button" class="btn btn-secondary"
                data-bs-toggle="collapse" data-bs-target="#addLinkDiv"
                aria-expanded="false" aria-controls="addLinkDiv">
            <fmt:message key="dms.addDocument.AddLink"/>
        </button>
        <button type="button" class="btn btn-secondary"
                onclick="popup1(450, 600, '<%= request.getContextPath() %>/documentManager/ViewAddEditHtml?function=<carlos:encode value='<%= module %>' context="uriComponent"/>&functionid=<carlos:encode value='<%= moduleid %>' context="uriComponent"/>&mode=addHtml', 'addhtml')">
            <fmt:message key="dms.addDocument.AddHTML"/>
        </button>
    </div>

    <div id="addDocDiv" class="collapse card card-body bg-body-tertiary mb-1" data-bs-parent="#addDocAccordion">
        <form action="${pageContext.request.contextPath}/documentManager/addDocument" method="POST"
              enctype="multipart/form-data" class="forms" onsubmit="return submitUpload(this)">

            <div id="docAlertContainer"></div>

            <c:forEach var="error" items="${ docerrors }">
                <div class="alert alert-danger alert-dismissible fade show" role="alert">
                    <strong><fmt:message key="global.error"/>:</strong> <fmt:message key="${error.value}"/>
                    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                </div>
            </c:forEach>

            <input type="hidden" name="function" value="<carlos:encode value='<%= formdata.getFunction() %>' context="htmlAttribute"/>">
            <input type="hidden" name="functionId" value="<carlos:encode value='<%= formdata.getFunctionId() %>' context="htmlAttribute"/>">
            <input type="hidden" name="functionid" value="<carlos:encode value='<%= moduleid %>' context="htmlAttribute"/>">
            <input type="hidden" name="parentAjaxId" value="<carlos:encode value='<%= parentAjaxId %>' context="htmlAttribute"/>">
            <input type="hidden" name="curUser" value="<carlos:encode value='<%= curUser %>' context="htmlAttribute"/>">
            <input type="hidden" name="appointmentNo" value="<carlos:encode value='<%= formdata.getAppointmentNo() %>' context="htmlAttribute"/>"/>
            <% if (showScheduleNav) { %>
            <%-- Carries the schedule shell across both outcomes: the failAdd forward reads it back
                 as a request parameter, and AddEditDocumentController re-appends it to the success
                 redirect. --%>
            <input type="hidden" name="scheduleNav" value="1">
            <% } %>

            <div class="mb-3">
                <label for="docType"><fmt:message key="dms.addDocument.labelType"/></label>
                <div class="input-group">
                    <select id="docType" class="form-select" name="docType">
                        <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                        <%
                            for (int i = 0; i < doctypes.size(); i++) {
                                String doctype = (String) doctypes.get(i); %>
                        <option value="<carlos:encode value='<%= doctype %>' context="htmlAttribute"/>"
                                <%=(formdata.getDocType().equals(doctype)) ? " selected" : ""%>><carlos:encode value='<%= doctype %>' context="html"/>
                        </option>
                        <%}%>
                    </select>
                    <button type="button" id="docTypeinput" class="btn btn-secondary"
                            onclick="newDocType();">
                        <fmt:message key="dms.documentEdit.formAddNewDocType"/>
                    </button>
                </div>
            </div>

            <div class="mb-3">
                <label for="docDesc"><fmt:message key="dms.addDocument.labelDescription"/></label>
                <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                     runs, which could drop the end of an emoji-heavy description without a word.
                     submitUpload and AddEditDocumentController refuse one longer than
                     Document.DESCRIPTION_MAX_LENGTH code points. --%>
                <input type="text"
                       class="form-control<c:if test='${ docerrors["descmissing"] != null || docerrors["desctoolong"] != null}'> is-invalid</c:if>"
                       id="docDesc" name="docDesc" value="<carlos:encode value='<%= formdata.getDocDesc() %>' context="htmlAttribute"/>"
                       onfocus="checkDefaultValue(this)"/>
                <input type="hidden" name="docCreator" value="<carlos:encode value='<%= formdata.getDocCreator() %>' context="htmlAttribute"/>"/>
            </div>

            <div class="mb-3">
                <label for="observationDate"><fmt:message key="dms.addDocument.labelObservationDate"/></label>
                <input class="form-control" type="date" name="observationDate" id="observationDate"
                       value="<carlos:encode value='<%= formdata.getObservationDate() %>' context="htmlAttribute"/>"
                       onclick="checkDefaultDate(this, '<carlos:encode value='<%= UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd") %>' context="javaScriptAttribute"/>')">
            </div>

            <div class="mb-3">
                <label for="docClass"><fmt:message key="dms.addDocument.msgDocClass"/>:</label>
                <select name="docClass" id="docClass" class="form-select">
                    <option value=""><fmt:message key="dms.addDocument.formSelectClass"/></option>
                    <% boolean consult1Shown = false;
                        for (String reportClass : reportClasses) {
                            if (reportClass.startsWith("Consultant Report")) {
                                if (consult1Shown) continue;
                                reportClass = "Consultant Report";
                                consult1Shown = true;
                            }
                            pageContext.setAttribute("reportClassOpt", reportClass);
                    %>
                    <option value="<carlos:encode value='<%= reportClass %>' context="htmlAttribute"/>"<c:if test="${retryDocClass eq reportClassOpt}"> selected</c:if>><carlos:encode value='<%= reportClass %>' context="html"/>
                    </option>
                    <% } %>
                </select>
            </div>

            <div class="mb-3">
                <label for="docSubClass"><fmt:message key="dms.addDocument.msgDocSubClass"/>:</label>
                <input type="text" name="docSubClass" id="docSubClass" class="form-control"
                       value="${carlos:forHtmlAttribute(completedForm.docSubClass)}">
                <div class="autocomplete_style" id="docSubClass_list"></div>
            </div>

            <div class="form-check mb-2">
                <input type="checkbox" class="form-check-input" id="restrictToProgram" name="restrictToProgram"<c:if test="${retryRestrictToProgram}"> checked</c:if>>
                <label class="form-check-label" for="restrictToProgram">
                    <fmt:message key="dms.addDocument.labelRestrictToProgram"/>
                </label>
            </div>

            <% if (EDocUtil.isProviderModule(module)) {%>
            <div class="form-check mb-2">
                <input type="checkbox" class="form-check-input" id="docPublic" name="docPublic"
                       <%="checked".equals(formdata.getDocPublic()) ? "checked" : ""%> value="checked">
                <label class="form-check-label" for="docPublic">
                    <fmt:message key="dms.addDocument.labelPublic"/>
                </label>
            </div>
            <% } %>

            <div class="mb-3">
                <label for="docFile"><fmt:message key="dms.addDocument.labelSelectDocument"/></label>
                <input type="file" name="docFile" id="docFile"
                       class="form-control<c:if test="${ docerrors['uploaderror'] != null }"> is-invalid</c:if>">
            </div>

            <div class="d-flex gap-2">
                <input type="submit" name="Submit" class="btn btn-primary"
                       value="<fmt:message key='dms.addDocument.btnAdd'/>">
                <input type="button" name="Button" class="btn btn-warning"
                       value="<fmt:message key='global.btnCancel'/>"
                       onclick="window.location='<%= request.getContextPath() %>/documentManager/ViewDocumentReport?function=<carlos:encode value='<%= module %>' context="uriComponent"/>&functionid=<carlos:encode value='<%= moduleid %>' context="uriComponent"/><%=scheduleNavQuerySuffix%>'">
            </div>
        </form>
    </div>

    <div id="addLinkDiv" class="collapse card card-body bg-body-tertiary" data-bs-parent="#addDocAccordion">
        <form action="${pageContext.request.contextPath}/documentManager/addLink" method="POST" class="forms"
              onsubmit="return submitUploadLink(this)">

            <div id="linkAlertContainer"></div>

            <%-- Lists Errors --%>
            <c:forEach var="error" items="${ linkhtmlerrors }">
                <div class="alert alert-danger alert-dismissible fade show" role="alert">
                    <strong><fmt:message key="global.error"/>:</strong> <fmt:message key="${error.value}"/>
                    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                </div>
            </c:forEach>

            <input type="hidden" name="function" value="<carlos:encode value='<%= formdata.getFunction() %>' context="htmlAttribute"/>">
            <input type="hidden" name="functionId" value="<carlos:encode value='<%= formdata.getFunctionId() %>' context="htmlAttribute"/>">
            <input type="hidden" name="functionid" value="<carlos:encode value='<%= moduleid %>' context="htmlAttribute"/>">
            <input type="hidden" name="observationDate" value="<carlos:encode value='<%= formdata.getObservationDate() %>' context="htmlAttribute"/>">
            <input type="hidden" name="appointmentNo" value="<carlos:encode value='<%= formdata.getAppointmentNo() %>' context="htmlAttribute"/>"/>
            <input type="hidden" name="docCreator" value="<carlos:encode value='<%= formdata.getDocCreator() %>' context="htmlAttribute"/>">
            <% if (showScheduleNav) { %>
            <%-- AddEditHtmlController redirects back to the report; the flag has to survive the hop. --%>
            <input type="hidden" name="scheduleNav" value="1">
            <% } %>

            <div class="mb-3">
                <label for="docType1"><fmt:message key="dms.addDocument.labelLinkType"/></label>
                <div class="input-group">
                    <select id="docType1" name="docType" class="form-select">
                        <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                        <%
                            for (int i1 = 0; i1 < doctypes.size(); i1++) {
                                String doctype = (String) doctypes.get(i1); %>
                        <option value="<carlos:encode value='<%= doctype %>' context="htmlAttribute"/>"
                                <%=(formdata.getDocType().equals(doctype)) ? " selected" : ""%>><carlos:encode value='<%= doctype %>' context="html"/>
                        </option>
                        <%}%>
                    </select>
                    <button type="button" id="docTypeinput1" class="btn btn-secondary"
                            onclick="newDocTypeLink();">
                        <fmt:message key="dms.documentEdit.formAddNewDocType"/>
                    </button>
                </div>
            </div>

            <div class="mb-3">
                <label for="docDesc2"><fmt:message key="dms.addDocument.labelDescription"/></label>
                <%-- As for docDesc above, with the link limit: submitUploadLink and AddEditHtmlController refuse
                     a description longer than linkDescriptionMaxLength. --%>
                <input type="text" name="docDesc" id="docDesc2" maxlength="<%= linkDescriptionMaxLength * 2 %>"
                       class="form-control<c:if test="${ linkhtmlerrors['descmissing'] != null || linkhtmlerrors['desctoolong'] != null }"> is-invalid</c:if>"
                       value="<carlos:encode value='<%= formdata.getDocDesc() %>' context="htmlAttribute"/>" onfocus="checkDefaultValue(this)">
            </div>

            <div class="mb-3">
                <label for="docClassB"><fmt:message key="dms.addDocument.msgDocClass"/></label>
                <select name="docClass" id="docClassB" class="form-select">
                    <option value=""><fmt:message key="dms.addDocument.formSelectClass"/></option>
                    <% boolean consult2Shown = false;
                        for (String reportClass : reportClasses) {
                            if (reportClass.startsWith("Consultant Report")) {
                                if (consult2Shown) continue;
                                reportClass = "Consultant Report";
                                consult2Shown = true;
                            }
                            pageContext.setAttribute("reportClassOpt", reportClass);
                    %>
                    <option value="<carlos:encode value='<%= reportClass %>' context="htmlAttribute"/>"<c:if test="${retryDocClass eq reportClassOpt}"> selected</c:if>><carlos:encode value='<%= reportClass %>' context="html"/>
                    </option>
                    <% } %>
                </select>
            </div>

            <div class="mb-3">
                <label for="docSubClass2"><fmt:message key="dms.addDocument.msgDocSubClass"/></label>
                <input type="text" name="docSubClass" id="docSubClass2" class="form-control"
                       value="${carlos:forHtmlAttribute(completedForm.docSubClass)}">
                <div class="autocomplete_style" id="docSubClass_list2"></div>
            </div>

            <% if (EDocUtil.isProviderModule(module)) {%>
            <div class="form-check mb-2">
                <input type="checkbox" class="form-check-input" id="docPublicLink" name="docPublic"
                       <%="checked".equals(formdata.getDocPublic()) ? "checked" : ""%> value="checked">
                <label class="form-check-label" for="docPublicLink">
                    <fmt:message key="dms.addDocument.labelPublic"/>
                </label>
            </div>
            <% } %>

            <div class="mb-3">
                <label for="html"><fmt:message key="dms.addDocument.labelLink"/></label>
                <div class="input-group">
                    <%-- type="text" + inputmode="url" rather than type="url": a schemeless entry such as
                         www.example.org is valid here (AddEditHtmlController prepends https://), but the
                         browser's type="url" validation would block it. The server-side scheme
                         allowlist in DocumentLink is authoritative. --%>
                    <input type="text" inputmode="url" autocomplete="url" id="html" name="html"
                           placeholder="https://www.example.org"
                           class="form-control<c:if test="${ linkhtmlerrors['urlinvalid'] != null || linkhtmlerrors['urlmissing'] != null }"> is-invalid</c:if>"
                           value="<carlos:encode value='<%= formdata.getHtml() %>' context="htmlAttribute"/>" onfocus="checkDefaultValue(this)">
                    <input class="btn btn-primary" type="submit" name="Submit"
                           value="<fmt:message key='dms.addDocument.btnAdd'/>">
                </div>
            </div>

            <div class="d-flex gap-2 mb-2">
                <input class="btn btn-warning" type="button" name="Button"
                       value="<fmt:message key='global.btnCancel'/>"
                       onclick="window.location='<%= request.getContextPath() %>/documentManager/ViewDocumentReport?function=<carlos:encode value='<%= module %>' context="uriComponent"/>&functionid=<carlos:encode value='<%= moduleid %>' context="uriComponent"/><%=scheduleNavQuerySuffix%>'">
            </div>

        </form>
    </div>

</div>
