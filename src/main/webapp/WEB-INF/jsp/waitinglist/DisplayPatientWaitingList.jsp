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
    Purpose:
        The waiting lists on which a patient stands. "Remove" posts to
        waitinglist/RemoveFromWaitingList and opens a small window for the answer.

    Parameters:
        Request attribute page (PatientWaitingListsViewModel).
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarwaitinglist.displayPatientWaitingList.confirmRemove" var="confirmRemoveMsg"/>
<fmt:message key="global.btnClose" var="closeBtnLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/waitinglist/displayPatientWaitingList.js" defer="defer"/>
        <title><fmt:message key='oscarwaitinglist.displayPatientWaitingList.waitinglist'/></title>
    </head>
    <body class="BodyStyle" vlink="#0000FF">
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <table class="MainTable" id="scrollNumber1" name="encounterTable"
           data-start="waitinglist.patientList"
           data-remove-url="${pageContext.request.contextPath}/waitinglist/RemoveFromWaitingList"
           data-confirm-remove="${carlos:forHtmlAttribute(confirmRemoveMsg)}">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key='oscarwaitinglist.displayPatientWaitingList.waitinglist'/></td>
            <td class="MainTableTopRowRightColumn" width="400">
                <table class="TopStatusBar">
                    <tr>
                        <td>
                            <carlos:encode value="${page.patientLine}"/> <fmt:message key='global.years'/>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn"><a
                    href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(page.patient)}"><fmt:message key='global.btnBack'/>&nbsp;</a></td>
            <td class="MainTableRightColumn">
                <table border=0 cellspacing=4 width=700>
                    <tr>
                        <td>
                            <table>
                                <tr>
                                    <td>
                                <tr>
                                    <td align="left" class="Header" width="100"><fmt:message key='oscarwaitinglist.displayPatientWaitingList.waitinglist'/></td>
                                    <td align="left" class="Header" width="50"><fmt:message key='oscarwaitinglist.displayPatientWaitingList.position'/></td>
                                    <td align="left" class="Header" width="100"><fmt:message key='oscarwaitinglist.displayPatientWaitingList.note'/></td>
                                    <td align="left" class="Header" width="100"><fmt:message key='oscarwaitinglist.displayPatientWaitingList.onTheWaitingListSince'/>
                                    </td>
                                    <td align="left" class="Header" width="100"></td>
                                </tr>
                                <c:forEach var="waitingListBean" items="${page.entries}">
                                <tr class="data">
                                    <td width="100">${carlos:forHtml(waitingListBean.listName)}</td>
                                    <td width="50"><carlos:encode value="${waitingListBean.position}"/></td>
                                    <td width="100">${carlos:forHtml(waitingListBean.note)}</td>
                                    <td width="100">${carlos:forHtml(waitingListBean.since)}</td>
                                    <td><a href="#"
                                           data-on-click="waitinglist.removePatient"
                                           data-patient="${carlos:forHtmlAttribute(page.patient)}"
                                           data-list-id="${carlos:forHtmlAttribute(waitingListBean.listId)}"><fmt:message key='oscarwaitinglist.displayPatientWaitingList.remove'/></a>
                                    </td>
                                </tr>
                                </c:forEach>
                        </td>
                    </tr>
                </table>
                <table>
                    <tr>
                        <td><input type="button" name="Button"
                                   value="${carlos:forHtmlAttribute(closeBtnLabel)}"
                                   data-on-click="close-window"></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn"></td>
        <td class="MainTableBottomRowRightColumn"></td>
    </tr>
    </table>
    </body>
</html>
