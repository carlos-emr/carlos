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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="carlos" prefix="carlos" %>
<%-- Corrects or settles a claim to WorkSafeBC. "correction" is a WcbCorrectionViewModel. --%>
<c:set var="claim" value="${correction.claim}"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <title>CARLOS Billing - Correction</title>

        <link rel="stylesheet" type="text/css" media="all" href="${pageContext.request.contextPath}/share/css/extractedFromPages.css"/>

        <link rel="stylesheet" href="${pageContext.request.contextPath}/share/css/oscar.css">
        <link rel="stylesheet" type="text/css" media="all"
              href="${pageContext.request.contextPath}/share/calendar/calendar.css" title="win2k-cold-1"/>
        <script src="${pageContext.request.contextPath}/share/javascript/Oscar.js"></script>
        <script src="${pageContext.request.contextPath}/share/calendar/calendar.js"></script>
        <script
                src="${pageContext.request.contextPath}/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"
                type="text/javascript"></script>
        <script src="${pageContext.request.contextPath}/share/calendar/calendar-setup.js"
                type="text/javascript"></script>

        <script type="text/javascript">
            function openCorrectionCodes(action, fieldId, width) {
                const field = document.getElementById(fieldId);
                const url = new URL("support/" + action, window.location.href);
                url.searchParams.set("form", field.form.name);
                url.searchParams.set("field", field.name);
                url.searchParams.set("searchStr", field.value);
                popup(400, width, url.href, field.name);
            }
        </script>
    </head>
    <body>
    <form name="TeleplanCorrectionFormWCB" action="${pageContext.request.contextPath}/billing/CA/BC/billingTeleplanCorrectionWCBSave" method="post">
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr bgcolor="#000000">
                <td height="40" width="10%"></td>
                <td width="90%" align="left">
                    <p><font face="Verdana, Arial, Helvetica, sans-serif"
                             color="#FFFFFF"> <b> <font
                            face="Arial, Helvetica, sans-serif" size="4"> oscar <font
                            size="3">Billing - Correction</font> </font> </b> </font></p>
                </td>
            </tr>
        </table>
        <table width="100%">
            <tr>
                <td colspan="2" class="SectionHead"><a href=#
                                                       <c:set var="__enc_1"><carlos:encode value="${claim.demographicNumber}" context="uriComponent"/></c:set>
                                                       onClick="popup(700,900,'${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>','
                                                           <fmt:message key="encounter.Index.popupPage2Window"/>');return false;"
                                                       title="<fmt:message key="provider.appointmentProviderAdminDay.msgMasterFile"/>">Patient
                    Information</a>
                    <input type="hidden"
                           name="demographicNumber" id="demographicNumber"
                        value="${carlos:forHtmlAttribute(claim.demographicNumber)}"/></td>
            </tr>
            <tr>
                <%-- The save copies these details from the chart, so typing here would be lost. --%>
                <td colspan="2" id="chartDetailsNote"><fmt:message key="oscar.billing.CA.BC.billingBC.wcb.correction.chartDetails"/></td>
            </tr>
            <tr>
                <td width="50%" align="left" valign="top">
                    <table width="100%">
                        <tr>
                            <td class="FormLabel"><label for="firstName">First Name:</label></td>
                            <td><input type="text" name="firstName" id="firstName" readonly
                                           value="${carlos:forHtmlAttribute(claim.firstName)}"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_mname">Middle Initial:</label></td>
                            <td><input type="text" name="w_mname" id="w_mname" maxlength="1"
                                           value="${carlos:forHtmlAttribute(claim.w_mname)}"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="lastName">Last Name:</label></td>
                            <td><input type="text" name="lastName" id="lastName" readonly
                                           value="${carlos:forHtmlAttribute(claim.lastName)}"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="yearOfBirth">Date Of Birth:</label></td>
                            <td><fmt:message key="encounter.search.demographicSearch.formBirthMonth" var="birthMonthLabel"/>
                                <fmt:message key="encounter.search.demographicSearch.formBirthDay" var="birthDayLabel"/>
                                <input type="text" name="yearOfBirth" id="yearOfBirth" readonly
                                           value="${carlos:forHtmlAttribute(claim.yearOfBirth)}" maxlength="4" size="4"/>
                                <input type="text" name="monthOfBirth" aria-label="${carlos:forHtmlAttribute(birthMonthLabel)}" readonly value="${carlos:forHtmlAttribute(claim.monthOfBirth)}"
                                    maxlength="2" size="2"/> <input type="text" name="dayOfBirth" aria-label="${carlos:forHtmlAttribute(birthDayLabel)}" readonly
                                                                        value="${carlos:forHtmlAttribute(claim.dayOfBirth)}" maxlength="2"
                                                                        size="2"/> Age:(
                                <carlos:encode value="${claim.age}"/> )
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="hin">HIN (PHN):</label></td>
                            <td><input type="text" name="hin" id="hin" readonly value="${carlos:forHtmlAttribute(claim.hin)}" /></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_gender">Gender:</label></td>
                            <td><input type="text" readonly="true" name="w_gender" id="w_gender"
                                           value="${carlos:forHtmlAttribute(claim.w_gender)}"/></td>
                        </tr>
                    </table>
                </td>
                <td width="50%" align="left" valign="top">
                    <table width="100%">
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="w_area">Area code:</label></td>
                            <td><input type="text" name="w_area" id="w_area" readonly value="${carlos:forHtmlAttribute(claim.w_area)}" />
                            </td>
                        </tr>
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="w_phone">Phone:</label></td>
                            <td><input type="text" name="w_phone" id="w_phone" readonly
                                           value="${carlos:forHtmlAttribute(claim.w_phone)}"/></td>
                        </tr>
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="address">Address:</label></td>
                            <td><input type="text" name="address" id="address" readonly
                                           value="${carlos:forHtmlAttribute(claim.address)}"/></td>
                        </tr>
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="city">City:</label></td>
                            <td><input type="text" name="city" id="city" readonly value="${carlos:forHtmlAttribute(claim.city)}" />
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="province">Province:</label></td>
                            <td><input type="text" name="province" id="province" readonly
                                           value="${carlos:forHtmlAttribute(claim.province)}"/></td>
                        </tr>
                        <tr>
                            <td style="width: 100px;" class="FormLabel"><label for="postal">Postal:</label></td>
                            <td><input type="text" name="postal" id="postal" readonly value="${carlos:forHtmlAttribute(claim.postal)}" />
                            </td>
                        </tr>
                    </table>
                </td>
                <!-- -->
            </tr>
        </table>
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr valign="top">
                <td width="50%">
                    <table width="100%">
                        <tr>
                            <td colspan="2" class="SectionHead">Employer Information</td>
                        </tr>
                        <tr>
                            <td width="50%" align="left" valign="top">
                                <table width="100%">
                                    <tr>
                                        <td class="FormLabel">Name:</td>
                                        <td><input type="text" name="w_empname" maxlength="25"
                                                       value="${carlos:forHtmlAttribute(claim.w_empname)}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Area code:</td>
                                        <td><input type="text" name="w_emparea" maxlength="3"
                                                       value="${carlos:forHtmlAttribute(claim.w_emparea)}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Phone:</td>
                                        <td><input type="text" name="w_empphone" maxlength="7"
                                                       value="${carlos:forHtmlAttribute(claim.w_empphone)}"/></td>
                                    </tr>
                                </table>
                            </td>
                            <td width="50%" align="left" valign="top">
                                <table width="100%">
                                    <tr>
                                        <td width="175" class="FormLabel">Operating Address:</td>
                                        <td><input type="text" name="w_opaddress" maxlength="25"
                                                       value="${carlos:forHtmlAttribute(claim.w_opaddress)}"/></td>
                                    </tr>
                                    <tr>
                                        <td width="175" class="FormLabel">Operating City:</td>
                                        <td><input type="text" name="w_opcity" maxlength="25"
                                                       value="${carlos:forHtmlAttribute(claim.w_opcity)}"/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
                <td>
                    <table width="100%">
                        <tr>
                            <td width="100%" colspan="4" class="SectionHead">Assessment</td>
                        </tr>
                        <tr>
                            <td>Capability:</td>
                            <td><select name="w_capability" id="w_capability">
                                <option value=""></option>
                                <option value="Y" ${claim.w_capability eq 'Y' ? 'selected' : ''}>Yes</option>
                                <option value="N" ${claim.w_capability eq 'N' ? 'selected' : ''}>No</option>
                            </select></td>
                            <td>Rehab:</td>
                            <td><select name="w_rehab" id="w_rehab">
                                <option value=""></option>
                                <option value="Y" ${claim.w_rehab eq 'Y' ? 'selected' : ''}>Yes</option>
                                <option value="N" ${claim.w_rehab eq 'N' ? 'selected' : ''}>No</option>
                            </select></td>
                        </tr>
                        <tr>
                            <td>Rehab Type:</td>
                            <td><select name="w_rehabtype" id="w_rehabtype">
                                <option value=""></option>
                                <option value="C" ${claim.w_rehabtype eq 'C' ? 'selected' : ''}>Work Conditioning</option>
                                <option value="O" ${claim.w_rehabtype eq 'O' ? 'selected' : ''}>Other</option>
                            </select></td>
                            <td>To Follow:</td>
                            <td><select name="w_tofollow" id="w_tofollow">
                                <option value=""></option>
                                <option value="Y" ${claim.w_tofollow eq 'Y' ? 'selected' : ''}>Yes</option>
                                <option value="N" ${claim.w_tofollow eq 'N' ? 'selected' : ''}>No</option>
                            </select></td>
                        </tr>


            </tr>
            <td>Advisor:</td>
            <td><select name="w_wcbadvisor" id="w_wcbadvisor">
                <option value=""></option>
                <option value="Y" ${claim.w_wcbadvisor eq 'Y' ? 'selected' : ''}>Yes</option>
                <option value="N" ${claim.w_wcbadvisor eq 'N' ? 'selected' : ''}>No</option>
            </select></td>
            </tr>
        </table>
        </td>
        </tr>
        </table>
        <table width="100%">
            <tr>
                <td colspan="2" class="SectionHead">Claim Information ( <carlos:encode value="${claim.dataSequenceNo}"/>
                    )
                </td>
            </tr>
            <tr>
                <td width="50%" align="left" valign="top">
                    <table width="100%">
                        <tr>
                            <td class="FormLabel">WCB Claim No:</td>
                            <td><input type="text" name="w_wcbno" maxlength="25"
                                           value="${carlos:forHtmlAttribute(claim.w_wcbno)}"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Billing Physician</td>
                            <td><select style="font-size:80%;" name="providerNo">
                                <c:forEach var="physician" items="${correction.physicians}">
                                    <option value="${carlos:forHtmlAttribute(physician.number)}" ${physician.number eq claim.providerNo ? 'selected' : ''}><carlos:encode value="${physician.number}"/> |
                                        <carlos:encode value="${physician.lastName}"/> ,
                                        <carlos:encode value="${physician.firstName}"/>
                                    </option>
                                </c:forEach>
                                <c:if test="${correction.physicianMissing}">
                                    <%-- An inactive physician. The save reads a blank as "keep the recorded one". --%>
                                    <option value="" selected><carlos:encode value="${claim.providerNo}"/></option>
                                </c:if>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Practioner Num:</td>
                            <td><carlos:encode value="${claim.w_pracno}"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Payee Num:</td>
                            <td><carlos:encode value="${claim.w_payeeno}"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Regular Physician:</td>
                            <td><select name="w_rphysician" id="w_rphysician">
                                <option value=""></option>
                                <option value="Y" ${claim.w_rphysician eq 'Y' ? 'selected' : ''}>Yes</option>
                                <option value="N" ${claim.w_rphysician eq 'N' ? 'selected' : ''}>No</option>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Duration:</td>
                            <td><select name="w_duration" id="w_duration">
                                <option value=""></option>
                                <option value="1" ${claim.w_duration eq '1' ? 'selected' : ''}>0-6 months</option>
                                <option value="2" ${claim.w_duration eq '2' ? 'selected' : ''}>7-12 months</option>
                                <option value="9" ${claim.w_duration eq '9' ? 'selected' : ''}> &gt;
                                    12 months</option>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Billing Unit:</td>
                            <td><input type="text" name="billingUnit" maxlength="3"
                                           value="${carlos:forHtmlAttribute(claim.billingUnit)}"/></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="billingAmount">Bill Amount:</label></td>
                            <td><input type="text" name="billingAmount" id="billingAmount" readonly
                                           value="${carlos:forHtmlAttribute(claim.billingAmount)}"/>
                                <%-- A correction keeps the billed amount. --%>
                                <a href="#" id="editBillAmount"
                                   onclick="popup(700,1000,'${pageContext.request.contextPath}/billing/CA/BC/reprocessBill?billingmaster_no=${carlos:forUriComponent(claim.id)}','editBill');return false;"><fmt:message key="oscar.billing.CA.BC.billingBC.wcb.correction.editAmount"/></a></td>
                        </tr>
                        <tr>
                            <td class="FormLabel" title="Internal Adjustment">Int. Adj.</td>
                            <td><label> Amount: <input name="adjAmount"
                                                       type="text" size="7" maxlength="7"> </label> <label> <input
                                    type="checkbox" name="adjType" value="1"/> debit </label></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_icd9">ICD 9:</label></td>
                            <td><input type="text" name="w_icd9" id="w_icd9" maxlength="5" value="${carlos:forHtmlAttribute(claim.w_icd9)}" />
                                <button type="button" onclick="openCorrectionCodes('Icd9', 'w_icd9', 575)">Codes</button>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_bp">Body Part:</label></td>
                            <td><input type="text" name="w_bp" id="w_bp" maxlength="5" value="${carlos:forHtmlAttribute(claim.w_bp)}" />
                                <button type="button" onclick="openCorrectionCodes('BodyPart', 'w_bp', 650)">Codes</button>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Side:</td>
                            <td colspan="2"><select name="w_side" id="w_side">
                                <option value=""></option>
                                <option value="B" ${claim.w_side eq 'B' ? 'selected' : ''}>Left and Right</option>
                                <option value="L" ${claim.w_side eq 'L' ? 'selected' : ''}>Left</option>
                                <option value="N" ${claim.w_side eq 'N' ? 'selected' : ''}>Not Applicable</option>
                                <option value="R" ${claim.w_side eq 'R' ? 'selected' : ''}>Right</option>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_noi">Nature Of Injury:</label></td>
                            <td><input type="text" name="w_noi" id="w_noi" maxlength="5" value="${carlos:forHtmlAttribute(claim.w_noi)}" />
                                <button type="button" onclick="openCorrectionCodes('NatureInjury', 'w_noi', 800)">Codes</button>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="wcbFeeItem">Fee Item:</label></td>
                            <td>
                                <input type="text" id="wcbFeeItem" name="${correction.extraFee ? 'w_extrafeeitem' : 'w_feeitem'}" maxlength="5"
                                       value="${carlos:forHtmlAttribute(correction.extraFee ? claim.w_extrafeeitem : claim.w_feeitem)}"/>
                                <button type="button" onclick="openCorrectionCodes('BillingFeeItem', 'wcbFeeItem', 575)">Codes</button>
                            </td>
                        </tr>
                        <tr>
                            <td class="FormLabel">Service Location:</td>
                            <td>
                                <select name="serviceLocation" style="font-size:80%;">
                                <c:forEach var="place" items="${correction.places}">
                                    <option value="${carlos:forHtmlAttribute(place.visitType)}" ${place.visitType eq claim.serviceLocation ? 'selected' : ''}>
                                            ${carlos:forHtmlContent(place.description)}
                                    </option>
                                </c:forEach>
                                <c:if test="${correction.placeMissing}">
                                    <option value="${carlos:forHtmlAttribute(claim.serviceLocation)}" selected>${carlos:forHtmlContent(claim.serviceLocation)}</option>
                                </c:if>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="FormLabel"><label for="w_reporttype">Report Type:</label></td>
                            <td><input type="text" name="w_reporttype" id="w_reporttype" maxlength="1"
                                           value="${carlos:forHtmlAttribute(claim.w_reporttype)}"/></td>
                        </tr>
                        <tr>


                            <td colspan="2">
                                <c:set var="billTypeFragment" value="${correction.billTypeFragment}" scope="request"/>
                                <!-- includes the Billing Type Drop Down List -->
                                <jsp:include flush="false" page="billType_frag.jsp">
                                    <jsp:param name="BillType" value="${claim.status}"/>
                                </jsp:include>
                            </td>
                        </tr>
                    </table>
                </td>
                <td width="50%" align="left" valign="top">
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>
                                <table width="100%">
                                    <tr>
                                        <td class="FormLabel">Disabled from Work:</td>
                                        <td>
                                            <select name="w_work">
                                                <option value=""></option>
                                                <option value="Y" ${claim.w_work eq 'Y' ? 'selected' : ''}>Yes</option>
                                                <option value="N" ${claim.w_work eq 'N' ? 'selected' : ''}>No</option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Date Of Injury:</td>
                                        <td>
                                            <input type="text" readonly="readonly" name="w_doi" value="${carlos:forHtmlAttribute(claim.w_doi)}"
                                                       id="w_doi"/>
                                            <a id="hlIDate">Date</a>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Service Date:</td>
                                        <td>
                                            <input type="text" readonly="readonly" name="w_servicedate"
                                                       value="${carlos:forHtmlAttribute(claim.w_servicedate)}" id="w_servicedate"/>
                                            <a id="hlSDate">Date</a>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Work Date:</td>
                                        <td>
                                            <input type="text" readonly="readonly" name="w_workdate"
                                                       value="${carlos:forHtmlAttribute(claim.w_workdate)}" id="w_workdate"/>
                                            <a id="hlWDate">Date</a>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Estimate:</td>
                                        <td>
                                            <select name="w_estimate">
                                                <option value=""></option>
                                                <option value="0" ${claim.w_estimate eq '0' ? 'selected' : ''}>At Work</option>
                                                <option value="1" ${claim.w_estimate eq '1' ? 'selected' : ''}>1-6 days</option>
                                                <option value="2" ${claim.w_estimate eq '2' ? 'selected' : ''}>7-13 days</option>
                                                <option value="3" ${claim.w_estimate eq '3' ? 'selected' : ''}>14-20 days</option>
                                                <option value="9" ${claim.w_estimate eq '9' ? 'selected' : ''}> &gt;
                                                    20 days
                                                </option>
                                            </select></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">Estimate Date:</td>
                                        <td><input type="text" readonly="true" name="w_estimatedate"
                                                       value="${carlos:forHtmlAttribute(claim.w_estimatedate)}" id="w_estimatedate"/>
                                            <a id="hlEDate">Date</a></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel">First Treatment:</td>
                                        <td><input type="text" name="w_ftreatment" maxlength="25"
                                                       value="${carlos:forHtmlAttribute(claim.w_ftreatment)}"/></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel"><label for="w_problem">Prior or other problems:</label></td>
                                        <td><textarea style="width:100%" name="w_problem" id="w_problem" maxlength="160"><carlos:encode value="${claim.w_problem}"/></textarea></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel"><label for="w_diagnosis">Diagnosis:</label></td>
                                        <td><textarea style="width:100%" name="w_diagnosis" id="w_diagnosis" maxlength="120"><carlos:encode value="${claim.w_diagnosis}"/></textarea></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel"><label for="w_clinicinfo">Clinical Info:</label></td>
                                        <td><textarea style="width:100%" name="w_clinicinfo" id="w_clinicinfo"><carlos:encode value="${claim.w_clinicinfo}"/></textarea></td>
                                    </tr>
                                    <tr>
                                        <td class="FormLabel"><label for="w_capreason">Physical or psychological restrictions:</label></td>
                                        <td><textarea style="width:100%" name="w_capreason" id="w_capreason" maxlength="240"><carlos:encode value="${claim.w_capreason}"/></textarea></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>&nbsp;</td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr valign="top">
                <td width="50%">
                    <table width="100%" border="0">
                        <tr class="SectionHead">
                            <td>Error Report</td>
                        </tr>
                        <tr>
                            <td align="left" valign="top">
                                <ul>
                                    <c:forEach var="refusal" items="${correction.refusals}">
                                        <li><carlos:encode value="${refusal}"/></li>
                                    </c:forEach>
                                </ul>
                            </td>
                        </tr>
                    </table>
                </td>
                <td>
                    <c:set var="billTransactions" value="${correction.billTransactions}" scope="request"/>
                    <jsp:include flush="false" page="billTransactions.jsp">
                        <jsp:param name="billNo" value="${claim.billingNo}"/>
                    </jsp:include>
                </td>
            </tr>
        </table>
        <table width="100%">
        </table>
        <input type="hidden" name="correctionFormId" value="${correction.report}"/>
        <input type="hidden" name="correctionVersion" value="${carlos:forHtmlAttribute(correction.correctionVersion)}"/>
        <input type="hidden" name="billingNo" id="billingNo" value="${carlos:forHtmlAttribute(claim.billingNo)}"/>
        <%-- The page's only id field: a repeated field arrives joined ("41, 41"), which the save cannot read. --%>
        <input type="hidden" name="id" id="id" value="${carlos:forHtmlAttribute(claim.id)}"/>
        <table width="100%">
            <tr>
                <td colspan="2" align="center" class="SectionHead"><a
                        href="${pageContext.request.contextPath}/billing/CA/BC/billingTeleplanCorrectionWCB?billing_no=${carlos:forUriComponent(claim.id)}">Refresh</a>
                    | <input type="button" name="Button" value="Close"
                             onClick="window.close();"> | <input type="button"
                                                                 name="Button" value="Print" onClick="window.print();">
                    | <c:if test="${not correction.settled}">
                    <input type="submit" id="saveCorrection" value="Submit"/>
                    <%-- A settled claim is not sent again, so settling must not force an answer nobody has. --%>
                    <input type="submit" id="settleBill" value="Settle Bill" formnovalidate
                           formaction="${pageContext.request.contextPath}/billing/CA/BC/billingTeleplanCorrectionWCBSettle"/>
                    </c:if>
                </td>
            </tr>
        </table>
        <script language='javascript'>

            Calendar.setup({
                inputField: "w_servicedate",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "hlSDate",
                singleClick: true,
                step: 1
            });

            //Calendar.setup({inputField:"w_servidedate",ifFormat:"y-mm-dd",button:"hlSDate",align:"Bl",singleClick:true});

            //Calendar.setup({inputField:"w_doi",ifFormat:"y-mm-dd",button:"hlIDate",align:"Bl",singleClick:true});

            Calendar.setup({
                inputField: "w_doi",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "hlIDate",
                singleClick: true,
                step: 1
            });


            //Calendar.setup({inputField:"w_workdate",ifFormat:"y-mm-dd",button:"hlWDate",align:"Bl",singleClick:true});

            Calendar.setup({
                inputField: "w_workdate",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "hlWDate",
                singleClick: true,
                step: 1
            });

            //Calendar.setup({inputField:"w_estimatedate",ifFormat:"y-mm-dd",button:"hlEDate",align:"Bl",singleClick:true});

            Calendar.setup({
                inputField: "w_estimatedate",
                ifFormat: "%Y-%m-%d",
                showsTime: false,
                button: "hlEDate",
                singleClick: true,
                step: 1
            });

            // WorkSafeBC wants these two answers only after a Yes. The save checks the same.
            function requireAnswerAfterYes(questionId, answerId) {
                const question = document.getElementById(questionId);
                const answer = document.getElementById(answerId);
                const update = () => {
                    answer.required = question.value === "Y";
                };
                question.addEventListener("change", update);
                update();
            }

            requireAnswerAfterYes("w_rphysician", "w_duration");
            requireAnswerAfterYes("w_rehab", "w_rehabtype");

        </script>
    </form>
    </body>
</html>
