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
        <title>CESD</title>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="rehab-part-a" data-config='{"choiceFormat":[["Q1Rare","Q1Most"],["Q2Rare","Q2Most"],["Q3Rare","Q3Most"],["Q4Rare","Q4Most"],["Q5Rare","Q5Most"],["Q6Rare","Q6Most"],["Q7Rare","Q7Most"],["Q8Rare","Q8Most"],["Q9Rare","Q9Most"],["Q10Rare","Q10Most"],["Q11Rare","Q11Most"],["Q12Rare","Q12Most"],["Q13Rare","Q13Most"],["Q14Rare","Q14Most"],["Q15Rare","Q15Most"],["Q16Rare","Q16Most"],["Q17Rare","Q17Most"],["Q18Rare","Q18Most"],["Q19Rare","Q19Most"],["Q20Rare","Q20Most"]],"pages":[{"answers":[["Q1Rare","Q1Most"],["Q2Rare","Q2Most"],["Q3Rare","Q3Most"],["Q4Rare","Q4Most"],["Q5Rare","Q5Most"],["Q6Rare","Q6Most"],["Q7Rare","Q7Most"],["Q8Rare","Q8Most"],["Q9Rare","Q9Most"],["Q10Rare","Q10Most"],["Q11Rare","Q11Most"],["Q12Rare","Q12Most"]],"checks":[{"start":"Q1Rare","end":"Q12Most","minCheck":12,"minText":0}]},{"answers":[["Q13Rare","Q13Most"],["Q14Rare","Q14Most"],["Q15Rare","Q15Most"],["Q16Rare","Q16Most"],["Q17Rare","Q17Most"],["Q18Rare","Q18Most"],["Q19Rare","Q19Most"],["Q20Rare","Q20Most"]],"checks":[{"start":"Q13Rare","end":"score","minCheck":8,"minText":1}],"saveChecksCurrent":true}]}'>

    <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="CESD"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
<input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="740px"
               height="710px">
            <tr>
                <td>
                    <table border="0" cellspacing="0" cellpadding="0" width="740px">
                        <tr>
                            <th class="subject">Center for Epidemiologic Studies
                                Depression Scale (CES-D), NIMH
                            </th>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0" height="660px"
                           width="740px" id="page1">
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="100%" height="590px" border="0" cellspacing="1px"
                                       cellpadding="0">
                                    <tr class="">
                                        <td colspan="6">Below is a list of the ways you might have
                                            felt or behaved. Please tell me how often you have felt
                                            this way during the past week.
                                        </td>
                                    </tr>
                                    <tr class="title">
                                        <th align="center" colspan="6"><font
                                                style="font-size: 85%; text-align: center; font-weight: bold">During
                                            the Past Week</font>
                                    </tr>
                                    </th>
                                    <tr class="title">
                                        <td colspan="2"></td>
                                        <td width="12%" align="center"><font style="font-size: 65%;">Rarely
                                            or none of the time (less than 1 day)</font></td>
                                        <td width="12%" align="center"><font style="font-size: 65%;">Some
                                            or a little of the time (1-2 days)</font></td>
                                        <td width="12%" align="center"><font style="font-size: 65%;">Occationally
                                            or a moderate amount of time (3-4 days)</font></td>
                                        <td width="12%" align="center"><font style="font-size: 65%;">Most
                                            or all of the time (5-7 days)</font></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">1.</td>
                                        <td class="question" valign="top" width="50%">I was bothered
                                            by things that usually don't bother me.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q1Rare"
                                                ${page.checked('Q1Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q1Some"
                                                ${page.checked('Q1Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q1Occ"
                                                ${page.checked('Q1Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q1Most"
                                                ${page.checked('Q1Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">2.</td>
                                        <td class="question" valign="top" width="50%">I did not feel
                                            like eating; my appetite was poor
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q2Rare"
                                                ${page.checked('Q2Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q2Some"
                                                ${page.checked('Q2Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q2Occ"
                                                ${page.checked('Q2Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q2Most"
                                                ${page.checked('Q2Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">3.</td>
                                        <td class="question" valign="top" width="50%">I felt that I
                                            could not shake off the blues even with help from my family or
                                            friends
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q3Rare"
                                                ${page.checked('Q3Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q3Some"
                                                ${page.checked('Q3Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q3Occ"
                                                ${page.checked('Q3Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q3Most"
                                                ${page.checked('Q3Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">4.</td>
                                        <td class="question" valign="top" width="50%">I felt I was
                                            just as good as other people.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q4Rare"
                                                ${page.checked('Q4Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q4Some"
                                                ${page.checked('Q4Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q4Occ"
                                                ${page.checked('Q4Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q4Most"
                                                ${page.checked('Q4Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">5.</td>
                                        <td class="question" valign="top" width="50%">I had trouble
                                            keeping my mind on what I was doing
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q5Rare"
                                                ${page.checked('Q5Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q5Some"
                                                ${page.checked('Q5Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q5Occ"
                                                ${page.checked('Q5Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q5Most"
                                                ${page.checked('Q5Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">6.</td>
                                        <td class="question" valign="top" width="50%">I felt
                                            depressed.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q6Rare"
                                                ${page.checked('Q6Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q6Some"
                                                ${page.checked('Q6Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q6Occ"
                                                ${page.checked('Q6Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q6Most"
                                                ${page.checked('Q6Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">7.</td>
                                        <td class="question" valign="top" width="50%">I felt that
                                            everything I did was an effort.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q7Rare"
                                                ${page.checked('Q7Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q7Some"
                                                ${page.checked('Q7Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q7Occ"
                                                ${page.checked('Q7Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q7Most"
                                                ${page.checked('Q7Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">8.</td>
                                        <td class="question" valign="top" width="50%">I felt hopeful
                                            about the future.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q8Rare"
                                                ${page.checked('Q8Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q8Some"
                                                ${page.checked('Q8Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q8Occ"
                                                ${page.checked('Q8Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q8Most"
                                                ${page.checked('Q8Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">9.</td>
                                        <td class="question" valign="top" width="50%">I thought my
                                            life had been a failure
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q9Rare"
                                                ${page.checked('Q9Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q9Some"
                                                ${page.checked('Q9Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q9Occ"
                                                ${page.checked('Q9Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q9Most"
                                                ${page.checked('Q9Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">10.</td>
                                        <td class="question" valign="top" width="50%">I felt fearful
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q10Rare"
                                                ${page.checked('Q10Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q10Some"
                                                ${page.checked('Q10Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q10Occ"
                                                ${page.checked('Q10Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q10Most"
                                                ${page.checked('Q10Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">11.</td>
                                        <td class="question" valign="top" width="50%">My sleep was
                                            restless.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q11Rare"
                                                ${page.checked('Q11Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q11Some"
                                                ${page.checked('Q11Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q11Occ"
                                                ${page.checked('Q11Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q11Most"
                                                ${page.checked('Q11Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">12.</td>
                                        <td class="question" valign="top" width="50%">I was happy.</td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q12Rare"
                                                ${page.checked('Q12Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q12Some"
                                                ${page.checked('Q12Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q12Occ"
                                                ${page.checked('Q12Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q12Most"
                                                ${page.checked('Q12Most')} /></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehab-part-a.next">Next
                                Page >></button></td>
                        </tr>
                    </table>
                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" height="660px" width="740px" id="page2">
                        <tr>
                            <td valign="top" colspan="2">
                                <table width="740px" height="630px" border="0" cellspacing="1"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th align="center" colspan="6"><font
                                                style="font-size: 85%; text-align: center; font-weight: bold">During
                                            the Past Week</font>
                                    </tr>
                                    </th>
                                    <tr class="title">
                                        <td colspan="2"></td>
                                        <td width="12%" align="center"><font style="font-size: 65%;">Rarely
                                            or none of the time (less than 1 day)</font></td>
                                        <td width="12%" align="center"><font style="font-size: 65%;">Some
                                            or a little of the time (1-2 days)</font></td>
                                        <td width="12%" align="center"><font style="font-size: 65%;">Occationally
                                            or a moderate amount of time (3-4 days)</font></td>
                                        <td width="12%" align="center"><font style="font-size: 65%;">Most
                                            or all of the time (5-7 days)</font></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">13.</td>
                                        <td class="question" valign="top" width="50%">I talked less
                                            than usual.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q13Rare"
                                                ${page.checked('Q13Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q13Some"
                                                ${page.checked('Q13Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q13Occ"
                                                ${page.checked('Q13Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q13Most"
                                                ${page.checked('Q13Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">14.</td>
                                        <td class="question" valign="top" width="50%">I felt lonely.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q14Rare"
                                                ${page.checked('Q14Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q14Some"
                                                ${page.checked('Q14Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q14Occ"
                                                ${page.checked('Q14Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q14Most"
                                                ${page.checked('Q14Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">15.</td>
                                        <td class="question" valign="top" width="50%">People were
                                            unfriendly
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q15Rare"
                                                ${page.checked('Q15Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q15Some"
                                                ${page.checked('Q15Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q15Occ"
                                                ${page.checked('Q15Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q15Most"
                                                ${page.checked('Q15Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">16.</td>
                                        <td class="question" valign="top" width="50%">I enjoyed
                                            life.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q16Rare"
                                                ${page.checked('Q16Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q16Some"
                                                ${page.checked('Q16Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q16Occ"
                                                ${page.checked('Q16Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q16Most"
                                                ${page.checked('Q16Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">17.</td>
                                        <td class="question" valign="top" width="50%">I had crying
                                            spells.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q17Rare"
                                                ${page.checked('Q17Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q17Some"
                                                ${page.checked('Q17Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q17Occ"
                                                ${page.checked('Q17Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q17Most"
                                                ${page.checked('Q17Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">18.</td>
                                        <td class="question" valign="top" width="50%">I felt sad.</td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q18Rare"
                                                ${page.checked('Q18Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q18Some"
                                                ${page.checked('Q18Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q18Occ"
                                                ${page.checked('Q18Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q18Most"
                                                ${page.checked('Q18Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">19.</td>
                                        <td class="question" valign="top" width="50%">I felt that
                                            people dislike me.
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q19Rare"
                                                ${page.checked('Q19Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q19Some"
                                                ${page.checked('Q19Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q19Occ"
                                                ${page.checked('Q19Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q19Most"
                                                ${page.checked('Q19Most')} /></td>
                                    </tr>
                                    <tr>
                                        <td class="question" valign="top" width="2%">20.</td>
                                        <td class="question" valign="top" width="50%">I could not
                                            get "going".
                                        </td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q20Rare"
                                                ${page.checked('Q20Rare')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q20Some"
                                                ${page.checked('Q20Some')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q20Occ"
                                                ${page.checked('Q20Occ')} /></td>
                                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                                  class="checkbox" name="Q20Most"
                                                ${page.checked('Q20Most')} /></td>
                                    </tr>
                                    <tr class="question">
                                        <td colspan="6"><font style="font-size: 80%">
                                            SCORING: Zero for answers in the first column, 1 for answers in
                                            the second column, 2 for answers in the third column, 3 for
                                            answers in the fourth column. The scoring of positive items is
                                            reserved. Possible range of scores is zero to 60, with the higher
                                            scores indicating the presence of more sympotomatology.</font> <input
                                                type="button" value="Calculate Score"
                                                data-on-click="rehab-part-a.cesd-score"/></td>
                                    </tr>
                                    <tr>
                                        <td valign="top" colspan="6">SCORE: <input type="text"
                                                                                   name="score"
                                                                                   value="<carlos:encode value="${page.values.score}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="rehab-part-a.previous"><<
                                Previous Page</button></td>
                            <td align="right"></td>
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
