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
    Includes provider favourites and patient warnings without favourite-edit links. Uses the
    rxSideMenu view model prepared by RxSideMenuController.

    @since 2026-12-26
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${rxSideMenu.authorized}">
    <td class="rx-side-menu-cell">
        <carlos:stylesheet href="/css/rx/sideMenu.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/sideMenu.js" defer="defer"/>
        <div class="PropSheetMenu" data-choose-favorite-base-url="${carlos:forHtmlAttribute(rxSideMenu.chooseFavoriteBaseUrl)}">

            <c:if test="${rxSideMenu.canReadAllergy}">
                <p class="${carlos:forHtmlAttribute(rxSideMenu.allergyHeadingClass)}"><fmt:message key="oscarRx.sideLinks.msgAllergies"/><c:if test="${rxSideMenu.allergies.complete}"> (<carlos:encode value="${rxSideMenu.allergyCount}"/>)</c:if></p>
                <c:set var="rxSidebarAllergies" value="${rxSideMenu.allergies}"/>
                <%@ include file="activeAllergies.jspf" %>
            </c:if>

            <c:if test="${rxSideMenu.canStageFavorites}">
                <p class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgFavorites"/></p>
                <c:forEach var="favorite" items="${rxSideMenu.allFavorites}">
                    <p class="PropSheetMenuItemLevel1">
                        <button type="button" class="rx-link"
                                data-on-click="rx.sideMenu.useFavorite"
                                data-favorite-id="${carlos:forHtmlAttribute(favorite.id)}"
                                title="${carlos:forHtmlAttribute(favorite.name)}"><carlos:encode value="${favorite.name}" context="html"/></button>
                    </p>
                </c:forEach>
            </c:if>
        </div>
    </td>
</c:if>
