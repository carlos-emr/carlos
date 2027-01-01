<%--

    Copyright (c) 2012- Centre de Medecine Integree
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

    This software was written for
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Purpose:
        The E-Chart's Note Browser: one patient's private documents and encounter notes side by
        side, opened from the chart's "Browse Notes" control (casemgmt/ViewNoteBrowser).

    Features:
        Document list with preview, Add Tickler, Edit, Delete / Undelete and Refile (the mutations
        POST the DisplayDoc form to the casemgmt/NoteBrowserDocument* addresses); encounter-note
        list with preview and Print. The view-status, sort and doc-type filters re-open this
        GET-only gate with a GET built from the filter fields, never by POSTing the form.

    Parameters:
        demographic_no  the patient (required; _eChart r and the _eChart$<demo> lock apply).
        chartContext    optional authenticated chart-window program, retained through document mutations.
        view            document type filter, raw ("all" for every type).
        viewstatus      active | deleted | all.
        sortorder       Content | Observation | Update.
        FirstTime       "1" on the first open, to size and place the popup.

    @since 2012 (Centre de Medecine Integree); documented 2026-10 for issue #4131
--%>


<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.noteBrowser.title"/> - <carlos:encode value="${page.patientNameAge()}"/></title>
    <fmt:message key="encounter.noteBrowser.msgOnlyPDFCanBeCombined" var="pdfOnlyMsg"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/casemgmt/noteBrowser.js" defer="defer"/>
</head>
<body data-start="casemgmt.noteBrowser"
      data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
      data-patient="${carlos:forHtmlAttribute(page.demographicId())}"
      data-chart-context="${carlos:forHtmlAttribute(page.chartContext())}"
      data-module="${carlos:forHtmlAttribute(page.module())}"
      data-delete-prompt="${carlos:forHtmlAttribute(page.deleteDocumentPrompt())}"
      data-pdf-only-msg="${carlos:forHtmlAttribute(pdfOnlyMsg)}">
<form name="DisplayDoc" method="post" action="${pageContext.request.contextPath}/casemgmt/ViewNoteBrowser">
    <c:if test="${not empty page.chartContext()}">
        <input type="hidden" name="chartContext" value="${carlos:forHtmlAttribute(page.chartContext())}">
    </c:if>

    <table>
        <c:if test="${page.hasErrorMessage()}">
            <tr>
                <td><b><font color="red">An error occurred while processing your request in CARLOS EMR. Please try again or contact your system administrator if the problem persists.
                </font></b></td>
            </tr>
        </c:if>
        <tr>
            <td align="left" valign="top" width="50%">
                <carlos:encode value="${page.patientNameAge()}"/><br>

                <input type="hidden" name="viewstatus" value="${carlos:forHtmlAttribute(page.viewStatus())}">
                <input type="hidden" name="sortorder" value="${carlos:forHtmlAttribute(page.sortOrder())}">

                <fmt:message key="encounter.noteBrowser.msgViewStatus"/> <select id="selviewstatus"
                                                                                       name="selviewstatus"
                                                                                       data-on-change="casemgmt.noteBrowser.reload">
                <option value="all"${page.viewStatus().equalsIgnoreCase('all') ? ' selected' : ''}><fmt:message key="encounter.noteBrowser.msgAll"/></option>
                <option value="deleted"${page.viewStatus().equalsIgnoreCase('deleted') ? ' selected' : ''}><fmt:message key="encounter.noteBrowser.msgDeleted"/></option>
                <option value="active"${page.viewStatus().equalsIgnoreCase('active') ? ' selected' : ''}><fmt:message key="encounter.noteBrowser.msgPublished"/></option>
            </select>

                <fmt:message key="encounter.noteBrowser.msgSortDate"/>
                <select id="selsortorder" name="selsortorder" data-on-change="casemgmt.noteBrowser.reload">
                    <option value="Content"${page.sortOrder().equalsIgnoreCase('Content') ? ' selected' : ''}><fmt:message key="encounter.noteBrowser.msgContent"/></option>
                    <option value="Observation"${page.sortOrder().equalsIgnoreCase('Observation') ? ' selected' : ''}><fmt:message key="encounter.noteBrowser.msgObservation"/></option>
                    <option value="Update"${page.sortOrder().equalsIgnoreCase('Update') ? ' selected' : ''}><fmt:message key="encounter.noteBrowser.msgUpdate"/></option>
                </select>
                <fieldset>
                    <legend><fmt:message key="encounter.noteBrowser.msgView"/>:</legend>
                    <input type="hidden" name="view" value="${carlos:forHtmlAttribute(page.docView())}">
                    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicId())}">
                    <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicId())}">
                    <input type="hidden" name="undelDocumentNo" value="">
                    <input type="hidden" name="delDocumentNo" value="">
                    <input type="hidden" name="refileDocumentNo" value="">
                    <input type="hidden" name="queueId" value="${carlos:forHtmlAttribute(page.queueId())}">

                    <a href="#" data-on-click="casemgmt.noteBrowser.loadView" data-view="all"><c:choose><c:when test="${page.docView() eq 'all'}"><b>All</b></c:when><c:otherwise>All</c:otherwise></c:choose></a>
                    <c:forEach var="docType" items="${page.docTypes()}">
                        | <a href="#" data-on-click="casemgmt.noteBrowser.loadView" data-view="${carlos:forHtmlAttribute(docType)}"><c:choose><c:when test="${page.docView() eq docType}"><b><carlos:encode value="${docType}"/></b></c:when><c:otherwise><carlos:encode value="${docType}"/></c:otherwise></c:choose></a>
                    </c:forEach>
                </fieldset>
                <div id="docbuttons">
                    <c:choose>
                        <c:when test="${page.activeView()}">
                            <c:if test="${page.module().equalsIgnoreCase('demographic')}">
                                <input type="button" value="<fmt:message key="encounter.noteBrowser.msgAddTickler"/>"
                                       data-on-click="casemgmt.noteBrowser.addTickler">
                            </c:if>
                            <input type="button" value="<fmt:message key="encounter.noteBrowser.msgEdit"/>"
                                   data-on-click="casemgmt.noteBrowser.editDoc">
                            <input type="button" value="<fmt:message key="encounter.noteBrowser.msgDelete"/>"
                                   data-on-click="casemgmt.noteBrowser.deleteDoc">
                            <div id="refilebutton">
                                <input type="button" value="<fmt:message key="encounter.noteBrowser.msgRefile"/>"
                                       data-on-click="casemgmt.noteBrowser.refileDoc">
                                <select id="queueList" name="queueList" data-on-change="casemgmt.noteBrowser.queue">
                                    <c:forEach var="queue" items="${page.queues()}">
                                        <option value="${carlos:forHtmlAttribute(queue.id())}"${queue.id() eq page.queueId() ? ' selected' : ''}><carlos:encode value="${queue.name()}"/></option>
                                    </c:forEach>
                                </select>
                            </div>
                        </c:when>
                        <c:when test="${page.deletedView()}">
                            <input type="button" value="<fmt:message key="encounter.noteBrowser.msgUndelete"/>"
                                   data-on-click="casemgmt.noteBrowser.undeleteDoc">
                        </c:when>
                    </c:choose>
                </div>

                <div id="docinfo"></div>
                <%-- Print must not be a submit control (issue #4368): DisplayDoc defaults to the
                     GET/HEAD-only ViewNoteBrowser gate, so Print stays type="button". --%>
                <div id="printnotesbutton"><button type="button" id="imgPrintEncounter"
                                                   data-on-click="casemgmt.noteBrowser.printEncounter"
                                                   title="<fmt:message key="encounter.Index.btnPrint"/>"
                                                   style="border:0;background:none;padding:0;cursor:pointer;"><img
                        src="${pageContext.request.contextPath}/encounter/graphics/document-print.png"
                        alt="<fmt:message key="encounter.Index.btnPrint"/>"></button></div>
            </td>
            <td valign="top">
                <fieldset>
                    <legend><c:choose><c:when test="${page.contentSort()}"><fmt:message key="encounter.noteBrowser.msgContent"/></c:when><c:otherwise><fmt:message key="encounter.noteBrowser.msgUpdate"/> </c:otherwise></c:choose>
                        <fmt:message key="encounter.noteBrowser.ObservationTypeDescription"/></legend>
                    <select multiple size="5" id="doclist" data-on-change="casemgmt.noteBrowser.doc">
                        <c:forEach var="doc" items="${page.documents()}">
                            <option value="${carlos:forHtmlAttribute(doc.optionValue())}"
                                    title="${carlos:forHtmlAttribute(doc.description())}"><carlos:encode value="${doc.dateDisplay()}"/>&nbsp;&nbsp; <carlos:encode value="${doc.observationDate()}"/>
                                [<carlos:encode value="${doc.docType()}"/>] <carlos:encode value="${doc.shortDescription()}"/>
                            </option>
                        </c:forEach>
                    </select>
                </fieldset>

                <fieldset>
                    <legend><fmt:message key="encounter.noteBrowser.encounterNote"/></legend>
                    <select multiple size="5" id="encounterlist" data-on-change="casemgmt.noteBrowser.encounter">
                        <c:forEach var="note" items="${page.notes()}">
                            <option value="${carlos:forHtmlAttribute(note.noteId())}"><carlos:encode value="${note.dateLabel()}"/> <carlos:encode value="${note.providerName()}"/></option>
                        </c:forEach>
                    </select>
                </fieldset>
            </td>
        </tr>
    </table>

    <table>
        <tr>
            <td>
                <div id="docdisp"></div>
            </td>
        </tr>
        <tr>
            <td>
                <div id="docextrainfo"></div>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
