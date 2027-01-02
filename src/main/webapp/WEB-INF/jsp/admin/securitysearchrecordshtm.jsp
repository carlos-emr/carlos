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
    Purpose: Search security (login) records form.
    Access is enforced by LoginRecordController#showSearch (_admin or _admin.userAdmin read).
    @since 2001
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="admin.securitysearchrecordshtm.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
    </head>

    <body style="margin-top: 0; margin-left: 0; margin-right: 0;">
    <div style="text-align: center;">
        <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
            <tr style="background-color: #486ebd;">
                <th style="text-align: center;"><span style="font-family: Helvetica, Arial, sans-serif; color: #FFFFFF;">
                    <fmt:message key="admin.securitysearchrecordshtm.description"/></span></th>
            </tr>
        </table>

        <form method="post" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/SecuritySearchResults" name="searchprovider">
            <table style="border: 0; border-spacing: 0; width: 100%; background-color: #C4D9E7;" role="presentation">
                <tr style="vertical-align: top;">
                    <td rowspan="2" style="text-align: right; vertical-align: middle;"><span style="font-family: Verdana, sans-serif; color: #0000FF; font-weight: bold; font-style: italic;"><fmt:message key="admin.securitysearchrecordshtm.msgCriteria"/></span></td>
                    <td style="white-space: nowrap;"><span style="font-size: x-small; font-family: Verdana, sans-serif; color: #0000FF;">
                        <label><input type="radio" name="search_mode" value="search_username">
                        <fmt:message key="admin.securityrecord.formUserName"/></label></span></td>

                    <td style="white-space: nowrap;"><span style="font-size: x-small; font-family: Verdana, sans-serif; color: #0000FF;">
                        <label><input type="radio" checked name="search_mode" value="search_providerno">
                        <fmt:message key="admin.securityrecord.formProviderNo"/></label></span></td>
                    <td rowspan="2" style="vertical-align: middle; text-align: left;">
                        <input type="text" name="keyword" size="17" maxlength="100" data-start="focus-and-select" aria-label="<fmt:message key='admin.securitysearchrecordshtm.msgCriteria'/>">
                        <input type="hidden" name="orderby" value="user_name">
                        <input type="hidden" name="limit1" value="0">
                        <input type="hidden" name="limit2" value="10">
                        <input type="submit" name="button" value="<fmt:message key='admin.securitysearchrecordshtm.btnSearch'/>">
                    </td>
                </tr>
                <tr>
                    <td style="white-space: nowrap;"><span style="font-size: x-small; font-family: Verdana, sans-serif; color: #0000FF;"><fmt:message key="admin.securitysearchrecordshtm.reserved"/></span></td>
                    <td style="white-space: nowrap;"></td>
                </tr>
            </table>
        </form>
    </div>
    </body>
</html>
