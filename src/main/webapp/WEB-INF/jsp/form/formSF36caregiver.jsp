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
        <title>Caregiver: Health Status Questionnaire (SF36)</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <style>
            /* The heights of the tables are parts of the window. */
            html, body, form {
                height: 100%;
            }

            /* A row with nothing but a box is as high as the box. */
            .bigCheckbox, textarea {
                vertical-align: top;
            }
        </style>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/form/formScripts.js" defer="defer"/>
        <carlos:script src="/js/form/questionnaire.js" defer="defer"/>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="questionnaire" data-parts='[{"answers": [["Q1Ex","Q1G"],["Q2MuchBetter","Q2Same"]],"end": "Q2Cmt"},{"answers": [["Q3aYesLot","Q3aNo"],["Q3bYesLot","Q3bNo"],["Q3cYesLot","Q3cNo"],["Q3dYesLot","Q3dNo"],["Q3eYesLot","Q3eNo"],["Q3fYesLot","Q3fNo"],["Q3gYesLot","Q3gNo"],["Q3hYesLot","Q3hNo"],["Q3iYesLot","Q3iNo"],["Q3jYesLot","Q3jNo"]],"end": "Q3jCmt"},{"answers": [["Q4aAll","Q4aNone"],["Q4bAll","Q4bNone"],["Q4cAll","Q4cNone"],["Q4dAll","Q4dNone"],["Q5aAll","Q5aNone"],["Q5bAll","Q5bNone"],["Q5cAll","Q5cNone"]],"end": "Q5cCmt"},{"answers": [["Q6NotAtAll","Q6Moderately"],["Q7None","Q7VerySevere"],["Q8NotAtAll","Q8Moderately"]],"end": "Q8Cmt"},{"answers": [["Q9aAll","Q9aNone"],["Q9bAll","Q9bNone"],["Q9cAll","Q9cNone"],["Q9dAll","Q9dNone"],["Q9eAll","Q9eNone"],["Q9fAll","Q9fNone"],["Q9gAll","Q9gNone"],["Q9hAll","Q9hNone"],["Q9iAll","Q9iNone"]],"end": "Q9iCmt"},{"answers": [["Q10All","Q10None"],["Q11aDefTrue","Q11aDefFalse"],["Q11bDefTrue","Q11bDefFalse"],["Q11cDefTrue","Q11cDefFalse"],["Q11dDefTrue","Q11dDefFalse"],["Q12aNotAns","Q12aMuch"]],"end": "Q12aMuch"}]'>
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="SF36Caregiver"/>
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
                            <th class="subject">Caregiver: Health Status Questionnaire
                                (SF36)
                            </th>
                        </tr>
                        <tr class="title">
                            <th colspan="4">Health and Daily Activities</th>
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
                                    <tr>
                                        <td colspan="4">This survey asks for your views about your
                                            health. This information will be summarized in your medical
                                            record and will help keep track of how you feel and how well you
                                            are able to do your usual activities.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4">Answer every question by selecting the
                                            appropriate checkbox. If you unsure about how to answer a
                                            question, please give the best answer you can and make a comment
                                            in the text box below each question.
                                        </td>
                                    </tr>
                                    <tr>
                                        <th>1.</th>
                                        <th colspan="3" class="question">In general, would you say
                                            your health is:
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q1Ex"
                                                ${page.checked('Q1Ex')} /></td>
                                        <td width="45%">Excellent</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q1F"
                                                ${page.checked('Q1F')} /></td>
                                        <td width="45%">Fair</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q1VG"
                                                ${page.checked('Q1VG')} /></td>
                                        <td width="45%">Very Good</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q1P"
                                                ${page.checked('Q1P')} /></td>
                                        <td width="45%">Poor</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q1G"
                                                ${page.checked('Q1G')} /></td>
                                        <td width="45%">Good</td>
                                        <td width="5%"></td>
                                        <td width="45%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="3">Comments: <input type="text" class="textbox"
                                                                         size="80" name="Q1Cmt"
                                                                         value="<carlos:encode value="${page.values.Q1Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th>2.</th>
                                        <th colspan="3" class="question"><font
                                                style="text-decoration: underline">Compare to one year
                                            ago</font>, how would you rate your health in general <font
                                                style="text-decoration: underline">now</font>?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q2MuchBetter"
                                                ${page.checked('Q2MuchBetter')} /></td>
                                        <td width="45%">Much better now than one year ago</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q2Worse"
                                                ${page.checked('Q2Worse')} /></td>
                                        <td width="45%">Somewhat worse now than one year ago</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q2Better"
                                                ${page.checked('Q2Better')} /></td>
                                        <td width="45%">Somewhat better now than one year ago</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q2MuchWorse"
                                                ${page.checked('Q2MuchWorse')} /></td>
                                        <td width="45%">Much worse now than one year ago</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q2Same"
                                                ${page.checked('Q2Same')} /></td>
                                        <td width="45%">About the same</td>
                                        <td width="5%"></td>
                                        <td width="45%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="3">Comments: <input type="text" class="textbox"
                                                                         size="80" name="Q2Cmt"
                                                                         value="<carlos:encode value="${page.values.Q2Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page2">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <th width="3%" valign="top">3.</th>
                                        <th valign="top" class="question">The following questions
                                            are about activities you might do during a typical day. Does <font
                                                    style="text-decoration: underline">your health</font> limit you
                                            in these activities? If so, how much?
                                        </th>
                                    </tr>
                                    <tr>
                                        <td colspan="2" width="100%" align="right">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td valign="top" colspan="2">
                                            <table>
                                                <tr class="question">
                                                    <th width="3%"></th>
                                                    <th width="36%"></th>
                                                    <th width="12%" align="center">Yes, Limited a lot</th>
                                                    <th width="12%" align="center">Yes, Limited a Little</th>
                                                    <th width="12%" align="center">No, Not Limited at All</th>
                                                    <th width="25%" align="center">Comments</th>
                                                </tr>
                                                <tr>
                                                    <td valign="top">a.</td>
                                                    <td><font style='text-decoration: underline'>Vigorous
                                                        activities</font>, such as running, lifting heavy objects,
                                                        participating in strenuous sports
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3aYesLot"
                                                            ${page.checked('Q3aYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3aYesLittle"
                                                            ${page.checked('Q3aYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3aNo"
                                                            ${page.checked('Q3aNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3aCmt"><carlos:encode value="${page.values.Q3aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">b.</td>
                                                    <td><font style='text-decoration: underline'>Moderate
                                                        activities</font>, such as moving a table, pushing a vacuum
                                                        cleaner,
                                                        bowling, or playing golf
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3bYesLot"
                                                            ${page.checked('Q3bYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3bYesLittle"
                                                            ${page.checked('Q3bYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3bNo"
                                                            ${page.checked('Q3bNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3bCmt"><carlos:encode value="${page.values.Q3bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="center">c.</td>
                                                    <td valign="center">Lifting or carrying groceries</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3cYesLot"
                                                            ${page.checked('Q3cYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3cYesLittle"
                                                            ${page.checked('Q3cYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3cNo"
                                                            ${page.checked('Q3cNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3cCmt"><carlos:encode value="${page.values.Q3cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="center">d.</td>
                                                    <td valign="center">Climbing <font
                                                            style="text-decoration: underline">several</font> flights of
                                                        stairs
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3dYesLot"
                                                            ${page.checked('Q3dYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3dYesLittle"
                                                            ${page.checked('Q3dYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3dNo"
                                                            ${page.checked('Q3dNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3dCmt"><carlos:encode value="${page.values.Q3dCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="center">e.</td>
                                                    <td valign="center">Climbing <font
                                                            style="text-decoration: underline">one</font> flight of
                                                        stairs
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3eYesLot"
                                                            ${page.checked('Q3eYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3eYesLittle"
                                                            ${page.checked('Q3eYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3eNo"
                                                            ${page.checked('Q3eNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3eCmt"><carlos:encode value="${page.values.Q3eCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="center">f.</td>
                                                    <td valign="center">Bending, kneeling, or stooping</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3fYesLot"
                                                            ${page.checked('Q3fYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3fYesLittle"
                                                            ${page.checked('Q3fYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3fNo"
                                                            ${page.checked('Q3fNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3fCmt"><carlos:encode value="${page.values.Q3fCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="center">g.</td>
                                                    <td valign="center">Walking <font
                                                            style="text-decoration: underline">more than a mile</font>
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3gYesLot"
                                                            ${page.checked('Q3gYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3gYesLittle"
                                                            ${page.checked('Q3gYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3gNo"
                                                            ${page.checked('Q3gNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3gCmt"><carlos:encode value="${page.values.Q3gCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="center">h.</td>
                                                    <td valign="center">Walking <font
                                                            style="text-decoration: underline">several blocks</font>
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3hYesLot"
                                                            ${page.checked('Q3hYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3hYesLittle"
                                                            ${page.checked('Q3hYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3hNo"
                                                            ${page.checked('Q3hNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3hCmt"><carlos:encode value="${page.values.Q3hCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="center">i.</td>
                                                    <td valign="center">Walking <font
                                                            style="text-decoration: underline">one block</font></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3iYesLot"
                                                            ${page.checked('Q3iYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3iYesLittle"
                                                            ${page.checked('Q3iYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3iNo"
                                                            ${page.checked('Q3iNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3iCmt"><carlos:encode value="${page.values.Q3iCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="center">j.</td>
                                                    <td valign="center">Bathing and dressing yourself</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3jYesLot"
                                                            ${page.checked('Q3jYesLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3jYesLittle"
                                                            ${page.checked('Q3jYesLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3jNo"
                                                            ${page.checked('Q3jNo')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3jCmt"><carlos:encode value="${page.values.Q3jCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page3">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <th width="3%" valign="top">4.</th>
                                        <th valign="top" class="question">During the <font
                                                style="text-decoration: underline">past 4 weeks</font>, how much
                                            of the time have you had any of the following problems with your
                                            work or other regular daily activities <font
                                                    style="text-decoration: underline">as a result of your
                                                physical health</font>?
                                        </th>
                                    </tr>

                                    <tr>
                                        <td valign="top" colspan="2">
                                            <table>
                                                <tr class="question">
                                                    <th width="3%"></th>
                                                    <th width="35%"></th>
                                                    <th width="8%" align="center">All of the time</th>
                                                    <th width="8%" align="center">Most of the time</th>
                                                    <th width="8%" align="center">Some of the time</th>
                                                    <th scope="col" style="width: 8%; text-align: center">A little of the time</th>
                                                    <th width="8%" align="center">None of the time</th>
                                                    <th width="22%" align="center">Comments</th>
                                                </tr>
                                                <tr>
                                                    <td valign="top">a.</td>
                                                    <td>Cut down on the <font
                                                            style='text-decoration: underline'>amount of time</font> you
                                                        spent on work or other activities
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aAll"
                                                            ${page.checked('Q4aAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aMost"
                                                            ${page.checked('Q4aMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aSome"
                                                            ${page.checked('Q4aSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aLittle"
                                                            ${page.checked('Q4aLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aNone"
                                                            ${page.checked('Q4aNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q4aCmt"><carlos:encode value="${page.values.Q4aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">b.</td>
                                                    <td><font style='text-decoration: underline'>Accomplished
                                                        less</font> than you would like
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bAll"
                                                            ${page.checked('Q4bAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bMost"
                                                            ${page.checked('Q4bMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bSome"
                                                            ${page.checked('Q4bSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bLittle"
                                                            ${page.checked('Q4bLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bNone"
                                                            ${page.checked('Q4bNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q4bCmt"><carlos:encode value="${page.values.Q4bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">c.</td>
                                                    <td>Were limited in the <font
                                                            style='text-decoration: underline'>kind</font> of work or
                                                        other activities
                                                    </td>

                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cAll"
                                                            ${page.checked('Q4cAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cMost"
                                                            ${page.checked('Q4cMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cSome"
                                                            ${page.checked('Q4cSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cLittle"
                                                            ${page.checked('Q4cLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cNone"
                                                            ${page.checked('Q4cNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q4cCmt"><carlos:encode value="${page.values.Q4cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">d.</td>
                                                    <td>Had <font style='text-decoration: underline'>difficulty</font>
                                                        performing the work or other activities (for example, it took
                                                        extra effort)
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dAll"
                                                            ${page.checked('Q4dAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dMost"
                                                            ${page.checked('Q4dMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dSome"
                                                            ${page.checked('Q4dSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dLittle"
                                                            ${page.checked('Q4dLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dNone"
                                                            ${page.checked('Q4dNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q4dCmt"><carlos:encode value="${page.values.Q4dCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th width="3%" valign="top">5.</th>
                                        <th valign="top" class="question">During the <font
                                                style="text-decoration: underline">past 4 weeks</font>, how much
                                            of the time have you had any of the following problems with your
                                            work or other regular daily activities <font
                                                    style="text-decoration: underline">as a result of any
                                                emotional problems</font> (such as feeling depressed or anxious)?
                                        </th>
                                    </tr>

                                    <tr>
                                        <td valign="top" colspan="2">
                                            <table>
                                                <tr class="question">
                                                    <th width="3%"></th>
                                                    <th width="35%"></th>
                                                    <th width="8%" align="center">All of the time</th>
                                                    <th width="8%" align="center">Most of the time</th>
                                                    <th width="8%" align="center">Some of the time</th>
                                                    <th scope="col" style="width: 8%; text-align: center">A little of the time</th>
                                                    <th width="8%" align="center">None of the time</th>
                                                    <th width="22%" align="center">Comments</th>
                                                </tr>
                                                <tr>
                                                    <td valign="top">a.</td>
                                                    <td>Cut down on the <font
                                                            style='text-decoration: underline'>amount of time</font> you
                                                        spent on work or other activities
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aAll"
                                                            ${page.checked('Q5aAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aMost"
                                                            ${page.checked('Q5aMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aSome"
                                                            ${page.checked('Q5aSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aLittle"
                                                            ${page.checked('Q5aLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aNone"
                                                            ${page.checked('Q5aNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q5aCmt"><carlos:encode value="${page.values.Q5aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">b.</td>
                                                    <td><font style='text-decoration: underline'>Accomplished
                                                        less</font> than you would like
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bAll"
                                                            ${page.checked('Q5bAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bMost"
                                                            ${page.checked('Q5bMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bSome"
                                                            ${page.checked('Q5bSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bLittle"
                                                            ${page.checked('Q5bLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bNone"
                                                            ${page.checked('Q5bNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q5bCmt"><carlos:encode value="${page.values.Q5bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">c.</td>
                                                    <td>Didn't do work or other activities as <font
                                                            style='text-decoration: underline'>carefully</font> as usual
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cAll"
                                                            ${page.checked('Q5cAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cMost"
                                                            ${page.checked('Q5cMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cSome"
                                                            ${page.checked('Q5cSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cLittle"
                                                            ${page.checked('Q5cLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cNone"
                                                            ${page.checked('Q5cNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q5cCmt"><carlos:encode value="${page.values.Q5cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page4">
                        <tr>
                            <td colspan='2'>
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <th valign="top">6.</th>
                                        <th valign="top" colspan="3" class="question">During the <font
                                                style="text-decoration: underline">past 4 weeks</font>, to what
                                            extent has your physical health or emotional problems interfered
                                            with your normal social activities with family, friends,
                                            neighbours, or groups?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q6NotAtAll"
                                                ${page.checked('Q6NotAtAll')} /></td>
                                        <td width="45%">Not at all</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q6QuiteABit"
                                                ${page.checked('Q6QuiteABit')} /></td>
                                        <td width="45%">Quite a bit</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q6Slightly"
                                                ${page.checked('Q6Slightly')} /></td>
                                        <td width="45%">Slightly</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q6Extremely"
                                                ${page.checked('Q6Extremely')} /></td>
                                        <td width="45%">Extremely</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q6Moderately"
                                                ${page.checked('Q6Moderately')} /></td>
                                        <td width="45%">Moderately</td>
                                        <td width="5%"></td>
                                        <td width="45%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="3">Comments: <input type="text" class="textbox"
                                                                         class="textbox" size="80" name="Q6Cmt"
                                                                         value="<carlos:encode value="${page.values.Q6Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th>7.</th>
                                        <th colspan="3" class="question">How much <font
                                                style="text-decoration: underline">bodily</font> pain have you
                                            had during the <font style="text-decoration: underline">past
                                                4 weeks</font>?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q7None"
                                                ${page.checked('Q7None')} /></td>
                                        <td width="45%">None</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q7Moderate"
                                                ${page.checked('Q7Moderate')} /></td>
                                        <td width="45%">Moderate</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q7VeryMild"
                                                ${page.checked('Q7VeryMild')} /></td>
                                        <td width="45%">Very Mild</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q7Severe"
                                                ${page.checked('Q7Severe')} /></td>
                                        <td width="45%">Severe</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q7Mild"
                                                ${page.checked('Q7Mild')} /></td>
                                        <td width="45%">Mild</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q7VerySevere"
                                                ${page.checked('Q7VerySevere')} /></td>
                                        <td width="45%">Very Severe</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="3">Comments: <input type="text" class="textbox"
                                                                         size="80" name="Q7Cmt"
                                                                         value="<carlos:encode value="${page.values.Q7Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th valign="top">8.</th>
                                        <th valign="top" colspan="3" class="question">During the <font
                                                style="text-decoration: underline">past 4 weeks</font>, how much
                                            did <font style="text-decoration: underline">pain</font>
                                            interfere with your normal work (including work both outside the
                                            home and housework)?
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q8NotAtAll"
                                                ${page.checked('Q8NotAtAll')} /></td>
                                        <td width="45%">Not at all</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q8QuiteABit"
                                                ${page.checked('Q8QuiteABit')} /></td>
                                        <td width="45%">Quite a bit</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q8Slightly"
                                                ${page.checked('Q8Slightly')} /></td>
                                        <td width="45%">A little bit</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q8Extremely"
                                                ${page.checked('Q8Extremely')} /></td>
                                        <td width="45%">Extremely</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="bigCheckbox" name="Q8Moderately"
                                                ${page.checked('Q8Moderately')} /></td>
                                        <td width="45%">Moderately</td>
                                        <td width="5%"></td>
                                        <td width="45%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="3">Comments: <input type="text" class="textbox"
                                                                         class="textbox" size="80" name="Q8Cmt"
                                                                         value="<carlos:encode value="${page.values.Q8Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table border="0" cellspacing="0" cellpadding="0" height="100px">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page5">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <th width="2%" valign="top">9.</th>
                                        <th valign="top" class="question">These questions are about
                                            how you feel and how things have been with you <font
                                                    style="text-decoration: underline">during the past month</font>.
                                            For each question, please give the one answer that comes closest
                                            to the way you have been feeling. How much of the time during the
                                            <font style="text-decoration: underline">past 4 weeks</font>...
                                        </th>
                                    </tr>
                                    <tr>
                                        <td valign="top" colspan="2">
                                            <table>
                                                <tr class="question">
                                                    <th width="2%"></th>
                                                    <th width="35%"></th>
                                                    <th width="8%" valign="top" align="center">All of the Time</th>
                                                    <th width="8%" valign="top" align="center">Most of the
                                                        Time
                                                    </th>
                                                    <th width="8%" valign="top" align="center">Some the Time</th>
                                                    <th width="8%" valign="top" align="center">A Little of the
                                                        Time
                                                    </th>
                                                    <th width="8%" valign="top" align="center">None of the
                                                        Time
                                                    </th>
                                                    <th width="22%" valign="top" align="center">Comments</th>
                                                </tr>
                                                <tr>
                                                    <td>a.</td>
                                                    <td>Did you feel full of life?</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aAll"
                                                            ${page.checked('Q9aAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aMost"
                                                            ${page.checked('Q9aMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aSome"
                                                            ${page.checked('Q9aSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aLittle"
                                                            ${page.checked('Q9aLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aNone"
                                                            ${page.checked('Q9aNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9aCmt"><carlos:encode value="${page.values.Q9aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">b.</td>
                                                    <td>Have you been a very nervous person?</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bAll"
                                                            ${page.checked('Q9bAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bMost"
                                                            ${page.checked('Q9bMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bSome"
                                                            ${page.checked('Q9bSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bLittle"
                                                            ${page.checked('Q9bLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bNone"
                                                            ${page.checked('Q9bNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9bCmt"><carlos:encode value="${page.values.Q9bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">c.</td>
                                                    <td>Have you felt so down in the dumps nothing could cheer
                                                        you up?
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cAll"
                                                            ${page.checked('Q9cAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cMost"
                                                            ${page.checked('Q9cMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cSome"
                                                            ${page.checked('Q9cSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cLittle"
                                                            ${page.checked('Q9cLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cNone"
                                                            ${page.checked('Q9cNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9cCmt"><carlos:encode value="${page.values.Q9cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">d.</td>
                                                    <td>Have you felt calm and peaceful?</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dAll"
                                                            ${page.checked('Q9dAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dMost"
                                                            ${page.checked('Q9dMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dSome"
                                                            ${page.checked('Q9dSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dLittle"
                                                            ${page.checked('Q9dLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dNone"
                                                            ${page.checked('Q9dNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9dCmt"><carlos:encode value="${page.values.Q9dCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>e.</td>
                                                    <td>Did you have a lot of energy?</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eAll"
                                                            ${page.checked('Q9eAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eMost"
                                                            ${page.checked('Q9eMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eSome"
                                                            ${page.checked('Q9eSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eLittle"
                                                            ${page.checked('Q9eLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eNone"
                                                            ${page.checked('Q9eNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9eCmt"><carlos:encode value="${page.values.Q9eCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">f.</td>
                                                    <td>Have you felt downhearted and blue?</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fAll"
                                                            ${page.checked('Q9fAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fMost"
                                                            ${page.checked('Q9fMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fSome"
                                                            ${page.checked('Q9fSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fLittle"
                                                            ${page.checked('Q9fLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fNone"
                                                            ${page.checked('Q9fNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9fCmt"><carlos:encode value="${page.values.Q9fCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>g.</td>
                                                    <td>Did you feel worn out?</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gAll"
                                                            ${page.checked('Q9gAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gMost"
                                                            ${page.checked('Q9gMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gSome"
                                                            ${page.checked('Q9gSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gLittle"
                                                            ${page.checked('Q9gLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gNone"
                                                            ${page.checked('Q9gNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9gCmt"><carlos:encode value="${page.values.Q9gCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>h.</td>
                                                    <td>Have you been a happy person?</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hAll"
                                                            ${page.checked('Q9hAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hMost"
                                                            ${page.checked('Q9hMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hSome"
                                                            ${page.checked('Q9hSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hLittle"
                                                            ${page.checked('Q9hLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hNone"
                                                            ${page.checked('Q9hNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9hCmt"><carlos:encode value="${page.values.Q9hCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>i.</td>
                                                    <td>Did you feel tired?</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iAll"
                                                            ${page.checked('Q9iAll')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iMost"
                                                            ${page.checked('Q9iMost')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iSome"
                                                            ${page.checked('Q9iSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iLittle"
                                                            ${page.checked('Q9iLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iNone"
                                                            ${page.checked('Q9iNone')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9iCmt"><carlos:encode value="${page.values.Q9iCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page6">
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <th width="3%" valign="top">10.</th>
                                        <th valign="top" class="question"><font
                                                style="text-decoration: underline">During the past month</font>,
                                            How much of the time has your <font
                                                    style="text-decoration: underline">physical health or
                                                emotional problems</font> interfered with your social activities (like
                                            visiting friends, relatives, etc.)?
                                        </th>
                                    </tr>
                                    <tr>
                                        <td valign="top" colspan="2">
                                            <table>
                                                <tr class="question">
                                                    <th width="3%"></th>
                                                    <th width="14%" valign="top" align="center">All of the
                                                        Time
                                                    </th>
                                                    <th width="14%" valign="top" align="center">Most of the
                                                        Time
                                                    </th>
                                                    <th width="14%" valign="top" align="center">Some the Time</th>
                                                    <th width="14%" valign="top" align="center">A Little of
                                                        the Time
                                                    </th>
                                                    <th width="14%" valign="top" align="center">None of the
                                                        Time
                                                    </th>
                                                    <th width="27%" valign="top" align="center">Comments</th>
                                                </tr>
                                                <tr>
                                                    <td></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10All"
                                                            ${page.checked('Q10All')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10Most"
                                                            ${page.checked('Q10Most')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10Some"
                                                            ${page.checked('Q10Some')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10Little"
                                                            ${page.checked('Q10Little')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10None"
                                                            ${page.checked('Q10None')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q10Cmt"><carlos:encode value="${page.values.Q10Cmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th width="3%" valign="top">11.</th>
                                        <th valign="top" class="question">Please choose the answer
                                            that best describes how <font style="text-decoration: underline">true</font>
                                            or <font style="text-decoration: underline">false</font> each of
                                            the following statements is for you.
                                        </th>
                                    </tr>
                                    <tr>
                                        <td valign="top" colspan="2">
                                            <table>
                                                <tr class="question">
                                                    <th width="3%"></th>
                                                    <th width="30%"></th>
                                                    <th width="8%" valign="top" align="center">Definitely True</th>
                                                    <th width="8%" valign="top" align="center">Mostly True</th>
                                                    <th width="8%" valign="top" align="center">Don't Know</th>
                                                    <th width="8%" valign="top" align="center">Mostly False</th>
                                                    <th width="8%" valign="top" align="center">Definitely
                                                        False
                                                    </th>
                                                    <th width="27%" valign="top" align="center">Comments</th>
                                                </tr>
                                                <tr>
                                                    <td valign="top">a.</td>
                                                    <td>I seem to get sick a little easier than other people.
                                                    </td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aDefTrue"
                                                            ${page.checked('Q11aDefTrue')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aMostTrue"
                                                            ${page.checked('Q11aMostTrue')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aNotSure"
                                                            ${page.checked('Q11aNotSure')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aMostFalse"
                                                            ${page.checked('Q11aMostFalse')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aDefFalse"
                                                            ${page.checked('Q11aDefFalse')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q11aCmt"><carlos:encode value="${page.values.Q11aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">b.</td>
                                                    <td>I am as healthy as anybody I know.</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bDefTrue"
                                                            ${page.checked('Q11bDefTrue')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bMostTrue"
                                                            ${page.checked('Q11bMostTrue')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bNotSure"
                                                            ${page.checked('Q11bNotSure')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bMostFalse"
                                                            ${page.checked('Q11bMostFalse')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bDefFalse"
                                                            ${page.checked('Q11bDefFalse')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q11bCmt"><carlos:encode value="${page.values.Q11bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td valign="top">c.</td>
                                                    <td>I expect my health to get worse.</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cDefTrue"
                                                            ${page.checked('Q11cDefTrue')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cMostTrue"
                                                            ${page.checked('Q11cMostTrue')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cNotSure"
                                                            ${page.checked('Q11cNotSure')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cMostFalse"
                                                            ${page.checked('Q11cMostFalse')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cDefFalse"
                                                            ${page.checked('Q11cDefFalse')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q11cCmt"><carlos:encode value="${page.values.Q11cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>d.</td>
                                                    <td>My health is excellent.</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dDefTrue"
                                                            ${page.checked('Q11dDefTrue')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dMostTrue"
                                                            ${page.checked('Q11dMostTrue')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dNotSure"
                                                            ${page.checked('Q11dNotSure')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dMostFalse"
                                                            ${page.checked('Q11dMostFalse')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dDefFalse"
                                                            ${page.checked('Q11dDefFalse')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q11dCmt"><carlos:encode value="${page.values.Q11dCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th width="3%" valign="top">12.</th>
                                        <th valign="top" class="question">Regardless of your current
                                            level of sexual activity, please answer the following question.
                                            If you prefer not to answer it, please check this box: <input
                                                    type="checkbox" class="bigCheckbox" name="Q12aNotAns"
                                                    ${page.checked('Q12aNotAns')} /></th>
                                    </tr>
                                    <tr>
                                        <td valign="top" colspan="2">
                                            <table>
                                                <tr class="question">
                                                    <th width="3%"></th>
                                                    <th width="30%"></th>
                                                    <th width="8%" valign="top" align="center">Not at all</th>
                                                    <th width="8%" valign="top" align="center">A little bit</th>
                                                    <th width="8%" valign="top" align="center">Some what</th>
                                                    <th width="8%" valign="top" align="center">Quite a lot</th>
                                                    <th width="8%" valign="top" align="center">Very much</th>
                                                    <th width="27%" valign="top" align="center">Comments</th>
                                                </tr>
                                                <tr>
                                                    <td valign="center">a.</td>
                                                    <td>I am satisfied with my sex life</td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aNot"
                                                            ${page.checked('Q12aNot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aLittle"
                                                            ${page.checked('Q12aLittle')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aSome"
                                                            ${page.checked('Q12aSome')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aLot"
                                                            ${page.checked('Q12aLot')} /></td>
                                                    <td align="center" bgcolor="white"><input type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aMuch"
                                                            ${page.checked('Q12aMuch')} /></td>
                                                    <td align="center" bgcolor="white"><textarea
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q12aCmt"><carlos:encode value="${page.values.Q12aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><<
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
                                          data-on-click="questionnaire.save"/> <input type="submit"
                                                                                          value="<fmt:message key='global.saveExit'/>"
                                                                                          data-on-click="questionnaire.save-exit"/>
                                </c:if> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          data-on-click="questionnaire.exit"/> <input type="button"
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
