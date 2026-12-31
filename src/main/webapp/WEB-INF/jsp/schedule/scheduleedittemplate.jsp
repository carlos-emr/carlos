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

<%-- The day templates of a provider, or those for everybody: one can be opened, changed, added and deleted. --%>
<%@ page contentType="text/html; charset=UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="editor" value="${pageContext.request.contextPath}/schedule/EditTemplate"/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <title><fmt:message key="schedule.scheduleedittemplate.title"/></title>

        <script language="JavaScript">
            function setfocus() {
                this.focus();
                document.addtemplatecode.name.focus();
                document.addtemplatecode.name.select();
            }
        </script>
    </head>
    <body bgcolor="ivory" bgproperties="fixed" onLoad="setfocus()"
          topmargin="0" leftmargin="0" rightmargin="0">

    <table border="0" width="100%">
        <tr>
            <td width="50" bgcolor="#009966">&nbsp;</td>
            <td align="center">

                <form name="addtemplatecode1" method="post" action="${editor}Open">
                    <table width="100%" border="0" cellspacing="0" cellpadding="5">
                        <tr bgcolor="#CCFFCC">
                            <td nowrap>
                                <p><fmt:message key="schedule.scheduleedittemplate.formProvider"/>: <carlos:encode value="${form.providername}"/>
                                </p>
                            </td>
                            <td align='right'><select name="name">
                                <c:forEach var="template" items="${templates}">
                                <option value="${carlos:forHtmlAttribute(template.id.name)}"><carlos:encode value="${template.id.name} |${template.summary}"/></option>
                                </c:forEach>
                            </select>
                            <input type="hidden" name="providerid" value="${carlos:forHtmlAttribute(form.providerid)}">
                            <input type="hidden" name="providername" value="${carlos:forHtmlAttribute(form.providername)}"></td>
                            <td align='right'><input type="submit"
                                                     value='<fmt:message key="schedule.scheduleedittemplate.btnEdit"/>'>
                            </td>
                        </tr>
                    </table>
                </form>

                <form name="addtemplatecode2" method="get" action="${editor}">
                    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="95%">
                        <tr>
                            <td width="50%" align="right">&nbsp;
                            <select name="step" onChange="this.form.submit()">
                                <c:forTokens var="minutes" items="5,10,15,20,30" delims=",">
                                <option value="${minutes}" <c:if test="${minutes eq step}">selected</c:if>>${minutes}</option>
                                </c:forTokens>
                            </select>
                            <input type="hidden" name="providerid" value="${carlos:forHtmlAttribute(form.providerid)}">
                            <input type="hidden" name="providername" value="${carlos:forHtmlAttribute(form.providername)}">
                            <input type="submit" value='<fmt:message key="encounter.Index.btnGo"/>'>
                            </td>
            </td>
        </tr>
    </table>
    </form>
    <%-- The Enter key in a field would press Save, and an existing template would be replaced by the empty form. --%>
    <form name="addtemplatecode" method="post" action="${editor}Save"
          onkeydown="return event.key !== 'Enter' || event.target.tagName !== 'INPUT' || /^(submit|button|image|reset|file|color)$/.test(event.target.type);">
        <table width="95%" border="1" cellspacing="0" cellpadding="2"
               bgcolor="silver">
            <tr bgcolor="#FOFOFO" align="center">
                <td colspan=3><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                    color="red"><fmt:message key="schedule.scheduleedittemplate.msgMainLabel"/></font></td>
            </tr>
            <c:if test="${not empty nameProblem}">
            <tr bgcolor='ivory'>
                <td colspan="3"><span role="alert" style="color: red"><c:choose><c:when test="${nameProblem eq 'MISSING'}"><fmt:message key="schedule.scheduleedittemplate.msgNameMissing"/></c:when><c:otherwise><fmt:message key="schedule.scheduleedittemplate.msgPublicNameTooLong"/></c:otherwise></c:choose></span></td>
            </tr>
            </c:if>
            <tr bgcolor='ivory'>
                <td nowrap><fmt:message key="schedule.scheduleedittemplate.formTemplateName"/>:
                </td>
                <td><input type="text" name="name" size="30" maxlength="20"
                        value="${carlos:forHtmlAttribute(name)}">
                    <span style="font-size: x-small"><c:choose><c:when test="${isPublic}"><fmt:message key="schedule.scheduleedittemplate.msgPublicNameLength"/></c:when><c:otherwise><fmt:message key="schedule.scheduleedittemplate.msgLessTwentyChars"/></c:otherwise></c:choose></span></td>
                <td></td>
            </tr>
            <tr bgcolor='ivory'>
                <td><fmt:message key="schedule.scheduleedittemplate.formSummary"/>:
                </td>
                <td><input type="text" name="summary" size="30" maxlength="30"
                        value="${carlos:forHtmlAttribute(summary)}"></td>
                <td nowrap><a href=#
                              title="<c:forEach var="code" items="${codes}">${carlos:forHtmlAttribute(code.code)} - ${carlos:forHtmlAttribute(code.description)}
</c:forEach>"><fmt:message key="schedule.scheduleedittemplate.formTemplateCode"/></a></td>
            </tr>
            <tr bgcolor='ivory'>
                <td colspan='3' align='center'>
                    <table>
                        <c:forEach var="hour" begin="0" end="23">
                        <c:if test="${hour % 4 eq 0}"><tr></c:if>
                            <td bgcolor='silver'>${hour lt 10 ? '0' : ''}${hour}:00</td>
                            <c:forEach var="field" begin="0" end="${fieldsOfAnHour - 1}">
                            <c:set var="number" value="${hour * fieldsOfAnHour + field}"/>
                            <td><input type="text" name="timecode${number}" size="1" maxlength="1"
                                       value="${carlos:forHtmlAttribute(letters[number])}"></td>
                            </c:forEach>
                        <c:if test="${hour % 4 eq 3}"></tr></c:if>
                        </c:forEach>
                    </table>
                </td>
            </tr>
        </table>


        <table width="100%" border="0" cellspacing="0" cellpadding="2"
               bgcolor="silver">
            <tr bgcolor="#FOFOFO">
                <td align="right">
                    <input type="hidden" name="providerid" value="${carlos:forHtmlAttribute(form.providerid)}">
                    <input type="hidden" name="providername" value="${carlos:forHtmlAttribute(form.providername)}">
                    <input type="submit" value='<fmt:message key="schedule.scheduleedittemplate.btnSave"/>'>
                    <input type="button" name="Button"
                           value='<fmt:message key="global.btnExit"/>'
                           onclick="window.close()">
                    <input type="submit" formaction="${editor}Delete" style="float: left"
                           value='<fmt:message key="schedule.scheduleedittemplate.btnDelete"/>'></td>
            </tr>
        </table>
    </form>

    </td>
    </tr>
    </table>

    </body>
</html>
