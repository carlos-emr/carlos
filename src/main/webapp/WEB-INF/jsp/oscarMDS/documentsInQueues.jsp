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
    documentsInQueues.jsp — "Pending Docs" inbox sub-page popup.

    Model attributes populated by QueuedDocumentsController#showDocuments:
      page             QueuedDocumentsViewModel — queues, documents, patients, and routing status
      providerNo       String — logged-in provider number
      searchProviderNo String — provider filter applied

    @since 2010-11-06
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<fmt:message key="inboxmanager.document.documents" var="documentsLabel"/>
<fmt:message key="global.hl7" var="hl7Label"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="inboxmanager.documentsInQueues"/></title>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/showDocument.css"/>
    <carlos:stylesheet href="/share/css/oscarMDSIndex.css"/>
    <carlos:stylesheet href="/oscarMDS/encounterStyles.css"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/calendar/calendar.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/share/javascript/carlos-ajax.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/demographicProviderAutocomplete.js" defer="defer"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
    <carlos:script src="/js/documentImageLoader.js" defer="defer"/>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mds/inboxContext.js" defer="defer"/>
    <carlos:script src="/share/javascript/oscarMDSIndex.js" defer="defer"/>
    <carlos:script src="/js/documentDescriptionTypeahead.js" defer="defer"/>
    <carlos:script src="/share/javascript/csrfTokenFetch.js" defer="defer"/>
    <carlos:script src="/js/mds/documentsInQueues.js" defer="defer"/>
</head>
<body class="BodyStyle" style="margin: 0;">
<div id="pendingDocsContainer" class="container"
     data-start="mds.queues"
     data-carlos-context-path="${pageContext.servletContext.contextPath}"
     data-settings="${carlos:forJsonAttribute(page.clientData(providerNo, searchProviderNo, documentsLabel, hl7Label))}">
    <table class="MainTable" id="scrollNumber1" style="width: 100%;" role="presentation">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" style="width: 10%;">
                <fmt:message key="inboxmanager.documentsInQueues"/>
            </td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar" style="width: 100%;" role="presentation">
                    <tr>
                        <td>&nbsp;</td>
                        <td style="text-align: right;">
                            <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window">
                                <fmt:message key="global.btnBack"/>
                            </button>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" style="vertical-align: top; width: 10%;">
                <c:if test="${param.lname != null}">
                    <input type="hidden" name="lname" value="${carlos:forHtmlAttribute(param.lname)}"/>
                </c:if>
                <c:if test="${param.fname != null}">
                    <input type="hidden" name="fname" value="${carlos:forHtmlAttribute(param.fname)}"/>
                </c:if>
                <c:if test="${param.hnum != null}">
                    <input type="hidden" name="hnum" value="${carlos:forHtmlAttribute(param.hnum)}"/>
                </c:if>
                <table style="width: 100%;" role="presentation">
                    <tr>
                        <th><fmt:message key="inboxmanager.document.queues"/></th>
                    </tr>
                    <c:forEach var="queue" items="${page.queueEntries()}">
                        <tr>
                            <td>
                                <button type="button" class="link-button"
                                        data-on-click="mds.queues.showQueue"
                                        data-queue-id="${carlos:forHtmlAttribute(queue.queueId)}">
                                    <carlos:encode value="${queue.name}"/>
                                    (<span id="docNo_${carlos:forHtmlAttribute(queue.queueId)}"><carlos:encode value="${queue.count}"/></span>)
                                </button>
                            </td>
                        </tr>
                    </c:forEach>
                </table>
            </td>
            <td class="MainTableRightColumn" style="vertical-align: top;">
                <table style="width: 100%;" role="presentation">
                    <tr>
                        <th><fmt:message key="inboxmanager.document.documents"/></th>
                    </tr>
                    <tr>
                        <td>
                            <div id="docs"></div>
                            <div id="docViews"></div>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
</div>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf"/>
</body>
</html>
