<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title>INTAKE B. COUNSELLOR ASSESSMENT</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/formcounsellorassessment.css"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <style media="print">
            BODY {
                font-size: 85%;
            }

            TABLE {
                font-size: 85%;
            }
        </style>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartB.js" defer="defer"/>
    </head>
    <body>
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgNotSave" var="msgNotSave"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
    <fmt:message key="global.msgTypeANumber" var="msgTypeANumber"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="clinicalPartB"
          data-date-fields="dateAssessment,dateEnteredSeaton,dateExitedSeaton,dateLastDoctor1Contact,dateLastDoctor2Contact,dateLivedThere,dateLastContact1,dateLastContact2,dateLastContact3,dateLastContact4,whenMadeAppforOtherIncome"
          data-int-fields="year,drinksPerDay,drinksPerWeek,drinksPerMonth,yearsOfEducation,howLongEmployed,howLongUnemployed"
          data-currency-fields="amtOwing,howMuchYouReceive"
          data-msg-currency="You must type in a currency amount in the field."
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
          data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}"
          data-msg-number="${carlos:forHtmlAttribute(msgTypeANumber)}">

    <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="ID"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('ID', '0'))}"/>
        <input type="hidden" name="provider_no"
               value="${carlos:forHtmlAttribute(page.provNo)}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="CounsellorAssessment"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="provNo"
               value="${carlos:forHtmlAttribute(page.provNo)}"/>
        <input type="hidden" name="submit" value="exit"/>


        <table width="100%" border="0">
            <tr>
                <td width="5%"></td>

                <td>
                    <table width="95%" border="0">
                        <tr>
                            <td colspan="3" class="style63">INTAKE B. COUNSELLOR
                                ASSESSMENT
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td class="style76">Date of assessment (YYYY/MM/DD): <br>
                                <input type="text" name="dateAssessment"
                                       value="${carlos:forHtmlAttribute(page.values['dateAssessment'])}"></td>
                            <td class="style76">Assessment start time: <br>
                                <input type="text" name="assessStartTime"
                                       value="${carlos:forHtmlAttribute(page.values['assessStartTime'])}"> am
                                / pm</br>
                            </td>
                            <td class="style76">Date client entered Seaton House
                                (YYYY/MM/DD): &nbsp; <input type="text" name="dateEnteredSeaton"
                                                            value="${carlos:forHtmlAttribute(page.values['dateEnteredSeaton'])}">
                                <br>
                                Date client exited Seaton House (YYYY/MM/DD):
                                &nbsp;&nbsp;&nbsp;&nbsp; <input type="text" name="dateExitedSeaton"
                                                                value="${carlos:forHtmlAttribute(page.values['dateExitedSeaton'])}">
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="3" align="center" class="style51">CLIENT
                                INFORMATION
                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">Client's Surname <input
                                    type="text" name="clientSurname"
                                    value="${carlos:forHtmlAttribute(page.values['clientSurname'])}"></td>
                            <td align="left" class="style76">Client's First Name <input
                                    type="text" name="clientFirstName"
                                    value="${carlos:forHtmlAttribute(page.values['clientFirstName'])}"></td>
                            <td align="left" class="style76">Date of Birth<br>
                                (MM/DD/YYYY)<br>
                                <select name="month">
                                    <option value=""
                                            ${page.selectedMatch('month', '') ? 'selected' : ''}></option>
                                    <option value="1"
                                            ${page.selectedMatch('month', '1') ? 'selected' : ''}>1
                                    </option>
                                    <option value="2"
                                            ${page.selectedMatch('month', '2') ? 'selected' : ''}>2
                                    </option>
                                    <option value="3"
                                            ${page.selectedMatch('month', '3') ? 'selected' : ''}>3
                                    </option>
                                    <option value="4"
                                            ${page.selectedMatch('month', '4') ? 'selected' : ''}>4
                                    </option>
                                    <option value="5"
                                            ${page.selectedMatch('month', '5') ? 'selected' : ''}>5
                                    </option>
                                    <option value="6"
                                            ${page.selectedMatch('month', '6') ? 'selected' : ''}>6
                                    </option>
                                    <option value="7"
                                            ${page.selectedMatch('month', '7') ? 'selected' : ''}>7
                                    </option>
                                    <option value="8"
                                            ${page.selectedMatch('month', '8') ? 'selected' : ''}>8
                                    </option>
                                    <option value="9"
                                            ${page.selectedMatch('month', '9') ? 'selected' : ''}>9
                                    </option>
                                    <option value="10"
                                            ${page.selectedMatch('month', '10') ? 'selected' : ''}>10
                                    </option>
                                    <option value="11"
                                            ${page.selectedMatch('month', '11') ? 'selected' : ''}>11
                                    </option>
                                    <option value="12"
                                            ${page.selectedMatch('month', '12') ? 'selected' : ''}>12
                                    </option>
                                </select> <select name="day">
                                    <option value=""
                                            ${page.selectedMatch('day', '') ? 'selected' : ''}></option>
                                    <option value="1"
                                            ${page.selectedMatch('day', '1') ? 'selected' : ''}>1
                                    </option>
                                    <option value="2"
                                            ${page.selectedMatch('day', '2') ? 'selected' : ''}>2
                                    </option>
                                    <option value="3"
                                            ${page.selectedMatch('day', '3') ? 'selected' : ''}>3
                                    </option>
                                    <option value="4"
                                            ${page.selectedMatch('day', '4') ? 'selected' : ''}>4
                                    </option>
                                    <option value="5"
                                            ${page.selectedMatch('day', '5') ? 'selected' : ''}>5
                                    </option>
                                    <option value="6"
                                            ${page.selectedMatch('day', '6') ? 'selected' : ''}>6
                                    </option>
                                    <option value="7"
                                            ${page.selectedMatch('day', '7') ? 'selected' : ''}>7
                                    </option>
                                    <option value="8"
                                            ${page.selectedMatch('day', '8') ? 'selected' : ''}>8
                                    </option>
                                    <option value="9"
                                            ${page.selectedMatch('day', '9') ? 'selected' : ''}>9
                                    </option>
                                    <option value="10"
                                            ${page.selectedMatch('day', '10') ? 'selected' : ''}>10
                                    </option>
                                    <option value="11"
                                            ${page.selectedMatch('day', '11') ? 'selected' : ''}>11
                                    </option>
                                    <option value="12"
                                            ${page.selectedMatch('day', '12') ? 'selected' : ''}>12
                                    </option>
                                    <option value="13"
                                            ${page.selectedMatch('day', '13') ? 'selected' : ''}>13
                                    </option>
                                    <option value="14"
                                            ${page.selectedMatch('day', '14') ? 'selected' : ''}>14
                                    </option>
                                    <option value="15"
                                            ${page.selectedMatch('day', '15') ? 'selected' : ''}>15
                                    </option>
                                    <option value="16"
                                            ${page.selectedMatch('day', '16') ? 'selected' : ''}>16
                                    </option>
                                    <option value="17"
                                            ${page.selectedMatch('day', '17') ? 'selected' : ''}>17
                                    </option>
                                    <option value="18"
                                            ${page.selectedMatch('day', '18') ? 'selected' : ''}>18
                                    </option>
                                    <option value="19"
                                            ${page.selectedMatch('day', '19') ? 'selected' : ''}>19
                                    </option>
                                    <option value="20"
                                            ${page.selectedMatch('day', '20') ? 'selected' : ''}>20
                                    </option>
                                    <option value="21"
                                            ${page.selectedMatch('day', '21') ? 'selected' : ''}>21
                                    </option>
                                    <option value="22"
                                            ${page.selectedMatch('day', '22') ? 'selected' : ''}>22
                                    </option>
                                    <option value="23"
                                            ${page.selectedMatch('day', '23') ? 'selected' : ''}>23
                                    </option>
                                    <option value="24"
                                            ${page.selectedMatch('day', '24') ? 'selected' : ''}>24
                                    </option>
                                    <option value="25"
                                            ${page.selectedMatch('day', '25') ? 'selected' : ''}>25
                                    </option>
                                    <option value="26"
                                            ${page.selectedMatch('day', '26') ? 'selected' : ''}>26
                                    </option>
                                    <option value="27"
                                            ${page.selectedMatch('day', '27') ? 'selected' : ''}>27
                                    </option>
                                    <option value="28"
                                            ${page.selectedMatch('day', '28') ? 'selected' : ''}>28
                                    </option>
                                    <option value="29"
                                            ${page.selectedMatch('day', '29') ? 'selected' : ''}>29
                                    </option>
                                    <option value="30"
                                            ${page.selectedMatch('day', '30') ? 'selected' : ''}>30
                                    </option>
                                    <option value="31"
                                            ${page.selectedMatch('day', '31') ? 'selected' : ''}>31
                                    </option>
                                </select> <input type="text" name="year" size="7" maxlength="4"
                                                 value="${carlos:forHtmlAttribute(page.values['year'])}"></td>
                        </tr>
                    </table>
                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">LANGUAGES
                                SPOKEN
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_speakEnglish" value="Y"
                                    ${page.checkedMatch('cbox_speakEnglish', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_speakEnglish">English</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_speakFrench" value="Y"
                                    ${page.checkedMatch('cbox_speakFrench', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_speakFrench">French</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_speakSpanish" value="Y"
                                    ${page.checkedMatch('cbox_speakSpanish', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_speakSpanish">Spanish</span>
                            </td>

                            <td colspan="3" align="left" class="style76"><input
                                    type="checkbox" name="cbox_speakOther" value="Y"
                                    ${page.checkedMatch('cbox_speakOther', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_speakOther">Other:
					</span> <input type="text" name="speakOther" size="55"
                                   value="${carlos:forHtmlAttribute(page.values['speakOther'])}"></td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td align="center" class="style51">NOTES FOR COMPLETING THIS
                                INTAKE FORM
                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">Counsellor:<br>
                                1. Please review Assessment A, including 'Assistance Required'
                                section to respond to client's request for assistance.<br>
                                2. Each numbered section of this intake corresponds to a
                                Case-Management page (attached). After completing each section,
                                enter complete the relevant case management page, including a
                                timeline for review of client goals.
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td align="center" class="style51">INTRODUCTION</td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">Counsellor:<br>
                                1.Please introduce yourself to your client: give your name and some
                                information about yourself (e.g., how long you have worked at
                                Seaton House).<br>
                                2. Please read the following statement to the client:"We are trying
                                to ensure that you and others that stay at Seaton House have access
                                to health care and other services if you need it. Please answer
                                these questions so that we can better help you."
                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">Question 1. How did you hear
                                about Seaton House? &nbsp;&nbsp;&nbsp; <input type="text"
                                                                              name="howHearAboutSeaton" size="55"
                                                                              value="${carlos:forHtmlAttribute(page.values['howHearAboutSeaton'])}">

                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">Question 2. Where were you
                                before coming to Seaton House? &nbsp;&nbsp;&nbsp; <input
                                        type="text" name="whereBeforeSeaton" size="55"
                                        value="${carlos:forHtmlAttribute(page.values['whereBeforeSeaton'])}"></td>
                        </tr>

                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="4" align="center" class="style51">1.
                                IDENTIFICATION
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">NOTE TO
                                COUNSELLORS:<br>
                                ID is required for some internal referrals. If SIN, Health Card or
                                Birth Certificate is missing, please begin process of securing a
                                replacement
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">Is photocopy of
                                ID included in this file? &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; <input
                                        type="radio" name="radio_hasIDInFile" value="yes"
                                        ${page.checkedMatch('radio_hasIDInFile', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasIDInFile" data-index="0">Yes</span>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; <input type="radio"
                                                                      name="radio_hasIDInFile" value="no"
                                        ${page.checkedMatch('radio_hasIDInFile', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasIDInFile" data-index="1">No
					-->&nbsp;&nbsp; give status of securing ID in Case Management
					Notes*</span></td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">1. What
                                identification do you need assistance with?
                            </td>
                        </tr>
                        <tr>
                        <tr>
                            <td colspan="1" align="left" class="style76">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="checkbox" name="cbox_assistWithSINCard" value="Y"
                                                ${page.checkedMatch('cbox_assistWithSINCard', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_assistWithSINCard">SIN
							Card:</span> <br>
                                            <input type="checkbox" name="cbox_assistWithImmigrant" value="Y"
                                                    ${page.checkedMatch('cbox_assistWithImmigrant', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_assistWithImmigrant">Landed
							Immigrant</span></td>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="checkbox" name="cbox_assistWithHealthCard" value="Y"
                                                ${page.checkedMatch('cbox_assistWithHealthCard', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_assistWithHealthCard">Ontario
							Health Card</span><br>
                                            <input type="checkbox" name="cbox_assistWithRefugee" value="Y"
                                                    ${page.checkedMatch('cbox_assistWithRefugee', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_assistWithRefugee">Convention
							Refugee</span></td>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="checkbox" name="cbox_assistWithBirthCert" value="Y"
                                                ${page.checkedMatch('cbox_assistWithBirthCert', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_assistWithBirthCert">Birth
							Certificate</span><br>
                                            <input type="checkbox" name="cbox_assistWithNone" value="Y"
                                                    ${page.checkedMatch('cbox_assistWithNone', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_assistWithNone">None</span>
                                        </td>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="checkbox" name="cbox_assistWithCitizenCard" value="Y"
                                                ${page.checkedMatch('cbox_assistWithCitizenCard', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_assistWithCitizenCard">Citizenship
							Card</span><br>
                                            <input type="checkbox" name="cbox_assistWithOther" value="Y"
                                                    ${page.checkedMatch('cbox_assistWithOther', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_assistWithOther">Other</span>
                                            &nbsp;&nbsp; <input type="text" name="assistWithOther" size="35"
                                                                value="${carlos:forHtmlAttribute(page.values['assistWithOther'])}">
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4" align="left" valign="top" class="style76">
                                            Comments:<br>
                                            <textArea name="commentsOnID"
                                                      cols="75">${carlos:forHtmlContent(page.values['commentsOnID'])}</textArea>

                                        </td>
                                    </tr>

                                </table>
                            </td>
                        </tr>
                    </table>
                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">2. PHYSICAL AND
                                MENTAL HEALTH
                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="2" align="left" class="style76">1. Do you have
                                            any health care coverage?
                                        </td>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="radio" name="radio_haveHealthCoverage" value="no"
                                                ${page.checkedMatch('radio_haveHealthCoverage', 'no') ? 'checked' : ''}>

                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_haveHealthCoverage" data-index="0">No</span>
                                        </td>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="radio" name="radio_haveHealthCoverage" value="yes"
                                                ${page.checkedMatch('radio_haveHealthCoverage', 'yes') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_haveHealthCoverage" data-index="1">Yes</span>
                                        </td>
                                        <td colspan="1" align="left" class="style76">If yes, what
                                            type:
                                        </td>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="checkbox" name="cbox_haveOHIP" value="Y"
                                                ${page.checkedMatch('cbox_haveOHIP', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveOHIP">OHIP</span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="5" align="left" class="style76">&nbsp;</td>

                                        <td align="left" class="style76"><input type="checkbox"
                                                                                name="cbox_haveODSP" value="Y"
                                                ${page.checkedMatch('cbox_haveODSP', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveODSP">ODSP</span>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td colspan="5" align="left" class="style76">&nbsp;</td>

                                        <td align="left" class="style76"><input type="checkbox"
                                                                                name="cbox_haveODB" value="Y"
                                                ${page.checkedMatch('cbox_haveODB', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveODB">ODB
							Card</span></td>
                                    </tr>
                                    <tr>
                                        <td colspan="5" align="left" class="style76">&nbsp;</td>

                                        <td colspan="1" align="left" class="style76"><input
                                                type="checkbox" name="cbox_haveOther1" value="Y"
                                                ${page.checkedMatch('cbox_haveOther1', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveOther1">Other
							(specify)</span> <input type="text" name="haveOther" size="27"
                                                    value="${carlos:forHtmlAttribute(page.values['haveOther'])}"></td>
                                    </tr>
                                </table>
                                <table width="100%" border="0">

                                    <tr>
                                        <td colspan="6" class="style76">2. Has a health professional
                                            ever diagnosed you with or do you believe you have a problem with
                                            mental health?
                                        </td>
                                    </tr>

                                    <tr>
                                        <td colspan="2" class="style76">&nbsp;</td>

                                        <td colspan="1" class="style76"><input type="radio"
                                                                               name="radio_haveMentalProblem"
                                                                               value="yes"
                                                ${page.checkedMatch('radio_haveMentalProblem', 'yes') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_haveMentalProblem" data-index="0">Yes</span>
                                        </td>
                                        <td colspan="1" class="style76"><input type="radio"
                                                                               name="radio_haveMentalProblem" value="no"
                                                ${page.checkedMatch('radio_haveMentalProblem', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_haveMentalProblem" data-index="1">No</span>
                                        </td>
                                        <td colspan="1" class="style76"><input type="radio"
                                                                               name="radio_haveMentalProblem"
                                                                               value="dontknow"
                                                ${page.checkedMatch('radio_haveMentalProblem', 'dontknow') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_haveMentalProblem" data-index="2">Don't
							know</span></td>
                                        <td colspan="1" class="style76"><input type="radio"
                                                                               name="radio_haveMentalProblem"
                                                                               value="refuse"
                                                ${page.checkedMatch('radio_haveMentalProblem', 'refuse') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_haveMentalProblem" data-index="3">Refuse
							to answer</span></td>
                                    </tr>

                                </table>
                                <table width="100%" border="1">
                                    <tr>
                                        <td colspan="6" class="style76">3. Do you have any of the
                                            following conditions? (read list and check all that apply)
                                        </td>
                                    </tr>

                                    <tr>
                                        <td colspan="2" class="style76"><input type="checkbox"
                                                                               name="cbox_haveSchizophrenia" value="Y"
                                                ${page.checkedMatch('cbox_haveSchizophrenia', 'Y') ? 'checked' : ''}>
                                            Schizophrenia <br>
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveSchizophrenia">If
							yes, is this being cared for by a doctor?</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForSchizophrenia" value="yes"
                                                ${page.checkedMatch('radio_caredForSchizophrenia', 'yes') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForSchizophrenia" data-index="0">Yes
							--> Q4</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForSchizophrenia" value="no"
                                                ${page.checkedMatch('radio_caredForSchizophrenia', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForSchizophrenia" data-index="1">No
							--> Q5</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForSchizophrenia" value="dontKnow"
                                                ${page.checkedMatch('radio_caredForSchizophrenia', 'dontKnow') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForSchizophrenia" data-index="2">Don't
							know</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForSchizophrenia" value="refuse"
                                                ${page.checkedMatch('radio_caredForSchizophrenia', 'refuse') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForSchizophrenia" data-index="3">Refuse
							to answer</span></td>
                                    </tr>

                                    <tr>
                                        <td colspan="2" class="style76"><input type="checkbox"
                                                                               name="cbox_haveManic" value="Y"
                                                ${page.checkedMatch('cbox_haveManic', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveManic">Manic
							depression / bipolar disorder</span> <br>
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                                            If yes, is this being cared for by a doctor?
                                        </td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForManic" value="yes"
                                                ${page.checkedMatch('radio_caredForManic', 'yes') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForManic" data-index="0">Yes
							--> Q4</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForManic" value="no"
                                                ${page.checkedMatch('radio_caredForManic', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForManic" data-index="1">No
							--> Q5</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForManic" value="dontKnow"
                                                ${page.checkedMatch('radio_caredForManic', 'dontKnow') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForManic" data-index="2">Don't
							know</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForManic" value="refuse"
                                                ${page.checkedMatch('radio_caredForManic', 'refuse') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForManic" data-index="3">Refuse
							to answer</span></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="style76"><input type="checkbox"
                                                                               name="cbox_haveDepression" value="Y"
                                                ${page.checkedMatch('cbox_haveDepression', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveDepression">Depression
							</span><br>
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                                            If yes, is this being cared for by a doctor?
                                        </td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForDepression" value="yes"
                                                ${page.checkedMatch('radio_caredForDepression', 'yes') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForDepression" data-index="0">Yes
							--> Q4</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForDepression" value="no"
                                                ${page.checkedMatch('radio_caredForDepression', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForDepression" data-index="1">No
							--> Q5</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForDepression" value="dontKnow"
                                                ${page.checkedMatch('radio_caredForDepression', 'dontKnow') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForDepression" data-index="2">Don't
							know</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForDepression" value="refuse"
                                                ${page.checkedMatch('radio_caredForDepression', 'refuse') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForDepression" data-index="3">Refuse
							to answer</span></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="style76"><input type="checkbox"
                                                                               name="cbox_haveAnxiety" value="Y"
                                                ${page.checkedMatch('cbox_haveAnxiety', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveAnxiety">Anxiety
							disorder (panic attacks, generalized anxiety)</span> <br>
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                                            If yes, is this being cared for by a doctor?
                                        </td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForAnxiety" value="yes"
                                                ${page.checkedMatch('radio_caredForAnxiety', 'yes') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForAnxiety" data-index="0">Yes
							--> Q4</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForAnxiety" value="no"
                                                ${page.checkedMatch('radio_caredForAnxiety', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForAnxiety" data-index="1">No
							--> Q5</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForAnxiety" value="dontKnow"
                                                ${page.checkedMatch('radio_caredForAnxiety', 'dontKnow') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForAnxiety" data-index="2">Don't
							know</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForAnxiety" value="refuse"
                                                ${page.checkedMatch('radio_caredForAnxiety', 'refuse') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForAnxiety" data-index="3">Refuse
							to answer</span></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="style76"><input type="checkbox"
                                                                               name="cbox_haveOther2" value="Y"
                                                ${page.checkedMatch('cbox_haveOther2', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveOther2">Other
							(specify) </span><br>
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                                            If yes, is this being cared for by a doctor?
                                        </td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForOther" value="yes"
                                                ${page.checkedMatch('radio_caredForOther', 'yes') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForOther" data-index="0">Yes
							--> Q4</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForOther" value="no"
                                                ${page.checkedMatch('radio_caredForOther', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForOther" data-index="1">No
							--> Q5</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForOther" value="dontKnow"
                                                ${page.checkedMatch('radio_caredForOther', 'dontKnow') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForOther" data-index="2">Don't
							know</span></td>
                                        <td colspan="1" valign="bottom" class="style76"><input
                                                type="radio" name="radio_caredForOther" value="refuse"
                                                ${page.checkedMatch('radio_caredForOther', 'refuse') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_caredForOther" data-index="3">Refuse
							to answer</span></td>
                                    </tr>
                                </table>

                                <table width="100%" border="1">
                                    <tr>
                                        <td colspan="4" class="style76">4a. Doctor's Name & Address
                                            <br>
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; <input type="text"
                                                                                  name="doctor1NameAddr" size="55"
                                                                                  value="${carlos:forHtmlAttribute(page.values['doctor1NameAddr'])}">
                                        </td>
                                        <td colspan="2" valign="top" class="style76">Phone #
                                            &nbsp;&nbsp;&nbsp; <input type="text" name="doctor1Phone"
                                                                      size="25"
                                                                      value="${carlos:forHtmlAttribute(page.values['doctor1Phone'])}">
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="style76">
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;Date of last contact with
                                            Doctor (YYYY/MM/DD)&nbsp;&nbsp;&nbsp; <input type="text"
                                                                                         name="dateLastDoctor1Contact"
                                                                                         size="55"
                                                                                         value="${carlos:forHtmlAttribute(page.values['dateLastDoctor1Contact'])}">
                                        </td>
                                    </tr>

                                </table>

                                <table width="100%" border="1">
                                    <tr>
                                        <td colspan="4" class="style76">4b. Doctor's Name & Address
                                            <br>
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; <input type="text"
                                                                                  name="doctor2NameAddr" size="55"
                                                                                  value="${carlos:forHtmlAttribute(page.values['doctor2NameAddr'])}">
                                        </td>
                                        <td colspan="2" valign="top" class="style76">Phone #
                                            &nbsp;&nbsp;&nbsp; <input type="text" name="doctor2Phone"
                                                                      size="25"
                                                                      value="${carlos:forHtmlAttribute(page.values['doctor2Phone'])}">
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="style76">
                                            &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;Date of last contact with
                                            Doctor (YYYY/MM/DD)&nbsp;&nbsp;&nbsp; <input type="text"
                                                                                         name="dateLastDoctor2Contact"
                                                                                         size="55"
                                                                                         value="${carlos:forHtmlAttribute(page.values['dateLastDoctor2Contact'])}">
                                        </td>
                                    </tr>
                                </table>

                                <table width="100%" border="1">
                                    <tr>
                                        <td colspan="2" class="style76">5. Some clients need
                                            assistance with medications, such as safe storage, remembering to
                                            take them, etc. Do you require assistance with any medications?
                                        </td>
                                        <td colspan="2" valign="bottom" class="style76"><input
                                                type="radio" name="radio_needAssistWithMedication" value="yes"
                                                ${page.checkedMatch('radio_needAssistWithMedication', 'yes') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_needAssistWithMedication" data-index="0">Yes
							--> Q6</span></td>
                                        <td colspan="2" valign="bottom" class="style76"><input
                                                type="radio" name="radio_needAssistWithMedication" value="no"
                                                ${page.checkedMatch('radio_needAssistWithMedication', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_needAssistWithMedication" data-index="1">No
							--> Section 3</span></td>
                                    </tr>
                                </table>

                                <table width="100%" border="1">
                                    <tr>
                                        <td colspan="6" class="style76">6. Do you need help with any
                                            of the following: (read list and check all that apply)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" valign="top" class="style76"><input
                                                type="checkbox" name="cbox_rememberToTakeMedication" value="Y"
                                                ${page.checkedMatch('cbox_rememberToTakeMedication', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_rememberToTakeMedication">remembering
							to take medication </span><br>
                                            <input type="checkbox" name="cbox_getMoreMedication" value="Y"
                                                    ${page.checkedMatch('cbox_getMoreMedication', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_getMoreMedication">getting
							more medication</span></td>
                                        <td colspan="2" valign="top" class="style76"><input
                                                type="checkbox" name="cbox_storeMedication" value="Y"
                                                ${page.checkedMatch('cbox_storeMedication', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_storeMedication">safe
							storage of medication </span><br>
                                            <input type="checkbox" name="cbox_needHelpInOther" value="Y"
                                                    ${page.checkedMatch('cbox_needHelpInOther', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_needHelpInOther">Other
							(specify)</span></td>
                                        <td colspan="2" valign="top" class="style76"><input
                                                type="checkbox" name="cbox_takePrescribedMedication" value="Y"
                                                ${page.checkedMatch('cbox_takePrescribedMedication', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_takePrescribedMedication">taking
							the medications as prescribed</span></td>
                                    </tr>

                                    <tr>
                                        <td colspan="6" align="left" valign="top" class="style76">
                                            Comments:<br>
                                            <textArea name="commentsOnNeedHelp"
                                                      cols="75">${carlos:forHtmlContent(page.values['commentsOnNeedHelp'])}</textArea>

                                        </td>
                                    </tr>

                                </table>

                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">3. ADDICTIONS</td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">3.1 ALCOHOL USE</td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76">1. Do you drink
                                alcohol?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_doYouDrink" value="yes"
                                    ${page.checkedMatch('radio_doYouDrink', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_doYouDrink" data-index="0">Yes</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_doYouDrink" value="no"
                                    ${page.checkedMatch('radio_doYouDrink', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_doYouDrink" data-index="1">No
					--> Section 3.2</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_doYouDrink" value="refuse"
                                    ${page.checkedMatch('radio_doYouDrink', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_doYouDrink" data-index="2">Refuse
					to answer</span></td>
                        </tr>

                        <tr>
                            <td colspan="1" align="left" class="style76">2. How much and
                                how often?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="text" name="drinksPerDay" size="3"
                                    value="${carlos:forHtmlAttribute(page.values['drinksPerDay'])}">
                                drinks/day
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="text" name="drinksPerWeek" size="3"
                                    value="${carlos:forHtmlAttribute(page.values['drinksPerWeek'])}">
                                drinks/week
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="text" name="drinksPerMonth" size="3"
                                    value="${carlos:forHtmlAttribute(page.values['drinksPerMonth'])}">
                                drinks/month
                            </td>

                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_howMuchDrink" value="uncertain"
                                    ${page.checkedMatch('radio_howMuchDrink', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_howMuchDrink" data-index="0">Uncertain</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_howMuchDrink" value="refuse"
                                    ${page.checkedMatch('radio_howMuchDrink', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_howMuchDrink" data-index="1">Refuse
					to answer</span></td>
                        </tr>


                        <tr>
                            <td colspan="2" align="left" class="style76">3. Do you ever
                                drink any of the following:
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_drinkThese" value="rubbingAlcohol"
                                    ${page.checkedMatch('radio_drinkThese', 'rubbingAlcohol') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_drinkThese" data-index="0">Rubbing
					Alcohol</span></td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_drinkThese" value="chineseCookingWine"
                                    ${page.checkedMatch('radio_drinkThese', 'chineseCookingWine') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_drinkThese" data-index="1">Chinese
					cooking wine</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_drinkThese" value="mouthwash"
                                    ${page.checkedMatch('radio_drinkThese', 'mouthwash') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_drinkThese" data-index="2">Mouthwash</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="2" class="style76">4. In the past year have you
                                seen a physician about drug or alcohol addiction issues?
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_seenDoctorRegAlcohol" value="yes"
                                    ${page.checkedMatch('radio_seenDoctorRegAlcohol', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seenDoctorRegAlcohol" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_seenDoctorRegAlcohol" value="no"
                                    ${page.checkedMatch('radio_seenDoctorRegAlcohol', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seenDoctorRegAlcohol" data-index="1">No</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_seenDoctorRegAlcohol" value="uncertain"
                                    ${page.checkedMatch('radio_seenDoctorRegAlcohol', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seenDoctorRegAlcohol" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_seenDoctorRegAlcohol" value="refuse"
                                    ${page.checkedMatch('radio_seenDoctorRegAlcohol', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seenDoctorRegAlcohol" data-index="3">Refuse
					to answer</span></td>
                        </tr>

                        <tr>
                            <td colspan="2" class="style76">5. Do you want help with
                                quitting or reducing drinking?
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_wantHelpQuit" value="yes"
                                    ${page.checkedMatch('radio_wantHelpQuit', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantHelpQuit" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_wantHelpQuit" value="no"
                                    ${page.checkedMatch('radio_wantHelpQuit', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantHelpQuit" data-index="1">No</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_wantHelpQuit" value="uncertain"
                                    ${page.checkedMatch('radio_wantHelpQuit', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantHelpQuit" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_wantHelpQuit" value="refuse"
                                    ${page.checkedMatch('radio_wantHelpQuit', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantHelpQuit" data-index="3">Refuse
					to answer</span></td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" valign="top" class="style76">
                                Comments:<br>
                                <textArea name="commentsOnAlcohol"
                                          cols="75">${carlos:forHtmlContent(page.values['commentsOnAlcohol'])}</textArea>

                            </td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" valign="top" class="style76">3.2
                                STREET DRUGS & SOLVENT USE
                            </td>
                        </tr>

                        <tr>
                            <td colspan="2" class="style76">1a. Do you use street drugs or
                                solvents?
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_useDrugs" value="yes"
                                    ${page.checkedMatch('radio_useDrugs', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_useDrugs" data-index="0">Yes</span>
                            </td>
                            <td colspan="2" valign="top" class="style76"><input
                                    type="radio" name="radio_useDrugs" value="no"
                                    ${page.checkedMatch('radio_useDrugs', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_useDrugs" data-index="1">No
					--> Section 4</span></td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_useDrugs" value="refuse"
                                    ${page.checkedMatch('radio_useDrugs', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_useDrugs" data-index="2">Refuse
					to answer</span></td>
                        </tr>

                        <tr>
                            <td colspan="4" class="style76">1b. What type? How often?</td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_drugUseFrequency" value="uncertain"
                                    ${page.checkedMatch('radio_drugUseFrequency', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_drugUseFrequency" data-index="0">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_drugUseFrequency" value="refuse"
                                    ${page.checkedMatch('radio_drugUseFrequency', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_drugUseFrequency" data-index="1">Refuse
					to answer</span></td>
                        </tr>

                        <tr>
                            <td colspan="2" class="style76">2. Do you want help with
                                quitting or reducing drug or solvent use?
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_wantHelpQuitDrug" value="yes"
                                    ${page.checkedMatch('radio_wantHelpQuitDrug', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantHelpQuitDrug" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_wantHelpQuitDrug" value="no"
                                    ${page.checkedMatch('radio_wantHelpQuitDrug', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantHelpQuitDrug" data-index="1">No</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_wantHelpQuitDrug" value="uncertain"
                                    ${page.checkedMatch('radio_wantHelpQuitDrug', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantHelpQuitDrug" data-index="2">Uncertain</span>
                            </td>

                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_wantHelpQuitDrug" value="refuse"
                                    ${page.checkedMatch('radio_wantHelpQuitDrug', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantHelpQuitDrug" data-index="3">Refuse
					to answer</span></td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">Comments:<br>
                                <textArea name="commentsOnStreetDrugs"
                                          cols="75">${carlos:forHtmlContent(page.values['commentsOnStreetDrugs'])}</textArea>

                            </td>
                        </tr>


                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">4. HOUSING</td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">1. What type of
                                housing are you interested in? (e.g., shared, independent, rooming
                                house) <br>
                                <input type="text" name="housingInterested" size="90"
                                       value="${carlos:forHtmlAttribute(page.values['housingInterested'])}">
                            </td>
                        </tr>


                        <tr>
                            <td colspan="3" align="left" class="style76">2. Do you want an
                                appointment with a housing counsellor?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_wantAppmt" value="yes"
                                    ${page.checkedMatch('radio_wantAppmt', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantAppmt" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_wantAppmt" value="no"
                                    ${page.checkedMatch('radio_wantAppmt', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantAppmt" data-index="1">No</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_wantAppmt" value="uncertain"
                                    ${page.checkedMatch('radio_wantAppmt', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_wantAppmt" data-index="2">Uncertain</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">3. What was your
                                last address? <br>
                                <input type="text" name="clientLastAddress" size="90"
                                       value="${carlos:forHtmlAttribute(page.values['clientLastAddress'])}">
                            </td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">4. Where was the
                                last place you paid rent? (give details if different from Q3) <br>
                                <input type="text" name="clientLastAddressPayRent" size="90"
                                       value="${carlos:forHtmlAttribute(page.values['clientLastAddressPayRent'])}">
                            </td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">5. How long did
                                you live there? Give approximate date
                                (YYYY/MM/DD)&nbsp;&nbsp;&nbsp; <input type="text"
                                                                      name="dateLivedThere" size="50"
                                                                      value="${carlos:forHtmlAttribute(page.values['dateLivedThere'])}">
                            </td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">6. Who were you
                                living with? (Roommate, family, etc.) &nbsp;&nbsp;&nbsp; <input
                                        type="text" name="livedWithWhom" size="50"
                                        value="${carlos:forHtmlAttribute(page.values['livedWithWhom'])}"></td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76">7. Have you ever
                                lived in subsidized housing (If yes, specify)?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_livedInSubsidized" value="yes"
                                    ${page.checkedMatch('radio_livedInSubsidized', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_livedInSubsidized" data-index="0">Yes
					--> Q8</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_livedInSubsidized" value="no"
                                    ${page.checkedMatch('radio_livedInSubsidized', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_livedInSubsidized" data-index="1">No
					--> Section 5</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_livedInSubsidized" value="uncertain"
                                    ${page.checkedMatch('radio_livedInSubsidized', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_livedInSubsidized" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_livedInSubsidized" value="refuse"
                                    ${page.checkedMatch('radio_livedInSubsidized', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_livedInSubsidized" data-index="3">Refuse
					to answer</span></td>

                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76">8. Do you owe any
                                money to a landlord of a subsidized unit?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_owedRent" value="yes"
                                    ${page.checkedMatch('radio_owedRent', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_owedRent" data-index="0">Yes
					--> Q9</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_owedRent" value="no"
                                    ${page.checkedMatch('radio_owedRent', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_owedRent" data-index="1">No
					--> Section 5</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_owedRent" value="uncertain"
                                    ${page.checkedMatch('radio_owedRent', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_owedRent" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_owedRent" value="refuse"
                                    ${page.checkedMatch('radio_owedRent', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_owedRent" data-index="3">Refuse
					to answer</span></td>

                        </tr>

                        <tr>
                            <td colspan="4" align="left" class="style76">9. Where do you
                                owe money? &nbsp;&nbsp;&nbsp; <input type="text"
                                                                     name="whereOweRent" size="50"
                                                                     value="${carlos:forHtmlAttribute(page.values['whereOweRent'])}">
                            </td>
                            <td colspan="2" align="left" class="style76">Amount $:
                                &nbsp;&nbsp;&nbsp; <input type="text" name="amtOwing" size="5"
                                                          value="${carlos:forHtmlAttribute(page.values['amtOwing'])}"></td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">Comments:<br>
                                <textArea name="commentsOnHousing"
                                          cols="75">${carlos:forHtmlContent(page.values['commentsOnHousing'])}</textArea>
                            </td>
                        </tr>
                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">5. EDUCATION</td>
                        </tr>
                        <tr>
                            <td colspan="5" align="left" class="style76">1. Excluding
                                kindergarten, how many years of elementary and high school have you
                                successfully completed?
                            </td>
                            <td width="30%" colspan="1" align="left" class="style76"><input
                                    type="text" name="yearsOfEducation" size="5"
                                    value="${carlos:forHtmlAttribute(page.values['yearsOfEducation'])}"></td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">

                                <table width="100%" border="0">

                                    <tr>
                                        <td class="style76">Do you have any of the following:</td>
                                    </tr>
                                    <tr>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="checkbox" name="cbox_haveHighSchool" value="Y"
                                                ${page.checkedMatch('cbox_haveHighSchool', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveHighSchool">High
							School diploma</span></td>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="checkbox" name="cbox_haveCollege" value="Y"
                                                ${page.checkedMatch('cbox_haveCollege', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveCollege">College
							diploma</span></td>
                                        <td colspan="2" align="left" class="style76"><input
                                                type="checkbox" name="cbox_haveUniversity" value="Y"
                                                ${page.checkedMatch('cbox_haveUniversity', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveUniversity">University
							undergraduate degree (BA, BSc etc)</span></td>
                                        <td colspan="2" valign="top" class="style76"><input
                                                type="checkbox" name="cbox_haveOther3" value="Y"
                                                ${page.checkedMatch('cbox_haveOther3', 'Y') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="cbox_haveOther3">Other</span>
                                        </td>

                                    </tr>
                                </table>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76">2. Are you
                                interested in going back to school?
                            </td>
                            <td width="9%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_interestBackToSchool" value="yes"
                                    ${page.checkedMatch('radio_interestBackToSchool', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_interestBackToSchool" data-index="0">Yes</span>
                            </td>
                            <td width="9%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_interestBackToSchool" value="no"
                                    ${page.checkedMatch('radio_interestBackToSchool', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_interestBackToSchool" data-index="1">No</span>
                            </td>
                            <td width="13%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_interestBackToSchool" value="uncertain"
                                    ${page.checkedMatch('radio_interestBackToSchool', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_interestBackToSchool" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_interestBackToSchool" value="refuse"
                                    ${page.checkedMatch('radio_interestBackToSchool', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_interestBackToSchool" data-index="3">Refuse
					to answer</span></td>

                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76">3. Do you require
                                a referral for ESL classes?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_requireReferralToESL" value="yes"
                                    ${page.checkedMatch('radio_requireReferralToESL', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_requireReferralToESL" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_requireReferralToESL" value="no"
                                    ${page.checkedMatch('radio_requireReferralToESL', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_requireReferralToESL" data-index="1">No</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_requireReferralToESL" value="uncertain"
                                    ${page.checkedMatch('radio_requireReferralToESL', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_requireReferralToESL" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_requireReferralToESL" value="refuse"
                                    ${page.checkedMatch('radio_requireReferralToESL', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_requireReferralToESL" data-index="3">Refuse
					to answer</span></td>

                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">Comments:<br>
                                <textArea name="commentsOnEducation"
                                          cols="75">${carlos:forHtmlContent(page.values['commentsOnEducation'])}</textArea>
                            </td>
                        </tr>

                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">6. EMPLOYMENT</td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76">1. Are you
                                currently employed?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_currentlyEmployed" value="yes"
                                    ${page.checkedMatch('radio_currentlyEmployed', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_currentlyEmployed" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_currentlyEmployed" value="no"
                                    ${page.checkedMatch('radio_currentlyEmployed', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_currentlyEmployed" data-index="1">No
					--> Skip to Q3</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_currentlyEmployed" value="uncertain"
                                    ${page.checkedMatch('radio_currentlyEmployed', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_currentlyEmployed" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_currentlyEmployed" value="refuse"
                                    ${page.checkedMatch('radio_currentlyEmployed', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_currentlyEmployed" data-index="3">Refuse
					to answer</span></td>

                        </tr>


                        <tr>
                            <td colspan="3" align="left" class="style76">2. If yes, how
                                long have you been employed? &nbsp;&nbsp;&nbsp; <input type="text"
                                                                                       name="howLongEmployed" size="5"
                                                                                       value="${carlos:forHtmlAttribute(page.values['howLongEmployed'])}">
                            </td>
                            <td colspan="3" align="left" class="style76">If no, how long
                                have you been unemployed? &nbsp;&nbsp;&nbsp; <input type="text"
                                                                                    name="howLongUnemployed" size="5"
                                                                                    value="${carlos:forHtmlAttribute(page.values['howLongUnemployed'])}">
                            </td>

                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">3. What is your
                                usual occupation? &nbsp;&nbsp;&nbsp; <input type="text"
                                                                            name="usualOccupation" size="50"
                                                                            value="${carlos:forHtmlAttribute(page.values['usualOccupation'])}">
                            </td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76">4. Are you
                                interested in Employment Counselling or Job Training?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_interestedInTraining" value="yes"
                                    ${page.checkedMatch('radio_interestedInTraining', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_interestedInTraining" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_interestedInTraining" value="no"
                                    ${page.checkedMatch('radio_interestedInTraining', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_interestedInTraining" data-index="1">No</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_interestedInTraining" value="uncertain"
                                    ${page.checkedMatch('radio_interestedInTraining', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_interestedInTraining" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" valign="top" class="style76"><input
                                    type="radio" name="radio_interestedInTraining" value="refuse"
                                    ${page.checkedMatch('radio_interestedInTraining', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_interestedInTraining" data-index="3">Refuse
					to answer</span></td>

                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">Comments:<br>
                                <textArea name="commentsOnEmployment"
                                          cols="75">${carlos:forHtmlContent(page.values['commentsOnEmployment'])}</textArea>

                            </td>
                        </tr>

                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="9" align="center" class="style51">7. FINANCIAL</td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">1. What has been
                                your main source of income in the past 12 months (Please state
                                source and monthly amount) <br>
                                <input type="text" name="mainSourceOfIncome" size="70"
                                       value="${carlos:forHtmlAttribute(page.values['mainSourceOfIncome'])}">
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_OW" value="Y"
                                    ${page.checkedMatch('cbox_OW', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_OW">OW:</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_ODSP" value="Y"
                                    ${page.checkedMatch('cbox_ODSP', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_ODSP">ODSP</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_employment" value="Y"
                                    ${page.checkedMatch('cbox_employment', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_employment">Employment
					--> Q2</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_UI" value="Y"
                                    ${page.checkedMatch('cbox_UI', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_UI">UI
					--> Q2</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_OAS" value="Y"
                                    ${page.checkedMatch('cbox_OAS', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_OAS">OAS
					--> Q2</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_CPP" value="Y"
                                    ${page.checkedMatch('cbox_CPP', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_CPP">CPP
					--> Q2</span></td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_other" value="Y"
                                    ${page.checkedMatch('cbox_other', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_other">Other
					(specify) --> Q2</span></td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">2. Approximately
                                how much do you receive: $ &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; <input
                                        type="text" name="howMuchYouReceive" size="7"
                                        value="${carlos:forHtmlAttribute(page.values['howMuchYouReceive'])}">
                            </td>
                        </tr>

                        <tr>
                            <td colspan="5" align="left" class="style76">3. Do you have a
                                Public Trustee?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_havePublicTrustee" value="yes"
                                    ${page.checkedMatch('radio_havePublicTrustee', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_havePublicTrustee" data-index="0">Yes
					--> Q4</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_havePublicTrustee" value="no"
                                    ${page.checkedMatch('radio_havePublicTrustee', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_havePublicTrustee" data-index="1">No</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_havePublicTrustee" value="uncertain"
                                    ${page.checkedMatch('radio_havePublicTrustee', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_havePublicTrustee" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_havePublicTrustee" value="refuse"
                                    ${page.checkedMatch('radio_havePublicTrustee', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_havePublicTrustee" data-index="3">Refuse
					to answer</span></td>
                        </tr>

                        <tr>
                            <td colspan="9" align="left" class="style76">4. Name, address
                                and phone # of Public Trustee <br>
                                <input type="text" name="publicTrusteeInfo" size="120"
                                       value="${carlos:forHtmlAttribute(page.values['publicTrusteeInfo'])}">

                            </td>
                        </tr>

                        <tr>
                            <td colspan="5" align="left" class="style76">5. Are you
                                entitled to any other type(s) of income?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_entitledToOtherIncome" value="yes"
                                    ${page.checkedMatch('radio_entitledToOtherIncome', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_entitledToOtherIncome" data-index="0">Yes
					--></span></td>
                            <td colspan="2" align="left" class="style76">Type: <input
                                    type="text" name="typeOfIncome" size="35"
                                    value="${carlos:forHtmlAttribute(page.values['typeOfIncome'])}"></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_entitledToOtherIncome" value="no"
                                    ${page.checkedMatch('radio_entitledToOtherIncome', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_entitledToOtherIncome" data-index="1">No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" class="style76">
                                <table width="95%" border="0">
                                    <tr>
                                        <td colspan="9" class="style76">6. Have you ever made an
                                            application for any other type of income?
                                        </td>
                                    </tr>

                                    <tr>
                                        <td colspan="1" align="left" class="style76"><input
                                                type="radio" name="radio_everMadeAppforOtherIncome" value="no"
                                                ${page.checkedMatch('radio_everMadeAppforOtherIncome', 'no') ? 'checked' : ''}>
                                            <span
                                                    data-on-click="clinicalPartB.toggle" data-target="radio_everMadeAppforOtherIncome" data-index="0">No</span>
                                        </td>

                                        <td colspan="1" align="left" class="style76">
                                            <nobr><input
                                                    type="radio" name="radio_everMadeAppforOtherIncome" value="yes"
                                                    ${page.checkedMatch('radio_everMadeAppforOtherIncome', 'yes') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_everMadeAppforOtherIncome" data-index="1">Yes
							--></span></nobr>
                                        </td>
                                        <td colspan="4" align="left" class="style76">Type: <input
                                                type="text" name="everMadeAppforOtherIncome"
                                                value="${carlos:forHtmlAttribute(page.values['everMadeAppforOtherIncome'])}">
                                        </td>
                                        <td colspan="3" align="left" class="style76">
                                            <nobr>When
                                                (YYYY/MM/DD): <input type="text" name="whenMadeAppforOtherIncome"
                                                                     value="${carlos:forHtmlAttribute(page.values['whenMadeAppforOtherIncome'])}">
                                            </nobr>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">Comments:<br>
                                <textArea name="commentsOnFinance"
                                          cols="75">${carlos:forHtmlContent(page.values['commentsOnFinance'])}</textArea>
                            </td>
                        </tr>

                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="9" align="center" class="style51">10. LEGAL
                                ISSUES
                            </td>
                        </tr>

                        <tr>
                            <td colspan="4" align="left" class="style76">1. Have you ever
                                been incarcerated?
                            </td>
                            <td colspan="2" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_everBeenJailed" value="yes"
                                            ${page.checkedMatch('radio_everBeenJailed', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_everBeenJailed" data-index="0">Yes
					--> Q2</span></nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_everBeenJailed" value="no"
                                            ${page.checkedMatch('radio_everBeenJailed', 'no') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_everBeenJailed" data-index="1">No
					--> Q3</span></nobr>
                            </td>

                            <td colspan="2" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_everBeenJailed" value="refuse"
                                            ${page.checkedMatch('radio_everBeenJailed', 'refuse') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_everBeenJailed" data-index="2">Refuse
					to answer</span></nobr>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9" align="left" class="style76">2. Give brief
                                history of incarceration(s) (date, reason, location)<br>
                                <textArea name="historyOfJail"
                                          cols="75">${carlos:forHtmlContent(page.values['historyOfJail'])}</textArea>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="4" align="left" class="style76">3. Do you have
                                            any current outstanding legal issues that you need assistance
                                            with?
                                        </td>
                                        <td colspan="1" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_needAssistInLegal" value="yes"
                                                        ${page.checkedMatch('radio_needAssistInLegal', 'yes') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_needAssistInLegal" data-index="0">Yes</span>
                                            </nobr>
                                        </td>
                                        <td colspan="2" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_needAssistInLegal" value="no"
                                                        ${page.checkedMatch('radio_needAssistInLegal', 'no') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_needAssistInLegal" data-index="1">No
							--> Section11</span></nobr>
                                        </td>

                                        <td colspan="2" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_needAssistInLegal" value="refuse"
                                                        ${page.checkedMatch('radio_needAssistInLegal', 'refuse') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_needAssistInLegal" data-index="2">Refuse
							to answer</span></nobr>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="9" class="style76">If yes, specify:
                                            &nbsp;&nbsp;&nbsp; <input type="text" name="needAssistInLegal"
                                                                      size="55"
                                                                      value="${carlos:forHtmlAttribute(page.values['needAssistInLegal'])}">

                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="9" align="left" class="style76">Comments:<br>
                                            <textArea name="commentsOnLegalIssues"
                                                      cols="75">${carlos:forHtmlContent(page.values['commentsOnLegalIssues'])}</textArea>
                                        </td>
                                    </tr>

                                </table>
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="9" align="center" class="style51">11. IMMIGRATION
                                ISSUES
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3" align="left" valign="top" class="style76">1.
                                Are you a Canadian Citizen?
                            </td>
                            <td colspan="2" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_citizen" value="yes"
                                            ${page.checkedMatch('radio_citizen', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_citizen" data-index="0">Yes
					--> Section 11</span></nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="radio" name="radio_citizen" value="no"
                                    ${page.checkedMatch('radio_citizen', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_citizen" data-index="1">No</span>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="radio" name="radio_citizen" value="uncertain"
                                    ${page.checkedMatch('radio_citizen', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_citizen" data-index="2">Uncertain</span>
                            </td>
                            <td colspan="2" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_citizen" value="refuse"
                                            ${page.checkedMatch('radio_citizen', 'refuse') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_citizen" data-index="3">Refuse
					to answer</span></nobr>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="9" align="left" class="style76">2. What is your
                                            status in Canada (read list and check one)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_yourCanadianStatus"
                                                       value="immigrant"
                                                        ${page.checkedMatch('radio_yourCanadianStatus', 'immigrant') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_yourCanadianStatus" data-index="0">Landed
							Immigrant --> Q4</span></nobr>
                                        </td>
                                        <td colspan="2" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_yourCanadianStatus"
                                                       value="conventionRefugee"
                                                        ${page.checkedMatch('radio_yourCanadianStatus', 'conventionRefugee') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_yourCanadianStatus" data-index="1">Convention
							Refugee --> Q4</span></nobr>
                                        </td>

                                        <td colspan="3" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_yourCanadianStatus"
                                                       value="conventionRefugeeApp"
                                                        ${page.checkedMatch('radio_yourCanadianStatus', 'conventionRefugeeApp') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_yourCanadianStatus" data-index="2">Convention
							Refugee applicant --> Q4</span></nobr>
                                        </td>
                                        <td colspan="2" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_yourCanadianStatus"
                                                       value="sponsoredImmigrant"
                                                        ${page.checkedMatch('radio_yourCanadianStatus', 'sponsoredImmigrant') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_yourCanadianStatus" data-index="3">Sponsored
							Immigrant --> Q3</span></nobr>
                                        </td>

                                    </tr>
                                    <tr>
                                        <td colspan="2" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_yourCanadianStatus"
                                                       value="visitor"
                                                        ${page.checkedMatch('radio_yourCanadianStatus', 'visitor') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_yourCanadianStatus" data-index="4">Visitor
							--> Q4</span></nobr>
                                        </td>
                                        <td colspan="2" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_yourCanadianStatus"
                                                       value="ministerPermit"
                                                        ${page.checkedMatch('radio_yourCanadianStatus', 'ministerPermit') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_yourCanadianStatus" data-index="5">Minister's
							Permit --> Q4</span></nobr>
                                        </td>

                                        <td colspan="5" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_yourCanadianStatus" value="other"
                                                        ${page.checkedMatch('radio_yourCanadianStatus', 'other') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_yourCanadianStatus" data-index="6">Other
							(specify) --> Q4</span></nobr> &nbsp;&nbsp;&nbsp; <input type="text"
                                                                                     name="yourCanadianStatus"
                                                                                     value="${carlos:forHtmlAttribute(page.values['yourCanadianStatus'])}">
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="7" align="left" class="style76">3. If sponsored
                                            immigrant - has there been a sponsorship breakdown?
                                        </td>
                                        <td colspan="1" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_sponsorshipBreakdown" value="yes"
                                                        ${page.checkedMatch('radio_sponsorshipBreakdown', 'yes') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_sponsorshipBreakdown" data-index="0">Yes</span>
                                            </nobr>
                                        </td>
                                        <td colspan="1" align="left" valign="top" class="style76">
                                            <nobr>
                                                <input type="radio" name="radio_sponsorshipBreakdown" value="no"
                                                        ${page.checkedMatch('radio_sponsorshipBreakdown', 'no') ? 'checked' : ''}>
                                                <span
                                                        data-on-click="clinicalPartB.toggle" data-target="radio_sponsorshipBreakdown" data-index="1">No</span>
                                            </nobr>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="style76">*If yes, why?
                                            &nbsp;&nbsp;&nbsp; <input type="text"
                                                                      name="whySponsorshipBreakdown" size="55"
                                                                      value="${carlos:forHtmlAttribute(page.values['whySponsorshipBreakdown'])}">
                                        </td>
                                        <td colspan="3" class="style76">Name of Sponsor: <input
                                                type="text" name="sponsorName" size="35"
                                                value="${carlos:forHtmlAttribute(page.values['sponsorName'])}"></td>

                                    </tr>

                                </table>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9" class="style76">4. Do you need a referral to a
                                community agency to help you with immigration issues? <input
                                        type="text" name="needHelpWithImmigration" size="35"
                                        value="${carlos:forHtmlAttribute(page.values['needHelpWithImmigration'])}">
                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">
                                CommentsOnImmigration:<br>
                                <textArea name="CommentsOnImmigration"
                                          cols="75">${carlos:forHtmlContent(page.values['CommentsOnImmigration'])}</textArea>
                            </td>
                        </tr>

                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="9" align="center" class="style51">12. COMMUNITY
                                SUPPORTS
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9" align="left" class="style76">*Counsellor:
                                include any information collected in Section 2, Questions 3 & 4
                            </td>
                        </tr>

                        <tr>
                            <td colspan="7" align="left" valign="top" class="style76">1.
                                Are you currently involved with any other Community Agencies*?
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_involvedOtherAgencies" value="yes"
                                            ${page.checkedMatch('radio_involvedOtherAgencies', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_involvedOtherAgencies" data-index="0">Yes</span>
                                </nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="radio" name="radio_involvedOtherAgencies" value="no"
                                    ${page.checkedMatch('radio_involvedOtherAgencies', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_involvedOtherAgencies" data-index="1">No</span>
                            </td>
                        </tr>


                        <tr>
                            <td colspan="9">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="7" align="left" class="style76">2a. Name of
                                            Agency: <input type="text" name="agency1Name" size="55"
                                                           value="${carlos:forHtmlAttribute(page.values['agency1Name'])}"></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" align="left" valign="top" class="style76">
                                            <nobr>
                                                Contact Person: <input type="text" name="contact1Name" size="35"
                                                                       value="${carlos:forHtmlAttribute(page.values['contact1Name'])}">
                                            </nobr>
                                        </td>
                                        <td colspan="3" align="left" valign="top" class="style76">
                                            <nobr>
                                                Phone # <input type="text" name="contact1Phone" size="12"
                                                               value="${carlos:forHtmlAttribute(page.values['contact1Phone'])}">
                                            </nobr>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="style76">Assistance provided:
                                            &nbsp;&nbsp;&nbsp; <input type="text" name="assistProvided1"
                                                                      size="55"
                                                                      value="${carlos:forHtmlAttribute(page.values['assistProvided1'])}">
                                        </td>
                                        <td colspan="3" class="style76">Date of last contact with
                                            Agency (YYYY/MM/DD) <input type="text" name="dateLastContact1"
                                                                       size="35"
                                                                       value="${carlos:forHtmlAttribute(page.values['dateLastContact1'])}">
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="7" align="left" class="style76">2b. Name of
                                            Agency: <input type="text" name="agency2Name" size="55"
                                                           value="${carlos:forHtmlAttribute(page.values['agency2Name'])}"></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" align="left" valign="top" class="style76">
                                            <nobr>
                                                Contact Person: <input type="text" name="contact2Name" size="35"
                                                                       value="${carlos:forHtmlAttribute(page.values['contact2Name'])}">
                                            </nobr>
                                        </td>
                                        <td colspan="3" align="left" valign="top" class="style76">
                                            <nobr>
                                                Phone # <input type="text" name="contact2Phone" size="12"
                                                               value="${carlos:forHtmlAttribute(page.values['contact2Phone'])}">
                                            </nobr>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="style76">Assistance provided:
                                            &nbsp;&nbsp;&nbsp; <input type="text" name="assistProvided2"
                                                                      size="55"
                                                                      value="${carlos:forHtmlAttribute(page.values['assistProvided2'])}">
                                        </td>
                                        <td colspan="3" class="style76">Date of last contact with
                                            Agency (YYYY/MM/DD) <input type="text" name="dateLastContact2"
                                                                       size="35"
                                                                       value="${carlos:forHtmlAttribute(page.values['dateLastContact2'])}">
                                        </td>

                                    </tr>
                                </table>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="7" align="left" class="style76">2c. Name of
                                            Agency: <input type="text" name="agency3Name" size="55"
                                                           value="${carlos:forHtmlAttribute(page.values['agency3Name'])}"></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" align="left" valign="top" class="style76">
                                            <nobr>
                                                Contact Person: <input type="text" name="contact3Name" size="35"
                                                                       value="${carlos:forHtmlAttribute(page.values['contact3Name'])}">
                                            </nobr>
                                        </td>
                                        <td colspan="3" align="left" valign="top" class="style76">
                                            <nobr>
                                                Phone # <input type="text" name="contact3Phone" size="12"
                                                               value="${carlos:forHtmlAttribute(page.values['contact3Phone'])}">
                                            </nobr>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="style76">Assistance provided:
                                            &nbsp;&nbsp;&nbsp; <input type="text" name="assistProvided3"
                                                                      size="55"
                                                                      value="${carlos:forHtmlAttribute(page.values['assistProvided3'])}">
                                        </td>
                                        <td colspan="3" class="style76">Date of last contact with
                                            Agency (YYYY/MM/DD) <input type="text" name="dateLastContact3"
                                                                       size="35"
                                                                       value="${carlos:forHtmlAttribute(page.values['dateLastContact3'])}">
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9">
                                <table width="100%" border="0">
                                    <tr>
                                        <td colspan="7" align="left" class="style76">2d. Name of
                                            Agency: <input type="text" name="agency4Name" size="55"
                                                           value="${carlos:forHtmlAttribute(page.values['agency4Name'])}"></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" align="left" valign="top" class="style76">
                                            <nobr>
                                                Contact Person: <input type="text" name="contact4Name" size="35"
                                                                       value="${carlos:forHtmlAttribute(page.values['contact4Name'])}">
                                            </nobr>
                                        </td>
                                        <td colspan="3" align="left" valign="top" class="style76">
                                            <nobr>
                                                Phone # <input type="text" name="contact4Phone" size="12"
                                                               value="${carlos:forHtmlAttribute(page.values['contact4Phone'])}">
                                            </nobr>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="style76">Assistance provided:
                                            &nbsp;&nbsp;&nbsp; <input type="text" name="assistProvided4"
                                                                      size="55"
                                                                      value="${carlos:forHtmlAttribute(page.values['assistProvided4'])}">
                                        </td>
                                        <td colspan="3" class="style76">Date of last contact with
                                            Agency (YYYY/MM/DD) <input type="text" name="dateLastContact4"
                                                                       size="35"
                                                                       value="${carlos:forHtmlAttribute(page.values['dateLastContact4'])}">
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>

                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="left" class="style76">FOR STAFF USE
                                ONLY
                            </td>
                        </tr>
                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">STAFF RATINGS
                                AND IDENTIFIED ISSUES
                            </td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">Based on my own
                                observations and from information from other members on my team:
                            </td>
                        </tr>

                        <tr>
                            <td colspan="3" align="left" class="style76">I think this
                                person currently has uncontrolled severe mental illness (like
                                schizophrenia or manic depression)
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_mentalIllness" value="yes"
                                            ${page.checkedMatch('radio_mentalIllness', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_mentalIllness" data-index="0">Yes</span>
                                </nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_mentalIllness" value="uncertain"
                                            ${page.checkedMatch('radio_mentalIllness', 'uncertain') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_mentalIllness" data-index="1">Uncertain</span>
                                </nobr>
                            </td>

                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_mentalIllness" value="no"
                                            ${page.checkedMatch('radio_mentalIllness', 'no') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_mentalIllness" data-index="2">No</span>
                                </nobr>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="3" align="left" class="style76">I am concerned
                                that this person has severe problems from uncontrolled drinking
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_drinking" value="yes"
                                            ${page.checkedMatch('radio_drinking', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_drinking" data-index="0">Yes</span>
                                </nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_drinking" value="uncertain"
                                            ${page.checkedMatch('radio_drinking', 'uncertain') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_drinking" data-index="1">Uncertain</span>
                                </nobr>
                            </td>

                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_drinking" value="no"
                                            ${page.checkedMatch('radio_drinking', 'no') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_drinking" data-index="2">No</span>
                                </nobr>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="3" align="left" class="style76">I am concerned
                                that this person has severe problems from uncontrolled drug use
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_drugUse" value="yes"
                                            ${page.checkedMatch('radio_drugUse', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_drugUse" data-index="0">Yes</span>
                                </nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_drugUse" value="uncertain"
                                            ${page.checkedMatch('radio_drugUse', 'uncertain') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_drugUse" data-index="1">Uncertain</span>
                                </nobr>
                            </td>

                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_drugUse" value="no"
                                            ${page.checkedMatch('radio_drugUse', 'no') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_drugUse" data-index="2">No</span>
                                </nobr>
                            </td>
                        </tr>


                        <tr>
                            <td colspan="3" align="left" class="style76">I am concerned
                                that this person has uncontrolled physical health problems
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_healthProblem" value="yes"
                                            ${page.checkedMatch('radio_healthProblem', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_healthProblem" data-index="0">Yes</span>
                                </nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_healthProblem" value="uncertain"
                                            ${page.checkedMatch('radio_healthProblem', 'uncertain') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_healthProblem" data-index="1">Uncertain</span>
                                </nobr>
                            </td>

                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_healthProblem" value="no"
                                            ${page.checkedMatch('radio_healthProblem', 'no') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_healthProblem" data-index="2">No</span>
                                </nobr>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="3" align="left" class="style76">I am concerned
                                that this person is handicapped or disabled by severe behaviour
                                problems
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_behaviorProblem" value="yes"
                                            ${page.checkedMatch('radio_behaviorProblem', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_behaviorProblem" data-index="0">Yes</span>
                                </nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_behaviorProblem" value="uncertain"
                                            ${page.checkedMatch('radio_behaviorProblem', 'uncertain') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_behaviorProblem" data-index="1">Uncertain</span>
                                </nobr>
                            </td>

                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_behaviorProblem" value="no"
                                            ${page.checkedMatch('radio_behaviorProblem', 'no') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_behaviorProblem" data-index="2">No</span>
                                </nobr>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="3" align="left" class="style76">I think this
                                person will need our (Seaton House's) services for more than 60
                                days
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_need60DaysSeatonServices"
                                           value="yes"
                                            ${page.checkedMatch('radio_need60DaysSeatonServices', 'yes') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_need60DaysSeatonServices" data-index="0">Yes</span>
                                </nobr>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_need60DaysSeatonServices"
                                           value="uncertain"
                                            ${page.checkedMatch('radio_need60DaysSeatonServices', 'uncertain') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_need60DaysSeatonServices" data-index="1">Uncertain</span>
                                </nobr>
                            </td>

                            <td colspan="1" align="left" valign="top" class="style76">
                                <nobr>
                                    <input type="radio" name="radio_need60DaysSeatonServices"
                                           value="no"
                                            ${page.checkedMatch('radio_need60DaysSeatonServices', 'no') ? 'checked' : ''}>
                                    <span
                                            data-on-click="clinicalPartB.toggle" data-target="radio_need60DaysSeatonServices" data-index="2">No</span>
                                </nobr>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">Completed by:
                                (Sign and Print Name) &nbsp;&nbsp;&nbsp; <input type="text"
                                                                                name="completedBy1" size="55"
                                                                                value="${carlos:forHtmlAttribute(page.values['completedBy1'])}">
                            </td>
                        </tr>


                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">COMPLETED BY</td>
                        </tr>
                        <tr>
                            <td colspan="3" align="left" valign="top" class="style76">
                                Completed by: &nbsp;&nbsp;&nbsp; <input type="text"
                                                                        name="completedBy2" size="45"
                                                                        value="${carlos:forHtmlAttribute(page.values['completedBy2'])}">
                            </td>
                            <td width="49%" colspan="3" align="left" valign="top"
                                class="style76">Date Assessment Completed
                                (YYYY/MM/DD):&nbsp;&nbsp;&nbsp; <input type="text"
                                                                       name="assessCompleteTime" size="25"
                                                                       value="${carlos:forHtmlAttribute(page.values['assessCompleteTime'])}">
                                am/pm
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3" align="left" valign="top" class="style76">
                                Follow-up dates/appointments: &nbsp;&nbsp;&nbsp; <input type="text"
                                                                                        name="followupAppmts" size="25"
                                                                                        value="${carlos:forHtmlAttribute(page.values['followupAppmts'])}">
                            </td>
                            <td width="49%" colspan="3" align="left" valign="top"
                                class="style76">&nbsp;&nbsp;&nbsp;
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3" align="left" valign="top" class="style76">
                                &nbsp;&nbsp;&nbsp;
                            </td>
                            <td width="49%" colspan="3" align="left" valign="top"
                                class="style76">&nbsp;&nbsp;&nbsp;
                            </td>
                        </tr>

                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="3" align="center" class="style51">TRIAGE-
                                REFERRAL TO A SEATON HOUSE PROGRAM
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3" align="left" class="style76">Based on my own
                                observations (and from information from other members on my team) <br>
                                I believe this client may be appropriate for one of the following
                                programs:
                            </td>
                        </tr>

                        <tr>
                            <td width="36%" colspan="1" align="center" class="style76">
                                Admission Criteria
                            </td>
                            <td width="33%" colspan="1" align="center" class="style76">
                                Exclusion Criteria:
                            </td>
                            <td width="31%" colspan="1" align="center" class="style76">
                                Triage Contact #s:
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_pamphletIssued" value="Y"
                                    ${page.checkedMatch('cbox_pamphletIssued', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_pamphletIssued">Emergency
					Hostel Program</span>
                                <ul>
                                    <li>Homeless man</li>
                                    <li>No other current resources</li>
                                    <li>No source of income</li>
                                    <li>Willing to follow case plan</li>
                                </ul>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                <ul>
                                    <li>Violence or illicit drug use may result in client being
                                        barred from the Hostel
                                    </li>
                                </ul>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake: <br>
                                (416) 392-5529 <br>
                                (416) 338-3196 <br>
                                (416) 338-3197<br>
                                <br>

                                Steering Committee Member:<br>
                                Maurice Jefferson (416) 392-5531
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_hostel" value="Y"
                                    ${page.checkedMatch('cbox_hostel', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_hostel">Hostel
					- Fusion of Care Team</span>
                                <ul>
                                    <li>Emergency Hostel Program client</li>
                                    <li>High mental or physical health needs</li>
                                </ul>
                            </td>
                            <td colspan="1" align="left" class="style76">&nbsp;</td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake: <br>
                                (416) 338-3311<br>
                                <br>

                                Steering Committee Member:<br>
                                Shawn Yoder (416) 392-6706
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_rotaryClub" value="Y"
                                    ${page.checkedMatch('cbox_rotaryClub', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_rotaryClub">Rotary
					Club of Toronto Infirmary</span>
                                <ul>
                                    <li>Client is to be discharged from hospital and requires: <br>
                                        (i) Frequent physician or nursing follow-up and/or <br>
                                        (ii) Rehabilitation to return to previous level of functioning.
                                    </li>
                                </ul>
                                Client may be admitted to the Infirmary if he exhibits one or more
                                of the following health conditions:
                                <ul>
                                    <li>Requires follow-up care (post-operative care and wound
                                        care)
                                    </li>
                                    <li>Uncontrolled/poorly controlled chronic illness such as
                                        diabetes, cirrhosis, seizures, CHF and HIV
                                    </li>
                                    <li>Terminal illness that requires palliative care for
                                        comfort
                                    </li>
                                </ul>

                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                <ul>
                                    <li>Client unable to transfer safely (move from bed to chair
                                        unassisted)
                                    </li>
                                    <li>Client is incontinent and using a wheelchair</li>
                                </ul>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake: <br>
                                (416) 392-5598<br>
                                <br>

                                Steering Committee Member:<br>
                                Karen Smith (416) 392-5598
                            </td>
                        </tr>


                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_annexHarm" value="Y"
                                    ${page.checkedMatch('cbox_annexHarm', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_annexHarm">Annex
					Harm Reduction Program</span>
                                <ul>
                                    <li>Chronic alcohol, substance use (including non-palatable
                                        substances)
                                    </li>
                                    <li>Severe uncontrolled physical illness</li>
                                    <li>Severe uncontrolled mental illness</li>
                                    <li>Severe uncontrolled behaviour problems</li>
                                    <li>Chronically homeless</li>
                                </ul>

                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                <ul>
                                    <li>Client wishing to maintain abstinence may not do well in
                                        this environment
                                    </li>
                                </ul>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake: <br>
                                (416) 392-5519<br>
                                <br>

                                Steering Committee Member: <br>
                                Ken Mendonca (416) 392-5522
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_longTermProgram" value="Y"
                                    ${page.checkedMatch('cbox_longTermProgram', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_longTermProgram">Long
					Term Program</span>
                                <ul>
                                    <li>Age 65+ - refer direct from Reception</li>
                                </ul>
                                OR
                                <ul>
                                    <li>Age 50+</li>
                                    <li>Willing and able to pay rent</li>
                                </ul>
                                OR Any age and one of the following criteria:
                                <ul>
                                    <li>On pension</li>
                                    <li>Physically or socially vulnerable</li>
                                    <li>Mental health issues</li>
                                    <li>Physical disability</li>
                                    <li>Short-term disability (non-ambulatory)</li>
                                </ul>

                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                <ul>
                                    <li>Client poses significant risk to residents of long term
                                        program
                                    </li>
                                    <li>History of aggressive or predatory behaviour</li>
                                </ul>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake:<br>
                                (416) 392-6049 <br>
                                (416) 338-3175<br>
                                <br>

                                Steering Committee Member:<br>
                                Mark Headley (416) 392-5543
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_birchmountResidence" value="Y"
                                    ${page.checkedMatch('cbox_birchmountResidence', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_birchmountResidence">Birchmount
					Residence</span>
                                <ul>
                                    <li>Age 55+ (men aged 50-55 considered)</li>
                                    <li>Chronic health issues</li>
                                    <li>Able to carry out the activities of daily living without
                                        staff assistance
                                    </li>
                                    <li>Able to climb stairs</li>
                                    <li>Able to behave in a reliable, predictable and respectful
                                        manner in the community
                                    </li>
                                    <li>Stable mental health</li>
                                    <li>Able to act appropriately and responsibly if consuming
                                        alcohol and willing to cooperate with a harm reduction approach
                                    </li>
                                    <li>Willing to take medication as prescribed by the attending
                                        physician and cooperative with medical and Nursing plan and attend
                                        medical appointments and procedures as required.
                                    </li>
                                    <li>Willing to be financially responsible and pay rent</li>
                                    <li>Has legal status in Canada</li>
                                    <li>Willing to cooperate with plan for future housing or
                                        appropriate care facility
                                    </li>
                                </ul>

                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                <ul>
                                    <li>Recent history of incarceration, criminal activity,
                                        violence
                                    </li>
                                    <li>Requires bedside nursing or personal care</li>
                                    <li>Requires oxygen, IV or intrusive medical procedures of
                                        equipment
                                    </li>
                                    <li>Incontinence issues</li>
                                    <li>Danger to self or others</li>
                                    <li>Abuse of medications or street drugs</li>
                                </ul>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake: <br>
                                (416) 392-6167<br>
                                <br>

                                Steering Committee Member:<br>
                                Carla O'Brien (416) 392-5543<br>
                                <br>
                                Referrals to Birchmount are made by Long Term program.<br>
                                <br>

                                N.B. Client must be resident of Seaton House Long Term program for
                                more than 30 days prior to admission (some exceptions considered).
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_oNeillHouse" value="Y"
                                    ${page.checkedMatch('cbox_oNeillHouse', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_oNeillHouse">O'Neill
					House</span>
                                <ul>
                                    <li>Severe problems related to street drug use (Crack
                                        cocaine)
                                    </li>
                                    <li>Client does not want treatment</li>
                                    <li>Barred from Hostel due to drug use</li>
                                    <li>2 or more incident reports for drug use</li>
                                </ul>

                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake <br>
                                (416) 392-5407<br>
                                <br>

                                Steering Committee Member:<br>
                                Tom Fulgosi (416) 392-5436
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_fortYork" value="Y"
                                    ${page.checkedMatch('cbox_fortYork', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_fortYork">Fort
					York Residence</span>
                                <ul>
                                    <li>Willing and able to work</li>
                                    <li>If employed: willing to save 60% of income</li>
                                    <li>Willing to do volunteer work</li>
                                    <li>Has ID (hard copy)</li>
                                    <li>Has up-to-date resume</li>
                                    <li>Willing and able to follow case plan</li>
                                </ul>

                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Clients with substance use issues will be required to complete a
                                Rehab program prior to admission to Fort York Residence.
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake:<br>
                                Mark Horne: # TBA*<br>
                                <br>

                                Steering Committee Member#: TBA*
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_downsviewDells" value="Y"
                                    ${page.checkedMatch('cbox_downsviewDells', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_downsviewDells">Downsview
					Dells</span>
                                <ul>
                                    <li>Chemically dependent now wishing abstinence</li>
                                    <li>Willing and able to complete 30-day treatment at Humber
                                        River Regional Hospital
                                    </li>
                                </ul>

                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Disruptive behaviour
                            </td>
                            <td colspan="1" align="left" valign="top" class="style76"><br>
                                <br>
                                Triage/Intake: <br>
                                (416) 392-5452<br>
                                <br>

                                Steering Committee:<br>
                                MemberDon Inglis (416) 392-5452
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="0">
                        <tr>
                            <td class="style76">* Phone numbers for Fort York Residence
                                will be available shortly.
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="0">
                        <tr>
                            <td align="center"><input type="submit" value="<fmt:message key='global.save'/>"
                                                      data-on-click="clinicalPartB.save"/> <input type="submit"
                                                                                                     value="<fmt:message key='global.saveExit'/>"
                                                                                                     data-on-click="clinicalPartB.saveExit"/>
                                <input type="submit" value="<fmt:message key='global.btnExit'/>"
                                       data-on-click="clinicalPartB.exit"/> <input type="button"
                                                                                      value="<fmt:message key='global.btnPrint'/>"
                                                                                      data-on-click="clinicalPartB.print"/>
                            </td>
                        </tr>
                    </table>

                    <!-- %%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%%% -->

                </td>
            </tr>
        </table>

    </form>
    </body>
</html>
