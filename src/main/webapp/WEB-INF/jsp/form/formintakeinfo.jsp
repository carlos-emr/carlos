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
        <title><fmt:message key="form.IntakeInfo.title"/></title>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="rehab-part-a" data-config='{"choiceFormat":[["accommodationHouse","accommodationLTC"],["maritalStMarried","maritalStDivorced"],["helpY","helpN"],["eduNoSchool","eduCompletedSec"],["incomeBelow10","incomeRefusedToAns"],["financialDifficult","financialComfortable"],["smkY","smkN"],["didSmkY","didSmkN"],["alcoholY","alcoholN"],["more12DrinksY","more12DrinksN"],["heartAttackY","heartAttackDoNotKnow"],["anginaY","anginaDoNotKnow"],["heartFailureY","heartFailureDoNotKnow"],["highBPY","highBPDoNotKnow"],["otherHeartDiseaseY","otherHeartDiseaseDoNotKnow"],["diabetesY","diabetesDoNotKnow"],["arthritisY","arthritisDoNotKnow"],["strokeY","strokeDoNotKnow"],["cancerY","cancerDoNotKnow"],["brokenHipY","brokenHipDoNotKnow"],["parkinsonY","parkinsonDoNotKnow"],["lungDiseaseY","lungDiseaseDoNotKnow"],["hearingPbY","hearingPbDoNotKnow"],["visionPbY","visionPbDoNotKnow"],["osteoporosisY","osteoporosisDoNotKnow"],["fibromyalgiaY","fibromyalgiaDoNotKnow"],["multiplesclerosisY","multiplesclerosisDoNotKnow"],["asthmaY","asthmaDoNotKnow"],["backpainY","backpainDoNotKnow"],["weightY","weightDoNotKnow"]],"allNumericField":["nbpplInHousehold","ActPaidWk","ActUnpaidWk","ActVolunteering","ActCaregiving","nbCigarettes","didNbCigarettes","weight","height"],"pages":[{"singleNumeric":["nbpplInHousehold"],"answers":[["accommodationHouse","accommodationLTC"],["maritalStMarried","maritalStDivorced"],["helpY","helpN"]],"confirmRanges":[{"min":0,"max":5,"fields":["nbpplInHousehold"],"message":"Are you sure that there are more than 5 people living in your household?"}],"checks":[{"start":"accommodationHouse","end":"otherSupportNeighbour","minCheck":5,"minText":1}],"saveChecksCurrent":true},{"numericFields":["ActPaidWk","ActUnpaidWk","ActVolunteering","ActCaregiving"],"answers":[["eduNoSchool","eduCompletedSec"],["incomeBelow10","incomeRefusedToAns"],["financialDifficult","financialComfortable"]],"confirmRanges":[{"min":0,"max":50,"fields":["ActPaidWk","ActUnpaidWk","ActVolunteering","ActCaregiving"],"message":"Are you sure that you work more than 50 hours for any of the listed activity?"}],"checks":[{"start":"eduNoSchool","end":"ActCaregiving","minCheck":3,"minText":4}],"saveChecksCurrent":true},{"numericFields":["nbCigarettes","didNbCigarettes"],"answers":[["smkY","smkN"],["didSmkY","didSmkN"],["alcoholY","alcoholN"],["more12DrinksY","more12DrinksN"],["heartAttackY","heartAttackDoNotKnow"],["anginaY","anginaDoNotKnow"],["heartFailureY","heartFailureDoNotKnow"]],"checks":[{"start":"anyHealthPb","end":"anyHealthPb","minCheck":0,"minText":1},{"start":"smkY","end":"heartFailureDoNotKnow","minCheck":7,"minText":0}]},{"answers":[["highBPY","highBPDoNotKnow"],["otherHeartDiseaseY","otherHeartDiseaseDoNotKnow"],["diabetesY","diabetesDoNotKnow"],["arthritisY","arthritisDoNotKnow"],["strokeY","strokeDoNotKnow"],["cancerY","cancerDoNotKnow"],["brokenHipY","brokenHipDoNotKnow"],["parkinsonY","parkinsonDoNotKnow"],["lungDiseaseY","lungDiseaseDoNotKnow"]],"checks":[{"start":"highBPY","end":"lungDiseaseDoNotKnow","minCheck":9,"minText":0}]},{"checks":[{"start":"hearingPbY","end":"height","minCheck":8,"minText":2}],"saveChecksCurrent":true}]}'>
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="IntakeInfo"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
<input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="740px"
               height="710px">
            <tr>
                <td>
                    <table border="0" cellspacing="0" cellpadding="0" width="740px">
                        <tr>
                            <th class="subject"><fmt:message key="form.IntakeInfo.heading"/></th>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0" height="660px"
                           width="740px" id="page1">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="80px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.intakeInfo.sectionA"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question">Sex:</th>
                                        <td><input type="text" name="sex" readonly="true"
                                                   value="<carlos:encode value="${page.values.sex}" context="htmlAttribute"/>"/></td>
                                        <th class="question">Date of Birth:</th>
                                        <td><input type="text" name="dob" readonly="true"
                                                   value="<carlos:encode value="${page.values.dob}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <th class="question">Phone Number:</th>
                                        <td><input type="text" name="phone" readonly="true"
                                                   value="<carlos:encode value="${page.values.phone}" context="htmlAttribute"/>"/></td>
                                        <th class="question">Contact Number:</th>
                                        <td><input type="text" name="contact"
                                                   value="<carlos:encode value="${page.values.contact}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <th colspan="3" class="question">What ethno-cultural group
                                            do you most identify with:
                                        </th>
                                        <td><input type="text" name="ethnoCulturalGr"
                                                   value="<carlos:encode value="${page.values.ethnoCulturalGr}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="740px" height="550px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.intakeInfo.sectionB"/></th>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question">What type of accommodations
                                            do you live in?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="accommodationHouse"
                                                ${page.checked('accommodationHouse')} /></td>
                                        <td width="45%">House</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="accommodationApt"
                                                ${page.checked('accommodationApt')} /></td>
                                        <td width="45%">Apartment</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="accommodationSen"
                                                ${page.checked('accommodationSen')} /></td>
                                        <td width="45%">Senior's Home</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="accommodationNur"
                                                ${page.checked('accommodationNur')} /></td>
                                        <td width="45%">Nursing Home</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="accommodationLTC"
                                                ${page.checked('accommodationLTC')} /></td>
                                        <td width="45%">Long Term Care</td>
                                        <td width="5%"></td>
                                        <td width="45%"></td>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.maritalStatusQuestion"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="maritalStMarried"
                                                ${page.checked('maritalStMarried')} /></td>
                                        <td>Married (once)</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="maritalStWidowed"
                                                ${page.checked('maritalStWidowed')} /></td>
                                        <td>Widowed</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="maritalStLivingTogether"
                                                ${page.checked('maritalStLivingTogether')} /></td>
                                        <td width="45%">Living together/common-law</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="maritalStRemarried"
                                                ${page.checked('maritalStRemarried')} /></td>
                                        <td width="45%">Remarried (2 or more marriages)</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="maritalStSeparated"
                                                ${page.checked('maritalStSeparated')} /></td>
                                        <td width="45%">Seperated</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="maritalStNeverMarried"
                                                ${page.checked('maritalStNeverMarried')} /></td>
                                        <td width="45%">Never married</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="maritalStDivorced"
                                                ${page.checked('maritalStDivorced')} /></td>
                                        <td width="45%">Divorced/Annulled</td>
                                        <td></td>
                                        <td></td>
                                    </tr>
                                    <tr>
                                        <th colspan="2" class="question"><fmt:message key="form.intakeInfo.householdCountQuestion"/>
                                        </th>
                                        <td colspan="2"><input type="text" name="nbpplInHousehold"
                                                               style="background-color: #FFFFFF"
                                                               value="<carlos:encode value="${page.values.nbpplInHousehold}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.caregiverQuestion"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="helpY"
                                                ${page.checked('helpY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="helpNoNeed"
                                                ${page.checked('helpNoNeed')} /></td>
                                        <td>I do not need help</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="helpN"
                                                ${page.checked('helpN')} /></td>
                                        <td width="45%">No</td>
                                        <td width="5%" align="right"></td>
                                        <td width="45%"></td>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.caregiverRelationshipQuestion"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="helpRelationshipSpouse"
                                                ${page.checked('helpRelationshipSpouse')} /></td>
                                        <td>Spouse</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="helpRelationshipChildren"
                                                ${page.checked('helpRelationshipChildren')} /></td>
                                        <td>Children</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="helpRelationshipSibling"
                                                ${page.checked('helpRelationshipSibling')} /></td>
                                        <td>Sibling</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="helpRelationshipGChildren"
                                                ${page.checked('helpRelationshipGChildren')} /></td>
                                        <td>Grandchildren/Extened Family</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="helpRelationshipFriend"
                                                ${page.checked('helpRelationshipFriend')} /></td>
                                        <td>Friend</td>
                                        <td width="5%" align="right"></td>
                                        <td></td>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.otherSupportQuestion"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="otherSupportFriends"
                                                ${page.checked('otherSupportFriends')} /></td>
                                        <td>Friends</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="otherSupportChildren"
                                                ${page.checked('otherSupportChildren')} /></td>
                                        <td>Children</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="otherSupportSiblings"
                                                ${page.checked('otherSupportSiblings')} /></td>
                                        <td>Siblings</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="otherSupportGChildren"
                                                ${page.checked('otherSupportGChildren')} /></td>
                                        <td>Grandchildren/Extened Family</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="otherSupportNeighbour"
                                                ${page.checked('otherSupportNeighbour')} /></td>
                                        <td>Neighbour</td>
                                        <td width="5%" align="right"></td>
                                        <td></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehab-part-a.next">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="660px" id="page2">
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="740px" height="630px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td valign="top">
                                            <table border="0" cellspacing="0" cellpadding="0" width="100%">
                                                <tr class="title">
                                                    <th colspan="4">C. Education</th>
                                                </tr>
                                                <tr>
                                                    <th colspan="4" class="question">What is the highest grade
                                                        <font style="text-decoration: underline">or</font> level of
                                                        education you ever completed?
                                                    </th>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduNoSchool"
                                                            ${page.checked('eduNoSchool')} /></td>
                                                    <td width="25%">No School</td>
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduSomeCommunity"
                                                            ${page.checked('eduSomeCommunity')} /></td>
                                                    <td width="65%">Some community or technical college,
                                                        nurses' training
                                                    </td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduSomeElementary"
                                                            ${page.checked('eduSomeElementary')} /></td>
                                                    <td width="25%">Some elementary</td>
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduCompletedCommunity"
                                                            ${page.checked('eduCompletedCommunity')} />
                                                    </td>
                                                    <td width="65%">Completed community or technical college,
                                                        nurses' training
                                                    </td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduCompletedElementary"
                                                            ${page.checked('eduCompletedElementary')} />
                                                    </td>
                                                    <td width="25%">Completed elementary</td>
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduSomeUni"
                                                            ${page.checked('eduSomeUni')} /></td>
                                                    <td width="65%">Some university or teacher's college</td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduSomeSec"
                                                            ${page.checked('eduSomeSec')} /></td>
                                                    <td width="25%">Some secondary</td>
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduCompletedUni"
                                                            ${page.checked('eduCompletedUni')} /></td>
                                                    <td width="65%">Completed university or teacher's college</td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="eduCompletedSec"
                                                            ${page.checked('eduCompletedSec')} /></td>
                                                    <td width="25%">Completed secondary</td>
                                                    <td width="5%" align="right"></td>
                                                    <td width="65%"></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td valign="top">
                                            <table border="0" cellspacing="0" cellpadding="0" width="100%">
                                                <tr class="title">
                                                    <th colspan="4"><fmt:message key="form.intakeInfo.sectionD"/></th>
                                                </tr>
                                                <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.incomeQuestion"/> <br>
                                            <fmt:message key="form.intakeInfo.incomeNote"/>
                                        </th>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="incomeBelow10"
                                                            ${page.checked('incomeBelow10')} /></td>
                                                    <td width="45%">Below $10,000</td>
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="income40To50"
                                                            ${page.checked('income40To50')} /></td>
                                                    <td width="45%">$40,000 - $50,000</td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="income10To20"
                                                            ${page.checked('income10To20')} /></td>
                                                    <td width="45%">$10,000 - $20,000</td>
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="incomeOver50"
                                                            ${page.checked('incomeOver50')} /></td>
                                                    <td width="45%">Over $50,000</td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="income20To30"
                                                            ${page.checked('income20To30')} /></td>
                                                    <td width="45%">$20,000 - $30,000</td>
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="incomeDoNotKnow"
                                                            ${page.checked('incomeDoNotKnow')} /></td>
                                                    <td width="45%"><fmt:message key="global.dontKnow"/></td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="income30To40"
                                                            ${page.checked('income30To40')} /></td>
                                                    <td width="45%">$30,000 - $40,000</td>
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="incomeRefusedToAns"
                                                            ${page.checked('incomeRefusedToAns')} /></td>
                                                    <td width="45%"><fmt:message key="form.intakeInfo.refusedToAnswer"/></td>
                                                </tr>
                                                <tr>
                                                    <th colspan="4" class="question"><fmt:message key="form.intakeInfo.financialSituationQuestion"/>
                                                    </th>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="financialDifficult"
                                                            ${page.checked('financialDifficult')} /></td>
                                                    <td colspan="3"><fmt:message key="form.intakeInfo.financialDifficulty"/></td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="financialEnough"
                                                            ${page.checked('financialEnough')} /></td>
                                                    <td colspan="3"><fmt:message key="form.intakeInfo.financialEnough"/></td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td width="5%" align="right"><input type="checkbox"
                                                                                        class="checkbox"
                                                                                        name="financialComfortable"
                                                            ${page.checked('financialComfortable')} /></td>
                                                    <td colspan="3"><fmt:message key="form.intakeInfo.financialComfortable"/></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td valign="top">
                                            <table border="0" cellspacing="0" cellpadding="0" width="100%">
                                                <tr class="title">
                                                    <th colspan="3"><fmt:message key="form.intakeInfo.sectionE"/></th>
                                                </tr>
                                                <tr>
                                                    <th colspan="3" class="question"><fmt:message key="form.intakeInfo.activitiesQuestion"/>
                                                    </th>
                                                </tr>
                                                <tr>
                                                    <th colspan="3" class="question"><fmt:message key="form.intakeInfo.hoursQuestion"/>
                                                    </th>
                                                </tr>
                                                <tr class="subTitle">
                                                    <td width="30%">Activity</td>
                                                    <td width="30%">Hours/week</td>
                                                    <td width="40%"></td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td>Paid work</td>
                                                    <td align="center"><input type="text" name="ActPaidWk"
                                                                              value="<carlos:encode value="${page.values.ActPaidWk}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td width="40%"></td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td>Unpaid work</td>
                                                    <td align="center"><input type="text" name="ActUnpaidWk"
                                                                              value="<carlos:encode value="${page.values.ActUnpaidWk}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td width="40%"></td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td>Volunteering</td>
                                                    <td align="center"><input type="text"
                                                                              name="ActVolunteering"
                                                                              value="<carlos:encode value="${page.values.ActVolunteering}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td width="40%"></td>
                                                </tr>
                                                <tr bgcolor="white">
                                                    <td>Caregiving</td>
                                                    <td align="center"><input type="text" name="ActCaregiving"
                                                                              value="<carlos:encode value="${page.values.ActCaregiving}" context="htmlAttribute"/>"/>
                                                    </td>
                                                    <td width="40%"></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="rehab-part-a.previous"><fmt:message key="global.previousPage"/></button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehab-part-a.next"><fmt:message key="global.nextPage"/></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="660px" id="page3">
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="740px" height="630px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.intakeInfo.sectionF"/></th>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.healthProblemsQuestion"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4"><input type="text" name="anyHealthPb"
                                                               size="100"
                                                               value="<carlos:encode value="${page.values.anyHealthPb}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.smokeQuestion"/></th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="smkY"
                                                ${page.checked('smkY')} /><br>
                                            <input type="checkbox" class="checkbox" name="smkN"
                                                    ${page.checked('smkN')} /></td>
                                        <td width="15%"><fmt:message key="global.yes"/><br>
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td colspan="2">
                                            <table>
                                                <tr>
                                                    <td><fmt:message key="form.intakeInfo.cigarettesPerDay"/></td>
                                                    <td><input type="text" name="nbCigarettes"
                                                               value="<carlos:encode value="${page.values.nbCigarettes}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.intakeInfo.smokedHowLong"/></td>
                                                    <td><input type="text" name="howLongSmk"
                                                               value="<carlos:encode value="${page.values.howLongSmk}" context="htmlAttribute"/>"/></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.everSmokedQuestion"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="didSmkY"
                                                ${page.checked('didSmkY')} /><br>
                                            <input type="checkbox" class="checkbox" name="didSmkN"
                                                    ${page.checked('didSmkN')} /></td>
                                        <td width="15%"><fmt:message key="global.yes"/><br>
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td colspan="2">
                                            <table>
                                                <tr>
                                                    <td><fmt:message key="form.intakeInfo.cigarettesPerDay"/></td>
                                                    <td><input type="text" name="didNbCigarettes"
                                                               value="<carlos:encode value="${page.values.didNbCigarettes}" context="htmlAttribute"/>"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><fmt:message key="form.intakeInfo.smokedHowLong"/></td>
                                                    <td><input type="text" name="didHowLongSmk"
                                                               value="<carlos:encode value="${page.values.didHowLongSmk}" context="htmlAttribute"/>"/></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.past6MonthsQuestion"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="alcoholY"
                                                ${page.checked('alcoholY')} /></td>
                                        <td><fmt:message key="global.yes"/></td>
                                        <td></td>
                                        <td></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="alcoholN"
                                                ${page.checked('alcoholN')} /></td>
                                        <td><fmt:message key="global.no"/></td>
                                        <td></td>
                                        <td></td>
                                    </tr>
                                    <tr>
                                        <th colspan="4" class="question"><fmt:message key="form.intakeInfo.more12DrinksQuestion"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="more12DrinksY"
                                                ${page.checked('more12DrinksY')} /></td>
                                        <td><fmt:message key="global.yes"/></td>
                                        <td></td>
                                        <td></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="more12DrinksN"
                                                ${page.checked('more12DrinksN')} /></td>
                                        <td><fmt:message key="global.no"/></td>
                                        <td></td>
                                        <td></td>
                                    </tr>
                                    <tr class="title">
                                        <th valign="top" colspan="8"><fmt:message key="form.intakeInfo.sectionG"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" colspan="8"><font
                                                style='text-decoration: italic'><fmt:message key="form.intakeInfo.diagnosisIntro"/></font></th>
                                    </tr>

                                    <tr>
                                        <th>1.</th>
                                        <th colspan="7" class="question"><fmt:message key="form.intakeInfo.diagnosis1"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="heartAttackY"
                                                ${page.checked('heartAttackY')} /></td>
                                        <td><fmt:message key="global.yes"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="heartAttackRefused"
                                                ${page.checked('heartAttackRefused')} /></td>
                                        <td><fmt:message key="global.refused"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="heartAttackN"
                                                ${page.checked('heartAttackN')} /></td>
                                        <td><fmt:message key="global.no"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="heartAttackDoNotKnow"
                                                ${page.checked('heartAttackDoNotKnow')} /></td>
                                        <td><fmt:message key="global.dontKnow"/></td>
                                    </tr>
                                    <tr>
                                        <th>2.</th>
                                        <th colspan="7" class="question"><fmt:message key="form.intakeInfo.diagnosis2"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="anginaY"
                                                ${page.checked('anginaY')} /></td>
                                        <td><fmt:message key="global.yes"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="anginaRefused"
                                                ${page.checked('anginaRefused')} /></td>
                                        <td><fmt:message key="global.refused"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="anginaN"
                                                ${page.checked('anginaN')} /></td>
                                        <td><fmt:message key="global.no"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="anginaDoNotKnow"
                                                ${page.checked('anginaDoNotKnow')} /></td>
                                        <td><fmt:message key="global.dontKnow"/></td>
                                    </tr>
                                    <tr>
                                        <th>3.</th>
                                        <th colspan="7" class="question"><fmt:message key="form.intakeInfo.diagnosis3"/>
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="heartFailureY"
                                                ${page.checked('heartFailureY')} /></td>
                                        <td><fmt:message key="global.yes"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="heartFailureRefused"
                                                ${page.checked('heartFailureRefused')} /></td>
                                        <td><fmt:message key="global.refused"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="heartFailureN"
                                                ${page.checked('heartFailureN')} /></td>
                                        <td><fmt:message key="global.no"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="heartFailureDoNotKnow"
                                                ${page.checked('heartFailureDoNotKnow')} /></td>
                                        <td><fmt:message key="global.dontKnow"/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="rehab-part-a.previous"><fmt:message key="global.previousPage"/></button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehab-part-a.next"><fmt:message key="global.nextPage"/></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="660px" id="page4">
                        <tr>
                            <td valign="top" colspan='2'>
                                <table width="740px" height="630px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th valign="top" colspan="8"><fmt:message key="form.intakeInfo.sectionG"/> (<fmt:message key="form.intakeInfo.continueLabel"/>...)</th>
                                    </tr>
                                    <tr>
                                        <th>4.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) high blood pressure?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="highBPY"
                                                ${page.checked('highBPY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="highBPRefused"
                                                ${page.checked('highBPRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="highBPN"
                                                ${page.checked('highBPN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="highBPDoNotKnow"
                                                ${page.checked('highBPDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>5.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) any other heart disease?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="otherHeartDiseaseY"
                                                ${page.checked('otherHeartDiseaseY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="otherHeartDiseaseRefused"
                                                ${page.checked('otherHeartDiseaseRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="otherHeartDiseaseN"
                                                ${page.checked('otherHeartDiseaseN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="otherHeartDiseaseDoNotKnow"
                                                ${page.checked('otherHeartDiseaseDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>6.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) diabetes?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="diabetesY"
                                                ${page.checked('diabetesY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="diabetesRefused"
                                                ${page.checked('diabetesRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="diabetesN"
                                                ${page.checked('diabetesN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="diabetesDoNotKnow"
                                                ${page.checked('diabetesDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>7.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) arthritis?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="arthritisY"
                                                ${page.checked('arthritisY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="arthritisRefused"
                                                ${page.checked('arthritisRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="arthritisN"
                                                ${page.checked('arthritisN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="arthritisDoNotKnow"
                                                ${page.checked('arthritisDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>8.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) a stroke?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="strokeY"
                                                ${page.checked('strokeY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="strokeRefused"
                                                ${page.checked('strokeRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="strokeN"
                                                ${page.checked('strokeN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="strokeDoNotKnow"
                                                ${page.checked('strokeDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>9.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) cancer?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="cancerY"
                                                ${page.checked('cancerY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="cancerRefused"
                                                ${page.checked('cancerRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="cancerN"
                                                ${page.checked('cancerN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="cancerDoNotKnow"
                                                ${page.checked('cancerDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>10.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) a broken or fractured hip?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="brokenHipY"
                                                ${page.checked('brokenHipY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="brokenHipRefused"
                                                ${page.checked('brokenHipRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="brokenHipN"
                                                ${page.checked('brokenHipN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="brokenHipDoNotKnow"
                                                ${page.checked('brokenHipDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>11.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) Parkinson's disease?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="parkinsonY"
                                                ${page.checked('parkinsonY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="parkinsonRefused"
                                                ${page.checked('parkinsonRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="parkinsonN"
                                                ${page.checked('parkinsonN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="parkinsonDoNotKnow"
                                                ${page.checked('parkinsonDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th valign="top">12.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) lung disease, such as emphysema or chronic
                                            bronchitis?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="lungDiseaseY"
                                                ${page.checked('lungDiseaseY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="lungDiseaseRefused"
                                                ${page.checked('lungDiseaseRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="lungDiseaseN"
                                                ${page.checked('lungDiseaseN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="lungDiseaseDoNotKnow"
                                                ${page.checked('lungDiseaseDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="rehab-part-a.previous"><fmt:message key="global.previousPage"/></button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehab-part-a.next"><fmt:message key="global.nextPage"/></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="660px" id="page5">
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="740px" height="630px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="8">G. Diagnosis (continue...)</th>
                                    </tr>
                                    <tr>
                                        <th>13.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) hearing problems?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="hearingPbY"
                                                ${page.checked('hearingPbY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="hearingPbRefused"
                                                ${page.checked('hearingPbRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="hearingPbN"
                                                ${page.checked('hearingPbN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="hearingPbDoNotKnow"
                                                ${page.checked('hearingPbDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>14.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) vision problems?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="visionPbY"
                                                ${page.checked('visionPbY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="visionPbRefused"
                                                ${page.checked('visionPbRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="visionPbN"
                                                ${page.checked('visionPbN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="visionPbDoNotKnow"
                                                ${page.checked('visionPbDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th>15.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) osteoporosis?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="osteoporosisY"
                                                ${page.checked('osteoporosisY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="osteoporosisRefused"
                                                ${page.checked('osteoporosisRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="osteoporosisN"
                                                ${page.checked('osteoporosisN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="osteoporosisDoNotKnow"
                                                ${page.checked('osteoporosisDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th valign="top">16.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) fibromyalgia?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="fibromyalgiaY"
                                                ${page.checked('fibromyalgiaY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="fibromyalgiaRefused"
                                                ${page.checked('fibromyalgiaRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="fibromyalgiaN"
                                                ${page.checked('fibromyalgiaN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="fibromyalgiaDoNotKnow"
                                                ${page.checked('fibromyalgiaDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th valign="top">17.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) multiplesclerosis?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="multiplesclerosisY"
                                                ${page.checked('multiplesclerosisY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="multiplesclerosisRefused"
                                                ${page.checked('multiplesclerosisRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="multiplesclerosisN"
                                                ${page.checked('multiplesclerosisN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox"
                                                                            name="multiplesclerosisDoNotKnow"
                                                ${page.checked('multiplesclerosisDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th valign="top">18.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) asthma?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="asthmaY"
                                                ${page.checked('asthmaY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="asthmaRefused"
                                                ${page.checked('asthmaRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="asthmaN"
                                                ${page.checked('asthmaN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="asthmaDoNotKnow"
                                                ${page.checked('asthmaDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th valign="top">19.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) back problem?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="backpainY"
                                                ${page.checked('backpainY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="backpainRefused"
                                                ${page.checked('backpainRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="backpainN"
                                                ${page.checked('backpainN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="backpainDoNotKnow"
                                                ${page.checked('backpainDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr>
                                        <th valign="top">20.</th>
                                        <th colspan="7" class="question">(Has a doctor ever told you
                                            that you had...) problems with your weight?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="weightY"
                                                ${page.checked('weightY')} /></td>
                                        <td>Yes</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="weightRefused"
                                                ${page.checked('weightRefused')} /></td>
                                        <td>Refused</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="weightN"
                                                ${page.checked('weightN')} /></td>
                                        <td>No</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="weightDoNotKnow"
                                                ${page.checked('weightDoNotKnow')} /></td>
                                        <td>Don't Know</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td>Weight: <input type="text" size="10" name="weight"
                                                           value="<carlos:encode value="${page.values.weight}" context="htmlAttribute"/>"/> Kg
                                        </td>
                                        <td width="5%" align="right"></td>
                                        <td>Height: <input type="text" size="10" name="height"
                                                           value="<carlos:encode value="${page.values.height}" context="htmlAttribute"/>"/> meter
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="rehab-part-a.previous"><<
                                Previous Page</button></td>
                            <td>&nbsp;</td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table class="Head hidePrint">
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
                            <td align="right">Study ID: <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
                                <input type="hidden" name="studyID"
                                       value="<carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="htmlAttribute"/>"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
