<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%--
    appointmentTypeList.jsp
    =======================
    Purpose: Administration view for appointment types (Administration > Appointment Types).
             Lists every configured type and hosts the single form used to both add a new one
             and edit an existing one.

    Features:
    - One form serving Add and Edit, titled by whether an id is present, with New/Cancel
      controls that drop back to Add mode
    - Field limits mirror the appointmentType columns, and the duration pattern mirrors the
      server's rule of 1 to 1440 minutes
    - Values submitted with an invalid field are re-rendered so nothing is retyped
    - Multisite: location becomes a site picker, otherwise free text. A stored location whose
      site was renamed or deactivated is offered as a selected option so it round-trips
    - Delete is a per-row POST form with a confirmation prompt
    - Success and error feedback

    Request attributes:
    - types     - all appointment types
    - form      - the type in the form: the stored one that is edited, or the refused values
    - duration  - the minutes in the form, or what the user typed in their place
    - siteNames - the active sites of a clinic with several, otherwise empty

    @since 2016-06-28
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <fmt:message key="appointment.appointmentTypeList.msgAppointmentType" var="msgAppointmentType"/>
    <fmt:message key="appointment.type.duration.error" var="msgDurationRange"/>
    <fmt:message key="global.confirmDeleteItem" var="msgDeleteConfirm">
        <fmt:param value="${msgAppointmentType}"/>
    </fmt:message>
    <title>
        <fmt:message key="appointment.appointmentTypeList.title"/>
    </title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/appointment/appointmentTypeList.js" defer="defer"/>
    <style>
        .inline-action { display: inline; }
        .link-button { background: none; border: 0; color: #0000EE; cursor: pointer; padding: 0; text-decoration: underline; }
        .form-title { font-family: Helvetica, sans-serif; }
        .field-label { font-family: Arial, sans-serif; }
    </style>
</head>
<body topmargin="0" leftmargin="0" rightmargin="0">
<table width="100%">
    <tr>
        <td colspan="3" height="30"></td>
    </tr>
    <tr>
        <td width="100">&nbsp;</td>
        <td align="center">
            <table border="0" cellspacing="0" cellpadding="0" width="100%">
                <tr bgcolor="#486ebd" height="30">
                    <th align="LEFT" width="90%">
                        &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                    </th>
                    <td nowrap>
                        &nbsp;
                    </td>
                </tr>
            </table>
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
            <carlos:messages value="${actionMessages}" cssClass="actionMessage"/>
            <table width="100%" border="0" bgcolor="ivory" cellspacing="1" cellpadding="1">
                <tr bgcolor="mediumaquamarine">
                    <th align="right"></th>
                    <th colspan="6" align="left">
                        &nbsp;&nbsp;&nbsp;&nbsp; <fmt:message key="appointment.appointmentTypeList.title"/>
                    </th>
                </tr>
                <tr>
                    <td colspan=7>
                        <center>
                            <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/appointmentTypeSave" method="post">
                                <input TYPE="hidden" NAME="id"
                                       VALUE="${carlos:forHtmlAttribute(form.id)}"/>
                                <table border=0 cellspacing=0 cellpadding=0 width="100%">
                                    <tr bgcolor="#CCCCFF">
                                        <th class="form-title">
                                            <c:choose>
                                                <c:when test="${not empty form.id}"><fmt:message key="appointment.appointmentTypeList.formEditTitle"/></c:when>
                                                <c:otherwise><fmt:message key="appointment.appointmentTypeList.formAddTitle"/></c:otherwise>
                                            </c:choose>
                                        </th>
                                    </tr>
                                </table>
                                <table border="0" cellpadding="0" cellspacing="0" width="100%">
                                    <tr>
                                        <td width="100%">
                                            <table BORDER="0" CELLPADDING="0" CELLSPACING="1" WIDTH="100%"
                                                   BGCOLOR="#C0C0C0">
                                                <tr valign="middle" BGCOLOR="#EEEEFF">
                                                    <td width="30%">
                                                        <div align="right"><label class="field-label" for="appointmentTypeName"><fmt:message key="name"/><fmt:message key="global.labelSeparator"/></label></div>
                                                    </td>
                                                    <td width="25%"><INPUT TYPE="TEXT" NAME="name" id="appointmentTypeName"
                                                                           VALUE="${carlos:forHtmlAttribute(form.name)}"
                                                                           size="10" maxlength="50"
                                                                           required></td>
                                                    <td width="20%">
                                                        <div align="right"><label class="field-label" for="appointmentTypeDuration"><fmt:message key="duration"/><fmt:message key="global.labelSeparator"/></label></div>
                                                    </td>
                                                    <%-- Deliberately text rather than number: a number input blanks any value it
                                                         cannot parse, which would discard the rejected entry the server re-renders
                                                         for correction. --%>
                                                    <td width="25%"><INPUT TYPE="text" NAME="duration" id="appointmentTypeDuration"
                                                                           VALUE="${carlos:forHtmlAttribute(duration)}"
                                                                           size="5"
                                                                           inputmode="numeric"
                                                                           pattern="[1-9][0-9]{0,2}|1[0-3][0-9]{2}|14[0-3][0-9]|1440"
                                                                           title="${carlos:forHtmlAttribute(msgDurationRange)}"
                                                                           maxlength="4" required></td>
                                                </tr>
                                                <tr valign="middle" BGCOLOR="#EEEEFF">
                                                    <td>
                                                        <div align="right"><label class="field-label" for="appointmentTypeReason"><fmt:message key="reason"/><fmt:message key="global.labelSeparator"/></label></div>
                                                    </td>
                                                    <td><TEXTAREA NAME="reason" id="appointmentTypeReason" COLS="40" ROWS="2"
                                                                  maxlength="80">${carlos:forHtmlContent(form.reason)}</TEXTAREA>
                                                    </td>
                                                    <td>
                                                        <div align="right"><label class="field-label" for="appointmentTypeNotes"><fmt:message key="Appointment.formNotes"/><fmt:message key="global.labelSeparator"/></label></div>
                                                    </td>
                                                    <td><TEXTAREA NAME="notes" id="appointmentTypeNotes" COLS="40" ROWS="2"
                                                                  maxlength="80">${carlos:forHtmlContent(form.notes)}</TEXTAREA>
                                                    </td>
                                                </tr>
                                                <tr valign="middle" BGCOLOR="#EEEEFF">
                                                    <td align="right"><label class="field-label" for="appointmentTypeLocation"><fmt:message key="location"/><fmt:message key="global.labelSeparator"/></label></td>
                                                    <td>
                                                        <c:choose>
                                                            <c:when test="${empty siteNames}">
                                                                <input type="text" name="location" id="appointmentTypeLocation"
                                                                       value="${carlos:forHtmlAttribute(form.location)}"
                                                                       size="30" maxlength="255"/>
                                                            </c:when>
                                                            <c:otherwise>
                                                                <select name="location" id="appointmentTypeLocation">
                                                                    <option value=""><fmt:message key="appointment.appointmentTypeList.lblSelectLocation"/></option>
                                                                    <c:forEach var="siteName" items="${siteNames}">
                                                                        <option value="${carlos:forHtmlAttribute(siteName)}" <c:if test="${siteName eq form.location}">selected</c:if>>${carlos:forHtmlContent(siteName)}</option>
                                                                    </c:forEach>
                                                                    <%-- A stored location can name a site that has since been renamed or
                                                                         closed. Without an option of its own a change of another field
                                                                         would clear it. --%>
                                                                    <c:if test="${not empty form.location and not siteNames.contains(form.location)}">
                                                                        <option value="${carlos:forHtmlAttribute(form.location)}" selected>${carlos:forHtmlContent(form.location)}</option>
                                                                    </c:if>
                                                                </select>
                                                            </c:otherwise>
                                                        </c:choose>
                                                    </td>
                                                    <td>
                                                        <div align="right"><label class="field-label" for="appointmentTypeResources"><fmt:message key="Appointment.formResources"/><fmt:message key="global.labelSeparator"/></label></div>
                                                    </td>
                                                    <td><INPUT TYPE="TEXT" NAME="resources" id="appointmentTypeResources"
                                                               VALUE="${carlos:forHtmlAttribute(form.resources)}"
                                                               size="10" maxlength="10"></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                                <table border="0" cellpadding="0" cellspacing="0" width="100%">
                                    <tr bgcolor="#CCCCFF">
                                        <TD nowrap align="center"><input type="submit" value="<fmt:message key='global.btnSave'/>" />
                                            <c:if test="${not empty form.id}">
                                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/appointmentTypeAction"><fmt:message key="appointment.appointmentTypeList.btnNew"/></a>
                                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/appointmentTypeAction"><fmt:message key="global.btnCancel"/></a>
                                            </c:if>
                                        </TD>
                                    </tr>
                                </table>
                            </form>
                        </center>
                    </td>
                </tr>
                <tr bgcolor="silver">
                    <th width="15%" nowrap>
                        <fmt:message key="name"/>
                    </th>
                    <th width="5%" nowrap>
                        <fmt:message key="duration"/>
                    </th>
                    <th width="20%" nowrap>
                        <fmt:message key="reason"/>
                    </th>
                    <th width="20%" nowrap>
                        <fmt:message key="Appointment.formNotes"/>
                    </th>
                    <th width="15%" nowrap>
                        <fmt:message key="location"/>
                    </th>
                    <th width="15%" nowrap>
                        <fmt:message key="Appointment.formResources"/>
                    </th>
                    <th width="10%" nowrap>
                    </th>
                </tr>
                <c:forEach var="type" items="${types}" varStatus="row">
                    <tr bgcolor="${row.index % 2 == 0 ? '#ccCCFF' : '#EEEEFF'}">
                        <td>
                            ${carlos:forHtmlContent(type.name)}
                        </td>
                        <th>
                            <carlos:encode value="${type.duration}"/> <fmt:message key="appointment.appointmentTypeList.msgMinutesAbbrev"/>
                        </th>
                        <th>
                            ${carlos:forHtmlContent(type.reason)}
                        </th>
                        <th>
                            ${carlos:forHtmlContent(type.notes)}
                        </th>
                        <th nowrap>
                            ${carlos:forHtmlContent(type.location)}
                        </th>
                        <th nowrap>
                            ${carlos:forHtmlContent(type.resources)}
                        </th>
                        <th nowrap>
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/appointmentTypeEdit?no=${carlos:forUriComponent(type.id)}"><fmt:message key="global.btnEdit"/></a>
                            &nbsp;&nbsp;
                            <form class="inline-action delete-appointment-type" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/appointment/appointmentTypeDelete" method="post"
                                  data-on-submit="appointmentTypeList.confirmDelete" data-confirm-text="${carlos:forHtmlAttribute(msgDeleteConfirm)}">
                                <input type="hidden" name="no" value="${carlos:forHtmlAttribute(type.id)}"/>
                                <button class="link-button" type="submit"><fmt:message key="global.btnDelete"/></button>
                            </form>
                        </th>
                    </tr>
                </c:forEach>
            </table>
        <td width="100">&nbsp;</td>
    </tr>
</table>
</body>
</html>
