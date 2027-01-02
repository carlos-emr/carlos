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
    Retired legacy prescription directions editor kept for directions parsing regression tests.
    Uses RxWriteScriptViewModel assembled by RxWriteScriptViewModelAssembler with strict scriptPolicy
    and external deferred scripts.

    @since 2004-02-05
--%>
<%@ page pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="WriteScript.reconcile.invalidDose" var="rxMsgInvalidDose"/>
<fmt:message key="WriteScript.reconcile.manual" var="rxMsgManual"/>
<fmt:message key="WriteScript.reconcile.missingName" var="rxMsgMissingName"/>
<fmt:message key="WriteScript.reconcile.missingDose" var="rxMsgMissingDose"/>
<fmt:message key="WriteScript.reconcile.missingDuration" var="rxMsgMissingDuration"/>
<fmt:message key="WriteScript.reconcile.multiple" var="rxMsgMultiple"/>
<fmt:message key="WriteScript.reconcile.asNeeded" var="rxMsgAsNeeded"/>
<fmt:message key="WriteScript.reconcile.quantityRepeats" var="rxMsgQuantityRepeats"/>
<fmt:message key="WriteScript.redrawSelectUnit" var="rxMsgRedrawSelectUnit"/>
<fmt:message key="WriteScript.previewError" var="rxMsgPreviewError"/>
<fmt:message key="WriteScript.msgQtyMitte" var="msgQtyMitte"/>
<fmt:message key="oscarRx.favoriteNameLength" var="favoriteNameLength"/>
<fmt:message key="SearchDrug.js.requestRefused" var="favoriteRequestRefused"/>
<fmt:message key="oscarrx.editfavorites.msgchangessaved" var="favoriteSaved"/>
<fmt:message key="WriteScript.msgRepeats" var="msgRepeats"/>
<fmt:message key="oscarRx.renal.unavailable" var="msgRenalUnavailable"/>
<fmt:message key="eform.download.msgRefresh" var="msgRefresh"/>
<fmt:message var="minimumOnly" key="colcamex.formBPMH.review.minimumOnly"><fmt:param value="${writeScriptView.takeMin}"/></fmt:message>
<fmt:message var="maximumOnly" key="colcamex.formBPMH.review.maximumOnly"><fmt:param value="${writeScriptView.takeMax}"/></fmt:message>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <link rel="icon" href="${carlos:forHtmlAttribute(ctx)}/images/favicon.ico"/>
        <title><fmt:message key="WriteScript.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/rx/styles.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlos-ajax.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx-legacy-sig.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/writeScript.js" defer="defer"/>
        <style>
            .link-button { background: none; border: 0; color: var(--bs-link-color, #0000EE); cursor: pointer; font: inherit; padding: 0; text-decoration: underline; }
            .allergy-yellow { background-color: yellow; }
            .allergy-orange { background-color: orange; }
            .allergy-red { background-color: red; }
        </style>
    </head>
    <body style="margin: 0;">
    <div id="rxWriteScriptConfig" hidden="hidden"
         data-config="${carlos:forHtmlAttribute(writeScriptView.configJson)}"
         data-msg-invalid-dose="${carlos:forHtmlAttribute(rxMsgInvalidDose)}"
         data-msg-manual="${carlos:forHtmlAttribute(rxMsgManual)}"
         data-msg-missing-name="${carlos:forHtmlAttribute(rxMsgMissingName)}"
         data-msg-missing-dose="${carlos:forHtmlAttribute(rxMsgMissingDose)}"
         data-msg-missing-duration="${carlos:forHtmlAttribute(rxMsgMissingDuration)}"
         data-msg-multiple="${carlos:forHtmlAttribute(rxMsgMultiple)}"
         data-msg-as-needed="${carlos:forHtmlAttribute(rxMsgAsNeeded)}"
         data-msg-quantity-repeats="${carlos:forHtmlAttribute(rxMsgQuantityRepeats)}"
         data-msg-redraw-select-unit="${carlos:forHtmlAttribute(rxMsgRedrawSelectUnit)}"
         data-msg-preview-error="${carlos:forHtmlAttribute(rxMsgPreviewError)}"
         data-msg-qty-mitte="${carlos:forHtmlAttribute(msgQtyMitte)}"
         data-msg-repeats="${carlos:forHtmlAttribute(msgRepeats)}"
         data-msg-favorite-name-length="${carlos:forHtmlAttribute(favoriteNameLength)}"
         data-msg-favorite-request-refused="${carlos:forHtmlAttribute(favoriteRequestRefused)}"
         data-msg-favorite-saved="${carlos:forHtmlAttribute(favoriteSaved)}"
         data-msg-renal-unavailable="${carlos:forHtmlAttribute(msgRenalUnavailable)}"
         data-msg-refresh="${carlos:forHtmlAttribute(msgRefresh)}"></div>

    <form id="addFavoriteWriteScriptForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/rx/addFavorite" style="display:none">
        <input type="hidden" name="randomId" value=""/>
        <input type="hidden" name="favoriteName" value=""/>
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(writeScriptView.demographicNo)}"/>
    </form>

    <form id="RxStashForm" name="RxStashForm" action="${carlos:forHtmlAttribute(ctx)}/rx/editStashCard" method="post" style="display:none">
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(writeScriptView.demographicNo)}"/>
        <input type="hidden" name="randomId"/>
        <input type="hidden" name="draftRevision"/>
    </form>

    <c:if test="${writeScriptView.hasPendingSubmission}">
        <p role="alert"><fmt:message key="oscarRx.pendingSubmission"/></p>
    </c:if>

    <form action="${carlos:forHtmlAttribute(ctx)}/rx/writeScript" method="post" id="frm" name="frm"
          data-preview-url="${carlos:forHtmlAttribute(ctx)}/rx/writeScriptPreviewQuantity"
          data-qty-label="${carlos:forHtmlAttribute(msgQtyMitte)}"
          data-repeats-label="${carlos:forHtmlAttribute(msgRepeats)}">
        <input type="hidden" name="action" id="action"/>
        <c:forEach var="draftCard" items="${writeScriptView.stashDraftCards}">
            <input type="hidden" name="draftRevision_${carlos:forHtmlAttribute(draftCard.randomId)}" value="${carlos:forHtmlAttribute(draftCard.draftRevision)}"/>
            <input type="hidden" name="calculationAck_${carlos:forHtmlAttribute(draftCard.randomId)}" value="${carlos:forHtmlAttribute(draftCard.calculationSequence)}"/>
        </c:forEach>
        <c:if test="${not empty writeScriptView.randomId}">
            <input type="hidden" name="randomId" value="${carlos:forHtmlAttribute(writeScriptView.randomId)}"/>
            <input type="hidden" name="draftRevision" value="${carlos:forHtmlAttribute(writeScriptView.draftRevision)}"/>
        </c:if>
        <input type="hidden" name="demographicNo" id="demographicNo" value="${carlos:forHtmlAttribute(writeScriptView.demographicNo)}"/>
        <input type="hidden" name="dispenseInternal" value="${carlos:forHtmlAttribute(writeScriptView.dispenseInternal)}"/>
        <input type="hidden" name="shortTerm" value="${carlos:forHtmlAttribute(writeScriptView.shortTerm)}"/>
        <input type="hidden" name="patientCompliance" value="${carlos:forHtmlAttribute(writeScriptView.patientCompliance)}"/>
        <input type="hidden" name="GCN_SEQNO" id="GCN_SEQNO" value="${carlos:forHtmlAttribute(writeScriptView.gcnSeqNo)}"/>
        <input type="hidden" name="atcCode" id="atcCode" value="${carlos:forHtmlAttribute(writeScriptView.atcCode)}"/>
        <input type="hidden" name="regionalIdentifier" id="regionalIdentifier" value="${carlos:forHtmlAttribute(writeScriptView.regionalIdentifier)}"/>
        <input type="hidden" name="dosage" id="dosage" value="${carlos:forHtmlAttribute(writeScriptView.dosage)}"/>

        <table role="presentation" style="width: 100%; height: 100%; border-collapse: collapse;">
            <jsp:include page="/rx/TopLinksFragment"/>
            <tr>
                <jsp:include page="/rx/ViewSideLinksNoEditFavorites"/>
                <td style="width: 100%; border-left: 2px solid #A9A9A9; height: 100%; vertical-align: top;">
                    <table role="presentation" style="border-collapse: collapse; width: 100%; height: 100%;">
                        <tr>
                            <td style="width: 0%; vertical-align: top;">
                                <div class="DivCCBreadCrumbs">
                                    <a href="${carlos:forHtmlAttribute(ctx)}/rx/searchDrug?demographicNo=${carlos:forUriComponent(writeScriptView.demographicNo)}"><fmt:message key="SearchDrug.title"/></a> &gt;
                                    <fmt:message key="ChooseDrug.title"/> &gt;
                                    <b><fmt:message key="WriteScript.title"/></b>
                                </div>
                            </td>
                        </tr>
                        <tr><td><div class="DivContentTitle"><fmt:message key="WriteScript.title"/></div></td></tr>
                        <tr>
                            <td>
                                <div class="DivContentSectionHead"><fmt:message key="WriteScript.section2Title"/>
                                    for <carlos:encode value="${writeScriptView.patientFirstName}" context="html"/> <carlos:encode value="${writeScriptView.patientSurname}" context="html"/>
                                </div>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table style="border: 1px solid #A9A9A9;">
                                    <c:choose>
                                        <c:when test="${not writeScriptView.custom}">
                                            <tr>
                                                <td colspan="2"><fmt:message key="WriteScript.genericNameText"/>:</td>
                                                <td colspan="2">
                                                    <input type="hidden" name="genericName" id="genericName" value="${carlos:forHtmlAttribute(writeScriptView.genericName)}"/>
                                                    <b><carlos:encode value="${writeScriptView.genericName}" context="html"/></b>
                                                    <c:if test="${not empty writeScriptView.compString}">
                                                        <span title="${carlos:forHtmlAttribute(writeScriptView.compString)}"><fmt:message key="WriteScript.msgComponents"/></span>
                                                    </c:if>
                                                </td>
                                                <td style="vertical-align: top;" rowspan="9">
                                                    <select size="20" name="selSpecial" data-on-dblclick="rx-write.cmd-special">
                                                        <c:forEach var="specItem" items="${writeScriptView.specialInstructions}">
                                                            <option value="${carlos:forHtmlAttribute(specItem)}"><carlos:encode value="${specItem}" context="html"/></option>
                                                        </c:forEach>
                                                    </select>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="2"><fmt:message key="WriteScript.brandNameText"/>:</td>
                                                <td colspan="2">
                                                    <input type="hidden" name="brandName" id="brandName" value="${carlos:forHtmlAttribute(writeScriptView.brandName)}"/>
                                                    <b title="${carlos:forHtmlAttribute(writeScriptView.regionalIdentifier)}"><carlos:encode value="${writeScriptView.brandName}" context="html"/></b>
                                                    <c:if test="${writeScriptView.showOdbLink}">
                                                        <a href="${carlos:forHtmlAttribute(writeScriptView.odbPopupUrl)}"
                                                           data-url="${carlos:forHtmlAttribute(writeScriptView.odbPopupUrl)}"
                                                           data-on-click="rx-write.odb-popup">ODB info</a>
                                                    </c:if>
                                                </td>
                                            </tr>
                                        </c:when>
                                        <c:otherwise>
                                            <tr>
                                                <td colspan="2" style="vertical-align: top;">Custom Drug:</td>
                                                <td colspan="2">
                                                    <textarea name="customName" cols="50" rows="3" data-on-change="rx-write.custom-name"><carlos:encode value="${writeScriptView.customName}" context="html"/></textarea>
                                                    <output id="productChangedNotice" hidden="hidden"><fmt:message key="WriteScript.quantityNotice.productChanged"/></output>
                                                </td>
                                                <td style="vertical-align: top;" rowspan="8">
                                                    <select size="20" name="selSpecial" data-on-dblclick="rx-write.cmd-special">
                                                        <c:forEach var="specItem" items="${writeScriptView.specialInstructions}">
                                                            <option value="${carlos:forHtmlAttribute(specItem)}"><carlos:encode value="${specItem}" context="html"/></option>
                                                        </c:forEach>
                                                    </select>
                                                </td>
                                            </tr>
                                        </c:otherwise>
                                    </c:choose>
                                    <tr>
                                        <td colspan="2"><label for="rxDate"><fmt:message key="WriteScript.startDate"/></label>:</td>
                                        <td colspan="2"><input type="text" name="rxDate" id="rxDate" value="${carlos:forHtmlAttribute(writeScriptView.rxDate)}"/></td>
                                    </tr>
                                    <c:if test="${writeScriptView.endDateRequired}">
                                        <tr>
                                            <td colspan="2"><label for="endDate"><fmt:message key="WriteScript.endDate"/></label>:</td>
                                            <td colspan="2">
                                                <input type="date" id="endDate" name="endDate" required="required"
                                                       data-staged-quantity="${carlos:forHtmlAttribute(writeScriptView.stagedQuantity)}"
                                                       aria-describedby="favoriteEndHelp"
                                                       value="${carlos:forHtmlAttribute(writeScriptView.authoredFavoriteEndDate)}"/>
                                                <span id="favoriteEndHelp"><fmt:message key="WriteScript.favoriteCourseEndDate"/></span>
                                            </td>
                                        </tr>
                                    </c:if>
                                    <tr>
                                        <td colspan="2">
                                            <label class="rx-visually-hidden" for="legacyDoseMethod"><fmt:message key="WriteScript.method"/></label>
                                            <select id="legacyDoseMethod" name="method" style="width:90px" data-on-change="rx-write.calc-qty">
                                                <option value="Take">Take</option>
                                                <option value="Apply">Apply</option>
                                                <option value="Rub well in">Rub well in</option>
                                                <option value=""></option>
                                            </select>
                                        </td>
                                        <td colspan="2">
                                            <label class="rx-visually-hidden" for="legacyDoseAmount"><fmt:message key="WriteScript.amount"/></label>
                                            <select id="legacyDoseAmount" name="take" style="width: 72px" data-on-change="rx-write.take-change">
                                                <option value="1/4">1/4</option><option value="1/2">1/2</option><option value="1">1</option>
                                                <option value="1-2">1-2</option><option value="1-3">1-3</option><option value="2">2</option>
                                                <option value="2-3">2-3</option><option value="3">3</option><option value="3-4">3-4</option>
                                                <option value="4">4</option><option value="5">5</option><option value="6">6</option>
                                                <option value="7">7</option><option value="8">8</option><option value="9">9</option>
                                                <option value="Other">Other</option>
                                            </select>
                                            <label for="legacyCustomDose" hidden="hidden"><fmt:message key="WriteScript.customDose"/>
                                                <input type="text" id="legacyCustomDose" name="takeOther" size="5"
                                                       data-minimum-only="${carlos:forHtmlAttribute(minimumOnly)}"
                                                       data-maximum-only="${carlos:forHtmlAttribute(maximumOnly)}"
                                                       data-on-input="rx-write.take-input"/>
                                            </label>
                                            <label class="rx-visually-hidden" for="legacyDoseUnit"><fmt:message key="WriteScript.doseUnit"/></label>
                                            <select id="legacyDoseUnit" name="unit" style="width:80px" data-on-change="rx-write.unit-change"
                                                    data-user-selected="false"
                                                    data-drug-form="${carlos:forHtmlAttribute(writeScriptView.drugForm)}"
                                                    data-strength-unit="${carlos:forHtmlAttribute(writeScriptView.unit)}"
                                                    data-administration-unit="${carlos:forHtmlAttribute(writeScriptView.administrationUnit)}">
                                                <option value="tab">Tabs</option><option value="mL">mL</option><option value="sqrt">Squirts</option>
                                                <option value="gm">gm</option><option value="mg">mg</option><option value="micg">&micro;g</option>
                                                <option value="drop">Drops</option><option value="patc">Patch</option><option value="puff">Puffs</option>
                                                <option value="units">Units</option><option value="units">Inhalations</option><option value=""></option>
                                            </select>
                                            <label class="rx-visually-hidden" for="legacyDoseRoute"><fmt:message key="WriteScript.route"/></label>
                                            <select id="legacyDoseRoute" name="route" style="width:80px" data-on-change="rx-write.calc-qty">
                                                <option value="PO">PO</option><option value="SL">SL</option><option value="IM">IM</option>
                                                <option value="SC">SC</option><option value="TOP">TOP.</option><option value="INH">INH</option>
                                                <option value="SUPP">SUPP</option><option value="O.D.">O.D.</option><option value="O.S.">O.S.</option>
                                                <option value="O.U.">O.U.</option><option value=""></option>
                                            </select>
                                            <label class="rx-visually-hidden" for="legacyDoseFrequency"><fmt:message key="WriteScript.frequency"/></label>
                                            <select id="legacyDoseFrequency" name="frequencyCode" style="width:80px" data-on-change="rx-write.freq-change">
                                                <c:forEach var="freqItem" items="${writeScriptView.frequencyCodes}">
                                                    <option value="${carlos:forHtmlAttribute(freqItem.freqCode)}"
                                                            data-daily-min="${carlos:forHtmlAttribute(freqItem.dailyMin)}"
                                                            data-daily-max="${carlos:forHtmlAttribute(freqItem.dailyMax)}"><carlos:encode value="${freqItem.freqCode}" context="html"/></option>
                                                </c:forEach>
                                            </select>
                                            <input type="hidden" name="takeMin" id="takeMin" value="${carlos:forHtmlAttribute(writeScriptView.takeMin)}"
                                                   data-recorded-dose="${carlos:forHtmlAttribute(writeScriptView.takeMin)}"
                                                   data-exact-dose="${carlos:forHtmlAttribute(writeScriptView.exactTakeMin)}"/>
                                            <input type="hidden" name="takeMax" id="takeMax" value="${carlos:forHtmlAttribute(writeScriptView.takeMax)}"
                                                   data-recorded-dose="${carlos:forHtmlAttribute(writeScriptView.takeMax)}"
                                                   data-exact-dose="${carlos:forHtmlAttribute(writeScriptView.exactTakeMax)}"/>
                                            <label for="prn"><fmt:message key="WriteScript.prn"/></label>
                                            <input type="checkbox" id="prn" name="prn" value="true" <c:if test="${writeScriptView.prn}">checked="checked"</c:if> data-on-change="rx-write.display"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><label id="legacyDurationLabel" for="cmbDuration"><fmt:message key="WriteScript.msgFor"/></label>:</td>
                                        <td colspan="2">
                                            <select name="cmbDuration" id="cmbDuration" aria-describedby="durationError" style="width: 72px" data-on-change="rx-write.calc-qty">
                                                <c:forEach var="d" begin="1" end="14"><option value="${carlos:forHtmlAttribute(d)}"><carlos:encode value="${d}" context="html"/></option></c:forEach>
                                                <option value="30">30</option><option value="60">60</option><option value="90">90</option><option value="Other">Other</option>
                                            </select>
                                            <input type="text" name="txtDuration" aria-labelledby="legacyDurationLabel" aria-describedby="durationError" size="4" data-on-change="rx-write.calc-qty" style="display: none"/>
                                            <select name="durationUnit" style="width:80px" data-on-change="rx-write.calc-qty">
                                                <c:if test="${writeScriptView.showBlankDurationUnit}"><option value="" selected="selected"></option></c:if>
                                                <option value="D"><fmt:message key="WriteScript.msgDays"/></option>
                                                <option value="W"><fmt:message key="WriteScript.msgWeeks"/></option>
                                                <option value="M"><fmt:message key="WriteScript.msgMonths"/></option>
                                            </select>
                                            <input type="hidden" name="duration" id="duration"
                                                   <c:if test="${writeScriptView.favoriteCourse}">
                                                       data-favorite-duration="${carlos:forHtmlAttribute(writeScriptView.favoriteDuration)}"
                                                       data-favorite-unit="${carlos:forHtmlAttribute(writeScriptView.favoriteDurationUnit)}"
                                                   </c:if>
                                                   value="${carlos:forHtmlAttribute(writeScriptView.duration)}"/>
                                            <span id="durationError" role="alert" hidden="hidden"><fmt:message key="WriteScript.invalidCourseDuration"/></span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><label for="legacyQuantity"><fmt:message key="WriteScript.quantity"/></label>: <label>auto<input type="checkbox" name="autoQty" <c:if test="${writeScriptView.autoQty}">checked="checked"</c:if>/></label></td>
                                        <td colspan="2" style="width:65%">
                                            <input type="text" name="quantity" id="legacyQuantity" aria-describedby="quantityError legacyQuantityNotice" size="8"
                                                   data-preview-seeded="true"
                                                   data-dispensing-sites="${carlos:forHtmlAttribute(writeScriptView.dispensingSites)}"
                                                   data-calendar-dependent="${carlos:forHtmlAttribute(writeScriptView.calendarDependent)}"
                                                   data-can-redraw="${carlos:forHtmlAttribute(writeScriptView.canRedraw)}"
                                                   data-dispensing-place="${carlos:forHtmlAttribute(writeScriptView.dispensingPlace)}"
                                                   data-on-change="rx-write.quantity-change"
                                                   data-on-input="rx-write.quantity-input"
                                                   value="${carlos:forHtmlAttribute(writeScriptView.quantity)}"/>
                                            <input type="button" name="applySuggestedQuantity" value="&lt;&lt;" data-on-click="rx-write.use-qty-max"/>
                                            (<fmt:message key="WriteScript.msgCalculated"/>:&nbsp;<span id="lblSugQty" style="font-weight: bold"></span>&nbsp;)&nbsp;
                                            <label class="rx-visually-hidden" for="legacyDispensingUnit"><fmt:message key="WriteScript.dispensingUnit"/></label>
                                            <input type="text" name="unitName" id="legacyDispensingUnit" size="5"
                                                   data-on-input="rx-write.dispensing-unit-input"
                                                   data-on-change="rx-write.display"
                                                   value="${carlos:forHtmlAttribute(writeScriptView.unitName)}"/>
                                            <input type="hidden" name="sugQtyMin" value="${carlos:forHtmlAttribute(writeScriptView.sugQtyMin)}"/>
                                            <input type="hidden" name="sugQtyMax" value="${carlos:forHtmlAttribute(writeScriptView.sugQtyMax)}"/>
                                            <span id="quantityError" role="alert" hidden="hidden"><fmt:message key="WriteScript.msgQuantity"/></span>
                                            <output id="legacyQuantityNotice" data-preview-error="${carlos:forHtmlAttribute(rxMsgPreviewError)}"><carlos:encode value="${writeScriptView.quantityNotice}" context="html"/></output>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><fmt:message key="WriteScript.msgRepeats"/>:</td>
                                        <td colspan="2">
                                            <select name="cmbRepeat" style="width: 72px" data-on-change="rx-write.calc-qty">
                                                <c:if test="${empty writeScriptView.recordedRepeat}"><option value=""></option></c:if>
                                                <c:forEach var="r" begin="0" end="8"><option value="${carlos:forHtmlAttribute(r)}"><carlos:encode value="${r}" context="html"/></option></c:forEach>
                                                <option value="Other"><fmt:message key="WriteScript.msgOther"/></option>
                                            </select>
                                            <input type="text" name="txtRepeat" size="5" data-on-change="rx-write.calc-qty" style="display: none"/>
                                            <input type="hidden" name="repeat" id="repeat" value="${carlos:forHtmlAttribute(writeScriptView.recordedRepeat)}"/>
                                            &nbsp;
                                            <label for="nosubs"><fmt:message key="WriteScript.noSubs"/></label>:
                                            <input type="checkbox" id="nosubs" name="nosubs" value="true" <c:if test="${writeScriptView.nosubs}">checked="checked"</c:if> data-on-change="rx-write.display"/>
                                            &nbsp;
                                            <label for="lastRefillDate"><fmt:message key="WriteScript.msgLastRefillDate"/></label>:
                                            <input type="text" id="lastRefillDate" name="lastRefillDate" data-on-focus="rx-write.clear-refill-date" value="${carlos:forHtmlAttribute(writeScriptView.lastRefillDate)}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">
                                            <label for="longTermFlag"><fmt:message key="WriteScript.msgLongTermMedication"/></label>:
                                            <input type="hidden" name="longTerm" value="${carlos:forHtmlAttribute(writeScriptView.longTerm)}"/>
                                            <input type="checkbox" id="longTermFlag" name="longTermFlag" data-hidden-name="longTerm" <c:if test="${writeScriptView.longTerm eq 'true'}">checked="checked"</c:if> data-on-change="rx-write.flag-toggle"/>&nbsp;&nbsp;
                                            <label for="pastMedFlag"><fmt:message key="WriteScript.msgPastMedication"/></label>:
                                            <input type="hidden" name="pastMed" value="${carlos:forHtmlAttribute(writeScriptView.pastMed)}"/>
                                            <input type="checkbox" id="pastMedFlag" name="pastMedFlag" data-hidden-name="pastMed" <c:if test="${writeScriptView.pastMed eq 'true'}">checked="checked"</c:if> data-on-change="rx-write.flag-toggle"/>&nbsp;&nbsp;
                                            <span id="patientComplianceLabel"><fmt:message key="WriteScript.msgPatientCompliance"/>:</span>
                                            <label for="patientComplianceY"><fmt:message key="WriteScript.msgYes"/></label>
                                            <input type="checkbox" aria-describedby="patientComplianceLabel" id="patientComplianceY" name="patientComplianceY" data-value="Y" <c:if test="${writeScriptView.patientCompliance eq 'true'}">checked="checked"</c:if> data-on-change="rx-write.compliance"/>
                                            <label for="patientComplianceN"><fmt:message key="WriteScript.msgNo"/></label>
                                            <input type="checkbox" aria-describedby="patientComplianceLabel" id="patientComplianceN" name="patientComplianceN" data-value="N" <c:if test="${writeScriptView.patientCompliance eq 'false'}">checked="checked"</c:if> data-on-change="rx-write.compliance"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">
                                            <label for="special"><fmt:message key="WriteScript.special"/>:</label> &nbsp; &nbsp; &nbsp; &nbsp;
                                            <input type="checkbox" id="customInstr" name="customInstr" value="true" <c:if test="${writeScriptView.customInstr}">checked="checked"</c:if>/>
                                            <label for="customInstr"><fmt:message key="WriteScript.msgCustomInstructions"/></label>
                                            <table style="width: 100%; border: 1px solid #A9A9A9;">
                                                <tr>
                                                    <td class="align-top">
                                                        <textarea id="special" name="special" cols="50" rows="5" data-on-input="rx-write.special-input"><carlos:encode value="${writeScriptView.special}" context="html"/></textarea>
                                                        <input type="button" value="RD" title="Redraw" data-on-click="rx-write.redraw"/>
                                                        <div id="warningDiv" style="display: none;">
                                                            <ul id="warningList"><li><fmt:message key="WriteScript.msgWarning"/></li></ul>
                                                        </div>
                                                        <c:if test="${writeScriptView.billRegionOntario}">
                                                            <a target="_blank" rel="noopener" href="${carlos:forHtmlAttribute(writeScriptView.ontarioLookupUrl)}">ODB lookup</a>
                                                            <c:if test="${not empty writeScriptView.limitedUseCodes}">
                                                                <table style="border-width: 1px; border-spacing: 2px; border-style: outset; border-color: black;">
                                                                    <tr><th colspan="2" style="text-align: left;">Limited Use Codes</th></tr>
                                                                    <c:forEach var="luCode" items="${writeScriptView.limitedUseCodes}">
                                                                        <tr>
                                                                            <td style="vertical-align: top;">
                                                                                <a href="#" data-code="${carlos:forHtmlAttribute(luCode.useId)}" data-on-click="rx-write.add-lu"><carlos:encode value="${luCode.useId}" context="html"/></a>&nbsp;
                                                                            </td>
                                                                            <td><carlos:encode value="${luCode.text}" context="html"/></td>
                                                                        </tr>
                                                                    </c:forEach>
                                                                </table>
                                                            </c:if>
                                                        </c:if>
                                                    </td>
                                                    <td style="vertical-align: middle;">
                                                        <input type="button" name="cmdSpecial" value="&lt;&lt;" data-on-click="rx-write.cmd-special"/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="5">
                                            <label for="ocheck"><fmt:message key="WriteScript.msgPrescribedByOutsideProvider"/></label>
                                            <input type="checkbox" id="ocheck" data-on-click="rx-write.toggle-outside"/> &nbsp;
                                            <span id="otext">
                                                <b><label for="outsideProviderName"><fmt:message key="WriteScript.msgName"/></label>:</b>
                                                <input type="text" id="outsideProviderName" name="outsideProviderName" value="${carlos:forHtmlAttribute(writeScriptView.outsideProviderName)}"/> &nbsp;
                                                <b><label for="outsideProviderOhip"><fmt:message key="WriteScript.msgOHIPNO"/></label>:</b>
                                                <input type="text" id="outsideProviderOhip" name="outsideProviderOhip" value="${carlos:forHtmlAttribute(writeScriptView.outsideProviderOhip)}"/>
                                            </span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="5">
                                            <label for="writtenDate"><fmt:message key="WriteScript.msgRxWrittenDate"/>:</label>
                                            <input type="text" name="writtenDate" id="writtenDate" value="${carlos:forHtmlAttribute(writeScriptView.writtenDate)}"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table style="width: 100%;">
                                    <tr>
                                        <td>
                                            <input type="button" class="ControlPushButton" style="width: 55px" data-action="update" data-on-click="rx-write.submit-action" value="<fmt:message key='WriteScript.msgUpdate'/>"/>
                                            <input type="button" class="ControlPushButton" style="width: 200px" data-action="updateAddAnother" data-on-click="rx-write.submit-action" value="<fmt:message key='WriteScript.msgUpdateAndGetNewDrug'/>"/>
                                            <input type="button" class="ControlPushButton" style="width: 200px" data-action="updateAndPrint" data-on-click="rx-write.submit-action" value="<fmt:message key='WriteScript.msgUpdatePrintAndSave'/>"/>
                                        </td>
                                    </tr>
                                </table>
                                <c:forEach var="allerg" items="${writeScriptView.allergyWarnings}">
                                    <div class="allergy-${carlos:forHtmlAttribute(allerg.severityColor)}" style="margin-right:100px;margin-left:20px;margin-top:10px;padding-left:10px;padding-top:10px;padding-bottom:5px;border-bottom: 2px solid gray;border-right: 2px solid #999;border-top: 1px solid #CCC;border-left: 1px solid #CCC;">
                                        <b>Allergy:</b> <carlos:encode value="${allerg.description}" context="html"/>
                                        <b>Reaction:</b> <carlos:encode value="${allerg.reaction}" context="html"/>
                                        <b>Severity:</b> <carlos:encode value="${allerg.severity}" context="html"/>
                                        <b>Onset of Reaction:</b> <carlos:encode value="${allerg.onset}" context="html"/>
                                    </div>
                                </c:forEach>
                                <c:choose>
                                    <c:when test="${writeScriptView.allergyCheckFailed}">
                                        <div role="alert"><fmt:message key="WriteScript.allergyCheck.failed"/></div>
                                    </c:when>
                                    <c:otherwise>
                                        <c:forEach var="uncheckedAllergy" items="${writeScriptView.uncheckedAllergies}">
                                            <div role="alert"><fmt:message key="WriteScript.allergyCheck.unchecked"/>: <carlos:encode value="${uncheckedAllergy}" context="html"/></div>
                                        </c:forEach>
                                    </c:otherwise>
                                </c:choose>
                                <div id="interactionsRx"></div>
                                <div id="renalDosing"></div>
                            </td>
                        </tr>
                        <tr><td><div class="DivContentSectionHead"><fmt:message key="WriteScript.section5Title"/></div></td></tr>
                        <tr>
                            <td>
                                <table style="width: 100%;">
                                    <tr>
                                        <td style="width: 60%; vertical-align: top;">
                                            <table style="width: 100%; border-spacing: 0;">
                                                <c:forEach var="rx" items="${writeScriptView.stashRows}">
                                                    <tr <c:if test="${rx.selected}">class="tblRowSelected"</c:if>>
                                                        <td><a href="#" data-row-id="${carlos:forHtmlAttribute(rx.randomId)}" data-draft-revision="${carlos:forHtmlAttribute(rx.draftRevision)}" data-operation="editStashCard" data-on-click="rx-write.submit-pending"><fmt:message key="WriteScript.msgEdit"/></a></td>
                                                        <td><a href="#" data-row-id="${carlos:forHtmlAttribute(rx.randomId)}" data-draft-revision="${carlos:forHtmlAttribute(rx.draftRevision)}" data-operation="deleteStashCard" data-on-click="rx-write.submit-pending"><fmt:message key="WriteScript.msgDelete"/></a></td>
                                                        <td><a href="#" data-row-id="${carlos:forHtmlAttribute(rx.randomId)}" data-draft-revision="${carlos:forHtmlAttribute(rx.draftRevision)}" data-operation="editStashCard" data-on-click="rx-write.submit-pending"><carlos:encode value="${rx.rxDisplay}" context="html"/></a></td>
                                                        <td><a href="${carlos:forHtmlAttribute(rx.drugInfoUrl)}" data-gn="${carlos:forHtmlAttribute(rx.genericName)}" data-din="${carlos:forHtmlAttribute(rx.regionalIdentifier)}" data-on-click="rx-write.drug-info"><fmt:message key="WriteScript.msgInfo"/></a></td>
                                                        <td>
                                                            <c:if test="${not rx.customNote}">
                                                                <button type="button" class="link-button" data-row-id="${carlos:forHtmlAttribute(rx.randomId)}" data-drug-name="${carlos:forHtmlAttribute(rx.prescribingName)}" data-on-click="rx-write.add-favorite">
                                                                    <fmt:message key="WriteScript.msgAddtoFavorites"/>
                                                                </button>
                                                            </c:if>
                                                        </td>
                                                    </tr>
                                                </c:forEach>
                                            </table>
                                        </td>
                                        <td style="width: 40%;">&nbsp;</td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td style="height: 0%; border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
                <td style="height: 0%; border-bottom: 2px solid #A9A9A9; border-top: 2px solid #A9A9A9;"></td>
            </tr>
            <tr><td style="width: 100%; height: 0%" colspan="2">&nbsp;</td></tr>
            <tr><td style="width: 100%; height: 0%; padding: 5px; background-color: #DCDCDC;" colspan="2"></td></tr>
        </table>
    </form>
    </body>
</html>
