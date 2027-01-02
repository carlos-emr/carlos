<%--

    Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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

    This software was written for
    Andromedia, to be provided as
    part of the OSCAR McMaster
    EMR System

    Modifications by CARLOS Contributors, 2027: migrated to script-free JSTL/EL rendering with external JS/CSS.
    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
  Page role: Renders the BC WorkSafeBC physician report form (`formwcb.jsp`).
  Expected request model data: wcbPage (WcbReportPageViewModel), optional formSubmissionToken, actionErrors.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarFile"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
        <title>CARLOS BC Billing - WCB</title>
        <carlos:stylesheet href="/share/css/oscar.css"/>
        <carlos:stylesheet href="/share/css/reporting.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:stylesheet href="/css/billing/CA/BC/formwcb.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${calendarFile == 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarFile == 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarFile == 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarFile == 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/BC/formwcb.js" defer="defer"/>
    </head>
    <body data-start="billing.bc.wcb.init"
          data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form name="WCBForm"
          action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/formwcb"
          method="post"
          data-on-submit="billing.bc.wcb.validateForm">
        <input type="hidden" name="w_servicelocation" id="w_servicelocation" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_servicelocation'])}"/>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(wcbPage.demographicNo())}"/>
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(wcbPage.providerNo())}"/>
        <input type="hidden" name="wcbFormId" id="wcbFormId" value="${carlos:forHtmlAttribute(wcbPage.wcbFormId())}"/>
        <c:if test="${not empty formSubmissionToken}">
            <input type="hidden" name="carlosFormSubmission" value="${carlos:forHtmlAttribute(formSubmissionToken)}"/>
        </c:if>

        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr class="bc-wcb-banner-row">
                <td height="40" width="10%"></td>
                <td width="90%" align="left">
                    <p><span class="bc-wcb-banner-title">CARLOS Billing - Workers Compensation Board - Physician Report</span></p>
                </td>
            </tr>
        </table>

        <br/>
        <table border="0" cellspacing="0" cellpadding="0" width="100%" class="SmallerText">
            <tr>
                <td><label for="formNeeded">Form Needed</label> <input type="checkbox" id="formNeeded" value="1" name="formNeeded" data-on-click="billing.bc.wcb.toggleFormNeeded"<c:if test="${wcbPage.formNeededChecked()}"> checked="checked"</c:if>/></td>
                <td colspan="1" valign="top" height="25" class="SmallerText" id="reportTypeSection">
                    <label for="w_reporttype_F">Physician's First Report</label>
                    <input type="radio" id="w_reporttype_F" value="F" name="w_reporttype"<c:if test="${wcbPage.fields()['w_reporttype'] eq 'F'}"> checked="checked"</c:if>/>
                    or
                    <label for="w_reporttype_C">The worker's condition or treatment has changed:</label>
                    <input type="radio" id="w_reporttype_C" value="C" name="w_reporttype"<c:if test="${wcbPage.fields()['w_reporttype'] eq 'C'}"> checked="checked"</c:if>/>
                </td>
            </tr>

            <tr class="SectionHead">
                <td colspan="2">
                    <c:choose>
                        <c:when test="${not empty wcbPage.claims()}">
                            <a href="#" data-on-click="billing.bc.wcb.showLayer" data-layer-id="claimLayer" data-anchor-id="claimId" id="claimId">
                                <label for="w_wcbno"><b>WCB Claim Number:</b></label>
                            </a>
                        </c:when>
                        <c:otherwise>
                            <label for="w_wcbno"><b>WCB Claim Number:</b></label>
                        </c:otherwise>
                    </c:choose>
                    <input type="text" maxlength="25" id="w_wcbno" name="w_wcbno" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_wcbno'])}"/> *Can be left blank
                </td>
            </tr>

            <tr id="employerSectionTitle">
                <td colspan="2">Employer's Info</td>
            </tr>
            <tr id="employerSection">
                <td width="100%" align="left" valign="top" colspan="2">
                    <table border="0" cellspacing="0" cellpadding="0" width="100%">
                        <tr id="firstSection1">
                            <td class="SmallerText">
                                <c:choose>
                                    <c:when test="${not empty wcbPage.claims()}">
                                        <a href="#" data-on-click="billing.bc.wcb.showLayer" data-layer-id="employerLayer" data-anchor-id="employerId" id="employerId">
                                            <label for="w_empname">Employer's Name:</label>
                                        </a>
                                    </c:when>
                                    <c:otherwise>
                                        <label for="w_empname">Employer's Name:</label>
                                    </c:otherwise>
                                </c:choose>
                            </td>
                            <td><input type="text" maxlength="25" id="w_empname" name="w_empname" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_empname'])}"/></td>
                            <td class="SmallerText"><label for="w_opaddress">Operating Address:</label></td>
                            <td><input type="text" maxlength="25" id="w_opaddress" name="w_opaddress" size="25" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_opaddress'])}"/></td>
                        </tr>
                        <tr id="firstSection3">
                            <td class="SmallerText"><label for="w_opcity">Operating City:</label></td>
                            <td><input type="text" maxlength="25" id="w_opcity" name="w_opcity" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_opcity'])}"/></td>
                            <td class="SmallerText"><label for="w_emparea">Employers Telephone No:</label></td>
                            <td>
                                <input type="text" maxlength="3" id="w_emparea" name="w_emparea" size="3" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_emparea'])}"/>-
                                <label for="w_empphone" class="bc-wcb-sr-only">Employer's telephone number</label>
                                <input type="text" maxlength="7" id="w_empphone" name="w_empphone" size="10" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_empphone'])}"/>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>

            <tr>
                <td width="100%" align="left" valign="top" colspan="2">
                    <table cellspacing="0" cellpadding="0" border="0" width="100%">
                        <tr class="SectionHead">
                            <td colspan="4" class="SmallerText">Worker's Info</td>
                        </tr>
                        <tr>
                            <td colspan="1" class="SmallerText"><label for="w_lname"><b>Last Name:</b></label>
                                <input type="text" maxlength="18" id="w_lname" name="w_lname" size="20" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_lname'])}"/></td>
                            <td class="SmallerText"><label for="w_fname"><b>First Name:</b></label>
                                <input type="text" maxlength="12" id="w_fname" name="w_fname" size="20" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_fname'])}"/></td>
                            <td class="SmallerText" colspan="2"><label for="w_mname">Initial:</label>
                                <input type="text" maxlength="1" id="w_mname" name="w_mname" size="1" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_mname'])}"/></td>
                        </tr>
                        <tr>
                            <td class="SmallerText"><label for="w_dob"><b>Date of Birth:</b></label>
                                <input type="text" readonly="readonly" maxlength="10" id="w_dob" name="w_dob" size="10" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_dob'])}"/></td>
                            <td class="SmallerText"><label for="w_gender"><b>Gender:</b></label>
                                <input type="text" readonly="readonly" maxlength="1" id="w_gender" name="w_gender" size="1" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_gender'])}"/></td>
                            <td class="SmallerText"><label for="w_phn"><b>PHN:</b></label>
                                <input type="text" maxlength="12" id="w_phn" name="w_phn" size="12" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_phn'])}"/></td>
                            <td>&nbsp;</td>
                        </tr>
                        <tr id="workersAddressSection">
                            <td class="SmallerText"><label for="w_area">Worker's Telephone No:</label>
                                <input type="text" maxlength="3" id="w_area" name="w_area" size="3" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_area'])}"/>
                                <label for="w_phone" class="bc-wcb-sr-only">Worker's telephone number</label>
                                <input type="text" maxlength="7" id="w_phone" name="w_phone" size="7" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_phone'])}"/></td>
                            <td class="SmallerText"><label for="w_address">Address:</label>
                                <input type="text" maxlength="25" id="w_address" name="w_address" size="20" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_address'])}"/></td>
                            <td class="SmallerText"><label for="w_city">City:</label>
                                <input type="text" maxlength="20" id="w_city" name="w_city" size="20" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_city'])}"/></td>
                            <td class="SmallerText"><label for="w_postal">Postal Code:</label>
                                <input type="text" maxlength="6" id="w_postal" name="w_postal" size="6" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_postal'])}"/></td>
                        </tr>
                        <tr>
                            <td colspan="4" class="SmallerText">&nbsp;</td>
                        </tr>
                    </table>
                </td>
            </tr>

            <tr class="SectionHead" id="secondSectionHeader">
                <td colspan="2">&nbsp;</td>
            </tr>
            <tr id="secondSection1">
                <td>Are you the worker's regular physician?</td>
                <td>
                    <input type="radio" id="w_rphysician_Y" value="Y" name="w_rphysician" data-on-click="billing.bc.wcb.toggleElement" data-target-id="secondSection2" data-show="true"<c:if test="${wcbPage.fields()['w_rphysician'] eq 'Y'}"> checked="checked"</c:if>/>
                    <label for="w_rphysician_Y">Yes</label>
                    <input type="radio" id="w_rphysician_N" value="N" name="w_rphysician" data-on-click="billing.bc.wcb.toggleElement" data-target-id="secondSection2" data-show="false"<c:if test="${wcbPage.fields()['w_rphysician'] eq 'N'}"> checked="checked"</c:if>/>
                    <label for="w_rphysician_N">No</label>
                </td>
            </tr>
            <tr id="secondSection2">
                <td>If yes, how long has the worker been your patient?</td>
                <td>
                    <input type="radio" id="w_duration_1" value="1" name="w_duration"<c:if test="${wcbPage.fields()['w_duration'] eq '1'}"> checked="checked"</c:if>/>
                    <label for="w_duration_1">0-6 months</label>
                    <input type="radio" id="w_duration_2" value="2" name="w_duration"<c:if test="${wcbPage.fields()['w_duration'] eq '2'}"> checked="checked"</c:if>/>
                    <label for="w_duration_2">7-12 months</label>
                    <input type="radio" id="w_duration_9" value="9" name="w_duration"<c:if test="${wcbPage.fields()['w_duration'] eq '9'}"> checked="checked"</c:if>/>
                    <label for="w_duration_9">&gt; 12 months</label>
                </td>
            </tr>
            <tr id="secondSection3">
                <td><label for="w_ftreatment">Who rendered the first treatment?</label></td>
                <td><input type="text" maxlength="25" id="w_ftreatment" name="w_ftreatment" size="25" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_ftreatment'])}"/></td>
            </tr>
            <tr id="secondSection4">
                <td><label for="w_problem">Prior/Other Problems Affecting Injury, Recovery and Disability</label></td>
                <td><textarea cols="50" data-on-keyup="billing.bc.wcb.checkTextLimit" data-max-length="160" id="w_problem" name="w_problem" class="bc-wcb-textarea-sm"><carlos:encode value="${wcbPage.fields()['w_problem']}" context="html"/></textarea></td>
            </tr>

            <tr class="SectionHead" id="thirdSectionHeader">
                <td colspan="2">&nbsp;</td>
            </tr>
            <tr>
                <td class="SectionHead">Injury Codes and Descriptions</td>
                <td>
                    <label for="w_servicedate"><b>Date of Service</b></label>
                    <input type="text" name="w_servicedate" id="w_servicedate" size="10" readonly="readonly" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_servicedate'])}"/>
                    <a id="hlSDate"><img title="Calendar" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif" alt="Calendar" border="0"/></a>
                    &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                    <label for="w_doi"><b>Date of Injury:</b></label>
                    <input type="text" id="w_doi" name="w_doi" readonly="readonly" size="12" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_doi'])}"/>
                    <a id="hlDDate"><img title="Calendar" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif" alt="Calendar" border="0"/></a>
                </td>
            </tr>
            <tr id="thirdSection1">
                <td><label for="w_diagnosis">Diagnosis:</label></td>
                <td><input type="text" maxlength="120" name="w_diagnosis" id="w_diagnosis" size="120" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_diagnosis'])}"/></td>
            </tr>
            <tr>
                <td>
                    <a href="#" data-on-click="billing.bc.wcb.showLayer" data-layer-id="Layer1" data-anchor-id="Calcs" id="Calcs">
                        <label for="w_feeitem">WCB code:</label>
                    </a>
                </td>
                <td>
                    <input type="text" maxlength="5" id="w_feeitem" name="w_feeitem" size="5"
                           data-on-keypress="billing.bc.wcb.lookupOnEnter" data-lookup="fee" data-field="w_feeitem"
                           value="${carlos:forHtmlAttribute(wcbPage.fields()['w_feeitem'])}"/>
                    <a href="#" data-on-click="billing.bc.wcb.lookup" data-lookup="fee" data-field="w_feeitem">Search</a>
                </td>
            </tr>
            <tr>
                <td><label for="w_extrafeeitem">Service code:</label></td>
                <td>
                    <input type="text" maxlength="5" id="w_extrafeeitem" name="w_extrafeeitem" size="5"
                           data-on-keypress="billing.bc.wcb.lookupOnEnter" data-lookup="fee" data-field="w_extrafeeitem"
                           value="${carlos:forHtmlAttribute(wcbPage.fields()['w_extrafeeitem'])}"/>
                    <a href="#" data-on-click="billing.bc.wcb.lookup" data-lookup="fee" data-field="w_extrafeeitem">Search</a>
                </td>
            </tr>
            <tr>
                <td><label for="w_icd9"><b>ICD9:</b></label></td>
                <td>
                    <input type="text" maxlength="5" id="w_icd9" name="w_icd9" size="5"
                           data-on-keypress="billing.bc.wcb.lookupOnEnter" data-lookup="icd9" data-field="w_icd9"
                           value="${carlos:forHtmlAttribute(wcbPage.fields()['w_icd9'])}"/>
                    <a href="#" data-on-click="billing.bc.wcb.lookup" data-lookup="icd9" data-field="w_icd9">Search</a>
                </td>
            </tr>
            <tr>
                <td><label for="w_bp"><b>Body Part:</b></label></td>
                <td>
                    <input type="text" maxlength="5" id="w_bp" name="w_bp" size="5"
                           data-on-keypress="billing.bc.wcb.lookupOnEnter" data-lookup="bodyPart" data-field="w_bp"
                           value="${carlos:forHtmlAttribute(wcbPage.fields()['w_bp'])}"/>
                    <a href="#" data-on-click="billing.bc.wcb.lookup" data-lookup="bodyPart" data-field="w_bp">Search</a>
                </td>
            </tr>
            <tr>
                <td><label for="w_side"><b>Side:</b></label></td>
                <td>
                    <select id="w_side" name="w_side">
                        <c:forEach var="injury" items="${wcbPage.injuryLocations()}">
                            <option value="${carlos:forHtmlAttribute(injury.sideType())}"<c:if test="${injury.picked()}"> selected="selected"</c:if>><carlos:encode value="${injury.sideDesc()}" context="html"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
            <tr>
                <td><label for="w_noi"><b>Nature of Injury</b></label></td>
                <td>
                    <input type="text" maxlength="5" id="w_noi" name="w_noi" size="5"
                           data-on-keypress="billing.bc.wcb.lookupOnEnter" data-lookup="noi" data-field="w_noi"
                           value="${carlos:forHtmlAttribute(wcbPage.fields()['w_noi'])}"/>
                    <a href="#" data-on-click="billing.bc.wcb.lookup" data-lookup="noi" data-field="w_noi">Search</a>
                </td>
            </tr>
            <tr id="thirdSection8">
                <td>From injury or since last report, has the worker been disabled from work?</td>
                <td>
                    <input type="radio" id="w_work_Y" value="Y" name="w_work" data-on-click="billing.bc.wcb.toggleElement" data-target-id="thirdSection9" data-show="true"<c:if test="${wcbPage.fields()['w_work'] eq 'Y'}"> checked="checked"</c:if>/>
                    <label for="w_work_Y">Yes</label>
                    <input type="radio" id="w_work_N" value="N" name="w_work" data-on-click="billing.bc.wcb.toggleElement" data-target-id="thirdSection9" data-show="false"<c:if test="${wcbPage.fields()['w_work'] eq 'N'}"> checked="checked"</c:if>/>
                    <label for="w_work_N">No</label>
                </td>
            </tr>
            <tr id="thirdSection9">
                <td><label for="w_workdate">If Yes, as of what date? (if known)</label></td>
                <td align="left" valign="top">
                    <input type="text" readonly="readonly" id="w_workdate" name="w_workdate"
                           data-on-click="billing.bc.wcb.clearField" data-field-id="w_workdate"
                           value="${carlos:forHtmlAttribute(wcbPage.fields()['w_workdate'])}"/>
                    <a id="hlWDate"><img title="Calendar" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif" alt="Calendar" border="0"/></a>
                </td>
            </tr>
            <tr id="thirdSection10">
                <td align="left" valign="top"><label for="w_clinicinfo">Clinical Information:</label><br/>
                    <small>What happened?<br/>
                        Subjective Symptoms<br/>
                        Examination<br/>
                        Investigations<br/>
                        Treatment, Meds</small></td>
                <td align="left" valign="top"><textarea class="mhAssTextarea bc-wcb-textarea-lg" data-on-keyup="billing.bc.wcb.checkTextLimit" data-max-length="800" id="w_clinicinfo" name="w_clinicinfo"><carlos:encode value="${wcbPage.fields()['w_clinicinfo']}" context="html"/></textarea></td>
            </tr>
            <tr id="forthSectionTitle">
                <td colspan="2" class="SectionHead">Return to Work Planning</td>
            </tr>
            <tr id="forthSection1">
                <td>Is the worker now medically capable of working full duties, full time?</td>
                <td>
                    <input type="radio" id="w_capability_Y" value="Y" name="w_capability" data-on-click="billing.bc.wcb.toggleElement" data-target-id="forthSection2" data-show="false"<c:if test="${wcbPage.fields()['w_capability'] eq 'Y'}"> checked="checked"</c:if>/>
                    <label for="w_capability_Y">Yes</label>
                    <input type="radio" id="w_capability_N" value="N" name="w_capability" data-on-click="billing.bc.wcb.toggleElement" data-target-id="forthSection2" data-show="true"<c:if test="${wcbPage.fields()['w_capability'] eq 'N'}"> checked="checked"</c:if>/>
                    <label for="w_capability_N">No</label>
                </td>
            </tr>
            <tr id="forthSection2">
                <td valign="top"><label for="w_capreason">If No: What are the current physical and/or psychological restrictions?</label></td>
                <td><textarea class="mhAssTextarea bc-wcb-textarea-lg" data-on-keyup="billing.bc.wcb.checkTextLimit" data-max-length="240" id="w_capreason" name="w_capreason"><carlos:encode value="${wcbPage.fields()['w_capreason']}" context="html"/></textarea></td>
            </tr>
            <tr id="forthSection3">
                <td valign="top">Estimated time before the worker will be able to return to the workplace.</td>
                <td>
                    <input type="radio" id="w_estimate_0" value="0" name="w_estimate"<c:if test="${wcbPage.fields()['w_estimate'] eq '0'}"> checked="checked"</c:if>/><label for="w_estimate_0">At Work</label><br/>
                    <input type="radio" id="w_estimate_1" value="1" name="w_estimate"<c:if test="${wcbPage.fields()['w_estimate'] eq '1'}"> checked="checked"</c:if>/><label for="w_estimate_1">1-6 days</label>
                    <input type="radio" id="w_estimate_2" value="2" name="w_estimate"<c:if test="${wcbPage.fields()['w_estimate'] eq '2'}"> checked="checked"</c:if>/><label for="w_estimate_2">7-13 days</label><br/>
                    <input type="radio" id="w_estimate_3" value="3" name="w_estimate"<c:if test="${wcbPage.fields()['w_estimate'] eq '3'}"> checked="checked"</c:if>/><label for="w_estimate_3">14-20 days</label>
                    <input type="radio" id="w_estimate_9" value="9" name="w_estimate"<c:if test="${wcbPage.fields()['w_estimate'] eq '9'}"> checked="checked"</c:if>/><label for="w_estimate_9">20 days</label>
                </td>
            </tr>
            <tr id="forthSection4">
                <td>If appropriate, is the worker now ready for a rehabilitation program?</td>
                <td>
                    <input type="radio" id="w_rehab_Y" value="Y" name="w_rehab" data-on-click="billing.bc.wcb.toggleElement" data-target-id="forthSection5" data-show="true"<c:if test="${wcbPage.fields()['w_rehab'] eq 'Y'}"> checked="checked"</c:if>/>
                    <label for="w_rehab_Y">Yes</label>
                    <input type="radio" id="w_rehab_N" value="N" name="w_rehab" data-on-click="billing.bc.wcb.toggleElement" data-target-id="forthSection5" data-show="false"<c:if test="${wcbPage.fields()['w_rehab'] eq 'N'}"> checked="checked"</c:if>/>
                    <label for="w_rehab_N">No</label>
                </td>
            </tr>
            <tr id="forthSection5">
                <td>If Yes, Select &quot;WCP&quot; or Other</td>
                <td>
                    <input type="radio" id="w_rehabtype_C" value="C" name="w_rehabtype"<c:if test="${wcbPage.fields()['w_rehabtype'] eq 'C'}"> checked="checked"</c:if>/><label for="w_rehabtype_C">WCP</label>
                    <input type="radio" id="w_rehabtype_O" value="O" name="w_rehabtype"<c:if test="${wcbPage.fields()['w_rehabtype'] eq 'O'}"> checked="checked"</c:if>/><label for="w_rehabtype_O">Other</label>
                </td>
            </tr>
            <tr id="forthSection6">
                <td>Do you wish to consult with WCB physician or nurse advisor?</td>
                <td>
                    <input type="radio" id="w_wcbadvisor_Y" value="Y" name="w_wcbadvisor"<c:if test="${wcbPage.fields()['w_wcbadvisor'] eq 'Y'}"> checked="checked"</c:if>/>
                    <label for="w_wcbadvisor_Y">Yes</label>
                    <input type="radio" id="w_wcbadvisor_N" value="N" name="w_wcbadvisor"<c:if test="${wcbPage.fields()['w_wcbadvisor'] eq 'N'}"> checked="checked"</c:if>/>
                    <label for="w_wcbadvisor_N">No</label>
                </td>
            </tr>
            <tr id="forthSection7">
                <td><label for="w_estimatedate">If possible, please estimate date of Maximal Medical Recovery</label></td>
                <td>
                    <input type="text" readonly="readonly" id="w_estimatedate" name="w_estimatedate"
                           data-on-click="billing.bc.wcb.clearField" data-field-id="w_estimatedate"
                           value="${carlos:forHtmlAttribute(wcbPage.fields()['w_estimatedate'])}"/>
                    <a id="hlEDate"><img title="Calendar" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif" alt="Calendar" border="0"/></a>
                </td>
            </tr>
            <tr id="forthSection8">
                <td>Further Correspondence to Follow: (2nd electronic form or paper)</td>
                <td>
                    <input type="radio" id="w_tofollow_Y" value="Y" name="w_tofollow"<c:if test="${wcbPage.fields()['w_tofollow'] eq 'Y'}"> checked="checked"</c:if>/>
                    <label for="w_tofollow_Y">Yes</label>
                    <input type="radio" id="w_tofollow_N" value="N" name="w_tofollow"<c:if test="${wcbPage.fields()['w_tofollow'] eq 'N'}"> checked="checked"</c:if>/>
                    <label for="w_tofollow_N">No</label>
                </td>
            </tr>
            <tr>
                <td><label for="w_payeeno">Payee Number:</label> <input type="text" readonly="readonly" id="w_payeeno" name="w_payeeno" size="5" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_payeeno'])}"/></td>
                <td><label for="w_pracno">Provider No:</label> <input type="text" readonly="readonly" id="w_pracno" name="w_pracno" size="5" value="${carlos:forHtmlAttribute(wcbPage.fields()['w_pracno'])}"/>(<carlos:encode value="${wcbPage.pracName()}" context="html"/>)</td>
            </tr>
            <tr>
                <td colspan="2" align="center" valign="top" class="SectionHead">
                    <input type="button" data-on-click="billing.bc.wcb.checkAsciiDiagnosis"/>
                    <%-- A saved form opens for viewing only (#4947): every save stores a new row. --%>
                    <c:if test="${not wcbPage.readonly()}">
                        <input type="submit" id="save" value="Save"/>|
                        <input type="submit" id="saveAndClose" value="Save and Close"
                               formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/formwcbSaveAndClose"/>|
                        <c:if test="${not wcbPage.hideToBill()}">
                            <input type="submit" id="saveAndBill" value="Save and Bill"
                                   formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/formwcbSaveAndBill"/>|
                        </c:if>
                    </c:if>
                    <input type="button" value="Cancel" data-on-click="close-window"/> |
                    <input type="button" value="Print" data-on-click="print-page"/>
                </td>
            </tr>
        </table>
    </form>

    <div id="Layer1" class="bc-wcb-layer-codes">
        <table width="100%" border="1" cellspacing="0" cellpadding="1" class="bc-wcb-layer-table" align="center">
            <tr class="SectionHead">
                <td class="wcblayerTitle">Code</td>
                <td class="wcblayerTitle">&nbsp;</td>
                <td class="wcblayerTitle">Description</td>
                <td class="wcblayerTitle" align="right"><a href="#" data-on-click="billing.bc.wcb.hideLayer" data-layer-id="Layer1" class="bc-wcb-close-link">X</a></td>
            </tr>
            <tr class="SectionHead">
                <td class="wcblayerTitle"><a href="#" data-on-click="billing.bc.wcb.quickPickCode" data-code="19937">19937</a></td>
                <td class="wcblayerItem">&nbsp;</td>
                <td colspan="2" class="wcblayerItem">WCB FIRST TELEPLAN E-FORM REPORT OF INJURY</td>
            </tr>
            <tr class="SectionHead">
                <td class="wcblayerTitle"><a href="#" data-on-click="billing.bc.wcb.quickPickCode" data-code="19938">19938</a></td>
                <td class="wcblayerItem">&nbsp;</td>
                <td colspan="2" class="wcblayerItem">WCB TELEPLAN E-FORM REC'D WITHIN 6-7 DAYS</td>
            </tr>
            <tr class="SectionHead">
                <td class="wcblayerTitle"><a href="#" data-on-click="billing.bc.wcb.quickPickCode" data-code="19939">19939</a></td>
                <td class="wcblayerItem">&nbsp;</td>
                <td colspan="2" class="wcblayerItem">WCB TELEPLAN E-FORM 8 REC'D WITHIN 10 DAYS OF FAX</td>
            </tr>
            <tr class="SectionHead">
                <td class="wcblayerTitle"><a href="#" data-on-click="billing.bc.wcb.quickPickCode" data-code="19940">19940</a></td>
                <td class="wcblayerItem">&nbsp;</td>
                <td colspan="2" class="wcblayerItem">WCB TELEPLAN E-FORM 11 REC'D WITHIN 5 DAYS OF SERV</td>
            </tr>
            <tr class="SectionHead">
                <td class="wcblayerTitle"><a href="#" data-on-click="billing.bc.wcb.quickPickCode" data-code="19941">19941</a></td>
                <td class="wcblayerItem">&nbsp;</td>
                <td colspan="2" class="wcblayerItem">WCB TELEPLAN E-FORM 11 REC'D WITHIN 6-7 DAYS</td>
            </tr>
            <tr class="SectionHead">
                <td class="wcblayerTitle"><a href="#" data-on-click="billing.bc.wcb.quickPickCode" data-code="19943">19943</a></td>
                <td class="wcblayerItem">&nbsp;</td>
                <td colspan="2" class="wcblayerItem">WCB E-FORM 8 RESUBMISSION, NO CHARGE</td>
            </tr>
            <tr class="SectionHead">
                <td class="wcblayerTitle"><a href="#" data-on-click="billing.bc.wcb.quickPickCode" data-code="19944">19944</a></td>
                <td class="wcblayerItem">&nbsp;</td>
                <td colspan="2" class="wcblayerItem">WCB E-FORM 11 SUBMISSION</td>
            </tr>
        </table>
    </div>

    <div id="claimLayer" class="bc-wcb-layer">
        <table width="98%" border="0" cellspacing="1" cellpadding="1" align="center">
            <tr class="SectionHead">
                <td class="wcblayerTitle">Claim #</td>
                <td class="wcblayerTitle" align="right"><a href="#" data-on-click="billing.bc.wcb.hideLayer" data-layer-id="claimLayer" class="bc-wcb-close-link">X</a></td>
            </tr>
            <c:forEach var="claim" items="${wcbPage.claims()}">
                <tr class="SectionHead">
                    <td class="wcblayerTitle">
                        <a href="#"
                           data-on-click="billing.bc.wcb.setClaim"
                           data-wcb-no="${carlos:forHtmlAttribute(claim.claimNumber())}"
                           data-emp-name="${carlos:forHtmlAttribute(claim.empName())}"
                           data-op-address="${carlos:forHtmlAttribute(claim.opAddress())}"
                           data-op-city="${carlos:forHtmlAttribute(claim.opCity())}"
                           data-emp-area="${carlos:forHtmlAttribute(claim.empArea())}"
                           data-emp-phone="${carlos:forHtmlAttribute(claim.empPhone())}"
                           data-icd9="${carlos:forHtmlAttribute(claim.icd9())}"
                           data-bp="${carlos:forHtmlAttribute(claim.bp())}"
                           data-side="${carlos:forHtmlAttribute(claim.side())}"
                           data-noi="${carlos:forHtmlAttribute(claim.noi())}"
                           data-doi="${carlos:forHtmlAttribute(claim.doi())}"><carlos:encode value="${claim.claimNumber()}" context="html"/></a>
                    </td>
                    <td class="wcblayerItem">&nbsp;</td>
                </tr>
            </c:forEach>
        </table>
    </div>

    <div id="employerLayer" class="bc-wcb-layer">
        <table width="98%" border="0" cellspacing="1" cellpadding="1" align="center">
            <tr class="SectionHead">
                <td class="wcblayerTitle">Employer's Name</td>
                <td class="wcblayerTitle">Operating Address</td>
                <td class="wcblayerTitle">Operating City</td>
                <td class="wcblayerTitle">Employers Telephone No</td>
                <td class="wcblayerTitle" align="right"><a href="#" data-on-click="billing.bc.wcb.hideLayer" data-layer-id="employerLayer" class="bc-wcb-close-link">X</a></td>
            </tr>
            <c:forEach var="emp" items="${wcbPage.employers()}">
                <tr class="SectionHead">
                    <td class="wcblayerTitle">
                        <a href="#"
                           data-on-click="billing.bc.wcb.setEmployer"
                           data-emp-name="${carlos:forHtmlAttribute(emp.empName())}"
                           data-op-address="${carlos:forHtmlAttribute(emp.opAddress())}"
                           data-op-city="${carlos:forHtmlAttribute(emp.opCity())}"
                           data-emp-area="${carlos:forHtmlAttribute(emp.empArea())}"
                           data-emp-phone="${carlos:forHtmlAttribute(emp.empPhone())}"><carlos:encode value="${emp.empName()}" context="html"/></a>
                    </td>
                    <td class="wcblayerTitle"><carlos:encode value="${emp.opAddress()}" context="html"/></td>
                    <td class="wcblayerTitle"><carlos:encode value="${emp.opCity()}" context="html"/></td>
                    <td class="wcblayerTitle"><carlos:encode value="${emp.empArea()}" context="html"/>-<carlos:encode value="${emp.empPhone()}" context="html"/></td>
                    <td colspan="2" class="wcblayerItem">&nbsp;</td>
                </tr>
            </c:forEach>
        </table>
    </div>
    </body>
</html>
