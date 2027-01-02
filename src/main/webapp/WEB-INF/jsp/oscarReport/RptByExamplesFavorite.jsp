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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>

<%--
    RptByExamplesFavorite.jsp
    =========================
    Purpose: Edit a saved Query-by-Example favorite before returning to the
             favorites list.

    Features:
    - Enforced by QueryByExampleFavouriteController (_report or _admin read privilege)
    - Strict script policy with carlosPage.js navigation action
    - Localized favorite-name and SQL editing form
    - POST-only submission to RptByExamplesFavorite

    Data (from QueryByExampleFavouriteController):
    - favorite — the favorite (id, name, query); a new one has no id

    @since 2001-2002
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnAdd" var="addLabel"/>
<fmt:message key="oscarReport.RptByExample.MsgCancel" var="cancelLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <style>
            .report-favorite-layout {
                display: grid;
                grid-template-columns: minmax(0, 130px) minmax(400px, 1fr);
            }
            .report-favorite-layout > div {
                box-sizing: border-box;
            }
            .report-favorite-title {
                align-items: center;
                display: flex;
                padding: 0 6px;
            }
            .report-favorite-content {
                height: auto;
                padding: 8px 6px;
            }
            .report-favorite-fields {
                display: grid;
                gap: 8px;
            }
            .report-favorite-field {
                align-items: center;
                display: flex;
                gap: 8px;
            }
            .report-favorite-field label {
                flex: 0 0 100px;
                font-weight: bold;
            }
            .report-favorite-query-field {
                align-items: flex-start;
            }
            .report-favorite-actions {
                padding-left: 108px;
            }
        </style>
        <title><fmt:message key="oscarReport.RptByExample.MsgQueryByExamples"/> - <fmt:message key="oscarReport.RptByExample.MsgEditMyFavorite"/></title>
    </head>

    <body vlink="#0000FF" class="BodyStyle">
    <form action="${pageContext.request.contextPath}/oscarReport/RptByExamplesFavorite" method="post">
        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(favorite.id)}"/>
        <div class="MainTable report-favorite-layout" id="scrollNumber1">
            <div class="MainTableTopRowLeftColumn report-favorite-title">
                <fmt:message key="oscarReport.CDMReport.msgReport"/>
            </div>
            <div class="MainTableTopRowRightColumn report-favorite-title">
                <div class="TopStatusBar report-favorite-title">
                    <fmt:message key="oscarReport.RptByExample.MsgQueryByExamples"/> -
                    <fmt:message key="oscarReport.RptByExample.MsgEditMyFavorite"/>
                </div>
            </div>
            <div class="MainTableLeftColumn"></div>
            <div class="MainTableRightColumn report-favorite-content">
                <div class="report-favorite-fields">
                    <div class="report-favorite-field">
                        <label for="favoriteName"><fmt:message key="oscarReport.RptByExample.MsgMyFavorites"/></label>
                        <input id="favoriteName" type="text" name="favoriteName" size="40"
                               value="${carlos:forHtmlAttribute(favorite.name)}"/>
                    </div>
                    <div class="report-favorite-field report-favorite-query-field">
                        <label for="query"><fmt:message key="oscarReport.RptByExample.MsgQuery"/></label>
                        <textarea id="query" name="query" cols="80" rows="3">${carlos:forHtmlContent(favorite.query)}</textarea>
                    </div>
                    <div class="report-favorite-field report-favorite-actions">
                        <input type="submit" value="${carlos:forHtmlAttribute(addLabel)}"/>
                        <input type="button"
                               value="${carlos:forHtmlAttribute(cancelLabel)}"
                               data-on-click="go-back"/>
                    </div>
                </div>
            </div>
            <div class="MainTableBottomRowLeftColumn"></div>
            <div class="MainTableBottomRowRightColumn"></div>
        </div>
    </form>
    </body>
</html>
