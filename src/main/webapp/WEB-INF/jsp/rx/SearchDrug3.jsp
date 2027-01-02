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
    SearchDrug3.jsp: primary prescription workspace (Classic Rx).
    Renders from RxSearchDrugViewModel (plus shared page and rxSideMenu fragment models)
    populated by RxSearchDrugViewModelAssembler. All client behaviour lives in
    /js/rx/searchDrug.js and /js/rx/prescribeCards.js under strict scriptPolicy.

    @since 2004-02-05
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="SearchDrug.js.favoriteNameTooLong" var="msg_favoriteNameTooLong"/>
<fmt:message key="SearchDrug.js.profileLoadFailed" var="msg_profileLoadFailed"/>
<fmt:message key="SearchDrug.js.favoriteLoadFailed" var="msg_favoriteLoadFailed"/>
<fmt:message key="SearchDrug.js.drugSearchNoMatch" var="msg_drugSearchNoMatch"/>
<fmt:message key="SearchDrug.js.handlerNotRemoved" var="msg_handlerNotRemoved"/>
<fmt:message key="SearchDrug.js.confirmMedRecComplete" var="msg_confirmMedRecComplete"/>
<fmt:message key="SearchDrug.js.medRecCompleted" var="msg_medRecCompleted"/>
<fmt:message key="SearchDrug.js.confirmChangeDrugName" var="msg_confirmChangeDrugName"/>
<fmt:message key="SearchDrug.js.confirmDeletePrescriptions" var="msg_confirmDeletePrescriptions"/>
<fmt:message key="SearchDrug.js.confirmCustomNote" var="msg_confirmCustomNote"/>
<fmt:message key="SearchDrug.js.confirmCustomDrug" var="msg_confirmCustomDrug"/>
<fmt:message key="SearchDrug.js.startDateWrongFormat" var="msg_startDateWrongFormat"/>
<fmt:message key="SearchDrug.js.startDateInvalidYear" var="msg_startDateInvalidYear"/>
<fmt:message key="SearchDrug.js.startDateInvalidMonth" var="msg_startDateInvalidMonth"/>
<fmt:message key="SearchDrug.js.startDateInvalidDay" var="msg_startDateInvalidDay"/>
<fmt:message key="SearchDrug.js.startDateFuture" var="msg_startDateFuture"/>
<fmt:message key="SearchDrug.js.writtenDateWrongFormat" var="msg_writtenDateWrongFormat"/>
<fmt:message key="SearchDrug.js.writtenDateInvalidYear" var="msg_writtenDateInvalidYear"/>
<fmt:message key="SearchDrug.js.writtenDateInvalidMonth" var="msg_writtenDateInvalidMonth"/>
<fmt:message key="SearchDrug.js.writtenDateInvalidDay" var="msg_writtenDateInvalidDay"/>
<fmt:message key="SearchDrug.js.writtenDateFuture" var="msg_writtenDateFuture"/>
<fmt:message key="SearchDrug.js.pleaseAddDrugFirst" var="msg_pleaseAddDrugFirst"/>
<fmt:message key="SearchDrug.js.reviewDrugSpecifyTerm" var="msg_reviewDrugSpecifyTerm"/>
<fmt:message key="SearchDrug.js.unstagedReRxSingle" var="msg_unstagedReRxSingle"/>
<fmt:message key="SearchDrug.js.unstagedReRxMultiple" var="msg_unstagedReRxMultiple"/>
<fmt:message key="SearchDrug.js.saveWarning" var="msg_saveWarning"/>
<fmt:message key="SearchDrug.js.savePrompt" var="msg_savePrompt"/>
<fmt:message key="SearchDrug.js.saveRefused" var="msg_saveRefused"/>
<fmt:message key="SearchDrug.js.reorderStaged" var="msg_reorderStaged"/>
<fmt:message key="SearchDrug.js.sourceChanged" var="msg_sourceChanged"/>
<fmt:message key="SearchDrug.js.longTermConflict" var="msg_longTermConflict"/>
<fmt:message key="SearchDrug.js.alreadySaved" var="msg_alreadySaved"/>
<fmt:message key="SearchDrug.js.earlierVersionSaved" var="msg_earlierVersionSaved"/>
<fmt:message key="SearchDrug.js.reopenToContinue" var="msg_reopenToContinue"/>
<fmt:message key="SearchDrug.js.saveIncomplete" var="msg_saveIncomplete"/>
<fmt:message key="SearchDrug.js.saveUncertain" var="msg_saveUncertain"/>
<fmt:message key="SearchDrug.js.discontinueFailed" var="msg_discontinueFailed"/>
<fmt:message key="SearchDrug.js.staleDraft" var="msg_staleDraft"/>
<fmt:message key="SearchDrug.js.removeRefused" var="msg_removeRefused"/>
<fmt:message key="SearchDrug.js.requestRefused" var="msg_requestRefused"/>
<fmt:message key="SearchDrug.js.dispensingReviewRequired" var="msg_dispensingReviewRequired"/>
<fmt:message key="WriteScript.favoriteCourseEndDate" var="msg_favoriteCourseEndDate"/>
<fmt:message key="carlosrx.print.voidedOrder" var="msg_omittedOrder"/>
<fmt:message key="SearchDrug.js.cdsReviewRequired" var="msg_cdsReviewRequired"/>
<fmt:message key="SearchDrug.js.limitedUseLookupFailed" var="msg_limitedUseLookupFailed"/>
<fmt:message key="SearchDrug.js.costLookupFailed" var="msg_costLookupFailed"/>
<fmt:message key="SearchDrug.js.quantityUpdateFailed" var="msg_quantityUpdateFailed"/>
<fmt:message key="SearchDrug.js.deleteRefused" var="msg_deleteRefused"/>
<fmt:message key="SearchDrug.js.previewUnavailable" var="msg_previewUnavailable"/>
<fmt:message key="SearchDrug.js.dateNotOnCalendar" var="msg_dateNotOnCalendar"/>
<fmt:message key="SearchDrug.js.pickupDateInvalid" var="msg_pickupDateInvalid"/>
<fmt:message key="SearchDrug.js.pickupTimeInvalid" var="msg_pickupTimeInvalid"/>
<fmt:message key="SearchDrug.js.doseInvalid" var="msg_doseInvalid"/>
<fmt:message key="SearchDrug.js.doseRangeInvalid" var="msg_doseRangeInvalid"/>
<fmt:message key="SearchDrug.js.invalidDraft" var="msg_invalidDraft"/>
<fmt:message key="SearchDrug.js.durationInvalid" var="msg_durationInvalid"/>
<fmt:message key="SearchDrug.js.repeatsInvalid" var="msg_repeatsInvalid"/>
<fmt:message key="SearchDrug.js.editRx" var="msg_editRx"/>
<fmt:message key="SearchDrug.js.reviewTreatmentType" var="msg_reviewTreatmentType"/>
<fmt:message key="oscarRx.Prescription.changeDrugLongTermConfirm" var="msg_changeLongTermConfirm"/>
<fmt:message key="oscarRx.drugrefUnavailableContact" var="msg_drugrefUnavailableContact"/>
<fmt:message key="oscarRx.renal.unavailable" var="msg_renalUnavailable"/>
<fmt:message key="oscarRx.draftReviewRequired" var="msg_draftReviewRequired"/>
<fmt:message key="SearchDrug.checks.timeout" var="checks_timeout"/>
<fmt:message key="SearchDrug.checks.changed" var="checks_changed"/>
<fmt:message key="SearchDrug.checks.review" var="checks_review"/>
<fmt:message key="SearchDrug.checks.waiting" var="checks_waiting"/>
<fmt:message key="SearchDrug.interactions.pending" var="interaction_pending"/>
<fmt:message key="SearchDrug.interactions.off" var="interaction_off"/>
<fmt:message key="SearchDrug.interactions.medium" var="interaction_medium"/>
<fmt:message key="SearchDrug.interactions.high" var="interaction_high"/>
<fmt:message key="SearchDrug.interactions.clinic" var="interaction_clinic"/>
<fmt:message key="SearchDrug.interactions.prescriber" var="interaction_prescriber"/>
<fmt:message key="SearchDrug.interactions.patient" var="interaction_patient"/>
<fmt:message key="SearchDrug.interactions.uncheckedCurrent" var="interaction_uncheckedCurrent"/>
<fmt:message key="SearchDrug.interactions.unnamed" var="interaction_unnamed"/>
<fmt:message key="global.btnClose" var="msg_btnClose"/>
<fmt:message key="SearchDrug.msgCancel" var="msg_cancel"/>
<fmt:message key="SearchDrug.msgStageMedication" var="msg_stageMedication"/>
<fmt:message key="SearchDrug.msgStageMedications" var="msg_stageMedications"/>
<fmt:message key="SearchDrug.searchParam.exactTitle" var="msg_exactTitle"/>
<fmt:message key="SearchDrug.searchParam.anyTitle" var="msg_anyTitle"/>
<fmt:message key="SearchDrug.msgSearch" var="msg_search"/>
<fmt:message key="SearchDrug.help.Search" var="msg_helpSearch"/>
<fmt:message key="SearchDrug.msgCustomDrugRx3" var="msg_customDrugRx3"/>
<fmt:message key="SearchDrug.help.CustomDrug" var="msg_helpCustomDrug"/>
<fmt:message key="SearchDrug.msgNoteRx3" var="msg_noteRx3"/>
<fmt:message key="SearchDrug.help.CustomNote" var="msg_helpCustomNote"/>
<fmt:message key="SearchDrug.help.clearPending" var="msg_helpClearPending"/>
<fmt:message key="SearchDrug.msgResetPrescriptionRx3" var="msg_resetRx3"/>
<fmt:message key="SearchDrug.msgSaveAndPrint" var="msg_saveAndPrint"/>
<fmt:message key="SearchDrug.help.SaveAndPrint" var="msg_helpSaveAndPrint"/>
<fmt:message key="SearchDrug.msgSaveOnly" var="msg_saveOnly"/>
<fmt:message key="SearchDrug.help.Save" var="msg_helpSave"/>
<fmt:message key="SearchDrug.help.OMD" var="msg_helpOMD"/>
<fmt:message key="SearchDrug.msgShowCurrentDesc" var="msg_showCurrentDesc"/>
<fmt:message key="SearchDrug.msgShowAllDesc" var="msg_showAllDesc"/>
<fmt:message key="SearchDrug.msgActiveDesc" var="msg_activeDesc"/>
<fmt:message key="SearchDrug.msgInactiveDesc" var="msg_inactiveDesc"/>
<fmt:message key="SearchDrug.msgLongTermAcuteDesc" var="msg_longTermAcuteDesc"/>
<fmt:message key="SearchDrug.msgLongTermAcuteInactiveExternalDesc" var="msg_longTermAcuteInactiveExternalDesc"/>
<fmt:message key="provider.rxChangeProfileViewMessage" var="msg_changeProfileView"/>
<fmt:message key="SearchDrug.discontinue.cancel" var="msg_disCancel"/>
<fmt:message key="SearchDrug.discontinue.action" var="msg_disAction"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <link rel="icon" href="${carlos:forHtmlAttribute(ctx)}/images/favicon.ico"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/rx/styles.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx-profile-loader.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx-patient-context.js" defer="defer"
                       data-demographic-no="${searchDrugView.demographicNo}"
                       data-chart-context="${searchDrugView.chartContext}"/>
        <carlos:script src="/share/javascript/dhdr/dhdr-rx-links.js" defer="defer"/>
        <carlos:script src="/share/javascript/allergy-alerts.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx-interaction-warnings.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx-save-checks.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/checkDate.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx-input-validation.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlos-ajax.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx-sig-card.js" defer="defer"
                       data-rx-action-path="rx"/>
        <carlos:script src="/share/javascript/rx-card-runtime.js" defer="defer"
                       data-rx-action-path="rx"
                       data-msg-renal-unavailable="${msg_renalUnavailable}"
                       data-msg-draft-review-required="${msg_draftReviewRequired}"/>
        <carlos:script src="/share/javascript/rx-hide-cpp.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/prescribeCards.js" defer="defer"/>
        <carlos:script src="/js/rx/searchDrug.js" defer="defer"/>
        <carlos:stylesheet href="/css/rx/limitedUseCode.css"/>
        <carlos:stylesheet href="/css/rx/renalDosing.css"/>
        <carlos:script src="/js/rx/limitedUseCode.js" defer="defer"/>
        <carlos:script src="/js/rx/renalDosing.js" defer="defer"/>
        <style media="screen">
            #Layer1 {
                position: absolute;
                left: 130px;
                top: 50px;
                width: 350px;
                height: auto;
                visibility: hidden;
                z-index: 1;
                background-color: white;
                border: 2px solid grey;
                box-shadow: 0 0 10px rgba(0, 0, 0, 0.1);
            }

            .hiddenLayer {
                width: 100%;
                padding: 2px 10px 10px 10px;
                box-sizing: border-box;
            }

            .wcblayerTitle {
                width: 40%;
                padding-left: 20px;
                font-weight: bold;
                background-color: #f2f2f2;
                text-align: center;
            }

            .wcblayerContent {
                padding-left: 20px;
            }

            #statusDisplay, #drugrefHeaderMetadata:not([hidden]) {
                font-size: x-small;
                display: flex;
                flex-direction: row;
                justify-content: flex-end;
                gap: 5px;
            }

            #statusDisplay label {
                font-weight: bold;
            }
        </style>
        <style media="print">
            noprint {
                display: none;
            }

            justforprint {
                float: left;
            }
        </style>
        <title>Rx-<carlos:encode value="${searchDrugView.patientSurname}" context="html"/></title>
    </head>
    <body class="yui-skin-sam">
    <div id="rxSearchDrugConfig" hidden="hidden"
         data-config="${carlos:forHtmlAttribute(searchDrugView.configJson)}"
         data-msg-favorite-name-too-long="${carlos:forHtmlAttribute(msg_favoriteNameTooLong)}"
         data-msg-profile-load-failed="${carlos:forHtmlAttribute(msg_profileLoadFailed)}"
         data-msg-favorite-load-failed="${carlos:forHtmlAttribute(msg_favoriteLoadFailed)}"
         data-msg-drug-search-no-match="${carlos:forHtmlAttribute(msg_drugSearchNoMatch)}"
         data-msg-handler-not-removed="${carlos:forHtmlAttribute(msg_handlerNotRemoved)}"
         data-msg-confirm-med-rec-complete="${carlos:forHtmlAttribute(msg_confirmMedRecComplete)}"
         data-msg-med-rec-completed="${carlos:forHtmlAttribute(msg_medRecCompleted)}"
         data-msg-confirm-change-drug-name="${carlos:forHtmlAttribute(msg_confirmChangeDrugName)}"
         data-msg-confirm-delete-prescriptions="${carlos:forHtmlAttribute(msg_confirmDeletePrescriptions)}"
         data-msg-confirm-custom-note="${carlos:forHtmlAttribute(msg_confirmCustomNote)}"
         data-msg-confirm-custom-drug="${carlos:forHtmlAttribute(msg_confirmCustomDrug)}"
         data-msg-start-date-wrong-format="${carlos:forHtmlAttribute(msg_startDateWrongFormat)}"
         data-msg-start-date-invalid-year="${carlos:forHtmlAttribute(msg_startDateInvalidYear)}"
         data-msg-start-date-invalid-month="${carlos:forHtmlAttribute(msg_startDateInvalidMonth)}"
         data-msg-start-date-invalid-day="${carlos:forHtmlAttribute(msg_startDateInvalidDay)}"
         data-msg-start-date-future="${carlos:forHtmlAttribute(msg_startDateFuture)}"
         data-msg-written-date-wrong-format="${carlos:forHtmlAttribute(msg_writtenDateWrongFormat)}"
         data-msg-written-date-invalid-year="${carlos:forHtmlAttribute(msg_writtenDateInvalidYear)}"
         data-msg-written-date-invalid-month="${carlos:forHtmlAttribute(msg_writtenDateInvalidMonth)}"
         data-msg-written-date-invalid-day="${carlos:forHtmlAttribute(msg_writtenDateInvalidDay)}"
         data-msg-written-date-future="${carlos:forHtmlAttribute(msg_writtenDateFuture)}"
         data-msg-please-add-drug-first="${carlos:forHtmlAttribute(msg_pleaseAddDrugFirst)}"
         data-msg-review-drug-specify-term="${carlos:forHtmlAttribute(msg_reviewDrugSpecifyTerm)}"
         data-msg-unstaged-re-rx-single="${carlos:forHtmlAttribute(msg_unstagedReRxSingle)}"
         data-msg-unstaged-re-rx-multiple="${carlos:forHtmlAttribute(msg_unstagedReRxMultiple)}"
         data-msg-save-warning="${carlos:forHtmlAttribute(msg_saveWarning)}"
         data-msg-save-prompt="${carlos:forHtmlAttribute(msg_savePrompt)}"
         data-msg-save-refused="${carlos:forHtmlAttribute(msg_saveRefused)}"
         data-msg-reorder-staged="${carlos:forHtmlAttribute(msg_reorderStaged)}"
         data-msg-source-changed="${carlos:forHtmlAttribute(msg_sourceChanged)}"
         data-msg-long-term-conflict="${carlos:forHtmlAttribute(msg_longTermConflict)}"
         data-msg-already-saved="${carlos:forHtmlAttribute(msg_alreadySaved)}"
         data-msg-earlier-version-saved="${carlos:forHtmlAttribute(msg_earlierVersionSaved)}"
         data-msg-reopen-to-continue="${carlos:forHtmlAttribute(msg_reopenToContinue)}"
         data-msg-save-incomplete="${carlos:forHtmlAttribute(msg_saveIncomplete)}"
         data-msg-save-uncertain="${carlos:forHtmlAttribute(msg_saveUncertain)}"
         data-msg-discontinue-failed="${carlos:forHtmlAttribute(msg_discontinueFailed)}"
         data-msg-stale-draft="${carlos:forHtmlAttribute(msg_staleDraft)}"
         data-msg-remove-refused="${carlos:forHtmlAttribute(msg_removeRefused)}"
         data-msg-request-refused="${carlos:forHtmlAttribute(msg_requestRefused)}"
         data-msg-dispensing-review-required="${carlos:forHtmlAttribute(msg_dispensingReviewRequired)}"
         data-msg-favorite-course-end-date="${carlos:forHtmlAttribute(msg_favoriteCourseEndDate)}"
         data-msg-omitted-order="${carlos:forHtmlAttribute(msg_omittedOrder)}"
         data-msg-cds-review-required="${carlos:forHtmlAttribute(msg_cdsReviewRequired)}"
         data-msg-limited-use-lookup-failed="${carlos:forHtmlAttribute(msg_limitedUseLookupFailed)}"
         data-msg-cost-lookup-failed="${carlos:forHtmlAttribute(msg_costLookupFailed)}"
         data-msg-quantity-update-failed="${carlos:forHtmlAttribute(msg_quantityUpdateFailed)}"
         data-msg-delete-refused="${carlos:forHtmlAttribute(msg_deleteRefused)}"
         data-msg-preview-unavailable="${carlos:forHtmlAttribute(msg_previewUnavailable)}"
         data-msg-date-not-on-calendar="${carlos:forHtmlAttribute(msg_dateNotOnCalendar)}"
         data-msg-pickup-date-invalid="${carlos:forHtmlAttribute(msg_pickupDateInvalid)}"
         data-msg-pickup-time-invalid="${carlos:forHtmlAttribute(msg_pickupTimeInvalid)}"
         data-msg-dose-invalid="${carlos:forHtmlAttribute(msg_doseInvalid)}"
         data-msg-dose-range-invalid="${carlos:forHtmlAttribute(msg_doseRangeInvalid)}"
         data-msg-invalid-draft="${carlos:forHtmlAttribute(msg_invalidDraft)}"
         data-msg-duration-invalid="${carlos:forHtmlAttribute(msg_durationInvalid)}"
         data-msg-repeats-invalid="${carlos:forHtmlAttribute(msg_repeatsInvalid)}"
         data-msg-edit-rx="${carlos:forHtmlAttribute(msg_editRx)}"
         data-msg-review-treatment-type="${carlos:forHtmlAttribute(msg_reviewTreatmentType)}"
         data-msg-change-long-term-confirm="${carlos:forHtmlAttribute(msg_changeLongTermConfirm)}"
         data-msg-drugref-unavailable-contact="${carlos:forHtmlAttribute(msg_drugrefUnavailableContact)}"></div>

    <div id="searchDrug3Wrapper">
        <c:if test="${not empty searchDrugView.flashMessagesHtml}">
            <c:out value="${searchDrugView.flashMessagesHtml}" escapeXml="false"/>
        </c:if>
        <table id="AutoNumber1">
            <%@ include file="TopLinks2.jspf" %>
            <tr>
                <td height="100%"><%@ include file="SideLinksEditFavorites2.jsp" %></td>
                <td style="padding-right:15px;">
                    <div class="floatingWindow" id="reRxConfirmBox">
                        <p style="margin-bottom: 12px; font-size: 11px; text-align: end">
                            <fmt:message key="SearchDrug.msgReRxConfirmPrefix"/> <span style="font-weight: bold" id="selectedCount">0</span> <fmt:message key="SearchDrug.msgReRxConfirmSuffix"/>
                        </p>
                        <div style="display: flex; gap: 10px; justify-content: flex-end;">
                            <input type="button" name="cancel" class="ControlPushButton" value="${carlos:forHtmlAttribute(msg_cancel)}"
                                   data-on-click="rx-search.cancel-rerx" title="${carlos:forHtmlAttribute(msg_cancel)}">
                            <input type="button" name="stage" class="ControlPushButton" value="${carlos:forHtmlAttribute(msg_stageMedication)}"
                                   data-on-click="rx-search.stage-rerx" title="${carlos:forHtmlAttribute(msg_stageMedications)}">
                        </div>
                    </div>

                    <table style="border-collapse: collapse">
                        <tr id="medicationManagementRow">
                            <td>
                                <c:if test="${searchDrugView.hasRxWriteAccess}">
                                    <form action="${carlos:forHtmlAttribute(ctx)}/rx/searchDrug" data-on-submit="rx-search.drug-form"
                                          style="display: inline; margin-bottom:0;" id="drugForm" name="drugForm" method="post">
                                        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(searchDrugView.demographicNo)}"/>
                                        <table>
                                            <tr id="prescriptionStageRow">
                                                <td colspan="2">
                                                    <div id="rxRecoveryNotice" class="alert alert-warning" role="alert" style="display:none">
                                                        <button type="button" class="btn-close float-end" aria-label="${carlos:forHtmlAttribute(msg_btnClose)}" data-on-click="rx-search.close-recovery"></button>
                                                        <p id="rxRecoveryMessage" style="margin-bottom:.5rem;"></p>
                                                        <button type="button" id="rxRecoveryOpenSaved" class="btn btn-secondary btn-sm" style="display:none"><fmt:message key="SearchDrug.recovery.btnOpenSaved"/></button>
                                                        <button type="button" id="rxRecoveryReopen" class="btn btn-primary btn-sm" data-on-click="rx-search.reopen"><fmt:message key="SearchDrug.recovery.btnReopen"/></button>
                                                    </div>

                                                    <div id="prescriptionStageSet" style="display:none">
                                                        <output id="rxSaveStatus" hidden="hidden" aria-live="polite" class="fw-bold text-dark"
                                                                data-waiting="${carlos:forHtmlAttribute(checks_waiting)}"
                                                                data-review="${carlos:forHtmlAttribute(checks_review)}"
                                                                data-changed="${carlos:forHtmlAttribute(checks_changed)}"
                                                                data-timeout="${carlos:forHtmlAttribute(checks_timeout)}"></output>
                                                        <output id="interactingDrugErrorMsg" style="display:none;color:#856404;font-weight:bold;"
                                                                data-pending="${carlos:forHtmlAttribute(interaction_pending)}"
                                                                data-off="${carlos:forHtmlAttribute(interaction_off)}"
                                                                data-medium="${carlos:forHtmlAttribute(interaction_medium)}"
                                                                data-high="${carlos:forHtmlAttribute(interaction_high)}"
                                                                data-clinic="${carlos:forHtmlAttribute(interaction_clinic)}"
                                                                data-prescriber="${carlos:forHtmlAttribute(interaction_prescriber)}"
                                                                data-patient="${carlos:forHtmlAttribute(interaction_patient)}"
                                                                data-unchecked-current="${carlos:forHtmlAttribute(interaction_uncheckedCurrent)}"
                                                                data-unnamed="${carlos:forHtmlAttribute(interaction_unnamed)}"></output>
                                                        <div id="rxText"></div>
                                                    </div>
                                                    <input type="hidden" id="rxPharmacyId" name="rxPharmacyId" value=""/>
                                                </td>
                                            </tr>
                                            <tr id="searchPrescriptionRow">
                                                <td>
                                                    <div id="searchDrugSet">
                                                        <div id="searchDrugAutocompleteSet" style="display: flex; align-items: center; gap: 8px; margin-bottom: 8px;">
                                                            <label for="searchString" style="white-space: nowrap; margin: 0;"><fmt:message key="SearchDrug.drugSearchTextBox"/></label>
                                                            <input type="text" class="ui-widget-content" id="searchString" name="searchString" autocomplete="off" style="border: 1px solid #000;">
                                                            <div id="autocomplete_choices"></div>
                                                        </div>
                                                        <div id="advanceSearchParameters">
                                                            <fieldset id="drugCategorySet">
                                                                <input type="radio" id="allCategories" name="drugCategory" value="searchAllCategories" class="trigger" checked="checked"/>
                                                                <label for="allCategories"><fmt:message key="SearchDrug.drugCategory.all"/></label>
                                                                <input type="radio" id="brandName" name="drugCategory" value="searchBrandName" class="trigger" disabled="disabled"/>
                                                                <label for="brandName"><fmt:message key="SearchDrug.drugCategory.brand"/></label>
                                                                <input type="radio" id="genericName" name="drugCategory" value="searchGenericName" class="trigger" disabled="disabled"/>
                                                                <label for="genericName"><fmt:message key="SearchDrug.drugCategory.ingredient"/></label>
                                                                <input type="radio" id="naturalRemedy" name="drugCategory" disabled="disabled" value="searchNaturalRemedy" class="trigger"/>
                                                                <label for="naturalRemedy"><fmt:message key="SearchDrug.drugCategory.natural"/></label>
                                                            </fieldset>
                                                            <fieldset id="searchParamSet">
                                                                <input type="radio" id="wildCardRight" name="wildcard" value="true"/>
                                                                <label title="${carlos:forHtmlAttribute(msg_exactTitle)}" for="wildCardRight"><fmt:message key="SearchDrug.searchParam.exact"/></label>
                                                                <input type="radio" id="wildCardBoth" name="wildcard" value="false" checked="checked"/>
                                                                <label title="${carlos:forHtmlAttribute(msg_anyTitle)}" for="wildCardBoth"><fmt:message key="SearchDrug.searchParam.any"/></label>
                                                            </fieldset>
                                                        </div>
                                                    </div>
                                                    <span id="indicator1" style="display: none"></span>
                                                </td>
                                                <td>
                                                    <div id="searchDrugsButtonSet">
                                                        <input type="button" name="search" class="btn btn-secondary btn-sm" value="${carlos:forHtmlAttribute(msg_search)}" data-on-click="rx-search.popup-search" title="${carlos:forHtmlAttribute(msg_helpSearch)}">
                                                        <input id="customDrug" type="button" class="btn btn-secondary btn-sm" data-on-click="rx-search.custom-drug" value="${carlos:forHtmlAttribute(msg_customDrugRx3)}" title="${carlos:forHtmlAttribute(msg_helpCustomDrug)}"/>
                                                        <input id="customNote" type="button" class="btn btn-secondary btn-sm" data-on-click="rx-search.custom-note" value="${carlos:forHtmlAttribute(msg_noteRx3)}" title="${carlos:forHtmlAttribute(msg_helpCustomNote)}"/>
                                                        <input id="reset" type="button" class="btn btn-secondary btn-sm" title="${carlos:forHtmlAttribute(msg_helpClearPending)}" data-on-click="rx-search.reset-stash" value="${carlos:forHtmlAttribute(msg_resetRx3)}"/>
                                                        <c:if test="${searchDrugView.showOntarioMdLink}">
                                                            <a href="#" data-on-click="rx-search.omd-lookup" title="${carlos:forHtmlAttribute(msg_helpOMD)}"><fmt:message key="SearchDrug.msgOMDLookup"/></a>
                                                        </c:if>
                                                        <c:if test="${searchDrugView.hasRxPrintAccess}">
                                                            <input id="saveButton" type="button" class="btn btn-primary btn-sm"
                                                                   data-on-pointerdown="rx-search.keep-qty-focus"
                                                                   data-on-click="rx-search.save-and-print"
                                                                   value="${carlos:forHtmlAttribute(msg_saveAndPrint)}" title="${carlos:forHtmlAttribute(msg_helpSaveAndPrint)}"/>
                                                        </c:if>
                                                        <input id="saveOnlyButton" type="button" class="btn btn-secondary btn-sm"
                                                               data-on-pointerdown="rx-search.keep-qty-focus"
                                                               data-on-click="rx-search.save-only"
                                                               value="${carlos:forHtmlAttribute(msg_saveOnly)}" title="${carlos:forHtmlAttribute(msg_helpSave)}"/>
                                                    </div>
                                                </td>
                                            </tr>
                                        </table>
                                    </form>
                                    <div id="previewForm" style="display:none;"></div>
                                </c:if>
                            </td>
                        </tr>
                        <tr id="patientDrugListRow">
                            <td>
                                <table>
                                    <tr>
                                        <td>
                                            <div class="DivContentSectionHead">
                                                <fmt:message key="SearchDrug.section2Title"/>
                                                &nbsp;
                                                <a href="#" data-on-click="rx-search.print-profile"><fmt:message key="SearchDrug.Print"/></a>
                                                &nbsp;
                                                <c:if test="${searchDrugView.hasRxWriteAccess}">
                                                    <a href="#" data-on-click="rx-search.toggle-reprints"><fmt:message key="SearchDrug.Reprint"/></a>
                                                    &nbsp;
                                                    <a href="#" id="cmdRePrescribe" data-on-click="rx-search.represcribe-lt" style="width: 200px"><fmt:message key="SearchDrug.msgReprescribeLongTermMed"/></a>
                                                    &nbsp;
                                                </c:if>
                                                <a href="#" data-on-click="rx-search.timeline-profile"><fmt:message key="SearchDrug.timelineDrugProfile"/></a>
                                                <oscar:oscarPropertiesCheck property="billregion" value="ON"><span id="dhdrRxLinks" hidden="hidden"></span></oscar:oscarPropertiesCheck>
                                                &nbsp;&nbsp;&nbsp;
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="height: 150px; overflow: auto; border: thin solid #DCDCDC; display: none;" id="reprint">
                                            <c:forEach var="group" items="${searchDrugView.reprintGroups}">
                                                <c:set var="scriptEnteredDate" value="${group.enteredDate}" scope="page"/>
                                                <div class="reprintRxItem">
                                                    <div class="reprintRxItemHeading">
                                                        <div>
                                                            <%@ include file="/WEB-INF/jspf/rx-script-entered-date.jspf" %>
                                                        </div>
                                                        <div>
                                                            <a href="#" data-script-no="${carlos:forHtmlAttribute(group.scriptNo)}" data-on-click="rx-search.previous-prints">
                                                                <carlos:encode value="${group.numPrints}" context="html"/>&nbsp;Print(s)
                                                            </a>
                                                        </div>
                                                    </div>
                                                    <c:forEach var="item" items="${group.items}">
                                                        <div style="text-indent: 5px">
                                                            <a href="#" data-script-no="${carlos:forHtmlAttribute(group.scriptNo)}" data-on-click="rx-search.reprint-script">
                                                                <carlos:encode value="${item}" context="html"/>
                                                            </a>
                                                        </div>
                                                    </c:forEach>
                                                </div>
                                            </c:forEach>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table>
                                                <tr>
                                                    <td>
                                                        <table class="legend">
                                                            <tr>
                                                                <td style="text-align: left; width:100px;">
                                                                    <a href="#" title="${carlos:forHtmlAttribute(msg_changeProfileView)}"
                                                                       data-on-click="rx-search.change-view" style="color:red;text-decoration:none">
                                                                        <fmt:message key="provider.rxChangeProfileView"/>
                                                                    </a>
                                                                </td>
                                                                <td>
                                                                    <table class="legend_items" style="float: left;">
                                                                        <tr>
                                                                            <c:if test="${searchDrugView.showCurrent}">
                                                                                <td>
                                                                                    <a href="#" data-view="current" data-on-click="rx-search.select-view"
                                                                                       id="selected_default" style="color:#000000; text-decoration: none;"
                                                                                       title="${carlos:forHtmlAttribute(msg_showCurrentDesc)}">
                                                                                        <fmt:message key="SearchDrug.msgShowCurrent"/>
                                                                                    </a>
                                                                                </td>
                                                                            </c:if>
                                                                            <c:if test="${searchDrugView.showAll}">
                                                                                <td>
                                                                                    <a href="#" data-view="all" data-on-click="rx-search.select-view"
                                                                                       title="${carlos:forHtmlAttribute(msg_showAllDesc)}">
                                                                                        <fmt:message key="SearchDrug.msgShowAll"/>
                                                                                    </a>
                                                                                </td>
                                                                            </c:if>
                                                                            <c:if test="${searchDrugView.active}">
                                                                                <td>
                                                                                    <a href="#" data-view="active" data-on-click="rx-search.select-view"
                                                                                       title="${carlos:forHtmlAttribute(msg_activeDesc)}">
                                                                                        <fmt:message key="SearchDrug.msgActive"/>
                                                                                    </a>
                                                                                </td>
                                                                            </c:if>
                                                                            <c:if test="${searchDrugView.inactive}">
                                                                                <td>
                                                                                    <a href="#" data-view="inactive" data-on-click="rx-search.select-view"
                                                                                       title="${carlos:forHtmlAttribute(msg_inactiveDesc)}">
                                                                                        <fmt:message key="SearchDrug.msgInactive"/>
                                                                                    </a>
                                                                                </td>
                                                                            </c:if>
                                                                            <c:if test="${not searchDrugView.hideProfileLegend}">
                                                                                <c:if test="${searchDrugView.longTermAcute}">
                                                                                    <td>
                                                                                        <a href="#" data-view="longTermAcute" data-on-click="rx-search.select-view"
                                                                                           title="${carlos:forHtmlAttribute(msg_longTermAcuteDesc)}">
                                                                                            <fmt:message key="SearchDrug.msgLongTermAcute"/>
                                                                                        </a>
                                                                                    </td>
                                                                                </c:if>
                                                                                <c:if test="${searchDrugView.longTermAcuteInactiveExternal}">
                                                                                    <td>
                                                                                        <a href="#" data-view="combined" data-on-click="rx-search.select-view"
                                                                                           title="${carlos:forHtmlAttribute(msg_longTermAcuteInactiveExternalDesc)}">
                                                                                            <fmt:message key="SearchDrug.msgLongTermAcuteInactiveExternal"/>
                                                                                        </a>
                                                                                    </td>
                                                                                </c:if>
                                                                            </c:if>
                                                                        </tr>
                                                                    </table>
                                                                </td>
                                                            </tr>
                                                        </table>
                                                        <div id="drugProfile"></div>
                                                        <div id="themeLegend">
                                                            <a href="#" class="currentDrug"><fmt:message key="SearchDrug.legend.currentDrug"/></a> |
                                                            <c:if test="${not searchDrugView.hideDeleteDrug}">
                                                                <a href="#" class="archivedDrug"><fmt:message key="SearchDrug.legend.archivedDrug"/></a> |
                                                            </c:if>
                                                            <a href="#" class="expireInReference"><fmt:message key="SearchDrug.legend.expireInReference"/></a> |
                                                            <a href="#" class="expiredDrug"><fmt:message key="SearchDrug.legend.expiredDrug"/></a> |
                                                            <a href="#" class="longTermMed"><fmt:message key="SearchDrug.legend.longTermMed"/></a> |
                                                            <a href="#" class="discontinued"><fmt:message key="SearchDrug.legend.discontinued"/></a> |
                                                            <a href="#" class="external"><fmt:message key="SearchDrug.legend.external"/></a>
                                                        </div>
                                                        <br/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                                <table>
                                    <tr>
                                        <td>
                                            <div class="DivContentSectionHead"><fmt:message key="SearchDrug.otherMedications"/></div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table class="sortable" id="OMedsTabls" style="width: 50%; border: 0;">
                                                <tr>
                                                    <th style="text-align: left;"><fmt:message key="SearchDrug.OMeds.dateEntered"/></th>
                                                    <th style="text-align: left;"><fmt:message key="SearchDrug.OMeds.medication"/></th>
                                                </tr>
                                                <c:forEach var="note" items="${searchDrugView.otherMedNotes}">
                                                    <tr>
                                                        <td><carlos:encode value="${note.dateFormatted}" context="html"/></td>
                                                        <td><carlos:encode value="${note.noteText}" context="html"/></td>
                                                    </tr>
                                                </c:forEach>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </div>

    <div id="dragifm" style="top:0px;left:0px;"></div>
    <div id="discontinueUI" style="display:none" role="dialog" aria-labelledby="discontinueHeading">
        <h3 id="discontinueHeading"><fmt:message key="SearchDrug.discontinue.heading"/> <span id="disDrug"></span></h3>
        <input type="hidden" name="disDrugId" id="disDrugId"/>
        <label for="disReason"><fmt:message key="oscarRx.discontinuedReason.msgReason"/>
            <span id="disReasonRequired" role="alert" class="text-danger ms-2" hidden="hidden"><fmt:message key="SearchDrug.discontinue.reasonRequired"/></span>
        </label>
        <select name="disReason" id="disReason" required="required" data-on-change="rx-search.discontinue-reason">
            <option value=""><fmt:message key="SearchDrug.discontinue.chooseReason"/></option>
            <option value="adverseReaction"><fmt:message key="oscarRx.discontinuedReason.AdverseReaction"/></option>
            <option value="allergy"><fmt:message key="oscarRx.discontinuedReason.Allergy"/></option>
            <option value="cost"><fmt:message key="oscarRx.discontinuedReason.Cost"/></option>
            <option value="discontinuedByAnotherPhysician"><fmt:message key="oscarRx.discontinuedReason.DiscontinuedByAnotherPhysician"/></option>
            <option value="doseChange"><fmt:message key="oscarRx.discontinuedReason.DoseChange"/></option>
            <option value="drugInteraction"><fmt:message key="oscarRx.discontinuedReason.DrugInteraction"/></option>
            <option value="increasedRiskBenefitRatio"><fmt:message key="oscarRx.discontinuedReason.IncreasedRiskBenefitRatio"/></option>
            <option value="ineffectiveTreatment"><fmt:message key="oscarRx.discontinuedReason.IneffectiveTreatment"/></option>
            <option value="newScientificEvidence"><fmt:message key="oscarRx.discontinuedReason.NewScientificEvidence"/></option>
            <option value="noLongerNecessary"><fmt:message key="oscarRx.discontinuedReason.NoLongerNecessary"/></option>
            <option value="enteredInError"><fmt:message key="oscarRx.discontinuedReason.EnteredInError"/></option>
            <option value="patientRequest"><fmt:message key="oscarRx.discontinuedReason.PatientRequest"/></option>
            <option value="prescribingError"><fmt:message key="oscarRx.discontinuedReason.PrescribingError"/></option>
            <option value="simplifyingTreatment"><fmt:message key="oscarRx.discontinuedReason.SimplifyingTreatment"/></option>
            <option value="unknown"><fmt:message key="oscarRx.discontinuedReason.Unknown"/></option>
            <option value="other"><fmt:message key="oscarRx.discontinuedReason.Other"/></option>
        </select>
        <label for="disComment"><fmt:message key="oscarRx.discontinuedReason.msgComment"/></label>
        <textarea id="disComment" rows="3" cols="45"></textarea>
        <p id="discontinueChanged" role="alert" hidden="hidden"><fmt:message key="SearchDrug.discontinue.changed"/></p>
        <input type="button" data-on-click="rx-search.discontinue-cancel" value="${carlos:forHtmlAttribute(msg_disCancel)}"/>
        <input type="button" data-on-click="rx-search.discontinue-confirm" value="${carlos:forHtmlAttribute(msg_disAction)}"/>
    </div>

    <c:if test="${searchDrugView.hasPharmacies}">
        <div id="Layer1">
            <table class="hiddenLayer">
                <tr>
                    <td>&nbsp;</td>
                    <td style="text-align: right;">
                        <a href="#" data-on-click="rx-search.hide-layer" style="text-decoration: none;">
                            <img src="${carlos:forHtmlAttribute(ctx)}/images/close.png" style="border: 0;" alt="${carlos:forHtmlAttribute(msg_btnClose)}"/>
                        </a>
                    </td>
                </tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgName"/></td><td class="wcblayerContent" id="pharmacyName"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgAddress"/></td><td class="wcblayerContent" id="pharmacyAddress"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgCity"/></td><td class="wcblayerContent" id="pharmacyCity"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgProvince"/></td><td class="wcblayerContent" id="pharmacyProvince"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgPostalCode"/></td><td class="wcblayerContent" id="pharmacyPostalCode"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgPhone1"/></td><td class="wcblayerContent" id="pharmacyPhone1"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgPhone2"/></td><td class="wcblayerContent" id="pharmacyPhone2"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgFax"/></td><td class="wcblayerContent" id="pharmacyFax"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgEmail"/></td><td class="wcblayerContent" id="pharmacyEmail"></td></tr>
                <tr><td class="wcblayerTitle"><fmt:message key="SearchDrug.pharmacy.msgNotes"/></td><td class="wcblayerContent" id="pharmacyNotes"></td></tr>
            </table>
        </div>
    </c:if>

    <div class="modal fade" id="carlosModal" tabindex="-1" aria-labelledby="carlosModalLabel" aria-hidden="true">
        <div class="modal-dialog modal-lg">
            <div class="modal-content">
                <div class="modal-header">
                    <h5 class="modal-title" id="carlosModalLabel">Prescription</h5>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body" id="carlosModalBody"></div>
                <div class="modal-footer">
                    <button type="button" id="carlosModalCloseBtn" class="btn btn-sm btn-secondary" data-bs-dismiss="modal">Close</button>
                </div>
            </div>
        </div>
    </div>
    </body>
</html>
