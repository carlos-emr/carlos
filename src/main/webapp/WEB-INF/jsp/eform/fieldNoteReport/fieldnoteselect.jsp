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

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<html>
    <head>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="admin.fieldNote.selectEforms"/></title>
        <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/OscarStandardLayout.css">
        <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/eformStyle.css">
        <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/global.js"></script>
        <script language="javascript">
            function remove_select(fid) {
                document.unselectFieldNoteForm.unselect_eform.value = fid;
                document.unselectFieldNoteForm.submit();
            }
        </script>
    </head>
    <body>

    <div class="eformInputHeading" align="center">
        <fmt:message key="admin.fieldNote.selectEforms"/>
    </div>
    <input type="button" value="<fmt:message key="admin.fieldNote.back"/>"
           onclick="window.location.href='fieldnotereport'"/>

    <form name="unselectFieldNoteForm" action="UnselectFieldNoteEForm" method="post">
        <input type="hidden" name="unselect_eform"/>
    </form>
    <form name="selectFieldNoteForm" action="SelectFieldNoteEForms" method="post">

        <table class="elements" width="100%">
            <tr bgcolor="#CCCCFF">
                <th><fmt:message key="eform.uploadhtml.btnFormName"/></a></th>
                <th><fmt:message key="eform.uploadhtml.btnSubject"/></a></th>
                <th><fmt:message key="eform.uploadhtml.btnFile"/></a></th>
                <th><fmt:message key="eform.uploadhtml.btnDate"/></a></th>
                <th><fmt:message key="eform.uploadhtml.btnTime"/></th>
                <th><fmt:message key="eform.uploadhtml.btnRoleType"/></th>
                <th><fmt:message key="eform.uploadhtml.msgAction"/></th>
            </tr>
            <tr class="eformInputHeadingActive" style="color: #707070;">
                <td colspan="7">
                    <c:choose><c:when test="${empty selectedForms}"><fmt:message key="admin.fieldNote.noFieldNote"/></c:when><c:otherwise><fmt:message key="admin.fieldNote.eformSelected"/></c:otherwise></c:choose>
                </td>
            </tr>
            <c:forEach items="${selectedForms}" var="form">
            <tr>
                <td width="25%" style="padding-left: 4px;">
                    <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/eform/efmshowform_data?fid=${form.id}"
                       target="_blank"><carlos:encode value="${form.formName}"/>
                    </a>
                </td>
                <td width="30%" style="padding-left: 4px"><carlos:encode value="${form.subject}"/>
                </td>
                <td width="25%" style="padding-left: 4px"><carlos:encode value="${form.fileName}"/>
                </td>
                <td nowrap align='center' width="10%"><carlos:encode value="${form.formDate}"/>
                </td>
                <td nowrap align='center' width="10%"><carlos:encode value="${form.formTime}"/>
                </td>
                <td nowrap align='center' width="10%"><carlos:encode value="${form.roleType}"/>
                </td>
                <td nowrap align='center'>
                    <a href="#" title="<fmt:message key="admin.fieldNote.unselectEform"/>"
                       onclick="remove_select(${form.id}); return false;"><fmt:message key="admin.fieldNote.unselect"/></a>
                </td>
            </tr>
            </c:forEach>
            <tr>
                <td colspan="7">
                    &nbsp;<br/>&nbsp;
                </td>
            </tr>
            <c:forEach items="${offeredForms}" var="form">
            <tr style="background-color: #F2F2F2;">
                <td width="25%" style="padding-left: 4px;">
                    <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/eform/efmshowform_data?fid=${form.id}"
                       target="_blank"><carlos:encode value="${form.formName}"/>
                    </a>
                </td>
                <td width="30%" style="padding-left: 4px"><carlos:encode value="${form.subject}"/>
                </td>
                <td width="25%" style="padding-left: 4px"><carlos:encode value="${form.fileName}"/>
                </td>
                <td nowrap align='center' width="10%"><carlos:encode value="${form.formDate}"/>
                </td>
                <td nowrap align='center' width="10%"><carlos:encode value="${form.formTime}"/>
                </td>
                <td nowrap align='center' width="10%"><carlos:encode value="${form.roleType}"/>
                </td>
                <td nowrap align='center'>
                    <input type="checkbox" value="${form.id}"
                           title="<fmt:message key="admin.fieldNote.addEform"/>" name="selected_eform"/>
                </td>
            </tr>
            </c:forEach>
            <tr>
                <td colspan="7" align="right">
                    <fmt:message key="admin.fieldNote.enterCustomName"/>:
                    <input type="text" name="custom_name" size="60"/>
                </td>
            </tr>
            <tr>
                <td colspan="7" align="right">
                    <input type="submit" value="<fmt:message key="admin.fieldNote.submit"/>"/>
                </td>
            </tr>
        </table>

    </form>
    </body>
</html>
