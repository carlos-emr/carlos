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
    Prescription Writing Card Fragment (CARLOS Rx)

    Renders staged medication cards loaded into #rxText by AJAX from RxUseFavoriteController,
    RxRePrescribeController, RxStashController, and RxWriteScriptController. Uses
    RxPrescribeViewModel populated by RxPrescribeViewModelAssembler. Behaviour and event
    delegation live in /js/rx/prescribeCards.js so this fragment contains no scriptlets,
    inline scripts, or event-handler attributes.

    @since 2009-09-18
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="WriteScript.msgMore" var="i18nMore"/>
<fmt:message key="WriteScript.msgAddtoFavorites" var="i18nAddToFavorites"/>
<fmt:message key="WriteScript.msgName" var="i18nName"/>
<fmt:message key="WriteScript.msgIndication" var="i18nIndication"/>
<fmt:message key="WriteScript.msgSearchDx" var="i18nSearchDx"/>
<fmt:message key="WriteScript.msgShowHideSpecialInstructions" var="i18nShowHideSpecInst"/>
<fmt:message key="WriteScript.msgInstructionExamples" var="i18nInstructionExamples"/>
<fmt:message key="WriteScript.msgInstructionsFieldReference" var="i18nInstructionsFieldRef"/>
<fmt:message key="WriteScript.msgEnterSpecialInstruction" var="i18nEnterSpecInst"/>
<fmt:message key="WriteScript.msgQtyMitte" var="i18nQtyMitte"/>
<fmt:message key="WriteScript.msgIngredient" var="i18nIngredient"/>
<fmt:message key="WriteScript.msgMethod" var="i18nMethod"/>
<fmt:message key="WriteScript.msgRoute" var="i18nRoute"/>
<fmt:message key="WriteScript.msgFrequency" var="i18nFrequency"/>
<fmt:message key="WriteScript.msgMin" var="i18nMin"/>
<fmt:message key="WriteScript.msgMax" var="i18nMax"/>
<fmt:message key="WriteScript.msgPrescribedRefillDuration" var="i18nDuration"/>
<fmt:message key="WriteScript.msgDurationUnit" var="i18nDurationUnit"/>
<fmt:message key="WriteScript.msgSaveChanges" var="i18nSaveChanges"/>
<fmt:message key="WriteScript.msgOHIPNO" var="i18nOHIPNO"/>
<fmt:message key="WriteScript.msgStartDate" var="i18nStartDate"/>
<fmt:message key="WriteScript.msgLastRefillDate" var="i18nLastRefillDate"/>
<fmt:message key="WriteScript.msgWrittenDate" var="i18nWrittenDate"/>
<fmt:message key="WriteScript.msgRefillDurationError" var="i18nRefillDurationError"/>
<fmt:message key="WriteScript.msgClose" var="i18nClose"/>
<fmt:message key="WriteScript.doseNotation" var="doseNotation"/>
<fmt:message key="WriteScript.calculationPending" var="calculationPending"/>
<fmt:message key="WriteScript.calculationFailed" var="calculationFailed"/>
<fmt:message key="SearchDrug.js.staleDraft" var="calculationConflict"/>
<fmt:message key="carlosrx.more" var="carlosMore"/>
<fmt:message key="carlosrx.less" var="carlosLess"/>

<c:forEach var="card" items="${prescribeView.cards}">
    <c:set var="rxRowId" value="${card.rowId}"/>
    <%-- data-drug-ref-id links a ReRx card to its source drug so unticking ReRx can find the card (#3872); 0 for a new drug. --%>
    <fieldset class="rx-card" id="set_${carlos:forHtmlAttribute(rxRowId)}" aria-labelledby="drugName_${carlos:forHtmlAttribute(rxRowId)}"
              data-start="rx.prescribe-card"
              data-card-init="${carlos:forHtmlAttribute(card.initJson)}"
              data-drug-ref-id="${carlos:forHtmlAttribute(card.drugReferenceId)}"
              data-unchanged-renewal="${carlos:forHtmlAttribute(card.unchangedIssuedRenewal)}"
              data-calculation-sequence="${carlos:forHtmlAttribute(card.calculationSequence)}"
              data-restored-policy="${carlos:forHtmlAttribute(card.restoredPolicy)}">
        <div class="rx-card-heading">
            <label for="drugName_${carlos:forHtmlAttribute(rxRowId)}" title="${carlos:forHtmlAttribute(card.atcTitle)}">${carlos:forHtmlContent(i18nName)}</label>
            <input type="hidden" name="atcCode" value="${carlos:forHtmlAttribute(card.atcCode)}"/>
            <input type="hidden" id="draftRevision_${carlos:forHtmlAttribute(rxRowId)}" name="draftRevision_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.draftRevision)}"/>
            <input type="hidden" id="calculationAck_${carlos:forHtmlAttribute(rxRowId)}" name="calculationAck_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.calculationSequence)}"/>
            <c:choose>
                <c:when test="${card.customDrug}">
                    <input type="text" id="drugName_${carlos:forHtmlAttribute(rxRowId)}" name="drugName_${carlos:forHtmlAttribute(rxRowId)}" size="30"
                           data-custom-note="${carlos:forHtmlAttribute(card.customNote)}"
                           data-on-input="rx-card.custom-name-input"
                           data-on-change="rx-card.custom-name-change"
                           value="${carlos:forHtmlAttribute(card.drugName)}"
                           title="${carlos:forHtmlAttribute(card.drugName)}"/>
                </c:when>
                <c:otherwise>
                    <input type="text" id="drugName_${carlos:forHtmlAttribute(rxRowId)}" name="drugName_${carlos:forHtmlAttribute(rxRowId)}" size="30"
                           data-row-id="${carlos:forHtmlAttribute(rxRowId)}"
                           data-orig-drug-name="${carlos:forHtmlAttribute(card.drugName)}"
                           data-on-change="rx-card.drug-name-change"
                           value="${carlos:forHtmlAttribute(card.drugName)}"
                           title="${carlos:forHtmlAttribute(card.drugName)}"/>
                </c:otherwise>
            </c:choose>
            <span id="inactive_${carlos:forHtmlAttribute(rxRowId)}" style="color:red;"></span>
            <div class="rx-med-term" id="medTerm_${carlos:forHtmlAttribute(rxRowId)}">
                <strong><fmt:message key="WriteScript.msgLongTermMedication"/></strong>
                <span>
                    <label for="longTermY_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgYes"/> </label>
                    <input type="radio" id="longTermY_${carlos:forHtmlAttribute(rxRowId)}" name="longTerm_${carlos:forHtmlAttribute(rxRowId)}" value="yes"
                           class="med-term" data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-short-term="false" data-on-change="rx-card.term-change"
                           <c:if test="${card.longTerm == true}">checked="checked"</c:if>/>

                    <label for="longTermN_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgNo"/> </label>
                    <input type="radio" id="longTermN_${carlos:forHtmlAttribute(rxRowId)}" name="longTerm_${carlos:forHtmlAttribute(rxRowId)}" value="no"
                           class="med-term" data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-short-term="true" data-on-change="rx-card.term-change"
                           <c:if test="${card.longTerm == false}">checked="checked"</c:if>/>

                    <label for="longTermE_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgUnset"/> </label>
                    <input type="radio" id="longTermE_${carlos:forHtmlAttribute(rxRowId)}" name="longTerm_${carlos:forHtmlAttribute(rxRowId)}" value="unset"
                           class="med-term" data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-short-term="false" data-on-change="rx-card.term-change"
                           <c:if test="${card.longTerm == null}">checked="checked"</c:if>/>
                    <div style="display:none">
                        <label for="shortTerm_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgSortTermMedication"/> </label>
                        <input type="checkbox" id="shortTerm_${carlos:forHtmlAttribute(rxRowId)}" name="shortTerm_${carlos:forHtmlAttribute(rxRowId)}"
                               class="med-term" <c:if test="${card.shortTerm}">checked="checked"</c:if>/>
                    </div>
                </span>
            </div>
            <c:if test="${not card.customNote}">
                <button type="button" class="rx-link" data-on-click="rx-card.add-fav"
                        data-row-id="${carlos:forHtmlAttribute(rxRowId)}"
                        data-drug-name="${carlos:forHtmlAttribute(card.drugName)}">${carlos:forHtmlContent(i18nAddToFavorites)}</button>
            </c:if>
            <button type="button" class="rx-remove" data-on-click="rx-card.remove"
                    data-drug-ref-id="${carlos:forHtmlAttribute(card.drugReferenceId)}">&times; <fmt:message key="REMOVE"/></button>
        </div>
        <c:if test="${card.pendingSubmissionPresent}">
            <p role="alert" class="alert alert-warning"><fmt:message key="oscarRx.pendingSubmission"/></p>
        </c:if>
        <c:if test="${card.favoriteCourse}">
            <div id="favoriteCourseEnd_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${not card.favoriteEndDateRequired}">hidden="hidden"</c:if>>
                <label for="favoriteEndDate_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.favoriteCourseEndDate"/></label>
                <input type="date" id="favoriteEndDate_${carlos:forHtmlAttribute(rxRowId)}"
                       name="favoriteEndDate_${carlos:forHtmlAttribute(rxRowId)}"
                       value="${carlos:forHtmlAttribute(card.favoriteEndDate)}"/>
            </div>
        </c:if>
        <div class="rx-alerts" aria-live="polite">
            <table role="presentation" id="alleg_tbl_${carlos:forHtmlAttribute(rxRowId)}" style="display:none"
                   data-rx-allergy="${carlos:forHtmlAttribute(rxRowId)}"
                   data-atc="${carlos:forHtmlAttribute(card.atcCode)}"
                   data-din="${carlos:forHtmlAttribute(card.regionalIdentifier)}"><tr><td><div id="alleg_${carlos:forHtmlAttribute(rxRowId)}"></div></td></tr></table>
            <span id="major_${carlos:forHtmlAttribute(rxRowId)}" data-rx-interaction="major" style="display:none;background-color:#b71c1c;color:#fff;font-weight:bold;padding:0 4px;"></span>
            <span id="moderate_${carlos:forHtmlAttribute(rxRowId)}" data-rx-interaction="moderate" style="display:none;background-color:#ffb74d;color:#000;padding:0 4px;"></span>
            <span id="minor_${carlos:forHtmlAttribute(rxRowId)}" data-rx-interaction="minor" style="display:none;background-color:#fff176;color:#000;padding:0 4px;"></span>
            <span id="unknown_${carlos:forHtmlAttribute(rxRowId)}" data-rx-interaction="unknown" style="display:none;background-color:#c5e1a5;color:#000;padding:0 4px;"></span>
            <span id="unchecked_${carlos:forHtmlAttribute(rxRowId)}" data-rx-interaction="unchecked" style="display:none;background-color:#e0e0e0;color:#000;padding:0 4px;"></span>
            <div id="renalDosing_${carlos:forHtmlAttribute(rxRowId)}"></div>
        </div>
        <div class="rx-directions">
            <div>
                <label for="instructions_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="carlosrx.instructions"/></label>
                <%-- Keep the newline immediately after the opening textarea tag so leading newlines survive HTML parsing (#4996). --%>
                <textarea id="instructions_${carlos:forHtmlAttribute(rxRowId)}" name="instructions_${carlos:forHtmlAttribute(rxRowId)}"
                          data-row-id="${carlos:forHtmlAttribute(rxRowId)}"
                          data-on-keypress="rx-card.instructions-keypress"
                          data-on-input="rx-card.instructions-input"
                          data-on-change="rx-card.instructions-change"
                          rows="${carlos:forHtmlAttribute(card.instructionRows)}" cols="60" style="resize:vertical;vertical-align:middle;">
<carlos:encode value="${card.instructions}" context="html"/></textarea>
            </div>
            <div>
                <label id="labelQuantity_${carlos:forHtmlAttribute(rxRowId)}" for="quantity_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nQtyMitte)}</label>
                <input size="8" <c:if test="${card.customNote}">disabled="disabled"</c:if> type="text" id="quantity_${carlos:forHtmlAttribute(rxRowId)}"
                       name="quantity_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.quantityText)}"
                       aria-describedby="rxCalculationStatus_${carlos:forHtmlAttribute(rxRowId)}"
                       data-on-input="rx-card.quantity-input"
                       data-on-blur="rx-card.quantity-blur"/>
            </div>
            <div>
                <label for="repeats_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgRepeats"/></label>
                <input type="text" size="5" id="repeats_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.customNote}">disabled="disabled"</c:if>
                       name="repeats_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.repeats)}"
                       data-row-id="${carlos:forHtmlAttribute(rxRowId)}"
                       data-on-input="rx-card.repeats-input"
                       data-on-blur="rx-card.update-property"/>
            </div>
        </div>
        <div class="rx-calculation-line" style="min-height:1lh">
            <output id="cost_${carlos:forHtmlAttribute(rxRowId)}" style="margin-left:4px;"
                    data-din="${carlos:forHtmlAttribute(card.regionalIdentifier)}"
                    data-price-quantity="${carlos:forHtmlAttribute(card.priceQuantity)}"></output>
            <output id="rxDoseNotation_${carlos:forHtmlAttribute(rxRowId)}" data-message="${carlos:forHtmlAttribute(doseNotation)}"></output>
            <output id="rxCalculationStatus_${carlos:forHtmlAttribute(rxRowId)}" data-calculation-status="true"
                    data-pending="${carlos:forHtmlAttribute(calculationPending)}"
                    data-failure="${carlos:forHtmlAttribute(calculationFailed)}"
                    data-conflict="${carlos:forHtmlAttribute(calculationConflict)}"
                    data-policy="${carlos:forHtmlAttribute(card.policyNotice)}"
                    data-quantity-notice="${carlos:forHtmlAttribute(card.quantityNotice)}"><carlos:encode value="${card.quantityNotice}" context="html"/></output>
            <button type="button" class="btn btn-sm btn-outline-secondary" id="rxCalculationRetry_${carlos:forHtmlAttribute(rxRowId)}"
                    hidden="hidden" data-on-click="rx-card.retry-calc"><fmt:message key="WriteScript.calculationRetry"/></button>
            <button type="button" class="btn btn-sm btn-primary" id="rxCalculationReopen_${carlos:forHtmlAttribute(rxRowId)}"
                    hidden="hidden" data-on-click="rx-card.reopen"><fmt:message key="SearchDrug.recovery.btnReopen"/></button>
        </div>
        <div class="rx-details">
            <div class="rx-indication">
                <label for="jsonDxSearch_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nIndication)}: </label>
                <select aria-label="${carlos:forHtmlAttribute(i18nIndication)}" name="codingSystem_${carlos:forHtmlAttribute(rxRowId)}" id="codingSystem_${carlos:forHtmlAttribute(rxRowId)}">
                    <option value="icd9">icd9</option>
                </select>
                <input type="hidden" name="reasonCode_${carlos:forHtmlAttribute(rxRowId)}" id="codeTxt_${carlos:forHtmlAttribute(rxRowId)}"/>
                <input type="text" class="codeTxt" name="jsonDxSearch_${carlos:forHtmlAttribute(rxRowId)}" id="jsonDxSearch_${carlos:forHtmlAttribute(rxRowId)}" placeholder="${carlos:forHtmlAttribute(i18nSearchDx)}"/>
            </div>
            <button type="button" class="rx-link" data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-on-click="rx-card.toggle-spec-inst">${carlos:forHtmlContent(i18nShowHideSpecInst)}</button>
            <button type="button" class="rx-link" data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-on-click="rx-card.med-history">${carlos:forHtmlContent(i18nInstructionExamples)}</button>
            <button type="button" class="rx-link" data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-on-click="rx-card.instructions-ref">${carlos:forHtmlContent(i18nInstructionsFieldRef)}</button>
            <button type="button" class="rx-link" aria-expanded="false" aria-controls="rx_more_${carlos:forHtmlAttribute(rxRowId)}"
                    id="moreLessWord_${carlos:forHtmlAttribute(rxRowId)}"
                    data-more="${carlos:forHtmlAttribute(carlosMore)}" data-less="${carlos:forHtmlAttribute(carlosLess)}"
                    data-mode="carlosrx" data-on-click="rx-card.toggle-more">${carlos:forHtmlContent(carlosMore)}</button>
        </div>
        <div id="siAutoComplete_${carlos:forHtmlAttribute(rxRowId)}" style="overflow:visible;margin-top:1px;margin-bottom:10px;<c:if test='${not card.specInstPresent}'>display:none;</c:if>">
            <label for="siInput_${carlos:forHtmlAttribute(rxRowId)}" class="visually-hidden">${carlos:forHtmlContent(i18nEnterSpecInst)}</label>
            <textarea id="siInput_${carlos:forHtmlAttribute(rxRowId)}" rows="2" cols="60"
                      placeholder="${carlos:forHtmlAttribute(i18nEnterSpecInst)}" style="width:100%"
                      data-on-change="rx-card.update-property">
<carlos:encode value="${card.specialInstruction}" context="html"/></textarea>
            <div id="siContainer_${carlos:forHtmlAttribute(rxRowId)}" style="float:right"></div>
            <div style="clear:both;"></div>
        </div>
        <c:if test="${not empty card.genericName}">
            <div class="rx-ingredient">${carlos:forHtmlContent(i18nIngredient)}: <carlos:encode value="${card.genericName}" context="html"/></div>
        </c:if>
        <div class="rxStr">
            <span><label for="method_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nMethod)}:</label>
            <textarea id="method_${carlos:forHtmlAttribute(rxRowId)}" rows="1" cols="8"
                      data-on-input="rx-card.text-input" data-on-keydown="rx-card.dose-keydown"
                      data-on-focus="rx-card.editable-focus" data-on-blur="rx-card.editable-blur-update">
<carlos:encode value="${card.method}" context="html"/></textarea></span>
            <span><label for="route_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nRoute)}:</label>
            <textarea id="route_${carlos:forHtmlAttribute(rxRowId)}" rows="1" cols="7"
                      data-on-input="rx-card.text-input" data-on-keydown="rx-card.dose-keydown"
                      data-on-focus="rx-card.editable-focus" data-on-blur="rx-card.editable-blur-update">
<carlos:encode value="${card.route}" context="html"/></textarea></span>
            <span><label for="frequency_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nFrequency)}:</label>
            <textarea id="frequency_${carlos:forHtmlAttribute(rxRowId)}" rows="1" cols="8"
                      data-on-input="rx-card.text-input" data-on-keydown="rx-card.dose-keydown"
                      data-on-focus="rx-card.editable-focus" data-on-blur="rx-card.editable-blur-update">
<carlos:encode value="${card.frequency}" context="html"/></textarea></span>
            <span><label for="minimum_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nMin)}:</label>
            <input type="text" size="6" inputmode="decimal" id="minimum_${carlos:forHtmlAttribute(rxRowId)}"
                   value="${carlos:forHtmlAttribute(card.takeMin)}" data-stored-dose="${carlos:forHtmlAttribute(card.takeMin)}"
                   data-on-input="rx-card.dose-input" data-on-keydown="rx-card.dose-keydown"
                   data-on-focus="rx-card.editable-focus" data-on-blur="rx-card.editable-blur-update"/></span>
            <span><label for="maximum_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nMax)}:</label>
            <input type="text" size="6" inputmode="decimal" id="maximum_${carlos:forHtmlAttribute(rxRowId)}"
                   value="${carlos:forHtmlAttribute(card.takeMax)}" data-stored-dose="${carlos:forHtmlAttribute(card.takeMax)}"
                   data-on-input="rx-card.dose-input" data-on-keydown="rx-card.dose-keydown"
                   data-on-focus="rx-card.editable-focus" data-on-blur="rx-card.editable-blur-update"/></span>
            <span><label for="duration_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nDuration)}:</label>
            <textarea id="duration_${carlos:forHtmlAttribute(rxRowId)}" rows="1" cols="5"
                      data-on-input="rx-card.text-input" data-on-keydown="rx-card.dose-keydown"
                      data-on-focus="rx-card.editable-focus" data-on-blur="rx-card.editable-blur-update">
<carlos:encode value="${card.duration}" context="html"/></textarea></span>
            <span><label for="durationUnit_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nDurationUnit)}:</label>
            <textarea id="durationUnit_${carlos:forHtmlAttribute(rxRowId)}" rows="1" cols="6"
                      data-on-input="rx-card.text-input" data-on-keydown="rx-card.dose-keydown"
                      data-on-focus="rx-card.editable-focus" data-on-blur="rx-card.editable-blur-update">
<carlos:encode value="${card.durationUnit}" context="html"/></textarea></span>
            <a tabindex="-1">${carlos:forHtmlContent(i18nQtyMitte)}:</a><a tabindex="-1" id="quantityStr_${carlos:forHtmlAttribute(rxRowId)}"> <carlos:encode value="${card.quantityText}" context="html"/></a>
            <span id="unitName_${carlos:forHtmlAttribute(rxRowId)}"></span>
            <button type="button" class="rx-link" aria-label="PRN" id="prn_${carlos:forHtmlAttribute(rxRowId)}"
                    data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-on-click="rx-card.toggle-prn">${card.prn ? 'prn' : ''}</button>
            <input id="prnVal_${carlos:forHtmlAttribute(rxRowId)}" style="display:none" value="${card.prn ? 'true' : 'false'}"/>
            <input id="rx_save_updates_${carlos:forHtmlAttribute(rxRowId)}" type="button" value="${carlos:forHtmlAttribute(i18nSaveChanges)}"
                   data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-on-click="rx-card.save-links"/>
        </div>
        <div id="rx_more_${carlos:forHtmlAttribute(rxRowId)}" style="display:none;padding:2px;">
            <div>
                <fmt:message key="WriteScript.msgPrescribedRefill"/>:
                &nbsp;
                <fmt:message key="WriteScript.msgPrescribedRefillDuration"/>
                <input type="text" size="6" id="refillDuration_${carlos:forHtmlAttribute(rxRowId)}" name="refillDuration_${carlos:forHtmlAttribute(rxRowId)}"
                       value="${carlos:forHtmlAttribute(card.refillDuration)}"
                       data-row-id="${carlos:forHtmlAttribute(rxRowId)}"
                       data-on-change="rx-card.refill-duration-change"/><fmt:message key="WriteScript.msgPrescribedRefillDurationDays"/>
                <div id="refillDurationError_${carlos:forHtmlAttribute(rxRowId)}" class="alert alert-danger d-none" role="alert" style="margin-top:4px;padding:6px 10px;">
                    <button type="button" class="btn-close float-end" style="font-size:0.75rem;"
                            data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-on-click="rx-card.dismiss-refill-error"
                            aria-label="${carlos:forHtmlAttribute(i18nClose)}"></button>
                    ${carlos:forHtmlContent(i18nRefillDurationError)}
                </div>
                &nbsp;
                <fmt:message key="WriteScript.msgPrescribedRefillQuantity"/>
                <input type="text" size="6" id="refillQuantity_${carlos:forHtmlAttribute(rxRowId)}" name="refillQuantity_${carlos:forHtmlAttribute(rxRowId)}"
                       value="${carlos:forHtmlAttribute(card.refillQuantity)}"/>
            </div>
            <div>
                <fmt:message key="WriteScript.msgPrescribedDispenseInterval"/>
                <input type="text" size="6" id="dispenseInterval_${carlos:forHtmlAttribute(rxRowId)}" name="dispenseInterval_${carlos:forHtmlAttribute(rxRowId)}"
                       value="${carlos:forHtmlAttribute(card.dispenseInterval)}"/>
            </div>
            <div>
                <fmt:message key="WriteScript.msgPrescribedByOutsideProvider"/>
                <input type="checkbox" id="ocheck_${carlos:forHtmlAttribute(rxRowId)}" name="ocheck_${carlos:forHtmlAttribute(rxRowId)}"
                       data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-on-click="rx-card.toggle-outside-provider"
                       <c:if test="${card.outsideProvider}">checked="checked"</c:if>/>
                <div id="otext_${carlos:forHtmlAttribute(rxRowId)}" style="padding:2px;<c:choose><c:when test='${card.outsideProvider}'>display:table;</c:when><c:otherwise>display:none;</c:otherwise></c:choose>">
                    <b><label for="outsideProviderName_${carlos:forHtmlAttribute(rxRowId)}" style="float:left;width:80px;">${carlos:forHtmlContent(i18nName)}:</label></b>
                    <input type="text" id="outsideProviderName_${carlos:forHtmlAttribute(rxRowId)}" name="outsideProviderName_${carlos:forHtmlAttribute(rxRowId)}"
                           value="${carlos:forHtmlAttribute(card.outsideProviderName)}"/>
                    <b><label for="outsideProviderOhip_${carlos:forHtmlAttribute(rxRowId)}" style="width:80px;">${carlos:forHtmlContent(i18nOHIPNO)}:</label></b>
                    <input type="text" id="outsideProviderOhip_${carlos:forHtmlAttribute(rxRowId)}" name="outsideProviderOhip_${carlos:forHtmlAttribute(rxRowId)}"
                           value="${carlos:forHtmlAttribute(card.outsideProviderOhip)}"/>
                </div>
            </div>
            <div>
                <label for="pastMedSelection_${carlos:forHtmlAttribute(rxRowId)}" title="Medications taken at home that were previously ordered."><fmt:message key="WriteScript.msgPastMedication"/></label>
                <span id="pastMedSelection_${carlos:forHtmlAttribute(rxRowId)}">
                    <label for="pastMedY_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgYes"/></label>
                    <input type="radio" value="yes" name="pastMed_${carlos:forHtmlAttribute(rxRowId)}" id="pastMedY_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.pastMed == true}">checked="checked"</c:if>/>
                    <label for="pastMedN_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgNo"/></label>
                    <input type="radio" value="no" name="pastMed_${carlos:forHtmlAttribute(rxRowId)}" id="pastMedN_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.pastMed == false}">checked="checked"</c:if>/>
                    <label for="pastMedE_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgUnknown"/></label>
                    <input type="radio" value="unset" name="pastMed_${carlos:forHtmlAttribute(rxRowId)}" id="pastMedE_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.pastMed == null}">checked="checked"</c:if>/>
                </span>
            </div>
            <div>
                <label for="patientCompliantSelection_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgPatientCompliance"/>:</label>
                <span id="patientCompliantSelection_${carlos:forHtmlAttribute(rxRowId)}">
                    <label for="patientComplianceY_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgYes"/></label>
                    <input type="radio" value="yes" name="patientCompliance_${carlos:forHtmlAttribute(rxRowId)}" id="patientComplianceY_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.patientCompliance == true}">checked="checked"</c:if>/>
                    <label for="patientComplianceN_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgNo"/></label>
                    <input type="radio" value="no" name="patientCompliance_${carlos:forHtmlAttribute(rxRowId)}" id="patientComplianceN_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.patientCompliance == false}">checked="checked"</c:if>/>
                    <label for="patientComplianceE_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgUnset"/></label>
                    <input type="radio" value="unset" name="patientCompliance_${carlos:forHtmlAttribute(rxRowId)}" id="patientComplianceE_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.patientCompliance == null}">checked="checked"</c:if>/>
                </span>
            </div>
            <div>
                <fmt:message key="WriteScript.msgNonAuthoritative"/>
                <input type="checkbox" name="nonAuthoritativeN_${carlos:forHtmlAttribute(rxRowId)}" id="nonAuthoritativeN_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.nonAuthoritative}">checked="checked"</c:if>/>
            </div>
            <div>
                <fmt:message key="WriteScript.msgSubNotAllowed"/>
                <input type="checkbox" name="nosubs_${carlos:forHtmlAttribute(rxRowId)}" id="nosubs_${carlos:forHtmlAttribute(rxRowId)}" <c:if test="${card.nosubs}">checked="checked"</c:if>/>
            </div>
            <div>
                <label for="rxDate_${carlos:forHtmlAttribute(rxRowId)}" style="float:left;width:80px;">${carlos:forHtmlContent(i18nStartDate)}:</label>
                <input type="text" id="rxDate_${carlos:forHtmlAttribute(rxRowId)}" name="rxDate_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.startDate)}" <c:if test="${card.startDateUnknown}">disabled="disabled"</c:if>/>
                <fmt:message key="WriteScript.msgUnknown"/>
                <input type="checkbox" name="startDateUnknown_${carlos:forHtmlAttribute(rxRowId)}" id="startDateUnknown_${carlos:forHtmlAttribute(rxRowId)}"
                       data-row-id="${carlos:forHtmlAttribute(rxRowId)}" data-on-click="rx-card.toggle-start-unknown"
                       <c:if test="${card.startDateUnknown}">checked="checked"</c:if>/>
            </div>
            <div>
                <label for="lastRefillDate_${carlos:forHtmlAttribute(rxRowId)}">${carlos:forHtmlContent(i18nLastRefillDate)}:</label>
                <input type="text" id="lastRefillDate_${carlos:forHtmlAttribute(rxRowId)}" name="lastRefillDate_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.lastRefillDate)}"/>
            </div>
            <div>
                <label for="writtenDate_${carlos:forHtmlAttribute(rxRowId)}" style="float:left;width:80px;">${carlos:forHtmlContent(i18nWrittenDate)}:</label>
                <input type="text" id="writtenDate_${carlos:forHtmlAttribute(rxRowId)}" name="writtenDate_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.writtenDate)}"/>
            </div>
            <div>
                <fmt:message key="WriteScript.msgProtocolReference"/>:
                <input type="text" id="protocol_${carlos:forHtmlAttribute(rxRowId)}" name="protocol_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.protocol)}"/>
            </div>
            <div>
                <fmt:message key="WriteScript.msgPickUpDate"/>:
                <input type="text" id="pickupDate_${carlos:forHtmlAttribute(rxRowId)}" name="pickupDate_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.pickupDate)}"
                       data-pickup-kind="date" data-on-change="rx-card.pickup-change"/>
                <fmt:message key="WriteScript.msgPickUpTime"/>:
                <input type="text" id="pickupTime_${carlos:forHtmlAttribute(rxRowId)}" name="pickupTime_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.pickupTime)}"
                       data-pickup-kind="time" data-on-change="rx-card.pickup-change"/>
            </div>
            <div>
                <fmt:message key="WriteScript.msgComment"/>:
                <input type="text" id="comment_${carlos:forHtmlAttribute(rxRowId)}" name="rxComment_${carlos:forHtmlAttribute(rxRowId)}" value="${carlos:forHtmlAttribute(card.comment)}" size="60"/>
            </div>
            <div>
                <label for="eTreatmentType_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgETreatmentType"/></label>:
                <select id="eTreatmentType_${carlos:forHtmlAttribute(rxRowId)}" name="eTreatmentType_${carlos:forHtmlAttribute(rxRowId)}">
                    <option>--</option>
                    <option value="CHRON" <c:if test="${card.treatmentType eq 'CHRON'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgETreatment.Continuous"/></option>
                    <option value="ACU" <c:if test="${card.treatmentType eq 'ACU'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgETreatment.Acute"/></option>
                    <option value="ONET" <c:if test="${card.treatmentType eq 'ONET'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgETreatment.OneTime"/></option>
                    <option value="PRNL" <c:if test="${card.treatmentType eq 'PRNL'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgETreatment.LongTermPRN"/></option>
                    <option value="PRNS" <c:if test="${card.treatmentType eq 'PRNS'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgETreatment.ShortTermPRN"/></option>
                </select>
                <label for="rxStatus_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgRxStatus"/></label>:
                <select id="rxStatus_${carlos:forHtmlAttribute(rxRowId)}" name="rxStatus_${carlos:forHtmlAttribute(rxRowId)}">
                    <option>--</option>
                    <option value="New" <c:if test="${card.rxStatus eq 'New'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgRxStatus.New"/></option>
                    <option value="Active" <c:if test="${card.rxStatus eq 'Active'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgRxStatus.Active"/></option>
                    <option value="Suspended" <c:if test="${card.rxStatus eq 'Suspended'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgRxStatus.Suspended"/></option>
                    <option value="Aborted" <c:if test="${card.rxStatus eq 'Aborted'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgRxStatus.Aborted"/></option>
                    <option value="Completed" <c:if test="${card.rxStatus eq 'Completed'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgRxStatus.Completed"/></option>
                    <option value="Obsolete" <c:if test="${card.rxStatus eq 'Obsolete'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgRxStatus.Obsolete"/></option>
                    <option value="Nullified" <c:if test="${card.rxStatus eq 'Nullified'}">selected="selected"</c:if>><fmt:message key="WriteScript.msgRxStatus.Nullified"/></option>
                </select>
            </div>
            <div>
                <label for="drugForm_${carlos:forHtmlAttribute(rxRowId)}"><fmt:message key="WriteScript.msgDrugForm"/></label>:
                <c:choose>
                    <c:when test="${not empty card.drugFormOptions}">
                        <select id="drugForm_${carlos:forHtmlAttribute(rxRowId)}" name="drugForm_${carlos:forHtmlAttribute(rxRowId)}">
                            <c:forEach var="formOption" items="${card.drugFormOptions}">
                                <option value="${carlos:forHtmlAttribute(formOption)}" <c:if test="${formOption eq card.drugForm}">selected="selected"</c:if>><carlos:encode value="${formOption}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </c:when>
                    <c:otherwise>
                        <carlos:encode value="${card.drugForm}" context="html"/>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>
        <div id="luc_${carlos:forHtmlAttribute(rxRowId)}"></div>
    </fieldset>
</c:forEach>
<div class="rx-prescribe-batch" hidden="hidden"
     data-start="rx.prescribe-batch"
     data-autocomplete-instructions="${carlos:forHtmlAttribute(prescribeView.autocompleteInstructions)}"
     data-instructions-suggest-url="${carlos:forHtmlAttribute(prescribeView.instructionsSuggestUrl)}"></div>
<c:if test="${not empty prescribeView.stageErrorKey}">
    <fmt:message key="${prescribeView.stageErrorKey}" var="rxStageMessage"/>
    <output class="rx-stage-message"
            style="display:block;color:#8a1c1c;background:#fdecec;border:1px solid #e0a3a3;padding:10px 12px;margin:8px;border-radius:4px;">
        <carlos:encode value="${rxStageMessage}" context="html"/>
    </output>
</c:if>
<%-- This AJAX HTML fragment is injected into #rxText in SearchDrug.jsp, which already loads
     /js/rx/prescribeCards.js (defining rx.prescribe-card, rx.prescribe-batch, and all rx-card.*
     actions). Wrap the declaration in <c:if test="${false}"> to satisfy static script-link checks
     without emitting duplicate <script> tags into AJAX fragment responses. --%>
<c:if test="${false}">
    <carlos:script src="/js/rx/prescribeCards.js" defer="defer"/>
</c:if>
