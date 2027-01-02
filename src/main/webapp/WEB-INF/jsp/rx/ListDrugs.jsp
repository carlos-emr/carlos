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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="SearchDrug.msgReason_help" var="msgReasonHelp"/>
<fmt:message key="SearchDrug.msgHideCPP_help" var="msgHideCppHelp"/>
<carlos:scriptPolicy/>
<carlos:stylesheet href="/css/rx/listDrugs.css"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/rx/listDrugs.js" defer="defer"/>
<c:if test="${page.heading != null}">
    <h4 style="margin-bottom:1px;margin-top:3px;"><carlos:encode value="${page.heading}"/></h4>
</c:if>
<div><source:cdsSourceFields demographicNo="${page.demographicNo}" category="MedicationsAndTreatments"/></div>
<div class="drugProfileText" data-start="rx.listDrugs" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <table class="list-drugs sortable" id="Drug_table${carlos:forHtmlAttribute(page.heading)}">
        <tr>
            <th><b>Entered Date</b></th>
            <th><b><fmt:message key="SearchDrug.msgRxDate"/></b></th>
            <th><b>Days to Exp</b></th>
            <th><b>LT Med</b></th>
            <th><b><fmt:message key="SearchDrug.msgPrescription"/></b></th>
            <c:if test="${page.canWriteRx}">
                <th><b><fmt:message key="SearchDrug.msgReprescribe"/></b></th>
                <c:if test="${page.showDeleteColumn}">
                    <th><b><fmt:message key="SearchDrug.msgDelete"/></b></th>
                </c:if>
            </c:if>
            <th><b><fmt:message key="SearchDrug.msgDiscontinue"/></b></th>
            <th title="${carlos:forHtmlAttribute(msgReasonHelp)}"><b><fmt:message key="SearchDrug.msgReason"/></b></th>
            <th><b><fmt:message key="SearchDrug.msgPastMed"/></b></th>
            <c:if test="${page.canWriteRx}">
                <th>&nbsp;</th>
            </c:if>
            <th><fmt:message key="SearchDrug.msgLocationPrescribed"/></th>
            <th title="${carlos:forHtmlAttribute(msgHideCppHelp)}"><fmt:message key="SearchDrug.msgHideCPP"/></th>
            <th></th>
        </tr>
        <c:forEach var="row" items="${page.rows}">
            <c:set var="rxMedicationStatus" value="${row.statusKey}" scope="page"/>
            <tr>
                <td>
                    <c:choose>
                        <c:when test="${row.linkedToStaticScript}">
                            <a id="createDate_${carlos:forHtmlAttribute(row.drugId)}" class="${carlos:forHtmlAttribute(row.styleClasses)}"
                               href="${pageContext.request.contextPath}/rx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(row.ownerDemographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(row.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(row.customName)}&amp;bn=${carlos:forUriComponent(row.brandName)}&amp;atc=${carlos:forUriComponent(row.atc)}"><carlos:encode value="${row.createDate}"/></a>
                        </c:when>
                        <c:otherwise>
                            <a id="createDate_${carlos:forHtmlAttribute(row.drugId)}" class="${carlos:forHtmlAttribute(row.styleClasses)}"><carlos:encode value="${row.createDate}"/></a>
                        </c:otherwise>
                    </c:choose>
                </td>
                <td>
                    <c:choose>
                        <c:when test="${row.startDateUnknown}">
                            <span><fmt:message key="WriteScript.msgUnknown"/></span>
                        </c:when>
                        <c:when test="${row.linkedToStaticScript}">
                            <a id="rxDate_${carlos:forHtmlAttribute(row.drugId)}" class="${carlos:forHtmlAttribute(row.styleClasses)}"
                               href="${pageContext.request.contextPath}/rx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(row.ownerDemographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(row.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(row.customName)}&amp;bn=${carlos:forUriComponent(row.brandName)}"><carlos:encode value="${row.startDate}"/></a>
                        </c:when>
                        <c:otherwise>
                            <a id="rxDate_${carlos:forHtmlAttribute(row.drugId)}" class="${carlos:forHtmlAttribute(row.styleClasses)}"><carlos:encode value="${row.startDate}"/></a>
                        </c:otherwise>
                    </c:choose>
                </td>
                <td>
                    <c:if test="${row.showExpiry}">
                        <carlos:encode value="${row.daysToExpire}"/>
                    </c:if>
                </td>
                <td valign="top">
                    <div class="drug-maintenance-switch" style="display: flex; align-items: baseline;">
                        <input id="${carlos:forHtmlAttribute(row.switchId)}" type="checkbox"
                               name="checkBox_${carlos:forHtmlAttribute(row.drugId)}"
                               class="drug-maintenance-switch-input"
                               data-version="${carlos:forHtmlAttribute(row.rowVersion)}"
                               data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                               data-on-click="rx.toggleLongTerm"
                               ${(!row.canWriteRow or row.archived) ? 'disabled="disabled"' : ''}
                               ${row.longTerm ? 'checked="checked"' : ''}/>
                        <label id="drugMaintenanceSwitchLbl_${carlos:forHtmlAttribute(row.drugId)}"
                               for="${carlos:forHtmlAttribute(row.switchId)}"
                               class="drug-maintenance-switch-label"></label>
                    </div>
                </td>
                <td>
                    <c:choose>
                        <c:when test="${row.linkedToStaticScript}">
                            <a id="prescrip_${carlos:forHtmlAttribute(row.drugId)}"
                               class="${carlos:forHtmlAttribute(row.styleClasses)}"
                               href="${pageContext.request.contextPath}/rx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(row.ownerDemographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(row.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(row.customName)}&amp;bn=${carlos:forUriComponent(row.brandName)}&amp;atc=${carlos:forUriComponent(row.atc)}"
                               title="${carlos:forHtmlAttribute(row.comment)}"><carlos:encode value="${row.fullOutline}"/></a>
                        </c:when>
                        <c:otherwise>
                            <a id="prescrip_${carlos:forHtmlAttribute(row.drugId)}"
                               class="${carlos:forHtmlAttribute(row.styleClasses)}"
                               title="${carlos:forHtmlAttribute(row.comment)}"><carlos:encode value="${row.fullOutline}"/></a>
                        </c:otherwise>
                    </c:choose>
                    <c:if test="${not row.localRow and not empty row.ownerDemographicNo}">
                        <a target="_blank" rel="noopener"
                           href="${pageContext.request.contextPath}/rx/choosePatient?demographicNo=${carlos:forUriComponent(row.ownerDemographicNo)}"><fmt:message key="carlosrx.reviewOwner"/></a>
                    </c:if>
                    <%@ include file="/WEB-INF/jspf/rx-medication-status.jspf" %>
                </td>
                <c:if test="${page.canWriteRx}">
                    <td>
                        <c:if test="${row.canWriteRow}">
                            <div style="display: flex; align-items: center;">
                                <input id="reRxCheckBox_${carlos:forHtmlAttribute(row.drugId)}" type="checkbox"
                                       data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                       data-on-click="rx.toggleReRx"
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
                                        class="rx-link-button ${carlos:forHtmlAttribute(row.styleClasses)}"
                                        data-on-click="rx.deleteDrug">Del</button>
                            </c:if>
                        </td>
                    </c:if>
                </c:if>
                <td>
                    <c:choose>
                        <c:when test="${not row.discontinued}">
                            <c:if test="${row.canRetireRow}">
                                <button type="button" id="discont_${carlos:forHtmlAttribute(row.drugId)}"
                                        class="rx-link-button ${carlos:forHtmlAttribute(row.styleClasses)}"
                                        data-on-click="rx.discontinueDrug">Discon</button>
                            </c:if>
                        </c:when>
                        <c:otherwise>
                            <carlos:encode value="${row.archivedReason}"/>
                        </c:otherwise>
                    </c:choose>
                </td>
                <td style="vertical-align:top;">
                    <c:choose>
                        <c:when test="${row.canWriteRow}">
                            <button type="button" class="rx-link-button"
                                    data-on-click="rx.popupReason"
                                    data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                                    data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                    title="${carlos:forHtmlAttribute(row.reasonTitle)}"><carlos:encode value="${row.reasonText}"/></button>
                        </c:when>
                        <c:otherwise>
                            <carlos:encode value="${row.reasonText}"/>
                        </c:otherwise>
                    </c:choose>
                </td>
                <td>
                    <c:choose>
                        <c:when test="${row.pastMedState eq 'unknown'}">unk</c:when>
                        <c:when test="${row.pastMedState eq 'yes'}">yes</c:when>
                        <c:otherwise>no</c:otherwise>
                    </c:choose>
                </td>
                <td width="10px" align="center">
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
                <td>
                    <input type="checkbox" id="hidecpp_${carlos:forHtmlAttribute(row.drugId)}"
                           data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                           data-on-change="rx.toggleHideCpp"
                           ${row.hideFromCpp ? 'checked="checked"' : ''}
                           ${not row.canUpdateRow ? 'disabled="disabled"' : ''}/>
                </td>
                <td nowrap="nowrap" class="rx-reorder">
                    <c:if test="${row.moveDownNeighborId != null}">
                        <button type="button" class="rx-reorder-button"
                                data-on-click="rx.moveDrugDown"
                                data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                data-neighbor-id="${carlos:forHtmlAttribute(row.moveDownNeighborId)}"
                                data-demographic-no="${carlos:forHtmlAttribute(row.ownerDemographicNo)}">
                            <img border="0" src="${pageContext.request.contextPath}/images/icon_down_sort_arrow.png" alt="Move down"/>
                        </button>
                    </c:if>
                    <c:if test="${row.moveUpNeighborId != null}">
                        <button type="button" class="rx-reorder-button"
                                data-on-click="rx.moveDrugUp"
                                data-drug-id="${carlos:forHtmlAttribute(row.drugId)}"
                                data-neighbor-id="${carlos:forHtmlAttribute(row.moveUpNeighborId)}"
                                data-demographic-no="${carlos:forHtmlAttribute(row.ownerDemographicNo)}">
                            <img border="0" src="${pageContext.request.contextPath}/images/icon_up_sort_arrow.png" alt="Move up"/>
                        </button>
                    </c:if>
                </td>
            </tr>
        </c:forEach>
    </table>
</div>
<br/>
