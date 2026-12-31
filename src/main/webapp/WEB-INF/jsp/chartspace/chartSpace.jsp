<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    SPDX-License-Identifier: AGPL-3.0-or-later

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

--%>
<%--
  ChartSpace page shell (#4349, PR1).

  Purpose: static frame for the ChartSpace chart view. Each box is loaded and rendered
           client-side by js/chartspace/*; box sizes are the --cs-* variables in chartspace.css.
  The csPage request attribute is a ChartSpaceViewModel. Its chart and sample
  are mutually exclusive. The same layout settings drive both pages. Live patient
  data stays in this window and each clinical box loads independently.
  @since 2026-10-09
--%>
<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="chartspace.chartSpace.title" var="csTitle"/>
<fmt:message key="chartspace.template.title" var="csTemplateTitle"/>
<fmt:message key="chartspace.layout.temporary" var="csLayoutTemporary"/>
<fmt:message key="chartspace.layout.unavailable" var="csUnavailable"/>
<fmt:message key="chartspace.layout.reloadNotice" var="csLayoutReloadNotice"/>
<fmt:message key="chartspace.layout.editorFailed" var="csLayoutEditorFailed"/>
<fmt:message key="chartspace.layout.reload" var="csLayoutReload"/>
<fmt:message key="chartspace.template.banner" var="csTemplateBanner"/>
<fmt:message key="chartspace.template.sample" var="csTemplateSampleLabel"/>
<fmt:message key="chartspace.template.notes" var="csTemplateNotes"/>
<fmt:message key="chartspace.chartSpace.sectionTop" var="csSectionTop"/>
<fmt:message key="chartspace.chartSpace.sectionLeft" var="csSectionLeft"/>
<fmt:message key="chartspace.chartSpace.sectionRight" var="csSectionRight"/>
<fmt:message key="chartspace.chartSpace.sectionHidden" var="csSectionHidden"/>
<fmt:message key="chartspace.chartSpace.btnHidden" var="csBtnHidden"/>
<fmt:message key="chartspace.chartSpace.msgHiddenHasData" var="csMsgHiddenHasData"/>
<fmt:message key="global.btnAdd" var="csAdd"/>
<fmt:message key="chartspace.chartSpace.btnClose" var="csBtnClose"/>
<fmt:message key="chartspace.chartSpace.linkLegacyEchart" var="csLinkLegacyEchart"/>
<fmt:message key="chartspace.chartSpace.titleAllergies" var="csTitleAllergies"/>
<fmt:message key="chartspace.chartSpace.titleMedications" var="csTitleMedications"/>
<fmt:message key="chartspace.chartSpace.medLongTerm" var="csMedLongTerm"/>
<fmt:message key="chartspace.chartSpace.medExpiringSoon" var="csMedExpiringSoon"/>
<fmt:message key="chartspace.chartSpace.medExpired" var="csMedExpired"/>
<fmt:message key="chartspace.chartSpace.medDiscontinued" var="csMedDiscontinued"/>
<fmt:message key="chartspace.chartSpace.medExternal" var="csMedExternal"/>
<fmt:message key="chartspace.chartSpace.titlePreventions" var="csTitlePreventions"/>
<fmt:message key="chartspace.chartSpace.prevDue" var="csPrevDue"/>
<fmt:message key="prevention.cvc.catalogueUncertain" var="csPrevCatalogueReview"/>
<fmt:message key="prevention.statusUnknown" var="csPrevStatusUnknown"/>
<fmt:message key="chartspace.chartSpace.prevTimingReview" var="csPrevTimingReview"/>
<fmt:message key="chartspace.chartSpace.prevUpToDate" var="csPrevUpToDate"/>
<fmt:message key="chartspace.chartSpace.prevDeclined" var="csPrevDeclined"/>
<fmt:message key="chartspace.chartSpace.prevIneligible" var="csPrevIneligible"/>
<fmt:message key="chartspace.chartSpace.prevPending" var="csPrevPending"/>
<fmt:message key="chartspace.chartSpace.prevNotDocumented" var="csPrevNotDocumented"/>
<fmt:message key="chartspace.chartSpace.titleDocuments" var="csTitleDocuments"/>
<fmt:message key="chartspace.chartSpace.titleLabs" var="csTitleLabs"/>
<fmt:message key="chartspace.chartSpace.titleTicklers" var="csTitleTicklers"/>
<fmt:message key="chartspace.chartSpace.titleMeasurements" var="csTitleMeasurements"/>
<fmt:message key="chartspace.chartSpace.titleConsultations" var="csTitleConsultations"/>
<fmt:message key="chartspace.chartSpace.titleEconsults" var="csTitleEconsults"/>
<fmt:message key="chartspace.chartSpace.titleForms" var="csTitleForms"/>
<fmt:message key="chartspace.chartSpace.titleEForms" var="csTitleEForms"/>
<fmt:message key="chartspace.chartSpace.titleSocialHistory" var="csTitleSocialHistory"/>
<fmt:message key="chartspace.chartSpace.titleMedicalHistory" var="csTitleMedicalHistory"/>
<fmt:message key="chartspace.chartSpace.titleConcerns" var="csTitleConcerns"/>
<fmt:message key="chartspace.chartSpace.titleReminders" var="csTitleReminders"/>
<fmt:message key="chartspace.chartSpace.titleFamilyHistory" var="csTitleFamilyHistory"/>
<fmt:message key="chartspace.chartSpace.titleOtherMeds" var="csTitleOtherMeds"/>
<fmt:message key="chartspace.chartSpace.titleRiskFactors" var="csTitleRiskFactors"/>
<fmt:message key="chartspace.chartSpace.titleFamilyDoctor" var="csTitleFamilyDoctor"/>
<fmt:message key="chartspace.chartSpace.titleMessenger" var="csTitleMessenger"/>
<fmt:message key="chartspace.chartSpace.titleHrm" var="csTitleHrm"/>
<fmt:message key="chartspace.chartSpace.titleDiseaseRegistry" var="csTitleDiseaseRegistry"/>
<fmt:message key="chartspace.chartSpace.titleUnresolvedIssues" var="csTitleUnresolvedIssues"/>
<fmt:message key="chartspace.chartSpace.titleResolvedIssues" var="csTitleResolvedIssues"/>
<fmt:message key="chartspace.chartSpace.titleDsAlerts" var="csTitleDsAlerts"/>
<fmt:message key="chartspace.chartSpace.titleCareTeam" var="csTitleCareTeam"/>
<fmt:message key="chartspace.chartSpace.flagAbnormal" var="csFlagAbnormal"/>
<fmt:message key="chartspace.chartSpace.flagUrgent" var="csFlagUrgent"/>
<fmt:message key="chartspace.chartSpace.flagUnread" var="csFlagUnread"/>
<fmt:message key="chartspace.chartSpace.flagOverdue" var="csFlagOverdue"/>
<fmt:message key="chartspace.chartSpace.flagHighPriority" var="csFlagHighPriority"/>
<fmt:message key="chartspace.chartSpace.flagNoReport" var="csFlagNoReport"/>
<fmt:message key="form.engine.history.reportUnknown" var="csFlagReportUnknown"/>
<fmt:message key="chartspace.chartSpace.flagUnavailable" var="csFlagUnavailable"/>
<fmt:message key="chartspace.detail.service" var="csDetail_service"/>
<fmt:message key="chartspace.detail.consultant" var="csDetail_consultant"/>
<fmt:message key="chartspace.detail.consultStatus" var="csDetail_consultStatus"/>
<fmt:message key="chartspace.detail.urgency" var="csDetail_urgency"/>
<fmt:message key="chartspace.detail.appointment" var="csDetail_appointment"/>
<fmt:message key="chartspace.detail.form" var="csDetail_form"/>
<fmt:message key="chartspace.detail.subject" var="csDetail_subject"/>
<fmt:message key="chartspace.detail.discipline" var="csDetail_discipline"/>
<fmt:message key="chartspace.detail.orderedBy" var="csDetail_orderedBy"/>
<fmt:message key="chartspace.detail.type" var="csDetail_type"/>
<fmt:message key="chartspace.detail.source" var="csDetail_source"/>
<fmt:message key="chartspace.detail.priority" var="csDetail_priority"/>
<fmt:message key="chartspace.detail.assignedTo" var="csDetail_assignedTo"/>
<fmt:message key="chartspace.detail.createdBy" var="csDetail_createdBy"/>
<fmt:message key="chartspace.detail.consultStatus.1" var="csCode_consultStatus_1"/>
<fmt:message key="chartspace.detail.consultStatus.2" var="csCode_consultStatus_2"/>
<fmt:message key="chartspace.detail.consultStatus.3" var="csCode_consultStatus_3"/>
<fmt:message key="chartspace.detail.consultStatus.4" var="csCode_consultStatus_4"/>
<fmt:message key="chartspace.detail.consultStatus.5" var="csCode_consultStatus_5"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgUrgencyUrgent" var="csCode_urgency_1"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgUrgencyNonUrgent" var="csCode_urgency_2"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgUrgencyReturn" var="csCode_urgency_3"/>
<fmt:message key="chartspace.chartSpace.msgLoading" var="csMsgLoading"/>
<fmt:message key="chartspace.chartSpace.msgEmpty" var="csMsgEmpty"/>
<fmt:message key="chartspace.chartSpace.msgNoAccess" var="csMsgNoAccess"/>
<fmt:message key="chartspace.chartSpace.msgError" var="csMsgError"/>
<fmt:message key="chartspace.chartSpace.msgIncomplete" var="csMsgIncomplete"/>
<fmt:message key="chartspace.chartSpace.msgChanged" var="csMsgChanged"/>
<fmt:message key="chartspace.chartSpace.labelSeveritySevere" var="csSevSevere"/>
<fmt:message key="chartspace.chartSpace.labelSeverityModerate" var="csSevModerate"/>
<fmt:message key="chartspace.chartSpace.labelSeverityMild" var="csSevMild"/>
<fmt:message key="chartspace.chartSpace.labelSeverityNone" var="csSevNone"/>
<fmt:message key="chartspace.chartSpace.labelSeverityUnknown" var="csSevUnknown"/>
<%-- No <fmt:param>: JSTL returns these patterns verbatim (no MessageFormat), and
     chartspace.js substitutes {0} (block title) and {1} (record count) as text. --%>
<fmt:message key="chartspace.chartSpace.announceLoaded" var="csAnnounceLoaded"/>
<fmt:message key="chartspace.chartSpace.announceEmpty" var="csAnnounceEmpty"/>
<fmt:message key="chartspace.chartSpace.announceNoAccess" var="csAnnounceNoAccess"/>
<fmt:message key="chartspace.chartSpace.announceError" var="csAnnounceError"/>
<fmt:message key="chartspace.chartSpace.announceChanged" var="csAnnounceChanged"/>
<fmt:message key="chartspace.chartSpace.countOf" var="csCountOf"/>
<fmt:message key="chartspace.chartSpace.countTitle" var="csCountTitle"/>
<fmt:message key="chartspace.chartSpace.moreHover" var="csMoreHover"/>
<fmt:message key="chartspace.chartSpace.moreClick" var="csMoreClick"/>
<fmt:message key="chartspace.chartSpace.showLess" var="csShowLess"/>
<fmt:message key="chartspace.chartSpace.notesTitle" var="csNotesTitle"/>
<fmt:message key="chartspace.chartSpace.notesLost" var="csNotesLost"/>
<fmt:message key="chartspace.chartSpace.notesReload" var="csNotesReload"/>
<fmt:message key="chartspace.chartSpace.searchLabel" var="csSearchLabel"/>
<fmt:message key="chartspace.chartSpace.searchPlaceholder" var="csSearchPlaceholder"/>
<fmt:message key="chartspace.chartSpace.searchNoMatch" var="csSearchNoMatch"/>
<fmt:message key="chartspace.chartSpace.searchFound" var="csSearchFound"/>
<fmt:message key="chartspace.chartSpace.searchNone" var="csSearchNone"/>
<fmt:message key="chartspace.chartSpace.searchKeepTyping" var="csSearchKeepTyping"/>
<fmt:message key="chartspace.chartSpace.searchFoundBoth" var="csSearchFoundBoth"/>
<fmt:message key="chartspace.chartSpace.searchSearching" var="csSearchSearching"/>
<fmt:message key="chartspace.chartSpace.notesHitsLabel" var="csNotesHitsLabel"/>
<fmt:message key="chartspace.chartSpace.notesFound" var="csNotesFound"/>
<fmt:message key="chartspace.chartSpace.notesFoundSome" var="csNotesFoundSome"/>
<fmt:message key="chartspace.chartSpace.notesNone" var="csNotesNone"/>
<fmt:message key="chartspace.chartSpace.notesLoading" var="csNotesLoading"/>
<fmt:message key="chartspace.chartSpace.notesNotShown" var="csNotesNotShown"/>
<fmt:message key="chartspace.chartSpace.notesFailed" var="csNotesFailed"/>
<fmt:message key="chartspace.edit.settings" var="csEdit_settings"/>
<fmt:message key="chartspace.edit.dragHint" var="csEdit_dragHint"/>
<fmt:message key="chartspace.edit.dialogTitle" var="csEdit_dialogTitle"/>
<fmt:message key="chartspace.edit.column" var="csEdit_column"/>
<fmt:message key="chartspace.edit.columnTop" var="csEdit_columnTop"/>
<fmt:message key="chartspace.edit.columnLeft" var="csEdit_columnLeft"/>
<fmt:message key="chartspace.edit.columnRight" var="csEdit_columnRight"/>
<fmt:message key="chartspace.edit.position" var="csEdit_position"/>
<fmt:message key="chartspace.edit.moveUp" var="csEdit_moveUp"/>
<fmt:message key="chartspace.edit.moveDown" var="csEdit_moveDown"/>
<fmt:message key="chartspace.edit.positionOf" var="csEdit_positionOf"/>
<fmt:message key="chartspace.edit.shows" var="csEdit_shows"/>
<fmt:message key="chartspace.edit.modeAuto" var="csEdit_modeAuto"/>
<fmt:message key="chartspace.edit.modeAlways" var="csEdit_modeAlways"/>
<fmt:message key="chartspace.edit.modeTuck" var="csEdit_modeTuck"/>
<fmt:message key="chartspace.edit.modeOff" var="csEdit_modeOff"/>
<fmt:message key="chartspace.edit.rows" var="csEdit_rows"/>
<fmt:message key="chartspace.edit.rowsHelp" var="csEdit_rowsHelp"/>
<fmt:message key="chartspace.edit.noLimit" var="csEdit_noLimit"/>
<fmt:message key="chartspace.edit.noLimitHelp" var="csEdit_noLimitHelp"/>
<fmt:message key="chartspace.edit.sizes" var="csEdit_sizes"/>
<fmt:message key="chartspace.edit.leftWidth" var="csEdit_leftWidth"/>
<fmt:message key="chartspace.edit.rightWidth" var="csEdit_rightWidth"/>
<fmt:message key="chartspace.edit.widthHelp" var="csEdit_widthHelp"/>
<fmt:message key="chartspace.edit.topRows" var="csEdit_topRows"/>
<fmt:message key="chartspace.edit.topRowsHelp" var="csEdit_topRowsHelp"/>
<fmt:message key="chartspace.edit.topColumns" var="csEdit_topColumns"/>
<fmt:message key="chartspace.edit.topColumnsHelp" var="csEdit_topColumnsHelp"/>
<fmt:message key="chartspace.edit.resetSizes" var="csEdit_resetSizes"/>
<fmt:message key="chartspace.edit.keep" var="csEdit_keep"/>
<fmt:message key="chartspace.edit.discard" var="csEdit_discard"/>
<fmt:message key="chartspace.edit.forChartOnly" var="csEdit_forChartOnly"/>
<fmt:message key="chartspace.edit.keptSaved" var="csEdit_keptSaved"/>
<fmt:message key="chartspace.edit.discarded" var="csEdit_discarded"/>
<fmt:message key="chartspace.edit.asText" var="csEdit_asText"/>
<fmt:message key="chartspace.edit.asTextHelp" var="csEdit_asTextHelp"/>
<fmt:message key="chartspace.edit.copy" var="csEdit_copy"/>
<fmt:message key="chartspace.edit.copied" var="csEdit_copied"/>
<fmt:message key="chartspace.edit.copyFailed" var="csEdit_copyFailed"/>
<fmt:message key="chartspace.edit.useText" var="csEdit_useText"/>
<fmt:message key="chartspace.edit.notJson" var="csEdit_notJson"/>
<fmt:message key="chartspace.edit.textRefused" var="csEdit_textRefused"/>
<fmt:message key="chartspace.edit.textUsed" var="csEdit_textUsed"/>
<fmt:message key="chartspace.edit.columnsShown" var="csEdit_columnsShown"/>
<fmt:message key="chartspace.edit.columnsHelp" var="csEdit_columnsHelp"/>
<fmt:message key="chartspace.edit.columnOff" var="csEdit_columnOff"/>
<fmt:message key="chartspace.edit.handleLeft" var="csEdit_handleLeft"/>
<fmt:message key="chartspace.edit.handleRight" var="csEdit_handleRight"/>
<fmt:message key="chartspace.edit.handleTop" var="csEdit_handleTop"/>
<fmt:message key="chartspace.edit.handleHint" var="csEdit_handleHint"/>
<fmt:message key="chartspace.edit.percent" var="csEdit_percent"/>
<fmt:message key="chartspace.edit.rowsValue" var="csEdit_rowsValue"/>
<fmt:message key="chartspace.edit.addToHeader" var="csEdit_addToHeader"/>
<fmt:message key="chartspace.edit.headerRow" var="csEdit_headerRow"/>
<fmt:message key="chartspace.edit.headerRowLabel" var="csEdit_headerRowLabel"/>
<fmt:message key="chartspace.edit.headerPatient" var="csEdit_headerPatient"/>
<fmt:message key="chartspace.edit.headerControls" var="csEdit_headerControls"/>
<fmt:message key="chartspace.edit.headerAdded" var="csEdit_headerAdded"/>
<fmt:message key="chartspace.edit.headerRemoved" var="csEdit_headerRemoved"/>
<fmt:message key="chartspace.edit.headerEmptyRow" var="csEdit_headerEmptyRow"/>
<fmt:message key="chartspace.edit.headerMove" var="csEdit_headerMove"/>
<fmt:message key="chartspace.edit.headerRemove" var="csEdit_headerRemove"/>
<fmt:message key="chartspace.edit.headerAddPicked" var="csEdit_headerAddPicked"/>
<fmt:message key="chartspace.edit.colour" var="csEdit_colour"/>
<fmt:message key="chartspace.edit.colourDefault" var="csEdit_colourDefault"/>
<fmt:message key="chartspace.edit.bold" var="csEdit_bold"/>
<fmt:message key="chartspace.edit.textSize" var="csEdit_textSize"/>
<fmt:message key="chartspace.edit.textSm" var="csEdit_textSm"/>
<fmt:message key="chartspace.edit.textMd" var="csEdit_textMd"/>
<fmt:message key="chartspace.edit.textLg" var="csEdit_textLg"/>
<fmt:message key="chartspace.edit.textXl" var="csEdit_textXl"/>
<fmt:message key="chartspace.edit.resetBox" var="csEdit_resetBox"/>
<fmt:message key="chartspace.edit.close" var="csEdit_close"/>
<fmt:message key="chartspace.edit.resetLayout" var="csEdit_resetLayout"/>
<fmt:message key="chartspace.edit.saveClinic" var="csEdit_saveClinic"/>
<fmt:message key="chartspace.edit.confirmClinic" var="csEdit_confirmClinic"/>
<fmt:message key="chartspace.edit.saving" var="csEdit_saving"/>
<fmt:message key="chartspace.edit.saved" var="csEdit_saved"/>
<fmt:message key="chartspace.edit.saveFailed" var="csEdit_saveFailed"/>
<fmt:message key="chartspace.edit.changedElsewhere" var="csEdit_changedElsewhere"/>
<fmt:message key="chartspace.edit.changedElsewhereDraft" var="csEdit_changedElsewhereDraft"/>
<fmt:message key="chartspace.edit.clinicChangedElsewhere" var="csEdit_clinicChangedElsewhere"/>
<fmt:message key="chartspace.edit.clinicResetChangedElsewhere" var="csEdit_clinicResetChangedElsewhere"/>
<fmt:message key="chartspace.edit.clinicSaved" var="csEdit_clinicSaved"/>
<fmt:message key="chartspace.edit.resetDone" var="csEdit_resetDone"/>
<fmt:message key="chartspace.edit.edited" var="csEdit_edited"/>
<fmt:message key="chartspace.edit.topFull" var="csEdit_topFull"/>
<fmt:message key="chartspace.edit.addWidget" var="csEdit_addWidget"/>
<fmt:message key="chartspace.edit.editLayout" var="csEdit_editLayout"/>
<fmt:message key="chartspace.edit.resetClinic" var="csEdit_resetClinic"/>
<fmt:message key="chartspace.edit.confirmResetClinic" var="csEdit_confirmResetClinic"/>
<fmt:message key="chartspace.edit.preset" var="csEdit_preset"/>
<fmt:message key="chartspace.edit.confirmPreset" var="csEdit_confirmPreset"/>
<fmt:message key="chartspace.edit.presetDone" var="csEdit_presetDone"/>
<fmt:message key="chartspace.edit.clinicResetDone" var="csEdit_clinicResetDone"/>
<fmt:message key="chartspace.edit.doneEditing" var="csEdit_doneEditing"/>
<fmt:message key="chartspace.edit.editingOn" var="csEdit_editingOn"/>
<fmt:message key="chartspace.edit.widgetType" var="csEdit_widgetType"/>
<fmt:message key="chartspace.photo.take" var="csPhoto_take"/>
<fmt:message key="chartspace.photo.upload" var="csPhoto_upload"/>
<fmt:message key="chartspace.photo.snap" var="csPhoto_snap"/>
<fmt:message key="chartspace.photo.keep" var="csPhoto_keep"/>
<fmt:message key="chartspace.photo.retake" var="csPhoto_retake"/>
<fmt:message key="chartspace.photo.cancel" var="csPhoto_cancel"/>
<fmt:message key="chartspace.photo.saving" var="csPhoto_saving"/>
<fmt:message key="chartspace.photo.saved" var="csPhoto_saved"/>
<fmt:message key="chartspace.photo.unknown" var="csPhoto_unknown"/>
<fmt:message key="chartspace.photo.failed" var="csPhoto_failed"/>
<fmt:message key="chartspace.photo.wrongType" var="csPhoto_wrongType"/>
<fmt:message key="chartspace.photo.unreadable" var="csPhoto_unreadable"/>
<fmt:message key="chartspace.photo.open" var="csPhoto_open"/>
<fmt:message key="chartspace.header.name" var="csHeader_name"/>
<fmt:message key="chartspace.header.age" var="csHeader_age"/>
<fmt:message key="chartspace.header.dob" var="csHeader_dob"/>
<fmt:message key="chartspace.header.sex" var="csHeader_sex"/>
<fmt:message key="chartspace.header.gender" var="csHeader_gender"/>
<fmt:message key="chartspace.header.pronoun" var="csHeader_pronoun"/>
<fmt:message key="chartspace.header.hin" var="csHeader_hin"/>
<fmt:message key="chartspace.header.phone" var="csHeader_phone"/>
<fmt:message key="chartspace.header.cellPhone" var="csHeader_cellPhone"/>
<fmt:message key="chartspace.header.homePhone" var="csHeader_homePhone"/>
<fmt:message key="chartspace.header.workPhone" var="csHeader_workPhone"/>
<fmt:message key="chartspace.header.email" var="csHeader_email"/>
<fmt:message key="chartspace.header.address" var="csHeader_address"/>
<fmt:message key="chartspace.header.city" var="csHeader_city"/>
<fmt:message key="chartspace.header.province" var="csHeader_province"/>
<fmt:message key="chartspace.header.postal" var="csHeader_postal"/>
<fmt:message key="chartspace.header.mrp" var="csHeader_mrp"/>
<fmt:message key="chartspace.header.nextAppointment" var="csHeader_nextAppointment"/>
<fmt:message key="chartspace.header.rosterStatus" var="csHeader_rosterStatus"/>
<fmt:message key="chartspace.header.patientStatus" var="csHeader_patientStatus"/>
<fmt:message key="chartspace.header.chartNo" var="csHeader_chartNo"/>
<fmt:message key="chartspace.header.language" var="csHeader_language"/>
<fmt:message key="chartspace.header.layoutName" var="csHeader_layoutName"/>
<fmt:message key="chartspace.header.editLayout" var="csHeader_editLayout"/>
<fmt:message key="chartspace.header.search" var="csHeader_search"/>
<fmt:message key="chartspace.header.legacyChart" var="csHeader_legacyChart"/>
<fmt:message key="chartspace.header.masterRecord" var="csHeader_masterRecord"/>
<fmt:message key="chartspace.header.appointmentHistory" var="csHeader_appointmentHistory"/>
<fmt:message key="chartspace.header.calculators" var="csHeader_calculators"/>
<fmt:message key="chartspace.header.spacer" var="csHeader_spacer"/>
<fmt:message key="encounter.header.clickToCopy" var="csHeader_clickToCopy"/>
<fmt:message key="global.copiedToClipboard" var="csHeader_copied"/>
<fmt:message key="chartspace.photo.cameraStarting" var="csPhoto_cameraStarting"/>
<fmt:message key="chartspace.photo.savingContinues" var="csPhoto_savingContinues"/>
<fmt:message key="chartspace.photo.noCamera" var="csPhoto_noCamera"/>
<fmt:message key="chartspace.photo.sample" var="csPhoto_sample"/>
<fmt:message key="chartspace.chartSpace.oceanOff" var="csOceanOff"/>
<fmt:message key="chartspace.chartSpace.oceanUnavailable" var="csOceanUnavailable"/>
<fmt:message key="chartspace.chartSpace.oceanAddressRefused" var="csOceanAddressRefused"/>
<fmt:message key="chartspace.edit.widgetTitle" var="csEdit_widgetTitle"/>
<fmt:message key="chartspace.edit.widgetSearch" var="csEdit_widgetSearch"/>
<fmt:message key="chartspace.edit.widgetChoices" var="csEdit_widgetChoices"/>
<fmt:message key="chartspace.edit.widgetNone" var="csEdit_widgetNone"/>
<fmt:message key="chartspace.edit.widgetLoading" var="csEdit_widgetLoading"/>
<fmt:message key="chartspace.edit.widgetOptionsFailed" var="csEdit_widgetOptionsFailed"/>
<fmt:message key="chartspace.edit.widgetPickOne" var="csEdit_widgetPickOne"/>
<fmt:message key="chartspace.edit.widgetAdd" var="csEdit_widgetAdd"/>
<fmt:message key="chartspace.edit.cancel" var="csEdit_cancel"/>
<fmt:message key="chartspace.edit.removeWidget" var="csEdit_removeWidget"/>
<fmt:message key="chartspace.edit.widgetRemoved" var="csEdit_widgetRemoved"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <c:choose>
        <c:when test="${not empty csPage.sample}"><title><carlos:encode value="${csTemplateTitle}"/> &middot; <carlos:encode value="${csTitle}"/></title></c:when>
        <c:otherwise><title><carlos:encode value="${csPage.patientName}"/>${empty csPage.patientAge ? '' : ' &middot; '}<carlos:encode value="${csPage.patientAge}"/> &middot; <carlos:encode value="${csTitle}"/></title></c:otherwise>
    </c:choose>
    <%@ include file="/WEB-INF/jspf/bootstrap-css.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/global.css">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/chartspace.css?v=${carlos:forUriComponent(csPage.assetVersion)}">
</head>
<body class="cs-page${not empty csPage.sample ? ' cs-template' : ''}" data-preset="<carlos:encode value="${csPage.layout.presetId}" context="htmlAttribute"/>" data-sample="<carlos:encode value="${csPage.sample.id}" context="htmlAttribute"/>">
<%-- The patient bar (#4349): up to three rows of header items, as the layout places them
     (ChartSpaceHeaderItem). The items the page draws itself wait in #cs-header-parts, each marked
     with data-header-item; chartspace-header.js moves them into the rows and builds the patient
     details (csPage.headerValuesJson) as text. "Edit layout" is in every layout. --%>
<fmt:message key="chartspace.layout.label" var="csLayoutLabel"/>
<fmt:message key="${csPage.layout.labelKey}" var="csLayoutName"/>
<header class="cs-header" id="cs-header">
    <c:if test="${not empty csPage.sample}">
        <%-- The layout editor's controls (chartspace-editor.js), only in the template editor
             (ViewChartSpaceTemplateAction): a chart's "Edit layout" opens that editor rather than
             editing in place. Always here at the top of the patient bar, never among its items. --%>
        <div id="cs-edit-bar" class="cs-edit-bar cs-edit-only">
        <button type="button" id="cs-layout-done" class="btn btn-primary btn-sm"><carlos:encode value="${csEdit_doneEditing}"/></button>
        <%-- Switching preset replaces the provider's own layout (chartspace-editor.js asks first). --%>
        <span>
            <%-- Named by aria-label, not a hidden <label>: the name is the same, and SonarCloud
                 (Web:S6853) cannot read a label's text when a JSP tag writes it. --%>
            <select id="cs-layout-preset" class="form-select form-select-sm cs-layout-preset"
                    aria-label="<carlos:encode value="${csEdit_preset}" context="htmlAttribute"/>"
                    title="<carlos:encode value="${csEdit_preset}" context="htmlAttribute"/>">
                <c:forEach var="csPreset" items="${csPage.layout.presets()}">
                    <fmt:message key="${csPreset.labelKey()}" var="csPresetLabel"/>
                    <option value="<carlos:encode value="${csPreset.id()}" context="htmlAttribute"/>"${csPreset.id() == csPage.layout.presetId ? ' selected' : ''}><carlos:encode value="${csPresetLabel}"/></option>
                </c:forEach>
            </select>
        </span>
        <c:if test="${not empty csPage.sample}">
            <%-- Opened from a chart, the editor's changes are for that chart only until saved
                 (chartspace-editor.js shows these two only then). --%>
            <button type="button" id="cs-layout-keep" class="btn btn-primary btn-sm" hidden><carlos:encode value="${csEdit_keep}"/></button>
            <button type="button" id="cs-layout-discard" class="btn btn-outline-secondary btn-sm" hidden><carlos:encode value="${csEdit_discard}"/></button>
            <%-- The template editor's made-up patients (ChartSpaceSamplePatient): choosing one reloads
                 the page with it (chartspace-editor.js). --%>
            <span>
                <span id="cs-template-sample-label" class="cs-template-label"><carlos:encode value="${csTemplateSampleLabel}"/></span>
                <select id="cs-template-sample" class="form-select form-select-sm cs-layout-preset"
                        aria-labelledby="cs-template-sample-label">
                    <c:forEach var="csSample" items="${csPage.sample.choices()}">
                        <fmt:message key="chartspace.template.sample.${csSample.id()}" var="csSampleName"/>
                        <option value="<carlos:encode value="${csSample.id()}" context="htmlAttribute"/>"${csSample.id() == csPage.sample.id ? ' selected' : ''}><carlos:encode value="${csSampleName}"/></option>
                    </c:forEach>
                </select>
            </span>
        </c:if>
        <button type="button" id="cs-layout-add-header" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_addToHeader}"/></button>
        <button type="button" id="cs-layout-sizes" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_sizes}"/></button>
        <button type="button" id="cs-layout-text" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_asText}"/></button>
        <button type="button" id="cs-layout-add-widget" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_addWidget}"/></button>
        <button type="button" id="cs-layout-reset" class="btn btn-outline-secondary btn-sm" hidden><carlos:encode value="${csEdit_resetLayout}"/></button>
        <c:if test="${csPage.layout.canSaveClinic}">
            <button type="button" id="cs-layout-save-clinic" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_saveClinic}"/></button>
            <button type="button" id="cs-layout-reset-clinic" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_resetClinic}"/></button>
        </c:if>
        <span id="cs-layout-status" class="cs-layout-status" role="status" aria-live="polite"></span>
        <c:if test="${not empty csPage.sample}">
            <p class="cs-template-banner"><carlos:encode value="${csTemplateBanner}"/></p>
        </c:if>
        </div>
    </c:if>
    <div class="cs-header-row" data-row="0" data-empty="<carlos:encode value="${csEdit_headerEmptyRow}" context="htmlAttribute"/>"></div>
    <div class="cs-header-row" data-row="1" data-empty="<carlos:encode value="${csEdit_headerEmptyRow}" context="htmlAttribute"/>" hidden></div>
    <div class="cs-header-row" data-row="2" data-empty="<carlos:encode value="${csEdit_headerEmptyRow}" context="htmlAttribute"/>" hidden></div>
    <div id="cs-header-parts" hidden>
    <%-- The page's one h1: when the layout leaves the name out of the header, it stays, visually hidden. --%>
    <h1 class="cs-title" data-header-item="name"><carlos:encode value="${csPage.patientName}"/></h1>
    <c:if test="${not empty csPage.patientAge}">
        <span class="cs-patient-age" data-header-item="age"><carlos:encode value="${csPage.patientAge}"/></span>
    </c:if>
    <span id="cs-layout-name" class="cs-layout-name" data-header-item="layoutName"><carlos:encode value="${csLayoutLabel}"/> <carlos:encode value="${csLayoutName}"/><span id="cs-layout-edited"${csPage.layout.customised ? '' : ' hidden'}> <carlos:encode value="${csEdit_edited}"/></span><span id="cs-layout-temporary" class="cs-layout-temporary" hidden> <carlos:encode value="${csLayoutTemporary}"/></span></span>
    <c:if test="${csPage.layout.canEdit}">
        <%-- The layout editor is a mode (chartspace-editor.js). This button turns it on; it is a header
             item like any other, which every layout has and which may be moved, never taken out. While
             editing it stays in its place, to be moved, and the editing controls are in #cs-edit-bar. --%>
        <span class="cs-edit-cluster" data-header-item="editLayout">
        <button type="button" id="cs-layout-edit" class="btn btn-outline-secondary btn-sm" aria-pressed="false"><carlos:encode value="${csEdit_editLayout}"/></button>
        </span>
    </c:if>
    <%-- Chart search (#4349, chartspace-search.js): filters the boxes as you type; "/" jumps here. --%>
    <span class="cs-search" role="search" data-header-item="search">
        <input id="cs-search" type="search" class="form-control form-control-sm" autocomplete="off" spellcheck="false"
               aria-label="<carlos:encode value="${csSearchLabel}" context="htmlAttribute"/>"
               placeholder="<carlos:encode value="${csSearchPlaceholder}" context="htmlAttribute"/>"
               title="<carlos:encode value="${csSearchLabel}" context="htmlAttribute"/>">
        <span id="cs-search-sum" class="cs-search-sum" role="status" aria-live="polite"></span>
    </span>
    <c:choose>
    <c:when test="${not empty csPage.sample}">
    <%-- The template editor has no patient: the links show where they would be, and go nowhere. --%>
    <span id="cs-legacy-link" class="btn btn-outline-primary btn-sm disabled cs-template-link" data-header-item="legacyChart" aria-disabled="true"><carlos:encode value="${csLinkLegacyEchart}"/></span>
    <span class="btn btn-outline-secondary btn-sm disabled cs-template-link" data-header-item="masterRecord" aria-disabled="true"><carlos:encode value="${csHeader_masterRecord}"/></span>
    <span class="btn btn-outline-secondary btn-sm disabled cs-template-link" data-header-item="appointmentHistory" aria-disabled="true"><carlos:encode value="${csHeader_appointmentHistory}"/></span>
    <span class="btn btn-outline-secondary btn-sm disabled cs-template-link" data-header-item="calculators" aria-disabled="true"><carlos:encode value="${csHeader_calculators}"/></span>
    </c:when>
    <c:otherwise>
    <a id="cs-legacy-link" class="btn btn-outline-primary btn-sm" data-header-item="legacyChart"
       href="<carlos:encode value="${csPage.chart.legacyUrl}" context="htmlAttribute"/>"><carlos:encode value="${csLinkLegacyEchart}"/></a>
    <%-- The legacy eChart header's links to the patient's pages; each page checks its own rights. --%>
    <a class="btn btn-outline-secondary btn-sm" data-header-item="masterRecord" target="_blank" rel="noopener"
       href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(csPage.chart.demographicNo)}"><carlos:encode value="${csHeader_masterRecord}"/></a>
    <a class="btn btn-outline-secondary btn-sm" data-header-item="appointmentHistory" target="_blank" rel="noopener"
       href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/demographic/DemographicApptHistory?demographic_no=${carlos:forUriComponent(csPage.chart.demographicNo)}&amp;orderby=appointment_date&amp;dboperation=appt_history&amp;limit1=0&amp;limit2=25"><carlos:encode value="${csHeader_appointmentHistory}"/></a>
    <a class="btn btn-outline-secondary btn-sm" data-header-item="calculators" target="_blank" rel="noopener"
       href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewCalculators?demo=${carlos:forUriComponent(csPage.chart.demographicNo)}"><carlos:encode value="${csHeader_calculators}"/></a>
    </c:otherwise>
    </c:choose>
    </div>
</header>

<div class="cs-layout" id="cs-layout" data-empty-left="false" data-empty-right="false">
    <aside class="cs-side cs-side-left">
        <section id="cs-left" class="cs-left" aria-labelledby="cs-left-title">
            <h2 id="cs-left-title" class="visually-hidden"><carlos:encode value="${csSectionLeft}"/></h2>
        </section>
    </aside>
    <main class="cs-main">
        <%-- A layout from the template editor with a widget this page has no box for yet
             (chartspace.js applyLayout): the page offers a reload rather than doing it, so a note
             being written in the notes frame is never lost. --%>
        <p id="cs-layout-unavailable" class="cs-layout-reload" role="alert"${csPage.layout.unavailable ? '' : ' hidden'}><carlos:encode value="${csUnavailable}"/></p>
        <p id="cs-header-error" class="cs-layout-reload" role="alert" hidden><carlos:encode value="${csMsgError}"/></p>
        <p id="cs-layout-reload" class="cs-layout-reload" role="status" hidden><carlos:encode value="${csLayoutReloadNotice}"/>
            <button type="button" id="cs-layout-reload-button" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csLayoutReload}"/></button></p>
        <c:if test="${csPage.layout.canEdit}">
            <%-- The layout editor's script could not be loaded (chartspace.js startEditor); "Edit
                 layout" tries again and hides this. --%>
            <p id="cs-layout-edit-failed" class="cs-layout-reload" role="alert" hidden><carlos:encode value="${csLayoutEditorFailed}"/></p>
        </c:if>
        <section id="cs-top" class="cs-top" aria-labelledby="cs-top-title">
            <h2 id="cs-top-title" class="visually-hidden"><carlos:encode value="${csSectionTop}"/></h2>
        </section>
        <%-- The encounter notes (#4349): the legacy eChart's notes and note editor, in a frame that loads
             only them (csPage.chart.notesUrl, chartspaceNotes=true); chartspace-notes.js sizes it and follows it
             when the editor leaves the chart (billing, sign-in). --%>
        <section id="cs-notes" class="cs-notes" aria-labelledby="cs-notes-title">
            <h2 id="cs-notes-title" class="visually-hidden"><carlos:encode value="${csNotesTitle}"/></h2>
            <p id="cs-notes-lost" class="cs-notes-lost" role="status" hidden><carlos:encode value="${csNotesLost}"/>
                <button type="button" id="cs-notes-reload" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csNotesReload}"/></button></p>
            <%-- Encounter notes that match the chart search (chartspace-note-hits.js), newest first. --%>
            <div id="cs-note-hits" class="cs-note-hits" role="region"
                 aria-label="<carlos:encode value="${csNotesHitsLabel}" context="htmlAttribute"/>" hidden></div>
            <c:choose>
                <c:when test="${not empty csPage.sample}">
                    <%-- No patient, no notes: a placeholder as tall as the notes frame, which the page
                         sizes the area above it against (chartspace.js topRoom). --%>
                    <div id="cs-notes-frame" class="cs-notes-frame cs-notes-template"><p><carlos:encode value="${csTemplateNotes}"/></p></div>
                </c:when>
                <c:otherwise>
            <iframe id="cs-notes-frame" class="cs-notes-frame" title="<carlos:encode value="${csNotesTitle}" context="htmlAttribute"/>"
                    src="<carlos:encode value="${csPage.chart.notesUrl}" context="htmlAttribute"/>"></iframe>
                </c:otherwise>
            </c:choose>
        </section>
    </main>
    <aside class="cs-side cs-side-right">
        <section id="cs-right" class="cs-right" aria-labelledby="cs-right-title">
            <h2 id="cs-right-title" class="visually-hidden"><carlos:encode value="${csSectionRight}"/></h2>
        </section>
        <%-- "More boxes": tucked and empty boxes, at the end of the right column. The title bar is the
             toggle; the chips name the boxes inside; the panel opens over the page on hover (when the
             provider's hover preference is on) or with the toggle. --%>
        <div id="cs-drawer" class="cs-drawer" hidden>
            <button type="button" id="cs-hidden-toggle" class="cs-drawer-head"
                    aria-expanded="false" aria-controls="cs-hidden-panel" data-has-data="false" disabled>
                <carlos:encode value="${csBtnHidden}"/> (0)
            </button>
            <div id="cs-drawer-chips" class="cs-chips"></div>
            <section id="cs-hidden-panel" class="cs-hidden-panel"
                     aria-labelledby="cs-hidden-title" hidden>
                <div class="cs-hidden-head">
                    <h2 id="cs-hidden-title" class="h6 mb-0" tabindex="-1"><carlos:encode value="${csSectionHidden}"/></h2>
                    <button type="button" id="cs-hidden-close" class="btn btn-sm btn-outline-secondary">
                        <carlos:encode value="${csBtnClose}"/>
                    </button>
                </div>
                <div id="cs-hidden-body" class="cs-hidden-body"></div>
            </section>
        </div>
    </aside>
</div>

<%-- The single page-level status region: chartspace.js writes one short message
     per settled block. Kept outside the cards and the hidden panel so it is
     never hidden or moved. --%>
<div id="cs-announcer" class="visually-hidden" role="status" aria-live="polite"></div>

<%-- Saving a layout and searching the notes are AJAX POSTs: this fills input[name="CSRF-TOKEN"] for
     chartspace-editor.js and chartspace-note-hits.js. --%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-layout.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-mf+OsCPOCTnmh3XPwZtehkKpDYhL5cBAo23ZYLWO8+Dr8opmEKDbxnEb2xtTGjh1"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-header.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-KPSH6qFcGBf9c8G8PxuKaOI5YcRz8XULvxxi4i3WkH8/xJc8G/AStFwJqB6Lbulj"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-edit.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-Tt8fyLpHiJj7aE44A/ZxmjKA97YZwSPjZ9hhPajOBo6qKkh/7njUUwpSNJsFIy4W"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-block-fetch.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-JOSsEC847AzuEKDNcgcX69gp9deUZKYjMtxUbqM7aI6Ugag/oF+Wz25HH8FCoKML"></script>
<c:if test="${not empty csPage.sample}">
<%-- The template editor's boxes answer invented rows (chartspace-samples.js), never a request. --%>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-samples.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-ACitocm921kusGjIu7uutoHF0hl7HSV8G0wMhFrg+i8dxpd4d7XXvZ2nixRr1MLg"></script>
</c:if>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-tip.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-igMkr0L9dXUFGtE5t3s7vDZdiQ2cNTuJjH86U8hixtUYddyAo3hxDSsP4Rt5lEd9"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-allergies.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-yaL/0GLknhXKXKFioE57gOAUpzK0oTFSFzjJBz1njt/HJiz+HgY3Sba6pt6lf4Ra"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-medications.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-HNLboVYnxPDpONr5QSYIEKNdPoBWtPVlSAfm6N8y4Zd9RFgHi4PfWUBH0+KHNhgx"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-preventions.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-0KJGJcSBq8pftv58DK9P7Il+tMWIvWgjq/rpnKN/usPdtKLCVBDF/fTrur9Adbqw"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-rows.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-7cR1Vrj03AE6PB53wnWifJyx/c2w4ReGV5WcNZxIC39HGwbbP3rZ4G9Seq2s4QDS"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-ocean.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-xMXGdOD65DVmq8WxvnaJCIWkZ8pzgLisFNutF3RI7NecCdJ7UUEeUdpGOMupBhhp"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-photo.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-pSssg5hcxpVh0CS6gyraLGQl7g0Fx1omyCE3mJFAmyXQR+KVw/CmjJFqiqIC0F0U"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-notes.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-6VRO+ezXBmZCPYBP1z2T2eiI/VR9pADafmSgeed8aEr54kqQVR/mO2sju/UE0f90"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-search.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-EKg+zL/BAafMo985jSdppkPbaFdF5U2ni5O/nmorVKp1ztCnHi8IIHpWwwEWLu2b"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-note-hits.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-GHX9j3yWwEfi8ubcfxloIxmhIc30VQlaiAiqxoOf8+rlSn3OVIx195ttixtcTQy+"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-widgets.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-/xyFAjD94pOYyWIhEp1u6mwdn51bGKKtWW2bdCk45IHmcmMMys0XHQpZ671iRiQk"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-gyolujP/ESEB66Z7UnDCQZWSNRrn68zKdXU7B/CLlS8ysJXnI10ogNnB+Z3UCkmi"></script>
<%-- Non-executable page data. The browser decodes attributes before JSON.parse.
     Label paths below are fixed by the view. Translations are text, never code. --%>
<div hidden id="cs-config"
     data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
     data-demographic-no="${carlos:forHtmlAttribute(csPage.chart.demographicNo)}"
     data-carlos-rx="${csCarlosRx ? 'true' : 'false'}"
     data-chart-context="${carlos:forHtmlAttribute(csPage.chart.context)}"
     data-appointment-no="${carlos:forHtmlAttribute(param.appointmentNo)}"
     data-sample="${carlos:forHtmlAttribute(csPage.sample.id)}"
     data-from="${carlos:forHtmlAttribute(csPage.sample.from)}"
     data-catalogue="${carlos:forHtmlAttribute(csPage.layout.catalogueJson)}"
     data-layout="${carlos:forHtmlAttribute(csPage.layout.json)}"
     data-widget-keys="${carlos:forHtmlAttribute(csPage.chart.widgetKeysJson)}"
     data-expand-on-hover="${csPage.layout.expandOnHover ? 'true' : 'false'}"
     data-can-edit="${csPage.layout.canEdit ? 'true' : 'false'}"
     data-editor-src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-editor.js?v=${carlos:forUriComponent(csPage.assetVersion)}"
     data-editor-integrity="sha384-dWSst27Q9XfypCqCX9nRSNn3FyOp8ZLUI0/Rvc4KJeP3/SUv4dMEiK9cGk6/2Ud5"
     data-can-save-clinic="${csPage.layout.canSaveClinic ? 'true' : 'false'}"
     data-layout-source="${carlos:forHtmlAttribute(csPage.layout.source)}"
     data-layout-customised="${csPage.layout.customised ? 'true' : 'false'}"
     data-layout-version="${carlos:forHtmlAttribute(csPage.layout.version)}"
     data-clinic-layout-version="${carlos:forHtmlAttribute(csPage.layout.clinicVersion)}"
     data-legacy-boxes="${carlos:forHtmlAttribute(csPage.chart.legacyBoxesJson)}"
     data-ocean-configured="${csPage.ocean.configured ? 'true' : 'false'}"
     data-ocean-shown="${csPage.ocean.shown ? 'true' : 'false'}"
     data-ocean-script="${csPage.ocean.script ? 'true' : 'false'}"
     data-ocean-host="${carlos:forHtmlAttribute(csPage.ocean.host)}"
     data-jquery-src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js"
     data-jquery-integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"
     data-loader-src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/custom/ocean/cme.js"
     data-loader-integrity="sha384-iSSpAOMlXt8kxfsOO4xNvgXg0oL+WVFYbLz5axm7zzVRDyBE29JShc/8C4DpyjOD"
     data-can-write="${csPage.chart.canAddPhoto ? 'true' : 'false'}"
     data-header-values="${carlos:forHtmlAttribute(csPage.headerValuesJson)}">
    <span data-label="header.clickToCopy"><carlos:encode value="${csHeader_clickToCopy}"/></span>
    <span data-label="header.move"><carlos:encode value="${csEdit_headerMove}"/></span>
    <span data-label="header.remove"><carlos:encode value="${csEdit_headerRemove}"/></span>
    <span data-label="header.copied"><carlos:encode value="${csHeader_copied}"/></span>
    <span data-label="header.labels.name"><carlos:encode value="${csHeader_name}"/></span>
    <span data-label="header.labels.age"><carlos:encode value="${csHeader_age}"/></span>
    <span data-label="header.labels.dob"><carlos:encode value="${csHeader_dob}"/></span>
    <span data-label="header.labels.sex"><carlos:encode value="${csHeader_sex}"/></span>
    <span data-label="header.labels.gender"><carlos:encode value="${csHeader_gender}"/></span>
    <span data-label="header.labels.pronoun"><carlos:encode value="${csHeader_pronoun}"/></span>
    <span data-label="header.labels.hin"><carlos:encode value="${csHeader_hin}"/></span>
    <span data-label="header.labels.phone"><carlos:encode value="${csHeader_phone}"/></span>
    <span data-label="header.labels.cellPhone"><carlos:encode value="${csHeader_cellPhone}"/></span>
    <span data-label="header.labels.homePhone"><carlos:encode value="${csHeader_homePhone}"/></span>
    <span data-label="header.labels.workPhone"><carlos:encode value="${csHeader_workPhone}"/></span>
    <span data-label="header.labels.email"><carlos:encode value="${csHeader_email}"/></span>
    <span data-label="header.labels.address"><carlos:encode value="${csHeader_address}"/></span>
    <span data-label="header.labels.city"><carlos:encode value="${csHeader_city}"/></span>
    <span data-label="header.labels.province"><carlos:encode value="${csHeader_province}"/></span>
    <span data-label="header.labels.postal"><carlos:encode value="${csHeader_postal}"/></span>
    <span data-label="header.labels.mrp"><carlos:encode value="${csHeader_mrp}"/></span>
    <span data-label="header.labels.nextAppointment"><carlos:encode value="${csHeader_nextAppointment}"/></span>
    <span data-label="header.labels.rosterStatus"><carlos:encode value="${csHeader_rosterStatus}"/></span>
    <span data-label="header.labels.patientStatus"><carlos:encode value="${csHeader_patientStatus}"/></span>
    <span data-label="header.labels.chartNo"><carlos:encode value="${csHeader_chartNo}"/></span>
    <span data-label="header.labels.language"><carlos:encode value="${csHeader_language}"/></span>
    <span data-label="header.labels.layoutName"><carlos:encode value="${csHeader_layoutName}"/></span>
    <span data-label="header.labels.editLayout"><carlos:encode value="${csHeader_editLayout}"/></span>
    <span data-label="header.labels.search"><carlos:encode value="${csHeader_search}"/></span>
    <span data-label="header.labels.legacyChart"><carlos:encode value="${csHeader_legacyChart}"/></span>
    <span data-label="header.labels.masterRecord"><carlos:encode value="${csHeader_masterRecord}"/></span>
    <span data-label="header.labels.appointmentHistory"><carlos:encode value="${csHeader_appointmentHistory}"/></span>
    <span data-label="header.labels.calculators"><carlos:encode value="${csHeader_calculators}"/></span>
    <span data-label="header.labels.spacer"><carlos:encode value="${csHeader_spacer}"/></span>
    <span data-label="btnHidden"><carlos:encode value="${csBtnHidden}"/></span>
    <span data-label="msgHiddenHasData"><carlos:encode value="${csMsgHiddenHasData}"/></span>
    <span data-label="msgLoading"><carlos:encode value="${csMsgLoading}"/></span>
    <span data-label="msgEmpty"><carlos:encode value="${csMsgEmpty}"/></span>
    <span data-label="msgNoAccess"><carlos:encode value="${csMsgNoAccess}"/></span>
    <span data-label="msgError"><carlos:encode value="${csMsgError}"/></span>
    <span data-label="msgIncomplete"><carlos:encode value="${csMsgIncomplete}"/></span>
    <span data-label="msgChanged"><carlos:encode value="${csMsgChanged}"/></span>
    <span data-label="oceanOff"><carlos:encode value="${csOceanOff}"/></span>
    <span data-label="oceanUnavailable"><carlos:encode value="${csOceanUnavailable}"/></span>
    <span data-label="oceanAddressRefused"><carlos:encode value="${csOceanAddressRefused}"/></span>
    <span data-label="photo.take"><carlos:encode value="${csPhoto_take}"/></span>
    <span data-label="photo.upload"><carlos:encode value="${csPhoto_upload}"/></span>
    <span data-label="photo.snap"><carlos:encode value="${csPhoto_snap}"/></span>
    <span data-label="photo.keep"><carlos:encode value="${csPhoto_keep}"/></span>
    <span data-label="photo.retake"><carlos:encode value="${csPhoto_retake}"/></span>
    <span data-label="photo.cancel"><carlos:encode value="${csPhoto_cancel}"/></span>
    <span data-label="photo.saving"><carlos:encode value="${csPhoto_saving}"/></span>
    <span data-label="photo.unknown"><carlos:encode value="${csPhoto_unknown}"/></span>
    <span data-label="photo.savingContinues"><carlos:encode value="${csPhoto_savingContinues}"/></span>
    <span data-label="photo.close"><carlos:encode value="${csBtnClose}"/></span>
    <span data-label="photo.saved"><carlos:encode value="${csPhoto_saved}"/></span>
    <span data-label="photo.failed"><carlos:encode value="${csPhoto_failed}"/></span>
    <span data-label="photo.wrongType"><carlos:encode value="${csPhoto_wrongType}"/></span>
    <span data-label="photo.unreadable"><carlos:encode value="${csPhoto_unreadable}"/></span>
    <span data-label="photo.open"><carlos:encode value="${csPhoto_open}"/></span>
    <span data-label="photo.cameraStarting"><carlos:encode value="${csPhoto_cameraStarting}"/></span>
    <span data-label="photo.noCamera"><carlos:encode value="${csPhoto_noCamera}"/></span>
    <span data-label="photo.sample"><carlos:encode value="${csPhoto_sample}"/></span>
    <span data-label="announceLoaded"><carlos:encode value="${csAnnounceLoaded}"/></span>
    <span data-label="announceEmpty"><carlos:encode value="${csAnnounceEmpty}"/></span>
    <span data-label="announceNoAccess"><carlos:encode value="${csAnnounceNoAccess}"/></span>
    <span data-label="announceError"><carlos:encode value="${csAnnounceError}"/></span>
    <span data-label="announceChanged"><carlos:encode value="${csAnnounceChanged}"/></span>
    <span data-label="countOf"><carlos:encode value="${csCountOf}"/></span>
    <span data-label="add"><carlos:encode value="${csAdd}"/></span>
    <span data-label="close"><carlos:encode value="${csBtnClose}"/></span>
    <span data-label="countTitle"><carlos:encode value="${csCountTitle}"/></span>
    <span data-label="moreHover"><carlos:encode value="${csMoreHover}"/></span>
    <span data-label="moreClick"><carlos:encode value="${csMoreClick}"/></span>
    <span data-label="showLess"><carlos:encode value="${csShowLess}"/></span>
    <span data-label="searchNoMatch"><carlos:encode value="${csSearchNoMatch}"/></span>
    <span data-label="searchFound"><carlos:encode value="${csSearchFound}"/></span>
    <span data-label="searchNone"><carlos:encode value="${csSearchNone}"/></span>
    <span data-label="searchKeepTyping"><carlos:encode value="${csSearchKeepTyping}"/></span>
    <span data-label="searchFoundBoth"><carlos:encode value="${csSearchFoundBoth}"/></span>
    <span data-label="searchSearching"><carlos:encode value="${csSearchSearching}"/></span>
    <span data-label="notesFound"><carlos:encode value="${csNotesFound}"/></span>
    <span data-label="notesFoundSome"><carlos:encode value="${csNotesFoundSome}"/></span>
    <span data-label="notesNone"><carlos:encode value="${csNotesNone}"/></span>
    <span data-label="notesLoading"><carlos:encode value="${csNotesLoading}"/></span>
    <span data-label="notesNotShown"><carlos:encode value="${csNotesNotShown}"/></span>
    <span data-label="notesFailed"><carlos:encode value="${csNotesFailed}"/></span>
    <span data-label="edit.settings"><carlos:encode value="${csEdit_settings}"/></span>
    <span data-label="edit.dragHint"><carlos:encode value="${csEdit_dragHint}"/></span>
    <span data-label="edit.dialogTitle"><carlos:encode value="${csEdit_dialogTitle}"/></span>
    <span data-label="edit.column"><carlos:encode value="${csEdit_column}"/></span>
    <span data-label="edit.columnTop"><carlos:encode value="${csEdit_columnTop}"/></span>
    <span data-label="edit.columnLeft"><carlos:encode value="${csEdit_columnLeft}"/></span>
    <span data-label="edit.columnRight"><carlos:encode value="${csEdit_columnRight}"/></span>
    <span data-label="edit.position"><carlos:encode value="${csEdit_position}"/></span>
    <span data-label="edit.moveUp"><carlos:encode value="${csEdit_moveUp}"/></span>
    <span data-label="edit.moveDown"><carlos:encode value="${csEdit_moveDown}"/></span>
    <span data-label="edit.positionOf"><carlos:encode value="${csEdit_positionOf}"/></span>
    <span data-label="edit.shows"><carlos:encode value="${csEdit_shows}"/></span>
    <span data-label="edit.modeAuto"><carlos:encode value="${csEdit_modeAuto}"/></span>
    <span data-label="edit.modeAlways"><carlos:encode value="${csEdit_modeAlways}"/></span>
    <span data-label="edit.modeTuck"><carlos:encode value="${csEdit_modeTuck}"/></span>
    <span data-label="edit.modeOff"><carlos:encode value="${csEdit_modeOff}"/></span>
    <span data-label="edit.rows"><carlos:encode value="${csEdit_rows}"/></span>
    <span data-label="edit.rowsHelp"><carlos:encode value="${csEdit_rowsHelp}"/></span>
    <span data-label="edit.noLimit"><carlos:encode value="${csEdit_noLimit}"/></span>
    <span data-label="edit.noLimitHelp"><carlos:encode value="${csEdit_noLimitHelp}"/></span>
    <span data-label="edit.sizes"><carlos:encode value="${csEdit_sizes}"/></span>
    <span data-label="edit.leftWidth"><carlos:encode value="${csEdit_leftWidth}"/></span>
    <span data-label="edit.rightWidth"><carlos:encode value="${csEdit_rightWidth}"/></span>
    <span data-label="edit.widthHelp"><carlos:encode value="${csEdit_widthHelp}"/></span>
    <span data-label="edit.topRows"><carlos:encode value="${csEdit_topRows}"/></span>
    <span data-label="edit.topRowsHelp"><carlos:encode value="${csEdit_topRowsHelp}"/></span>
    <span data-label="edit.topColumns"><carlos:encode value="${csEdit_topColumns}"/></span>
    <span data-label="edit.topColumnsHelp"><carlos:encode value="${csEdit_topColumnsHelp}"/></span>
    <span data-label="edit.resetSizes"><carlos:encode value="${csEdit_resetSizes}"/></span>
    <span data-label="edit.keep"><carlos:encode value="${csEdit_keep}"/></span>
    <span data-label="edit.discard"><carlos:encode value="${csEdit_discard}"/></span>
    <span data-label="edit.forChartOnly"><carlos:encode value="${csEdit_forChartOnly}"/></span>
    <span data-label="edit.keptSaved"><carlos:encode value="${csEdit_keptSaved}"/></span>
    <span data-label="edit.discarded"><carlos:encode value="${csEdit_discarded}"/></span>
    <span data-label="edit.asText"><carlos:encode value="${csEdit_asText}"/></span>
    <span data-label="edit.asTextHelp"><carlos:encode value="${csEdit_asTextHelp}"/></span>
    <span data-label="edit.copy"><carlos:encode value="${csEdit_copy}"/></span>
    <span data-label="edit.copied"><carlos:encode value="${csEdit_copied}"/></span>
    <span data-label="edit.copyFailed"><carlos:encode value="${csEdit_copyFailed}"/></span>
    <span data-label="edit.useText"><carlos:encode value="${csEdit_useText}"/></span>
    <span data-label="edit.notJson"><carlos:encode value="${csEdit_notJson}"/></span>
    <span data-label="edit.textRefused"><carlos:encode value="${csEdit_textRefused}"/></span>
    <span data-label="edit.textUsed"><carlos:encode value="${csEdit_textUsed}"/></span>
    <span data-label="edit.columnsShown"><carlos:encode value="${csEdit_columnsShown}"/></span>
    <span data-label="edit.columnsHelp"><carlos:encode value="${csEdit_columnsHelp}"/></span>
    <span data-label="edit.columnOff"><carlos:encode value="${csEdit_columnOff}"/></span>
    <span data-label="edit.handleLeft"><carlos:encode value="${csEdit_handleLeft}"/></span>
    <span data-label="edit.handleRight"><carlos:encode value="${csEdit_handleRight}"/></span>
    <span data-label="edit.handleTop"><carlos:encode value="${csEdit_handleTop}"/></span>
    <span data-label="edit.handleHint"><carlos:encode value="${csEdit_handleHint}"/></span>
    <span data-label="edit.percent"><carlos:encode value="${csEdit_percent}"/></span>
    <span data-label="edit.rowsValue"><carlos:encode value="${csEdit_rowsValue}"/></span>
    <span data-label="edit.addToHeader"><carlos:encode value="${csEdit_addToHeader}"/></span>
    <span data-label="edit.headerRow"><carlos:encode value="${csEdit_headerRow}"/></span>
    <span data-label="edit.headerRowLabel"><carlos:encode value="${csEdit_headerRowLabel}"/></span>
    <span data-label="edit.headerPatient"><carlos:encode value="${csEdit_headerPatient}"/></span>
    <span data-label="edit.headerControls"><carlos:encode value="${csEdit_headerControls}"/></span>
    <span data-label="edit.headerAdded"><carlos:encode value="${csEdit_headerAdded}"/></span>
    <span data-label="edit.headerRemoved"><carlos:encode value="${csEdit_headerRemoved}"/></span>
    <span data-label="edit.headerAddPicked"><carlos:encode value="${csEdit_headerAddPicked}"/></span>
    <span data-label="edit.colour"><carlos:encode value="${csEdit_colour}"/></span>
    <span data-label="edit.colourDefault"><carlos:encode value="${csEdit_colourDefault}"/></span>
    <span data-label="edit.bold"><carlos:encode value="${csEdit_bold}"/></span>
    <span data-label="edit.textSize"><carlos:encode value="${csEdit_textSize}"/></span>
    <span data-label="edit.textSm"><carlos:encode value="${csEdit_textSm}"/></span>
    <span data-label="edit.textMd"><carlos:encode value="${csEdit_textMd}"/></span>
    <span data-label="edit.textLg"><carlos:encode value="${csEdit_textLg}"/></span>
    <span data-label="edit.textXl"><carlos:encode value="${csEdit_textXl}"/></span>
    <span data-label="edit.resetBox"><carlos:encode value="${csEdit_resetBox}"/></span>
    <span data-label="edit.close"><carlos:encode value="${csEdit_close}"/></span>
    <span data-label="edit.resetLayout"><carlos:encode value="${csEdit_resetLayout}"/></span>
    <span data-label="edit.saveClinic"><carlos:encode value="${csEdit_saveClinic}"/></span>
    <span data-label="edit.confirmClinic"><carlos:encode value="${csEdit_confirmClinic}"/></span>
    <span data-label="edit.saving"><carlos:encode value="${csEdit_saving}"/></span>
    <span data-label="edit.saved"><carlos:encode value="${csEdit_saved}"/></span>
    <span data-label="edit.saveFailed"><carlos:encode value="${csEdit_saveFailed}"/></span>
    <span data-label="edit.changedElsewhere"><carlos:encode value="${csEdit_changedElsewhere}"/></span>
    <span data-label="edit.changedElsewhereDraft"><carlos:encode value="${csEdit_changedElsewhereDraft}"/></span>
    <span data-label="edit.clinicChangedElsewhere"><carlos:encode value="${csEdit_clinicChangedElsewhere}"/></span>
    <span data-label="edit.clinicResetChangedElsewhere"><carlos:encode value="${csEdit_clinicResetChangedElsewhere}"/></span>
    <span data-label="edit.clinicSaved"><carlos:encode value="${csEdit_clinicSaved}"/></span>
    <span data-label="edit.resetDone"><carlos:encode value="${csEdit_resetDone}"/></span>
    <span data-label="edit.edited"><carlos:encode value="${csEdit_edited}"/></span>
    <span data-label="edit.topFull"><carlos:encode value="${csEdit_topFull}"/></span>
    <span data-label="edit.addWidget"><carlos:encode value="${csEdit_addWidget}"/></span>
    <span data-label="edit.editLayout"><carlos:encode value="${csEdit_editLayout}"/></span>
    <span data-label="edit.resetClinic"><carlos:encode value="${csEdit_resetClinic}"/></span>
    <span data-label="edit.confirmResetClinic"><carlos:encode value="${csEdit_confirmResetClinic}"/></span>
    <span data-label="edit.preset"><carlos:encode value="${csEdit_preset}"/></span>
    <span data-label="edit.confirmPreset"><carlos:encode value="${csEdit_confirmPreset}"/></span>
    <span data-label="edit.presetDone"><carlos:encode value="${csEdit_presetDone}"/></span>
    <span data-label="edit.clinicResetDone"><carlos:encode value="${csEdit_clinicResetDone}"/></span>
    <span data-label="edit.doneEditing"><carlos:encode value="${csEdit_doneEditing}"/></span>
    <span data-label="edit.editingOn"><carlos:encode value="${csEdit_editingOn}"/></span>
    <span data-label="edit.widgetType"><carlos:encode value="${csEdit_widgetType}"/></span>
    <span data-label="edit.widgetTitle"><carlos:encode value="${csEdit_widgetTitle}"/></span>
    <span data-label="edit.widgetSearch"><carlos:encode value="${csEdit_widgetSearch}"/></span>
    <span data-label="edit.widgetChoices"><carlos:encode value="${csEdit_widgetChoices}"/></span>
    <span data-label="edit.widgetNone"><carlos:encode value="${csEdit_widgetNone}"/></span>
    <span data-label="edit.widgetLoading"><carlos:encode value="${csEdit_widgetLoading}"/></span>
    <span data-label="edit.widgetOptionsFailed"><carlos:encode value="${csEdit_widgetOptionsFailed}"/></span>
    <span data-label="edit.widgetPickOne"><carlos:encode value="${csEdit_widgetPickOne}"/></span>
    <span data-label="edit.widgetAdd"><carlos:encode value="${csEdit_widgetAdd}"/></span>
    <span data-label="edit.cancel"><carlos:encode value="${csEdit_cancel}"/></span>
    <span data-label="edit.removeWidget"><carlos:encode value="${csEdit_removeWidget}"/></span>
    <span data-label="edit.widgetRemoved"><carlos:encode value="${csEdit_widgetRemoved}"/></span>
    <span data-label="titles.allergies"><carlos:encode value="${csTitleAllergies}"/></span>
    <span data-label="titles.medications"><carlos:encode value="${csTitleMedications}"/></span>
    <span data-label="titles.preventions"><carlos:encode value="${csTitlePreventions}"/></span>
    <span data-label="titles.documents"><carlos:encode value="${csTitleDocuments}"/></span>
    <span data-label="titles.labs"><carlos:encode value="${csTitleLabs}"/></span>
    <span data-label="titles.ticklers"><carlos:encode value="${csTitleTicklers}"/></span>
    <span data-label="titles.measurements"><carlos:encode value="${csTitleMeasurements}"/></span>
    <span data-label="titles.consultations"><carlos:encode value="${csTitleConsultations}"/></span>
    <span data-label="titles.econsults"><carlos:encode value="${csTitleEconsults}"/></span>
    <span data-label="titles.forms"><carlos:encode value="${csTitleForms}"/></span>
    <span data-label="titles.eforms"><carlos:encode value="${csTitleEForms}"/></span>
    <span data-label="titles.socialHistory"><carlos:encode value="${csTitleSocialHistory}"/></span>
    <span data-label="titles.medicalHistory"><carlos:encode value="${csTitleMedicalHistory}"/></span>
    <span data-label="titles.concerns"><carlos:encode value="${csTitleConcerns}"/></span>
    <span data-label="titles.reminders"><carlos:encode value="${csTitleReminders}"/></span>
    <span data-label="titles.familyHistory"><carlos:encode value="${csTitleFamilyHistory}"/></span>
    <span data-label="titles.otherMeds"><carlos:encode value="${csTitleOtherMeds}"/></span>
    <span data-label="titles.riskFactors"><carlos:encode value="${csTitleRiskFactors}"/></span>
    <span data-label="titles.familyDoctor"><carlos:encode value="${csTitleFamilyDoctor}"/></span>
    <span data-label="titles.messenger"><carlos:encode value="${csTitleMessenger}"/></span>
    <span data-label="titles.hrm"><carlos:encode value="${csTitleHrm}"/></span>
    <span data-label="titles.diseaseRegistry"><carlos:encode value="${csTitleDiseaseRegistry}"/></span>
    <span data-label="titles.unresolvedIssues"><carlos:encode value="${csTitleUnresolvedIssues}"/></span>
    <span data-label="titles.resolvedIssues"><carlos:encode value="${csTitleResolvedIssues}"/></span>
    <span data-label="titles.dsAlerts"><carlos:encode value="${csTitleDsAlerts}"/></span>
    <span data-label="titles.careTeam"><carlos:encode value="${csTitleCareTeam}"/></span>
    <span data-label="flags.ABNORMAL"><carlos:encode value="${csFlagAbnormal}"/></span>
    <span data-label="flags.URGENT"><carlos:encode value="${csFlagUrgent}"/></span>
    <span data-label="flags.UNREAD"><carlos:encode value="${csFlagUnread}"/></span>
    <span data-label="flags.OVERDUE"><carlos:encode value="${csFlagOverdue}"/></span>
    <span data-label="flags.HIGH_PRIORITY"><carlos:encode value="${csFlagHighPriority}"/></span>
    <span data-label="flags.NO_REPORT"><carlos:encode value="${csFlagNoReport}"/></span>
    <span data-label="flags.REPORT_UNKNOWN"><carlos:encode value="${csFlagReportUnknown}"/></span>
    <span data-label="flags.UNAVAILABLE"><carlos:encode value="${csFlagUnavailable}"/></span>
    <span data-label="details.service"><carlos:encode value="${csDetail_service}"/></span>
    <span data-label="details.consultant"><carlos:encode value="${csDetail_consultant}"/></span>
    <span data-label="details.consultStatus"><carlos:encode value="${csDetail_consultStatus}"/></span>
    <span data-label="details.urgency"><carlos:encode value="${csDetail_urgency}"/></span>
    <span data-label="details.appointment"><carlos:encode value="${csDetail_appointment}"/></span>
    <span data-label="details.form"><carlos:encode value="${csDetail_form}"/></span>
    <span data-label="details.subject"><carlos:encode value="${csDetail_subject}"/></span>
    <span data-label="details.discipline"><carlos:encode value="${csDetail_discipline}"/></span>
    <span data-label="details.orderedBy"><carlos:encode value="${csDetail_orderedBy}"/></span>
    <span data-label="details.type"><carlos:encode value="${csDetail_type}"/></span>
    <span data-label="details.source"><carlos:encode value="${csDetail_source}"/></span>
    <span data-label="details.priority"><carlos:encode value="${csDetail_priority}"/></span>
    <span data-label="details.assignedTo"><carlos:encode value="${csDetail_assignedTo}"/></span>
    <span data-label="details.createdBy"><carlos:encode value="${csDetail_createdBy}"/></span>
    <span data-label="detailCodes.consultStatus.1"><carlos:encode value="${csCode_consultStatus_1}"/></span>
    <span data-label="detailCodes.consultStatus.2"><carlos:encode value="${csCode_consultStatus_2}"/></span>
    <span data-label="detailCodes.consultStatus.3"><carlos:encode value="${csCode_consultStatus_3}"/></span>
    <span data-label="detailCodes.consultStatus.4"><carlos:encode value="${csCode_consultStatus_4}"/></span>
    <span data-label="detailCodes.consultStatus.5"><carlos:encode value="${csCode_consultStatus_5}"/></span>
    <span data-label="detailCodes.urgency.1"><carlos:encode value="${csCode_urgency_1}"/></span>
    <span data-label="detailCodes.urgency.2"><carlos:encode value="${csCode_urgency_2}"/></span>
    <span data-label="detailCodes.urgency.3"><carlos:encode value="${csCode_urgency_3}"/></span>
    <span data-label="prevention.DUE"><carlos:encode value="${csPrevDue}"/></span>
    <span data-label="prevention.CATALOGUE_REVIEW"><carlos:encode value="${csPrevCatalogueReview}"/></span>
    <span data-label="prevention.STATUS_UNKNOWN"><carlos:encode value="${csPrevStatusUnknown}"/></span>
    <span data-label="prevention.TIMING_REVIEW"><carlos:encode value="${csPrevTimingReview}"/></span>
    <span data-label="prevention.UP_TO_DATE"><carlos:encode value="${csPrevUpToDate}"/></span>
    <span data-label="prevention.DECLINED"><carlos:encode value="${csPrevDeclined}"/></span>
    <span data-label="prevention.INELIGIBLE"><carlos:encode value="${csPrevIneligible}"/></span>
    <span data-label="prevention.PENDING"><carlos:encode value="${csPrevPending}"/></span>
    <span data-label="prevention.NOT_DOCUMENTED"><carlos:encode value="${csPrevNotDocumented}"/></span>
    <span data-label="medication.longTerm"><carlos:encode value="${csMedLongTerm}"/></span>
    <span data-label="medication.expiringSoon"><carlos:encode value="${csMedExpiringSoon}"/></span>
    <span data-label="medication.expired"><carlos:encode value="${csMedExpired}"/></span>
    <span data-label="medication.discontinued"><carlos:encode value="${csMedDiscontinued}"/></span>
    <span data-label="medication.external"><carlos:encode value="${csMedExternal}"/></span>
    <span data-label="severity.severe"><carlos:encode value="${csSevSevere}"/></span>
    <span data-label="severity.moderate"><carlos:encode value="${csSevModerate}"/></span>
    <span data-label="severity.mild"><carlos:encode value="${csSevMild}"/></span>
    <span data-label="severity.none"><carlos:encode value="${csSevNone}"/></span>
    <span data-label="severity.unknown"><carlos:encode value="${csSevUnknown}"/></span>
</div>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-init.js?v=${carlos:forUriComponent(csPage.assetVersion)}" integrity="sha384-6kuNj7v9yM6W+YzrdwbLwWF77yWhWJVtd7nW3Sq4quTwCqIFDlQnkkfu5U6QIZeY"></script>
<%-- Name the section in chartspace-init before the optional Ocean loader runs. --%>
<c:if test="${csPage.ocean.script}">
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
<script id="mainScript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/custom/ocean/cme.js" integrity="sha384-iSSpAOMlXt8kxfsOO4xNvgXg0oL+WVFYbLz5axm7zzVRDyBE29JShc/8C4DpyjOD"
        ocean-host="${carlos:forUriComponent(csPage.ocean.host)}"></script>
</c:if>
</body>
</html>
