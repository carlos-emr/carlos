<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Copies selected medication favourites to the signed-in provider. Uses the page view model
    prepared by CopyFavoritesController.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${not page.sessionValid}">
    <c:redirect url="error.html"/>
</c:if>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="SearchDrug.title.CopyFavorites"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/carlosrx/styles.css"/>
        <carlos:stylesheet href="/carlosrx/forms.css"/>
        <carlos:stylesheet href="/css/rx/copyFavorites.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/copyFavorites.js" defer="defer"/>
    </head>
    <body>
        <form action="${carlos:forHtmlAttribute(page.copyFavoriteAction)}" method="post">
            <button type="submit" hidden aria-hidden="true" tabindex="-1"></button>
            <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>

            <table role="presentation" class="rx-copy-layout rx-layout">
                <jsp:include page="/carlosrx/TopLinksFragment"/>

                <tr>
                    <td class="rx-copy-full">
                        <table role="presentation" class="rx-copy-full">
                            <tr>
                                <td>
                                    <div class="DivCCBreadCrumbs">
                                        <a href="${carlos:forHtmlAttribute(page.searchDrugUrl)}">
                                            <fmt:message key="SearchDrug.title"/>
                                        </a> &gt;
                                        <b>
                                            <fmt:message key="SearchDrug.title.CopyFavorites"/>
                                        </b>
                                    </div>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <div class="DivContentPadding">
                                        <a class="ControlPushButton" href="${carlos:forHtmlAttribute(page.searchDrugUrl)}">Back to Search For Drug</a>
                                    </div>
                                </td>
                            </tr>

                            <tr>
                                <td>
                                    <fieldset class="DivContentPadding">
                                        <legend>Share my favorites</legend>
                                        <label><input type="radio" name="rb_share" value="1" ${page.shareFavorites ? 'checked' : ''}/> Allow other providers to copy my favorites</label>
                                        <label><input type="radio" name="rb_share" value="0" ${not page.shareFavorites ? 'checked' : ''}/> Keep my favorites private</label>
                                        <input type="submit" value="Save sharing preference" formaction="${carlos:forHtmlAttribute(page.saveSharingAction)}"/>
                                    </fieldset>
                                    <c:if test="${not empty page.copiedFavoritesCount}">
                                        <p><output><carlos:encode value="${page.copiedFavoritesCount}"/> favorites copied to your favorites.</output></p>
                                    </c:if>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <div class="DivContentPadding">
                                        <div class="DivContentTitle">Choose a provider who shares favorites</div>
                                    </div>
                                </td>
                            </tr>

                            <tr>
                                <td>
                                    <div class="DivContentPadding">
                                        <table role="presentation" class="rx-padded">
                                            <tr>
                                                <td>
                                                    <select name="ddl_provider" aria-label="Provider sharing favorites"
                                                            data-on-change="rx.copyFavorites.submitProvider">
                                                        <option value=""> Select Provider</option>
                                                        <c:forEach var="providerOption" items="${page.providers}">
                                                            <option value="${carlos:forHtmlAttribute(providerOption.providerNo)}"
                                                                    ${providerOption.selected ? 'selected' : ''}>
                                                                <carlos:encode value="${providerOption.formattedName}"/>
                                                            </option>
                                                        </c:forEach>
                                                    </select>
                                                    <input type="submit" value="Copy to my Favorites" name="b_copy"
                                                           formaction="${carlos:forHtmlAttribute(page.copySelectedAction)}"/>
                                                </td>
                                            </tr>

                                            <c:forEach var="fav" items="${page.favorites}" varStatus="status">
                                                <tr class="tblRow rx-copy-row" name="record${status.index}Line1">
                                                    <td colspan="2">
                                                        <input type="checkbox" name="favoriteIds" id="selected${status.index}"
                                                               value="${carlos:forHtmlAttribute(fav.id)}"/>
                                                        <label for="selected${status.index}"><b>Copy <carlos:encode value="${fav.favoriteName}"/></b></label>
                                                    </td>
                                                </tr>

                                                <tr class="tblRow rx-copy-row" name="record${status.index}Line2">
                                                    <td><b>Drug:</b> <carlos:encode value="${fav.drugName}"/></td>
                                                    <td colspan="5"><b>Generic Name:</b> <carlos:encode value="${fav.genericName}"/></td>
                                                </tr>

                                                <tr class="tblRow rx-copy-row" name="record${status.index}Line3">
                                                    <td><b>Take:</b> <carlos:encode value="${fav.takeMin}"/> to <carlos:encode value="${fav.takeMax}"/></td>
                                                    <td><b>Instructions:</b> <carlos:encode value="${fav.instructions}"/></td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>
        </form>
    </body>
</html>
