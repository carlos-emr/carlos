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
        <title>Self Management Behaviors</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/form/formScripts.js" defer="defer"/>
        <carlos:script src="/js/form/carlosRehabPartB.js" defer="defer"/>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="rehabPartB.form" data-rehab-form="selfManagement">
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="SelfManagement"/>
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
                            <th class="subject">Self-Management Behaviors</th>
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
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="5">Exercise</th>
                                    </tr>
                                    <tr>
                                        <td colspan="5"><font style="font-weight: bold">During
                                            the past week</font> (even if it was <font
                                                style="font-weight: bold">not</font>
                                            a typical week), how much <font style="font-weight: bold">total</font>
                                            time (for the <font style="font-weight: bold"> entire week</font>)
                                            did you spend on each of the following? (Please enter score in
                                            the box for <font style="font-weight: bold">each</font>
                                            question).
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="5">&nbsp;</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td width="20%" class="scoreLight">None</td>
                                        <td width="20%" class="scoreLight">Less than 30 <br>
                                            minutes/week
                                        </td>
                                        <td width="20%" class="scoreLight">30-60 minutes/week</td>
                                        <td width="20%" class="scoreLight">1-3 hours/week</td>
                                        <td width="20%" class="scoreLight">More than 3 hours/week</td>
                                    </tr>
                                    <tr class="scoreHeavy">
                                        <td width="20%" class="scoreHeavy">0</td>
                                        <td width="20%" class="scoreHeavy">1</td>
                                        <td width="20%" class="scoreHeavy">2</td>
                                        <td width="20%" class="scoreHeavy">3</td>
                                        <td width="20%" class="scoreHeavy">4</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="5" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4">1. Stretching or strengthening exercises
                                            (ranges of motion, using weights, etc.)
                                        </td>
                                        <td align="center"><input type="text" name="ex1" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="ex1"
                                                                  value="<carlos:encode value="${page.values.ex1}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4">2. Walk for exercise</td>
                                        <td align="center"><input type="text" name="ex2" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="ex2"
                                                                  value="<carlos:encode value="${page.values.ex2}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4">3. Swimming or aquatic exercise</td>
                                        <td align="center"><input type="text" name="ex3" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="ex2"
                                                                  value="<carlos:encode value="${page.values.ex3}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4">4. Bicycling (including stationary exercise
                                            bike)
                                        </td>
                                        <td align="center"><input type="text" name="ex4" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="ex2"
                                                                  value="<carlos:encode value="${page.values.ex4}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4">5. Other aerobic exercise equipment
                                            (stairmaster, rowing or skiing machine)
                                        </td>
                                        <td align="center"><input type="text" name="ex5" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="ex2"
                                                                  value="<carlos:encode value="${page.values.ex5}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="2">6. Other aerobic exercise - specify:</td>
                                        <td colspan="2" align="center"><input type="text"
                                                                              name="ex6Spec" size="45" maxLength="255"
                                                                              value="<carlos:encode value="${page.values.ex6Spec}" context="htmlAttribute"/>"/>
                                        </td>
                                        <td align="center"><input type="text" name="ex6" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="ex2"
                                                                  value="<carlos:encode value="${page.values.ex6}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="5">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="5" class="score">Scoring: Each category is
                                            converted to the following number of minutes spent:
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="5">&nbsp;</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td width="20%" class="scoreLight">None</td>
                                        <td width="20%" class="scoreLight">Less than 30 <br>
                                            minutes/week
                                        </td>
                                        <td width="20%" class="scoreLight">30-60 minutes/week</td>
                                        <td width="20%" class="scoreLight">1-3 hours/week</td>
                                        <td width="20%" class="scoreLight">More than 3 hours/week</td>
                                    </tr>
                                    <tr class="scoreHeavy">
                                        <td width="20%" class="scoreHeavy">0</td>
                                        <td width="20%" class="scoreHeavy">15</td>
                                        <td width="20%" class="scoreHeavy">45</td>
                                        <td width="20%" class="scoreHeavy">120</td>
                                        <td width="20%" class="scoreHeavy">180</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="5" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4">Time spent in stretching or strengthening
                                            exercise is the value for Item 1.
                                        </td>
                                        <td align="center"><input type="text" name="exTime1"
                                                                  size="5" maxLength="3" readonly="readonly"
                                                                  value="<carlos:encode value="${page.values.exTime1}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="4">Time spent in aerobic exercise is the sum of
                                            the values for Items 2 through 6.
                                        </td>
                                        <td align="center"><input type="text" name="exTime2To6"
                                                                  size="5" maxLength="3" readonly="readonly"
                                                                  value="<carlos:encode value="${page.values.exTime2To6}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">
                                            <table height="50">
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
                            <td align="right"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page2" data-validate="true">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page2">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="6">Cognitive Symptom Management</th>
                                    </tr>
                                    <tr>
                                        <td colspan="6">When you are feeling down in the dumps,
                                            feeling pain, or having other unpleasant symptoms, how often do
                                            you... (please enter score in box for <font
                                                    style="font-weight: bold">each</font> question).
                                        </td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td width="13%" class="scoreLight">Never</td>
                                        <td width="13%" class="scoreLight">Almost never</td>
                                        <td width="13%" class="scoreLight">Sometimes</td>
                                        <td width="13%" class="scoreLight">Fairly often</td>
                                        <td width="13%" class="scoreLight">Very often</td>
                                        <td width="13%" class="scoreLight">Always</td>
                                    </tr>
                                    <tr class="scoreHeavy">
                                        <td width="13%" class="scoreHeavy">0</td>
                                        <td width="13%" class="scoreHeavy">1</td>
                                        <td width="13%" class="scoreHeavy">2</td>
                                        <td width="13%" class="scoreHeavy">3</td>
                                        <td width="13%" class="scoreHeavy">4</td>
                                        <td width="13%" class="scoreHeavy">5</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="6" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">1. Try to feel distant from the discomfort
                                            and pretend that it is not part of your body?
                                        </td>
                                        <td align="center"><input type="text" name="cog1" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="cog"
                                                                  value="<carlos:encode value="${page.values.cog1}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">2. Don't think of it as discomfort but as
                                            some other sensation, like a warm, numb feeling?
                                        </td>
                                        <td align="center"><input type="text" name="cog2" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="cog"
                                                                  value="<carlos:encode value="${page.values.cog2}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">3. Play mental games or sing songs to keep
                                            your mind off the discomfort?
                                        </td>
                                        <td align="center"><input type="text" name="cog3" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="cog"
                                                                  value="<carlos:encode value="${page.values.cog3}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">4. Practice progressive muscle relaxation?</td>
                                        <td align="center"><input type="text" name="cog4" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="cog"
                                                                  value="<carlos:encode value="${page.values.cog4}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">5. Practice visualization or guided imagery,
                                            such as picturing yourself somewhere else?
                                        </td>
                                        <td align="center"><input type="text" name="cog5" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="cog"
                                                                  value="<carlos:encode value="${page.values.cog5}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">6. Talk to yourself in positive ways?</td>
                                        <td align="center"><input type="text" name="cog6" size="5"
                                                                  maxLength="1" data-on-change="rehabPartB.score" data-score="cog"
                                                                  value="<carlos:encode value="${page.values.cog6}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="score">Scoring: The score is the mean
                                            of the six items. If more than two items are missing answers, set
                                            the value of the score for this scale to missing. Scores range
                                            from 0 to 5, with a higher score indicating more practice these
                                            techniques.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6">Score: <input type="text" name="cogScore"
                                                                      readonly="readonly"
                                                                      value="<carlos:encode value="${page.values.cogScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6">
                                            <table height="150">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page1"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page3" data-validate="true">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page3">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="2">Mental Stress Management/Relaxation</th>
                                    </tr>
                                    <tr>
                                        <td colspan="2">In the past week (even if it was <font
                                                style="font-weight: bold">not</font> a typical week), how many <font
                                                style="font-weight: bold">times</font> did you do mental stress
                                            management or relaxation technique?
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="35%"></td>
                                        <td width="65%"><input type="text" name="mentalStressTimes"
                                                               data-on-change="rehabPartB.score" data-score="mentalStress" size="5"
                                                               value="<carlos:encode value="${page.values.mentalStressTimes}" context="htmlAttribute"/>"/>
                                            times
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Describe what you do to relax:</td>
                                        <td><input type="text" name="mentalStressToRelax" size="60"
                                                   value="<carlos:encode value="${page.values.mentalStressToRelax}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="score">Scoring: Single item only. If
                                            technique described is not a cognitive stress management
                                            technique, code as "0". Examples of cognitive techniques include
                                            progressive muscle relaxation, imagery, prayer and meditation.
                                            Activities such as reading, listening to music, napping and deep
                                            breathing are not considered cognitive strategies and should
                                            receive a score of "0". The number of times is then categorized
                                            into an ordinal scale with the following categories:
                                        </td>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td class="score">1 = None</td>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td class="score">2 = 1 - 7 times/week</td>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td class="score">3 = 8 or more times/week</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="score">This item can also be left as
                                            a continuous measure: that is, the actual times per week coded.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>Score: <input type="text" name="mentalStressScore"
                                                          value="<carlos:encode value="${page.values.mentalStressScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">
                                            <table height="280">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page2"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page4" data-validate="true">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page4">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="3">Use of community Services for Tangible Help</th>
                                    </tr>
                                    <tr>
                                        <td colspan="3">In the <font style="font-weight: bold">past
                                            9 months</font>, have you gotten help from resources other than friends
                                            or family for the following services? (Please check Yes or No for
                                            each category).
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td width="40%" class="scoreLight">&nbsp;</td>
                                        <td width="30%" class="scoreLight">No</td>
                                        <td width="30%" class="scoreLight">Yes</td>
                                    </tr>
                                    <tr>
                                        <td colspan="3" class="scoreHeavy">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Housecleaning</td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpHouseN"
                                                ${page.checked('tangibleHelpHouseN')} /></td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpHouseY"
                                                ${page.checked('tangibleHelpHouseY')} /></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Yard work</td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpYardN"
                                                ${page.checked('tangibleHelpYardN')} /></td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpYardY"
                                                ${page.checked('tangibleHelpYardY')} /></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Home maintenance/repairs</td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpHomeN"
                                                ${page.checked('tangibleHelpHomeN')} /></td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpHomeY"
                                                ${page.checked('tangibleHelpHomeY')} /></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Meals</td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpMealN"
                                                ${page.checked('tangibleHelpMealN')} /></td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpMealY"
                                                ${page.checked('tangibleHelpMealY')} /></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Personal hygiene</td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpHygieneN"
                                                ${page.checked('tangibleHelpHygieneN')} /></td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpHygieneY"
                                                ${page.checked('tangibleHelpHygieneY')} /></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Errands</td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpErrandsN"
                                                ${page.checked('tangibleHelpErrandsN')} /></td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpErrandsY"
                                                ${page.checked('tangibleHelpErrandsY')} /></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Transportation</td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpTransportN"
                                                ${page.checked('tangibleHelpTransportN')} /></td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-change="rehabPartB.score" data-score="tangible"
                                                                  name="tangibleHelpTransportY"
                                                ${page.checked('tangibleHelpTransportY')} /></td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="3" class="score">Scoring: The score is the
                                            count of resources circled "Yes", with a possible range of 0 to
                                            7.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>Score: <input type="text" name="tangibleHelpScore"
                                                          readonly="readonly"
                                                          value="<carlos:encode value="${page.values.tangibleHelpScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">&nbsp;</td>
                                    </tr>
                                    <tr class="title">
                                        <th colspan="3">Use of community Services for Emotional
                                            Support
                                        </th>
                                    </tr>
                                    <tr>
                                        <td colspan="3">In the <font style="font-weight: bold">past
                                            9 months</font>, have you gotten help from resources other than friends
                                            or family for the following services? (Please check Yes or No for
                                            each category).
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td width="40%" class="scoreLight">&nbsp;</td>
                                        <td width="30%" class="scoreLight">No</td>
                                        <td width="30%" class="scoreLight">Yes</td>
                                    </tr>
                                    <tr>
                                        <td colspan="3" class="scoreHeavy">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td>Emotional support or counselling</td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-click="rehabPartB.score" data-score="emotion"
                                                                  name="emotionalSupportN"
                                                ${page.checked('emotionalSupportN')} /></td>
                                        <td align="center"><input type="checkbox" class="checkbox"
                                                                  data-on-click="rehabPartB.score" data-score="emotion"
                                                                  name="emotionalSupportY"
                                                ${page.checked('emotionalSupportY')} /></td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="3" class="score">Scoring: This is a single
                                            dischotomous item.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">Score: <input type="text"
                                                                      name="emotionalSupportScore" readonly="readonly"
                                                                      value="<carlos:encode value="${page.values.emotionalSupportScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">
                                            <table height="50">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page3"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page5" data-validate="true">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page5">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4">Use of community Education Services/Support
                                            Groups for Health Problems
                                        </th>
                                    </tr>
                                    <tr>
                                        <td colspan="4"><font style="font-weight: bold">Outside
                                            of this study</font>, have you attended any classes, lectures, or
                                            support groups about your health problem in the <font
                                                    style="font-weight: bold">past 9 month</font>?
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%">&nbsp;</td>
                                        <td width="15%"><input type="checkbox" class="checkbox"
                                                               data-on-change="rehabPartB.score" data-score="healthEd"
                                                               name="healthEducationN"
                                                ${page.checked('healthEducationN')} /> No
                                        </td>
                                        <td width="15%"><input type="checkbox" class="checkbox"
                                                               data-on-change="rehabPartB.score" data-score="healthEd"
                                                               name="healthEducationY"
                                                ${page.checked('healthEducationY')} /> Yes
                                        </td>
                                        <td width="65%">If Yes, how many <font
                                                style="font-weight: bold">total</font> hours did attend in the <font
                                                style="font-weight: bold">last 9 months</font>? <input
                                                type="text" name="healthEducationHours"
                                                data-on-change="rehabPartB.score" data-score="healthEd" size="10"
                                                value="<carlos:encode value="${page.values.healthEducationHours}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="4" class="score">Scoring: The score is the
                                            hours attened that can then be categorized into an ordinal score
                                            with the following categories:
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td colspan="2" class="score">1 = None</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td colspan="2" class="score">2 = 1 - 5 hours</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td colspan="2" class="score">3 = 6 - 10 hours</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td colspan="2" class="score">4 = 11 or more hours</td>
                                    </tr>
                                    <tr>
                                        <td colspan="4" class="score">This item may also be divided
                                            into two separate questions: one asking about attendance at
                                            classes or lectures and the other asking about attendance at
                                            support groups. The same categorical choices from above can be
                                            used.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">Score: <input type="text"
                                                                      name="healthEducationScore" readonly="readonly"
                                                                      value="<carlos:encode value="${page.values.healthEducationScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">&nbsp;</td>
                                    </tr>
                                    <tr class="title">
                                        <th colspan="4">Use of Organized Exercise Programs</th>
                                    </tr>
                                    <tr>
                                        <td colspan="4">In the <font style="font-weight: bold">past
                                            9 months</font>, have you attended any organized exercise programs (such
                                            as walking clubs, aerobic classes or water exercise programs)?.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%">&nbsp;</td>
                                        <td width="15%"><input type="checkbox" class="checkbox"
                                                               data-on-change="rehabPartB.score" data-score="exPrgm" name="exercisePrgmN"
                                                ${page.checked('exercisePrgmN')} /> No
                                        </td>
                                        <td width="15%"><input type="checkbox" class="checkbox"
                                                               data-on-change="rehabPartB.score" data-score="exPrgm" name="exercisePrgmY"
                                                ${page.checked('exercisePrgmY')} /> Yes
                                        </td>
                                        <td width="65%">If Yes, how many <font
                                                style="font-weight: bold">total</font> hours did attend in the <font
                                                style="font-weight: bold">last 9 months</font>? <input
                                                type="text" name="exercisePrgmHours"
                                                data-on-change="rehabPartB.score" data-score="exPrgm" size="10"
                                                value="<carlos:encode value="${page.values.exercisePrgmHours}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="4" class="score">Scoring: The score is the
                                            hours attened that can then be categorized into an ordinal score
                                            with the following categories:
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td colspan="2" class="score">1 = None</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td colspan="2" class="score">2 = 1 - 18 hours</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td colspan="2" class="score">3 = 19 - 47 hours</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td colspan="2" class="score">4 = 48 or more hours</td>
                                    </tr>
                                    <tr>
                                        <td colspan="4" class="score">This item may also be divided
                                            into two separate questions: one asking about attendance at
                                            classes or lectures and the other asking about attendance at
                                            support groups. The same categorical choices from above can be
                                            used.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">Score: <input type="text"
                                                                      name="exercisePrgmScore" readonly="readonly"
                                                                      value="<carlos:encode value="${page.values.exercisePrgmScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">
                                            <table height="50">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page4"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page6" data-validate="true">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page6">
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="6">Communication With Physician</th>
                                    </tr>
                                    <tr>
                                        <td colspan="6">When you visit your doctor, how often do you
                                            do the following? (Please enter score in box for <font
                                                    style="font-weight: bold">each</font> question).
                                        </td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td width="13%" class="scoreLight">Never</td>
                                        <td width="13%" class="scoreLight">Almost never</td>
                                        <td width="13%" class="scoreLight">Sometimes</td>
                                        <td width="13%" class="scoreLight">Fairly often</td>
                                        <td width="13%" class="scoreLight">Very often</td>
                                        <td width="13%" class="scoreLight">Always</td>
                                    </tr>
                                    <tr class="scoreHeavy">
                                        <td width="13%" class="scoreHeavy">0</td>
                                        <td width="13%" class="scoreHeavy">1</td>
                                        <td width="13%" class="scoreHeavy">2</td>
                                        <td width="13%" class="scoreHeavy">3</td>
                                        <td width="13%" class="scoreHeavy">4</td>
                                        <td width="13%" class="scoreHeavy">5</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="6" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">1. Prepare a list of questions for your
                                            doctor?
                                        </td>
                                        <td align="center"><input type="text" name="communicate1"
                                                                  data-on-change="rehabPartB.score" data-score="comm" size="5"
                                                                  value="<carlos:encode value="${page.values.communicate1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">2. Ask questions about the things you want
                                            to know and the things you don't understand about your treatment?
                                        </td>
                                        <td align="center"><input type="text" name="communicate2"
                                                                  data-on-change="rehabPartB.score" data-score="comm" size="5"
                                                                  value="<carlos:encode value="${page.values.communicate2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="5">3. Discuss any personal problems that may be
                                            related to your illness?
                                        </td>
                                        <td align="center"><input type="text" name="communicate3"
                                                                  data-on-change="rehabPartB.score" data-score="comm" size="5"
                                                                  value="<carlos:encode value="${page.values.communicate3}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="6" class="score">Scoring: The score is the mean
                                            of the three items. If more than one items is missing answers,
                                            set the value of the score for this scale to missing. Scores
                                            range from 0 to 5, with a higher score indicating better
                                            communication with the physician.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6">Score: <input type="text"
                                                                      name="communicateScore" readonly="readonly"
                                                                      value="<carlos:encode value="${page.values.communicateScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="6">
                                            <table height="250">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page5"><<
                                Previous Page</button></td>
                            <td>&nbsp;</td>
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
                                          data-on-click="rehabPartB.save"/> <input type="submit"
                                                                                          value="<fmt:message key='global.saveExit'/>"
                                                                                          data-on-click="rehabPartB.saveExit"/>
                                </c:if> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          data-on-click="rehabPartB.exit"/> <input type="button"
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
