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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${rxSideMenu.authorized}">
    <carlos:stylesheet href="/css/rx/sideMenu.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/rx/sideMenu.js" defer="defer"/>
    <div class="PropSheetMenu" data-choose-favorite-base-url="${carlos:forHtmlAttribute(rxSideMenu.chooseFavoriteBaseUrl)}">

        <c:if test="${rxSideMenu.canReadAllergy}">
            <p class="${carlos:forHtmlAttribute(rxSideMenu.allergyHeadingClass)}">
                <fmt:message key="oscarRx.sideLinks.msgAllergies"/>
                <a name="cmdAllergies" href="${carlos:forHtmlAttribute(rxSideMenu.allergiesUrl)}"
                   class="rx-allergies-add-link">+</a>
            </p>
            <c:set var="rxSidebarAllergies" value="${rxSideMenu.allergies}"/>
            <%@ include file="activeAllergies.jspf" %>
        </c:if>

        <c:if test="${rxSideMenu.canReadResearch}">
            <p class="PropSheetLevel1CurrentItem">
                <fmt:message key="oscarRx.sideLinks.msgDiseases"/>
            </p>
            <c:if test="${rxSideMenu.diseaseErrorCount > 0}">
                <p class="PropSheetMenuItemLevel1" role="alert">Please report error to support.</p>
            </c:if>
            <c:forEach var="codeDescr" items="${rxSideMenu.diseaseDescriptions}">
                <p class="PropSheetMenuItemLevel1"><carlos:encode value="${codeDescr}" context="html"/></p>
            </c:forEach>
        </c:if>

        <c:if test="${rxSideMenu.canReadRx}">
            <p class="PropSheetLevel1CurrentItem">
                <fmt:message key="oscarRx.sideLinks.msgMedHistory"/>
            </p>
            <c:forEach var="noteText" items="${rxSideMenu.medHistoryNotes}">
                <p class="PropSheetMenuItemLevel1"><carlos:encode value="${noteText}" context="html"/></p>
            </c:forEach>
        </c:if>

        <p><a href="${carlos:forHtmlAttribute(rxSideMenu.favoriteGroupsUrl)}"><fmt:message key="oscarRx.groups.title"/></a></p>
        <p class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgFavorites"/>
            <a href="${carlos:forHtmlAttribute(rxSideMenu.editFavoritesUrl)}"><fmt:message key="oscarRx.sideLinks.EditFavorites"/></a>
            <a href="${carlos:forHtmlAttribute(rxSideMenu.copyFavoritesUrl)}"><fmt:message key="oscarRx.sideLinks.CopyFavorites"/></a>
        </p>

        <c:forEach var="favoriteGroup" items="${rxSideMenu.favoriteGroups}">
            <details open class="rx-favorite-group">
                <summary><carlos:encode value="${favoriteGroup.name}"/></summary>
                <c:forEach var="favorite" items="${favoriteGroup.items}">
                    <p class="PropSheetMenuItemLevel1">
                        <button type="button" class="rx-favorite-template"
                                data-on-click="rx.sideMenu.useFavorite"
                                data-favorite-id="${carlos:forHtmlAttribute(favorite.id)}"
                                title="${carlos:forHtmlAttribute(favorite.name)}"><carlos:encode value="${favorite.shortName}"/></button>
                    </p>
                </c:forEach>
            </details>
        </c:forEach>

        <c:choose>
            <c:when test="${rxSideMenu.hasGroups}">
                <details open class="rx-favorite-group">
                    <summary><fmt:message key="oscarRx.groups.ungrouped"/></summary>
                    <c:forEach var="favorite" items="${rxSideMenu.ungroupedFavorites}">
                        <p class="PropSheetMenuItemLevel1">
                            <button type="button" class="rx-favorite-template"
                                    data-on-click="rx.sideMenu.useFavorite"
                                    data-favorite-id="${carlos:forHtmlAttribute(favorite.id)}"
                                    title="${carlos:forHtmlAttribute(favorite.name)}"><carlos:encode value="${favorite.shortName}"/></button>
                        </p>
                    </c:forEach>
                </details>
            </c:when>
            <c:otherwise>
                <c:forEach var="favorite" items="${rxSideMenu.ungroupedFavorites}">
                    <p class="PropSheetMenuItemLevel1">
                        <button type="button" class="rx-favorite-template"
                                data-on-click="rx.sideMenu.useFavorite"
                                data-favorite-id="${carlos:forHtmlAttribute(favorite.id)}"
                                title="${carlos:forHtmlAttribute(favorite.name)}"><carlos:encode value="${favorite.shortName}"/></button>
                    </p>
                </c:forEach>
            </c:otherwise>
        </c:choose>

    </div>
</c:if>
