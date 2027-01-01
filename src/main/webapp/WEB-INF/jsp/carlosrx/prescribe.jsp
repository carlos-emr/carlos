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
    Prescription Writing Interface

    Purpose:
    This JSP provides the prescription writing interface for healthcare providers to create and manage
    patient prescriptions. It handles drug selection, dosage instructions, special instructions,
    indication coding (ICD-9), allergy alerts, drug interactions, and prescription printing.

    Features:
    - Drug name entry with ATC code tracking
    - Indication/diagnosis selection using ICD-9 coding system
    - Dosage instructions with instruction history lookup
    - Special instructions with autocomplete functionality
    - Quantity/Mitte specification
    - Allergy alert integration
    - Drug interaction checking (major, moderate, minor, unknown)
    - Favorites management for common prescriptions
    - Support for custom drugs and branded medications
    - Patient compliance tracking
    - Long-term and short-term prescription designation

    Parameters:
    - listRxDrugs: List<RxPrescriptionData.Prescription> - List of prescription objects to display
    - Each prescription contains: drug name, GCN code, ATC code, instructions, special instructions,
      dates (written, start, last refill), frequency, route, duration, PRN status, repeats, quantity

    Security:
    - Requires "_rx" write permission via security:oscarSec tag
    - Uses OWASP Encoder for all user input rendering to prevent XSS
    - Session-based authentication and role validation

    @since 2009-09-18
--%>

<%@ page import="java.util.*" %>

<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.DrugPriceEstimate" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.util.RxUtil" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.PartialDateDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.StagedSigNoticeFormatter" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security"%>

<%@ taglib uri="carlos" prefix="carlos" %>

<c:set var="ctx" value="${pageContext.request.contextPath}" />
<%
    String roleName$ = (String)session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed=true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="w" reverse="<%=true%>">
    <%authed=false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if(!authed) {
        return;
    }
%>
    <%
List<RxPrescriptionData.Prescription> listRxDrugs=(List)request.getAttribute("listRxDrugs");

        if(listRxDrugs!=null){

    PartialDateDao partialDates = SpringUtils.getBean(PartialDateDao.class);
    for(RxPrescriptionData.Prescription rx : listRxDrugs ){
         boolean carriedDirections = rx.hasCarriedDirections();
         // Only the numeric row key is interpolated into element IDs and event arguments.
         pageContext.setAttribute("rxRowId", rx.getRandomId());
         String instructions    = rx.editableDirections();
         int instructionRows    = instructions == null ? 1
                 : Math.max(1, Math.min(4, instructions.trim().split("\\r\\n|\\r|\\n", -1).length));
         String specialInstruction=rx.getSpecialInstruction();
         String startDate       = partialDates.getDatePartial(rx.getRxDate(), rx.getRxDateFormat());
         String writtenDate     = partialDates.getDatePartial(rx.getWrittenDate(), rx.getWrittenDateFormat());
         String lastRefillDate  = RxUtil.DateToString(rx.getLastRefillDate(), "yyyy-MM-dd");
         boolean customDrug = rx.usesCustomNameEditor();
         String customName      = rx.getCustomName();
         Boolean patientCompliance  = rx.getPatientCompliance();
         String frequency       = rx.getFrequencyCode();
         String route           = rx.getRoute();
         String durationUnit    = rx.getDurationUnit();
         boolean prn            = rx.getPrn();
         String repeats         = java.util.Objects.toString(rx.getRecordedRepeat(), "");
         String takeMin         = rx.getTakeMinString();
         String takeMax         = rx.getTakeMaxString();
         Boolean longTerm       = rx.getLongTerm();
         boolean shortTerm		= rx.getShortTerm();
      //   boolean isCustomNote   =rx.isCustomNote();
         String outsideProvOhip = rx.getOutsideProviderOhip();
         String brandName       = rx.getBrandName();
         String ATC             = rx.getAtcCode();
         String ATCcode			= rx.getAtcCode();
         String genericName     = rx.getGenericName();
         String drugPrescribed  = rx.getDrugPrescribed();

         if(customName == null) {
             customName = "";
         }

         if( genericName == null || genericName.isEmpty() ) {
             genericName = "";
         }

         if(drugPrescribed == null) {
             drugPrescribed = "";
         }

         /*
          * The alternate name is applies when a generic is being prescribed
          * and when this is not a custom drug.
          */
         String alternatename = genericName;
         if(customName.isEmpty() && drugPrescribed.trim().equalsIgnoreCase(genericName.trim())) {
             alternatename = brandName;
         }

         if(alternatename == null) {
             alternatename = "";
         }

         String dosage = rx.getDosage();

         String pickupDate      = RxUtil.DateToString(rx.getPickupDate(), "yyyy-MM-dd");
         String pickupTime      = RxUtil.DateToString(rx.getPickupTime(), "HH:mm");
         String eTreatmentType  = rx.getETreatmentType()!=null ? rx.getETreatmentType() : "";
         String rxStatus        = rx.getRxStatus()!=null ? rx.getRxStatus() : "";
         String protocol        = rx.getProtocol()!=null ? rx.getProtocol() : "";
        /*  Field not required. Commented out because it may be reactivated in the future.
         String priorRxProtocol	= rx.getPriorRxProtocol()!=null ? rx.getPriorRxProtocol() : "";
         */
         String drugForm		= rx.getDrugForm();
         // A correction card has already replaced its renewal source.
         int DrugReferenceId = rx.getDrugId() > 0 ? 0 : rx.getDrugReferenceId();

         if( ATCcode == null || ATCcode.trim().length() == 0 ) {
             ATCcode = "";
         }

         if(ATC != null && ATC.trim().length()>0)
             ATC="ATC: "+ATC;
         String drugName;

         if (customDrug) {
             drugName=customName;
         }else if ( drugPrescribed != null && ! drugPrescribed.isEmpty() ){
             drugName = drugPrescribed;
         } else {
             drugName = rx.getPrescribingName();
         }
         boolean isSpecInstPresent = (specialInstruction != null && ! "null".equalsIgnoreCase(specialInstruction)&&specialInstruction.trim().length() > 0);

         //for display
         if(drugName==null || "null".equalsIgnoreCase(drugName)) {
             drugName = "";
         }

         String comment  = rx.getComment();
         if(rx.getComment() == null) {
             comment = "";
         }
         Boolean pastMed            = rx.getPastMed();
         boolean startDateUnknown	= rx.getStartDateUnknown();
         boolean nonAuthoritative   = rx.isNonAuthoritative();
         boolean nosubs = rx.getNosubs();
         String quantity            = rx.getQuantity();
         String quantityText = rx.getDispenseQuantityText();
         String unitName=rx.getUnitName();
         String priceQuantity = DrugPriceEstimate.dispenseQuantity(quantity, unitName, drugForm);
         String quantityNotice = StagedSigNoticeFormatter.notice(rx, request);
         String policyNotice = StagedSigNoticeFormatter.initialPolicyNotice(rx, request);
         String duration        = rx.getDuration();
         String method          = rx.getMethod();
         String outsideProvName = rx.getOutsideProviderName();
         boolean isDiscontinuedLatest = rx.isDiscontinuedLatest();
         String archivedDate="";
         String archivedReason="";
         boolean isOutsideProvider ;
         int refillQuantity=rx.getRefillQuantity();
         int refillDuration=rx.getRefillDuration();
         String dispenseInterval=rx.getDispenseInterval();
         if(isDiscontinuedLatest){
                archivedReason=rx.getLastArchReason();
                archivedDate=rx.getLastArchDate();
         }

          if((outsideProvOhip!=null && !outsideProvOhip.isBlank()) || (outsideProvName!=null && !outsideProvName.isBlank())){
             isOutsideProvider=true;
         }
         else{
             isOutsideProvider=false;
         }
         if(route==null || route.equalsIgnoreCase("null")) route="";
                    String methodStr = method;
                    String routeStr = route;
                    String frequencyStr = frequency;
                    String minimumStr = takeMin;
                    String maximumStr = takeMax;
                    String durationStr = duration;
                    String durationUnitStr = durationUnit;
                    String quantityStr = quantityText;
                    String unitNameStr="";
                    if(rx.getUnitName()!=null && !rx.getUnitName().equalsIgnoreCase("null"))
                        unitNameStr=rx.getUnitName();
                    String prnStr="";
                    if(prn) { prnStr="prn"; }

                // drugName stays the raw stored name; each output below encodes it for its own context
                // (htmlAttribute, javaScriptAttribute, javaScriptBlock). The former hand-escaping of quotes and
                // the ISO-8859-1 -> UTF-8 re-decode put backslashes and replacement characters into the card,
                // which a save then persisted into the prescription (#3952).
                java.util.List<String> cardWarnings = rx.getPolicyViolations();
                pageContext.setAttribute("rxRestoredPolicy",
                        !rx.isCustomNote() && !rx.isUnchangedIssuedRenewal() && cardWarnings != null && !cardWarnings.isEmpty()
                                ? String.join(" ", cardWarnings) : "");
%>
<%-- i18n variable declarations for this prescription card --%>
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
<fmt:message key="WriteScript.msgAddToFavoriteLink" var="i18nAddToFavoriteLink"/>
<fmt:message key="WriteScript.msgRefillDurationError" var="i18nRefillDurationError"/>
<fmt:message key="WriteScript.msgClose" var="i18nClose"/>

<fmt:message key="WriteScript.doseNotation" var="doseNotation"/>
<fmt:message key="WriteScript.calculationPending" var="calculationPending"/>
<fmt:message key="WriteScript.calculationFailed" var="calculationFailed"/>
<fmt:message key="SearchDrug.js.staleDraft" var="calculationConflict"/>
<%-- data-drug-ref-id links a ReRx card to its source drug so unticking ReRx can find the card (#3872); 0 for a new drug. --%>
<fieldset class="rx-card" id="set_${rxRowId}" aria-labelledby="drugName_${rxRowId}"
          data-drug-ref-id="<carlos:encode value='<%= String.valueOf(DrugReferenceId) %>' context="htmlAttribute"/>"
          data-unchanged-renewal="<carlos:encode value='<%= Boolean.toString(rx.isUnchangedIssuedRenewal()) %>' context="htmlAttribute"/>"
          data-calculation-sequence="<%=rx.getCalculationSequence()%>"
          data-restored-policy="${carlos:forHtmlAttribute(rxRestoredPolicy)}">
    <div class="rx-card-heading">
        <label for="drugName_${rxRowId}" title="<carlos:encode value='<%= ATC %>' context="htmlAttribute"/>">${i18nName}</label>
        <input type="hidden" name="atcCode" value="<carlos:encode value='<%= ATCcode %>' context="htmlAttribute"/>" />
        <input type="hidden" id="draftRevision_${rxRowId}" name="draftRevision_${rxRowId}" value="<carlos:encode value='<%= rx.getDraftRevision() %>' context="htmlAttribute"/>"/>
        <input type="hidden" id="calculationAck_${rxRowId}" name="calculationAck_${rxRowId}" value="<%=rx.getCalculationSequence()%>"/>
        <input type="text" id="drugName_${rxRowId}"  name="drugName_${rxRowId}"  size="30" <%if(customDrug){%> data-custom-note="<%=rx.isCustomNote()%>" oninput="validateCustomName(this);" onchange="saveCustomName(this);" value="<carlos:encode value='<%= drugName %>' context="htmlAttribute"/>"<%} else{%> value="<carlos:encode value='<%= drugName %>' context="htmlAttribute"/>"  onchange="changeDrugName('${rxRowId}','<carlos:encode value='<%= drugName %>' context="javaScriptAttribute"/>');" <%}%> TITLE="<carlos:encode value='<%= drugName %>' context="htmlAttribute"/>"/>
        <span id="inactive_${rxRowId}" style="color:red;"></span>
        <div class="rx-med-term" id="medTerm_${rxRowId}">
            <strong><fmt:message key="WriteScript.msgLongTermMedication"/></strong>
                <span>
                    <label for="longTermY_${rxRowId}"><fmt:message key="WriteScript.msgYes"/> </label>
                    <input type="radio" id="longTermY_${rxRowId}" name="longTerm_${rxRowId}" value="yes"
                           class="med-term" <%if (longTerm != null && longTerm) {%> checked="checked" <%}%>
                           onChange="updateShortTerm('${rxRowId}',false)"/>

                    <label for="longTermN_${rxRowId}"><fmt:message key="WriteScript.msgNo"/> </label>
                    <input type="radio" id="longTermN_${rxRowId}" name="longTerm_${rxRowId}" value="no"
                           class="med-term" <%if (longTerm != null && !longTerm) {%> checked="checked" <%}%>
                           onChange="updateShortTerm('${rxRowId}',true)"/>

                    <label for="longTermE_${rxRowId}"><fmt:message key="WriteScript.msgUnset"/> </label>
                    <input type="radio" id="longTermE_${rxRowId}" name="longTerm_${rxRowId}" value="unset"
                           class="med-term" <%if (longTerm == null) {%> checked="checked" <%}%>
                           onChange="updateShortTerm('${rxRowId}',false)"/>
                    <div style="display:none">
                        <label for="shortTerm_${rxRowId}"><fmt:message key="WriteScript.msgSortTermMedication"/> </label>
                        <input type="checkbox" id="shortTerm_${rxRowId}" name="shortTerm_${rxRowId}"
                               class="med-term" <%if (shortTerm) {%> checked="checked" <%}%> />
                    </div>
                </span>
            </div>
        <% if (!rx.isCustomNote()) { %>
            <button type="button" class="rx-link" onclick="addFav('${rxRowId}','<carlos:encode value='<%= drugName %>' context="javaScriptAttribute"/>')">${i18nAddToFavorites}</button>
        <% } %>
        <button type="button" class="rx-remove" onclick="removePrescribingDrug(this.closest('fieldset'), <%=DrugReferenceId%>);">&times; <fmt:message key="REMOVE"/></button>
    </div>
    <% if (rx.getPendingSubmission() != null) { %>
    <p role="alert" class="alert alert-warning"><fmt:message key="oscarRx.pendingSubmission"/></p>
    <% } %>
    <% if (rx.isFavoriteCourse()) { %>
    <div id="favoriteCourseEnd_${rxRowId}"<% if (!rx.isFavoriteEndDateRequired()) { %> hidden<% } %>>
        <label for="favoriteEndDate_${rxRowId}"><fmt:message key="WriteScript.favoriteCourseEndDate"/></label>
        <input type="date" id="favoriteEndDate_${rxRowId}"
               name="favoriteEndDate_${rxRowId}"
               value="<carlos:encode value='<%= RxUtil.DateToString(rx.getAuthoredFavoriteEndDate(), "yyyy-MM-dd") %>' context="htmlAttribute"/>"/>
    </div>
    <% } %>
    <div class="rx-alerts" aria-live="polite">
        <table role="presentation" id="alleg_tbl_${rxRowId}" style="display:none"
               data-rx-allergy="${rxRowId}"
               data-atc="<carlos:encode value='<%= rx.getAtcCode() %>' context="htmlAttribute"/>"
               data-din="<carlos:encode value='<%= rx.getRegionalIdentifier() %>' context="htmlAttribute"/>"><tr><td><div id="alleg_${rxRowId}"></div></td></tr></table>
        <span id="major_${rxRowId}" data-rx-interaction="major" style="display:none;background-color:#b71c1c;color:#fff;font-weight:bold;padding:0 4px;"></span>
        <span
            id="moderate_${rxRowId}" data-rx-interaction="moderate" style="display:none;background-color:#ffb74d;color:#000;padding:0 4px;"></span>
        <span
            id="minor_${rxRowId}" data-rx-interaction="minor" style="display:none;background-color:#fff176;color:#000;padding:0 4px;"></span>
        <span
            id="unknown_${rxRowId}" data-rx-interaction="unknown" style="display:none;background-color:#c5e1a5;color:#000;padding:0 4px;"></span>
        <span
            id="unchecked_${rxRowId}" data-rx-interaction="unchecked" style="display:none;background-color:#e0e0e0;color:#000;padding:0 4px;"></span>
        <div id="renalDosing_${rxRowId}"></div>
    </div>
    <div class="rx-directions">
        <div>
            <label for="instructions_${rxRowId}"><fmt:message key="carlosrx.instructions"/></label>
            <%-- A textarea, not a text input: an input's value drops line breaks, so a favourite or
                 re-prescription whose directions span two lines ran them together ("daily.O'Neil")
                 on the card and in the saved prescription (#4996). One row for one line, so the card
                 looks as before; Enter still opens Special Instructions, Shift+Enter adds a line.
                 The newline after the opening tag is the one the HTML parser drops, so directions
                 that themselves start with a line break keep it. --%>
            <textarea id="instructions_${rxRowId}" name="instructions_${rxRowId}" onkeypress="handleEnter(this,event);"
                   rows="<%= instructionRows %>" cols="60" style="resize:vertical;vertical-align:middle;" oninput="RxInputValidation.showDoseNotation(this, 'rxDoseNotation_${rxRowId}')" onchange="parseIntr(this);">
<carlos:encode value='<%= instructions %>' context="html"/></textarea>
        </div>
        <div>
            <label id="labelQuantity_${rxRowId}" for="quantity_${rxRowId}">${i18nQtyMitte}</label>
            <input
                size="8" <%if (rx.isCustomNote()) {%> disabled <%}%> type="text" id="quantity_${rxRowId}"
                name="quantity_${rxRowId}" value="<carlos:encode value='<%= quantityText %>' context="htmlAttribute"/>"
                aria-describedby="rxCalculationStatus_${rxRowId}"
                oninput="markRxQuantityInput(this)"
                onblur="commitRxQuantityOnBlur(this, event.relatedTarget)">
        </div>
        <div>
            <label for="repeats_${rxRowId}"><fmt:message key="WriteScript.msgRepeats"/></label>
            <input type="text" size="5" id="repeats_${rxRowId}"  <%if (rx.isCustomNote()) {%>
                                                   disabled <%}%> name="repeats_${rxRowId}" value="<carlos:encode value='<%= repeats %>' context="htmlAttribute"/>"
                                                   onInput="updateLongTerm('${rxRowId}',this)"
                                                   onblur="updateProperty(this.id)"/>
        </div>
    </div>
    <%-- The status line always reserves one line: it fills ("calculating...") when the quantity or
         instructions field loses focus, and an empty div growing by a line moved every control below
         it (LU code links, Save buttons) between mousedown and click, so the first click was lost. --%>
    <div class="rx-calculation-line" style="min-height:1lh">
        <output id="cost_${rxRowId}" style="margin-left:4px;"
              data-din="<carlos:encode value='<%= rx.getRegionalIdentifier() %>' context="htmlAttribute"/>"
              data-price-quantity="<carlos:encode value='<%= priceQuantity %>' context="htmlAttribute"/>"></output>
        <output id="rxDoseNotation_${rxRowId}" data-message="${carlos:forHtmlAttribute(doseNotation)}"></output>
        <output id="rxCalculationStatus_${rxRowId}" data-calculation-status
              data-pending="${carlos:forHtmlAttribute(calculationPending)}"
              data-failure="${carlos:forHtmlAttribute(calculationFailed)}"
              data-conflict="${carlos:forHtmlAttribute(calculationConflict)}"
              data-policy="<carlos:encode value='<%= policyNotice %>' context="htmlAttribute"/>"
              data-quantity-notice="<carlos:encode value='<%= quantityNotice %>' context="htmlAttribute"/>"><carlos:encode value='<%= quantityNotice %>'/></output>
        <button type="button" class="btn btn-sm btn-outline-secondary" id="rxCalculationRetry_${rxRowId}"
                hidden onclick="retryRxCalculation(this)"><fmt:message key="WriteScript.calculationRetry"/></button>
        <button type="button" class="btn btn-sm btn-primary" id="rxCalculationReopen_${rxRowId}"
                hidden onclick="reopenRxPage()"><fmt:message key="SearchDrug.recovery.btnReopen"/></button>
    </div>
    <div class="rx-details">
        <div class="rx-indication">
            <label for="jsonDxSearch_${rxRowId}" >${i18nIndication}: </label>
            <select aria-label="${carlos:forHtmlAttribute(i18nIndication)}" name="codingSystem_${rxRowId}" id="codingSystem_${rxRowId}" >
                <option value="icd9">icd9</option>
                <%-- option value="limitUse">Limited Use</option --%>
            </select>
            <input type="hidden" name="reasonCode_${rxRowId}" id="codeTxt_${rxRowId}" />
            <input type="text" class="codeTxt" name="jsonDxSearch_${rxRowId}" id="jsonDxSearch_${rxRowId}" placeholder="${i18nSearchDx}" />
        </div>
        <button type="button" class="rx-link" onclick="showHideSpecInst('siAutoComplete_${rxRowId}')">${i18nShowHideSpecInst}</button>
        <button type="button" class="rx-link" onclick="displayMedHistory('${rxRowId}')">${i18nInstructionExamples}</button>
        <button type="button" class="rx-link" onclick="displayInstructions('${rxRowId}')">${i18nInstructionsFieldRef}</button>
        <button type="button" class="rx-link" aria-expanded="false" aria-controls="rx_more_${rxRowId}"
                id="moreLessWord_${rxRowId}" data-more="<fmt:message key="carlosrx.more"/>" data-less="<fmt:message key="carlosrx.less"/>"
                onclick="updateMoreLess(this)"><fmt:message key="carlosrx.more"/></button>
    </div>
        <div id="siAutoComplete_${rxRowId}" <%if (isSpecInstPresent) {%> style="overflow:visible;margin-top:1px;margin-bottom:10px"<%} else {%>
             style="overflow:visible;display:none;margin-top:1px;margin-bottom:10px"<%}%> >
            <label for="siInput_${rxRowId}" class="visually-hidden">${i18nEnterSpecInst}</label>
            <textarea id="siInput_${rxRowId}" rows="2" cols="60"
                   placeholder="${carlos:forHtmlAttribute(i18nEnterSpecInst)}" style="width:100%"
                   onchange="updateProperty(this.id)">
<carlos:encode value='<%= isSpecInstPresent ? specialInstruction : "" %>' context="html"/></textarea>
            <div id="siContainer_${rxRowId}" style="float:right">
            </div>
            <div style="clear:both;"></div>
        </div>
<%if(genericName!=null&&!genericName.equalsIgnoreCase("null")){%>
    <div class="rx-ingredient">${i18nIngredient}: <carlos:encode value='<%= genericName %>' context="html"/></div><%}%>
       <div class="rxStr">
           <span><label for="method_${rxRowId}">${i18nMethod}:</label>
           <textarea id="method_${rxRowId}" rows="1" cols="8"
                     oninput="markRxTextInput(this)" onkeydown="finishDoseOnEnter(event, this)"
                     onfocus="lookEdittable(this.id)"
                     onblur="lookNonEdittable(this.id);updateProperty(this.id);">
<carlos:encode value='<%= methodStr %>' context="html"/></textarea></span>
           <span><label for="route_${rxRowId}">${i18nRoute}:</label>
           <textarea id="route_${rxRowId}" rows="1" cols="7"
                     oninput="markRxTextInput(this)" onkeydown="finishDoseOnEnter(event, this)"
                     onfocus="lookEdittable(this.id)"
                     onblur="lookNonEdittable(this.id);updateProperty(this.id);">
<carlos:encode value='<%= routeStr %>' context="html"/></textarea></span>
           <span><label for="frequency_${rxRowId}">${i18nFrequency}:</label>
           <textarea id="frequency_${rxRowId}" rows="1" cols="8"
                     oninput="markRxTextInput(this)" onkeydown="finishDoseOnEnter(event, this)"
                     onfocus="lookEdittable(this.id)"
                     onblur="lookNonEdittable(this.id);updateProperty(this.id);">
<carlos:encode value='<%= frequencyStr %>' context="html"/></textarea></span>
           <span><label for="minimum_${rxRowId}">${i18nMin}:</label>
           <input type="text" size="6" inputmode="decimal" id="minimum_${rxRowId}"
                  value="<carlos:encode value='<%= minimumStr %>' context="htmlAttribute"/>" data-stored-dose="<carlos:encode value='<%= minimumStr %>' context="htmlAttribute"/>"
                  oninput="markRxDoseInput(this)"
                  onkeydown="finishDoseOnEnter(event, this)"
                  onfocus="lookEdittable(this.id)" onblur="lookNonEdittable(this.id);updateProperty(this.id);"/></span>
           <span><label for="maximum_${rxRowId}">${i18nMax}:</label>
           <input type="text" size="6" inputmode="decimal" id="maximum_${rxRowId}"
                  value="<carlos:encode value='<%= maximumStr %>' context="htmlAttribute"/>" data-stored-dose="<carlos:encode value='<%= maximumStr %>' context="htmlAttribute"/>"
                  oninput="markRxDoseInput(this)"
                  onkeydown="finishDoseOnEnter(event, this)"
                  onfocus="lookEdittable(this.id)" onblur="lookNonEdittable(this.id);updateProperty(this.id);"/></span>
           <span><label for="duration_${rxRowId}">${i18nDuration}:</label>
           <textarea id="duration_${rxRowId}" rows="1" cols="5"
                     oninput="markRxTextInput(this)" onkeydown="finishDoseOnEnter(event, this)"
                     onfocus="lookEdittable(this.id)"
                     onblur="lookNonEdittable(this.id);updateProperty(this.id);">
<carlos:encode value='<%= durationStr %>' context="html"/></textarea></span>
           <span><label for="durationUnit_${rxRowId}">${i18nDurationUnit}:</label>
           <textarea id="durationUnit_${rxRowId}" rows="1" cols="6"
                     oninput="markRxTextInput(this)" onkeydown="finishDoseOnEnter(event, this)"
                     onfocus="lookEdittable(this.id)"
                     onblur="lookNonEdittable(this.id);updateProperty(this.id);">
<carlos:encode value='<%= durationUnitStr %>' context="html"/></textarea></span>
           <a tabindex="-1" >${i18nQtyMitte}:</a><a tabindex="-1" id="quantityStr_${rxRowId}"> <carlos:encode value='<%= quantityStr %>' context="html"/></a>
           <span id="unitName_${rxRowId}"></span>
           <button type="button" class="rx-link" aria-label="PRN" id="prn_${rxRowId}" onclick="setPrn('${rxRowId}');updateProperty('prnVal_${rxRowId}');"><%=prnStr%></button>
           <input id="prnVal_${rxRowId}"  style="display:none" <%if(prnStr.trim().length()==0){%>value="false"<%} else{%>value="true" <%}%> />
           <input id="rx_save_updates_${rxRowId}" type="button" value="${i18nSaveChanges}" onclick="saveLinks('${rxRowId}')"/>
       </div>
       <div id="rx_more_${rxRowId}" style="display:none;padding:2px;">
        <div>
            <fmt:message key="WriteScript.msgPrescribedRefill"/>:
          &nbsp;
            <fmt:message key="WriteScript.msgPrescribedRefillDuration"/>
            <input type="text" size="6" id="refillDuration_${rxRowId}" name="refillDuration_${rxRowId}"
                   value="<carlos:encode value='<%= String.valueOf(refillDuration) %>' context="htmlAttribute"/>"
                   onchange="var errEl=document.getElementById('refillDurationError_${rxRowId}');if(!/^\d*$/.test(this.value.trim())){errEl.classList.remove('d-none');this.focus();return false;}errEl.classList.add('d-none');"/><fmt:message key="WriteScript.msgPrescribedRefillDurationDays"/>
            <div id="refillDurationError_${rxRowId}" class="alert alert-danger d-none" role="alert" style="margin-top:4px;padding:6px 10px;">
                <button type="button" class="btn-close float-end" style="font-size:0.75rem;" onclick="document.getElementById('refillDurationError_${rxRowId}').classList.add('d-none');" aria-label="${i18nClose}"></button>
                ${i18nRefillDurationError}
            </div>
          &nbsp;
            <fmt:message key="WriteScript.msgPrescribedRefillQuantity"/>
          <input type="text" size="6" id="refillQuantity_${rxRowId}" name="refillQuantity_${rxRowId}" value="<carlos:encode value='<%= String.valueOf(refillQuantity) %>' context="htmlAttribute"/>" />
          </div><div>

            <fmt:message key="WriteScript.msgPrescribedDispenseInterval"/>
          <input type="text" size="6" id="dispenseInterval_${rxRowId}" name="dispenseInterval_${rxRowId}" value="<carlos:encode value='<%= dispenseInterval %>' context="htmlAttribute"/>" />
          </div>

        <div>
            <fmt:message key="WriteScript.msgPrescribedByOutsideProvider"/>
            <input type="checkbox" id="ocheck_${rxRowId}" name="ocheck_${rxRowId}"
                   onclick="var el=document.getElementById('otext_${rxRowId}');el.style.display=el.style.display==='none'?'':'none';" <%if (isOutsideProvider) {%> checked="checked" <%
                } else {
                }
            %>/>
            <div id="otext_${rxRowId}" <%if(isOutsideProvider){%>style="display:table;padding:2px;"
                 <%}else{%>style="display:none;padding:2px;"<%}%> >
                <b><label for="outsideProviderName_${rxRowId}" style="float:left;width:80px;">${i18nName}:</label></b> <input type="text"
                                                                                   id="outsideProviderName_${rxRowId}"
                                                                                   name="outsideProviderName_${rxRowId}" <%if (outsideProvName != null) {%>
                                                                                   value="<carlos:encode value='<%= outsideProvName %>' context="htmlAttribute"/>"<%} else {%>
                                                                                   value=""<%}%> />
                <b><label for="outsideProviderOhip_${rxRowId}" style="width:80px;">${i18nOHIPNO}:</label></b> <input type="text" id="outsideProviderOhip_${rxRowId}"
                                                                          name="outsideProviderOhip_${rxRowId}"
                                                                          <%if(outsideProvOhip!=null){%>value="<carlos:encode value='<%= outsideProvOhip %>' context="htmlAttribute"/>"<%} else {%>
                                                                          value=""<%}%>/>
            </div>
          </div>
        <div>

            <label for="pastMedSelection_${rxRowId}" title="Medications taken at home that were previously ordered."><fmt:message key="WriteScript.msgPastMedication"/></label>

        <span id="pastMedSelection_${rxRowId}">
            <label for="pastMedY_${rxRowId}"><fmt:message key="WriteScript.msgYes"/></label>
            <input  type="radio" value="yes" name="pastMed_${rxRowId}" id="pastMedY_${rxRowId}" <%if(pastMed != null && pastMed) {%> checked="checked" <%}%>  />

            <label for="pastMedN_${rxRowId}"><fmt:message key="WriteScript.msgNo"/></label>
            <input  type="radio" value="no" name="pastMed_${rxRowId}" id="pastMedN_${rxRowId}" <%if(pastMed != null && ! pastMed) {%> checked="checked" <%}%>  />

            <label for="pastMedE_${rxRowId}"><fmt:message key="WriteScript.msgUnknown"/></label>
            <input  type="radio" value="unset" name="pastMed_${rxRowId}" id="pastMedE_${rxRowId}" <%if(pastMed == null) {%> checked="checked" <%}%>  />
         </span>
    </div><div>

            <label for="patientCompliantSelection_${rxRowId}"><fmt:message key="WriteScript.msgPatientCompliance"/>:</label>
    <span id="patientCompliantSelection_${rxRowId}">
         <label for="patientComplianceY_${rxRowId}"><fmt:message key="WriteScript.msgYes"/></label>
            <input type="radio" value="yes" name="patientCompliance_${rxRowId}" id="patientComplianceY_${rxRowId}" <%if(patientCompliance!=null && patientCompliance) {%> checked="checked" <%}%> />

          <label for="patientComplianceN_${rxRowId}"><fmt:message key="WriteScript.msgNo"/></label>
            <input type="radio" value="no" name="patientCompliance_${rxRowId}" id="patientComplianceN_${rxRowId}" <%if(patientCompliance!=null && !patientCompliance) {%> checked="checked" <%}%> />

        <label for="patientComplianceE_${rxRowId}"><fmt:message key="WriteScript.msgUnset"/></label>
            <input type="radio" value="unset" name="patientCompliance_${rxRowId}" id="patientComplianceE_${rxRowId}" <%if(patientCompliance==null) {%> checked="checked" <%}%> />
    </span>
    </div><div>
            <fmt:message key="WriteScript.msgNonAuthoritative"/>
            <input type="checkbox" name="nonAuthoritativeN_${rxRowId}" id="nonAuthoritativeN_${rxRowId}" <%if(nonAuthoritative) {%> checked="checked" <%}%> />
    </div><div>

            <fmt:message key="WriteScript.msgSubNotAllowed"/>
            <input type="checkbox" name="nosubs_${rxRowId}" id="nosubs_${rxRowId}" <%if(nosubs) {%> checked="checked" <%}%> />
    </div><div>

        <label for="rxDate_${rxRowId}" style="float:left;width:80px;">${i18nStartDate}:</label>
           <input type="text" id="rxDate_${rxRowId}" name="rxDate_${rxRowId}" value="<carlos:encode value='<%= startDate %>' context="htmlAttribute"/>" <%if(startDateUnknown) {%> disabled="disabled" <%}%>/>
            <fmt:message key="WriteScript.msgUnknown"/>
           <input  type="checkbox" name="startDateUnknown_${rxRowId}" id="startDateUnknown_${rxRowId}" <%if(startDateUnknown) {%> checked="checked" <%}%> onclick="toggleStartDateUnknown('${rxRowId}');"/>

           </div><div>
    <label for="lastRefillDate_${rxRowId}" style="">${i18nLastRefillDate}:</label>
           <input type="text" id="lastRefillDate_${rxRowId}"  name="lastRefillDate_${rxRowId}" value="<carlos:encode value='<%= lastRefillDate %>' context="htmlAttribute"/>" />
    </div><div>
        <label for="writtenDate_${rxRowId}" style="float:left;width:80px;">${i18nWrittenDate}:</label>
           <input type="text" id="writtenDate_${rxRowId}"  name="writtenDate_${rxRowId}" value="<carlos:encode value='<%= writtenDate %>' context="htmlAttribute"/>" />


           </div><div>

            <fmt:message key="WriteScript.msgProtocolReference"/>:
           <input type="text" id="protocol_${rxRowId}"  name="protocol_${rxRowId}" value="<carlos:encode value='<%= protocol %>' context="htmlAttribute"/>" />

           <%--  OMD Revalidation: field not required currently. Commented out as this may be used again in the future.
          <label style="">Prior Rx Protocol:</label>
           <input type="text" id="protocol_${rxRowId}"  name="priorRxProtocol_${rxRowId}" value="<carlos:encode value='<%= priorRxProtocol %>' context="htmlAttribute"/>" />
            --%>

           </div><div>

            <fmt:message key="WriteScript.msgPickUpDate"/>:
            <%-- Optional: a blank pick-up date/time is valid and saves as none (#5002). --%>
            <input type="text" id="pickupDate_${rxRowId}" name="pickupDate_${rxRowId}" value="<carlos:encode value='<%= pickupDate %>' context="htmlAttribute"/>"
                   onchange="checkPickupField(this, 'date');"/>
            <fmt:message key="WriteScript.msgPickUpTime"/>:
            <input type="text" id="pickupTime_${rxRowId}" name="pickupTime_${rxRowId}" value="<carlos:encode value='<%= pickupTime %>' context="htmlAttribute"/>"
                   onchange="checkPickupField(this, 'time');"/>
        </div>
        <div>
            <fmt:message key="WriteScript.msgComment"/>:
           <input type="text" id="comment_${rxRowId}" name="rxComment_${rxRowId}" value="<carlos:encode value='<%= comment %>' context="htmlAttribute"/>" size="60"/>
           </div><div>
            <label for="eTreatmentType_${rxRowId}"><fmt:message key="WriteScript.msgETreatmentType"/></label>:
           <select id="eTreatmentType_${rxRowId}" name="eTreatmentType_${rxRowId}">
                <option>--</option>
                <option value="CHRON" <%=eTreatmentType.equals("CHRON") ? "selected" : ""%>><fmt:message key="WriteScript.msgETreatment.Continuous"/></option>
                <option value="ACU" <%=eTreatmentType.equals("ACU") ? "selected" : ""%>><fmt:message key="WriteScript.msgETreatment.Acute"/></option>
                <option value="ONET" <%=eTreatmentType.equals("ONET") ? "selected" : ""%>><fmt:message key="WriteScript.msgETreatment.OneTime"/></option>
                <option value="PRNL" <%=eTreatmentType.equals("PRNL") ? "selected" : ""%>><fmt:message key="WriteScript.msgETreatment.LongTermPRN"/></option>
                <option value="PRNS" <%=eTreatmentType.equals("PRNS") ? "selected" : ""%>><fmt:message key="WriteScript.msgETreatment.ShortTermPRN"/></option>
            </select>
           <label for="rxStatus_${rxRowId}"><fmt:message key="WriteScript.msgRxStatus"/></label>:
           <select id="rxStatus_${rxRowId}" name="rxStatus_${rxRowId}">
                <option>--</option>
                <option value="New" <%=rxStatus.equals("New") ? "selected" : ""%>><fmt:message key="WriteScript.msgRxStatus.New"/></option>
                <option value="Active" <%=rxStatus.equals("Active") ? "selected" : ""%>><fmt:message key="WriteScript.msgRxStatus.Active"/></option>
                <option value="Suspended" <%=rxStatus.equals("Suspended") ? "selected" : ""%>><fmt:message key="WriteScript.msgRxStatus.Suspended"/></option>
                <option value="Aborted" <%=rxStatus.equals("Aborted") ? "selected" : ""%>><fmt:message key="WriteScript.msgRxStatus.Aborted"/></option>
                <option value="Completed" <%=rxStatus.equals("Completed") ? "selected" : ""%>><fmt:message key="WriteScript.msgRxStatus.Completed"/></option>
                <option value="Obsolete" <%=rxStatus.equals("Obsolete") ? "selected" : ""%>><fmt:message key="WriteScript.msgRxStatus.Obsolete"/></option>
                <option value="Nullified" <%=rxStatus.equals("Nullified") ? "selected" : ""%>><fmt:message key="WriteScript.msgRxStatus.Nullified"/></option>
           </select>
                </div><div>
            <label for="drugForm_${rxRowId}"><fmt:message key="WriteScript.msgDrugForm"/></label>:
                <%if(rx.getDrugFormList()!=null && rx.getDrugFormList().indexOf(",")!=-1){ %>
                <select id="drugForm_${rxRowId}" name="drugForm_${rxRowId}">
                    <%
                        String[] forms = rx.getDrugFormList().split(",");
                        for(String form:forms) {
                    %>
                        <option value="<carlos:encode value='<%= form %>' context="htmlAttribute"/>" <%=form.equals(drugForm)?"selected":"" %>><carlos:encode value='<%= form %>' context="html"/></option>
                    <% } %>
                </select>
                <%} else { %>
                    <carlos:encode value='<%= drugForm %>' context="html"/>
                <% } %>

                </div>
       </div>
    <div id="luc_${rxRowId}"></div>
               <oscar:oscarPropertiesCheck property="RENAL_DOSING_DS" value="yes">
                <script type="text/javascript">getRenalDosingInformation('renalDosing_${rxRowId}','<carlos:encode value='<%= rx.getAtcCode() %>' context="javaScriptBlock"/>');</script>
                </oscar:oscarPropertiesCheck>
               <oscar:oscarPropertiesCheck property="billregion" value="ON" >
                   <script type="text/javascript">getLUC('luc_${rxRowId}','${rxRowId}','<carlos:encode value='<%= rx.getRegionalIdentifier() %>' context="javaScriptBlock"/>');</script>
                </oscar:oscarPropertiesCheck>

    </fieldset>
<script type="text/javascript">
       jQuery("document").ready(function() {

                jQuery('#rx_save_updates_${rxRowId}').hide();

            const idindex = '_${rxRowId}';
            const indication = jQuery('#jsonDxSearch' + idindex);
            const code = jQuery('#codeTxt' + idindex);
            // Only selecting a result establishes a code. Typing or clearing invalidates it.
            indication.on('input', function () { code.val(''); });
            indication.autocomplete({
                source: function(request, response) {
                    jQuery.ajax({
                        url: ctx + "/dxCodeSearchICD9JSON", // the list offers this code system only
                        type: 'POST',
                        data: 'keyword=' + encodeURIComponent(request.term),
                        dataType: "json",
                        success: function(data) {
                            response(jQuery.map( data, function(item) {
                                return {
                                    label: item.description.trim() + ' (' + item.code + ')',
                                    value: item.code,
                                    id: item.id
                                };
                            }))
                        }
                    })
                },
                delay: 100,
                minLength: 2,
                select: function( event, ui) {
                    event.preventDefault();
                    indication.val(ui.item.label);
                    code.val(ui.item.value);
                },
                focus: function(event) {
                    event.preventDefault();
                },
                open: function() {
                    jQuery( this ).removeClass( "ui-corner-all" ).addClass( "ui-corner-top" );
                },
                close: function() {
                    jQuery( this ).removeClass( "ui-corner-top" ).addClass( "ui-corner-all" );
                }
            })

       });
</script>


        <script type="text/javascript">
            {
                const rxNameEl = document.getElementById('drugName_'+'${rxRowId}');
                rxNameEl.value='<carlos:encode value='<%= drugName %>' context="javaScriptBlock"/>';
                if (typeof restoreRxCardPolicy === 'function') restoreRxCardPolicy(rxNameEl.closest('fieldset'));
            }
            handleEnter=function handleEnter(inField, ev){
                var charCode;
                if(ev && ev.which)
                    charCode=ev.which;
                else if(window.event){
                    ev=window.event;
                    charCode=ev.keyCode;
                }
                var id=inField.id.split("_")[1];
                if(charCode==13) {
                    // Directions are a textarea (#4996): plain Enter keeps its old meaning and
                    // adds no line; Shift+Enter enters a line break.
                    if (ev.shiftKey) return;
                    if (ev.preventDefault) ev.preventDefault();
                    showHideSpecInst('siAutoComplete_'+id);
                }
            }
            showHideSpecInst=function showHideSpecInst(elementId){
              var el = document.getElementById(elementId);
              if(el.style.display==='none'){
                  el.classList.remove('carlos-collapsed');
                  el.style.display='';
              }else{
                  el.classList.add('carlos-collapsed');
                  el.style.display='none';
              }
            }

            jQuery("#siInput_${rxRowId}").autocomplete({
                source: function(request, response) {
                    jQuery.ajax({
                        url: "<%= request.getContextPath() %>/carlosrx/searchSpecialInstructions",
                        type: "POST",
                        data: { query: request.term },
                        dataType: "json",
                        success: function(data) {
                            response(data.results ? data.results.slice(0, 40) : []);
                        },
                        error: function() {
                            console.error("Special Instructions autocomplete failed");
                            response([]);
                        }
                    });
                },
                minLength: 1,
                select: function(event, ui) {
                    jQuery("#siInput_${rxRowId}").val(ui.item.value).trigger("change");
                    return false;
                }
            });

            checkAllergy('${rxRowId}','<carlos:encode value="<%=rx.getAtcCode()%>" context="javaScriptBlock"/>','<carlos:encode value="<%=rx.getRegionalIdentifier()%>" context="javaScriptBlock"/>');
            checkIfInactive('${rxRowId}','<carlos:encode value='<%= rx.getRegionalIdentifier() %>' context="javaScriptBlock"/>');

            var isDiscontinuedLatest=<%=isDiscontinuedLatest%>;
            var keepStagedRx = true;
            var archR='<carlos:encode value='<%= archivedReason %>' context="javaScriptBlock"/>';
            if (isDiscontinuedLatest && archR !== "represcribed") {
                var archD='<carlos:encode value='<%= archivedDate %>' context="javaScriptBlock"/>';
                if (!confirm('This drug was discontinued' + (archD ? ' on ' + archD : '') + ' because of ' + archR
                        + ' are you sure you want to continue it?')) {
                    keepStagedRx = false;
                    // Keep the draft visible until its removal succeeds, just like the card X.
                    removePrescribingDrug(document.getElementById('set_${rxRowId}'), <%=DrugReferenceId%>);
                }
            }
            var listRxDrugSize=<%=listRxDrugs.size()%>;
            //oscarLog("listRxDrugsSize="+listRxDrugSize);
            counterRx++;
            //oscarLog("counterRx="+counterRx);
           if (keepStagedRx) {
               // A declined card must be removed before a calculation can advance its revision.
               calculateRxData('${rxRowId}', '<carlos:encode value='<%= priceQuantity %>' context="javaScriptBlock"/>', <%=carriedDirections%>);
               var focusInput = <%=customDrug%> ? document.getElementById('drugName_${rxRowId}')
                       : counterRx === listRxDrugSize ? document.getElementById('instructions_${rxRowId}') : null;
               if (focusInput) focusInput.focus();
           }
        </script>
                <%}%>
<script type="text/javascript">
counterRx=0;

</script>
<%}%>
<%-- Fail-loud staging feedback: createNewRx sets rxStageErrorKey, the bundle key of a notice, when the
     picked item could not be staged (no prescribable DrugRef product, an unexpected error, or a
     duplicate). Without this the pane rendered empty and the pick looked ignored. The notice is shown
     in the user's language. --%>
<c:if test="${not empty requestScope.rxStageErrorKey}">
    <fmt:message key="${requestScope.rxStageErrorKey}" var="rxStageMessage"/>
    <output class="rx-stage-message"
         style="display:block;color:#8a1c1c;background:#fdecec;border:1px solid #e0a3a3;padding:10px 12px;margin:8px;border-radius:4px;">
        <carlos:encode value="${rxStageMessage}"/>
    </output>
</c:if>
<%-- Autocomplete for instructions field - drawn from med history (same source as displayMedHistory).
     Rendered once after all prescription cards, to avoid re-initializing on every card.
     Controlled by AUTOCOMPLETE_RX_INSTRUCTIONS property (default: true). --%>
<% if (CarlosProperties.getInstance().isPropertyActive("AUTOCOMPLETE_RX_INSTRUCTIONS")) { %>
<script type="text/javascript">
jQuery(document).ready(function() {
    jQuery("[id^='instructions_']").autocomplete({
        source: function(request, response) {
            var randId = this.element[0].id.split("_")[1];
            jQuery.ajax({
                url: "${ctx}/carlosrx/writeScriptSuggestInstructions",
                type: "POST",
                data: "randomId=" + randId + "&term=" + encodeURIComponent(request.term),
                dataType: "json",
                success: function(data) {
                    response(jQuery.map(data.results, function(item) {
                        return { label: item, value: item };
                    }));
                },
                error: function() {
                    response([]);
                }
            });
        },
        minLength: 1,
        delay: 200,
        select: function(event, ui) {
            event.preventDefault();
            jQuery(this).val(ui.item.value);
            if (typeof RxInputValidation !== 'undefined' && typeof RxInputValidation.showDoseNotation === 'function') {
                RxInputValidation.showDoseNotation(this, 'rxDoseNotation_' + this.id.split("_")[1]);
            }
            parseIntr(this);
        },
        open: function() {
            jQuery(this).removeClass("ui-corner-all").addClass("ui-corner-top");
        },
        close: function() {
            jQuery(this).removeClass("ui-corner-top").addClass("ui-corner-all");
        }
    });
});
</script>
<% } %>
