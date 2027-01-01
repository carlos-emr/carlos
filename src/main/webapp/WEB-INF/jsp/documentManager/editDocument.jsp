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
<%--
    Purpose: Edit a patient document and record provider review acknowledgements.
    Features: Document metadata, primary reviewer and additional reviewer display and sign-off.
    Parameters: The controller supplies formdata; documentNo identifies the document submitted to updateDocument.
    @since 2026-07-07
--%>

<%@page import="org.apache.commons.lang3.StringUtils" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_edoc" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_edoc");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    String user_no = (String) session.getAttribute("user");
    String userfirstname = (String) session.getAttribute("userfirstname");
    String userlastname = (String) session.getAttribute("userlastname");
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.carlos.providers.data.ProviderData, io.github.carlos_emr.carlos.utility.SpringUtils, io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.DocumentExtraReviewer" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DocumentExtraReviewerDao" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.EDocUtil" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.EDoc" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Document" %>

<%
    DocumentExtraReviewerDao documentExtraReviewerDao = SpringUtils.getBean(DocumentExtraReviewerDao.class);
    List<DocumentExtraReviewer> extraReviewers = new ArrayList<DocumentExtraReviewer>();

    String editDocumentNo = "";
    if (request.getAttribute("editDocumentNo") != null) {
        editDocumentNo = (String) request.getAttribute("editDocumentNo");
    } else {
        editDocumentNo = request.getParameter("editDocumentNo");
    }

    io.github.carlos_emr.carlos.documentManager.DocumentReviewService.Baseline editBaseline = null;
    if (editDocumentNo != null && editDocumentNo.matches("[1-9][0-9]*")
            && request.getAttribute("docerrors") == null && request.getAttribute("linkhtmlerrors") == null) {
        editBaseline = SpringUtils.getBean(io.github.carlos_emr.carlos.documentManager.DocumentReviewService.class)
            .baseline(io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request), Integer.parseInt(editDocumentNo));
    }
    String module = "";
    String moduleid = "";
    if (request.getParameter("function") != null) {
        module = request.getParameter("function");
        moduleid = request.getParameter("functionid");
    } else if (request.getAttribute("function") != null) {
        module = (String) request.getAttribute("function");
        moduleid = (String) request.getAttribute("functionid");
    }

    Hashtable docerrors = new Hashtable();
    if (request.getAttribute("docerrors") != null) {
        docerrors = (Hashtable) request.getAttribute("docerrors");
    }

    String lastUpdate = "";
    String fileName = "";
    AddEditDocument2Form formdata = new AddEditDocument2Form();
    if (request.getAttribute("completedForm") != null) {
        formdata = (AddEditDocument2Form) request.getAttribute("completedForm");
        if (formdata.getDocType() == null) formdata.setDocType("");
        if (formdata.getResponsibleId() == null) formdata.setResponsibleId("");
        if (formdata.getAbnormal() == null) formdata.setAbnormal("");
        if (formdata.getDocPublic() == null) formdata.setDocPublic("");
        if (formdata.getDocCreator() == null) formdata.setDocCreator("");
        if (formdata.getFunction() == null) formdata.setFunction(module);
        lastUpdate = EDocUtil.getDmsDateTime();
    } else if (editDocumentNo != null && !editDocumentNo.equals("")) {
        EDoc currentDoc = EDocUtil.getDoc(editDocumentNo);
        formdata.setFunction(currentDoc.getModule());
        formdata.setFunctionId(currentDoc.getModuleId());
        formdata.setDocType(currentDoc.getType());
        formdata.setDocClass(currentDoc.getDocClass());
        formdata.setDocSubClass(currentDoc.getDocSubClass());
        formdata.setDocDesc(currentDoc.getDescription());
        formdata.setDocPublic((currentDoc.getDocPublic().equals("1")) ? "checked" : "");
        formdata.setDocCreator(currentDoc.getCreatorId());
        formdata.setResponsibleId(currentDoc.getResponsibleId());
        formdata.setObservationDate(currentDoc.getObservationDate());
        formdata.setSource(currentDoc.getSource());
        formdata.setSourceFacility(currentDoc.getSourceFacility());
        formdata.setReviewerId(currentDoc.getReviewerId());
        formdata.setReviewDateTime(currentDoc.getReviewDateTime());
        formdata.setContentDateTime(currentDoc.getContentDateTimeDisplay(EDocUtil.CONTENT_DATETIME_FORMAT));
        formdata.setRestrictToProgram(currentDoc.isRestrictToProgram());
        lastUpdate = currentDoc.getDateTimeStamp();
        // A filed incoming PDF is stored under a unique name; show the name it arrived with.
        fileName = io.github.carlos_emr.carlos.documentManager.IncomingDocumentStorageName.displayName(currentDoc.getFileName());
        formdata.setAbnormal((currentDoc.getAbnormal().equals("true")) ? "checked" : "");
        formdata.setReceivedDate(currentDoc.getReceivedDate());

        extraReviewers = documentExtraReviewerDao.findByDocumentNo(Integer.parseInt(editDocumentNo));
    }

    List<Map<String, String>> pdList = new ProviderData().getProviderList();
    ArrayList doctypes = EDocUtil.getDoctypes(formdata.getFunction());
    if (request.getAttribute("completedForm") != null && !formdata.getDocType().isEmpty()
            && !doctypes.contains(formdata.getDocType())) {
        doctypes.add(0, formdata.getDocType());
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
%>

<!DOCTYPE HTML>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Edit Document</title>
    <!-- Prototype.js/Scriptaculous removed — using vanilla JS (Phase 1c migration) -->

    <link rel="stylesheet" type="text/css"
          href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css"/>
    <%-- submitUpload() validates the observation date with validDate(), defined in Oscar.js;
         without it every Update threw a ReferenceError and the edit was never posted. --%>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
    <link rel="stylesheet" type="text/css" media="all"
          href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>
    <style type="text/css">
        span.warning {
            color: #e26e6e;
        }

        span.comment {
            font-size: 10px;
            vertical-align: super;
        }

        .autocomplete_style {
            background: #fff;
            text-align: left;
        }

        .autocomplete_style ul {
            border: 1px solid #aaa;
            margin: 0px;
            padding: 2px;
            list-style: none;
        }

        .autocomplete_style ul li.selected {
            background-color: #ffa;
            text-decoration: underline;
        }
    </style>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
    <script type="text/javascript"
            src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
    <fmt:message key="dms.error.descriptionTooLong" var="msgDescriptionTooLongText"/>
    <script type="text/javascript">
        window.onload = function () {
            // Vanilla autocomplete replacing Autocompleter.Local
            (function() {
                var input = document.getElementById('docSubClass');
                var dropdown = document.getElementById('docSubClass_list');
                if (!input || !dropdown) return;
                input.addEventListener('input', function() {
                    var val = input.value.toLowerCase();
                    while (dropdown.firstChild) { dropdown.removeChild(dropdown.firstChild); }
                    if (val.length === 0) { dropdown.style.display = 'none'; return; }
                    var matches = docSubClassList.filter(function(item) {
                        return item.toLowerCase().indexOf(val) !== -1;
                    });
                    if (matches.length === 0) { dropdown.style.display = 'none'; return; }
                    var ul = document.createElement('ul');
                    matches.forEach(function(match) {
                        var li = document.createElement('li');
                        li.textContent = match;
                        li.style.cursor = 'pointer';
                        li.addEventListener('mousedown', function(e) {
                            e.preventDefault();
                            input.value = match;
                            dropdown.style.display = 'none';
                        });
                        li.addEventListener('mouseover', function() { li.classList.add('selected'); });
                        li.addEventListener('mouseout', function() { li.classList.remove('selected'); });
                        ul.appendChild(li);
                    });
                    dropdown.appendChild(ul);
                    dropdown.style.display = 'block';
                });
                input.addEventListener('blur', function() {
                    setTimeout(function() { dropdown.style.display = 'none'; }, 200);
                });
            })();
        }

        // options.reviewing: the Reviewed button is posting this form. A review keeps the existing
        // reviewer (the server records the current provider as an additional reviewer), so the
        // "will remove reviewer information" warning applies to it only when a replacement file is
        // chosen, which does invalidate the earlier attestations.
        function submitUpload(object, options) {
            var reviewing = Boolean(options && options.reviewing);
            var replacesContent = Boolean(object.docFile && object.docFile.files && object.docFile.files.length);
            object.Submit.disabled = true;
            var ans = true;
            // document.docdesc counts code points (utf8mb4), as Array.from does; AddEditDocumentController
            // refuses a longer description too, and that is the check that holds.
            if (Array.from(object.docDesc.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '')).length > <%= Document.DESCRIPTION_MAX_LENGTH %>) {
                alert('${carlos:forJavaScript(msgDescriptionTooLongText)}');
                object.docDesc.focus();
                ans = false;
            }
            if (ans && object.reviewerId.value != "" && (!reviewing || replacesContent)) {
                ans = confirm("Updating this document will remove reviewer information. Confirm?");
            }
            if (ans && !validDate("observationDate")) {
                alert("Invalid Date: must be in format yyyy/mm/dd");
                ans = false;
            }
            object.Submit.disabled = false;
            return ans;
        }

        function reviewed(ths) {
            var thisForm = ths.form;
            // The server decides the review mode; validation still runs, and the reviewer warning
            // only when a replacement file is chosen (see submitUpload).
            thisForm.reviewDoc.value = true;
            if (submitUpload(thisForm, {reviewing: true}) && thisForm.reportValidity()) {
                thisForm.submit();
            } else {
                thisForm.reviewDoc.value = false;
            }
        }

        var docSubClassList = [
            <%-- Issue #3057 (#2656): stored sub-classes are JavaScript-string encoded, as in
                 documentReport.jsp and addedithtmldocument.jsp. --%>
            <% for (int i=0; i<subClasses.size(); i++) { %>
            "<carlos:encode value='<%= subClasses.get(i) %>' context='javaScript'/>"<%=(i<subClasses.size()-1)?",":""%>
            <% } %>
        ];
    </script>
</head>
<body class="mainbody">
<div class="maindiv">
    <div class="maindivheading">Edit Document</div>
    <%-- Lists docerrors --%> <% for (Enumeration errorkeys = docerrors.keys(); errorkeys.hasMoreElements(); ) {%>
    <span class="warning">Error: <fmt:message key="<%=(String) docerrors.get(errorkeys.nextElement())%>"/></span><br/>
    <% } %>
    <% if (editBaseline != null && editBaseline.content().isEmpty()) { %>
    <div role="alert" class="warning"><fmt:message key="documentMutation.sourceUnavailable"/></div>
    <% } %>
    <form action="${pageContext.request.contextPath}/documentManager/updateDocument" method="POST"
                       enctype="multipart/form-data" onsubmit="return submitUpload(this);">
    <input type="hidden" name="contentRevision" value="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(
        editBaseline == null ? request.getParameter("contentRevision") : editBaseline.content()) %>">
    <input type="hidden" name="metadataRevision" value="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(
        editBaseline == null ? request.getParameter("metadataRevision") : editBaseline.metadata()) %>">

    <input type="hidden" name="function"
           value="<carlos:encode value='<%= formdata.getFunction() %>' context="htmlAttribute"/>" size="20"/>
    <input type="hidden" name="functionId"
           value="<carlos:encode value='<%= formdata.getFunctionId() %>' context="htmlAttribute"/>" size="20"/>
    <input type="hidden" name="functionid" value="<carlos:encode value='<%= moduleid %>' context="htmlAttribute"/>" size="20"/>
    <input type="hidden" name="documentNo" value="<carlos:encode value='<%= editDocumentNo %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="reviewerId" value="<carlos:encode value='<%= formdata.getReviewerId() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="reviewDateTime" value="<carlos:encode value='<%= formdata.getReviewDateTime() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="reviewDoc" value="false"/>

    <table class="layouttable">
        <tr>
            <td><label for="docType">Type:</label></td>
            <td><select name="docType" id="docType"
                    <% if (docerrors.containsKey("typemissing")) {%> class="warning"
                    <%}%>>
                <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                <%
                    for (int i = 0; i < doctypes.size(); i++) {
                        String doctype = (String) doctypes.get(i);
                %>
                <option value="<carlos:encode value='<%= doctype %>' context="htmlAttribute"/>"
                        <%=(formdata.getDocType().equals(doctype)) ? " selected" : ""%>><carlos:encode value='<%= doctype %>' context="html"/>
                </option>
                <%}%>
            </select></td>
        </tr>
        <tr>
            <td><fmt:message key="dms.addDocument.msgDocClass"/>:</td>
            <td><select name="docClass" id="docClass">
                <option value=""><fmt:message key="dms.addDocument.formSelectClass"/></option>
                <% boolean consultShown = false;
                    for (String reportClass : reportClasses) {
                        if (reportClass.startsWith("Consultant Report")) {
                            if (consultShown) continue;
                            reportClass = "Consultant Report";
                            consultShown = true;
                        }
                %>
                <option value="<carlos:encode value='<%= reportClass %>' context="htmlAttribute"/>" <%=reportClass.equals(formdata.getDocClass()) ? "selected" : ""%>><carlos:encode value='<%= reportClass %>' context="html"/>
                </option>
                <% } %>
            </select>
            </td>
        </tr>
        <tr>
            <td><fmt:message key="dms.addDocument.msgDocSubClass"/>:</td>
            <td><input type="text" name="docSubClass" id="docSubClass"
                       value="<carlos:encode value='<%= formdata.getDocSubClass() %>' context="htmlAttribute"/>" style="width:330px">
                <div class="autocomplete_style" id="docSubClass_list"></div>
            </td>
        </tr>
        <tr>
            <td><label for="docDesc">Description:</label></td>
            <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                 runs. submitUpload and the server refuse a description longer than
                 Document.DESCRIPTION_MAX_LENGTH code points. --%>
            <td><input <% if (docerrors.containsKey("descmissing") || docerrors.containsKey("desctoolong")) {%>
                    class="warning" <%}%> type="text" name="docDesc" id="docDesc" size="30"
                    value="<carlos:encode value='<%= formdata.getDocDesc() %>' context="htmlAttribute"/>">
            <td>
        </tr>
        <tr>
            <td>Observation Date:</td>
            <td><input id="observationDate" name="observationDate"
                       type="text" value="<carlos:encode value='<%= formdata.getObservationDate() %>' context="htmlAttribute"/>"><a
                    id="obsdate"><img title="Calendar" src="<%= request.getContextPath() %>/images/cal.gif"
                                      alt="Calendar" border="0"/></a></td>
        </tr>
        <tr>
            <td>Added By:</td>
            <td><carlos:encode value='<%= EDocUtil.getProviderName(formdata.getDocCreator()) %>' context="html"/>
            </td>
        </tr>
        <tr>
            <td>Responsible Provider:</td>
            <td>
                <select name="responsibleId">
                    <option value="">---</option>
                    <% for (Map<String, String> pd : pdList) {
                        String selected = "";
                        if (formdata.getResponsibleId().equals(pd.get("providerNo"))) selected = "selected";
                    %>
                    <option value="<carlos:encode value='<%= pd.get("providerNo") %>' context="htmlAttribute"/>" <%=selected%>><carlos:encode value='<%= pd.get("lastName") %>' context="html"/>
                        , <carlos:encode value='<%= pd.get("firstName") %>' context="html"/>
                    </option>
                    <% } %>
                </select>
            </td>
        </tr>
        <tr>
            <td>Date Added/Updated:</td>
            <td><carlos:encode value='<%= lastUpdate %>' context="html"/>
            </td>
        </tr>
        <tr>
            <td><fmt:message key="dms.addDocument.formContentAddedUpdated"/>:</td>
            <td><carlos:encode value='<%= formdata.getContentDateTime() %>' context="html"/>
            </td>
        </tr>
        <tr>
            <td><label for="source">Source Author:</label></td>
            <td><input type="text" id="source" name="source" size="15"
                       value="<carlos:encode value='<%= StringUtils.trimToEmpty(formdata.getSource()) %>' context="htmlAttribute"/>"/></td>
        </tr>
        <tr>
            <td>Source Facility:</td>
            <td><input type="text" name="sourceFacility" size="15"
                       value="<carlos:encode value='<%= StringUtils.trimToEmpty(formdata.getSourceFacility()) %>' context="htmlAttribute"/>"/>
            </td>
        </tr>
        <% if (EDocUtil.isProviderModule(module)) {%>
        <tr>
            <td>Public?</td>
            <td><input type="checkbox" name="docPublic"
                    <%="checked".equals(formdata.getDocPublic()) ? "checked" : ""%> value="checked"></td>
        </tr>
        <%}%>
        <tr>
            <td>File Name:</td>
            <td>
                <div style="width: 300px; overflow: hidden; text-overflow: ellipsis;"><carlos:encode value='<%= fileName %>' context="html"/>
                </div>
        </tr>
        <tr>
            <td>Restricted to program:</td>
            <td>
                <%=formdata.isRestrictToProgram()%>
            </td>
        </tr>

        <tr>
            <td>Date Received:</td>
            <td><input id="receivedDate" name="receivedDate"
                       type="text" value="<carlos:encode value='<%= formdata.getReceivedDate() %>' context="htmlAttribute"/>"><a
                    id="rdate"><img title="Calendar" src="<%= request.getContextPath() %>/images/cal.gif"
                                    alt="Calendar" border="0"/></a></td>
        </tr>

        <tr>
            <td>Abnormal Result(s):</td>
            <td><input type="checkbox" name="abnormal"
                    <carlos:encode value='<%= formdata.getAbnormal() + " " %>' context="htmlAttribute"/> value="checked"></td>
        </tr>

        <tr>
            <% boolean updatableContent = false; %>
            <oscar:oscarPropertiesCheck property="ALLOW_UPDATE_DOCUMENT_CONTENT" value="true" defaultVal="false">
                <% updatableContent = true; %>
            </oscar:oscarPropertiesCheck>

            <td>
                <div style="<%=updatableContent==true?"":"visibility: hidden"%>">
                    <label for="replacementDocFile">File: <span class="comment">(blank to keep file)</span></label>
                </div>
            </td>
            <td>
                <div style="<%=updatableContent==true?"":"visibility: hidden"%>">
                    <input type="file" id="replacementDocFile" name="docFile" size="20" <%= editBaseline != null && editBaseline.content().isEmpty() ? "disabled" : "" %>
                            <% if (docerrors.containsKey("uploaderror")) {%> class="warning"
                            <%}%>>
                </div>
            </td>

        </tr>
        <tr>
            <td colspan=2>
                <%
                    boolean reviewedByMe = false;
                    if (formdata.getReviewerId() != null && !formdata.getReviewerId().equals("")) {
                        if (formdata.getReviewerId().equals(user_no)) {
                            reviewedByMe = true;
                        }
                %>
                Reviewed: &nbsp; <carlos:encode value='<%= EDocUtil.getProviderName(formdata.getReviewerId()) %>' context="html"/>
                &nbsp; [<%=formdata.getReviewDateTime()%>]
                <% } %>
                <%
                    for (DocumentExtraReviewer der : extraReviewers) {
                        if (der.getReviewerProviderNo().equals(user_no)) {
                            reviewedByMe = true;
                        }
                %>
                <br/>
                Reviewed: &nbsp; <carlos:encode value='<%= EDocUtil.getProviderName(der.getReviewerProviderNo()) %>' context="html"/>
                &nbsp; [<%=der.getReviewDateTime()%>]
                <% } %>

                <%if (!reviewedByMe) { %>
                <br/>
                <input type="button" value="Reviewed" title="Click to set Reviewed" <%= editBaseline != null && editBaseline.content().isEmpty() ? "disabled" : "" %> onclick="reviewed(this);"/>
                <% } %>
            </td>
        </tr>
        <tr>
            <td colspan=2>
                <p>&nbsp;</p>
                <center>
                    <input type="submit" name="Submit" value="Update" <%=("".equals(editDocumentNo)?"disabled":"") %>>
                    <input type="button" value="Cancel" onclick="window.close();">
                </center>
            </td>
        </tr>
    </table>
</form>
    <script type="text/javascript">
        Calendar.setup({
            inputField: "observationDate",
            ifFormat: "%Y/%m/%d",
            showsTime: false,
            button: "obsdate",
            singleClick: true,
            step: 1
        });
        Calendar.setup({
            inputField: "receivedDate",
            ifFormat: "%Y/%m/%d",
            showsTime: false,
            button: "rdate",
            singleClick: true,
            step: 1
        });
    </script>
</div>
</body>
</html>
