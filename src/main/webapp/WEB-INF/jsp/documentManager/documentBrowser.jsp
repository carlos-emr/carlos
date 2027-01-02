<%--

    Copyright (c) 2012- Centre de Medecine Integree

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

    This software was written for
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Purpose:
        The Document Browser: one module owner's (patient or provider) documents in a list with
        an inline preview, opened from the Documents report's Browse link or the master record
        (documentManager/ViewDocumentBrowser). Backed by DocumentBrowserController and
        DocumentBrowserViewModel ("page").

    @since 2012 (Centre de Medecine Integree); documented 2026-10 for issue #4131
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="dms.documentBrowser.msgOnlyPDFCanBeCombined" var="msgOnlyPdf"/>
<fmt:message key="dms.documentBrowser.msgAddTickler" var="msgAddTickler"/>
<fmt:message key="dms.documentBrowser.msgEdit" var="msgEdit"/>
<fmt:message key="dms.documentBrowser.msgDelete" var="msgDelete"/>
<fmt:message key="dms.documentBrowser.msgRefile" var="msgRefile"/>
<fmt:message key="dms.documentBrowser.msgUndelete" var="msgUndelete"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="dms.documentBrowser.title"/></title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/documentManager/documentBrowser.js" defer="defer"/>
</head>
<body>
<c:if test="${page.unsupportedCategory()}">
Remote documents not supported
</c:if>
<form name="DisplayDoc" method="post"
      action="${pageContext.request.contextPath}/documentManager/ViewDocumentBrowser"
      data-start="documentManager.documentBrowser"
      data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
      data-module="${carlos:forHtmlAttribute(page.module())}"
      data-demographic-id="${carlos:forHtmlAttribute(page.demographicId())}"
      data-win-width="${carlos:forHtmlAttribute(page.winWidth())}"
      data-win-height="${carlos:forHtmlAttribute(page.winHeight())}"
      data-msg-only-pdf="${carlos:forHtmlAttribute(msgOnlyPdf)}">

    <table>
        <c:if test="${not empty page.errorMessage()}">
        <tr>
            <td><b><font color="red"><carlos:encode value="${page.errorMessage()}"/></font></b></td>
        </tr>
        </c:if>
        <tr>
            <td align="left" valign="top" style="width: 400px">
                <c:if test="${not empty page.nameAge()}"><carlos:encode value="${page.nameAge()}"/></c:if><br>
                <c:choose>
                    <c:when test="${page.categoryScope() eq 'private'}">
                        <fmt:message key="dms.documentReport.msgPrivateDocuments"/>
                    </c:when>
                    <c:when test="${page.categoryScope() eq 'public'}">
                        <fmt:message key="dms.documentReport.msgPublicDocuments"/>
                    </c:when>
                    <c:otherwise>
                        <carlos:encode value="${page.categoryKey()}"/>
                    </c:otherwise>
                </c:choose>
                <br>

                <input type="hidden" name="viewstatus" value="${carlos:forHtmlAttribute(page.viewStatus())}">
                <input type="hidden" name="sortorder" value="${carlos:forHtmlAttribute(page.sortOrder())}">
                <input type="hidden" name="function" value="${carlos:forHtmlAttribute(page.module())}">
                <input type="hidden" name="functionid" value="${carlos:forHtmlAttribute(page.moduleId())}">
                <input type="hidden" name="categorykey" value="${carlos:forHtmlAttribute(page.categoryKey())}">

                <fmt:message key="dms.documentBrowser.msgViewStatus"/>
                <select id="selviewstatus" name="selviewstatus" data-on-change="documentManager.documentBrowser.reload">
                    <option value="all" <c:if test="${page.viewStatus() eq 'all'}">selected</c:if>><fmt:message key="dms.documentBrowser.msgAll"/></option>
                    <option value="deleted" <c:if test="${page.deletedView()}">selected</c:if>><fmt:message key="dms.documentBrowser.msgDeleted"/></option>
                    <option value="active" <c:if test="${page.activeView()}">selected</c:if>><fmt:message key="dms.documentBrowser.msgPublished"/></option>
                </select>

                <fmt:message key="dms.documentBrowser.msgSortDate"/>
                <select id="selsortorder" name="selsortorder" data-on-change="documentManager.documentBrowser.reload">
                    <option value="Content" <c:if test="${page.contentSort()}">selected</c:if>><fmt:message key="dms.documentBrowser.msgContent"/></option>
                    <option value="Observation" <c:if test="${page.sortOrder() eq 'Observation'}">selected</c:if>><fmt:message key="dms.documentBrowser.msgObservation"/></option>
                    <option value="Update" <c:if test="${page.sortOrder() eq 'Update'}">selected</c:if>><fmt:message key="dms.documentBrowser.msgUpdate"/></option>
                </select>
                <fieldset>
                    <legend><fmt:message key="dms.documentBrowser.msgView"/>:</legend>
                    <input type="hidden" name="view" value="${carlos:forHtmlAttribute(page.view())}">
                    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicId())}">
                    <input type="hidden" name="undelDocumentNo" value="">
                    <input type="hidden" name="delDocumentNo" value="">
                    <input type="hidden" name="refileDocumentNo" value="">
                    <input type="hidden" name="queueId" value="${carlos:forHtmlAttribute(page.queueId())}">
                    <input type="hidden" name="source" value="browser">

                    <a href="#" data-on-click="documentManager.documentBrowser.loadView" data-view="all"><c:choose><c:when test="${page.view() eq 'all'}"><b>All</b></c:when><c:otherwise>All</c:otherwise></c:choose></a>
                    <c:forEach items="${page.docTypes()}" var="docType">
                    | <a href="#" data-on-click="documentManager.documentBrowser.loadView" data-view="${carlos:forHtmlAttribute(docType.encodedName())}"><c:choose><c:when test="${page.view() eq docType.name()}"><b><carlos:encode value="${docType.name()}"/></b></c:when><c:otherwise><carlos:encode value="${docType.name()}"/></c:otherwise></c:choose></a>
                    </c:forEach>
                </fieldset>

                <fieldset>
                    <legend><c:choose><c:when test="${page.contentSort()}"><fmt:message key="dms.documentBrowser.msgContent"/></c:when><c:otherwise><fmt:message key="dms.documentBrowser.msgUpdate"/></c:otherwise></c:choose>
                        <fmt:message key="dms.documentBrowser.ObservationTypeDescription"/></legend>
                    <select multiple="multiple" size="15" id="doclist"
                            data-on-change="documentManager.documentBrowser.selectDoc" style="width: 400px">
                        <c:forEach items="${page.docs()}" var="doc">
                        <option value="${carlos:forHtmlAttribute(doc.value())}"><carlos:encode value="${doc.dateDisplay()}"/>&nbsp;&nbsp; <carlos:encode value="${doc.observationDate()}"/>
                            [<carlos:encode value="${doc.type()}"/>] <carlos:encode value="${doc.description()}"/>
                        </option>
                        </c:forEach>
                    </select>
                </fieldset>
                <div id="docbuttons">
                    <c:choose>
                        <c:when test="${page.activeView()}">
                            <c:if test="${page.demographicModule()}">
                            <input type="button" value="${carlos:forHtmlAttribute(msgAddTickler)}"
                                   data-on-click="documentManager.documentBrowser.addTickler">
                            </c:if>
                            <input type="button" value="${carlos:forHtmlAttribute(msgEdit)}"
                                   data-on-click="documentManager.documentBrowser.edit">
                            <input type="button" value="${carlos:forHtmlAttribute(msgDelete)}"
                                   data-on-click="documentManager.documentBrowser.delete">
                            <div id="refilebutton">
                                <input type="button" value="${carlos:forHtmlAttribute(msgRefile)}"
                                       data-on-click="documentManager.documentBrowser.refile">
                                <select id="queueList" name="queueList"
                                        data-on-change="documentManager.documentBrowser.setQueue">
                                    <c:forEach items="${page.queues()}" var="queue">
                                    <option value="${carlos:forHtmlAttribute(queue.id())}" <c:if test="${queue.id() eq page.queueId()}">selected</c:if>><carlos:encode value="${queue.name()}"/></option>
                                    </c:forEach>
                                </select>
                            </div>
                        </c:when>
                        <c:when test="${page.deletedView()}">
                            <input type="button" value="${carlos:forHtmlAttribute(msgUndelete)}"
                                   data-on-click="documentManager.documentBrowser.undelete">
                        </c:when>
                    </c:choose>
                </div>
                <fieldset>
                    <div id="docextrainfo"></div>
                </fieldset>

            </td>

            <td valign="top">

                <table>
                    <tr>
                        <td>
                            <div id="docdisp"></div>
                        </td>
                    </tr>
                </table>

            </td>
        </tr>

    </table>
    <input type="hidden" name="winwidth" value="">
    <input type="hidden" name="winheight" value="">
</form>
</body>
</html>
