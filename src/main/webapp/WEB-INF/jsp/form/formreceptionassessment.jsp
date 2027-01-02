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
        <title>INTAKE A. RECEPTION ASSESSMENT</title>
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
          data-date-fields="assessDate,enterSeatonDate,dateOfReadmission,datesAtSeaton,lastIssueDate"
          data-int-fields="year,frequencyOfSeeingDoctor,frequencyOfSeeingEmergencyRoomDoctor"
          data-currency-fields="amtReceived"
          data-msg-currency="You must type in a valid currency in the field."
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
        <input type="hidden" name="form_class" value="ReceptionAssessment"/>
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
                            <td colspan="3" class="style63">INTAKE A. RECEPTION ASSESSMENT
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td class="style76">Assessment Date (YYYY/MM/DD): <br>
                                <input type="text" name="assessDate"
                                       value="${carlos:forHtmlAttribute(page.values['assessDate'])}"></td>
                            <td class="style76">Assessment start time: <br>
                                <input type="text" name="assessStartTime"
                                       value="${carlos:forHtmlAttribute(page.values['assessStartTime'])}"> am
                                / pm</br>
                            </td>
                            <td class="style76">&nbsp;</td>
                        </tr>
                        <tr>
                            <td class="style76">Date client entered Seaton House
                                (YYYY/MM/DD)<br>
                                <input type="text" name="enterSeatonDate"
                                       value="${carlos:forHtmlAttribute(page.values['enterSeatonDate'])}"></td>
                            <td class="style76"><input type="checkbox"
                                                       name="cbox_newClient" value="Y"
                                    ${page.checkedMatch('cbox_newClient', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_newClient">New
					Client</span></td>
                            <td class="style76"><input type="checkbox"
                                                       name="cbox_dateOfReadmission" value="Y"
                                    ${page.checkedMatch('cbox_dateOfReadmission', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_dateOfReadmission">Re-admission.
					Give date of last admission (YYYY/MM/DD).</span> <input type="text"
                                                                            name="dateOfReadmission"
                                                                            value="${carlos:forHtmlAttribute(page.values['dateOfReadmission'])}">
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="3" align="center" class="style51">Notes for
                                completing this intake:
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="3" align="left" class="style76">Reception Staff:<br>
                                1. Please complete every section of this intake. If you are unable
                                to complete a section - use 'Comments' section to explain why
                                (e.g., client refused to answer, interview cut short).<br>
                                2. Before beginning this intake, please read this paragraph to the
                                client:"We would like to ask you some questions to ensure that you
                                are getting the health care that you need and want while at Seaton
                                House. Any answers you give us will be kept private in your Seaton
                                House file. We will collect numbers from the answers that we get
                                from everyone on a regular basis to try and make the system better
                                at Seaton House and in the City but in this case we would not use
                                your name. You don't have to answer these questions. Your stay at
                                Seaton House will not change if you don't answer these questions"
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="3" align="center" class="style51">Identifying
                                Data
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
                            <td align="left" class="style76">Language(s) Spoken:</td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_speakEnglish" value="Y"
                                    ${page.checkedMatch('cbox_speakEnglish', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_speakEnglish">English
					</span></td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_speakFrench" value="Y"
                                    ${page.checkedMatch('cbox_speakFrench', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_speakFrench">French</span>
                            </td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_speakOther" value="Y"
                                    ${page.checkedMatch('cbox_speakOther', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_speakOther">Other:
					</span> <input type="text" name="speakOther"
                                   value="${carlos:forHtmlAttribute(page.values['speakOther'])}"></td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td align="center" class="style51">1. Reason for Admission</td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">What is your reason for
                                coming to Seaton House? (state briefly in client's own words if
                                possible)
                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><textArea
                                    name="reasonToSeaton"
                                    cols="75">${carlos:forHtmlContent(page.values['reasonToSeaton'])}</textArea>
                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">Have you ever stayed at
                                Seaton House before? (give dates) <input type="text"
                                                                         name="datesAtSeaton" size="55"
                                                                         value="${carlos:forHtmlAttribute(page.values['datesAtSeaton'])}">
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td align="center" class="style51">2. Assistance Required</td>
                        </tr>
                        <tr>
                            <td align="left" class="style76">Do you require assistance
                                with any of the following (state briefly in clients own words if
                                possible)
                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInHealth" value="Y"
                                    ${page.checkedMatch('cbox_assistInHealth', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInHealth">Physical
					or Mental Health, including medication</span></td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInIdentification" value="Y"
                                    ${page.checkedMatch('cbox_assistInIdentification', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInIdentification">Obtaining
					Identification</span></td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInAddictions" value="Y"
                                    ${page.checkedMatch('cbox_assistInAddictions', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInAddictions">Addictions</span>
                            </td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInHousing" value="Y"
                                    ${page.checkedMatch('cbox_assistInHousing', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInHousing">Housing
					issues</span></td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInEducation" value="Y"
                                    ${page.checkedMatch('cbox_assistInEducation', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInEducation">Education
					Issues</span></td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInEmployment" value="Y"
                                    ${page.checkedMatch('cbox_assistInEmployment', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInEmployment">Employment
					issues</span></td>
                        </tr>

                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInFinance" value="Y"
                                    ${page.checkedMatch('cbox_assistInFinance', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInFinance">Financial
					issues</span></td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInLegal" value="Y"
                                    ${page.checkedMatch('cbox_assistInLegal', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInLegal">Legal
					issues</span></td>
                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_assistInImmigration" value="Y"
                                    ${page.checkedMatch('cbox_assistInImmigration', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_assistInImmigration">Immigration
					issues</span></td>
                        </tr>

                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="4" align="center" class="style51">3.
                                Identification
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" align="left" class="style76">What
                                identification do you have?
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_noID" value="Y"
                                    ${page.checkedMatch('cbox_noID', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_noID">No
					ID</span></td>

                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_sinCard" value="Y"
                                    ${page.checkedMatch('cbox_sinCard', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_sinCard">SIN
					Card:</span></td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_healthCard" value="Y"
                                    ${page.checkedMatch('cbox_healthCard', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_healthCard">Ontario
					Health Card#</span> <br>
                                <input type="text" name="healthCardNum"
                                       value="${carlos:forHtmlAttribute(page.values['healthCardNum'])}"></td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_birthCertificate" value="Y"
                                    ${page.checkedMatch('cbox_birthCertificate', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_birthCertificate">Birth
					Certificate</span></td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_citzenshipCard" value="Y"
                                    ${page.checkedMatch('cbox_citzenshipCard', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_citzenshipCard">Citizenship
					Card</span></td>

                        </tr>
                        <tr>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_immigrant" value="Y"
                                    ${page.checkedMatch('cbox_immigrant', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_immigrant">Landed
					Immigrant</span></td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_refugee" value="Y"
                                    ${page.checkedMatch('cbox_refugee', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_refugee">Convention
					Refugee</span></td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_otherID" value="Y"
                                    ${page.checkedMatch('cbox_otherID', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_otherID">Other
					(specify)</span> <input type="text" name="otherIdentification" size="35"
                                            value="${carlos:forHtmlAttribute(page.values['otherIdentification'])}">

                            </td>

                        </tr>
                        <tr>
                            <td colspan="2" align="left" class="style76">STAFF: Please
                                photocopy and certify ID, and put copy in client file
                            </td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_idFiled" value="Y"
                                    ${page.checkedMatch('cbox_idFiled', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_idFiled">ID
					copied and filed</span></td>
                            <td align="left" class="style76"><input type="checkbox"
                                                                    name="cbox_idNone" value="Y"
                                    ${page.checkedMatch('cbox_idNone', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_idNone">ID
					not available</span></td>

                        </tr>
                        <tr>
                            <td colspan="4" align="left" valign="top" class="style76">
                                Comments:<br>
                                <textArea name="commentsOnID"
                                          cols="75">${carlos:forHtmlContent(page.values['commentsOnID'])}</textArea>

                            </td>
                        </tr>

                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="9" align="center" class="style51">4. ON-LINE
                                CHECK
                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">What has been
                                your main source of income in the past 12 months (check one)
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1" width="10%" align="left" class="style76"><input
                                    type="checkbox" name="cbox_OW" value="Y"
                                    ${page.checkedMatch('cbox_OW', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_OW">OW</span>
                            </td>
                            <td colspan="1" width="12%" align="left" class="style76"><input
                                    type="checkbox" name="cbox_ODSP" value="Y"
                                    ${page.checkedMatch('cbox_ODSP', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_ODSP">ODSP</span>
                            </td>
                            <td colspan="1" width="12%" align="left" class="style76"><input
                                    type="checkbox" name="cbox_WSIB" value="Y"
                                    ${page.checkedMatch('cbox_WSIB', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_WSIB">WSIB</span>
                            </td>
                            <td colspan="2" width="15%" align="left" class="style76"><input
                                    type="checkbox" name="cbox_Employment" value="Y"
                                    ${page.checkedMatch('cbox_Employment', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_Employment">Employment</span>
                            </td>
                            <td colspan="1" width="11%" align="left" class="style76"><input
                                    type="checkbox" name="cbox_EI" value="Y"
                                    ${page.checkedMatch('cbox_EI', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_EI">EI</span>
                            </td>
                            <td colspan="1" width="11%" align="left" class="style76"><input
                                    type="checkbox" name="cbox_OAS" value="Y"
                                    ${page.checkedMatch('cbox_OAS', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_OAS">OAS</span>
                            </td>
                            <td colspan="1" width="10%" align="left" class="style76"><input
                                    type="checkbox" name="cbox_CPP" value="Y"
                                    ${page.checkedMatch('cbox_CPP', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_CPP">CPP</span>
                            </td>
                            <td width="19%" colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_OtherIncome" value="Y"
                                    ${page.checkedMatch('cbox_OtherIncome', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_OtherIncome">Other</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="5" align="left" class="style76">OW/ODSP On-Line
                                check completed by worker?
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_onlineCheck" value="yes"
                                    ${page.checkedMatch('radio_onlineCheck', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_onlineCheck" data-index="0">Yes</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_onlineCheck" value="no"
                                    ${page.checkedMatch('radio_onlineCheck', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_onlineCheck" data-index="1">No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_active" value="active"
                                    ${page.checkedMatch('radio_active', 'active') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_active" data-index="0">Active</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_active" value="inactive"
                                    ${page.checkedMatch('radio_active', 'inactive') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_active" data-index="1">Inactive</span>
                            </td>
                            <td colspan="5" align="left" class="style76"><input
                                    type="checkbox" name="cbox_noRecord" value="Y"
                                    ${page.checkedMatch('cbox_noRecord', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_noRecord">No
					Record</span></td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76">Last issuance
                                date (YYYY/MM/DD): <input type="text" name="lastIssueDate"
                                                          value="${carlos:forHtmlAttribute(page.values['lastIssueDate'])}"></td>
                            <td colspan="3" align="left" class="style76">Office: <input
                                    type="text" name="office"
                                    value="${carlos:forHtmlAttribute(page.values['office'])}"></td>
                            <td colspan="2" align="left" class="style76">Worker#: <input
                                    type="text" name="workerNum"
                                    value="${carlos:forHtmlAttribute(page.values['workerNum'])}"></td>
                            <td colspan="2" align="left" class="style76">Amount Received:
                                <br>
                                $ <input type="text" name="amtReceived" maxlength="9"
                                         value="${carlos:forHtmlAttribute(page.values['amtReceived'])}" size="10">
                            </td>

                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="9" align="center" class="style51">5. HEALTH</td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">Physical Health</td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">1. Do you have a
                                regular medical doctor or specialist?
                            </td>
                            <td width="11%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_hasDoctor" value="yes"
                                    ${page.checkedMatch('radio_hasDoctor', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDoctor" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_hasDoctor" value="no"
                                    ${page.checkedMatch('radio_hasDoctor', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDoctor" data-index="1">No</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_hasDoctor" value="dontKnow"
                                    ${page.checkedMatch('radio_hasDoctor', 'dontKnow') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDoctor" data-index="2">Don't
					know</span></td>

                        </tr>
                        <tr>
                            <td colspan="9" class="style76">If yes, what is the name,
                                address and phone # of your doctor or specialist?
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">Name: <input
                                    type="text" name="doctorName"
                                    value="${carlos:forHtmlAttribute(page.values['doctorName'])}"></td>
                            <td colspan="5" align="left" class="style76">Phone #: <input
                                    type="text" name="doctorPhone"
                                    value="${carlos:forHtmlAttribute(page.values['doctorPhone'])}">
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; Ext. <input type="text"
                                                                           name="doctorPhoneExt"
                                                                           value="${carlos:forHtmlAttribute(page.values['doctorPhoneExt'])}">
                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">Address: <input
                                    type="text" name="doctorAddress" size="70" maxlength="150"
                                    value="${carlos:forHtmlAttribute(page.values['doctorAddress'])}"></td>
                        </tr>

                        <tr>
                            <td colspan="7" align="left" class="style76">If yes, Would you
                                be able to see this doctor again if you needed to see a doctor?
                            </td>
                            <td width="8%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_seeDoctor" value="yes"
                                    ${page.checkedMatch('radio_seeDoctor', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seeDoctor" data-index="0">Yes</span>
                            </td>
                            <td width="15%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_seeDoctor" value="no"
                                    ${page.checkedMatch('radio_seeDoctor', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seeDoctor" data-index="1">No</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="7" align="left" class="style76">2. Do you have
                                any health issue that we should know about in the event of an
                                emergency?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_healthIssue" value="yes"
                                    ${page.checkedMatch('radio_healthIssue', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_healthIssue" data-index="0">Yes</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_healthIssue" value="no"
                                    ${page.checkedMatch('radio_healthIssue', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_healthIssue" data-index="1">No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" class="style76">If yes, give details <br>
                                <br>
                                <textArea name="healthIssueDetails"
                                          cols="75">${carlos:forHtmlContent(page.values['healthIssueDetails'])}</textArea>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" class="style76">3. Do you have any of the
                                following (read list and check all that apply):
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76"><input
                                    type="checkbox" name="cbox_hasDiabetes" value="Y"
                                    ${page.checkedMatch('cbox_hasDiabetes', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_hasDiabetes">Diabetes.
					If yes --></span></td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_insulin" value="Y"
                                    ${page.checkedMatch('cbox_insulin', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_insulin">Insulin
					dependent?</span></td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_epilepsy" value="Y"
                                    ${page.checkedMatch('cbox_epilepsy', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_epilepsy">Epilepsy</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_bleeding" value="Y"
                                    ${page.checkedMatch('cbox_bleeding', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_bleeding">Bleeding
					Disorder</span></td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_hearingImpair" value="Y"
                                    ${page.checkedMatch('cbox_hearingImpair', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_hearingImpair">Hearing
					Impairment</span></td>
                            <td width="19%" colspan="1" align="left" class="style76"><input
                                    type="checkbox" name="cbox_visualImpair" value="Y"
                                    ${page.checkedMatch('cbox_visualImpair', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_visualImpair">Visual
					Impairment</span></td>
                            <td colspan="6" align="left" class="style76"><input
                                    type="checkbox" name="cbox_mobilityImpair" value="Y"
                                    ${page.checkedMatch('cbox_mobilityImpair', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_mobilityImpair">Mobility
					impairment. Give details: </span> <input type="text" name="mobilityImpair"
                                                             size="35"
                                                             value="${carlos:forHtmlAttribute(page.values['mobilityImpair'])}">

                            </td>
                        </tr>
                        <tr>
                            <td colspan="5" align="left" class="style76">4. Do you have
                                any other health concern that you wish to share with us?
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_otherHealthConcern" value="yes"
                                    ${page.checkedMatch('radio_otherHealthConcern', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_otherHealthConcern" data-index="0">Yes</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_otherHealthConcern" value="no"
                                    ${page.checkedMatch('radio_otherHealthConcern', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_otherHealthConcern" data-index="1">No</span>

                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">If yes, give
                                details including duration of problem, any medications taken
                                (include over the counter meds), outcome, etc <br>
                                <br>
                                <textArea name="otherHealthConerns"
                                          cols="75">${carlos:forHtmlContent(page.values['otherHealthConerns'])}</textArea>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="9" align="left" class="style76">Medications</td>
                        </tr>
                        <tr>
                            <td colspan="5" align="left" class="style76">1. Are you
                                presently taking any medications?
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_takeMedication" value="yes"
                                    ${page.checkedMatch('radio_takeMedication', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_takeMedication" data-index="0">Yes</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_takeMedication" value="no"
                                    ${page.checkedMatch('radio_takeMedication', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_takeMedication" data-index="1">No</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9" align="left" class="style76">Name(s) of
                                Medication(s) <input type="text" name="namesOfMedication" size="70"
                                                     value="${carlos:forHtmlAttribute(page.values['namesOfMedication'])}"></td>
                        </tr>
                        <tr>
                            <td colspan="5" align="left" class="style76">2. Do you need
                                help obtaining medication?
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_helpObtainMedication" value="yes"
                                    ${page.checkedMatch('radio_helpObtainMedication', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_helpObtainMedication" data-index="0">Yes</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_helpObtainMedication" value="no"
                                    ${page.checkedMatch('radio_helpObtainMedication', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_helpObtainMedication" data-index="1">No</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9" align="left" class="style76">If yes, give
                                details <br>
                                <br>
                                <textArea name="helpObtainMedication"
                                          cols="75">${carlos:forHtmlContent(page.values['helpObtainMedication'])}</textArea>

                            </td>
                        </tr>

                        <tr>
                            <td colspan="5" align="left" class="style76">3. Are you
                                allergic to any medications?
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_allergicToMedication" value="yes"
                                    ${page.checkedMatch('radio_allergicToMedication', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_allergicToMedication" data-index="0">Yes</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_allergicToMedication" value="no"
                                    ${page.checkedMatch('radio_allergicToMedication', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_allergicToMedication" data-index="1">No</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9" align="left" class="style76">If yes, give
                                medication names:<br>
                                <br>
                                <input type="text" name="allergicToMedicationName" size="75"
                                       value="${carlos:forHtmlAttribute(page.values['allergicToMedicationName'])}">
                                <br>
                                <br>
                                If yes, give reaction (hives, rash, anaphylaxis=breathing problems,
                                shortness of breath, itching swelling of mouth and throat) <textArea
                                        name="reactionToMedication"
                                        cols="75">${carlos:forHtmlContent(page.values['reactionToMedication'])}</textArea>

                            </td>
                        </tr>

                        <tr>
                            <td colspan="9" align="left" class="style76">Mental Health</td>
                        </tr>
                        <tr>
                            <td colspan="5" align="left" class="style76">1. Do you have
                                any mental health concerns that you wish to share with us?
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_mentalHealthConcerns" value="yes"
                                    ${page.checkedMatch('radio_mentalHealthConcerns', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_mentalHealthConcerns" data-index="0">Yes</span>
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_mentalHealthConcerns" value="no"
                                    ${page.checkedMatch('radio_mentalHealthConcerns', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_mentalHealthConcerns" data-index="1">No</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="9" align="left" class="style76">If yes, give
                                diagnosis (schizophrenia, depression etc, and date diagnosed)<br>
                                <br>
                                <textArea name="mentalHealthConcerns"
                                          cols="75">${carlos:forHtmlContent(page.values['mentalHealthConcerns'])}</textArea>

                            </td>
                        </tr>
                    </table>
                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">6. SURVEY
                                MODULE - ACCESS TO HEALTH CARE
                            </td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">Please read the
                                following statement to the client:"To better provide care at Seaton
                                House, I'd like to ask you a few more questions about your access
                                to health care"
                            </td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">1. Not counting
                                when you were an overnight patient, in the past 12 months, how many
                                times have you seen a general practitioner or family physician
                                about your physical, emotional or mental health? <input type="text"
                                                                                        name="frequencyOfSeeingDoctor"
                                                                                        value="${carlos:forHtmlAttribute(page.values['frequencyOfSeeingDoctor'])}">
                            </td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">2. Where did the
                                most recent contact take place? (Read list, Mark one only.)
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_visitWalkInClinic" value="Y"
                                    ${page.checkedMatch('cbox_visitWalkInClinic', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_visitWalkInClinic">Walk-in
					clinic</span> <br>
                                <input type="checkbox" name="cbox_visitHealthCenter" value="Y"
                                        ${page.checkedMatch('cbox_visitHealthCenter', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_visitHealthCenter">Community
					health centre</span></td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_visitEmergencyRoom" value="Y"
                                    ${page.checkedMatch('cbox_visitEmergencyRoom', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_visitEmergencyRoom">Hospital
					emergency room</span><br>
                                <input type="checkbox" name="cbox_visitOthers" value="Y"
                                        ${page.checkedMatch('cbox_visitOthers', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_visitOthers">Other
					(specify)</span></td>
                            <td colspan="2" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_visitHealthOffice" value="Y"
                                    ${page.checkedMatch('cbox_visitHealthOffice', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_visitHealthOffice">Health
					Professionals office</span></td>

                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;If more than 1 contact
                                and not in emergency room: <br>
                                3. Would you be able to see this doctor again if you needed to see
                                a doctor?
                            </td>
                            <td width="17%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_seeSameDoctor" value="yes"
                                    ${page.checkedMatch('radio_seeSameDoctor', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seeSameDoctor" data-index="0">Yes</span>
                            </td>
                            <td width="23%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_seeSameDoctor" value="no"
                                    ${page.checkedMatch('radio_seeSameDoctor', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seeSameDoctor" data-index="1">No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">4. In the past 12
                                months, how many times have you seen a physician in a hospital
                                Emergency room? <input type="text"
                                                       name="frequencyOfSeeingEmergencyRoomDoctor" size="15"
                                                       value="${carlos:forHtmlAttribute(page.values['frequencyOfSeeingEmergencyRoomDoctor'])}">
                            </td>
                        </tr>

                        <tr>
                            <td colspan="4" align="left" class="style76">5. During the
                                past 12 months, was there ever a time when you needed health care
                                or advice but did not receive it?
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_didNotReceiveHealthCare" value="yes"
                                    ${page.checkedMatch('radio_didNotReceiveHealthCare', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_didNotReceiveHealthCare" data-index="0">Yes
					</span><br>

                                <input type="radio" name="radio_didNotReceiveHealthCare"
                                       value="dontKnow"
                                        ${page.checkedMatch('radio_didNotReceiveHealthCare', 'dontKnow') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_didNotReceiveHealthCare" data-index="1">Don't
					know</span></td>
                            <td width="23%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_didNotReceiveHealthCare" value="no"
                                    ${page.checkedMatch('radio_didNotReceiveHealthCare', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_didNotReceiveHealthCare" data-index="2">No
					</span><br>
                                <input type="radio" name="radio_didNotReceiveHealthCare"
                                       value="refuse"
                                        ${page.checkedMatch('radio_didNotReceiveHealthCare', 'refuse') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_didNotReceiveHealthCare" data-index="3">Refuse</span><br>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; to answer
                            </td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">If yes, Thinking
                                of the most recent time, what was the type of care that was needed?
                                (Do not read list. Mark all that apply)
                            </td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_treatPhysicalHealth" value="Y"
                                    ${page.checkedMatch('cbox_treatPhysicalHealth', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_treatPhysicalHealth">Treatment
					of a physical </span><br>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;health problem <br>
                                <input type="checkbox" name="cbox_treatMentalHealth" value="Y"
                                        ${page.checkedMatch('cbox_treatMentalHealth', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_treatMentalHealth">Treatment
					of an emotional or </span><br>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;mental health problem
                            </td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_regularCheckup" value="Y"
                                    ${page.checkedMatch('cbox_regularCheckup', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_regularCheckup">A
					regular check-up</span><br>
                                <input type="checkbox" name="cbox_treatOtherReasons" value="Y"
                                        ${page.checkedMatch('cbox_treatOtherReasons', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_treatOtherReasons">Any
					other reason (specify)</span><br>
                                <input type="text" name="treatOtherReasons" size="35"
                                       value="${carlos:forHtmlAttribute(page.values['treatOtherReasons'])}"></td>
                            <td colspan="2" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_treatInjury" value="Y"
                                    ${page.checkedMatch('cbox_treatInjury', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_treatInjury">Care
					of injury</span></td>
                        </tr>
                        <tr>
                            <td colspan="6" align="left" class="style76">6. If you had a
                                physical, emotional or mental health problem that you needed help
                                with, where would you go for help? (Read list. Mark one only)
                            </td>
                        </tr>

                        <tr>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_goToWalkInClinic" value="Y"
                                    ${page.checkedMatch('cbox_goToWalkInClinic', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_goToWalkInClinic">Walk-in
					clinic</span><br>
                                <input type="checkbox" name="cbox_goToHealthCenter" value="Y"
                                        ${page.checkedMatch('cbox_goToHealthCenter', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_goToHealthCenter">Community
					health centre</span></td>
                            <td colspan="2" align="left" class="style76"><input
                                    type="checkbox" name="cbox_goToEmergencyRoom" value="Y"
                                    ${page.checkedMatch('cbox_goToEmergencyRoom', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_goToEmergencyRoom">Hospital
					emergency room</span><br>
                                <input type="checkbox" name="cbox_goToOthers" value="Y"
                                        ${page.checkedMatch('cbox_goToOthers', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_goToOthers">Other
					(specify)</span><br>
                                <input type="text" name="goToOthers" size="35"
                                       value="${carlos:forHtmlAttribute(page.values['goToOthers'])}"></td>
                            <td colspan="2" align="left" valign="top" class="style76"><input
                                    type="checkbox" name="cbox_HealthOffice" value="Y"
                                    ${page.checkedMatch('cbox_HealthOffice', 'Y') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="cbox_HealthOffice">Health
					Professionals office</span></td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">7. Do you have an
                                appointment to see a general practitioner or family doctor in the
                                next 3 months?
                            </td>
                            <td width="17%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_appmtSeeDoctorIn3Mths" value="yes"
                                    ${page.checkedMatch('radio_appmtSeeDoctorIn3Mths', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_appmtSeeDoctorIn3Mths" data-index="0">Yes</span>
                            </td>
                            <td width="23%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_appmtSeeDoctorIn3Mths" value="no"
                                    ${page.checkedMatch('radio_appmtSeeDoctorIn3Mths', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_appmtSeeDoctorIn3Mths" data-index="1">(A)No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">8. Do you feel
                                you would benefit from having a regular doctor or do you need a
                                regular doctor?
                            </td>
                            <td width="17%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_needRegularDoctor" value="yes"
                                    ${page.checkedMatch('radio_needRegularDoctor', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_needRegularDoctor" data-index="0">(B)Yes</span>
                            </td>
                            <td width="23%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_needRegularDoctor" value="no"
                                    ${page.checkedMatch('radio_needRegularDoctor', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_needRegularDoctor" data-index="1">No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">9. Would you
                                object to having an appointment with a regular doctor in the next 4
                                weeks?
                            </td>
                            <td width="17%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_objectToRegularDoctorIn4Wks" value="yes"
                                    ${page.checkedMatch('radio_objectToRegularDoctorIn4Wks', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_objectToRegularDoctorIn4Wks" data-index="0">Yes</span>
                            </td>
                            <td width="23%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_objectToRegularDoctorIn4Wks" value="no"
                                    ${page.checkedMatch('radio_objectToRegularDoctorIn4Wks', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_objectToRegularDoctorIn4Wks" data-index="1">(C)No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" align="left" class="style76">10. How would you
                                rate your overall health?
                            </td>
                            <td width="19%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_rateOverallHealth" value="poor"
                                    ${page.checkedMatch('radio_rateOverallHealth', 'poor') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_rateOverallHealth" data-index="0">Poor</span>
                            </td>
                            <td width="19%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_rateOverallHealth" value="fair"
                                    ${page.checkedMatch('radio_rateOverallHealth', 'fair') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_rateOverallHealth" data-index="1">Fair</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_rateOverallHealth" value="good"
                                    ${page.checkedMatch('radio_rateOverallHealth', 'good') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_rateOverallHealth" data-index="2">Good</span>
                            </td>
                            <td colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_rateOverallHealth" value="excellent"
                                    ${page.checkedMatch('radio_rateOverallHealth', 'excellent') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_rateOverallHealth" data-index="3">Excellent</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="6" align="left" class="style76">
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; Intake Staff: Has a
                                "YES" been selected for an A, B, AND C question?<br>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; If yes, then ask: "Would
                                you be willing to speak to a researcher about a study on accessing
                                primary health care?"
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" align="left" class="style76"><input
                                    type="radio" name="radio_speakToResearcher" value="yes"
                                    ${page.checkedMatch('radio_speakToResearcher', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_speakToResearcher" data-index="0">Yes</span>
                            </td>
                            <td colspan="4" align="left" class="style76"><input
                                    type="radio" name="radio_speakToResearcher" value="no"
                                    ${page.checkedMatch('radio_speakToResearcher', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_speakToResearcher" data-index="1">No</span>
                            </td>
                        </tr>
                    </table>


                    <table width="95%" border="1">
                        <tr>
                            <td colspan="4" align="center" class="style51">7. EMERGENCY
                                CONTACT
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">Please give the
                                name/ address/ phone # of someone who may be contacted in the event
                                of an emergency?
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" align="left" class="style76">Name: <input
                                    type="text" name="contactName"
                                    value="${carlos:forHtmlAttribute(page.values['contactName'])}"></td>
                            <td colspan="2" width="50%" align="left" class="style76">
                                Phone #: <input type="text" name="contactPhone"
                                                value="${carlos:forHtmlAttribute(page.values['contactPhone'])}"></td>

                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">Address: <input
                                    type="text" name="contactAddress"
                                    value="${carlos:forHtmlAttribute(page.values['contactAddress'])}"></td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">What relationship
                                is this person to you? (friend, sister, next-of-kin, etc.) <input
                                        type="text" name="contactRelationship"
                                        value="${carlos:forHtmlAttribute(page.values['contactRelationship'])}">
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="0">
                        <tr>
                            <td class="style76">&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;For
                                Staff Use Only
                            </td>
                        </tr>
                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="4" align="center" class="style51">8. STAFF
                                RATINGS AND IDENTIFIED ISSUES
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">Based on my own
                                observations and from information from other members on my team:
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">I think this
                                person currently has uncontrolled severe mental illness (like
                                schizophrenia, bipolar disorder)
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" width="22%" align="left" class="style76">&nbsp;

                            </td>
                            <td width="26%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_hasMentalIllness" value="yes"
                                    ${page.checkedMatch('radio_hasMentalIllness', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasMentalIllness" data-index="0">Yes</span>

                            </td>
                            <td width="28%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasMentalIllness" value="uncertain"
                                    ${page.checkedMatch('radio_hasMentalIllness', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasMentalIllness" data-index="1">Uncertain</span>

                            </td>
                            <td width="24%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasMentalIllness" value="no"
                                    ${page.checkedMatch('radio_hasMentalIllness', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasMentalIllness" data-index="2">No</span>

                            </td>

                        </tr>

                        <tr>
                            <td colspan="4" align="left" class="style76">I am concerned
                                that this person has severe problems from uncontrolled drinking
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" width="22%" align="left" class="style76">&nbsp;

                            </td>
                            <td width="26%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_hasDrinkingProblem" value="yes"
                                    ${page.checkedMatch('radio_hasDrinkingProblem', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDrinkingProblem" data-index="0">Yes</span>

                            </td>
                            <td width="28%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasDrinkingProblem" value="uncertain"
                                    ${page.checkedMatch('radio_hasDrinkingProblem', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDrinkingProblem" data-index="1">Uncertain</span>

                            </td>
                            <td width="24%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasDrinkingProblem" value="no"
                                    ${page.checkedMatch('radio_hasDrinkingProblem', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDrinkingProblem" data-index="2">No</span>

                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">I am concerned
                                that this person has severe problems from uncontrolled drug use
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" width="22%" align="left" class="style76">&nbsp;

                            </td>
                            <td width="26%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_hasDrugProblem" value="yes"
                                    ${page.checkedMatch('radio_hasDrugProblem', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDrugProblem" data-index="0">Yes</span>

                            </td>
                            <td width="28%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasDrugProblem" value="uncertain"
                                    ${page.checkedMatch('radio_hasDrugProblem', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDrugProblem" data-index="1">Uncertain</span>

                            </td>
                            <td width="24%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasDrugProblem" value="no"
                                    ${page.checkedMatch('radio_hasDrugProblem', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasDrugProblem" data-index="2">No</span>
                            </td>
                        </tr>


                        <tr>
                            <td colspan="4" align="left" class="style76">I am concerned
                                that this person has severe problems from an uncontrolled physical
                                health problem
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" width="22%" align="left" class="style76">&nbsp;

                            </td>
                            <td width="26%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_hasHealthProblem" value="yes"
                                    ${page.checkedMatch('radio_hasHealthProblem', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasHealthProblem" data-index="0">Yes</span>

                            </td>
                            <td width="28%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasHealthProblem" value="uncertain"
                                    ${page.checkedMatch('radio_hasHealthProblem', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasHealthProblem" data-index="1">Uncertain</span>

                            </td>
                            <td width="24%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasHealthProblem" value="no"
                                    ${page.checkedMatch('radio_hasHealthProblem', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasHealthProblem" data-index="2">No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">I am concerned
                                that this person is handicapped or disabled by severe behaviour
                                problems
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" width="22%" align="left" class="style76">&nbsp;

                            </td>
                            <td width="26%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_hasBehaviorProblem" value="yes"
                                    ${page.checkedMatch('radio_hasBehaviorProblem', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasBehaviorProblem" data-index="0">Yes</span>

                            </td>
                            <td width="28%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasBehaviorProblem" value="uncertain"
                                    ${page.checkedMatch('radio_hasBehaviorProblem', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasBehaviorProblem" data-index="1">Uncertain</span>

                            </td>
                            <td width="24%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_hasBehaviorProblem" value="no"
                                    ${page.checkedMatch('radio_hasBehaviorProblem', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_hasBehaviorProblem" data-index="2">No</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">I think this
                                person will need our (Seaton House's) services for more than 60
                                days
                            </td>
                        </tr>

                        <tr>
                            <td colspan="1" width="22%" align="left" class="style76">&nbsp;

                            </td>
                            <td width="26%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_needSeatonService" value="yes"
                                    ${page.checkedMatch('radio_needSeatonService', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_needSeatonService" data-index="0">Yes</span>

                            </td>
                            <td width="28%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_needSeatonService" value="uncertain"
                                    ${page.checkedMatch('radio_needSeatonService', 'uncertain') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_needSeatonService" data-index="1">Uncertain</span>

                            </td>
                            <td width="24%" colspan="1" align="left" valign="top"
                                class="style76"><input type="radio"
                                                       name="radio_needSeatonService" value="no"
                                    ${page.checkedMatch('radio_needSeatonService', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_needSeatonService" data-index="2">No</span>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="4" align="left" class="style76">I am concerned
                                that this person is handicapped or disabled by severe behaviour
                                problems
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">PRINT AND SIGN
                                NAME:
                            </td>
                        </tr>
                    </table>
                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">9. ORIENTATION
                                TO SEATON HOUSE
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1" width="25%" align="left" class="style76">
                                Seaton House Tour given?
                            </td>
                            <td width="10%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_seatonTour" value="yes"
                                    ${page.checkedMatch('radio_seatonTour', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seatonTour" data-index="0">Yes</span>

                            </td>
                            <td colspan="4" align="left" valign="top" class="style76"><input
                                    type="radio" name="radio_seatonTour" value="no"
                                    ${page.checkedMatch('radio_seatonTour', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_seatonTour" data-index="1">No
					(If no, give reason)</span> <input type="text" name="seatonNotToured"
                                                       size="55" value="${carlos:forHtmlAttribute(page.values['seatonNotToured'])}">
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1" width="25%" align="left" class="style76">
                                Information pamphlet issued?
                            </td>
                            <td width="10%" colspan="1" align="left" class="style76"><input
                                    type="radio" name="radio_pamphletIssued" value="yes"
                                    ${page.checkedMatch('radio_pamphletIssued', 'yes') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_pamphletIssued" data-index="0">Yes</span>

                            </td>
                            <td colspan="4" align="left" valign="top" class="style76"><input
                                    type="radio" name="radio_pamphletIssued" value="no"
                                    ${page.checkedMatch('radio_pamphletIssued', 'no') ? 'checked' : ''}>
                                <span
                                        data-on-click="clinicalPartB.toggle" data-target="radio_pamphletIssued" data-index="1">No
					(If no, give reason)</span> <input type="text" name="pamphletNotIssued"
                                                       size="55"
                                                       value="${carlos:forHtmlAttribute(page.values['pamphletNotIssued'])}">
                            </td>
                        </tr>

                    </table>
                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">10.
                                COMMENTS/SUMMARY
                            </td>
                        </tr>
                        <tr>
                            <td colspan="6" align="center" class="style76"><textArea
                                    name="summary" cols="95" rows="7">${carlos:forHtmlContent(page.values['summary'])}</textArea>
                            </td>
                        </tr>

                    </table>
                    <table width="95%" border="1">
                        <tr>
                            <td colspan="6" align="center" class="style51">COMPLETED BY</td>
                        </tr>
                        <tr>
                            <td colspan="4" align="left" class="style76">Completed by:
                                (sign and print name)<br>
                                <br>
                                <input type="text" name="completedBy" size="45"
                                       value="${carlos:forHtmlAttribute(page.values['completedBy'])}"></td>
                            <td width="28%" colspan="1" align="center" class="style76">
                                Time Assessment Completed:
                            </td>
                            <td width="22%" colspan="1" align="left" valign="middle"
                                STYLE="text-align: right" class="style76"><input type="text"
                                                                                 name="assessCompleteTime" size="15"
                                                                                 value="${carlos:forHtmlAttribute(page.values['assessCompleteTime'])}">
                                am/pm
                            </td>
                        </tr>

                    </table>

                    <table width="95%" border="1">
                        <tr>
                            <td colspan="3" align="center" class="style51">11. TRIAGE-
                                REFERRAL TO A SEATON HOUSE PROGRAM
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3" align="left" class="style76">Based on my own
                                observations (and from information from other members on my team) I
                                believe this client may be appropriate for one of the following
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
                            <td align="center" class="style76"><input type="submit"
                                                                      value="<fmt:message key='global.save'/>"
                                                                      data-on-click="clinicalPartB.save"/> <input
                                    type="submit" value="<fmt:message key='global.saveExit'/>"
                                    data-on-click="clinicalPartB.saveExit"/> <input type="submit"
                                                                                       value="<fmt:message key='global.btnExit'/>"
                                                                                       data-on-click="clinicalPartB.exit"/>
                                <input
                                        type="button" value="<fmt:message key="global.btnPrint"/>" data-on-click="clinicalPartB.print"/>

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
