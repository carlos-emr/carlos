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
    Schedule date editor: loads the active generated day or manual override directly
    for the requested provider and date, including availability, hours and reason.
    Parameters: provider_no, year, month, day. Saves through schedule/DateSave, deletes through schedule/DateDelete.
    Since 2026.08, generated days are visible without requiring a session cache entry.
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
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/schedule/scheduledatepopup.js" defer="defer"/>
        <title><fmt:message key="schedule.scheduledatepopup.title"/></title>
        <carlos:stylesheet href="/web.css"/>
    </head>
    <body bgcolor="ivory" bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0">
    <form method="post" name="schedule" action="${pageContext.request.contextPath}/schedule/DateSave"
          data-start="schedule.datePopup">

        <table border="0" width="100%">
            <tr>
                <td width="50" bgcolor="#009966">&nbsp;</td>
                <td>
                    <table width="95%" border="0" cellspacing="0" cellpadding="5">
                        <tr>
                            <td bgcolor="#CCFFCC">
                                <p align="right"><fmt:message key="schedule.scheduledatepopup.formDate"/>:</p>
                            </td>
                            <td bgcolor="#CCFFCC"><carlos:encode value="${page.year}"/>-<carlos:encode value="${page.month}"/>-<carlos:encode value="${page.day}"/>
                                <input type="hidden" name="date"
                                       value="${carlos:forHtmlAttribute(page.dateValue)}">
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <div align="right"><fmt:message key="schedule.scheduledatepopup.formAvailable"/>:
                                </div>
                            </td>
                            <td><input type="radio" name="available" value="1"<c:if test="${page.available}"> checked</c:if>> <fmt:message key="schedule.scheduledatepopup.formAvailableYes"/> <input
                                    type="radio" name="available" value="0"<c:if test="${not page.available}"> checked</c:if>> <fmt:message key="schedule.scheduledatepopup.formAvailableNo"/></td>
                        </tr>
                        <tr>
                            <td>
                                <div align="right"><fmt:message key="schedule.scheduledatepopup.formTemplate"/>:
                                </div>
                            </td>
                            <td><select name="hour" data-start="focus">
                                <c:forEach var="template" items="${page.templates}">
                                <option value="${carlos:forHtmlAttribute(template.name)}"<c:if test="${template.selected}"> selected</c:if>><carlos:encode value="${template.label}"/>
                                </option>
                                </c:forEach>
                            </select></td>
                        </tr>
                        <c:if test="${page.showLocation}">
                        <tr>
                            <td>
                                <div align="right"><fmt:message key="schedule.scheduledatepopup.formLocation"/>:</div>
                            </td>
                            <td><select id="reason" name="reason"
                                        data-on-change="schedule.syncSiteColor"
                                        data-multisites="${page.multisites ? 'true' : 'false'}"<c:if test="${page.multisites and not empty page.selectedLocationColor}"> style="background-color:${carlos:forHtmlAttribute(page.selectedLocationColor)}"</c:if>>
                                <c:forEach var="site" items="${page.locations}">
                                <option value="${carlos:forHtmlAttribute(site.name)}"<c:if test="${page.multisites and not empty site.color}"> style="background-color:${carlos:forHtmlAttribute(site.color)}"</c:if><c:if test="${site.selected}"> selected</c:if>><carlos:encode value="${site.name}"/>
                                </option>
                                </c:forEach>
                            </select></td>
                        </tr>
                        </c:if>
                        <tr>
                            <td>
                                <div align="right"><fmt:message key="schedule.scheduledatepopup.formCreator"/>:
                                </div>
                            </td>
                            <td><c:choose><c:when test="${page.creatorSelf}"><fmt:message key="schedule.scheduledatepopup.me"/></c:when><c:otherwise><carlos:encode value="${page.creator}"/></c:otherwise></c:choose>
                            </td>
                        </tr>
                    </table>
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>&nbsp;</td>
                        </tr>
                        <tr>
                            <td bgcolor="#CCFFCC">
                                <div align="right"><input type="hidden" name="provider_no"
                                           value="${carlos:forHtmlAttribute(page.providerNo)}">
                                    <input type="submit"
                                           value='<fmt:message key="schedule.scheduledatepopup.btnSave"/>'>
                                    <input type="button" name="Button"
                                           value='<fmt:message key="schedule.scheduledatepopup.btnCancel"/>'
                                           data-on-click="close-window">
                                    <input type="submit"
                                           formaction="${pageContext.request.contextPath}/schedule/DateDelete"
                                           value='<fmt:message key="schedule.scheduledatepopup.btnDelete"/>'>
                                </div>
                            </td>
                        </tr>
                    </table>
                    <br>
                </td>
            </tr>
        </table>

    </form>
    </body>
</html>
