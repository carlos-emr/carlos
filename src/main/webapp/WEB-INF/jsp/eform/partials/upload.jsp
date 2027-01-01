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
<!DOCTYPE html>
<%@ page import="io.github.carlos_emr.carlos.eform.*, java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.eform.EFormUtil" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib prefix="c" uri="jakarta.tags.core" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script src="${pageContext.request.contextPath}/js/global.js"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
        <link href="<%=request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.css" rel="stylesheet">

        <style>
            body {
                background-color: #f5f5f5;
            }

            .uploadEformTitle {
                display: inline-block;
            }
        </style>
    <link rel="stylesheet" href="<carlos:encode value='<%= request.getContextPath() %>' context="htmlAttribute"/>/css/fontawesome-all.min.css">
    <script type="text/javascript" src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

    </head>

    <body>

    <c:if test="${ not empty status }">
        <div class="alert alert-success">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <strong>Success!</strong> Your eform was uploaded.
        </div>

        <script>
            window.top.location.href = "<%=request.getContextPath()%>/administration?show=Forms${param.scheduleNav eq '1' ? '&scheduleNav=1' : ''}";
        </script>
    </c:if>


    <form action="${pageContext.request.contextPath}/eform/uploadHtml" method="POST" onsubmit="return checkFormAndDisable()"
               enctype="multipart/form-data">
        <c:if test="${param.scheduleNav eq '1'}">
            <input type="hidden" name="scheduleNav" value="1"/>
        </c:if>
<%--
    Why the upload was refused. No other place says it, so the alert must never
    be hidden while it holds a message.

    The messages can hold the submitted file name, so they are encoded.
--%><c:if test="${not empty actionErrors}">
    <div class="alert alert-danger" role="alert">
        <carlos:messages value="${actionErrors}" cssClass="action-errors mb-0"/>
    </div>
</c:if>

        <div class='uploadEformTitle'>
            <fmt:message key="eform.uploadhtml.formName"/> <span class="text-danger textExists" style='display:none;'>Name already exists</span><br>
            <input type="text" name="formName" size="30" class="check" value="${carlos:forHtmlAttribute(uploadForm.formName())}" required>
        </div>

        <div class='uploadEformTitle'>
            <fmt:message key="eform.uploadhtml.formSubject"/><br>
            <input type="text" name="formSubject" size="30" value="${carlos:forHtmlAttribute(uploadForm.formSubject())}">
        </div>

        <div class='uploadEformTitle'>
            <fmt:message key="eform.uploadhtml.btnRoleType"/><br>
            <select name="roleType">
                <option value="" ${empty uploadForm or empty uploadForm.roleType() ? 'selected' : ''}>- select one -</option>
                <% ArrayList<String> roleList = EFormUtil.listSecRole();
                    Object submittedUpload = request.getAttribute("uploadForm");
                    String selectedRole = submittedUpload instanceof io.github.carlos_emr.carlos.eform.web.EFormUploadForm
                            ? ((io.github.carlos_emr.carlos.eform.web.EFormUploadForm) submittedUpload).roleType() : null;
                    for (int i = 0; i < roleList.size(); i++) {
                        if (selectedRole != null && !selectedRole.isEmpty() && selectedRole.equals(roleList.get(i))) {
                %>

                <%-- Role names are administrator-entered text: encode them for each context (#4184). --%>
                <option value="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(roleList.get(i)) %>" selected><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(roleList.get(i)) %>
                </option>

                <% } else { %>

                <%-- Role names are administrator-entered text: encode them for each context (#4184). --%>
                <option value="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(roleList.get(i)) %>"><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(roleList.get(i)) %>
                </option>

                <% } } %>
            </select>
        </div>

        <div class='uploadEformTitle'>
            <div class="form-check">
                <input type="checkbox" class="form-check-input" name="showLatestFormOnly" id="showLatestFormOnly" value="true" ${not empty uploadForm and uploadForm.showLatestFormOnly() ? 'checked' : ''}/>
                <label class="form-check-label" for="showLatestFormOnly"><fmt:message key="eform.uploadhtml.showLatestFormOnly"/></label>
            </div>
            <div class="form-check">
                <input type="checkbox" class="form-check-input" name="patientIndependent" id="patientIndependent" value="true" ${not empty uploadForm and uploadForm.patientIndependent() ? 'checked' : ''}/>
                <label class="form-check-label" for="patientIndependent"><fmt:message key="eform.uploadhtml.patientIndependent"/></label>
            </div>
        </div>

        <input type="file" name="formHtml" id="formHtml" class="check" size="50" required>
        <span style="color:red;">
								         <i class="fa-solid fa-triangle-exclamation"
                                            title="<fmt:message key="global.uploadWarningBody"/>"></i>
								        </span>


        <input type="submit" name="subm" class="btn btn-primary upload"
               value="<fmt:message key="eform.uploadhtml.btnUpload"/>" disabled>

    </form>

    <fmt:message key="eform.uploadhtml.msgFileMissing" var="fileMissingMsg"/>
    <fmt:message key="eform.uploadimages.processing" var="processingMsg"/>
    <div style="font-size:0; line-height:0">&nbsp;</div>

    <script>
        function checkFormAndDisable() {
            if (document.forms[0].formHtml.value === "") {
                alert("${carlos:forJavaScript(fileMissingMsg)}");
                return false;
            }

            document.forms[0].subm.value = "${carlos:forJavaScript(processingMsg)}";
            document.forms[0].subm.disabled = true;
            return true;
        }

        $(document).ready(function () {
            $(".check").on("change", validate).keyup(validate);
        });

        function validate() {
            var v = $(this).val();
            var id = $(this).attr("id");
            var formHtml = $("#formHtml").val();

            var inputCheck = checkRow(v);

            if (v != "" && inputCheck == "" && formHtml != "") {
                $('.upload').removeAttr("disabled");
                $('.upload').addClass("btn-success");
                $('.textExists').hide();
            } else if (inputCheck == "exists") {
                $('.upload').attr("disabled", "disabled");
                $('.upload').removeClass("btn-success");
                $('.textExists').show();
            } else {
                $('.upload').attr("disabled", "disabled");
                $('.upload').removeClass("btn-success");
                $('.textExists').hide();
            }
        }

        function checkRow(textInput) {
            var result = "";
            window.parent.$('#eformTbl tbody').find('tr').each(function () {

                if ($('td:nth(1)', $(this)).attr("title") === textInput) {
                    result = "exists";
                    return false;
                }
            });

            return result
        }
    </script>
    </body>
</html>
