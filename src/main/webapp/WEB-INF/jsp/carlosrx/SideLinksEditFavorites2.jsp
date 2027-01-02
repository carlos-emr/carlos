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
    Included by the prescribing workspace to show editable provider favourites and patient reactions.
    Uses the rxSideMenu view model prepared by RxSideMenuController.

    @since 2026-12-26
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${rxSideMenu.authorized}">
    <carlos:stylesheet href="/css/rx/sideMenu.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/rx/sideMenu.js" defer="defer"/>
    <aside class="PropSheetMenu rx-sidebar" data-choose-favorite-base-url="${carlos:forHtmlAttribute(rxSideMenu.chooseFavoriteBaseUrl)}">
        <c:if test="${rxSideMenu.canReadAllergy}">
            <section class="rx-allergies">
                <h2 class="PropSheetLevel1CurrentItem">
                    <fmt:message key="oscarRx.sideLinks.msgAllergies"/><c:if test="${rxSideMenu.allergies.complete}"> (<carlos:encode value="${rxSideMenu.allergyCount}"/>)</c:if>
                    <a id="cmdAllergies" href="${carlos:forHtmlAttribute(rxSideMenu.allergiesUrl)}"><fmt:message key="carlosrx.open"/></a>
                </h2>
                <c:set var="rxSidebarAllergies" value="${rxSideMenu.allergies}"/>
                <%@ include file="activeAllergies.jspf" %>
            </section>
        </c:if>
        <div class="rx-chart-sidebar">
            <c:if test="${rxSideMenu.canReadResearch}">
                <section class="rx-diseases">
                    <h2 class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgDiseases"/></h2>
                    <c:if test="${rxSideMenu.diseaseErrorCount > 0}">
                        <p role="alert">Please report error to support.</p>
                    </c:if>
                    <c:forEach var="codeDescr" items="${rxSideMenu.diseaseDescriptions}">
                        <p class="PropSheetMenuItemLevel1"><carlos:encode value="${codeDescr}" context="html"/></p>
                    </c:forEach>
                    <c:if test="${empty rxSideMenu.diseaseDescriptions}">
                        <p><fmt:message key="carlosrx.none"/></p>
                    </c:if>
                </section>
            </c:if>

            <c:if test="${rxSideMenu.canReadRx}">
                <section class="rx-history">
                    <h2 class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgMedHistory"/></h2>
                    <c:forEach var="noteText" items="${rxSideMenu.medHistoryNotes}">
                        <p class="PropSheetMenuItemLevel1"><carlos:encode value="${noteText}" context="html"/></p>
                    </c:forEach>
                    <c:if test="${empty rxSideMenu.medHistoryNotes}">
                        <p><fmt:message key="carlosrx.none"/></p>
                    </c:if>
                </section>
            </c:if>

            <c:if test="${rxSideMenu.canStageFavorites}">
                <section class="rx-favorites">
                    <h2 class="PropSheetLevel1CurrentItem"><fmt:message key="oscarRx.sideLinks.msgFavorites"/>
                        <a href="${carlos:forHtmlAttribute(rxSideMenu.editFavoritesUrl)}"><fmt:message key="oscarRx.sideLinks.EditFavorites"/></a>
                    </h2>
                    <c:forEach var="favoriteGroup" items="${rxSideMenu.favoriteGroups}">
                        <details open class="rx-favorite-group">
                            <summary><carlos:encode value="${favoriteGroup.name}"/></summary>
                            <c:forEach var="favorite" items="${favoriteGroup.items}">
                                <p class="PropSheetMenuItemLevel1">
                                    <button type="button" class="rx-favorite-template"
                                            data-on-click="rx.sideMenu.useFavorite"
                                            data-favorite-id="${carlos:forHtmlAttribute(favorite.id)}"
                                            title="${carlos:forHtmlAttribute(favorite.name)}"><carlos:encode value="${favorite.name}"/></button>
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
                                                title="${carlos:forHtmlAttribute(favorite.name)}"><carlos:encode value="${favorite.name}"/></button>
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
                                            title="${carlos:forHtmlAttribute(favorite.name)}"><carlos:encode value="${favorite.name}"/></button>
                                </p>
                            </c:forEach>
                        </c:otherwise>
                    </c:choose>

                    <p class="rx-favorite-management">
                        <a href="${carlos:forHtmlAttribute(rxSideMenu.favoriteGroupsUrl)}"><fmt:message key="oscarRx.groups.title"/></a>
                        <a href="${carlos:forHtmlAttribute(rxSideMenu.copyFavoritesUrl)}"><fmt:message key="oscarRx.sideLinks.CopyFavorites"/></a>
                    </p>
                </section>
            </c:if>
        </div>
    </aside>
</c:if>
