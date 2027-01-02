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
    Modifications by CARLOS Contributors, 2026.
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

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
        <title><fmt:message key="form.costQuestionnaire.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <style>
            /* The heights of the tables are parts of the window. */
            html, body, form {
                height: 100%;
            }
        </style>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/form/formScripts.js" defer="defer"/>
        <carlos:script src="/js/form/carlosRehabPartA.js" defer="defer"/>
    </head>

    <body style="margin: 0">
    <!--
    @oscar.formDB Table="formAdf"
    @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
    @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
    @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
    @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
    @oscar.formDB Field="formEdited" Type="timestamp"
    -->
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="rehab-part-a" data-config='{"choiceFormat":[["seenDoctorY","seenDoctorN"],["otherProviderY","otherProviderN"],["plannedHospN","plannedHospY"],["nursingHomeN","nursingHomeY"],["emergencyN","emergencyY"],["walkinN","walkinY"]],"allNumericField":["familyPhyVisits","specialistVisits","visitNurse","homeMaker","physiotherapist","therapist","psychologist","socialWorker","supportGroup","mealOnWheels","other","paidServiceHour1","paidServiceCost1","paidServiceHour2","paidServiceCost2","paidServiceHour3","paidServiceCost3","plannedHospAdmitted","plannedHospDays","nursingHomeDays","emergency911","emergency","emergencyAmbulance","walkin","itemCost1","itemCost2","itemCost3"],"pages":[{"answers":[["seenDoctorY","seenDoctorN"],["otherProviderY","otherProviderN"]],"numericFields":["familyPhyVisits","specialistVisits","visitNurse","homeMaker","physiotherapist","therapist","psychologist","socialWorker","supportGroup","mealOnWheels","other","paidServiceHour1","paidServiceCost1","paidServiceHour2","paidServiceCost2","paidServiceHour3","paidServiceCost3"],"ranges":[[0,9999,"paidServiceCost1","paidServiceCost2","paidServiceCost3"]],"checks":[{"start":"seenDoctorY","end":"mealOnWheels","minCheck":2,"minText":8}]},{"answers":[["plannedHospN","plannedHospY"],["nursingHomeN","nursingHomeY"],["emergencyN","emergencyY"],["walkinN","walkinY"]],"numericFields":["plannedHospAdmitted","plannedHospDays","nursingHomeDays","emergency911","emergency","emergencyAmbulance","walkin","itemCost1","itemCost2","itemCost3"],"checks":[{"start":"plannedHospN","end":"itemCost3","minCheck":4,"minText":0}]},{"checks":[{"start":"employed","end":"homemakerWithOutPaid","minCheck":1,"minText":0}],"saveChecksCurrent":true}]}'>

    <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="CostQuestionnaire"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="740px"
               height="95%">
            <tr>
                <td>
                    <table border="0" cellspacing="0" cellpadding="0" width="740px"
                           height="10%">
                        <tr>
                            <th class="subject"><fmt:message key="form.costQuestionnaire.title"/></th>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0" height="85%"
                           width="740px" id="page1">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="615px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="7"><fmt:message key="form.costQuestionnaire.providerVisits"/></th>
                                    </tr>
                                    <tr>
                                        <td colspan="7"><fmt:message key="form.costQuestionnaire.question.seenDoctorLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="seenDoctorY" ${page.checked('seenDoctorY')} />
                                        </td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="seenDoctorN" ${page.checked('seenDoctorN')} />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/>:</td>
                                        <td width="25%"><fmt:message key="form.costQuestionnaire.familyPhysician"/></td>
                                        <td width="20%"><fmt:message key="form.costQuestionnaire.numberOfVisits"/></td>
                                        <td width="20%"><input type="text" name="familyPhyVisits"
                                                               size="5" class="textbox"
                                                               value="<carlos:encode value="${page.values.familyPhyVisits}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td width="25%"><fmt:message key="form.costQuestionnaire.specialist"/></td>
                                        <td width="20%"><fmt:message key="form.costQuestionnaire.numberOfVisits"/></td>
                                        <td width="20%"><input type="text" name="specialistVisits"
                                                               size="5" class="textbox"
                                                               value="<carlos:encode value="${page.values.specialistVisits}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="7">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="7"><fmt:message key="form.costQuestionnaire.question.otherHealthSocialProvidersLastMonths"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="otherProviderY"
                                                ${page.checked('otherProviderY')} /></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="otherProviderN"
                                                ${page.checked('otherProviderN')} /></td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/>:</td>
                                        <td colspan="3"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td colspan="3">
                                            <table width="100%">
                                                <tr>
                                                    <td width="50%" align="left"><font
                                                            style="font-weight: bold; text-decoration: underline"><fmt:message key="form.costQuestionnaire.label.serviceProviderVisited"/></font></td>
                                                    <td width="40%" align="center"><font
                                                            style="font-weight: bold; text-decoration: underline"><fmt:message key="form.costQuestionnaire.label.numberOfVisits"/></font></td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.visitingNurse"/></td>
                                                    <td align="center"><input type="text" name="visitNurse"
                                                                              size="5" class="textbox"
                                                                              value="<carlos:encode value="${page.values.visitNurse}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.homeMaker"/></td>
                                                    <td align="center"><input type="text" name="homeMaker"
                                                                              size="5" class="textbox"
                                                                              value="<carlos:encode value="${page.values.homeMaker}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.physiotherapist"/></td>
                                                    <td align="center"><input type="text"
                                                                              name="physiotherapist" size="5"
                                                                              class="textbox"
                                                                              value="<carlos:encode value="${page.values.physiotherapist}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.occupationalTherapist"/></td>
                                                    <td align="center"><input type="text" name="therapist"
                                                                              size="5" class="textbox"
                                                                              value="<carlos:encode value="${page.values.therapist}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>Psychologist</td>
                                                    <td align="center"><input type="text" name="psychologist"
                                                                              size="5" class="textbox"
                                                                              value="<carlos:encode value="${page.values.psychologist}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.socialWorker"/></td>
                                                    <td align="center"><input type="text" name="socialWorker"
                                                                              size="5" class="textbox"
                                                                              value="<carlos:encode value="${page.values.socialWorker}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.supportGroup"/></td>
                                                    <td align="center"><input type="text" name="supportGroup"
                                                                              size="5" class="textbox"
                                                                              value="<carlos:encode value="${page.values.supportGroup}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.costQuestionnaire.mealOnWheels"/></td>
                                                    <td align="center"><input type="text" name="mealOnWheels"
                                                                              size="5" class="textbox"
                                                                              value="<carlos:encode value="${page.values.mealOnWheels}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>Other</td>
                                                    <td align="center"><input type="text" name="other"
                                                                              size="5" class="textbox"
                                                                              value="<carlos:encode value="${page.values.other}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="7">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="7">Have you used any paid services in the last
                                            <font style="font-weight: bold"> months</font>? (e.g. cleaning,
                                            transportation)
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="6">
                                            <table width="100%">
                                                <tr>
                                                    <td width="40%"><input type="text" name="paidService1"
                                                                           size="40" class="textbox"
                                                                           value="<carlos:encode value="${page.values.paidService1}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td width="25%"><fmt:message key="form.costQuestionnaire.numberOfHours"/> <input type="text"
                                                                                      name="paidServiceHour1" size="5"
                                                                                      class="textbox"
                                                                                      value="<carlos:encode value="${page.values.paidServiceHour1}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td width="35%"><fmt:message key="form.costQuestionnaire.label.cost"/> $<input type="text"
                                                                                 data-on-change="rehab-part-a.round-cost"
                                                                                 name="paidServiceCost1"
                                                                                 size="20" class="textbox"
                                                                                 value="<carlos:encode value="${page.values.paidServiceCost1}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="paidService2" size="40"
                                                               class="textbox"
                                                               value="<carlos:encode value="${page.values.paidService2}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td><fmt:message key="form.costQuestionnaire.numberOfHours"/> <input type="text" name="paidServiceHour2"
                                                                          size="5" class="textbox"
                                                                          value="<carlos:encode value="${page.values.paidServiceHour2}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td><fmt:message key="form.costQuestionnaire.label.cost"/> $<input type="text"
                                                                     data-on-change="rehab-part-a.round-cost"
                                                                     name="paidServiceCost2"
                                                                     size="20" class="textbox"
                                                                     value="<carlos:encode value="${page.values.paidServiceCost2}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="paidService3" size="40"
                                                               class="textbox"
                                                               value="<carlos:encode value="${page.values.paidService3}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td><fmt:message key="form.costQuestionnaire.numberOfHours"/> <input type="text" name="paidServiceHour3"
                                                                          size="5" class="textbox"
                                                                          value="<carlos:encode value="${page.values.paidServiceHour3}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td><fmt:message key="form.costQuestionnaire.label.cost"/> $<input type="text"
                                                                     data-on-change="rehab-part-a.round-cost"
                                                                     name="paidServiceCost3"
                                                                     size="20" class="textbox"
                                                                     value="<carlos:encode value="${page.values.paidServiceCost3}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    <tr>
                                        <td colspan="7">
                                            <table height="30">
                                                <tr>
                                                    <td>&nbsp;</td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehab-part-a.next"><fmt:message key="form.costQuestionnaire.nextPage"/> >></button></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page2">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="615px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="6"><fmt:message key="form.costQuestionnaire.hospitalsEmergency"/></th>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.plannedHospitalizations"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.plannedHospitalizationLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="plannedHospN" ${page.checked('plannedHospN')} />
                                        </td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="plannedHospY" ${page.checked('plannedHospY')} />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.howManyTimesAdmitted"/></td>
                                        <td width="25%"><input type="text"
                                                               name="plannedHospAdmitted" size="5" class="textbox"
                                                               value="<carlos:encode value="${page.values.plannedHospAdmitted}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.totalDaysInHospital"/></td>
                                        <td width="25%"><input type="text" name="plannedHospDays"
                                                               size="5" class="textbox"
                                                               value="<carlos:encode value="${page.values.plannedHospDays}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.nursingHome"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.nursingHomeLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="nursingHomeN" ${page.checked('nursingHomeN')} />
                                        </td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="nursingHomeY" ${page.checked('nursingHomeY')} />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.totalDays"/></td>
                                        <td width="25%"><input type="text" name="nursingHomeDays"
                                                               size="5" class="textbox"
                                                               value="<carlos:encode value="${page.values.nursingHomeDays}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.emergencyServices"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.emergencyRoomLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="emergencyN" ${page.checked('emergencyN')} />
                                        </td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="emergencyY" ${page.checked('emergencyY')} />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.howManyTimesCall911"/></td>
                                        <td width="25%"><input type="text" name="emergency911"
                                                               size="5" class="textbox"
                                                               value="<carlos:encode value="${page.values.emergency911}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.howManyTimesEmergency"/></td>
                                        <td width="25%"><input type="text" name="emergency" size="5"
                                                               class="textbox"
                                                               value="<carlos:encode value="${page.values.emergency}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.question.ambulanceCount"/></td>
                                        <td width="25%"><input type="text" name="emergencyAmbulance"
                                                               size="5" class="textbox"
                                                               value="<carlos:encode value="${page.values.emergencyAmbulance}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.walkInClinics"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.walkInClinicLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><fmt:message key="global.no"/> <input type="checkbox" class="checkbox"
                                                                  name="walkinN" ${page.checked('walkinN')} />
                                        </td>
                                        <td width="10%"><fmt:message key="global.yes"/> <input type="checkbox" class="checkbox"
                                                                   name="walkinY" ${page.checked('walkinY')} />
                                        </td>
                                        <td width="10%"><fmt:message key="form.costQuestionnaire.ifYes"/></td>
                                        <td width="45%"><fmt:message key="form.costQuestionnaire.totalDays"/></td>
                                        <td width="25%"><input type="text" name="walkin" size="5"
                                                               class="textbox"
                                                               value="<carlos:encode value="${page.values.walkin}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="subtitle"><fmt:message key="form.costQuestionnaire.specialtyItemsPurchased"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6"><fmt:message key="form.costQuestionnaire.question.specialtyItemsLast9Months"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="5">
                                            <table width="100%">
                                                <tr>
                                                    <td width="35%"><font
                                                            style="font-weight: bold; text-decoration: underline"><fmt:message key="form.costQuestionnaire.label.itemPurchased"/></font></td>
                                                    <td width="40%"><font
                                                            style="font-weight: bold; text-decoration: underline"><fmt:message key="form.costQuestionnaire.label.cost"/></font>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="itemPurchased1" size="40"
                                                               class="textbox"
                                                               value="<carlos:encode value="${page.values.itemPurchased1}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td>$<input type="text" name="itemCost1" size="10"
                                                                class="textbox"
                                                                value="<carlos:encode value="${page.values.itemCost1}" context="htmlAttribute"/>"/></td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="itemPurchased2" size="40"
                                                               class="textbox"
                                                               value="<carlos:encode value="${page.values.itemPurchased2}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td>$<input type="text" name="itemCost2" size="10"
                                                                class="textbox"
                                                                value="<carlos:encode value="${page.values.itemCost2}" context="htmlAttribute"/>"/></td>
                                                </tr>
                                                <tr>
                                                    <td><input type="text" name="itemPurchased3" size="40"
                                                               class="textbox"
                                                               value="<carlos:encode value="${page.values.itemPurchased3}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td>$<input type="text" name="itemCost3" size="10"
                                                                class="textbox"
                                                                value="<carlos:encode value="${page.values.itemCost3}" context="htmlAttribute"/>"/></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="rehab-part-a.previous"><<
                                <fmt:message key="form.costQuestionnaire.previousPage"/></button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehab-part-a.next"><fmt:message key="form.costQuestionnaire.nextPage"/> >></button></td>
                        </tr>
                    </table>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page3">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="615px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="2"><fmt:message key="form.costQuestionnaire.employmentInformation"/></th>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><fmt:message key="form.costQuestionnaire.instruction.currentEmploymentStatus"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td>
                                            <table width="80%" class="smallTable" border="0" cellspacing="0"
                                                   cellpadding="0">
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox" name="employed"
                                                            ${page.checked('employed')} /> <fmt:message key="form.costQuestionnaire.label.employed"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="employedFullTime"
                                                            ${page.checked('employedFullTime')} /> <fmt:message key="form.costQuestionnaire.label.fullTime"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="employedPartTime"
                                                            ${page.checked('employedPartTime')} /> <fmt:message key="form.costQuestionnaire.label.partTime"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="selfEmployed"
                                                            ${page.checked('selfEmployed')} /> <fmt:message key="form.costQuestionnaire.label.selfEmployed"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="selfEmployedFullTime"
                                                            ${page.checked('selfEmployedFullTime')} /> <fmt:message key="form.costQuestionnaire.label.fullTime"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="selfEmployedPartTime"
                                                            ${page.checked('selfEmployedPartTime')} /> <fmt:message key="form.costQuestionnaire.label.partTime"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="unemployed"
                                                            ${page.checked('unemployed')} /> <fmt:message key="form.costQuestionnaire.label.unemployed"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="unemployedAble"
                                                            ${page.checked('unemployedAble')} /> <fmt:message key="form.costQuestionnaire.label.ableToWork"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="unemployedUnable"
                                                            ${page.checked('unemployedUnable')} /> <fmt:message key="form.costQuestionnaire.label.unableToWork"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="disability"
                                                            ${page.checked('disability')} /> <fmt:message key="form.costQuestionnaire.label.onDisability"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="disabilityShortTerm"
                                                            ${page.checked('disabilityShortTerm')} /> <fmt:message key="form.costQuestionnaire.label.shortTerm"/>
                                                    </td>
                                                    <td width="20%" class="row"><input type="checkbox"
                                                                                       class="checkbox"
                                                                                       name="disabilityLongTerm"
                                                            ${page.checked('disabilityLongTerm')} /> <fmt:message key="form.costQuestionnaire.label.longTerm"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td width="30%" class="row"><input type="checkbox"
                                                                                       class="checkbox" name="retired"
                                                            ${page.checked('retired')} /> <fmt:message key="form.costQuestionnaire.label.retired"/>
                                                    </td>
                                                    <td colspan="2" class="row">&nbsp;</td>
                                                </tr>
                                                <tr>
                                                    <td width="30%"><input type="checkbox" class="checkbox"
                                                                           name="homemakerWithOutPaid"
                                                            ${page.checked('homemakerWithOutPaid')} />
                                                        <fmt:message key="form.costQuestionnaire.label.homemakerWithoutPay"/>
                                                    </td>
                                                    <td colspan="2"></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table height="300">
                                                <tr>
                                                    <td></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="rehab-part-a.previous"><<
                                <fmt:message key="form.costQuestionnaire.previousPage"/></button></td>
                            <td align="right"></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table class="Head hidePrint" height="5%">
                        <tr>
                            <td align="left">
                                <c:if test="${!page.viewOnly}"> <input type="submit" value="<fmt:message key='global.save'/>"
                                          data-on-click="rehab-part-a.save"/> <input type="submit"
                                                                                          value="<fmt:message key='global.saveExit'/>"
                                                                                          data-on-click="rehab-part-a.save-exit"/>
                                </c:if> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          data-on-click="rehab-part-a.exit"/> <input type="button"
                                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                                         data-on-click="print-page"/>
                            </td>
                            <td align="right"><fmt:message key="form.costQuestionnaire.studyId"/>: <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
                                <input type="hidden" name="studyID"
                                       value="<carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td><font style="font-size: 70%">Adapted from SLU cost
                                questionnaire. May 27, 2002</font></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
