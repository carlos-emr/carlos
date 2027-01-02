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
<%-- What Help opens for the whole clinic: a web site or a text of the clinic. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.resourcebaseurl.headingWebsite" var="headingWebsiteLabel"/>
<fmt:message key="admin.resourcebaseurl.headingDetails" var="headingDetailsLabel"/>
<fmt:message key="admin.resourcebaseurl.formBaseUrlExample" var="baseUrlExample"/>
<fmt:message key="admin.resourcebaseurl.btnSave" var="btnSaveLabel"/>
<fmt:message key="admin.resourcebaseurl.msgWarning" var="msgWarning"/>
<fmt:message key="admin.resourcebaseurl.msgGood" var="msgGood"/>
<fmt:message key="admin.resourcebaseurl.msgCharacterLimit" var="msgCharacterLimit"/>
<fmt:message key="admin.resourcebaseurl.msgCharacterCount" var="msgCharacterCount"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.resourcebaseurl.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/toastui/toastui-editor.min.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/library/toastui/toastui-editor-all.min.js" defer="defer"/>
    <carlos:script src="/js/admin/helpLink.js" defer="defer"/>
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

<div class="container-fluid" data-start="admin.helpLink"
     data-details="${carlos:forHtmlAttribute(details)}"
     data-msg-warning="${carlos:forHtmlAttribute(msgWarning)}"
     data-msg-good="${carlos:forHtmlAttribute(msgGood)}"
     data-msg-character-limit="${carlos:forHtmlAttribute(msgCharacterLimit)}"
     data-msg-character-count="${carlos:forHtmlAttribute(msgCharacterCount)}">

    <h3><fmt:message key="admin.admin.btnBaseURLSetting"/></h3>

    <c:if test="${websiteSaved}">
        <div class="alert alert-success">
            <strong><fmt:message key="admin.resourcebaseurl.msgSuccess"/></strong> <fmt:message key="admin.resourcebaseurl.msgHelpSaved"/>
        </div>
    </c:if>
    <c:if test="${detailsSaved}">
        <div class="alert alert-success">
            <strong><fmt:message key="admin.resourcebaseurl.msgSuccess"/></strong> <fmt:message key="admin.resourcebaseurl.msgHelpDetailsSaved"/>
        </div>
    </c:if>
    <c:if test="${detailsTooLong}">
        <div class="alert alert-danger" role="alert">
            <strong><fmt:message key="admin.resourcebaseurl.msgWarning"/></strong> <fmt:message key="admin.resourcebaseurl.msgCharacterLimit"/>
        </div>
    </c:if>

    <div class="row card card-body bg-body-tertiary" id="websiteDiv">
        <div class="col-md-1">
            <input type="radio" name="helpOption" class="helpOption" value="website" data-on-change="admin.helpLink.choice"
                   <c:if test="${details eq null}">checked</c:if>
                   aria-label="${carlos:forHtmlAttribute(headingWebsiteLabel)}">
        </div>

        <div class="col-md-8">
            <form method="post" id="websiteForm" action="${pageContext.request.contextPath}/admin/ResourceBaseUrlWebsiteSave" class="d-flex flex-wrap align-items-center gap-2">
                <h4><fmt:message key="admin.resourcebaseurl.headingWebsite"/></h4>
                <input type="text" name="resource_baseurl" style="width:100%;margin-bottom:10px"
                       placeholder="${carlos:forHtmlAttribute(baseUrlExample)}"
                       value="${carlos:forHtmlAttribute(website)}">
                <div class="col-md-8">
                    <input type="submit" class="btn float-end" id="websiteSave" value="${carlos:forHtmlAttribute(btnSaveLabel)}">
                </div>
            </form>
        </div>
    </div>

    <h4 class="text-muted text-center"><em><fmt:message key="admin.resourcebaseurl.msgOr"/></em></h4>

    <div class="row card card-body bg-body-tertiary" id="detailsDiv">
        <div class="col-md-1">
            <input type="radio" name="helpOption" class="helpOption" value="details" data-on-change="admin.helpLink.choice"
                   <c:if test="${details ne null}">checked</c:if>
                   aria-label="${carlos:forHtmlAttribute(headingDetailsLabel)}">
        </div>

        <div class="col-md-8">
            <form method="post" id="detailsForm" action="${pageContext.request.contextPath}/admin/ResourceBaseUrlDetailsSave">
                <h4><fmt:message key="admin.resourcebaseurl.headingDetails"/></h4>
                <input type="hidden" name="resource_helpHtml" id="resource_helpHtml_hidden"/>
                <div id="resource_helpHtml_editor" style="width:100%;min-height:160px"></div>
                <div class="col-md-8" style="padding-left:0px;padding-right:0px;">
                    <div class="col-md-6" id="chars">
                        <div class='alert alert-plain'><fmt:message key="admin.resourcebaseurl.msgCharacterLimit"/></div>
                    </div>
                    <input type="submit" class="btn float-end" id="detailsSave" value="${carlos:forHtmlAttribute(btnSaveLabel)}">
                </div>
            </form>
        </div>
    </div>

</div>

</body>
</html>
