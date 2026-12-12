<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

--%>
<%--
  ChartSpace page shell (#4349, PR1).

  Purpose: static frame for the ChartSpace chart view. Each box is loaded and rendered
           client-side by js/chartspace/*; box sizes are the --cs-* variables in chartspace.css.
  Request attribute: demographicNo (Integer), set by the gate action after its
           security check.
  Request attribute: csChartContext, this window's signed chart program context
           (ChartProgramContext, issued by the gate action as the legacy chart's Index2.jsp issues
           its own). Every box request and the note search send it, and csNotesUrl and
           csLegacyChartUrl carry it, so all of them read under this window's program.
  Request attributes: csPatientName (full name, "Last, First") and csPatientAge (localized,
           optional), both set by the gate action. The browser tab's title is the name, the age
           when there is one, and the ChartSpace label (the template editor has its own title).
           The page's one h1 is the name alone, kept visually hidden when the layout leaves the
           name out of the header; the age is a separate header item, shown only when it is known
           and the layout places it. The rest of the patient bar is the layout's to choose:
           csHeaderValuesJson carries the details its header places and only those (for example
           date of birth, sex, HIN, phones, e-mail, address, MRP; ChartSpaceHeaderViewModelAssembler),
           written into the page as JSON and shown as text by chartspace-header.js. csLegacyChartUrl is the
           "Open legacy eChart" link for the same encounter (ChartViewRoute builds it); csNotesUrl the
           same legacy eChart with chartspaceNotes=true, shown in the notes frame.
           csLayoutJson, csLayoutLabelKey and csLayoutSource are the provider's resolved layout
           (ChartSpaceLayoutService), its name's bundle key and who chose it; csWidgetKeysJson maps
           each of its widget ids to the key the page sends back with that widget's reads
           (ChartSpaceIssuedWidgets), absent on the template page; csLayoutCustomised
           (Boolean) is true when it was customised on the page rather than a preset. csExpandOnHover
           (Boolean) is the provider's "Expand ChartSpace Boxes on Hover" preference.
  csOceanConfigured / csOceanShown / csOceanScript (Boolean), csOceanHost: Ocean is configured
           (cme_js=ocean), may show for this provider (clinic setting and Display OCEAN UI), and the
           saved layout has an Ocean widget, so the toolbar loader is included with the clinic's host.
           The host and the loader's address also go to chartspace-ocean.js, which adds the loader
           itself when a layout kept for this chart only shows an Ocean widget the saved one lacks.
  csCanEditLayout / csCanSaveClinicLayout (Boolean): whether the provider may change their own
           layout (_pref w) and the clinic default (_admin w). On a chart, "Edit layout" then opens
           the template editor; there the layout controls are offered, and saving is an AJAX POST
           (encounter/chartspace/layout) under the CSRF bootstrap. Blocks themselves are read-only
           JSON GETs.
  csTemplate (Boolean), csTemplateSample, csTemplateSamples, csTemplateFrom: the template editor
           (ViewChartSpaceTemplate2Action): the same page for a made-up patient
           (ChartSpaceSamplePatient), with no demographicNo. Its boxes are filled in the browser
           (chartspace-samples.js), the notes area is a placeholder, the links to the patient's
           pages are inert, and the editor is open from the start, with a sample patient chooser.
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
<fmt:message key="chartspace.edit.widgetLatest" var="csEdit_widgetLatest"/>
<fmt:message key="chartspace.edit.widgetFindings" var="csEdit_widgetFindings"/>
<fmt:message key="chartspace.edit.widgetLinks" var="csEdit_widgetLinks"/>
<fmt:message key="chartspace.edit.widgetOcean" var="csEdit_widgetOcean"/>
<fmt:message key="chartspace.edit.widgetPhotos" var="csEdit_widgetPhotos"/>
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
        <c:when test="${csTemplate}"><title><carlos:encode value="${csTemplateTitle}"/> &middot; <carlos:encode value="${csTitle}"/></title></c:when>
        <c:otherwise><title><carlos:encode value="${csPatientName}"/>${empty csPatientAge ? '' : ' &middot; '}<carlos:encode value="${csPatientAge}"/> &middot; <carlos:encode value="${csTitle}"/></title></c:otherwise>
    </c:choose>
    <%@ include file="/WEB-INF/jspf/bootstrap-css.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/global.css">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/chartspace.css?v=${carlos:forUriComponent(csAssetVersion)}">
</head>
<body class="cs-page${csTemplate ? ' cs-template' : ''}" data-preset="<carlos:encode value="${csLayoutPresetId}" context="htmlAttribute"/>" data-sample="<carlos:encode value="${csTemplateSample}" context="htmlAttribute"/>">
<%-- The patient bar (#4349): up to three rows of header items, as the layout places them
     (ChartSpaceHeaderItem). The items the page draws itself wait in #cs-header-parts, each marked
     with data-header-item; chartspace-header.js moves them into the rows and builds the patient
     details (csHeaderValuesJson) as text. "Edit layout" is in every layout. --%>
<fmt:message key="chartspace.layout.label" var="csLayoutLabel"/>
<fmt:message key="${csLayoutLabelKey}" var="csLayoutName"/>
<header class="cs-header" id="cs-header">
    <c:if test="${csTemplate}">
        <%-- The layout editor's controls (chartspace-editor.js), only in the template editor
             (ViewChartSpaceTemplate2Action): a chart's "Edit layout" opens that editor rather than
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
                <c:forEach var="csPreset" items="${csLayoutPresets}">
                    <fmt:message key="${csPreset.labelKey()}" var="csPresetLabel"/>
                    <option value="<carlos:encode value="${csPreset.id()}" context="htmlAttribute"/>"${csPreset.id() == csLayoutPresetId ? ' selected' : ''}><carlos:encode value="${csPresetLabel}"/></option>
                </c:forEach>
            </select>
        </span>
        <c:if test="${csTemplate}">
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
                    <c:forEach var="csSample" items="${csTemplateSamples}">
                        <fmt:message key="chartspace.template.sample.${csSample.id()}" var="csSampleName"/>
                        <option value="<carlos:encode value="${csSample.id()}" context="htmlAttribute"/>"${csSample.id() == csTemplateSample ? ' selected' : ''}><carlos:encode value="${csSampleName}"/></option>
                    </c:forEach>
                </select>
            </span>
        </c:if>
        <button type="button" id="cs-layout-add-header" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_addToHeader}"/></button>
        <button type="button" id="cs-layout-sizes" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_sizes}"/></button>
        <button type="button" id="cs-layout-text" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_asText}"/></button>
        <button type="button" id="cs-layout-add-widget" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_addWidget}"/></button>
        <button type="button" id="cs-layout-reset" class="btn btn-outline-secondary btn-sm" hidden><carlos:encode value="${csEdit_resetLayout}"/></button>
        <c:if test="${csCanSaveClinicLayout}">
            <button type="button" id="cs-layout-save-clinic" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_saveClinic}"/></button>
            <button type="button" id="cs-layout-reset-clinic" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csEdit_resetClinic}"/></button>
        </c:if>
        <span id="cs-layout-status" class="cs-layout-status" role="status" aria-live="polite"></span>
        <c:if test="${csTemplate}">
            <p class="cs-template-banner"><carlos:encode value="${csTemplateBanner}"/></p>
        </c:if>
        </div>
    </c:if>
    <div class="cs-header-row" data-row="0" data-empty="<carlos:encode value="${csEdit_headerEmptyRow}" context="htmlAttribute"/>"></div>
    <div class="cs-header-row" data-row="1" data-empty="<carlos:encode value="${csEdit_headerEmptyRow}" context="htmlAttribute"/>" hidden></div>
    <div class="cs-header-row" data-row="2" data-empty="<carlos:encode value="${csEdit_headerEmptyRow}" context="htmlAttribute"/>" hidden></div>
    <div id="cs-header-parts" hidden>
    <%-- The page's one h1: when the layout leaves the name out of the header, it stays, visually hidden. --%>
    <h1 class="cs-title" data-header-item="name"><carlos:encode value="${csPatientName}"/></h1>
    <c:if test="${not empty csPatientAge}">
        <span class="cs-patient-age" data-header-item="age"><carlos:encode value="${csPatientAge}"/></span>
    </c:if>
    <span id="cs-layout-name" class="cs-layout-name" data-header-item="layoutName"><carlos:encode value="${csLayoutLabel}"/> <carlos:encode value="${csLayoutName}"/><span id="cs-layout-edited"${csLayoutCustomised ? '' : ' hidden'}> <carlos:encode value="${csEdit_edited}"/></span><span id="cs-layout-temporary" class="cs-layout-temporary" hidden> <carlos:encode value="${csLayoutTemporary}"/></span></span>
    <c:if test="${csCanEditLayout}">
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
    <c:when test="${csTemplate}">
    <%-- The template editor has no patient: the links show where they would be, and go nowhere. --%>
    <span id="cs-legacy-link" class="btn btn-outline-primary btn-sm disabled cs-template-link" data-header-item="legacyChart" aria-disabled="true"><carlos:encode value="${csLinkLegacyEchart}"/></span>
    <span class="btn btn-outline-secondary btn-sm disabled cs-template-link" data-header-item="masterRecord" aria-disabled="true"><carlos:encode value="${csHeader_masterRecord}"/></span>
    <span class="btn btn-outline-secondary btn-sm disabled cs-template-link" data-header-item="appointmentHistory" aria-disabled="true"><carlos:encode value="${csHeader_appointmentHistory}"/></span>
    <span class="btn btn-outline-secondary btn-sm disabled cs-template-link" data-header-item="calculators" aria-disabled="true"><carlos:encode value="${csHeader_calculators}"/></span>
    </c:when>
    <c:otherwise>
    <a id="cs-legacy-link" class="btn btn-outline-primary btn-sm" data-header-item="legacyChart"
       href="<carlos:encode value="${csLegacyChartUrl}" context="htmlAttribute"/>"><carlos:encode value="${csLinkLegacyEchart}"/></a>
    <%-- The legacy eChart header's links to the patient's pages; each page checks its own rights. --%>
    <a class="btn btn-outline-secondary btn-sm" data-header-item="masterRecord" target="_blank" rel="noopener"
       href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(demographicNo)}"><carlos:encode value="${csHeader_masterRecord}"/></a>
    <a class="btn btn-outline-secondary btn-sm" data-header-item="appointmentHistory" target="_blank" rel="noopener"
       href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/demographic/DemographicApptHistory?demographic_no=${carlos:forUriComponent(demographicNo)}&amp;orderby=appointment_date&amp;dboperation=appt_history&amp;limit1=0&amp;limit2=25"><carlos:encode value="${csHeader_appointmentHistory}"/></a>
    <a class="btn btn-outline-secondary btn-sm" data-header-item="calculators" target="_blank" rel="noopener"
       href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewCalculators?demo=${carlos:forUriComponent(demographicNo)}"><carlos:encode value="${csHeader_calculators}"/></a>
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
        <p id="cs-header-error" class="cs-layout-reload" role="alert" hidden><carlos:encode value="${csMsgError}"/></p>
        <p id="cs-layout-reload" class="cs-layout-reload" role="status" hidden><carlos:encode value="${csLayoutReloadNotice}"/>
            <button type="button" id="cs-layout-reload-button" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csLayoutReload}"/></button></p>
        <c:if test="${csCanEditLayout}">
            <%-- The layout editor's script could not be loaded (chartspace.js startEditor); "Edit
                 layout" tries again and hides this. --%>
            <p id="cs-layout-edit-failed" class="cs-layout-reload" role="alert" hidden><carlos:encode value="${csLayoutEditorFailed}"/></p>
        </c:if>
        <section id="cs-top" class="cs-top" aria-labelledby="cs-top-title">
            <h2 id="cs-top-title" class="visually-hidden"><carlos:encode value="${csSectionTop}"/></h2>
        </section>
        <%-- The encounter notes (#4349): the legacy eChart's notes and note editor, in a frame that loads
             only them (csNotesUrl, chartspaceNotes=true); chartspace-notes.js sizes it and follows it
             when the editor leaves the chart (billing, sign-in). --%>
        <section id="cs-notes" class="cs-notes" aria-labelledby="cs-notes-title">
            <h2 id="cs-notes-title" class="visually-hidden"><carlos:encode value="${csNotesTitle}"/></h2>
            <p id="cs-notes-lost" class="cs-notes-lost" role="status" hidden><carlos:encode value="${csNotesLost}"/>
                <button type="button" id="cs-notes-reload" class="btn btn-outline-secondary btn-sm"><carlos:encode value="${csNotesReload}"/></button></p>
            <%-- Encounter notes that match the chart search (chartspace-note-hits.js), newest first. --%>
            <div id="cs-note-hits" class="cs-note-hits" role="region"
                 aria-label="<carlos:encode value="${csNotesHitsLabel}" context="htmlAttribute"/>" hidden></div>
            <c:choose>
                <c:when test="${csTemplate}">
                    <%-- No patient, no notes: a placeholder as tall as the notes frame, which the page
                         sizes the area above it against (chartspace.js topRoom). --%>
                    <div id="cs-notes-frame" class="cs-notes-frame cs-notes-template"><p><carlos:encode value="${csTemplateNotes}"/></p></div>
                </c:when>
                <c:otherwise>
            <iframe id="cs-notes-frame" class="cs-notes-frame" title="<carlos:encode value="${csNotesTitle}" context="htmlAttribute"/>"
                    src="<carlos:encode value="${csNotesUrl}" context="htmlAttribute"/>"></iframe>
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
            <section id="cs-hidden-panel" class="cs-hidden-panel" role="region"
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

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-layout.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-header.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-edit.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-block-fetch.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<c:if test="${csTemplate}">
<%-- The template editor's boxes answer invented rows (chartspace-samples.js), never a request. --%>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-samples.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
</c:if>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-tip.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-allergies.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-medications.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-preventions.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-rows.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-ocean.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-photo.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-notes.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-search.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace-note-hits.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/chartspace/chartspace.js?v=${carlos:forUriComponent(csAssetVersion)}"></script>
<%-- Ocean (#4349): the legacy eChart's toolbar loader, only when the layout has an Ocean widget and
     Ocean may show (ViewChartSpace2Action). It needs jQuery, waits up to ten seconds for the widget's
     #ocean_placeholder, then loads the toolbar from the clinic's Ocean host (ocean_host).
     The toolbar waits for the legacy eChart's notes (#notCPP) unless the page names its own
     "section", so ChartSpace names itself; Ocean only treats "consultation" specially. --%>
<c:if test="${csOceanScript}">
<script>window.section = 'chartspace';</script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js"></script>
<script id="mainScript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/custom/ocean/cme.js"
        ocean-host="${carlos:forUriComponent(csOceanHost)}"></script>
</c:if>
<script>
    document.addEventListener('DOMContentLoaded', function () {
        window.ChartSpace.init({
            contextPath: '${carlos:forJavaScript(pageContext.request.contextPath)}',
            demographicNo: '${carlos:forJavaScript(demographicNo)}',
            // This window's signed chart program context (ViewChartSpace2Action); none on the template page.
            chartContext: '${carlos:forJavaScript(csChartContext)}',
            // The template editor (ViewChartSpaceTemplate2Action): a made-up patient, editing from the start.
            // A chart has no sample patient, so its template is null. Plain script, no JSP tags: the
            // block must parse as it is (scripts/jsp-inline-scripts.test.js).
            template: '${carlos:forJavaScript(csTemplateSample)}'
                ? { sample: '${carlos:forJavaScript(csTemplateSample)}', from: '${carlos:forJavaScript(csTemplateFrom)}' } : null,
            // The provider's layout as JSON (ChartSpaceLayout), JavaScript-string encoded.
            layout: JSON.parse('${carlos:forJavaScript(csLayoutJson)}'),
            // Each widget's key (ChartSpaceIssuedWidgets), sent back with its reads; none on the template page.
            widgetKeys: JSON.parse('${carlos:forJavaScript(csWidgetKeysJson)}' || '{}'),
            // Preferences > eChart: boxes with more rows than they show open on hover.
            expandOnHover: ${csExpandOnHover ? 'true' : 'false'},
            // Whether the page offers layout editing; the save endpoint checks the privileges again.
            canEdit: ${csCanEditLayout ? 'true' : 'false'},
            // On a chart, "Edit layout" opens the template editor for this chart (chartspace.js).
            templateUrl: '${carlos:forJavaScript(pageContext.request.contextPath)}/encounter/chartspace/template?from=echart',
            // The layout editor, loaded only when "Edit layout" is clicked (chartspace.js startEditor).
            editorScript: '${carlos:forJavaScript(pageContext.request.contextPath)}/js/chartspace/chartspace-editor.js?v=${carlos:forJavaScript(csAssetVersion)}',
            canSaveClinic: ${csCanSaveClinicLayout ? 'true' : 'false'},
            layoutSource: '${carlos:forJavaScript(csLayoutSource)}',
            layoutCustomised: ${csLayoutCustomised ? 'true' : 'false'},
            // Legacy command -> block id (LegacyNavbarCommands), for refreshes named by a legacy popup.
            legacyBoxes: JSON.parse('${carlos:forJavaScript(csLegacyBoxesJson)}'),
            // Ocean: configured offers the widget in "Add a widget"; shown lets its box host the toolbar.
            ocean: {
                configured: ${csOceanConfigured ? 'true' : 'false'},
                shown: ${csOceanShown ? 'true' : 'false'},
                // For a widget the saved layout lacks (chartspace-ocean.js adds the loader then).
                host: '${carlos:forJavaScript(csOceanHost)}',
                jquery: '${carlos:forJavaScript(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js',
                loader: '${carlos:forJavaScript(pageContext.request.contextPath)}/js/custom/ocean/cme.js'
            },
            photo: {
                canWrite: ${csCanAddPhoto ? 'true' : 'false'}
            },
            // The patient details the layout's header places (ChartSpaceHeaderViewModelAssembler):
            // item id -> {text, href}. Written as text by chartspace-header.js.
            headerValues: JSON.parse('${carlos:forJavaScript(csHeaderValuesJson)}'),
            i18n: {
                header: {
                    clickToCopy: '${carlos:forJavaScript(csHeader_clickToCopy)}',
                    move: '${carlos:forJavaScript(csEdit_headerMove)}',
                    remove: '${carlos:forJavaScript(csEdit_headerRemove)}',
                    copied: '${carlos:forJavaScript(csHeader_copied)}',
                    labels: {
                    name: '${carlos:forJavaScript(csHeader_name)}',
                    age: '${carlos:forJavaScript(csHeader_age)}',
                    dob: '${carlos:forJavaScript(csHeader_dob)}',
                    sex: '${carlos:forJavaScript(csHeader_sex)}',
                    gender: '${carlos:forJavaScript(csHeader_gender)}',
                    pronoun: '${carlos:forJavaScript(csHeader_pronoun)}',
                    hin: '${carlos:forJavaScript(csHeader_hin)}',
                    phone: '${carlos:forJavaScript(csHeader_phone)}',
                    cellPhone: '${carlos:forJavaScript(csHeader_cellPhone)}',
                    homePhone: '${carlos:forJavaScript(csHeader_homePhone)}',
                    workPhone: '${carlos:forJavaScript(csHeader_workPhone)}',
                    email: '${carlos:forJavaScript(csHeader_email)}',
                    address: '${carlos:forJavaScript(csHeader_address)}',
                    city: '${carlos:forJavaScript(csHeader_city)}',
                    province: '${carlos:forJavaScript(csHeader_province)}',
                    postal: '${carlos:forJavaScript(csHeader_postal)}',
                    mrp: '${carlos:forJavaScript(csHeader_mrp)}',
                    nextAppointment: '${carlos:forJavaScript(csHeader_nextAppointment)}',
                    rosterStatus: '${carlos:forJavaScript(csHeader_rosterStatus)}',
                    patientStatus: '${carlos:forJavaScript(csHeader_patientStatus)}',
                    chartNo: '${carlos:forJavaScript(csHeader_chartNo)}',
                    language: '${carlos:forJavaScript(csHeader_language)}',
                    layoutName: '${carlos:forJavaScript(csHeader_layoutName)}',
                    editLayout: '${carlos:forJavaScript(csHeader_editLayout)}',
                    search: '${carlos:forJavaScript(csHeader_search)}',
                    legacyChart: '${carlos:forJavaScript(csHeader_legacyChart)}',
                    masterRecord: '${carlos:forJavaScript(csHeader_masterRecord)}',
                    appointmentHistory: '${carlos:forJavaScript(csHeader_appointmentHistory)}',
                    calculators: '${carlos:forJavaScript(csHeader_calculators)}',
                    spacer: '${carlos:forJavaScript(csHeader_spacer)}'
                    }
                },
                btnHidden: '${carlos:forJavaScript(csBtnHidden)}',
                msgHiddenHasData: '${carlos:forJavaScript(csMsgHiddenHasData)}',
                msgLoading: '${carlos:forJavaScript(csMsgLoading)}',
                msgEmpty: '${carlos:forJavaScript(csMsgEmpty)}',
                msgNoAccess: '${carlos:forJavaScript(csMsgNoAccess)}',
                msgError: '${carlos:forJavaScript(csMsgError)}',
                msgIncomplete: '${carlos:forJavaScript(csMsgIncomplete)}',
                msgChanged: '${carlos:forJavaScript(csMsgChanged)}',
                oceanOff: '${carlos:forJavaScript(csOceanOff)}',
                photo: {
                    take: '${carlos:forJavaScript(csPhoto_take)}',
                    upload: '${carlos:forJavaScript(csPhoto_upload)}',
                    snap: '${carlos:forJavaScript(csPhoto_snap)}',
                    keep: '${carlos:forJavaScript(csPhoto_keep)}',
                    retake: '${carlos:forJavaScript(csPhoto_retake)}',
                    cancel: '${carlos:forJavaScript(csPhoto_cancel)}',
                    saving: '${carlos:forJavaScript(csPhoto_saving)}',
                    unknown: '${carlos:forJavaScript(csPhoto_unknown)}',
                    savingContinues: '${carlos:forJavaScript(csPhoto_savingContinues)}',
                    close: '${carlos:forJavaScript(csBtnClose)}',
                    saved: '${carlos:forJavaScript(csPhoto_saved)}',
                    failed: '${carlos:forJavaScript(csPhoto_failed)}',
                    wrongType: '${carlos:forJavaScript(csPhoto_wrongType)}',
                    open: '${carlos:forJavaScript(csPhoto_open)}',
                    cameraStarting: '${carlos:forJavaScript(csPhoto_cameraStarting)}',
                    noCamera: '${carlos:forJavaScript(csPhoto_noCamera)}',
                    sample: '${carlos:forJavaScript(csPhoto_sample)}'
                },
                announceLoaded: '${carlos:forJavaScript(csAnnounceLoaded)}',
                announceEmpty: '${carlos:forJavaScript(csAnnounceEmpty)}',
                announceNoAccess: '${carlos:forJavaScript(csAnnounceNoAccess)}',
                announceError: '${carlos:forJavaScript(csAnnounceError)}',
                announceChanged: '${carlos:forJavaScript(csAnnounceChanged)}',
                countOf: '${carlos:forJavaScript(csCountOf)}',
                countTitle: '${carlos:forJavaScript(csCountTitle)}',
                moreHover: '${carlos:forJavaScript(csMoreHover)}',
                moreClick: '${carlos:forJavaScript(csMoreClick)}',
                showLess: '${carlos:forJavaScript(csShowLess)}',
                searchNoMatch: '${carlos:forJavaScript(csSearchNoMatch)}',
                searchFound: '${carlos:forJavaScript(csSearchFound)}',
                searchNone: '${carlos:forJavaScript(csSearchNone)}',
                searchKeepTyping: '${carlos:forJavaScript(csSearchKeepTyping)}',
                searchFoundBoth: '${carlos:forJavaScript(csSearchFoundBoth)}',
                searchSearching: '${carlos:forJavaScript(csSearchSearching)}',
                notesFound: '${carlos:forJavaScript(csNotesFound)}',
                notesFoundSome: '${carlos:forJavaScript(csNotesFoundSome)}',
                notesNone: '${carlos:forJavaScript(csNotesNone)}',
                notesLoading: '${carlos:forJavaScript(csNotesLoading)}',
                notesNotShown: '${carlos:forJavaScript(csNotesNotShown)}',
                notesFailed: '${carlos:forJavaScript(csNotesFailed)}',
                edit: {
                    settings: '${carlos:forJavaScript(csEdit_settings)}',
                    dragHint: '${carlos:forJavaScript(csEdit_dragHint)}',
                    dialogTitle: '${carlos:forJavaScript(csEdit_dialogTitle)}',
                    column: '${carlos:forJavaScript(csEdit_column)}',
                    columnTop: '${carlos:forJavaScript(csEdit_columnTop)}',
                    columnLeft: '${carlos:forJavaScript(csEdit_columnLeft)}',
                    columnRight: '${carlos:forJavaScript(csEdit_columnRight)}',
                    position: '${carlos:forJavaScript(csEdit_position)}',
                    moveUp: '${carlos:forJavaScript(csEdit_moveUp)}',
                    moveDown: '${carlos:forJavaScript(csEdit_moveDown)}',
                    positionOf: '${carlos:forJavaScript(csEdit_positionOf)}',
                    shows: '${carlos:forJavaScript(csEdit_shows)}',
                    modeAuto: '${carlos:forJavaScript(csEdit_modeAuto)}',
                    modeAlways: '${carlos:forJavaScript(csEdit_modeAlways)}',
                    modeTuck: '${carlos:forJavaScript(csEdit_modeTuck)}',
                    modeOff: '${carlos:forJavaScript(csEdit_modeOff)}',
                    rows: '${carlos:forJavaScript(csEdit_rows)}',
                    rowsHelp: '${carlos:forJavaScript(csEdit_rowsHelp)}',
                    noLimit: '${carlos:forJavaScript(csEdit_noLimit)}',
                    noLimitHelp: '${carlos:forJavaScript(csEdit_noLimitHelp)}',
                    sizes: '${carlos:forJavaScript(csEdit_sizes)}',
                    leftWidth: '${carlos:forJavaScript(csEdit_leftWidth)}',
                    rightWidth: '${carlos:forJavaScript(csEdit_rightWidth)}',
                    widthHelp: '${carlos:forJavaScript(csEdit_widthHelp)}',
                    topRows: '${carlos:forJavaScript(csEdit_topRows)}',
                    topRowsHelp: '${carlos:forJavaScript(csEdit_topRowsHelp)}',
                    topColumns: '${carlos:forJavaScript(csEdit_topColumns)}',
                    topColumnsHelp: '${carlos:forJavaScript(csEdit_topColumnsHelp)}',
                    resetSizes: '${carlos:forJavaScript(csEdit_resetSizes)}',
                    keep: '${carlos:forJavaScript(csEdit_keep)}',
                    discard: '${carlos:forJavaScript(csEdit_discard)}',
                    forChartOnly: '${carlos:forJavaScript(csEdit_forChartOnly)}',
                    keptSaved: '${carlos:forJavaScript(csEdit_keptSaved)}',
                    discarded: '${carlos:forJavaScript(csEdit_discarded)}',
                    asText: '${carlos:forJavaScript(csEdit_asText)}',
                    asTextHelp: '${carlos:forJavaScript(csEdit_asTextHelp)}',
                    copy: '${carlos:forJavaScript(csEdit_copy)}',
                    copied: '${carlos:forJavaScript(csEdit_copied)}',
                    copyFailed: '${carlos:forJavaScript(csEdit_copyFailed)}',
                    useText: '${carlos:forJavaScript(csEdit_useText)}',
                    notJson: '${carlos:forJavaScript(csEdit_notJson)}',
                    textRefused: '${carlos:forJavaScript(csEdit_textRefused)}',
                    textUsed: '${carlos:forJavaScript(csEdit_textUsed)}',
                    columnsShown: '${carlos:forJavaScript(csEdit_columnsShown)}',
                    columnsHelp: '${carlos:forJavaScript(csEdit_columnsHelp)}',
                    columnOff: '${carlos:forJavaScript(csEdit_columnOff)}',
                    handleLeft: '${carlos:forJavaScript(csEdit_handleLeft)}',
                    handleRight: '${carlos:forJavaScript(csEdit_handleRight)}',
                    handleTop: '${carlos:forJavaScript(csEdit_handleTop)}',
                    handleHint: '${carlos:forJavaScript(csEdit_handleHint)}',
                    percent: '${carlos:forJavaScript(csEdit_percent)}',
                    rowsValue: '${carlos:forJavaScript(csEdit_rowsValue)}',
                    addToHeader: '${carlos:forJavaScript(csEdit_addToHeader)}',
                    headerRow: '${carlos:forJavaScript(csEdit_headerRow)}',
                    headerRowLabel: '${carlos:forJavaScript(csEdit_headerRowLabel)}',
                    headerPatient: '${carlos:forJavaScript(csEdit_headerPatient)}',
                    headerControls: '${carlos:forJavaScript(csEdit_headerControls)}',
                    headerAdded: '${carlos:forJavaScript(csEdit_headerAdded)}',
                    headerRemoved: '${carlos:forJavaScript(csEdit_headerRemoved)}',
                    headerAddPicked: '${carlos:forJavaScript(csEdit_headerAddPicked)}',
                    colour: '${carlos:forJavaScript(csEdit_colour)}',
                    colourDefault: '${carlos:forJavaScript(csEdit_colourDefault)}',
                    bold: '${carlos:forJavaScript(csEdit_bold)}',
                    textSize: '${carlos:forJavaScript(csEdit_textSize)}',
                    textSm: '${carlos:forJavaScript(csEdit_textSm)}',
                    textMd: '${carlos:forJavaScript(csEdit_textMd)}',
                    textLg: '${carlos:forJavaScript(csEdit_textLg)}',
                    textXl: '${carlos:forJavaScript(csEdit_textXl)}',
                    resetBox: '${carlos:forJavaScript(csEdit_resetBox)}',
                    close: '${carlos:forJavaScript(csEdit_close)}',
                    resetLayout: '${carlos:forJavaScript(csEdit_resetLayout)}',
                    saveClinic: '${carlos:forJavaScript(csEdit_saveClinic)}',
                    confirmClinic: '${carlos:forJavaScript(csEdit_confirmClinic)}',
                    saving: '${carlos:forJavaScript(csEdit_saving)}',
                    saved: '${carlos:forJavaScript(csEdit_saved)}',
                    saveFailed: '${carlos:forJavaScript(csEdit_saveFailed)}',
                    clinicSaved: '${carlos:forJavaScript(csEdit_clinicSaved)}',
                    resetDone: '${carlos:forJavaScript(csEdit_resetDone)}',
                    edited: '${carlos:forJavaScript(csEdit_edited)}',
                    topFull: '${carlos:forJavaScript(csEdit_topFull)}',
                    addWidget: '${carlos:forJavaScript(csEdit_addWidget)}',
                    editLayout: '${carlos:forJavaScript(csEdit_editLayout)}',
                    resetClinic: '${carlos:forJavaScript(csEdit_resetClinic)}',
                    confirmResetClinic: '${carlos:forJavaScript(csEdit_confirmResetClinic)}',
                    preset: '${carlos:forJavaScript(csEdit_preset)}',
                    confirmPreset: '${carlos:forJavaScript(csEdit_confirmPreset)}',
                    presetDone: '${carlos:forJavaScript(csEdit_presetDone)}',
                    clinicResetDone: '${carlos:forJavaScript(csEdit_clinicResetDone)}',
                    doneEditing: '${carlos:forJavaScript(csEdit_doneEditing)}',
                    editingOn: '${carlos:forJavaScript(csEdit_editingOn)}',
                    widgetType: '${carlos:forJavaScript(csEdit_widgetType)}',
                    widgetLatest: '${carlos:forJavaScript(csEdit_widgetLatest)}',
                    widgetFindings: '${carlos:forJavaScript(csEdit_widgetFindings)}',
                    widgetLinks: '${carlos:forJavaScript(csEdit_widgetLinks)}',
                    widgetOcean: '${carlos:forJavaScript(csEdit_widgetOcean)}',
                    widgetPhotos: '${carlos:forJavaScript(csEdit_widgetPhotos)}',
                    widgetTitle: '${carlos:forJavaScript(csEdit_widgetTitle)}',
                    widgetSearch: '${carlos:forJavaScript(csEdit_widgetSearch)}',
                    widgetChoices: '${carlos:forJavaScript(csEdit_widgetChoices)}',
                    widgetNone: '${carlos:forJavaScript(csEdit_widgetNone)}',
                    widgetLoading: '${carlos:forJavaScript(csEdit_widgetLoading)}',
                    widgetOptionsFailed: '${carlos:forJavaScript(csEdit_widgetOptionsFailed)}',
                    widgetPickOne: '${carlos:forJavaScript(csEdit_widgetPickOne)}',
                    widgetAdd: '${carlos:forJavaScript(csEdit_widgetAdd)}',
                    cancel: '${carlos:forJavaScript(csEdit_cancel)}',
                    removeWidget: '${carlos:forJavaScript(csEdit_removeWidget)}',
                    widgetRemoved: '${carlos:forJavaScript(csEdit_widgetRemoved)}'
                },
                titles: {
                    allergies: '${carlos:forJavaScript(csTitleAllergies)}',
                    medications: '${carlos:forJavaScript(csTitleMedications)}',
                    preventions: '${carlos:forJavaScript(csTitlePreventions)}',
                    documents: '${carlos:forJavaScript(csTitleDocuments)}',
                    labs: '${carlos:forJavaScript(csTitleLabs)}',
                    ticklers: '${carlos:forJavaScript(csTitleTicklers)}',
                    measurements: '${carlos:forJavaScript(csTitleMeasurements)}',
                    consultations: '${carlos:forJavaScript(csTitleConsultations)}',
                    forms: '${carlos:forJavaScript(csTitleForms)}',
                    eforms: '${carlos:forJavaScript(csTitleEForms)}',
                    socialHistory: '${carlos:forJavaScript(csTitleSocialHistory)}',
                    medicalHistory: '${carlos:forJavaScript(csTitleMedicalHistory)}',
                    concerns: '${carlos:forJavaScript(csTitleConcerns)}',
                    reminders: '${carlos:forJavaScript(csTitleReminders)}',
                    familyHistory: '${carlos:forJavaScript(csTitleFamilyHistory)}',
                    otherMeds: '${carlos:forJavaScript(csTitleOtherMeds)}',
                    riskFactors: '${carlos:forJavaScript(csTitleRiskFactors)}',
                    familyDoctor: '${carlos:forJavaScript(csTitleFamilyDoctor)}',
                    messenger: '${carlos:forJavaScript(csTitleMessenger)}',
                    hrm: '${carlos:forJavaScript(csTitleHrm)}',
                    diseaseRegistry: '${carlos:forJavaScript(csTitleDiseaseRegistry)}',
                    unresolvedIssues: '${carlos:forJavaScript(csTitleUnresolvedIssues)}',
                    resolvedIssues: '${carlos:forJavaScript(csTitleResolvedIssues)}',
                    dsAlerts: '${carlos:forJavaScript(csTitleDsAlerts)}',
                    careTeam: '${carlos:forJavaScript(csTitleCareTeam)}'
                },
                flags: {
                    ABNORMAL: '${carlos:forJavaScript(csFlagAbnormal)}',
                    URGENT: '${carlos:forJavaScript(csFlagUrgent)}',
                    UNREAD: '${carlos:forJavaScript(csFlagUnread)}',
                    OVERDUE: '${carlos:forJavaScript(csFlagOverdue)}',
                    HIGH_PRIORITY: '${carlos:forJavaScript(csFlagHighPriority)}',
                    NO_REPORT: '${carlos:forJavaScript(csFlagNoReport)}'
                },
                // Row details (RowBlockDto.Detail): a label per key, and names for coded values.
                details: {
                    service: '${carlos:forJavaScript(csDetail_service)}',
                    consultant: '${carlos:forJavaScript(csDetail_consultant)}',
                    consultStatus: '${carlos:forJavaScript(csDetail_consultStatus)}',
                    urgency: '${carlos:forJavaScript(csDetail_urgency)}',
                    appointment: '${carlos:forJavaScript(csDetail_appointment)}',
                    form: '${carlos:forJavaScript(csDetail_form)}',
                    subject: '${carlos:forJavaScript(csDetail_subject)}',
                    discipline: '${carlos:forJavaScript(csDetail_discipline)}',
                    orderedBy: '${carlos:forJavaScript(csDetail_orderedBy)}',
                    type: '${carlos:forJavaScript(csDetail_type)}',
                    source: '${carlos:forJavaScript(csDetail_source)}',
                    priority: '${carlos:forJavaScript(csDetail_priority)}',
                    assignedTo: '${carlos:forJavaScript(csDetail_assignedTo)}',
                    createdBy: '${carlos:forJavaScript(csDetail_createdBy)}'
                },
                detailCodes: {
                    consultStatus: { '1': '${carlos:forJavaScript(csCode_consultStatus_1)}', '2': '${carlos:forJavaScript(csCode_consultStatus_2)}', '3': '${carlos:forJavaScript(csCode_consultStatus_3)}', '4': '${carlos:forJavaScript(csCode_consultStatus_4)}', '5': '${carlos:forJavaScript(csCode_consultStatus_5)}' },
                    urgency: { '1': '${carlos:forJavaScript(csCode_urgency_1)}', '2': '${carlos:forJavaScript(csCode_urgency_2)}', '3': '${carlos:forJavaScript(csCode_urgency_3)}' }
                },
                prevention: {
                    DUE: '${carlos:forJavaScript(csPrevDue)}',
                    TIMING_REVIEW: '${carlos:forJavaScript(csPrevTimingReview)}',
                    UP_TO_DATE: '${carlos:forJavaScript(csPrevUpToDate)}',
                    DECLINED: '${carlos:forJavaScript(csPrevDeclined)}',
                    INELIGIBLE: '${carlos:forJavaScript(csPrevIneligible)}',
                    PENDING: '${carlos:forJavaScript(csPrevPending)}',
                    NOT_DOCUMENTED: '${carlos:forJavaScript(csPrevNotDocumented)}'
                },
                medication: {
                    longTerm: '${carlos:forJavaScript(csMedLongTerm)}',
                    expiringSoon: '${carlos:forJavaScript(csMedExpiringSoon)}',
                    expired: '${carlos:forJavaScript(csMedExpired)}',
                    discontinued: '${carlos:forJavaScript(csMedDiscontinued)}',
                    external: '${carlos:forJavaScript(csMedExternal)}'
                },
                severity: {
                    severe: '${carlos:forJavaScript(csSevSevere)}',
                    moderate: '${carlos:forJavaScript(csSevModerate)}',
                    mild: '${carlos:forJavaScript(csSevMild)}',
                    none: '${carlos:forJavaScript(csSevNone)}',
                    unknown: '${carlos:forJavaScript(csSevUnknown)}'
                }
            }
        });
    });
</script>
</body>
</html>
