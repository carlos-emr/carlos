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
    Displays saved medication history for the authorized patient, with re-prescribing, favourites and drug information.
    The controller supplies patient context; regionalIdentifier, cn, bn and atc filter the medication history.
    Info passes the saved generic description (GN) and optional product DIN to the local DrugRef view.
    @since 2026-07-07
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="StaticScript.title"/></title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
    <carlos:stylesheet href="/rx/styles.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlos-ajax.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/staticScript.js" defer="defer"/>
</head>
<body topmargin="0" leftmargin="0" vlink="#0000FF">
<table border="0" cellpadding="0" cellspacing="0" style="border-collapse: collapse" bordercolor="#111111"
       width="100%" id="AutoNumber1" height="100%"
       data-start="static-script.page"
       data-settings="${carlos:forJsonAttribute(page.settings)}">
    <jsp:include page="/rx/TopLinksFragment"/>
    <tr>
        <jsp:include page="/rx/ViewSideLinksNoEditFavorites2"/>
        <td width="100%" style="border-left: 2px solid #A9A9A9;" height="100%" valign="top">
            <table cellpadding="0" cellspacing="2" style="border-collapse: collapse" bordercolor="#111111"
                   width="100%" height="100%">
                <tr>
                    <td width="0%" valign="top">
                        <div class="DivCCBreadCrumbs"><a href="${pageContext.request.contextPath}/rx/searchDrug?demographicNo=${carlos:forUriComponent(page.demographicNo)}"> <fmt:message key="SearchDrug.title"/></a> &gt; <b><fmt:message key="StaticScript.title"/></b>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td style="font-size: small;"><br/>
                        <br/>
                        <b>Patient Name:</b> <carlos:encode value="${page.patientFirstName}"/> <carlos:encode value="${page.patientSurname}"/> <br/>
                        <br/>
                    </td>
                </tr>
                <tr>
                    <td>
                        <table cellspacing="10" cellpadding="0">
                            <tr style="height: 20px">
                                <th align="left"><b>Provider</b></th>
                                <th align="left"><b>Start Date</b></th>
                                <th align="left"><b>End Date</b></th>
                                <th align="left"><b>Written Date</b></th>
                                <th align="left"><b>Medication Details</b></th>
                                <th colspan="2"></th>
                            </tr>
                            <c:forEach var="drug" items="${page.rows}">
                                <tr style="height:20px;${drug.archived ? 'text-decoration: line-through;' : ''}">
                                    <td><carlos:encode value="${drug.providerName}"/></td>
                                    <td>
                                        <c:if test="${not empty drug.startDate}">
                                            <carlos:encode value="${drug.startDate}"/>
                                        </c:if>
                                    </td>
                                    <td><carlos:encode value="${drug.endDate}"/>
                                        <c:if test="${drug.durationUnknown}"> &middot; <fmt:message key="oscarRx.timeline.durationUnknown"/></c:if>
                                    </td>
                                    <td>
                                        <c:if test="${not empty drug.writtenDate}">
                                            <carlos:encode value="${drug.writtenDate}"/>
                                        </c:if>
                                    </td>
                                    <td>
                                        <c:choose>
                                            <c:when test="${drug.detailsClickable}">
                                                <button type="button" class="rx-link"
                                                        style="border: 0; background: none; padding: 0; text-decoration: underline; color: blue; cursor: pointer; text-align: left;"
                                                        data-on-click="static-script.display-record"
                                                        data-drug-id="${carlos:forHtmlAttribute(drug.localDrugId)}"><carlos:encode value="${drug.prescriptionDetails}"/></button>
                                            </c:when>
                                            <c:otherwise>
                                                <carlos:encode value="${drug.prescriptionDetails}"/>
                                            </c:otherwise>
                                        </c:choose>
                                        <c:if test="${drug.showOwnerLink}">
                                            <br/><a target="_blank" rel="noopener"
                                               href="${pageContext.request.contextPath}/rx/choosePatient?demographicNo=${carlos:forUriComponent(drug.ownerDemographicNo)}"><fmt:message key="carlosrx.reviewOwner"/></a>
                                        </c:if>
                                        <c:choose>
                                            <c:when test="${drug.cdsCurrentness != null}">
                                                <br/>Imported medication state: <carlos:encode value="${drug.cdsCurrentness}"/>
                                                <br/>Source non-authoritative indicator: <carlos:encode value="${drug.cdsNonAuthoritativeText}"/>
                                                <br/>Source substitution not allowed: <carlos:encode value="${drug.cdsSubstitutionNotAllowedText}"/>
                                                <c:if test="${drug.cdsIncomplete}">
                                                    <br/>Clinical reconciliation required before renewal; review complete imported medication details.
                                                </c:if>
                                            </c:when>
                                            <c:when test="${drug.nonAuthoritative}">
                                                &nbsp;<fmt:message key="WriteScript.msgNonAuthoritative"/>
                                            </c:when>
                                        </c:choose>
                                        <c:if test="${drug.showPickup}">
                                            <br/><fmt:message key="WriteScript.msgPickUpDate"/>&nbsp;<carlos:encode value="${drug.pickupDate}"/>&nbsp;
                                            <c:if test="${not empty drug.pickupTime}">
                                                &nbsp;<carlos:encode value="${drug.pickupTime}"/>&nbsp;
                                            </c:if>
                                        </c:if>
                                        <c:if test="${drug.showETreatmentType}">
                                            &nbsp;<fmt:message key="WriteScript.msgETreatmentType"/>:
                                            <c:if test="${drug.eTreatmentTypeKey != null}">
                                                <fmt:message key="${drug.eTreatmentTypeKey}"/>
                                            </c:if>
                                        </c:if>
                                        <c:if test="${drug.rxStatus != null}">
                                            &nbsp;<fmt:message key="WriteScript.msgRxStatus"/>: <carlos:encode value="${drug.rxStatus}"/>
                                        </c:if>
                                        <c:if test="${drug.showInfoLink}">
                                            <c:url var="drugInfoHref" value="/rx/drugInfo">
                                                <c:param name="GN" value="${drug.genericName}"/>
                                                <c:if test="${drug.hasValidDin}"><c:param name="DIN" value="${drug.regionalIdentifier}"/></c:if>
                                            </c:url>
                                            <a href="${carlos:forHtmlAttribute(drugInfoHref)}"
                                               data-on-click="static-script.drug-info"
                                               data-gn="${carlos:forHtmlAttribute(drug.genericName)}"
                                               data-din="${carlos:forHtmlAttribute(drug.regionalIdentifier)}">Info</a>
                                        </c:if>
                                    </td>
                                    <c:if test="${page.canWriteRx}">
                                        <td>
                                            <c:if test="${drug.canReprescribe}">
                                                <input type="button" value="Represcribe" style="width: 100px"
                                                       class="ControlPushButton"
                                                       data-on-click="static-script.represcribe"
                                                       data-drug-id="${carlos:forHtmlAttribute(drug.localDrugId)}"/>
                                                <c:if test="${drug.canAddFavorite}">
                                                    <input type="button" value="Add to Favorites" style="width: 100px"
                                                           class="ControlPushButton"
                                                           data-on-click="static-script.add-favorite"
                                                           data-drug-id="${carlos:forHtmlAttribute(drug.localDrugId)}"
                                                           data-brand-name="${carlos:forHtmlAttribute(drug.favoriteSuggestedName)}"/>
                                                </c:if>
                                            </c:if>
                                            <c:if test="${drug.showExternalSearch}">
                                                <form action="${pageContext.request.contextPath}/rx/searchDrug" method="post">
                                                    <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                                                    <input type="hidden" name="searchString" value="${carlos:forHtmlAttribute(drug.externalSearchString)}"/>
                                                    <input type="submit" class="ControlPushButton" value="Search to Re-prescribe"/>
                                                </form>
                                            </c:if>
                                        </td>
                                    </c:if>
                                </tr>
                            </c:forEach>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td><br/>
                        <br/>
                        <input type="button" value="Back To Search Drug" class="ControlPushButton"
                               data-on-click="static-script.back-to-search"/>
                    </td>
                </tr>
                <tr height="100%">
                    <td></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td height="0%" style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
        <td height="0%" style="border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
    </tr>
    <tr>
        <td width="100%" height="0%" colspan="2">&nbsp;</td>
    </tr>
    <tr>
        <td width="100%" height="0%" style="padding: 5" bgcolor="#DCDCDC" colspan="2"></td>
    </tr>
</table>
</body>
</html>
