<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Supports billingShortcutPg1 in the Ontario billing workflow.
  Expected request model data includes: shortcutPg1Model.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<fmt:message key="global.javascript.calendar" var="calendarLangFile"/>
<carlos:scriptPolicy/>
<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Strict//EN"
"http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd">
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <title>HospitalBilling</title>
    <carlos:stylesheet href="/billing/CA/ON/billingON.css" type="text/css"/>

    <!-- calendar stylesheet -->
    <carlos:stylesheet href="/share/calendar/calendar.css" type="text/css" media="all" title="win2k-cold-1"/>
    <!-- main calendar program -->
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <!-- language for the calendar -->
    <carlos:script src="/share/calendar/lang/${calendarLangFile}" defer="defer"/>
    <!-- the following script defines the Calendar.setup helper function, which makes
           adding a calendar a matter of 1 or 2 lines of code. -->
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingShortcutPg1.js" defer="defer"/>
</head>

<body topmargin="0">
<div id="billingShortcutPg1Config" hidden
     data-start="billing.shortcut.pg1"
     data-context-path="${carlos:forHtmlAttribute(ctx)}"
     data-rma-enabled="${shortcutPg1Model.rmaEnabled ? 'true' : 'false'}"></div>
<div id="Layer1"
     style="position: absolute; left: 360px; top: 165px; width: 410px; height: 200px; z-index: 1; background-color: #FFCC00; layer-background-color: #FFCC00; border: 1px none #000000; visibility: hidden">
    <table width="98%" border="0" cellspacing="0" cellpadding="0"
           align=center>
        <tr bgcolor="#393764">
            <td width="96%" height="7" bgcolor="#FFCC00"><font size="-2"
                                                               face="Geneva, Arial, Helvetica, san-serif"
                                                               color="#000000"><b><fmt:message key="billing.billingform"/>
            </b></font></td>
            <td width="3%" bgcolor="#FFCC00" height="7"><b><a href="#"
                                                              data-on-click="billing.shortcut.layers" data-hide="Layer1">X</a></b>
            </td>
        </tr>

        <%-- service-type panel iterates the pre-loaded
             shortcutPg1Model.serviceTypes list. The assembler does the
             findServiceTypesByStatus call + sanitisation; the JSP just
             walks the result. --%>
        <c:forEach var="__st" items="${shortcutPg1Model.serviceTypes}" varStatus="__stStatus">
            <tr bgcolor="${__stStatus.count % 2 == 0 ? '#FFFFFF' : '#EEEEFF'}">
                <td colspan="2"><b><font size="-2" color="#7A388D"><a
                        href="${ctx}/billing/CA/ON/billingShortcutPg1View?billForm=${carlos:forUriComponent(__st.code)}&hotclick=&appointment_no=${carlos:forUriComponent(shortcutPg1Model.requestParamEchoes['appointment_no'])}&demographic_no=${carlos:forUriComponent(shortcutPg1Model.requestParamEchoes['demographic_no'])}&user_no=${carlos:forUriComponent(shortcutPg1Model.userProviderNo)}&apptProvider_no=${carlos:forUriComponent(shortcutPg1Model.requestParamEchoes['apptProvider_no'])}&providerview=${carlos:forUriComponent(shortcutPg1Model.providerView)}&appointment_date=${carlos:forUriComponent(shortcutPg1Model.requestParamEchoes['appointment_date'])}&status=${carlos:forUriComponent(shortcutPg1Model.requestParamEchoes['status'])}&start_time=${carlos:forUriComponent(shortcutPg1Model.requestParamEchoes['start_time'])}&bNewForm=1"
                        data-on-click="billing.shortcut.hideLayer" data-layer="Layer1"><carlos:encode value="${__st.name}" context="html"/>
                </a></font></b></td>
            </tr>
        </c:forEach>
    </table>
</div>
<div id="Layer2"
     style="position: absolute; left: 1px; top: 26px; width: 332px; height: 600px; z-index: 2; background-color: #FFCC00; layer-background-color: #FFCC00; border: 1px none #000000; visibility: hidden">
    <table width="98%" border="0" cellspacing="0" cellpadding="0"
           align=center>
        <tr>
            <td width="18%"><b><font size="-2"><fmt:message key="billing.hospitalBilling.formDxCode"/></font></b></td>
            <td width="76%"><b><font size="-2"><fmt:message key="billing.billingCorrection.formDescription"/></font></b></td>
            <td width="6%"><a href="#"
                              data-on-click="billing.shortcut.layers" data-hide="Layer2">X</a></td>
        </tr>

        <%-- dx-code panel iterates pre-loaded shortcutPg1Model.dxCodes. --%>
        <c:forEach var="__dx" items="${shortcutPg1Model.dxCodes}" varStatus="__dxStatus">
            <tr bgcolor="${__dxStatus.count % 2 == 0 ? '#FFFFFF' : '#EEEEFF'}">
                <td width="18%"><b><font size="-2" color="#7A388D"><a
                        href="#"
                        data-on-click="billing.shortcut.pickDxCode"
                        data-dx-code="<carlos:encode value='${__dx.code}' context='htmlAttribute'/>"><carlos:encode value="${__dx.code}" context="html"/>
                </a></font></b></td>
                <td colspan="2"><font size="-2" color="#7A388D"><a
                        href="#"
                        data-on-click="billing.shortcut.pickDxCode"
                        data-dx-code="<carlos:encode value='${__dx.code}' context='htmlAttribute'/>">
                    <carlos:encode value="${fn:length(__dx.description) < 56 ? __dx.description : fn:substring(__dx.description, 0, 55)}" context="html"/>
                </a></font></td>
            </tr>
        </c:forEach>
    </table>
</div>

<form method="post" name="titlesearch" action="${ctx}/billing/CA/ON/billingShortcutPg2View"
      data-on-submit="billing.shortcut.next">
    <table border="0" cellpadding="0" cellspacing="2" width="100%"
           bgcolor="#CCCCFF">
        <tr>
            <td>
                <table border="0" cellspacing="0" cellpadding="0" width="100%">
                    <tr>
                        <td><b><fmt:message key="billing.hospitalBilling.formOscarBilling"/> </b></td>
                        <td style="text-align: right;"><button type="submit" style="width: 120px;"><fmt:message key="billing.hospitalBilling.btnNext"/></button> <input type="button"
                                                                                name="button"
                                                                                value="<fmt:message key="global.btnExit"/>"
                                                                                style="width: 120px;"
                                                                                data-on-click="close-window"/></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td>
                <table border="0" cellspacing="0" cellpadding="0" width="100%">
                    <tr bgcolor="#33CCCC">
                        <td nowrap bgcolor="#FFCC99" width="10%" align="center">${carlos:forHtmlContent(shortcutPg1Model.demoName)}
                        </td>
                        <td bgcolor="#99CCCC" align="center"><font color="black"><fmt:message key="billing.hospitalBilling.msgDates"/><c:forEach var="__notice" items="${shortcutPg1Model.notices}"><br><span style="color:${__notice.kind eq 'error' ? 'red' : 'orange'};"><c:choose><c:when test="${__notice.bold}"><b><carlos:encode value="${__notice.text}" context="html"/></b></c:when><c:otherwise><carlos:encode value="${__notice.text}" context="html"/></c:otherwise></c:choose></span><br></c:forEach>
                        </font>
                        </td>
                    </tr>
                </table>

                <table border="1" cellspacing="0" cellpadding="0" width="100%"
                       bordercolorlight="#99A005" bordercolordark="#FFFFFF"
                       bgcolor="#FFFFFF">
                    <tr>
                        <td width="50%">

                            <table border="1" cellspacing="2" cellpadding="0" width="100%"
                                   bordercolorlight="#99A005" bordercolordark="#FFFFFF"
                                   bgcolor="ivory">
                                <tr>
                                    <td nowrap width="30%" align="center"><a id="trigger"
                                                                             href="#">[<fmt:message key="billing.servicedate"/>]</a><br>
                                        <textarea name="billDate" cols="11" rows="5"
                                                  readonly><carlos:encode value='${shortcutPg1Model.requestParamEchoes["billDate"]}' context="html"/></textarea>
                                    </td>
                                    <td nowrap align="center"><fmt:message key="billing.billingCorrection.formServiceCode"/> x <fmt:message key="billing.billingCorrection.formUnit"/><br>
                                        <input type="text" name="serviceDate0" size="5" maxlength="5"
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceDate0"]}' context="htmlAttribute"/>">x
                                        <input type="text" name="serviceUnit0" size="2" maxlength="2"
                                               style=""
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceUnit0"]}' context="htmlAttribute"/>"><br>
                                        <input type="text" name="serviceDate1" size="5" maxlength="5"
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceDate1"]}' context="htmlAttribute"/>">x
                                        <input type="text" name="serviceUnit1" size="2" maxlength="2"
                                               style=""
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceUnit1"]}' context="htmlAttribute"/>"><br>
                                        <input type="text" name="serviceDate2" size="5" maxlength="5"
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceDate2"]}' context="htmlAttribute"/>">x
                                        <input type="text" name="serviceUnit2" size="2" maxlength="2"
                                               style=""
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceUnit2"]}' context="htmlAttribute"/>"><br>
                                        <input type="text" name="serviceDate3" size="5" maxlength="5"
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceDate3"]}' context="htmlAttribute"/>">x
                                        <input type="text" name="serviceUnit3" size="2" maxlength="2"
                                               style=""
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceUnit3"]}' context="htmlAttribute"/>"><br>
                                        <input type="text" name="serviceDate4" size="5" maxlength="5"
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceDate4"]}' context="htmlAttribute"/>">x
                                        <input type="text" name="serviceUnit4" size="2" maxlength="2"
                                               style=""
                                               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["serviceUnit4"]}' context="htmlAttribute"/>">
                                    </td>
                                    <td valign="top">
                                        <table border="0" cellspacing="0" cellpadding="0" width="100%">
                                            <tr>
                                                <td><a href="#"
                                                       data-on-click="billing.shortcut.layers" data-show="Layer2" data-hide="Layer1"><fmt:message key="billing.hospitalBilling.formDx"/></a><br>
                                                    <input type="text" name="dxCode" size="5" maxlength="5"
                                                           data-on-dblclick="billing.shortcut.dxAttach" data-field="dxCode"
                                                           value="<carlos:encode value='${empty shortcutPg1Model.requestParamEchoes["dxCode"] ? shortcutPg1Model.dxCode : shortcutPg1Model.requestParamEchoes["dxCode"]}' context="htmlAttribute"/>">
                                                </td>
                                                <td>Cal.% mode<br>
                                                    <c:set var="__rulePerc" value="${shortcutPg1Model.requestParamEchoes['rulePerc']}"/>
                                                    <select name="rulePerc">
                                                        <option value="onlyAboveCode"
                                                                ${'onlyAboveCode' eq __rulePerc ? 'selected' : ''}>
                                                            <fmt:message key="billing.hospitalBilling.optAbove"/>
                                                        </option>
                                                        <option value="allAboveCode"
                                                                ${'allAboveCode' eq __rulePerc ? 'selected' : ''}>
                                                            <fmt:message key="billing.hospitalBilling.optAll"/></option>
                                                    </select></td>
                                            </tr>
                                        </table>

                                        <hr>
                                        <a href="#"
                                           data-on-click="billing.shortcut.referralAttach2"
                                           data-field="referralCode" data-name-field="referralDocName"><fmt:message key="billing.hospitalBilling.btnReferral"/>
                                        </a> <input type="text" name="referralCode" size="5"
                                                    maxlength="6"
                                                    value="<carlos:encode value='${empty shortcutPg1Model.requestParamEchoes["referralCode"] ? shortcutPg1Model.referralDoctorOhip : shortcutPg1Model.requestParamEchoes["referralCode"]}' context="htmlAttribute"/>"><br>
                                        <input type="text" name="referralDocName" size="22" maxlength="30"
                                               value="<carlos:encode value='${empty shortcutPg1Model.requestParamEchoes["referralDocName"] ? shortcutPg1Model.referralDoctorName : shortcutPg1Model.requestParamEchoes["referralDocName"]}' context="htmlAttribute"/>">
                                    </td>
                                </tr>
                            </table>

                        </td>
                        <td valign="top">

                            <table border="1" cellspacing="2" cellpadding="0" width="100%"
                                   bordercolorlight="#99A005" bordercolordark="#FFFFFF"
                                   bgcolor="#EEEEFF">
                                <tr>
                                    <td nowrap width="30%" align="center"><b><fmt:message key="billing.hospitalBilling.frmBillPhysician"/>
                                    </b></td>
                                    <td width="20%"><select name="xml_provider">
                                        <c:choose>
                                            <c:when test="${fn:length(shortcutPg1Model.providers) == 1}">
                                                <c:set var="__pr0" value="${shortcutPg1Model.providers[0]}"/>
                                                <option value="<carlos:encode value='${__pr0.proOHIP}' context='htmlAttribute'/>"
                                                        ${shortcutPg1Model.providerView eq __pr0.proOHIP ? 'selected' : ''}>
                                                    <b><carlos:encode value="${__pr0['last_name']}" context="html"/>,
                                                        <carlos:encode value="${__pr0['first_name']}" context="html"/>
                                                    </b></option>
                                            </c:when>
                                            <c:otherwise>
                                                <option value="000000"
                                                        ${shortcutPg1Model.providerView eq '000000' ? 'selected' : ''}><b><fmt:message key="billing.billingCorrection.msgSelectProvider"/>
                                                </b></option>
                                                <c:forEach var="__pr" items="${shortcutPg1Model.providers}">
                                                    <option value="<carlos:encode value='${__pr.proOHIP}' context='htmlAttribute'/>"
                                                            ${shortcutPg1Model.providerView eq __pr.proOHIP ? 'selected' : ''}>
                                                        <b><carlos:encode value="${__pr['last_name']}" context="html"/>,
                                                            <carlos:encode value="${__pr['first_name']}" context="html"/>
                                                        </b></option>
                                                </c:forEach>
                                            </c:otherwise>
                                        </c:choose>
                                    </select></td>
                                    <td nowrap width="30%" align="center"><b><fmt:message key="billing.hospitalBilling.frmAssgnPhysician"/></b></td>
                                    <td width="20%"><carlos:encode value="${shortcutPg1Model.assgProviderDisplay}" context="html"/>
                                        <c:if test="${shortcutPg1Model.assignedProviderUnavailable}">
                                            <div class="alert">Assigned physician name is temporarily unavailable. Verify the assigned provider before saving.</div>
                                        </c:if>
                                    </td>
                                </tr>
                                <tr>

                                    <td width="30%">
                                        <b><c:choose><c:when test="${shortcutPg1Model.rmaEnabled}">Clinic Nbr</c:when><c:otherwise><fmt:message key="billing.billingCorrection.formVisitType"/></c:otherwise></c:choose></b></td>
                                    <td width="20%"><select name="xml_visittype">
                                        <%-- clinic-nbr dropdown driven by pre-loaded
                                             shortcutPg1Model.clinicNbrs. The auto-select uses
                                             shortcutPg1Model.selectedClinicNbrPrefix from the user
                                             provider's comments XML. --%>
                                        <c:choose>
                                            <c:when test="${shortcutPg1Model.rmaEnabled}">
                                                <c:forEach var="__c" items="${shortcutPg1Model.clinicNbrs}">
                                                    <option value="<carlos:encode value='${__c.displayLabel}' context='htmlAttribute'/>" ${fn:startsWith(shortcutPg1Model.selectedClinicNbrPrefix, __c.nbrValue) ? 'selected' : ''}><carlos:encode value="${__c.displayLabel}" context="html"/>
                                                    </option>
                                                </c:forEach>
                                            </c:when>
                                            <c:otherwise>
                                                <option value="00| Clinic Visit"
                                                        ${fn:startsWith(shortcutPg1Model.visitType, '00') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formClinicVisit"/>
                                                </option>
                                                <option value="01| Outpatient Visit"
                                                        ${fn:startsWith(shortcutPg1Model.visitType, '01') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formOutpatientVisit"/>
                                                </option>
                                                <option value="02| Hospital Visit"
                                                        ${fn:startsWith(shortcutPg1Model.visitType, '02') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formHospitalVisit"/>
                                                </option>
                                                <option value="03| ER"
                                                        ${fn:startsWith(shortcutPg1Model.visitType, '03') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formER"/></option>
                                                <option value="04| Nursing Home"
                                                        ${fn:startsWith(shortcutPg1Model.visitType, '04') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formNursingHome"/>
                                                </option>
                                                <option value="05| Home Visit"
                                                        ${fn:startsWith(shortcutPg1Model.visitType, '05') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formHomeVisit"/>
                                                </option>
                                            </c:otherwise>
                                        </c:choose>
                                    </select></td>

                                    <td width="30%"><b>Billing Type</b></td>
                                    <td width="20%">
                                        <c:set var="__srtBillType" value="${shortcutPg1Model.requestParamEchoes['xml_billtype']}"/>
                                        <select name="xml_billtype">
                                            <option value="ODP | Bill OHIP"
                                                    ${fn:startsWith(__srtBillType, 'ODP') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeO"/>
                                            </option>
                                            <option value="PAT | Bill Patient"
                                                    ${fn:startsWith(__srtBillType, 'PAT') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeP"/>
                                            </option>
                                            <option value="WCB | Worker's Compensation Board"
                                                    ${fn:startsWith(__srtBillType, 'WCB') ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeW"/></option>
                                        </select></td>
                                </tr>
                                <tr>
                                    <td><b><fmt:message key="billing.billingCorrection.msgVisitLocation"/></b></td>
                                    <td colspan="3"><select name="xml_location">
                                        <c:set var="__strLocation" value="${empty shortcutPg1Model.requestParamEchoes['xml_location'] ? shortcutPg1Model.clinicView : shortcutPg1Model.requestParamEchoes['xml_location']}"/>
                                        <c:forEach var="__loc" items="${shortcutPg1Model.clinicLocations}">
                                            <c:set var="__locValue" value="${__loc.clinic_location_no}|${__loc.clinic_location_name}"/>
                                            <option
                                                    value="<carlos:encode value='${__locValue}' context='htmlAttribute'/>"
                                                    ${fn:startsWith(__strLocation, __loc.clinic_location_no) ? 'selected' : ''}>
                                                <carlos:encode value="${__loc.clinic_location_name}" context="html"/>
                                            </option>
                                        </c:forEach>
                                    </select></td>
                                </tr>
                                <%--
                                    SLI-code dropdown auto-select reads from
                                    shortcutPg1Model.selectedXmlPSli (assembler pre-loaded
                                    the user-provider's xml_p_sli comments-XML field).
                                --%>
                                <c:set var="__prSli" value="${shortcutPg1Model.selectedXmlPSli}"/>
                                <tr>
                                    <td><b><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode"/></b></td>
                                    <td colspan="3">
                                        <select name="xml_slicode">

                                            <option value="<carlos:encode value='${shortcutPg1Model.clinicNo}' context='htmlAttribute'/>"><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.NA"/></option>

                                            <option value="HDS " ${__prSli eq 'HDS' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HDS"/></option>

                                            <option value="HED " ${__prSli eq 'HED' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HED"/></option>

                                            <option value="HIP " ${__prSli eq 'HIP' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HIP"/></option>

                                            <option value="HOP " ${__prSli eq 'HOP' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HOP"/></option>

                                            <option value="HRP " ${__prSli eq 'HRP' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HRP"/></option>

                                            <option value="IHF " ${__prSli eq 'IHF' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.IHF"/></option>

                                            <option value="OFF " ${__prSli eq 'OFF' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.OFF"/></option>

                                            <option value="OTN " ${__prSli eq 'OTN' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.OTN"/></option>

                                            <option value="PDF " ${__prSli eq 'PDF' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.PDF"/></option>

                                            <option value="RTF " ${__prSli eq 'RTF' ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.RTF"/></option>
                                        </select>
                                    </td>
                                </tr>
                                <tr>
                                    <td><b><fmt:message key="billing.admissiondate"/></b></td>
                                    <td>
                                        <input type="text" name="xml_vdate" id="xml_vdate"
                                               value="<carlos:encode value='${empty shortcutPg1Model.requestParamEchoes["xml_vdate"] ? shortcutPg1Model.admissionDate : shortcutPg1Model.requestParamEchoes["xml_vdate"]}' context="htmlAttribute"/>"
                                               size='10' maxlength='10'> <img
                                            src="${ctx}/images/cal.gif" id="xml_vdate_cal"></td>
                                    <td colspan="2"><a href="#"
                                                       data-on-click="billing.shortcut.layers" data-show="Layer1"><fmt:message key="billing.billingform"/>
                                    </a>:</font></b> <carlos:encode value="${shortcutPg1Model.currentFormName}" context="html"/>
                                    </td>

                                </tr>
                            </table>

                        </td>
                    </tr>
                </table>

            </td>
        </tr>
        <tr>
            <td>

                <table width="100%" border="0" cellspacing="0" cellpadding="0"
                       height="137">
                    <tr>
                        <td valign="top" width="33%">

                            <table width="100%" border="1" cellspacing="0" cellpadding="0"
                                   height="0" bordercolorlight="#99A005" bordercolordark="#FFFFFF">
                                <tr bgcolor="#CCCCFF">
                                    <th width="10%" nowrap><font size="-1" color="#000000"><carlos:encode value="${shortcutPg1Model.headerTitle1}" context="html"/>
                                    </font></th>
                                    <th width="70%" bgcolor="#CCCCFF"><font size="-1"
                                                                            color="#000000">Description</font></th>
                                    <th><font size="-1" color="#000000"> Fee</font></th>
                                </tr>
                                <c:forEach var="__svc1" items="${shortcutPg1Model.serviceCodeCol1}" varStatus="__svc1Status">
                                    <c:set var="__sc" value="${__svc1.serviceCode}"/>
                                    <c:set var="__codeKey" value="code_xml_${__sc}"/>
                                    <c:set var="__unitKey" value="unit_xml_${__sc}"/>
                                    <c:set var="__premium" value="${not empty shortcutPg1Model.propPremium[__sc] ? 'A' : ''}"/>
                                    <tr bgcolor="${__svc1Status.index % 2 == 0 ? '#FFFFFF' : '#EEEEFF'}">
                                        <td nowrap><input type="checkbox"
                                                          name="code_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>" value="checked"
                                            ${'checked' eq shortcutPg1Model.requestParamEchoes[__codeKey] ? 'checked' : ''}>
                                            <b><font size="-1"
                                                     color="${__premium eq 'A' ? '#993333' : 'black'}"><span
                                                    id="sc${__svc1Status.index}<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                    data-on-dblclick="billing.shortcut.pickServiceCode"><carlos:encode value="${__sc}" context="html"/></span></font></b>
                                            <input type="text" name="unit_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                   value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes[__unitKey]}' context="htmlAttribute"/>"
                                                   size="1" maxlength="2" style="width: 20px; height: 12px;"></td>
                                        <td <c:if test="${fn:length(__svc1.serviceDesc) > 30}">title="<carlos:encode value='${__svc1.serviceDesc}' context='htmlAttribute'/>"</c:if>><font
                                                size="-1"><carlos:encode value="${fn:length(__svc1.serviceDesc) > 30 ? fn:substring(__svc1.serviceDesc, 0, 30).concat('...') : __svc1.serviceDesc}" context="html"/>
                                            <input type="hidden" name="desc_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                   value="<carlos:encode value='${__svc1.serviceDesc}' context='htmlAttribute'/>"/>
                                            <input type="hidden" name="sli_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>" value="<carlos:encode value='${__svc1.serviceSLI}' context='htmlAttribute'/>"/>
                                        </font></td>
                                        <td align="right"><font size="-1"><carlos:encode value="${__svc1.serviceDisp}" context="html"/>
                                        </font> <input
                                                type="hidden" name="price_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                value="<carlos:encode value='${__svc1.serviceDisp}' context='htmlAttribute'/>"/> <input type="hidden"
                                                                                  name="perc_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                                                  value="<carlos:encode value='${__svc1.servicePercentage}' context='htmlAttribute'/>"/>
                                        </td>
                                    </tr>
                                </c:forEach>
                            </table>

                        </td>
                        <td width="33%" valign="top">

                            <table width="100%" border="1" cellspacing="0" cellpadding="0"
                                   height="0" bordercolorlight="#99A005" bordercolordark="#FFFFFF">
                                <tr bgcolor="#CCCCFF">
                                    <th width="10%" nowrap><font size="-1" color="#000000"><carlos:encode value="${shortcutPg1Model.headerTitle2}" context="html"/>
                                    </font></th>
                                    <th width="70%" bgcolor="#CCCCFF"><font size="-1"
                                                                            color="#000000">Description</font></th>
                                    <th><font size="-1" color="#000000"> Fee</font></th>
                                </tr>
                                <c:forEach var="__svc2" items="${shortcutPg1Model.serviceCodeCol2}" varStatus="__svc2Status">
                                    <c:set var="__sc" value="${__svc2.serviceCode}"/>
                                    <c:set var="__codeKey" value="code_xml_${__sc}"/>
                                    <c:set var="__unitKey" value="unit_xml_${__sc}"/>
                                    <c:set var="__premium" value="${not empty shortcutPg1Model.propPremium[__sc] ? 'A' : ''}"/>
                                    <tr bgcolor="${__svc2Status.index % 2 == 0 ? '#FFFFFF' : '#EEEEFF'}">
                                        <td nowrap><input type="checkbox"
                                                          name="code_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>" value="checked"
                                                ${'checked' eq shortcutPg1Model.requestParamEchoes[__codeKey] ? 'checked' : ''} />
                                            <b><font size="-1"
                                                     color="${__premium eq 'A' ? '#993333' : 'black'}"><span
                                                    id="sc${__svc2Status.index}<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                    data-on-dblclick="billing.shortcut.pickServiceCode"><carlos:encode value="${__sc}" context="html"/></span></font></b>
                                            <input type="text" name="unit_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                   value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes[__unitKey]}' context="htmlAttribute"/>"
                                                   size="1" maxlength="2" style="width: 20px; height: 12px;"/></td>
                                        <td <c:if test="${fn:length(__svc2.serviceDesc) > 30}">title="<carlos:encode value='${__svc2.serviceDesc}' context='htmlAttribute'/>"</c:if>><font
                                                size="-1"><carlos:encode value="${fn:length(__svc2.serviceDesc) > 30 ? fn:substring(__svc2.serviceDesc, 0, 30).concat('...') : __svc2.serviceDesc}" context="html"/>
                                            <input type="hidden" name="desc_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                   value="<carlos:encode value='${__svc2.serviceDesc}' context='htmlAttribute'/>"/> </font></td>
                                        <td align="right"><font size="-1"><carlos:encode value="${__svc2.serviceDisp}" context="html"/>
                                        </font> <input
                                                type="hidden" name="price_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                value="<carlos:encode value='${__svc2.serviceDisp}' context='htmlAttribute'/>"/> <input type="hidden"
                                                                                  name="perc_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                                                  value="<carlos:encode value='${__svc2.servicePercentage}' context='htmlAttribute'/>"/>
                                            <input type="hidden" name="sli_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>" value="<carlos:encode value='${__svc2.serviceSLI}' context='htmlAttribute'/>"/>
                                        </td>
                                    </tr>
                                </c:forEach>
                            </table>

                        </td>
                        <td width="33%" valign="top">

                            <table width="100%" border="1" cellspacing="0" cellpadding="0"
                                   height="0" bordercolorlight="#99A005" bordercolordark="#FFFFFF">
                                <tr bgcolor="#CCCCFF">
                                    <th width="10%" nowrap><font size="-1" color="#000000"><carlos:encode value="${shortcutPg1Model.headerTitle3}" context="html"/>
                                    </font></th>
                                    <th width="70%" bgcolor="#CCCCFF"><font size="-1"
                                                                            color="#000000"><fmt:message key="billing.service.desc"/></font></th>
                                    <th><font size="-1" color="#000000"> <fmt:message key="billing.service.fee"/></font></th>
                                </tr>
                                <c:forEach var="__svc3" items="${shortcutPg1Model.serviceCodeCol3}" varStatus="__svc3Status">
                                    <c:set var="__sc" value="${__svc3.serviceCode}"/>
                                    <c:set var="__codeKey" value="code_xml_${__sc}"/>
                                    <c:set var="__unitKey" value="unit_xml_${__sc}"/>
                                    <c:set var="__premium" value="${not empty shortcutPg1Model.propPremium[__sc] ? 'A' : ''}"/>
                                    <tr bgcolor="${__svc3Status.index % 2 == 0 ? '#FFFFFF' : '#EEEEFF'}">
                                        <td nowrap><input type="checkbox"
                                                          name="code_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>" value="checked"
                                                ${'checked' eq shortcutPg1Model.requestParamEchoes[__codeKey] ? 'checked' : ''} />
                                            <b><font size="-1"
                                                     color="${__premium eq 'A' ? '#993333' : 'black'}"><span
                                                    id="sc${__svc3Status.index}<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                    data-on-dblclick="billing.shortcut.pickServiceCode"><carlos:encode value="${__sc}" context="html"/></span></font></b>
                                            <input type="text" name="unit_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                   value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes[__unitKey]}' context="htmlAttribute"/>"
                                                   size="1" maxlength="2" style="width: 20px; height: 12px;"/></td>
                                        <td <c:if test="${fn:length(__svc3.serviceDesc) > 30}">title="<carlos:encode value='${__svc3.serviceDesc}' context='htmlAttribute'/>"</c:if>><font
                                                size="-1"><carlos:encode value="${fn:length(__svc3.serviceDesc) > 30 ? fn:substring(__svc3.serviceDesc, 0, 30).concat('...') : __svc3.serviceDesc}" context="html"/>
                                            <input type="hidden" name="desc_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                   value="<carlos:encode value='${__svc3.serviceDesc}' context='htmlAttribute'/>"/> </font></td>
                                        <td align="right"><font size="-1"><carlos:encode value="${__svc3.serviceDisp}" context="html"/>
                                        </font> <input
                                                type="hidden" name="price_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                value="<carlos:encode value='${__svc3.serviceDisp}' context='htmlAttribute'/>"/> <input type="hidden"
                                                                                  name="perc_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>"
                                                                                  value="<carlos:encode value='${__svc3.servicePercentage}' context='htmlAttribute'/>"/>
                                            <input type="hidden" name="sli_xml_<carlos:encode value='${__sc}' context='htmlAttribute'/>" value="<carlos:encode value='${__svc3.serviceSLI}' context='htmlAttribute'/>"/>
                                        </td>
                                    </tr>
                                </c:forEach>
                            </table>

                        </td>
                    </tr>
                </table>

            </td>
        </tr>

        <input type="hidden" name="clinic_no" value="<carlos:encode value='${shortcutPg1Model.clinicNo}' context='htmlAttribute'/>"/>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(shortcutPg1Model.demoNo)}"/>
        <input type="hidden" name="appointment_no" value="${carlos:forHtmlAttribute(shortcutPg1Model.apptNo)}"/>

        <input type="hidden" name="ohip_version" value="V03G"/>
        <input type="hidden" name="hin" value="<carlos:encode value='${shortcutPg1Model.demoHin}' context='htmlAttribute'/>"/>

        <input type="hidden" name="start_time"
               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["start_time"]}' context="htmlAttribute"/>"/>

        <input type="hidden" name="demographic_dob" value="<carlos:encode value='${shortcutPg1Model.demoDob}' context='htmlAttribute'/>"/>

        <input type="hidden" name="apptProvider_no"
               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["apptProvider_no"]}' context="htmlAttribute"/>"/>
        <input type="hidden" name="asstProvider_no"
               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["asstProvider_no"]}' context="htmlAttribute"/>"/>

        <input type="hidden" name="demographic_name" value="${carlos:forHtmlAttribute(shortcutPg1Model.demoName)}"/>
        <input type="hidden" name="providerview" value="${carlos:forHtmlAttribute(shortcutPg1Model.providerView)}"/>
        <input type="hidden" name="appointment_date"
               value="<carlos:encode value='${shortcutPg1Model.requestParamEchoes["appointment_date"]}' context="htmlAttribute"/>"/>
        <input type="hidden" name="assgProvider_no"
               value="${carlos:forHtmlAttribute(shortcutPg1Model.assignedProviderNo)}"/>
        <input type="hidden" name="billForm" value="${carlos:forHtmlAttribute(shortcutPg1Model.ctlBillForm)}"/>

    </table>
</form>

<br/>
<c:if test="${shortcutPg1Model.historyUnavailable}">
    <div class="alert alert-danger" role="alert" style="margin: 8px 0;">
        <strong>Billing history unavailable.</strong>
        The lookup failed; the table below is empty even if this patient
        has prior bills. Verify history through another channel before
        submitting to avoid duplicate billing.
    </div>
</c:if>
<c:if test="${shortcutPg1Model.historyPartial}">
    <div class="alert alert-warning" role="alert" style="margin: 8px 0;">
        <strong>Billing history may be incomplete.</strong>
        <carlos:encode value="${shortcutPg1Model.historyPartialRowCount}" context="html"/>
        history row(s) could not be displayed. Verify history through another
        channel before submitting to avoid duplicate billing.
    </div>
</c:if>
<%-- Both branches now iterate the unified billingHistory + billingHistoryDetails
     that the assembler builds for legacy and new-ON-billing modes alike. --%>
<c:choose>
    <c:when test="${!shortcutPg1Model.newOnBilling}">
        <table border="0" cellpadding="0" cellspacing="2" width="100%"
               bgcolor="#CCCCFF">
            <tr>
                <td colspan="6" class="RowTop">${carlos:forHtmlContent(shortcutPg1Model.demoName)} - <b><fmt:message key="billing.hospitalBilling.frmBillHistory"/>
                </b> <fmt:message key="billing.hospitalBilling.frmLastFive"/></td>
            </tr>
            <tr>
                <td>
                    <table border="1" cellspacing="0" cellpadding="0"
                           bordercolorlight="#99A005" bordercolordark="#FFFFFF" width="100%"
                           bgcolor="#FFFFFF">
                        <tr bgcolor="#99CCCC" align="center">
                            <td nowrap><fmt:message key="billing.hospitalBilling.frmSerial"/></td>
                            <td nowrap><fmt:message key="billing.billingCorrection.msgBillingDate"/></td>
                            <td nowrap><fmt:message key="billing.hospitalBilling.frmApptAdmDate"/></td>
                            <td nowrap><fmt:message key="billing.billingCorrection.formServiceCode"/></td>
                            <td nowrap><fmt:message key="billing.hospitalBilling.formDx"/></td>
                            <td><fmt:message key="billing.hospitalBilling.frmCreateDate"/></td>
                        </tr>
                        <c:forEach var="__hist" items="${shortcutPg1Model.billingHistory}" varStatus="__histStatus">
                            <c:set var="__histD" value="${shortcutPg1Model.billingHistoryDetails[__histStatus.index]}"/>
                            <tr bgcolor="${__histStatus.index % 2 == 0 ? 'ivory' : '#EEEEFF'}" align="center">
                                <td><c:choose><c:when test="${empty __hist.billing_no}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__hist.billing_no}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __hist.billing_date}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__hist.billing_date}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __hist.visitdate}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__hist.visitdate}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __histD.service_code}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__histD.service_code}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __histD.diagnostic_code}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__histD.diagnostic_code}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __hist.update_date}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__hist.update_date}" context="html"/></c:otherwise></c:choose>
                                </td>
                            </tr>
                        </c:forEach>
                    </table>
                </td>
            </tr>
        </table>
    </c:when>
    <c:otherwise>
        <table border="0" cellpadding="1" cellspacing="2" width="100%"
               class="myIvory">
            <tr class="myYellow">
                <td colspan="6">${carlos:forHtmlContent(shortcutPg1Model.demoName)} - <b><fmt:message key="billing.hospitalBilling.frmBillHistory"/></b>
                    <fmt:message key="billing.hospitalBilling.frmLastFive"/>
                </td>
            </tr>
            <tr>
                <td>
                    <table border="1" cellspacing="0" cellpadding="1"
                           bordercolorlight="#99A005" bordercolordark="#FFFFFF" width="100%">
                        <tr class="myYellow" align="center">
                            <th><fmt:message key="billing.hospitalBilling.frmSerial"/></th>
                            <th><fmt:message key="billing.billingCorrection.msgBillingDate"/></th>
                            <th><fmt:message key="billing.hospitalBilling.frmApptAdmDate"/></th>
                            <th><fmt:message key="billing.billingCorrection.formServiceCode"/></th>
                            <th><fmt:message key="billing.hospitalBilling.formDx"/></th>
                            <th><fmt:message key="billing.hospitalBilling.frmCreateDate"/></th>
                        </tr>
                        <c:forEach var="__hist" items="${shortcutPg1Model.billingHistory}" varStatus="__histStatus">
                            <c:set var="__histD" value="${shortcutPg1Model.billingHistoryDetails[__histStatus.index]}"/>
                            <tr ${__histStatus.index % 2 == 0 ? 'class="myGreen"' : ''} align="center">
                                <td><c:choose><c:when test="${empty __hist.billing_no}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__hist.billing_no}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __hist.billing_date}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__hist.billing_date}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __hist.visitdate}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__hist.visitdate}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __histD.service_code}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__histD.service_code}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __histD.diagnostic_code}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__histD.diagnostic_code}" context="html"/></c:otherwise></c:choose>
                                </td>
                                <td><c:choose><c:when test="${empty __hist.update_date}">&nbsp;</c:when><c:otherwise><carlos:encode value="${__hist.update_date}" context="html"/></c:otherwise></c:choose>
                                </td>
                            </tr>
                        </c:forEach>
                    </table>
                </td>
            </tr>
        </table>
    </c:otherwise>
</c:choose>
</body>
</html>
