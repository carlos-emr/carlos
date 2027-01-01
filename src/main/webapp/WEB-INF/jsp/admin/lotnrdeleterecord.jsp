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
    Purpose: Display the result of soft-deleting a vaccine lot number record.
    Data: resultMsg from VaccineLotController.
    @since 2026-12-29
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <title><fmt:message key="admin.lotdeleterecord.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/css/admin/vaccineLot.css"/>
    </head>

    <body class="lotnr-page">
    <div class="lotnr-center">
        <table class="lotnr-banner">
            <tr class="lotnr-banner-primary">
                <th><fmt:message key="admin.lotdeleterecord.description"/></th>
            </tr>
        </table>
        <carlos:encode value="${resultMsg}" context="html"/>
    </div>
    </body>
</html>
