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
        <title><fmt:message key="form.SelfEfficacy.title"/></title>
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
          data-start="rehabPartB.form" data-rehab-form="selfEfficacy">
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="SelfEfficacy"/>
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
                            <th class="subject"><fmt:message key="form.SelfEfficacy.heading"/></th>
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
                                        <th colspan="12"><fmt:message key="form.SelfEfficacy.section.selfManagementBehaviours"/></th>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Exercise Regularly</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Do gentle exercises for
                                                        muscle strength and flexibility three to four times per week
                                                        (range of motion, using weights, etc.)?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="ex1" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="exer" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.ex1}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">2.</td>
                                                    <td valign="top" width="95%">Do an aerobic exercise such
                                                        as walking, swimming or bicycling three to four times each
                                                        week?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="ex2" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="exer" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.ex2}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">3.</td>
                                                    <td valign="top" width="95%">Exercise without making your
                                                        symptoms worse?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="ex3" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="exer" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.ex3}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: Score is the mean
                                            of the three items. If more than one item is missing, set the
                                            value of the score for this scale to missing. Scores range from 1
                                            to 10, with a higher score indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text" name="exerScore"
                                                                       readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.exerScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Get Information About Disease</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Get Information about your
                                                        disease from community resources?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="disease1"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="disease"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.disease1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: This is a
                                            single-item scale; scores range from 1 to 10, with a higher score
                                            indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text"
                                                                       name="diseaseScore" readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.diseaseScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">
                                            <table height="2">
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
                                        <th colspan="12"><fmt:message key="form.SelfEfficacy.section.selfManagementBehaviours"/></th>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Obtain Help From Communit, Family and
                                            Friends
                                        </th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Get Family and friends to
                                                        help you with the things you need (such as household chores
                                                        like shopping, cooking or transport)?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="help1" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="help" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.help1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">2.</td>
                                                    <td valign="top" width="95%">Get emotional support from
                                                        friends and family (such as listening or talking over your
                                                        problems)?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="help2" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="help" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.help2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">3.</td>
                                                    <td valign="top" width="95%">Get emotional support from
                                                        resources other than friends and family, if needed?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="help3" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="help" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.help3}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">4.</td>
                                                    <td valign="top" width="95%">Get help with your daily
                                                        tasks (such as housecleaning, yard work, meals or personal
                                                        hygiene) from other resources other than friends and family, if
                                                        needed?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="help4" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="help" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.help4}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: Score is the mean
                                            of the four items. If more than one item is missing, set the
                                            value of the score for this scale to missing. Scores range from 1
                                            to 10, with a higher score indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text" name="helpScore"
                                                                       readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.helpScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">
                                            <table height="120">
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
                                        <th colspan="12"><fmt:message key="form.SelfEfficacy.section.selfManagementBehaviours"/></th>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Communicate with Physician</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Ask your doctor things about
                                                        your illness that concern you?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text"
                                                                  name="communicateWithPhy1" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="comm" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.communicateWithPhy1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">2.</td>
                                                    <td valign="top" width="95%">Discuss openly with your
                                                        doctor any personal problems that maybe related to your
                                                        illness?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text"
                                                                  name="communicateWithPhy2" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="comm" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.communicateWithPhy2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">3.</td>
                                                    <td valign="top" width="95%">Work out differences with
                                                        your doctor when they arise?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text"
                                                                  name="communicateWithPhy3" size="5"
                                                                  data-on-change="rehabPartB.score" data-score="comm" maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.communicateWithPhy3}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: Score is the mean
                                            of the three items. If more than one item is missing, set the
                                            value of the score for this scale to missing. Scores range from 1
                                            to 10, with a higher score indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text" name="commScore"
                                                                       readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.commScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">
                                            <table height="180">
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
                                        <th colspan="12"><fmt:message key="form.SelfEfficacy.section.manageDiseaseInGeneral"/></th>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE to Manage Disease in General</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Having an illness often means
                                                        doing different tasks and activities to manage your condition.
                                                        How confident are you that you can do all the things necessary
                                                        to manage your condition on a regular basis?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageDisease1"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDisease"
                                                                  maxLength="2" class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageDisease1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">2.</td>
                                                    <td valign="top" width="95%">Judge when the changes in you
                                                        illness mean you should visit a doctor?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageDisease2"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDisease"
                                                                  maxLength="2" class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageDisease2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">3.</td>
                                                    <td valign="top" width="95%">Do the different tasks and
                                                        activities needed to manage your health condition so as to
                                                        reduce your need to see a doctor?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageDisease3"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDisease"
                                                                  maxLength="2" class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageDisease3}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">4.</td>
                                                    <td valign="top" width="95%">Reduce the emotional distress
                                                        caused by your health condition so that it does not affect your
                                                        everyday life?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageDisease4"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDisease"
                                                                  maxLength="2" class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageDisease4}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">5.</td>
                                                    <td valign="top" width="95%">Do things other than just
                                                        taking medication to reduce how much your illness affects your
                                                        everyday life?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageDisease5"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDisease"
                                                                  maxLength="2" class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageDisease5}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: Score is the mean
                                            of the five items. If more than two item is missing, set the
                                            value of the score for this scale to missing. Scores range from 1
                                            to 10, with a higher score indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text"
                                                                       name="manDiseaseScore" readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.manDiseaseScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">
                                            <table height="80">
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
                                        <th colspan="12"><fmt:message key="form.SelfEfficacy.section.achieveOutcomes"/></th>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Do Chores</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Complete your household
                                                        chores, such as vacuuming and yard work, despite your health
                                                        problems?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="doChore1"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="chores"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.doChore1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">2.</td>
                                                    <td valign="top" width="95%">Get your errands done despite
                                                        your health problems?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="doChore2"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="chores"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.doChore2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">3.</td>
                                                    <td valign="top" width="95%">Get your shopping done
                                                        despite your health problems?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="doChore3"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="chores"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.doChore3}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: Score is the mean
                                            of the three items. If more than one item is missing, set the
                                            value of the score for this scale to missing. Scores range from 1
                                            to 10, with a higher score indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text"
                                                                       name="choresScore" readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.choresScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">
                                            <table height="180">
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
                                        <th colspan="12"><fmt:message key="form.SelfEfficacy.section.achieveOutcomes"/></th>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Social/Recreational Activities</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Continue to do your hobbies
                                                        and recreation?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="social1"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="social"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.social1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">2.</td>
                                                    <td valign="top" width="95%">Continue to do the things you
                                                        like to do with friends and family (such as social visits and
                                                        recreation)?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="social2"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="social"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.social2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: Score is the mean
                                            of the two items. If more than one item is missing, set the value
                                            of the score for this scale to missing. Scores range from 1 to
                                            10, with a higher score indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text"
                                                                       name="socialScore" readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.socialScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Manage Shortness of Breath</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Keep your shortness of breath
                                                        from interfering with what you want to do?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="shortBreath1"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="breath"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.shortBreath1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: This is a
                                            single-item scale; scores range from 1 to 10, with a higher score
                                            indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text"
                                                                       name="breathScore" readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.breathScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">
                                            <table height="20">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page5"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page7" data-validate="true">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page7">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="12"><fmt:message key="form.SelfEfficacy.section.achieveOutcomes"/></th>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Manage Symptoms</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Reduce your physical
                                                        discomfort or pain?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageSymptoms1"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manSym"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageSymptoms1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">2.</td>
                                                    <td valign="top" width="95%">Keep the fatigue casued by
                                                        your disease from interfering with the things you want to do?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageSymptoms2"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manSym"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageSymptoms2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">3.</td>
                                                    <td valign="top" width="95%">Keep the physical discomfort
                                                        or pain of your disease from interfering with the things you
                                                        want to do?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageSymptoms3"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manSym"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageSymptoms3}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">4.</td>
                                                    <td valign="top" width="95%">Keep any other symptoms or
                                                        health problems you have from interfering with the things you
                                                        want to do?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageSymptoms4"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manSym"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageSymptoms4}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">5.</td>
                                                    <td valign="top" width="95%">Control any symptoms or
                                                        health problems you have so that they don't interfere with the
                                                        things you want to do?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="manageSymptoms5"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manSym"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.manageSymptoms5}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: Score is the mean
                                            of the five items. If more than two item is missing, set the
                                            value of the score for this scale to missing. Scores range from 1
                                            to 10, with a higher score indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text"
                                                                       name="manSymScore" readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.manSymScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">
                                            <table height="80">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page6"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page8" data-validate="true">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page8">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="12"><fmt:message key="form.SelfEfficacy.section.achieveOutcomes"/></th>
                                    </tr>
                                    <tr class="subTitle">
                                        <th colspan="12">SE Control/Manage Depression</th>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">We would like to know <font
                                                style="font-weight: bold">how confident</font> you are in doing
                                            certain activities. For each of the following questions, please
                                            enter the number that corresponds to your confidence that you can
                                            do the tasks regularly at the present time.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">How confident are you that you can...</td>
                                    </tr>
                                    <tr>
                                        <td width="15%" class="scoreHeavy">Not at all confident</td>
                                        <td width="7%" class="scoreHeavy">1</td>
                                        <td width="7%" class="scoreHeavy">2</td>
                                        <td width="7%" class="scoreHeavy">3</td>
                                        <td width="7%" class="scoreHeavy">4</td>
                                        <td width="7%" class="scoreHeavy">5</td>
                                        <td width="7%" class="scoreHeavy">6</td>
                                        <td width="7%" class="scoreHeavy">7</td>
                                        <td width="7%" class="scoreHeavy">8</td>
                                        <td width="7%" class="scoreHeavy">9</td>
                                        <td width="7%" class="scoreHeavy">10</td>
                                        <td width="15%" class="scoreHeavy">Totally Confident</td>
                                    </tr>
                                    <tr class="scoreLight">
                                        <td colspan="12" class="scoreLight">&nbsp;</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">1.</td>
                                                    <td valign="top" width="95%">Keep from getting discouraged
                                                        when nothing you do seems to make any difference?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="controlDepress1"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDpr"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.controlDepress1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">2.</td>
                                                    <td valign="top" width="95%">Keep from feeling said or
                                                        down in the dumps?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="controlDepress2"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDpr"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.controlDepress2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">3.</td>
                                                    <td valign="top" width="95%">Keep yourself from feeling
                                                        lonely?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="controlDepress3"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDpr"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.controlDepress3}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">4.</td>
                                                    <td valign="top" width="95%">Do something to make yourself
                                                        feel better when you are feeling lonely?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="controlDepress4"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDpr"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.controlDepress4}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">5.</td>
                                                    <td valign="top" width="95%">Do something to make yourself
                                                        feel beeter when you are feeling discouraged?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="controlDepress5"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDpr"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.controlDepress5}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td colspan="11">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="5%">6.</td>
                                                    <td valign="top" width="95%">Do something to make yourself
                                                        feel beeter when you feel sad or down in the dumps?
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                        <td align="center"><input type="text" name="controlDepress6"
                                                                  size="5" data-on-change="rehabPartB.score" data-score="manDpr"
                                                                  maxLength="2"
                                                                  class="textbox"
                                                                  value="<carlos:encode value="${page.values.controlDepress6}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12" class="score">Scoring: Score is the mean
                                            of the six items. If more than two item is missing, set the value
                                            of the score for this scale to missing. Scores range from 1 to
                                            10, with a higher score indicating greater self-efficacy.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">Score: <input type="text"
                                                                       name="manDprScore" readonly="readonly"
                                                                       value="<carlos:encode value="${page.values.manDprScore}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="12">
                                            <table height="80">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page7"><<
                                Previous Page</button></td>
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
