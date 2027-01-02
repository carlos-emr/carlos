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
    Renders the medication profile or reprint history for the patient identified by demographicNo.
    The show, status, longTermOnly and drugLocation filters select visible rows. The history and
    heading parameters control the history display. Read, write and update privileges gate controls.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="SearchDrug.msgReason_help" var="msgReasonHelp"/>
<fmt:message key="SearchDrug.msgHideCPP_help" var="msgHideCppHelp"/>
<fmt:message key="SearchDrug.msgHideCPP" var="msgHideCpp"/>
<fmt:message key="WriteScript.msgLongTermMedication" var="msgLongTermMedication"/>
<fmt:message key="carlosrx.moveDown" var="msgMoveDown"/>
<fmt:message key="carlosrx.moveUp" var="msgMoveUp"/>
<carlos:scriptPolicy/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/carlosrx/listDrugs.js" defer="defer"/>
<c:choose>
    <c:when test="${page.historyMode}">
        <div id="reprintHistory" data-start="carlosrx.listDrugs">
            <c:if test="${page.profileEmpty}"><fmt:message key="carlosrx.none"/></c:if>
            <c:forEach var="group" items="${page.reprintGroups}">
                <c:set var="scriptEnteredDate" value="${group.scriptEnteredDate}" scope="request"/>
                <div class="reprintRxItem">
                    <div class="reprintRxItemHeading">
                        <%@ include file="/WEB-INF/jspf/rx-script-entered-date.jspf" %>
                        <button type="button" class="rx-link"
                                ${not group.localScript ? 'disabled="disabled"' : ''}
                                data-script="${carlos:forHtmlAttribute(group.scriptNo)}"
                                data-on-click="carlosrx.showPreviousPrints">
                            <fmt:message key="SearchDrug.Print"/> (<carlos:encode value="${group.numPrints}"/>)
                        </button>
                    </div>
                    <c:forEach var="item" items="${group.items}">
                        <button type="button" class="rx-link"
                                ${not item.localScript ? 'disabled="disabled"' : ''}
                                data-script="${carlos:forHtmlAttribute(item.scriptNo)}"
                                data-on-click="carlosrx.reprint"><carlos:encode value="${item.displayText}"/></button>
                    </c:forEach>
                </div>
            </c:forEach>
        </div>
    </c:when>
    <c:otherwise>
        <c:if test="${page.heading != null}">
            <h4 style="margin-bottom:1px;margin-top:3px;">
                <c:choose>
                    <c:when test="${page.headingKey != null}"><fmt:message key="${page.headingKey}"/></c:when>
                    <c:otherwise><carlos:encode value="${page.heading}"/></c:otherwise>
                </c:choose>
            </h4>
        </c:if>
        <div><source:cdsSourceFields demographicNo="${page.demographicNo}" category="MedicationsAndTreatments"/></div>
        <div class="drugProfileText" data-start="carlosrx.listDrugs"
             data-settings="${carlos:forJsonAttribute(page.settings)}">
            <table class="list-drugs sortable" id="Drug_table${carlos:forHtmlAttribute(page.heading)}">
                <tr>
                    <th scope="col" class="rx-extra"><fmt:message key="carlosrx.entered"/></th>
                    <th scope="col"><fmt:message key="SearchDrug.msgRxDate"/></th>
                    <th scope="col" data-sort="number"><fmt:message key="carlosrx.daysToExpiry"/></th>
                    <th scope="col" class="rx-action"><fmt:message key="carlosrx.shortLongTerm"/></th>
                    <th scope="col"><fmt:message key="SearchDrug.msgPrescription"/></th>
                    <c:if test="${page.canWriteRx}">
                        <th scope="col" class="rx-action"><fmt:message key="SearchDrug.msgReprescribe"/></th>
                        <c:if test="${page.showDeleteColumn}">
                            <th scope="col" class="rx-action"><fmt:message key="SearchDrug.msgDelete"/></th>
                        </c:if>
                    </c:if>
                    <th scope="col" class="rx-action"><fmt:message key="SearchDrug.msgDiscontinue"/></th>
                    <th scope="col" class="rx-extra" title="${carlos:forHtmlAttribute(msgReasonHelp)}"><fmt:message key="SearchDrug.msgReason"/></th>
                    <th scope="col" class="rx-extra"><fmt:message key="SearchDrug.msgPastMed"/></th>
                    <th scope="col" class="rx-extra"><fmt:message key="SearchDrug.msgLocationPrescribed"/></th>
                    <th scope="col" class="rx-extra rx-action" title="${carlos:forHtmlAttribute(msgHideCppHelp)}"><fmt:message key="SearchDrug.msgHideCPP"/></th>
                    <c:if test="${page.canUpdateRx}">
                        <th scope="col" class="rx-extra rx-action"><span class="visually-hidden"><fmt:message key="carlosrx.moveUp"/> / <fmt:message key="carlosrx.moveDown"/></span></th>
                    </c:if>
                </tr>
                <c:forEach var="row" items="${page.rows}">
                    <c:set var="rxMedicationStatus" value="${row.statusKey}" scope="page"/>
                    <tr>
                        <td class="rx-extra">
                            <c:choose>
                                <c:when test="${row.linkedToStaticScript}">
                                    <a id="createDate_${carlos:forHtmlAttribute(row.drugId)}"
                                       class="${carlos:forHtmlAttribute(row.styleClasses)}"
                                       href="${pageContext.request.contextPath}/carlosrx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(row.ownerDemographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(row.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(row.customName)}&amp;bn=${carlos:forUriComponent(row.brandName)}&amp;atc=${carlos:forUriComponent(row.atc)}"><carlos:encode value="${row.createDate}"/></a>
                                </c:when>
                                <c:otherwise>
                                    <a id="createDate_${carlos:forHtmlAttribute(row.drugId)}"
                                       class="${carlos:forHtmlAttribute(row.styleClasses)}"><carlos:encode value="${row.createDate}"/></a>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td class="rx-profile-date">
                            <c:choose>
                                <c:when test="${row.startDateUnknown}">
                                    <span><fmt:message key="WriteScript.msgUnknown"/></span>
                                </c:when>
                                <c:when test="${row.linkedToStaticScript}">
                                    <a class="${carlos:forHtmlAttribute(row.styleClasses)}"
                                       href="${pageContext.request.contextPath}/carlosrx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(row.ownerDemographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(row.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(row.customName)}&amp;bn=${carlos:forUriComponent(row.brandName)}"><carlos:encode value="${row.startDate}"/></a>
                                </c:when>
                                <c:otherwise>
                                    <a class="${carlos:forHtmlAttribute(row.styleClasses)}"><carlos:encode value="${row.startDate}"/></a>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td>
                            <c:choose>
                                <c:when test="${not row.showExpiry}">&mdash;</c:when>
                                <c:otherwise><carlos:encode value="${row.daysToExpire}"/></c:otherwise>
                            </c:choose>
                        </td>
                        <td style="vertical-align: top">
                            <c:choose>
                                <c:when test="${row.archived}">
                                    <c:choose>
                                        <c:when test="${row.longTerm}"><fmt:message key="WriteScript.msgYes"/></c:when>
                                        <c:otherwise><fmt:message key="WriteScript.msgNo"/></c:otherwise>
                                    </c:choose>
                                </c:when>
                                <c:otherwise>
                                    <div class="drug-maintenance-switch">
                                        <input id="${carlos:forHtmlAttribute(row.switchId)}" type="checkbox"
                                               name="checkBox_${carlos:forHtmlAttribute(row.drugId)}"
                                               aria-label="${carlos:forHtmlAttribute(msgLongTermMedication)}"
                                               class="drug-maintenance-switch-input"
                                               data-version="${carlos:forHtmlAttribute(row.rowVersion)}"
                                               data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                               data-on-click="carlosrx.toggleLongTerm"
                                               ${row.imported ? 'data-imported="true"' : ''}
                                               ${not row.canWriteRow ? 'disabled="disabled"' : ''}
                                               ${row.longTerm ? 'checked="checked"' : ''}/>
                                        <label id="drugMaintenanceSwitchLbl_${carlos:forHtmlAttribute(row.drugId)}"
                                               for="${carlos:forHtmlAttribute(row.switchId)}"
                                               class="drug-maintenance-switch-label">
                                            <span class="rx-yes"><fmt:message key="WriteScript.msgYes"/></span><span class="rx-no"><fmt:message key="WriteScript.msgNo"/></span>
                                        </label>
                                    </div>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td class="rx-medication">
                            <c:choose>
                                <c:when test="${row.linkedToStaticScript}">
                                    <a id="prescrip_${carlos:forHtmlAttribute(row.drugId)}"
                                       class="${carlos:forHtmlAttribute(row.styleClasses)}"
                                       href="${pageContext.request.contextPath}/carlosrx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(row.ownerDemographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(row.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(row.customName)}&amp;bn=${carlos:forUriComponent(row.brandName)}&amp;atc=${carlos:forUriComponent(row.atc)}"
                                       title="${carlos:forHtmlAttribute(row.comment)}"><strong><carlos:encode value="${row.headline}"/></strong><span><carlos:encode value="${row.instructions}"/></span></a>
                                </c:when>
                                <c:otherwise>
                                    <a id="prescrip_${carlos:forHtmlAttribute(row.drugId)}"
                                       class="${carlos:forHtmlAttribute(row.styleClasses)}"
                                       title="${carlos:forHtmlAttribute(row.comment)}"><strong><carlos:encode value="${row.headline}"/></strong><span><carlos:encode value="${row.instructions}"/></span></a>
                                </c:otherwise>
                            </c:choose>
                            <c:if test="${not row.localRow and not empty row.ownerDemographicNo}">
                                <a class="rx-external" target="_blank" rel="noopener"
                                   href="${pageContext.request.contextPath}/carlosrx/prescribe?demographicNo=${carlos:forUriComponent(row.ownerDemographicNo)}"><fmt:message key="carlosrx.reviewOwner"/></a>
                            </c:if>
                            <%@ include file="/WEB-INF/jspf/rx-medication-status.jspf" %>
                            <c:if test="${row.outsideProvider}">
                                <span class="rx-external"><fmt:message key="WriteScript.msgPrescribedByOutsideProvider"/> <carlos:encode value="${row.outsideProviderName}"/></span>
                            </c:if>
                            <c:if test="${row.hasComment}">
                                <span class="rx-comment"><fmt:message key="WriteScript.msgComment"/> <carlos:encode value="${row.comment}"/></span>
                            </c:if>
                        </td>
                        <c:if test="${page.canWriteRx}">
                            <td>
                                <c:if test="${row.canWriteRow}">
                                    <div style="display: flex; align-items: center;">
                                        <input id="reRxCheckBox_${carlos:forHtmlAttribute(row.drugId)}" type="checkbox"
                                               data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                               data-on-click="carlosrx.toggleReRx"
                                               ${row.reRxDisabled ? 'disabled="disabled"' : ''}
                                               ${row.reRxChecked ? 'checked="checked"' : ''}
                                               name="checkBox_${carlos:forHtmlAttribute(row.drugId)}"/>
                                        <label id="reRx_${carlos:forHtmlAttribute(row.drugId)}"
                                               for="reRxCheckBox_${carlos:forHtmlAttribute(row.drugId)}">ReRx</label>
                                    </div>
                                </c:if>
                            </td>
                            <c:if test="${page.showDeleteColumn}">
                                <td>
                                    <c:if test="${row.canRetireRow}">
                                        <button type="button" id="del_${carlos:forHtmlAttribute(row.drugId)}" name="delete"
                                                class="rx-link ${carlos:forHtmlAttribute(row.styleClasses)}"
                                                data-on-click="carlosrx.deleteDrug">Del</button>
                                    </c:if>
                                </td>
                            </c:if>
                        </c:if>
                        <td>
                            <c:choose>
                                <c:when test="${not row.discontinued}">
                                    <c:if test="${row.canRetireRow}">
                                        <button type="button" id="discont_${carlos:forHtmlAttribute(row.drugId)}"
                                                class="rx-link ${carlos:forHtmlAttribute(row.styleClasses)}"
                                                data-on-click="carlosrx.discontinueDrug">Discon</button>
                                    </c:if>
                                </c:when>
                                <c:otherwise>
                                    <carlos:encode value="${row.archivedReason}"/>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td class="rx-extra">
                            <c:choose>
                                <c:when test="${row.canWriteRow}">
                                    <button type="button" class="rx-link"
                                            data-on-click="carlosrx.popupReason"
                                            data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                                            data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                            title="${carlos:forHtmlAttribute(row.reasonTitle)}"><carlos:encode value="${row.reasonText}"/></button>
                                </c:when>
                                <c:when test="${row.hasReasons}">
                                    <carlos:encode value="${row.reasonText}"/>
                                </c:when>
                            </c:choose>
                        </td>
                        <td class="rx-extra">
                            <c:choose>
                                <c:when test="${row.pastMedState eq 'unknown'}"><fmt:message key="WriteScript.msgUnknown"/></c:when>
                                <c:when test="${row.pastMedState eq 'yes'}"><fmt:message key="WriteScript.msgYes"/></c:when>
                                <c:otherwise><fmt:message key="WriteScript.msgNo"/></c:otherwise>
                            </c:choose>
                        </td>
                        <td class="rx-extra">
                            <c:choose>
                                <c:when test="${row.hasOutsideProviderName}">
                                    <span class="external"><carlos:encode value="${row.outsideProviderName}"/></span>
                                </c:when>
                                <c:when test="${row.outsideProvider}">
                                    <span class="external"><fmt:message key="chartspace.chartSpace.medExternal"/></span>
                                </c:when>
                                <c:otherwise>local</c:otherwise>
                            </c:choose>
                        </td>
                        <td class="rx-extra">
                            <input type="checkbox" id="hidecpp_${carlos:forHtmlAttribute(row.drugId)}"
                                   aria-label="${carlos:forHtmlAttribute(msgHideCpp)}"
                                   data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                   data-on-change="carlosrx.toggleHideCpp"
                                   ${row.hideFromCpp ? 'checked="checked"' : ''}
                                   ${not row.canUpdateRow ? 'disabled="disabled"' : ''}/>
                        </td>
                        <c:if test="${page.canUpdateRx}">
                            <td class="rx-extra rx-reorder">
                                <c:if test="${row.moveDownNeighborId != null}">
                                    <button type="button" aria-label="${carlos:forHtmlAttribute(msgMoveDown)}"
                                            data-on-click="carlosrx.moveDrug"
                                            data-direction="down"
                                            data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                            data-neighbor-id="${carlos:forHtmlAttribute(row.moveDownNeighborId)}"
                                            data-demographic-no="${carlos:forHtmlAttribute(row.ownerDemographicNo)}">&darr;</button>
                                </c:if>
                                <c:if test="${row.moveUpNeighborId != null}">
                                    <button type="button" aria-label="${carlos:forHtmlAttribute(msgMoveUp)}"
                                            data-on-click="carlosrx.moveDrug"
                                            data-direction="up"
                                            data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                            data-neighbor-id="${carlos:forHtmlAttribute(row.moveUpNeighborId)}"
                                            data-demographic-no="${carlos:forHtmlAttribute(row.ownerDemographicNo)}">&uarr;</button>
                                </c:if>
                            </td>
                        </c:if>
                    </tr>
                </c:forEach>
            </table>
            <c:if test="${page.profileEmpty}"><p class="rx-empty"><fmt:message key="carlosrx.emptyProfile"/></p></c:if>
        </div>
        <!-- carlosrx-profile-complete -->
    </c:otherwise>
</c:choose>
