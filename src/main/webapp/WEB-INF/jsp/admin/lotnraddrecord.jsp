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
    Purpose: Display the result of adding or restoring a vaccine lot number.
    Data: resultMsg and prevention from VaccineLotController.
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
        <title><fmt:message key="admin.lotaddrecord.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/css/admin/vaccineLot.css"/>
    </head>

    <body class="lotnr-page">
    <div class="lotnr-center">
        <table class="lotnr-banner">
            <tr class="lotnr-banner-primary">
                <th><fmt:message key="admin.lotaddrecord.description"/></th>
            </tr>
        </table>
        <carlos:encode value="${resultMsg}" context="html"/>
        <br/>
        <a href="${pageContext.request.contextPath}/admin/ViewLotNrAddRecordHtm?prevention=${carlos:forUriComponent(prevention)}"><fmt:message key="admin.lotaddrecord.btnAddAnother"/>
            <carlos:encode value="${prevention}" context="html"/>
        </a> <br/>
        <a href="${pageContext.request.contextPath}/admin/LotNrSearchResults?search_mode=search_prev&amp;keyword=${carlos:forUriComponent(prevention)}&amp;orderby=prevention_type&amp;dboperation=lotnr_search_prevention&amp;limit1=0&amp;limit2=10&amp;button=submit"><fmt:message key="admin.lotaddrecord.btnViewLots"/>
            <carlos:encode value="${prevention}" context="html"/>
        </a>
    </div>
    </body>
</html>
