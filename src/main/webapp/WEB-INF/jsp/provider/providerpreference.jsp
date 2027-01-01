<%--
    SPDX-License-Identifier: GPL-3.0-or-later

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    Originally written for the Department of Family Medicine, McMaster University.
    Now maintained by the CARLOS EMR Project.
    https://github.com/carlos-emr/carlos

--%>
<%--
    Provider Preferences - Consolidated Single-Page View

    Displays all provider preferences in a single Bootstrap 5 accordion layout,
    themed to match the CARLOS EMR schedule page (navy blue #486ebd header, clean
    clinical styling). Uses FontAwesome icons for visual clarity.

    One Save button stores all of them. Only what needs a page of its own (password, signature,
    printers, lab windows) is a link.

    Data flow:
      - Reads: ${page} (ProviderPreferenceViewModel) + UserProperty map (bulk-loaded)
      - Saves: POST to ProviderPreferencesController, whose service stores all fields or none
      - One field auto-saves via AJAX: rxInteractionWarningLevel

    @since 2002 (original), redesigned 2026-02-14 for consolidated single-page view
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="utf-8">
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <title><fmt:message key="provider.providerpreference.pageTitle"/></title>

    <style>
        /* ─── Colour palette matched to CARLOS schedule page ─── */
        :root {
            --carlos-navy: #486ebd;          /* Primary brand colour from schedule header */
            --carlos-navy-dark: #3a5a9e;     /* Darker shade for hover/active states */
            --carlos-navy-light: #5a7ec8;    /* Lighter shade for gradients */
            --carlos-blue: #3EA4E1;          /* Accent blue from schedule time slots */
            --carlos-teal: #00A488;          /* Teal accent from schedule */
            --carlos-text: #00283c;          /* Dark blue text from schedule links */
            --carlos-text-secondary: #475569;
            --carlos-bg: #f0f4f8;            /* Light cool grey page background */
            --carlos-input-bg: #F4EaD7;      /* Cream input background from schedule */
            --carlos-input-border: #0097cf;  /* Cyan border from schedule inputs */
            --carlos-border: #d5dce6;
            --carlos-card-bg: #ffffff;
        }

        /* ─── Base layout ─── */
        body {
            background: var(--carlos-bg);
            font-family: "Helvetica Neue", Helvetica, Arial, sans-serif;
            font-size: 13px;
            color: var(--carlos-text);
            margin: 0;
            padding: 0;
        }

        /* ─── Sticky header bar ─── */
        .pref-header {
            background: var(--carlos-navy);
            color: #fff;
            padding: 10px 20px;
            position: sticky;
            top: 0;
            z-index: 100;
            display: flex;
            align-items: center;
            justify-content: space-between;
            box-shadow: 0 2px 4px rgba(0,0,0,.15);
        }
        .pref-header h1 {
            font-size: 15px;
            margin: 0;
            font-weight: 600;
            letter-spacing: .3px;
        }
        .pref-header h1 i { margin-right: 8px; opacity: .85; }
        .pref-header .header-hint {
            font-size: 11px;
            opacity: .7;
        }

        /* ─── Main scrollable body ─── */
        .pref-body {
            padding: 12px 14px 80px 14px;
            max-width: 100%;
        }

        /* ─── Accordion styling (matching schedule page feel) ─── */
        .accordion-item {
            border: 1px solid var(--carlos-border);
            margin-bottom: 6px;
            border-radius: 6px !important;
            overflow: hidden;
        }
        .accordion-button {
            font-size: 13px;
            font-weight: 600;
            padding: 10px 16px;
            color: var(--carlos-text);
            background: var(--carlos-card-bg);
        }
        .accordion-button i.section-icon {
            width: 22px;
            text-align: center;
            margin-right: 10px;
            color: var(--carlos-navy);
            font-size: 14px;
        }
        .accordion-button:not(.collapsed) {
            background: #e8eef7;
            color: var(--carlos-navy-dark);
            box-shadow: none;
        }
        .accordion-button:not(.collapsed) i.section-icon {
            color: var(--carlos-navy-dark);
        }
        .accordion-button:focus {
            box-shadow: 0 0 0 2px rgba(72, 110, 189, .25);
        }
        .accordion-button::after {
            /* Adjust chevron icon to approximate brand colour */
            filter: hue-rotate(200deg) brightness(0.7);
        }
        .accordion-body {
            padding: 10px 16px 14px 16px;
            background: var(--carlos-card-bg);
        }

        /* ─── Preference rows (label + value pairs) ─── */
        .pref-row {
            display: flex;
            align-items: center;
            padding: 6px 0;
            border-bottom: 1px solid #f0f3f7;
            gap: 10px;
        }
        .pref-row:last-child { border-bottom: 0; }
        .pref-row.align-top { align-items: flex-start; padding-top: 8px; }

        .pref-label {
            flex: 0 0 42%;
            font-weight: 500;
            color: var(--carlos-text);
            font-size: 12px;
            line-height: 1.4;
        }
        .pref-value { flex: 1; }

        /* ─── Yes/No radio pairs (eChart section, OSCAR 19 layout) ─── */
        .pref-yesno {
            display: inline-flex;
            align-items: center;
            gap: 4px;
            margin-right: 18px;
            font-size: 12px;
            cursor: pointer;
        }
        .pref-yesno input[type="radio"] { cursor: pointer; margin: 0; }
        .echart-intro { margin: 0 0 6px 0; }

        /* ─── Form inputs (schedule page cream style) ─── */
        .pref-input {
            font-size: 12px;
            padding: 4px 8px;
            background: var(--carlos-input-bg);
            border: 1px solid var(--carlos-input-border);
            border-radius: 4px;
            color: var(--carlos-text);
            width: 100%;
            max-width: 280px;
            transition: border-color .15s, box-shadow .15s;
        }
        .pref-input:focus {
            border-color: var(--carlos-navy);
            outline: none;
            box-shadow: 0 0 0 2px rgba(72, 110, 189, .2);
            background: #fff;
        }
        select.pref-input { cursor: pointer; }

        /* Size variants */
        .input-xs { max-width: 70px !important; }
        .form-control-sm { max-width: 120px !important; }
        .input-md { max-width: 200px !important; }

        /* ─── Toggle switches ─── */
        .form-check-input {
            width: 2.4em;
            height: 1.2em;
            cursor: pointer;
            border: 1px solid #b0bec5;
        }
        .form-check-input:checked {
            background-color: var(--carlos-navy);
            border-color: var(--carlos-navy);
        }
        .form-check-input:focus {
            box-shadow: 0 0 0 2px rgba(72, 110, 189, .25);
        }

        /* ─── Colour picker ─── */
        input[type="color"] {
            width: 44px;
            height: 30px;
            padding: 2px;
            border: 1px solid var(--carlos-input-border);
            border-radius: 4px;
            cursor: pointer;
            background: var(--carlos-input-bg);
        }

        /* ─── Scrollable checkbox lists (encounter forms, eForms) ─── */
        .scroll-box {
            max-height: 140px;
            overflow-y: auto;
            border: 1px solid var(--carlos-border);
            border-radius: 4px;
            padding: 6px 8px;
            background: #fafbfc;
        }
        .scroll-box label {
            display: block;
            font-size: 12px;
            padding: 2px 4px;
            cursor: pointer;
            white-space: nowrap;
            border-radius: 3px;
        }
        .scroll-box label:hover { background: #e8eef7; }
        .scroll-box input[type="checkbox"] { margin-right: 6px; }

        /* ─── External link chips (Account & Advanced) ─── */
        .pref-links {
            display: flex;
            flex-wrap: wrap;
            gap: 6px;
        }
        .pref-link {
            display: inline-flex;
            align-items: center;
            gap: 6px;
            padding: 5px 12px;
            background: #e8eef7;
            border: 1px solid var(--carlos-border);
            border-radius: 4px;
            color: var(--carlos-navy);
            text-decoration: none;
            font-size: 12px;
            font-weight: 500;
            cursor: pointer;
            transition: background .15s, color .15s;
        }
        .pref-link:hover {
            background: var(--carlos-navy);
            color: #fff;
            border-color: var(--carlos-navy);
        }
        .pref-link i { font-size: 11px; }

        /* ─── Quick links table ─── */
        .ql-table { width: 100%; }
        .ql-table td {
            padding: 3px 6px;
            border: none;
            font-size: 12px;
            vertical-align: middle;
        }

        /* ─── Sticky footer bar ─── */
        .footer-bar {
            position: sticky;
            bottom: 0;
            background: #fff;
            border-top: 2px solid var(--carlos-navy);
            padding: 10px 20px;
            text-align: center;
            z-index: 100;
            box-shadow: 0 -2px 6px rgba(0,0,0,.08);
        }
        .btn-save {
            background: var(--carlos-navy);
            border: none;
            color: #fff;
            font-weight: 600;
            padding: 7px 28px;
            border-radius: 4px;
            font-size: 13px;
            letter-spacing: .3px;
        }
        .btn-save:hover { background: var(--carlos-navy-dark); color: #fff; }
        .btn-save i { margin-right: 6px; }
        .btn-close-pref {
            background: #e2e8f0;
            border: none;
            color: var(--carlos-text-secondary);
            font-weight: 500;
            padding: 7px 20px;
            border-radius: 4px;
            font-size: 13px;
        }
        .btn-close-pref:hover { background: #cbd5e1; color: var(--carlos-text); }
        .btn-close-pref i { margin-right: 6px; }

        /* ─── Utility classes ─── */
        .hint { font-size: 11px; color: #94a3b8; font-weight: 400; }
        .section-note {
            font-size: 11.5px;
            color: #64748b;
            margin-bottom: 8px;
            padding: 4px 0;
        }
        .section-note i { margin-right: 4px; }
        .badge-auto {
            display: inline-block;
            font-size: 10px;
            padding: 1px 6px;
            border-radius: 3px;
            background: var(--carlos-teal);
            color: #fff;
            font-weight: 500;
            margin-left: 6px;
            vertical-align: middle;
        }
    </style>
</head>
<body>
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
<form name="UPDATEPRE" method="post" action="${pageContext.request.contextPath}/provider/ViewProviderUpdatePreference">
<input type="hidden" name="color_template" value="deepblue">
<%-- Only this form carries every checkbox and list, so only it may save them (issue #6911).
     See ProviderPreferencesForm.whole(). --%>
<input type="hidden" name="fullPreferenceForm" value="1">
<input type="hidden" name="ticklerforproviderno" value="${carlos:forHtmlAttribute(page.settings.ticklerForProviderNo)}">

<%-- ═══════════════════════════════════════════════════════════════════════
     HEADER BAR - Sticky navy header matching the schedule page top bar
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="pref-header">
    <h1><i class="fas fa-cog"></i> <fmt:message key="provider.providerpreference.pageTitle"/></h1>
    <span class="header-hint"><i class="fas fa-info-circle"></i> <fmt:message key="provider.providerpreference.headerHint"/></span>
</div>

<div class="pref-body">
<div class="accordion" id="prefAccordion">

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 1: SCHEDULE & APPOINTMENTS
     Core scheduling parameters: hours, interval, groups, encounter forms
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button" type="button"
                data-bs-toggle="collapse" data-bs-target="#secSchedule" aria-expanded="true" aria-controls="secSchedule">
            <i class="fas fa-calendar-alt section-icon"></i> <fmt:message key="provider.providerpreference.section.schedule"/>
        </button>
    </h2>
    <div id="secSchedule" class="accordion-collapse collapse show" data-bs-parent="#prefAccordion">
        <div class="accordion-body">

            <%-- Schedule time range --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.startHour"/> <span class="hint"><fmt:message key="provider.providerpreference.hint.hours023"/></span></div>
                <div class="pref-value">
                    <input type="text" name="start_hour" value="${carlos:forHtmlAttribute(page.startHour)}"
                           class="pref-input input-xs" maxlength="2">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.endHour"/> <span class="hint"><fmt:message key="provider.providerpreference.hint.hours023"/></span></div>
                <div class="pref-value">
                    <input type="text" name="end_hour" value="${carlos:forHtmlAttribute(page.endHour)}"
                           class="pref-input input-xs" maxlength="2">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.period"/> <span class="hint"><fmt:message key="provider.providerpreference.hint.minPerSlot"/></span></div>
                <div class="pref-value">
                    <input type="text" name="every_min" value="${carlos:forHtmlAttribute(page.everyMin)}"
                           class="pref-input input-xs" maxlength="2">
                </div>
            </div>

            <%-- Provider group assignment --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.groupNo"/></div>
                <div class="pref-value" style="display:flex; align-items:center; gap:8px;">
                    <input type="text" name="mygroup_no" value="${carlos:forHtmlAttribute(page.groupNo)}"
                           class="pref-input form-select-sm" maxlength="10">
                    <a href="${pageContext.request.contextPath}/provider/ViewProviderDisplayMyGroup" class="pref-link" target="_blank" rel="noopener noreferrer">
                        <i class="fas fa-users"></i> <fmt:message key="provider.providerpreference.link.viewGroups"/>
                    </a>
                </div>
            </div>

            <%-- Week view weekend toggle --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.showWeekendsWeekView"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="schedule.week_view_weekends"
                           value="true"${page.settings.weekendsEnabled ? ' checked' : ''}>
                </div>
            </div>

            <%-- Schedule Workspace (#7452). ProviderPreferencesForm takes these choices from the full form
                 only, and each only when it differs from the value shown (the *_shown fields), so an
                 older page never undoes a choice made since. "Clinic default" clears the provider's own
                 choice. A login the workspace would refuse is not offered it; its page posts neither
                 value, which leaves both stored choices as they are. --%>
            <c:if test="${page.access.scheduleWorkspaceOffered}">
            <div class="pref-row">
                <div class="pref-label" id="schedule_open_workspace-label"><fmt:message key="provider.providerpreference.label.scheduleWorkspace"/>:
                    <span class="hint"><fmt:message key="provider.providerpreference.hint.scheduleWorkspace"/></span></div>
                <div class="pref-value" role="radiogroup" aria-labelledby="schedule_open_workspace-label">
                    <input type="hidden" name="schedule_open_workspace_shown" value="${carlos:forHtmlAttribute(page.options.scheduleWorkspaceChoice)}">
                    <label class="pref-yesno" for="schedule_open_workspace-clinic"><input type="radio" id="schedule_open_workspace-clinic"
                           name="schedule_open_workspace" value="clinicDefault"${page.options.scheduleWorkspaceChoice == 'clinicDefault' ? ' checked' : ''}> <fmt:message key="provider.providerpreference.echart.chartspaceLayoutClinicDefault"/>
                        (<fmt:message key="${page.options.scheduleWorkspaceClinicDefault ? 'global.yes' : 'global.no'}"/>)</label>
                    <label class="pref-yesno" for="schedule_open_workspace-true"><input type="radio" id="schedule_open_workspace-true"
                           name="schedule_open_workspace" value="true"${page.options.scheduleWorkspaceChoice == 'true' ? ' checked' : ''}> <fmt:message key="global.yes"/></label>
                    <label class="pref-yesno" for="schedule_open_workspace-false"><input type="radio" id="schedule_open_workspace-false"
                           name="schedule_open_workspace" value="false"${page.options.scheduleWorkspaceChoice == 'false' ? ' checked' : ''}> <fmt:message key="global.no"/></label>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label" id="schedule_confirm_risky_drag-label"><fmt:message key="provider.providerpreference.label.scheduleConfirmRiskyDrag"/>:
                    <span class="hint"><fmt:message key="provider.providerpreference.hint.scheduleConfirmRiskyDrag"/></span></div>
                <div class="pref-value" role="radiogroup" aria-labelledby="schedule_confirm_risky_drag-label">
                    <input type="hidden" name="schedule_confirm_risky_drag_shown" value="${carlos:forHtmlAttribute(page.options.scheduleConfirmRiskyDrag)}">
                    <label class="pref-yesno" for="schedule_confirm_risky_drag-true"><input type="radio" id="schedule_confirm_risky_drag-true"
                           name="schedule_confirm_risky_drag" value="true"${page.options.scheduleConfirmRiskyDrag ? ' checked' : ''}> <fmt:message key="global.yes"/></label>
                    <label class="pref-yesno" for="schedule_confirm_risky_drag-false"><input type="radio" id="schedule_confirm_risky_drag-false"
                           name="schedule_confirm_risky_drag" value="false"${page.options.scheduleConfirmRiskyDrag ? '' : ' checked'}> <fmt:message key="global.no"/></label>
                </div>
            </div>
            </c:if>

            <%-- Link name display length on appointment screen --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.linkNameDisplayLength"/></div>
                <div class="pref-value">
                    <input type="text" name="appointmentScreenFormsNameDisplayLength"
                           value="${carlos:forHtmlAttribute(page.linkNameLength)}"
                           class="pref-input input-xs">
                </div>
            </div>

            <%-- Encounter forms available on appointment screen --%>
            <div class="pref-row align-top">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.encounterFormsAppointments"/></div>
                <div class="pref-value">
                    <div class="scroll-box"><c:forEach var="choice" items="${page.encounterForms}">
                        <label><input type="checkbox" name="encounterFormName" value="${carlos:forHtmlAttribute(choice.value)}"${choice.ticked ? ' checked' : ''}>
                            ${carlos:forHtmlContent(choice.name)}</label></c:forEach>
                    </div>
                </div>
            </div>

            <%-- eForms available on appointment screen.
                 Unlike encounter forms (which match by name), eForms match by numeric ID
                 against the provider's saved EformLink collection. --%>
            <div class="pref-row align-top">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.eFormsAppointments"/></div>
                <div class="pref-value">
                    <div class="scroll-box"><c:forEach var="choice" items="${page.eForms}">
                        <label><input type="checkbox" name="eformId" value="${carlos:forHtmlAttribute(choice.value)}"${choice.ticked ? ' checked' : ''}>
                            ${carlos:forHtmlContent(choice.name)}</label></c:forEach>
                    </div>
                </div>
            </div>

            <%-- Quick links shown on the appointment screen. The inputs have no maxlength: a browser
                 clips a pasted address to it without a word. addQuickLink() and the server refuse a
                 name or an address that is too long. --%>
            <div class="pref-row align-top">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.quickLinks"/></div>
                <fmt:message key="provider.providerpreference.quickLinks.remove" var="_qlRemoveLabel"/>
                <div class="pref-value">
                    <div class="scroll-box" style="max-height:100px; margin-bottom:6px"><c:forEach var="link" items="${page.quickLinks}">
                        <div style="padding:2px 0">
                            <input type="button" value="${carlos:forHtmlAttribute(_qlRemoveLabel)}"
                                   class="btn btn-sm btn-outline-danger"
                                   style="font-size:10px; padding:1px 6px"
                                   data-remove-quick-link="${carlos:forHtmlAttribute(link.name)}">
                            <strong>${carlos:forHtmlContent(link.name)}</strong>:
                            ${carlos:forHtmlContent(link.url)}
                        </div></c:forEach>
                    </div>
                    <table class="ql-table">
                        <tr>
                            <td style="width:50px"><label for="quickLinkName"><fmt:message key="provider.providerpreference.quickLinks.name"/></label></td>
                            <td><input type="text" name="quickLinkName" id="quickLinkName" class="pref-input" style="max-width:200px"
                                       data-longest="${carlos:forHtmlAttribute(page.options.quickLinkNameMaxLength)}"></td>
                        </tr>
                        <tr>
                            <td><label for="quickLinkUrl"><fmt:message key="provider.providerpreference.quickLinks.url"/></label></td>
                            <td>
                                <input type="text" name="quickLinkUrl" id="quickLinkUrl" class="pref-input" style="max-width:200px"
                                       data-longest="${carlos:forHtmlAttribute(page.options.quickLinkUrlMaxLength)}">
                                <span class="hint">(tokens: &#36;{contextPath} &#36;{demographicId} &#36;{appointmentId} &#36;{providerId} &#36;{providerOhip} &#36;{demographicHin} &#36;{demographicVer})</span>
                            </td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>
                                <button type="button" class="btn btn-sm mt-1"
                                        style="background:var(--carlos-navy); color:#fff; font-size:11px"
                                        data-pref-action="addQuickLink">
                                    <i class="fas fa-plus"></i> <fmt:message key="provider.providerpreference.quickLinks.addLink"/>
                                </button>
                            </td>
                        </tr>
                    </table>
                </div>
            </div>

        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 2: CONTACT INFORMATION
     Address and phone for prescriptions and consult letters
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secContact" aria-expanded="false" aria-controls="secContact">
            <i class="fas fa-address-card section-icon"></i> <fmt:message key="provider.providerpreference.section.contact"/>
        </button>
    </h2>
    <div id="secContact" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <div class="section-note">
                <i class="fas fa-info-circle"></i>
                <fmt:message key="provider.providerpreference.contact.sectionNote"/>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.address"/></div>
                <div class="pref-value">
                    <input type="text" name="rxAddress" class="pref-input"
                           value="${carlos:forHtmlAttribute(page.settings.rxAddress)}">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.city"/></div>
                <div class="pref-value">
                    <input type="text" name="rxCity" class="pref-input"
                           value="${carlos:forHtmlAttribute(page.settings.rxCity)}">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.province"/></div>
                <div class="pref-value">
                    <input type="text" name="rxProvince" class="pref-input form-select-sm"
                           value="${carlos:forHtmlAttribute(page.settings.rxProvince)}">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.postalCode"/></div>
                <div class="pref-value">
                    <input type="text" name="rxPostal" class="pref-input form-select-sm"
                           value="${carlos:forHtmlAttribute(page.settings.rxPostal)}">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><label for="rxPhone"><fmt:message key="provider.providerpreference.label.phoneNumber"/></label> <span class="hint"><fmt:message key="provider.providerpreference.hint.phoneFormat"/></span></div>
                <div class="pref-value">
                    <input data-carlos-phone="phone" type="text" name="rxPhone" id="rxPhone" class="pref-input input-md"
                           value="${carlos:forHtmlAttribute(page.settings.rxPhone)}">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><label for="faxnumber"><fmt:message key="provider.providerpreference.label.faxNumber"/></label> <span class="hint"><fmt:message key="provider.providerpreference.hint.phoneFormat"/></span></div>
                <div class="pref-value">
                    <input data-carlos-phone="fax" type="text" name="faxnumber" id="faxnumber" class="pref-input input-md"
                           value="${carlos:forHtmlAttribute(page.settings.faxNum)}">
                </div>
            </div>
        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 3: PRESCRIPTIONS
     Rx page size, QR codes, interaction warnings, default quantities
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secRx" aria-expanded="false" aria-controls="secRx">
            <i class="fas fa-prescription-bottle-alt section-icon"></i> <fmt:message key="provider.providerpreference.section.prescriptions"/>
        </button>
    </h2>
    <div id="secRx" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <div class="pref-row">
                <div class="pref-label" id="carlosrx-label">CARLOS Rx</div>
                <div class="pref-value" role="radiogroup" aria-labelledby="carlosrx-label">
                    <input type="hidden" name="carlosrx.enabled_shown" value="${carlos:forHtmlAttribute(page.settings.carlosRxEnabled)}">
                    <label class="pref-yesno" for="carlosrx-true"><input type="radio" id="carlosrx-true"
                           name="carlosrx.enabled" value="true"${page.settings.carlosRxEnabled ? ' checked' : ''}> <fmt:message key="global.yes"/></label>
                    <label class="pref-yesno" for="carlosrx-false"><input type="radio" id="carlosrx-false"
                           name="carlosrx.enabled" value="false"${page.settings.carlosRxEnabled ? '' : ' checked'}> <fmt:message key="global.no"/></label>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.printQrCodesRx"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="prescriptionQrCodes" ${page.printsQrCodes ? 'checked' : ''}>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.rxPageSize"/></div>
                <div class="pref-value">
                    <select name="rx_page_size" class="pref-input form-select-sm">
                        <option value=""><fmt:message key="provider.providerpreference.option.default"/></option>
                        <option value="PageSize.A4"${page.settings.rxPageSize == 'PageSize.A4' ? ' selected' : ''}>A4</option>
                        <option value="PageSize.A6"${page.settings.rxPageSize == 'PageSize.A6' ? ' selected' : ''}>A6</option>
                    </select>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.showPatientDobRx"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="rx_show_patient_dob" value="yes"${page.settings.rxShowDob ? ' checked' : ''}>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.defaultRxQty"/></div>
                <div class="pref-value">
                    <input type="text" name="rx_default_quantity"
                           value="${carlos:forHtmlAttribute(page.settings.rxDefaultQty)}"
                           class="pref-input input-xs">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label">
                    <fmt:message key="provider.providerpreference.label.rxInteractionWarningLevel"/>
                    <span class="badge-auto"><fmt:message key="provider.providerpreference.badge.autoSave"/></span>
                </div>
                <div class="pref-value">
                    <select id="rxInteractionWarningLevel" class="pref-input input-md">
                        <option value="0"${page.settings.warningLevel == '0' ? ' selected' : ''}><fmt:message key="provider.providerpreference.rxWarning.notSpecified"/></option>
                        <option value="1"${page.settings.warningLevel == '1' ? ' selected' : ''}><fmt:message key="provider.providerpreference.rxWarning.low"/></option>
                        <option value="2"${page.settings.warningLevel == '2' ? ' selected' : ''}><fmt:message key="provider.providerpreference.rxWarning.medium"/></option>
                        <option value="3"${page.settings.warningLevel == '3' ? ' selected' : ''}><fmt:message key="provider.providerpreference.rxWarning.high"/></option>
                        <option value="4"${page.settings.warningLevel == '4' ? ' selected' : ''}><fmt:message key="provider.providerpreference.rxWarning.rxNone"/></option>
                    </select>
                </div>
            </div>

        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 4: CLINICAL SETTINGS
     Default sex, HC type, billing Dx, CPP, stale note dates
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secClinical" aria-expanded="false" aria-controls="secClinical">
            <i class="fas fa-stethoscope section-icon"></i> <fmt:message key="provider.providerpreference.section.clinical"/>
        </button>
    </h2>
    <div id="secClinical" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.defaultSex"/></div>
                <div class="pref-value">
                    <select name="default_sex" class="pref-input input-xs">
                        <option value="">--</option>
                        <option value="M"${page.settings.defaultSex == 'M' ? ' selected' : ''}>M</option>
                        <option value="F"${page.settings.defaultSex == 'F' ? ' selected' : ''}>F</option>
                    </select>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.defaultHcType"/></div>
                <div class="pref-value">
                    <select name="HC_Type" class="pref-input input-md">
                        <option value="">--</option>
                        <option value="AB"${page.settings.healthCardType == 'AB' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.ab"/></option>
                        <option value="BC"${page.settings.healthCardType == 'BC' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.bc"/></option>
                        <option value="MB"${page.settings.healthCardType == 'MB' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.mb"/></option>
                        <option value="NB"${page.settings.healthCardType == 'NB' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.nb"/></option>
                        <option value="NL"${page.settings.healthCardType == 'NL' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.nl"/></option>
                        <option value="NT"${page.settings.healthCardType == 'NT' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.nt"/></option>
                        <option value="NS"${page.settings.healthCardType == 'NS' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.ns"/></option>
                        <option value="NU"${page.settings.healthCardType == 'NU' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.nu"/></option>
                        <option value="ON"${page.settings.healthCardType == 'ON' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.on"/></option>
                        <option value="PE"${page.settings.healthCardType == 'PE' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.pe"/></option>
                        <option value="QC"${page.settings.healthCardType == 'QC' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.qc"/></option>
                        <option value="SK"${page.settings.healthCardType == 'SK' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.sk"/></option>
                        <option value="YT"${page.settings.healthCardType == 'YT' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.yt"/></option>
                        <option value="US"${page.settings.healthCardType == 'US' ? ' selected' : ''}><fmt:message key="provider.providerpreference.hcType.us"/></option>
                        <c:forEach var="state" items="${page.options.healthCardStates}">
                            <option value="${carlos:forHtmlAttribute(state)}"<c:if test="${state == page.settings.healthCardType}"> selected</c:if>>${carlos:forHtmlContent(state)}</option>
                        </c:forEach>
                        <%-- A stored value without an entry gets one of its own, here and in the lists below: the browser
                             would send the first entry instead, and saving something else would lose the value. --%>
                        <c:if test="${not empty page.settings.healthCardType and page.settings.healthCardType != 'US' and not page.options.healthCardProvinces.contains(page.settings.healthCardType) and not page.options.healthCardStates.contains(page.settings.healthCardType)}">
                            <option value="${carlos:forHtmlAttribute(page.settings.healthCardType)}" selected>${carlos:forHtmlContent(page.settings.healthCardType)}</option>
                        </c:if>
                    </select>
                </div>
            </div>
            <%-- Only the Ontario bill form reads this default. maxlength: ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH. --%>
            <c:if test="${not page.access.bcBillingRegion}">
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.defaultBillingDxCode"/></div>
                <div class="pref-value" style="display:flex; align-items:center; gap:8px;">
                    <input type="text" name="dxCode" id="dxCode"
                           value="${carlos:forHtmlAttribute(page.dxCode)}"
                           class="pref-input input-xs" maxlength="${carlos:forHtmlAttribute(page.options.defaultDxCodeMaxLength)}">
                    <button type="button" class="pref-link" data-bs-toggle="modal" data-bs-target="#dxSearchModal">
                        <i class="fas fa-search"></i> <fmt:message key="provider.providerpreference.btn.search"/>
                    </button>
                </div>
            </div>
            </c:if>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.cppSingleLine"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="cpp_single_line" value="yes"${page.settings.cppSingleLine ? ' checked' : ''}>
                </div>
            </div>

            <%-- Stale date controls for CME case notes.
                 "A" means show all notes; negative numbers (e.g., "-6") mean show only
                 notes from the last N months. Values 0-36 generate options "-0" to "-36"
                 ("-0" effectively shows no notes; "A" is typically the preferred default). --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.staleDateCaseNotes"/></div>
                <fmt:message key="provider.providerpreference.staleDate.months" var="_staleDateMonthsWord"/>
                <div class="pref-value">
                    <select name="cme_note_date" class="pref-input input-md">
                        <option value="A"${page.settings.staleNoteDate == 'A' ? ' selected' : ''}><fmt:message key="provider.providerpreference.staleDate.all"/></option>
                        <c:forEach begin="0" end="36" varStatus="m">
                            <c:set var="staleOpt" value="-${m.index}"/>
                            <option value="${staleOpt}"${page.settings.staleNoteDate == staleOpt ? ' selected' : ''}>${m.index} <carlos:encode value="${_staleDateMonthsWord}"/></option>
                        </c:forEach>
                    </select>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.staleDateFormat"/></div>
                <div class="pref-value">
                    <select name="cme_note_format" class="pref-input input-xs">
                        <option value="no"${page.settings.staleFormat == 'no' ? ' selected' : ''}><fmt:message key="provider.providerpreference.staleDate.no"/></option>
                        <option value="yes"${page.settings.staleFormat == 'yes' ? ' selected' : ''}><fmt:message key="provider.providerpreference.staleDate.yes"/></option>
                    </select>
                </div>
            </div>
        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 5: CONSULTATION
     Cutoff times, team warnings, paste format
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secConsult" aria-expanded="false" aria-controls="secConsult">
            <i class="fas fa-user-md section-icon"></i> <fmt:message key="provider.providerpreference.section.consultation"/>
        </button>
    </h2>
    <div id="secConsult" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.consultCutoff"/> <span class="hint"><fmt:message key="provider.consultationWarning.months"/></span></div>
                <div class="pref-value">
                    <input type="text" name="consultation_time_period_warning"
                           value="${carlos:forHtmlAttribute(page.settings.consultCutoff)}"
                           class="pref-input input-xs">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><label for="consultation_team_warning"><fmt:message key="provider.providerpreference.label.consultTeamWarning"/></label></div>
                <div class="pref-value">
                    <select name="consultation_team_warning" id="consultation_team_warning" class="pref-input input-md">
                        <option value=""><fmt:message key="provider.providerpreference.option.none"/></option>
                        <option value="-1"<c:if test="${page.settings.consultationTeam == '-1'}"> selected</c:if>><fmt:message key="provider.providerpreference.option.allTeams"/></option>
                        <c:forEach var="team" items="${page.options.teams}">
                            <option value="${carlos:forHtmlAttribute(team)}"<c:if test="${team == page.settings.consultationTeam}"> selected</c:if>>${carlos:forHtmlContent(team)}</option>
                        </c:forEach>
                        <c:if test="${not empty page.settings.consultationTeam and page.settings.consultationTeam != '-1' and not page.options.teams.contains(page.settings.consultationTeam)}">
                            <option value="${carlos:forHtmlAttribute(page.settings.consultationTeam)}" selected>${carlos:forHtmlContent(page.settings.consultationTeam)}</option>
                        </c:if>
                    </select>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><label for="workload_management"><fmt:message key="provider.providerpreference.label.workloadMgmt"/></label></div>
                <div class="pref-value">
                    <select name="workload_management" id="workload_management" class="pref-input input-md">
                        <option value=""><fmt:message key="provider.providerpreference.option.none"/></option>
                        <c:forEach var="form" items="${page.options.billingForms}">
                            <option value="${carlos:forHtmlAttribute(form.serviceType())}"<c:if test="${form.serviceType() == page.settings.workloadBillingForm}"> selected</c:if>>${carlos:forHtmlContent(form.serviceTypeName())}</option>
                        </c:forEach>
                        <c:if test="${not empty page.settings.workloadBillingForm and not page.options.billingFormCodes.contains(page.settings.workloadBillingForm)}">
                            <option value="${carlos:forHtmlAttribute(page.settings.workloadBillingForm)}" selected>${carlos:forHtmlContent(page.settings.workloadBillingForm)}</option>
                        </c:if>
                    </select>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.consultPasteFmt"/></div>
                <div class="pref-value">
                    <select name="consultation_req_paste_fmt" class="pref-input input-md">
                        <option value=""><fmt:message key="provider.providerpreference.option.default"/></option>
                        <option value="single"${page.settings.consultPasteFmt == 'single' ? ' selected' : ''}><fmt:message key="provider.providerpreference.pasteFmt.singleLine"/></option>
                        <option value="multi"${page.settings.consultPasteFmt == 'multi' ? ' selected' : ''}><fmt:message key="provider.providerpreference.pasteFmt.multiLine"/></option>
                    </select>
                </div>
            </div>
        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 6: DISPLAY & UI
     Provider colour, encounter window, document display, eDoc settings
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secDisplay" aria-expanded="false" aria-controls="secDisplay">
            <i class="fas fa-desktop section-icon"></i> <fmt:message key="provider.providerpreference.section.display"/>
        </button>
    </h2>
    <div id="secDisplay" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">

            <%-- Provider colour (managed via dedicated setProviderColour action) --%>
            <c:if test="${page.access.canEditProviderColour}">
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.setColour.msgProviderColour"/></div>
                <div class="pref-value">
                    <a href="${pageContext.request.contextPath}/setProviderColour" class="pref-link" target="_blank" rel="noopener noreferrer">
                        <i class="fas fa-palette" aria-hidden="true"></i> <fmt:message key="provider.setColour.title"/>
                    </a>
                </div>
            </div>
            </c:if>

            <%-- Encounter window sizing --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.encWinWidth"/> <span class="hint"><fmt:message key="provider.providerpreference.hint.px"/></span></div>
                <div class="pref-value">
                    <input type="text" name="encounterWindowWidth"
                           value="${carlos:forHtmlAttribute(page.settings.encWinWidth)}"
                           class="pref-input input-xs" placeholder="px">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.encWinHeight"/> <span class="hint"><fmt:message key="provider.providerpreference.hint.px"/></span></div>
                <div class="pref-value">
                    <input type="text" name="encounterWindowHeight"
                           value="${carlos:forHtmlAttribute(page.settings.encWinHeight)}"
                           class="pref-input input-xs" placeholder="px">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.maxEncWin"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="encounterWindowMaximize" value="yes"${page.settings.encWinMax ? ' checked' : ''}>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.scheduleNavigationMode"/></div>
                <div class="pref-value">
                    <%-- This is a single mode selector so the focused schedule shell
                         cannot accidentally enable the broader encounter-in-tabs behavior. --%>
                    <select name="schedule_navigation_mode" class="pref-input">
                        <option value="popup"${page.settings.scheduleNavigationMode == 'popup' ? ' selected' : ''}>
                            <fmt:message key="provider.providerpreference.scheduleNavigationMode.popup"/>
                        </option>
                        <option value="tab"${page.settings.scheduleNavigationMode == 'tab' ? ' selected' : ''}>
                            <fmt:message key="provider.providerpreference.scheduleNavigationMode.tab"/>
                        </option>
                        <option value="focused"${page.settings.scheduleNavigationMode == 'focused' ? ' selected' : ''}>
                            <fmt:message key="provider.providerpreference.scheduleNavigationMode.focused"/>
                        </option>
                    </select>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.quickChartSize"/> <span class="hint"><fmt:message key="provider.providerpreference.hint.px"/></span></div>
                <div class="pref-value">
                    <input type="text" name="quickChartSize"
                           value="${carlos:forHtmlAttribute(page.settings.quickChartSize)}"
                           class="pref-input input-xs" placeholder="px">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.maxPatientNameLen"/></div>
                <div class="pref-value">
                    <input type="text" name="patient_name_length"
                           value="${carlos:forHtmlAttribute(page.settings.patientNameLen)}"
                           class="pref-input input-xs">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.displayDocAs"/></div>
                <div class="pref-value">
                    <select name="display_document_as" class="pref-input form-select-sm">
                        <option value=""><fmt:message key="provider.providerpreference.option.default"/></option>
                        <option value="PDF"${page.settings.displayDocAs == 'PDF' ? ' selected' : ''}>PDF</option>
                        <option value="Image"${page.settings.displayDocAs == 'Image' ? ' selected' : ''}><fmt:message key="provider.providerpreference.displayDoc.image"/></option>
                    </select>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.eDocInDocReport"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="edoc_browser_in_document_report" value="yes"${page.settings.eDocInReport ? ' checked' : ''}>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.eDocInMasterRecord"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="edoc_browser_in_master_file" value="yes"${page.settings.eDocInMaster ? ' checked' : ''}>
                </div>
            </div>
        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 6b: ECHART
     OSCAR 19's eChart Display Settings, made personal, plus CARLOS's click-to-dial
     phone links: what this provider's eChart header, note panel and left navigation
     show. Yes/No radios post "true"/"false" under each EchartDisplayPreference
     property name; the defaults (everything on except Documents grouping,
     click-to-dial, Referring Doctor and Open in ChartSpace) live in that enum.
     ═══════════════════════════════════════════════════════════════════════ --%>
<fmt:message key="global.yes" var="echartYesLabel"/>
<fmt:message key="global.no" var="echartNoLabel"/>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secEchart" aria-expanded="false" aria-controls="secEchart">
            <i class="fas fa-notes-medical section-icon"></i> <fmt:message key="provider.providerpreference.section.echart"/>
        </button>
    </h2>
    <div id="secEchart" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <p class="hint echart-intro"><fmt:message key="provider.providerpreference.echart.intro"/></p>
            <c:forEach var="toggle" items="${page.options.echartToggles}">
            <div class="pref-row">
                <div class="pref-label" id="${carlos:forHtmlAttribute(toggle.propertyName)}-label"><fmt:message key="${toggle.labelKey}"/>:<c:if test="${not empty toggle.hintKey}">
                    <span class="hint"><fmt:message key="${toggle.hintKey}"/></span></c:if></div>
                <div class="pref-value" role="radiogroup" aria-labelledby="${carlos:forHtmlAttribute(toggle.propertyName)}-label">
                    <label class="pref-yesno" for="${carlos:forHtmlAttribute(toggle.propertyName)}-true"><input type="radio" id="${carlos:forHtmlAttribute(toggle.propertyName)}-true" name="${carlos:forHtmlAttribute(toggle.propertyName)}" value="true"${toggle.enabled ? ' checked' : ''}> <carlos:encode value="${echartYesLabel}"/></label>
                    <label class="pref-yesno" for="${carlos:forHtmlAttribute(toggle.propertyName)}-false"><input type="radio" id="${carlos:forHtmlAttribute(toggle.propertyName)}-false" name="${carlos:forHtmlAttribute(toggle.propertyName)}" value="false"${toggle.enabled ? '' : ' checked'}> <carlos:encode value="${echartNoLabel}"/></label>
                </div>
            </div>
            </c:forEach>
            <div class="pref-row">
                <div class="pref-label"><label for="chartspace_layout"><fmt:message key="provider.providerpreference.echart.chartspace_layout"/>:</label></div>
                <div class="pref-value">
                    <fmt:message key="${page.options.csClinicLayoutKey}" var="csClinicLayoutName"/>
                    <fmt:message key="provider.providerpreference.echart.chartspaceLayoutClinicDefault" var="csClinicDefaultLabel"/>
                    <select id="chartspace_layout" name="chartspace_layout" class="pref-input form-select-sm">
                        <option value=""${empty page.options.csLayoutChoice ? ' selected' : ''}><carlos:encode value="${csClinicDefaultLabel}"/> (<carlos:encode value="${csClinicLayoutName}"/>)</option>
                        <c:forEach var="preset" items="${page.options.csLayoutPresets}">
                            <fmt:message key="${preset.labelKey()}" var="csPresetLabel"/>
                            <option value="${carlos:forHtmlAttribute(preset.id())}"${preset.id() == page.options.csLayoutChoice ? ' selected' : ''}><carlos:encode value="${csPresetLabel}"/></option>
                        </c:forEach>
                    </select>
                    <%-- What the select was drawn with: Save changes the layout only when the provider
                         changed it here, so one chosen meanwhile in the template editor is kept. --%>
                    <input type="hidden" name="chartspace_layout_shown" value="${carlos:forHtmlAttribute(page.options.csLayoutChoice)}">
                </div>
            </div>
            <%-- The ChartSpace template editor (#4349): the provider's layout on a made-up patient, in a
                 window of its own, so editing a layout opens no one's chart. Its Done closes it. --%>
            <div class="pref-row">
                <div class="pref-label" id="chartspace_template-label"><fmt:message key="provider.providerpreference.echart.chartspaceTemplate"/>:
                    <span class="hint"><fmt:message key="provider.providerpreference.echart.chartspaceTemplateHint"/></span></div>
                <div class="pref-value">
                    <button type="button" id="chartspace_template" class="btn btn-sm btn-outline-secondary" aria-describedby="chartspace_template-label"
                            data-template-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/chartspace/template?from=preferences"><fmt:message key="provider.providerpreference.echart.chartspaceTemplateOpen"/></button>
                </div>
            </div>
        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 7: LAB, PREVENTION & MESSAGING
     Lab acknowledgement, prevention warnings, dashboard
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secLab" aria-expanded="false" aria-controls="secLab">
            <i class="fas fa-flask section-icon"></i> <fmt:message key="provider.providerpreference.section.lab"/>
        </button>
    </h2>
    <div id="secLab" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">

            <div class="pref-row">
                <a href="${pageContext.request.contextPath}/viewHl7LabResultPreferences"
                   target="_blank" rel="noopener"><fmt:message key="provider.setHl7LabResultPrefs.title"/></a>
            </div>
            <%-- Lab acknowledgement --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.disableLabAckComment"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="lab_ack_comment" value="yes"${page.settings.labAckComment ? ' checked' : ''}>
                </div>
            </div>

            <%-- Dashboard sharing --%>
            <div class="pref-row">
                <div class="pref-label"><i class="fas fa-share-alt" style="margin-right:4px"></i> <fmt:message key="provider.providerpreference.label.shareDashboard"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="dashboard_share" value="yes"${page.settings.dashboardShare ? ' checked' : ''}>
                </div>
            </div>

            <%-- Prevention warning toggles (stored as "true"/"false") --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.prevSsoWarning"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="prevention_sso_warning" value="true"${page.settings.prevSso ? ' checked' : ''}>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.prevIspaWarning"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="prevention_ispa_warning" value="true"${page.settings.prevIspa ? ' checked' : ''}>
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.prevNonIspaWarning"/></div>
                <div class="pref-value">
                    <input type="checkbox" class="form-check-input" role="switch"
                           name="prevention_non_ispa_warning" value="true"${page.settings.prevNonIspa ? ' checked' : ''}>
                </div>
            </div>

            <%-- Favourite eForm group dropdown --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.favEformGroup"/></div>
                <div class="pref-value">
                    <select name="favourite_eform_group" class="pref-input input-md">
                        <option value=""><fmt:message key="provider.providerpreference.option.none"/></option>
                        <c:forEach var="group" items="${page.options.eformGroups}">
                            <option value="${carlos:forHtmlAttribute(group)}"<c:if test="${group == page.settings.favouriteEformGroup}"> selected</c:if>>${carlos:forHtmlContent(group)}</option>
                        </c:forEach>
                        <c:if test="${not empty page.settings.favouriteEformGroup and not page.options.eformGroups.contains(page.settings.favouriteEformGroup)}">
                            <option value="${carlos:forHtmlAttribute(page.settings.favouriteEformGroup)}" selected>${carlos:forHtmlContent(page.settings.favouriteEformGroup)}</option>
                        </c:if>
                    </select>
                </div>
            </div>

            <%-- External links for complex lab settings UIs --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.labRecallMacros"/></div>
                <div class="pref-value pref-links">
                    <a href="${pageContext.request.contextPath}/viewLabRecallPreferences"
                       class="pref-link" target="_blank" rel="noopener noreferrer">
                        <i class="fas fa-redo"></i> <fmt:message key="provider.providerpreference.link.labRecallSettings"/>
                    </a>
                    <a href="${pageContext.request.contextPath}/viewLabMacroPreferences"
                       class="pref-link" target="_blank" rel="noopener noreferrer">
                        <i class="fas fa-code"></i> <fmt:message key="provider.providerpreference.link.labMacros"/>
                    </a>
                </div>
            </div>
        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 8: APPOINTMENT CARD
     Clinic name, phone, fax printed on appointment reminder cards
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secApptCard" aria-expanded="false" aria-controls="secApptCard">
            <i class="fas fa-id-card section-icon"></i> <fmt:message key="provider.providerpreference.section.apptCard"/>
        </button>
    </h2>
    <div id="secApptCard" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <div class="section-note">
                <i class="fas fa-info-circle"></i>
                <fmt:message key="provider.providerpreference.apptCard.sectionNote"/>
            </div>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.clinicName"/></div>
                <div class="pref-value">
                    <input type="text" name="appointmentCardName" class="pref-input"
                           value="${carlos:forHtmlAttribute(page.settings.apptCardName)}">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><label for="appointmentCardPhone"><fmt:message key="provider.providerpreference.label.phoneNumber"/></label></div>
                <div class="pref-value">
                    <input data-carlos-phone="phone" type="text" name="appointmentCardPhone" id="appointmentCardPhone" class="pref-input input-md"
                           value="${carlos:forHtmlAttribute(page.settings.apptCardPhone)}">
                </div>
            </div>
            <div class="pref-row">
                <div class="pref-label"><label for="appointmentCardFax"><fmt:message key="provider.providerpreference.label.faxNumber"/></label></div>
                <div class="pref-value">
                    <input data-carlos-phone="fax" type="text" name="appointmentCardFax" id="appointmentCardFax" class="pref-input input-md"
                           value="${carlos:forHtmlAttribute(page.settings.apptCardFax)}">
                </div>
            </div>
        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 9: BILLING (conditional)
     Only rendered when:
       1) TORONTO_RFQ property is "no" or unset (Toronto RFQ hides billing UI)
       2) The logged-in user has read ("r") access to the "_billing" security object
     The billing form dropdown is populated from ctl_billingservice table.
     BC-specific billing preferences link is shown if billregion=BC.
     ═══════════════════════════════════════════════════════════════════════ --%>
<c:if test="${page.access.canReadBilling}">
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secBilling" aria-expanded="false" aria-controls="secBilling">
            <i class="fas fa-file-invoice-dollar section-icon"></i> <fmt:message key="provider.providerpreference.section.billing"/>
        </button>
    </h2>
    <div id="secBilling" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.defaultBillingForm"/></div>
                <div class="pref-value">
                    <select name="default_servicetype" class="pref-input input-md">
                        <option value="no"><fmt:message key="provider.providerpreference.billing.noneOption"/></option>
                        <c:forEach var="form" items="${page.options.billingForms}">
                            <option value="${carlos:forHtmlAttribute(form.serviceType())}"<c:if test="${form.serviceType() == page.billingForm}"> selected</c:if>>${carlos:forHtmlContent(form.serviceTypeName())}</option>
                        </c:forEach>
                        <c:if test="${not empty page.billingForm and page.billingForm != 'no' and not page.options.billingFormCodes.contains(page.billingForm)}">
                            <option value="${carlos:forHtmlAttribute(page.billingForm)}" selected>${carlos:forHtmlContent(page.billingForm)}</option>
                        </c:if>
                    </select>
                </div>
            </div>
            <%-- BC-specific billing preferences link --%>
            <div class="pref-row">
                <div class="pref-label"><fmt:message key="provider.providerpreference.label.regionalBillingSettings"/></div>
                <div class="pref-value pref-links"><c:if test="${page.access.showBcBillingPrefsLink}"><a href="${pageContext.request.contextPath}/billing/CA/BC/viewBillingPreferencesAction?providerNo=${carlos:forUriComponent(page.providerNo)}"
                     class="pref-link" target="_blank" rel="noopener noreferrer">
                    <i class="fas fa-external-link-alt"></i> <fmt:message key="provider.providerpreference.link.bcBillingPrefs"/>
                </a></c:if></div>
            </div>
        </div>
    </div>
</div>
</c:if>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 10: SIGNATURE STAMP
     Upload or draw a signature image used in consults, prescriptions, and eForms.
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secSignatureStamp" aria-expanded="false" aria-controls="secSignatureStamp">
            <i class="fas fa-signature section-icon"></i> <fmt:message key="provider.providerpreference.signatureStamp.title"/>
        </button>
    </h2>
    <div id="secSignatureStamp" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <div class="section-note">
                <i class="fas fa-info-circle"></i>
                <fmt:message key="provider.providerpreference.signatureStamp.infoNote"/>
            </div>

            <%-- Current signature preview --%>
            <fmt:message key="provider.providerpreference.signatureStamp.altCurrentSig" var="altCurrentSig"/>
            <div class="mb-3">
                <label class="pref-label"><fmt:message key="provider.providerpreference.signatureStamp.labelCurrentSig"/></label>
                <div id="sigPreviewArea" style="border:1px solid var(--carlos-border); border-radius:4px; padding:10px; background:#fff; min-height:80px; display:flex; align-items:center; justify-content:center;">
                    <c:choose>
                        <c:when test="${page.access.hasConsultSignature}">
                            <img id="sigPreviewImg" src="${pageContext.request.contextPath}/provider/providerSignatureImage"
                                 alt="${carlos:forHtmlAttribute(altCurrentSig)}" style="max-width:100%; max-height:120px;"/>
                        </c:when>
                        <c:otherwise>
                            <span id="sigPlaceholder" style="color:#999; font-style:italic;"><fmt:message key="provider.providerpreference.signatureStamp.noSigUploaded"/></span>
                            <img id="sigPreviewImg" src="" alt="${carlos:forHtmlAttribute(altCurrentSig)}" style="max-width:100%; max-height:120px; display:none;"/>
                        </c:otherwise>
                    </c:choose>
                </div>
            </div>

            <div id="sigStatusMsg" class="alert" style="display:none;" role="alert"></div>

            <%-- Upload signature file --%>
            <div class="mb-3">
                <label class="pref-label" for="sigFileInput"><fmt:message key="provider.providerpreference.signatureStamp.labelUpload"/></label>
                <div class="d-flex align-items-center gap-2">
                    <input type="file" id="sigFileInput" accept="image/png,image/jpeg,image/gif"
                           class="form-control form-control-sm" style="max-width:300px;"/>
                    <button type="button" class="btn btn-sm btn-primary" data-pref-action="uploadSignatureFile">
                        <i class="fas fa-upload"></i> <fmt:message key="provider.providerpreference.signatureStamp.btnUpload"/>
                    </button>
                </div>
                <small class="text-muted"><fmt:message key="provider.providerpreference.signatureStamp.uploadHint"/></small>
            </div>

            <%-- Draw signature --%>
            <div class="mb-3">
                <label class="pref-label"><fmt:message key="provider.providerpreference.signatureStamp.labelDraw"/></label>
                <div style="border:1px solid var(--carlos-border); border-radius:4px; background:#fff; padding:4px; display:inline-block;">
                    <canvas id="sigCanvas" width="500" height="150"
                            style="cursor:crosshair; display:block; touch-action:none;"></canvas>
                </div>
                <div class="mt-2 d-flex gap-2">
                    <button type="button" class="btn btn-sm btn-primary" data-pref-action="saveDrawnSignature">
                        <i class="fas fa-save"></i> <fmt:message key="provider.providerpreference.signatureStamp.btnSaveDrawing"/>
                    </button>
                    <button type="button" class="btn btn-sm btn-outline-secondary" data-pref-action="clearCanvas">
                        <i class="fas fa-eraser"></i> <fmt:message key="provider.providerpreference.signatureStamp.btnClear"/>
                    </button>
                </div>
            </div>

            <%-- Delete signature --%>
            <c:if test="${page.access.hasConsultSignature}">
            <div class="mb-0" id="sigDeleteSection">
                <button type="button" class="btn btn-sm btn-outline-danger" data-pref-action="deleteSignature">
                    <i class="fas fa-trash-alt"></i> <fmt:message key="provider.providerpreference.signatureStamp.btnDelete"/>
                </button>
            </div>
            </c:if>
        </div>
    </div>
</div>

<%-- ═══════════════════════════════════════════════════════════════════════
     SECTION 11: ACCOUNT & ADVANCED
     External links for password, printer, API clients, etc.
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="accordion-item">
    <h2 class="accordion-header">
        <button class="accordion-button collapsed" type="button"
                data-bs-toggle="collapse" data-bs-target="#secAccount" aria-expanded="false" aria-controls="secAccount">
            <i class="fas fa-user-cog section-icon"></i> <fmt:message key="provider.providerpreference.section.account"/>
        </button>
    </h2>
    <div id="secAccount" class="accordion-collapse collapse" data-bs-parent="#prefAccordion">
        <div class="accordion-body">
            <div class="section-note">
                <i class="fas fa-external-link-alt"></i>
                <fmt:message key="provider.providerpreference.account.sectionNote"/>
            </div>
            <div class="pref-links">
                <a href="${pageContext.request.contextPath}/provider/ViewProviderChangePassword" class="pref-link" target="_blank" rel="noopener noreferrer">
                    <i class="fas fa-key"></i> <fmt:message key="provider.providerpreference.link.changePassword"/>
                </a>
                <a href="${pageContext.request.contextPath}/provider/ViewEditSignature" class="pref-link" target="_blank" rel="noopener noreferrer">
                    <i class="fas fa-pen-nib"></i> <fmt:message key="provider.providerpreference.linkEditTextSig"/>
                </a>
                <a href="${pageContext.request.contextPath}/EditPrinter" class="pref-link" target="_blank" rel="noopener noreferrer">
                    <i class="fas fa-print"></i> <fmt:message key="provider.providerpreference.link.setDefaultPrinter"/>
                </a>
                <a href="${pageContext.request.contextPath}/provider/CppPreferences" class="pref-link" target="_blank" rel="noopener noreferrer">
                    <i class="fas fa-columns"></i> <fmt:message key="provider.providerpreference.link.configureEChartCpp"/>
                </a>
                <a href="${pageContext.request.contextPath}/admin/ViewApiClients" class="pref-link" target="_blank" rel="noopener noreferrer">
                    <i class="fas fa-plug"></i> <fmt:message key="provider.providerpreference.link.manageApiClients"/>
                </a>
                <a href="${pageContext.request.contextPath}/admin/DisplayDocumentDescriptionTemplate"
                   class="pref-link" target="_blank" rel="noopener noreferrer">
                    <i class="fas fa-file-alt"></i> <fmt:message key="provider.providerpreference.link.docDescTemplate"/>
                </a>
                <a href="${pageContext.request.contextPath}/viewTicklerTaskAssignee"
                   class="pref-link" target="_blank" rel="noopener noreferrer">
                    <i class="fas fa-tasks"></i> <fmt:message key="provider.providerpreference.link.ticklerPrefs"/>
                </a>
            </div>
        </div>
    </div>
</div>

</div><%-- end accordion --%>
</div><%-- end pref-body --%>

<%-- ═══════════════════════════════════════════════════════════════════════
     STICKY FOOTER BAR - Save/Close buttons always visible at bottom
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="footer-bar">
    <button type="submit" class="btn btn-save">
        <i class="fas fa-save"></i> <fmt:message key="provider.providerpreference.btn.saveAll"/>
    </button>
    <button type="button" class="btn btn-close-pref ms-2" data-pref-action="closePreferences">
        <i class="fas fa-times"></i> <fmt:message key="provider.providerpreference.btn.close"/>
    </button>
</div>

</form>

<%-- Keep these POST forms in the initial DOM so CSRFGuard injects its token before
     either of them submits. Do not nest them in UPDATEPRE. --%>
<form id="quickLinkAddForm" method="post" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/provider/ProviderPreferenceQuickLinkAdd">
    <input type="hidden" name="name" value="">
    <input type="hidden" name="url" value="">
</form>
<form id="quickLinkRemoveForm" method="post" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/provider/ProviderPreferenceQuickLinkRemove">
    <input type="hidden" name="name" value="">
</form>

<c:if test="${page.access.canManageOneId}">
    <div class="container-fluid px-3 pb-3">
        <div class="card">
            <div class="card-body d-flex justify-content-between align-items-center py-2">
                <span><fmt:message key="oneid.pref.accountLabel"/></span>
                <a class="btn btn-outline-primary btn-sm"
                   href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/provider/oneIdAccount">
                    <fmt:message key="oneid.pref.manageAccountButton"/>
                </a>
            </div>
        </div>
    </div>
</c:if>

<%-- ═══════════════════════════════════════════════════════════════════════
     DX CODE SEARCH MODAL - Inline search for billing diagnostic codes
     Loads billingDigSearch.jsp in an iframe, overrides its CodeAttach()
     to write back to the dxCode input and close the modal.
     ═══════════════════════════════════════════════════════════════════════ --%>
<div class="modal fade" id="dxSearchModal" tabindex="-1" aria-labelledby="dxSearchLabel" aria-hidden="true">
    <div class="modal-dialog modal-lg modal-dialog-centered">
        <div class="modal-content">
            <div class="modal-header" style="background:var(--carlos-navy);color:#fff;padding:8px 16px">
                <h5 class="modal-title" id="dxSearchLabel" style="font-size:14px;margin:0">
                    <i class="fas fa-search" style="margin-right:6px"></i> <fmt:message key="provider.providerpreference.modal.dxSearch.title"/>
                </h5>
                <button type="button" class="btn-close btn-close-white" data-bs-dismiss="modal" aria-label="Close"></button>
            </div>
            <div class="modal-body" style="padding:0;height:450px">
                <fmt:message key="provider.providerpreference.modal.dxSearch.iframeTitle" var="_dxSearchIframeTitle"/>
                <iframe id="dxSearchFrame" style="width:100%;height:100%;border:none" title="${carlos:forHtmlAttribute(_dxSearchIframeTitle)}"></iframe>
            </div>
        </div>
    </div>
</div>


<%-- JS message variables for schedule validation and quick link alerts --%>
<fmt:message key="provider.providerpreference.js.scheduleInvalidNumbers" var="_jsSchedInvalidNumbers"/>
<fmt:message key="provider.providerpreference.js.endHourRange" var="_jsEndHourRange"/>
<fmt:message key="provider.providerpreference.js.startBeforeEnd" var="_jsStartBeforeEnd"/>
<fmt:message key="provider.providerpreference.js.periodInvalid" var="_jsPeriodInvalid"/>
<fmt:message key="provider.providerpreference.js.periodMax120" var="_jsPeriodMax120"/>
<fmt:message key="provider.providerpreference.js.quickLinkRequired" var="_jsQuickLinkRequired"/>
<fmt:message key="provider.providerpreference.js.quickLinkTooLong" var="_jsQuickLinkTooLong"/>
<fmt:message key="provider.providerpreference.js.quickLinkNavigate" var="_jsQuickLinkNavigate"/>
<fmt:message key="provider.providerpreference.js.rxWarnSaveFailed.session" var="_jsRxWarnSession"/>
<fmt:message key="provider.providerpreference.js.rxWarnSaveFailed.retry" var="_jsRxWarnRetry"/>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/providerPreferences.js" integrity="sha384-d1j4niaXzgZys25pIpIramewWzqEHMREE0qT0pLrfUtuke6DVHrRULX8/w2G73GJ"
        data-base="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
        data-sched-invalid-numbers="${carlos:forHtmlAttribute(_jsSchedInvalidNumbers)}"
        data-end-hour-range="${carlos:forHtmlAttribute(_jsEndHourRange)}"
        data-start-before-end="${carlos:forHtmlAttribute(_jsStartBeforeEnd)}"
        data-period-invalid="${carlos:forHtmlAttribute(_jsPeriodInvalid)}"
        data-period-max120="${carlos:forHtmlAttribute(_jsPeriodMax120)}"
        data-quick-link-required="${carlos:forHtmlAttribute(_jsQuickLinkRequired)}"
        data-quick-link-too-long="${carlos:forHtmlAttribute(_jsQuickLinkTooLong)}"
        data-quick-link-navigate="${carlos:forHtmlAttribute(_jsQuickLinkNavigate)}"
        data-rx-warn-session="${carlos:forHtmlAttribute(_jsRxWarnSession)}"
        data-rx-warn-retry="${carlos:forHtmlAttribute(_jsRxWarnRetry)}"></script>

<%-- ═══════════════════════════════════════════════════════════════════════
     SIGNATURE STAMP - Canvas drawing and upload/delete AJAX handlers.
     Operates independently from the main preferences form.
     ═══════════════════════════════════════════════════════════════════════ --%>
<%-- JS message variables for signature stamp AJAX handlers --%>
<fmt:message key="provider.providerpreference.signatureStamp.msgSelectFirst" var="_sigSelectFirst"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgUploadSuccess" var="_sigUploadSuccess"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgUploadFailed" var="_sigUploadFailed"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgUploadError" var="_sigUploadError"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgDrawFirst" var="_sigDrawFirst"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgSaveSuccess" var="_sigSaveSuccess"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgSaveFailed" var="_sigSaveFailed"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgSaveError" var="_sigSaveError"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgDeleteConfirm" var="_sigDeleteConfirm"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgDeleteSuccess" var="_sigDeleteSuccess"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgDeleteFailed" var="_sigDeleteFailed"/>
<fmt:message key="provider.providerpreference.signatureStamp.msgDeleteError" var="_sigDeleteError"/>
<fmt:message key="provider.providerpreference.signatureStamp.noSigUploaded" var="_sigNoSigUploaded"/>
<fmt:message key="provider.providerpreference.signatureStamp.btnDelete" var="_sigBtnDelete"/>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/providerSignatureStamp.js" integrity="sha384-fAyEuAWBS/W1Kjq649PWEFR7BBr8xNlcS8e5MaGy470KQxKif5jUxj1M5A71sSkM"
        data-base="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
        data-select-first="${carlos:forHtmlAttribute(_sigSelectFirst)}"
        data-upload-success="${carlos:forHtmlAttribute(_sigUploadSuccess)}"
        data-upload-failed="${carlos:forHtmlAttribute(_sigUploadFailed)}"
        data-upload-error="${carlos:forHtmlAttribute(_sigUploadError)}"
        data-draw-first="${carlos:forHtmlAttribute(_sigDrawFirst)}"
        data-save-success="${carlos:forHtmlAttribute(_sigSaveSuccess)}"
        data-save-failed="${carlos:forHtmlAttribute(_sigSaveFailed)}"
        data-save-error="${carlos:forHtmlAttribute(_sigSaveError)}"
        data-delete-confirm="${carlos:forHtmlAttribute(_sigDeleteConfirm)}"
        data-delete-success="${carlos:forHtmlAttribute(_sigDeleteSuccess)}"
        data-delete-failed="${carlos:forHtmlAttribute(_sigDeleteFailed)}"
        data-delete-error="${carlos:forHtmlAttribute(_sigDeleteError)}"
        data-no-sig-uploaded="${carlos:forHtmlAttribute(_sigNoSigUploaded)}"
        data-btn-delete="${carlos:forHtmlAttribute(_sigBtnDelete)}"></script>
</body>

</html>
