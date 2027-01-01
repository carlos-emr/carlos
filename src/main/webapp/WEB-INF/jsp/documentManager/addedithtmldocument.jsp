<%--
    SPDX-License-Identifier: GPL-3.0-or-later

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

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ page
        import="java.util.*, io.github.carlos_emr.*, io.github.carlos_emr.carlos.util.*, io.github.carlos_emr.carlos.providers.data.ProviderData, io.github.carlos_emr.carlos.utility.SpringUtils, io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.EDocUtil" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.EDoc" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Document" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%
    String mode = "";
    if (request.getAttribute("mode") != null) {
        mode = (String) request.getAttribute("mode");
    } else if (request.getParameter("mode") != null) {
        mode = request.getParameter("mode");
    }

    String editDocumentNo = "";
    if (request.getAttribute("editDocumentNo") != null) {
        editDocumentNo = (String) request.getAttribute("editDocumentNo");
        mode = editDocumentNo;
    } else if (request.getParameter("editDocumentNo") != null) {
        editDocumentNo = request.getParameter("editDocumentNo");
        mode = editDocumentNo;
    } else if (request.getParameter("documentNo") != null) {
        editDocumentNo = request.getParameter("documentNo");
        mode = editDocumentNo;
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

    CarlosProperties props = CarlosProperties.getInstance();
    String defaultType = props.getProperty("eDocAddTypeDefault", "");
    String defaultDesc = "Enter Title"; //if defaultType isn't defined, this value is used for the title/description

    Hashtable linkhtmlerrors = new Hashtable();
    if (request.getAttribute("linkhtmlerrors") != null) {
        linkhtmlerrors = (Hashtable) request.getAttribute("linkhtmlerrors");
    }

    String lastUpdate = "", fileName = "";
    boolean oldDoc = true;
    AddEditDocument2Form formdata = new AddEditDocument2Form();
    if (request.getAttribute("completedForm") != null) {
        formdata = (AddEditDocument2Form) request.getAttribute("completedForm");
        oldDoc = editDocumentNo != null && editDocumentNo.matches("[1-9][0-9]*");
        lastUpdate = EDocUtil.getDmsDateTime();
    } else if ((editDocumentNo != null) && (!editDocumentNo.isEmpty())) {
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
        formdata.setSource(currentDoc.getSource());
        formdata.setSourceFacility(currentDoc.getSourceFacility());
        formdata.setObservationDate(currentDoc.getObservationDate());
        formdata.setReviewerId(currentDoc.getReviewerId());
        formdata.setReviewDateTime(currentDoc.getReviewDateTime());
        formdata.setContentDateTime(currentDoc.getContentDateTimeDisplay(EDocUtil.CONTENT_DATETIME_FORMAT));
        formdata.setHtml(currentDoc.getHtml());
        lastUpdate = currentDoc.getDateTimeStamp();
        fileName = currentDoc.getFileName();
    } else {
        formdata.setFunction(module);  //"module" and "function" are the same
        formdata.setFunctionId(moduleid);
        formdata.setDocType(defaultType);
        formdata.setDocDesc(defaultType.equals("") ? defaultDesc : defaultType);
        formdata.setDocCreator(user_no);
        formdata.setObservationDate(UtilDateUtilities.DateToString(new Date(), "yyyy/MM/dd"));
        lastUpdate = "--";
        oldDoc = false;
    }

    request.setAttribute("htmlFormAction", oldDoc ? "updateHtmlDocument" : "addHtmlDocument");
    List<Map<String, String>> pdList = new ProviderData().getProviderList();
    String effectiveModule = formdata.getFunction() != null && !formdata.getFunction().isEmpty()
            ? formdata.getFunction() : module;
    ArrayList<String> doctypes = EDocUtil.getDoctypes(effectiveModule);
    String selectedDocType = formdata.getDocType() == null ? "" : formdata.getDocType();
    formdata.setDocType(selectedDocType);
    if (request.getAttribute("completedForm") != null && !selectedDocType.isEmpty()
            && !doctypes.contains(selectedDocType)) {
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
%>

<!DOCTYPE HTML>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>Edit Document</title>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
    <!-- Prototype.js/Scriptaculous removed — using vanilla JS (Phase 1c migration) -->

    <link rel="stylesheet" type="text/css"
          href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css"/>
    <link rel="stylesheet" type="text/css" media="all"
          href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>
    <style type="text/css">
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

        function prepare() {
            // Vanilla autocomplete replacing Autocompleter.Local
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
        }

        function submitUpload(object) {
            object.Submit.disabled = true;
            var ans = true;
            // document.docdesc counts code points (utf8mb4), as Array.from does; AddEditHtmlController
            // refuses a longer description too, and that is the check that holds.
            if (Array.from(object.docDesc.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '')).length > <%= Document.DESCRIPTION_MAX_LENGTH %>) {
                alert('${carlos:forJavaScript(msgDescriptionTooLongText)}');
                object.docDesc.focus();
                ans = false;
            }
            if (ans && object.reviewerId.value != "") {
                ans = confirm("Re-submitting this HTML will remove reviewer information. Confirm?");
            }
            if (ans && !validDate("observationDate")) {
                alert("Invalid Date: must be in format yyyy/mm/dd");
                ans = false;
            }
            object.Submit.disabled = false;
            return ans;
        }

        function checkDefaultValue(object) {
            //selectBoxType = object.form.docType
            //var selectedType = selectBoxType.options[selectBoxType.selectedIndex].value;
            if ((object.value == "<%= defaultDesc%>") || (object.value == "<%= defaultType%>")) {
                object.value = "";
            }
        }

        function checkSel(sel) {
            theForm = sel.form;
            if ((theForm.docDesc.value == "") || (theForm.docDesc.value == "<%= defaultDesc%>")) {
                theForm.docDesc.value = theForm.docType.value;
                theForm.docDesc.focus();
                theForm.docDesc.select();
            }
        }

        function reviewed(ths) {
            var thisForm = ths.form;
            // The server decides the review mode; validation and confirmation must still run.
            thisForm.reviewDoc.value = true;
            if (submitUpload(thisForm) && thisForm.reportValidity()) {
                thisForm.submit();
            } else {
                thisForm.reviewDoc.value = false;
            }
        }

        var docSubClassList = [
            <% for (int i=0; i<subClasses.size(); i++) { %>
            "<carlos:encode value='<%= subClasses.get(i) %>' context='javaScript'/>"<%=(i<subClasses.size()-1)?",":""%>
            <% } %>
        ];

        function newDocType() {
            var newOpt = prompt("Please enter new document type:", "");
            if (newOpt === null) {
                return;
            }
            if (newOpt !== "") {
                document.getElementById("docType").options[document.getElementById("docType").length] = new Option(newOpt, newOpt);
                document.getElementById("docType").options[document.getElementById("docType").length - 1].selected = true;
            } else {
                alert("Invalid entry");
            }
        }

    </script>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
</head>
<body class="mainbody" onLoad="prepare();">
<div class="maindiv">
    <div class="maindivheading">&nbsp;&nbsp;&nbsp; Edit Document</div>
    <%-- Lists linkhtmlerrors --%> <% for (Enumeration errorkeys = linkhtmlerrors.keys(); errorkeys.hasMoreElements(); ) {%>
    <font class="warning">Error: <fmt:message key="<%=(String) linkhtmlerrors.get(errorkeys.nextElement())%>"/></font><br/>
    <% } %> <form action="${pageContext.request.contextPath}/documentManager/${htmlFormAction}" method="POST"
                       enctype="multipart/form-data" class="form"
                       onsubmit="return submitUpload(this);">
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
    <input type="hidden" name="docCreator"
           value="<carlos:encode value='<%= formdata.getDocCreator() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="reviewerId" value="<carlos:encode value='<%= formdata.getReviewerId() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="reviewDateTime" value="<carlos:encode value='<%= formdata.getReviewDateTime() %>' context="htmlAttribute"/>"/>
    <input type="hidden" name="reviewDoc" value="false"/>

    <table width="100%" height="100%" class="layouttable">
        <tr>
            <td width="180px">Type:</td>
            <td>
                <select id="docType" name="docType" style="width: 160">
                    <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                    <% for (int i = 0; i < doctypes.size(); i++) {
                        String doctype = doctypes.get(i); %>
                    <option value="<carlos:encode value='<%= doctype %>' context="htmlAttribute"/>" <%=(formdata.getDocType().equals(doctype)) ? " selected" : ""%>><carlos:encode value='<%= doctype %>' context="html"/>
                    </option>
                    <%}%>
                </select>
                <input id="docTypeinput" type="button" size="20" onClick="newDocType();"
                       value="<fmt:message key="dms.documentEdit.formAddNewDocType"/> "/>
            </td>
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
            <td><input type="text" name="docSubClass" id="docSubClass" value="<carlos:encode value='<%= formdata.getDocSubClass() %>' context="htmlAttribute"/>"
                       style="width:330px">
                <div class="autocomplete_style" id="docSubClass_list"></div>
            </td>
        </tr>
        <tr>
            <td><label for="docDesc">Description:</label></td>
            <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                 runs. submitUpload and the server refuse a description longer than
                 Document.DESCRIPTION_MAX_LENGTH code points. --%>
            <td><input <% if (linkhtmlerrors.containsKey("descmissing") || linkhtmlerrors.containsKey("desctoolong")) {%>
                    class="warning" <%}%> type="text" name="docDesc" id="docDesc" size="30"
                    onfocus="checkDefaultValue(this)" value="<carlos:encode value='<%= formdata.getDocDesc() %>' context="htmlAttribute"/>"></td>
        </tr>
        <tr>
            <td>Added By:</td>
            <td><carlos:encode value='<%= EDocUtil.getProviderName(formdata.getDocCreator()) %>' context='html'/>
            </td>
        </tr>
        <tr>
            <td>Responsible Provider:</td>
            <td>
                <select name="responsibleId">
                    <option value="">---</option>
                    <% for (Map pd : pdList) {
                        String selected = "";
                        if (formdata.getResponsibleId().equals(pd.get("providerNo"))) selected = "selected";
                    %>
                    <option value="<carlos:encode value='<%= String.valueOf(pd.get("providerNo")) %>' context="htmlAttribute"/>" <%=selected%>><carlos:encode value='<%= String.valueOf(pd.get("lastName")) %>' context="html"/>
                        , <carlos:encode value='<%= String.valueOf(pd.get("firstName")) %>' context="html"/>
                    </option>
                    <% } %>
                </select>
            </td>
        </tr>
        <tr>
            <td>Date Added/Updated:</td>
            <td><%=lastUpdate%>
            </td>
        </tr>
        <tr>
            <td><fmt:message key="dms.addDocument.formContentAddedUpdated"/>:</td>
            <td><carlos:encode value='<%= formdata.getContentDateTime() %>' context='html'/>
            </td>
        </tr>
        <tr>
            <td>Source Author:</td>
            <td><input type="text" name="source" size="15" value="<carlos:encode value='<%= formdata.getSource() %>' context='htmlAttribute'/>"/></td>
        </tr>
        <tr>
            <td>Source Facility:</td>
            <td><input type="text" name="sourceFacility" size="15" value="<carlos:encode value='<%= formdata.getSourceFacility() %>' context='htmlAttribute'/>"/></td>
        </tr>
        <tr>
            <td>Observation Date <font class="comment">(yyyy/mm/dd):</font></td>
            <td><input type="text" name="observationDate"
                       id="observationDate" value="<carlos:encode value='<%= formdata.getObservationDate() %>' context='htmlAttribute'/>"><a
                    id="obsdate"><img title="Calendar" src="<%= request.getContextPath() %>/images/cal.gif"
                                      alt="Calendar" border="0"/></a></td>
        </tr>
        <% if (EDocUtil.isProviderModule(effectiveModule)) {%>
        <tr>
            <td>Public?</td>
            <td><input type="checkbox" name="docPublic"
                    <%="checked".equals(formdata.getDocPublic()) ? "checked" : ""%> value="checked"></td>
        </tr>
        <% }
            if (oldDoc) { %>
        <tr>
            <td colspan="2">
                <% if (formdata.getReviewerId() != null && !formdata.getReviewerId().equals("")) { %>
                Reviewed: &nbsp; <carlos:encode value='<%= EDocUtil.getProviderName(formdata.getReviewerId()) %>' context='html'/>
                &nbsp; [<%=formdata.getReviewDateTime()%>]
                <% } else { %>
                <input type="button" value="Reviewed" title="Click to set Reviewed" <%= editBaseline != null && editBaseline.content().isEmpty() ? "disabled" : "" %> onclick="reviewed(this);"/>
                <% } %>
            </td>
        </tr>
        <% } %>
        <tr>
            <td colspan="2">Html:</td>
        </tr>
        <tr>
            <td colspan="2">
			    <textarea name="html" <% if (linkhtmlerrors.containsKey("uploaderror") || linkhtmlerrors.containsKey("urlmissing")) {%>
                          class="warning" <%}%> wrap="off" style="width: 98%; height: 200px;"><carlos:encode value='<%= formdata.getHtml() %>' context='html'/></textarea>
            </td>
        </tr>
    </table>
    <center>
        <div><input type="submit" name="Submit" value="Submit"><input
                type="button" value="Cancel" onclick="window.close();"></div>
    </center>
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
    </script>
</div>
</body>
</html>
