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
<%--
    Purpose: Create or edit an HTML document and record review state.
    Parameters: page (AddEditHtmlViewModel populated by DocumentEditorController or AddEditHtmlController).
    @since 2006-07-27
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<fmt:message key="dms.error.descriptionTooLong" var="msgDescriptionTooLongText"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Edit Document</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/calendar/calendar.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/documentManager/addedithtmldocument.js" defer="defer"/>
    <style>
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
            margin: 0;
            padding: 2px;
            list-style: none;
        }

        .autocomplete_style ul li.selected {
            background-color: #ffa;
            text-decoration: underline;
        }

        .html-editor-table {
            width: 100%;
            height: 100%;
        }

        .html-editor-label-col {
            width: 180px;
        }

        .html-editor-doctype {
            width: 160px;
        }

        .html-editor-subclass {
            width: 330px;
        }

        .html-editor-textarea {
            width: 98%;
            height: 200px;
        }

        .html-editor-actions {
            text-align: center;
        }
    </style>
</head>
<body class="mainbody">
<div class="maindiv"
     data-start="documentManager.addEditHtml"
     data-settings="${carlos:forJsonAttribute(page.settings())}"
     data-msg-description-too-long="${carlos:forHtmlAttribute(msgDescriptionTooLongText)}">
    <div class="maindivheading">&nbsp;&nbsp;&nbsp; Edit Document</div>
    <c:forEach items="${page.errorKeys()}" var="errorKey">
        <span class="warning">Error: <fmt:message key="${errorKey}"/></span><br/>
    </c:forEach>
    <form action="${pageContext.request.contextPath}/documentManager/${carlos:forUriComponent(page.formAction())}"
          method="POST" enctype="multipart/form-data" class="form"
          data-on-submit="documentManager.addEditHtml.submit">
        <input type="hidden" name="contentRevision" value="${carlos:forHtmlAttribute(page.contentRevision())}"/>
        <input type="hidden" name="metadataRevision" value="${carlos:forHtmlAttribute(page.metadataRevision())}"/>
        <input type="hidden" name="function" value="${carlos:forHtmlAttribute(page.function())}"/>
        <input type="hidden" name="functionId" value="${carlos:forHtmlAttribute(page.functionId())}"/>
        <input type="hidden" name="functionid" value="${carlos:forHtmlAttribute(page.moduleId())}"/>
        <input type="hidden" name="documentNo" value="${carlos:forHtmlAttribute(page.editDocumentNo())}"/>
        <input type="hidden" name="docCreator" value="${carlos:forHtmlAttribute(page.docCreator())}"/>
        <input type="hidden" name="reviewerId" value="${carlos:forHtmlAttribute(page.reviewerId())}"/>
        <input type="hidden" name="reviewDateTime" value="${carlos:forHtmlAttribute(page.reviewDateTime())}"/>
        <input type="hidden" name="reviewDoc" value="false"/>

        <table class="layouttable html-editor-table">
            <tr>
                <td class="html-editor-label-col">Type:</td>
                <td>
                    <select id="docType" name="docType" class="html-editor-doctype">
                        <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                        <c:forEach items="${page.docTypes()}" var="doctype">
                            <option value="${carlos:forHtmlAttribute(doctype)}"<c:if test="${page.docType() eq doctype}"> selected="selected"</c:if>><carlos:encode value="${doctype}"/></option>
                        </c:forEach>
                    </select>
                    <input id="docTypeinput" type="button" size="20"
                           data-on-click="documentManager.addEditHtml.newDocType"
                           value="<fmt:message key='dms.documentEdit.formAddNewDocType'/> "/>
                </td>
            </tr>
            <tr>
                <td><fmt:message key="dms.addDocument.msgDocClass"/>:</td>
                <td>
                    <select name="docClass" id="docClass">
                        <option value=""><fmt:message key="dms.addDocument.formSelectClass"/></option>
                        <c:forEach items="${page.reportClasses()}" var="reportClass">
                            <option value="${carlos:forHtmlAttribute(reportClass)}"<c:if test="${page.docClass() eq reportClass}"> selected="selected"</c:if>><carlos:encode value="${reportClass}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
            <tr>
                <td><fmt:message key="dms.addDocument.msgDocSubClass"/>:</td>
                <td>
                    <input type="text" name="docSubClass" id="docSubClass" class="html-editor-subclass"
                           value="${carlos:forHtmlAttribute(page.docSubClass())}"/>
                    <div class="autocomplete_style" id="docSubClass_list"></div>
                </td>
            </tr>
            <tr>
                <td><label for="docDesc">Description:</label></td>
                <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                     runs. addedithtmldocument.js and the server refuse a description longer than
                     Document.DESCRIPTION_MAX_LENGTH code points. --%>
                <td>
                    <input type="text" name="docDesc" id="docDesc" size="30"
                           <c:if test="${page.descError()}">class="warning"</c:if>
                           data-on-focus="documentManager.addEditHtml.clearDefault"
                           value="${carlos:forHtmlAttribute(page.docDesc())}"/>
                </td>
            </tr>
            <tr>
                <td>Added By:</td>
                <td><carlos:encode value="${page.docCreatorName()}"/></td>
            </tr>
            <tr>
                <td>Responsible Provider:</td>
                <td>
                    <select name="responsibleId">
                        <option value="">---</option>
                        <c:forEach items="${page.providers()}" var="provider">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo())}"<c:if test="${page.responsibleId() eq provider.providerNo()}"> selected="selected"</c:if>><carlos:encode value="${provider.lastName()}"/>, <carlos:encode value="${provider.firstName()}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
            <tr>
                <td>Date Added/Updated:</td>
                <td><carlos:encode value="${page.lastUpdate()}"/></td>
            </tr>
            <tr>
                <td><fmt:message key="dms.addDocument.formContentAddedUpdated"/>:</td>
                <td><carlos:encode value="${page.contentDateTime()}"/></td>
            </tr>
            <tr>
                <td>Source Author:</td>
                <td><input type="text" name="source" size="15" value="${carlos:forHtmlAttribute(page.source())}"/></td>
            </tr>
            <tr>
                <td>Source Facility:</td>
                <td><input type="text" name="sourceFacility" size="15" value="${carlos:forHtmlAttribute(page.sourceFacility())}"/></td>
            </tr>
            <tr>
                <td>Observation Date <span class="comment">(yyyy/mm/dd):</span></td>
                <td>
                    <input type="text" name="observationDate" id="observationDate"
                           value="${carlos:forHtmlAttribute(page.observationDate())}"/>
                    <button type="button" id="obsdate" class="plain-button">
                        <img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar"/>
                    </button>
                </td>
            </tr>
            <c:if test="${page.providerModule()}">
                <tr>
                    <td>Public?</td>
                    <td><input type="checkbox" name="docPublic" value="checked"<c:if test="${page.publicChecked()}"> checked="checked"</c:if>/></td>
                </tr>
            </c:if>
            <c:if test="${page.oldDoc()}">
                <tr>
                    <td colspan="2">
                        <c:choose>
                            <c:when test="${not empty page.reviewerId()}">
                                Reviewed: &nbsp; <carlos:encode value="${page.reviewerName()}"/>
                                &nbsp; [<carlos:encode value="${page.reviewDateTime()}"/>]
                            </c:when>
                            <c:otherwise>
                                <input type="button" value="Reviewed" title="Click to set Reviewed"
                                       <c:if test="${page.sourceUnavailable()}">disabled="disabled"</c:if>
                                       data-on-click="documentManager.addEditHtml.reviewed"/>
                            </c:otherwise>
                        </c:choose>
                    </td>
                </tr>
            </c:if>
            <tr>
                <td colspan="2">Html:</td>
            </tr>
            <tr>
                <td colspan="2">
                    <textarea name="html" wrap="off" class="html-editor-textarea<c:if test='${page.htmlError()}'> warning</c:if>"><carlos:encode value="${page.html()}"/></textarea>
                </td>
            </tr>
        </table>
        <div class="html-editor-actions">
            <input type="submit" name="Submit" value="Submit"/>
            <input type="button" value="Cancel" data-on-click="close-window"/>
        </div>
    </form>
</div>
</body>
</html>
