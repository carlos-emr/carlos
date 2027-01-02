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
    Parameters: page (EditDocumentViewModel populated by DocumentEditorController or AddEditDocumentController).
    @since 2026-07-07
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
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/documentManager/editDocument.js" defer="defer"/>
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

        .hidden-upload-slot {
            visibility: hidden;
        }

        .edit-file-name {
            width: 300px;
            overflow: hidden;
            text-overflow: ellipsis;
        }

        .subclass-input {
            width: 330px;
        }

        .edit-actions {
            text-align: center;
        }
    </style>
</head>
<body class="mainbody">
<div class="maindiv"
     data-start="documentManager.editDocument"
     data-settings="${carlos:forJsonAttribute(page.settings())}"
     data-msg-description-too-long="${carlos:forHtmlAttribute(msgDescriptionTooLongText)}">
    <div class="maindivheading">Edit Document</div>
    <c:forEach items="${page.errorKeys()}" var="errorKey">
        <span class="warning">Error: <fmt:message key="${errorKey}"/></span><br/>
    </c:forEach>
    <c:if test="${page.sourceUnavailable()}">
        <div role="alert" class="warning"><fmt:message key="documentMutation.sourceUnavailable"/></div>
    </c:if>
    <form action="${pageContext.request.contextPath}/documentManager/updateDocument" method="POST"
          enctype="multipart/form-data" data-on-submit="documentManager.editDocument.submit">
        <input type="hidden" name="contentRevision" value="${carlos:forHtmlAttribute(page.contentRevision())}"/>
        <input type="hidden" name="metadataRevision" value="${carlos:forHtmlAttribute(page.metadataRevision())}"/>
        <input type="hidden" name="function" value="${carlos:forHtmlAttribute(page.function())}"/>
        <input type="hidden" name="functionId" value="${carlos:forHtmlAttribute(page.functionId())}"/>
        <input type="hidden" name="functionid" value="${carlos:forHtmlAttribute(page.moduleId())}"/>
        <input type="hidden" name="documentNo" value="${carlos:forHtmlAttribute(page.editDocumentNo())}"/>
        <input type="hidden" name="reviewerId" value="${carlos:forHtmlAttribute(page.reviewerId())}"/>
        <input type="hidden" name="reviewDateTime" value="${carlos:forHtmlAttribute(page.reviewDateTime())}"/>
        <input type="hidden" name="reviewDoc" value="false"/>

        <table class="layouttable">
            <tr>
                <td><label for="docType">Type:</label></td>
                <td>
                    <select name="docType" id="docType"<c:if test="${page.typeMissing()}"> class="warning"</c:if>>
                        <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                        <c:forEach items="${page.docTypes()}" var="doctype">
                            <option value="${carlos:forHtmlAttribute(doctype)}"<c:if test="${page.docType() eq doctype}"> selected="selected"</c:if>><carlos:encode value="${doctype}"/></option>
                        </c:forEach>
                    </select>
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
                    <input type="text" name="docSubClass" id="docSubClass" class="subclass-input"
                           value="${carlos:forHtmlAttribute(page.docSubClass())}"/>
                    <div class="autocomplete_style" id="docSubClass_list"></div>
                </td>
            </tr>
            <tr>
                <td><label for="docDesc">Description:</label></td>
                <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                     runs. editDocument.js and the server refuse a description longer than
                     Document.DESCRIPTION_MAX_LENGTH code points. --%>
                <td>
                    <input type="text" name="docDesc" id="docDesc" size="30"
                           <c:if test="${page.descError()}">class="warning"</c:if>
                           value="${carlos:forHtmlAttribute(page.docDesc())}"/>
                </td>
            </tr>
            <tr>
                <td>Observation Date:</td>
                <td>
                    <input id="observationDate" name="observationDate" type="text"
                           value="${carlos:forHtmlAttribute(page.observationDate())}"/>
                    <button type="button" id="obsdate" class="plain-button">
                        <img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar"/>
                    </button>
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
                <td><label for="source">Source Author:</label></td>
                <td><input type="text" id="source" name="source" size="15" value="${carlos:forHtmlAttribute(page.source())}"/></td>
            </tr>
            <tr>
                <td>Source Facility:</td>
                <td><input type="text" name="sourceFacility" size="15" value="${carlos:forHtmlAttribute(page.sourceFacility())}"/></td>
            </tr>
            <c:if test="${page.providerModule()}">
                <tr>
                    <td>Public?</td>
                    <td><input type="checkbox" name="docPublic" value="checked"<c:if test="${page.publicChecked()}"> checked="checked"</c:if>/></td>
                </tr>
            </c:if>
            <tr>
                <td>File Name:</td>
                <td><div class="edit-file-name"><carlos:encode value="${page.fileName()}"/></div></td>
            </tr>
            <tr>
                <td>Restricted to program:</td>
                <td>${page.restrictToProgram() ? 'true' : 'false'}</td>
            </tr>
            <tr>
                <td>Date Received:</td>
                <td>
                    <input id="receivedDate" name="receivedDate" type="text"
                           value="${carlos:forHtmlAttribute(page.receivedDate())}"/>
                    <button type="button" id="rdate" class="plain-button">
                        <img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar"/>
                    </button>
                </td>
            </tr>
            <tr>
                <td>Abnormal Result(s):</td>
                <td><input type="checkbox" name="abnormal" value="checked"<c:if test="${page.abnormalChecked()}"> checked="checked"</c:if>/></td>
            </tr>
            <tr>
                <td>
                    <div<c:if test="${not page.updatableContent()}"> class="hidden-upload-slot"</c:if>>
                        <label for="replacementDocFile">File: <span class="comment">(blank to keep file)</span></label>
                    </div>
                </td>
                <td>
                    <div<c:if test="${not page.updatableContent()}"> class="hidden-upload-slot"</c:if>>
                        <input type="file" id="replacementDocFile" name="docFile" size="20"
                               <c:if test="${page.sourceUnavailable()}">disabled="disabled"</c:if>
                               <c:if test="${page.uploadError()}">class="warning"</c:if>/>
                    </div>
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <c:if test="${not empty page.reviewerId()}">
                        Reviewed: &nbsp; <carlos:encode value="${page.reviewerName()}"/>
                        &nbsp; [<carlos:encode value="${page.reviewDateTime()}"/>]
                    </c:if>
                    <c:forEach items="${page.extraReviewers()}" var="extra">
                        <br/>
                        Reviewed: &nbsp; <carlos:encode value="${extra.providerName()}"/>
                        &nbsp; [<carlos:encode value="${extra.reviewDateTime()}"/>]
                    </c:forEach>
                    <c:if test="${not page.reviewedByMe()}">
                        <br/>
                        <input type="button" value="Reviewed" title="Click to set Reviewed"
                               <c:if test="${page.sourceUnavailable()}">disabled="disabled"</c:if>
                               data-on-click="documentManager.editDocument.reviewed"/>
                    </c:if>
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <p>&nbsp;</p>
                    <div class="edit-actions">
                        <input type="submit" name="Submit" value="Update"<c:if test="${not page.canUpdate()}"> disabled="disabled"</c:if>/>
                        <input type="button" value="Cancel" data-on-click="close-window"/>
                    </div>
                </td>
            </tr>
        </table>
    </form>
</div>
</body>
</html>
