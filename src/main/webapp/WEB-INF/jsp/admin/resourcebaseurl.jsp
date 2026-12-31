<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Modifications by CARLOS Contributors, 2026.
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
<%@ page import="java.util.*, io.github.carlos_emr.*, java.lang.*"
         errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.utility.HelpHtmlSanitizer" %>
<%@ page import="jakarta.servlet.http.HttpServletResponse" %>
<%@ page import="org.springframework.transaction.PlatformTransactionManager" %>
<%@ page import="org.springframework.transaction.TransactionDefinition" %>
<%@ page import="org.springframework.transaction.support.TransactionTemplate" %>


<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%!
    private static final Object HELP_SETTING_WRITE_LOCK = new Object();
%>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%
    UserPropertyDAO propertyDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
    String websiteProperty = "resource_baseurl";
    String detailsProperty = "resource_helpHtml";
    UserProperty upUrl = propertyDao.getProp(websiteProperty);
    UserProperty upHtml = propertyDao.getProp(detailsProperty);

    Properties oscarVariables = CarlosProperties.getInstance();

    String checkedWebsite = "";
    String checkedDetails = "";

    //get value from property
    String resource_baseurl_value = oscarVariables.getProperty("resource_base_url");
    String resource_helpHtml_value = "";

    if (upUrl != null) {
        //update with value from property table
        resource_baseurl_value = upUrl.getValue();
        checkedWebsite = "checked";
    } else if (upHtml != null) {
        //update with value from property table
        resource_helpHtml_value = HelpHtmlSanitizer.sanitizeForStorage(upHtml.getValue());
        checkedDetails = "checked";
    } else {
        checkedWebsite = "checked";
        checkedDetails = "";
    }

    boolean saveWebsite = request.getParameter("websiteSave") != null;
    boolean saveDetails = !saveWebsite && request.getParameter("detailsSave") != null;
    String websiteValue = request.getParameter(websiteProperty);
    String sanitizedHelpHtml = saveDetails
            ? HelpHtmlSanitizer.sanitizeForStorage(request.getParameter(detailsProperty)) : "";
    boolean helpHtmlTooLong = saveDetails && !HelpHtmlSanitizer.fitsInStorage(sanitizedHelpHtml);
    if (helpHtmlTooLong) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
    } else if (saveWebsite || saveDetails) {
        String selectedProperty = saveWebsite ? websiteProperty : detailsProperty;
        String otherProperty = saveWebsite ? detailsProperty : websiteProperty;
        String selectedValue = saveWebsite ? websiteValue : sanitizedHelpHtml;
        TransactionTemplate updateHelp = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        updateHelp.setIsolationLevel(TransactionDefinition.ISOLATION_SERIALIZABLE);
        // H2 permits disjoint inserts when neither setting row exists, even at SERIALIZABLE.
        synchronized (HELP_SETTING_WRITE_LOCK) {
            updateHelp.executeWithoutResult(status -> {
                if (selectedValue == null) {
                    propertyDao.delete(propertyDao.getProp(selectedProperty));
                } else {
                    propertyDao.saveProp(selectedProperty, selectedValue);
                }
                propertyDao.delete(propertyDao.getProp(otherProperty));
            });
        }
    }

    if (saveWebsite) {
        checkedWebsite = "checked";
        checkedDetails = "";
        resource_helpHtml_value = "";
        resource_baseurl_value = websiteValue;
    } else if (saveDetails) {
        checkedWebsite = "";
        checkedDetails = "checked";

        resource_helpHtml_value = sanitizedHelpHtml;
    }

%>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.resourcebaseurl.title"/></title>


    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <link rel="stylesheet" type="text/css" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">
    <link href="<%=request.getContextPath() %>/library/toastui/toastui-editor.min.css" rel="stylesheet">

    <style>
        .info {
            background-color: #d9edf7;
        }

        .alert-plain {
            color: #333;
            background-color: #f2f2f2;
            border: 0;
        }
    </style>
</head>
<body>

<div class="container-fluid">

    <h3><fmt:message key="admin.admin.btnBaseURLSetting"/></h3>

    <%if (saveWebsite) {%>
    <div class="alert alert-success">
        <strong><fmt:message key="admin.resourcebaseurl.msgSuccess"/></strong> <fmt:message key="admin.resourcebaseurl.msgHelpSaved"/>
    </div>
    <%}%>

    <%if (helpHtmlTooLong) {%>
    <div class="alert alert-danger" role="alert">
        <strong><fmt:message key="admin.resourcebaseurl.msgWarning"/></strong> <fmt:message key="admin.resourcebaseurl.msgCharacterLimit"/>
    </div>
    <%} else if (saveDetails) {%>
    <div class="alert alert-success">
        <strong><fmt:message key="admin.resourcebaseurl.msgSuccess"/></strong> <fmt:message key="admin.resourcebaseurl.msgHelpDetailsSaved"/>
    </div>
    <%}%>

    <!-- Help Link - Website -->
    <div class="row card card-body bg-body-tertiary" id="websiteDiv" style="background-color:">
        <div class="col-md-1" style="background-color:">
            <input type="radio" name="helpOption" class="helpOption" value="website" aria-labelledby="websiteHeading" <%=checkedWebsite%>>
        </div><!-- col-md-2 -->

        <div class="col-md-8" style="background-color:">
            <form method="post" name="baseurl" id="websiteForm" action="${pageContext.request.contextPath}/admin/ResourceBaseUrl" class="d-flex flex-wrap align-items-center gap-2">

                <h4 id="websiteHeading"><fmt:message key="admin.resourcebaseurl.headingWebsite"/></h4>
                <!--<fmt:message key="admin.resourcebaseurl.formBaseUrl"/><br>-->
                <input type="text" name="resource_baseurl" aria-labelledby="websiteHeading" style="width:100%;margin-bottom:10px"
                       placeholder="<fmt:message key="admin.resourcebaseurl.formBaseUrlExample"/>"
                       value="<%if(resource_baseurl_value!=null){ out.print(SafeEncode.forHtmlAttribute(resource_baseurl_value));}%>">
                <div class="col-md-8">
                    <input type="submit" class="btn float-end" name="websiteSave" id="websiteSave"
                           value="<fmt:message key="admin.resourcebaseurl.btnSave"/>">
                </div>

            </form>
        </div><!-- col-md-8 -->
    </div>

    <h4 class="text-muted text-center"><em><fmt:message key="admin.resourcebaseurl.msgOr"/></em></h4>

    <!-- Help Link - Details -->
    <div class="row card card-body bg-body-tertiary" id="detailsDiv">
        <div class="col-md-1" style="background-color:">
            <input type="radio" name="helpOption" class="helpOption" value="details" aria-labelledby="detailsHeading" <%=checkedDetails%>>
        </div><!-- col-md-2 -->

        <div class="col-md-8" style="background-color:">
            <form method="post" name="baseurl" id="detailsForm" action="${pageContext.request.contextPath}/admin/ResourceBaseUrl">
                <h4 id="detailsHeading"><fmt:message key="admin.resourcebaseurl.headingDetails"/></h4>
                <input type="hidden" name="resource_helpHtml" id="resource_helpHtml_hidden"/>
                <div id="resource_helpHtml_editor" style="width:100%;min-height:160px"></div>
                <div class="col-md-8" style="padding-left:0px;padding-right:0px;">
                    <div class="col-md-6" id="chars">
                        <div class='alert alert-plain'><fmt:message key="admin.resourcebaseurl.msgCharacterLimit"/></div>
                    </div>
                    <input type="submit" class="btn float-end" name="detailsSave" id="detailsSave"
                           value="<fmt:message key="admin.resourcebaseurl.btnSave"/>">
                </div>
            </form>
        </div><!-- col-md-8 -->
    </div>

</div><!-- container fluid -->

<script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
<script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
<script src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
<script src="<%=request.getContextPath() %>/library/dompurify/purify.min.js"></script>
<carlos:script src="/js/carlosPage.js"/>
<script src="<%=request.getContextPath() %>/library/toastui/toastui-editor-all.min.js"></script>

<script>
    var Editor = toastui.Editor;
    var editor = new Editor({
        el: document.querySelector('#resource_helpHtml_editor'),
        height: '200px',
        initialEditType: 'wysiwyg',
        usageStatistics: false,
        initialValue: '',
        hideModeSwitch: true,
        toolbarItems: [['bold', 'italic', 'strike'], ['ul', 'ol'], ['link']],
        customHTMLSanitizer: function(html) {
            return carlosPage.clean(html);
        }
    });

    <%-- Load existing HTML content into the editor (OWASP-encoded for JS context, cleaned by the editor) --%>
    <% if (resource_helpHtml_value != null && !resource_helpHtml_value.isEmpty()) { %>
    editor.setHTML('<carlos:encode value='<%= resource_helpHtml_value %>' context="javaScriptBlock"/>');
    <% } %>

    <%-- Sync editor content to hidden input before form submit --%>
    document.getElementById('detailsForm').addEventListener('submit', function() {
        document.getElementById('resource_helpHtml_hidden').value = editor.getHTML();
    });

    <%-- Character count on editor change --%>
    editor.on('change', function() {
        var html = editor.getHTML();
        var c = html.length;
        if (c > 2000) {
            $("#chars").html("<div class='alert'><strong><fmt:message key='admin.resourcebaseurl.msgWarning'/></strong> <fmt:message key='admin.resourcebaseurl.msgCharacterLimit'/>. <fmt:message key='admin.resourcebaseurl.msgCharacterCount'/> = " + c + "</div>");
            $("#detailsSave").prop("disabled", true);
        } else {
            $("#chars").html("<div class='alert alert-success'><strong><fmt:message key='admin.resourcebaseurl.msgGood'/></strong> <fmt:message key='admin.resourcebaseurl.msgCharacterLimit'/>. <fmt:message key='admin.resourcebaseurl.msgCharacterCount'/> = " + c + "</div>");
            $("#detailsSave").prop("disabled", false);
        }
    });

    helpOptionCheck();

    $(".helpOption").click(function () {
        helpOptionCheck();
    });

    function helpOptionCheck() {
        if ($("input[type='radio'].helpOption").is(':checked')) {

            option = $("input[type='radio'].helpOption:checked").val();

            if (option == "website") {
                $("#websiteForm :input").prop("disabled", false);
                $("#detailsSave").prop("disabled", true);

                $("#websiteDiv").addClass('info');
                $("#detailsDiv").removeClass('info');

                $("#websiteSave").addClass('btn-primary');
                $("#detailsSave").removeClass('btn-primary');

            } else {
                $("#websiteForm :input").prop("disabled", true);
                $("#detailsSave").prop("disabled", false);

                $("#websiteDiv").removeClass('info');
                $("#detailsDiv").addClass('info');

                $("#websiteSave").removeClass('btn-primary');
                $("#detailsSave").addClass('btn-primary');
            }
        }
    }


    $(document).ready(function () {
        // resizeIframe lives on the admin shell that frames this page. A page opened
        // standalone, or framed by a different shell, has no such function, and an
        // unguarded call throws out of the jQuery ready callback as
        // "parent.parent.resizeIframe is not a function" (reported on alpha10).
        if (parent && parent.parent && typeof parent.parent.resizeIframe === 'function') {
            parent.parent.resizeIframe($('html').height());
        }
    });
</script>
</body>
</html>
