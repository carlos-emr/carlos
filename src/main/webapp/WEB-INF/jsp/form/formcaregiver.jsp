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
        <title>Caregiver Questionnaire</title>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="rehab-part-a" data-config='{"choiceFormat":[["sexM","sexF"],["spouseY","otherY"],["resideY","resideN"],["healthEx","healthP"],["Q1Y","Q1N"],["Q2Y","Q2N"],["Q3Y","Q3N"],["Q4Y","Q4N"],["Q5Y","Q5N"],["Q6Y","Q6N"],["Q7Y","Q7N"],["Q8Y","Q8N"],["Q9Y","Q9N"],["Q10Y","Q10N"],["Q11Y","Q11N"],["Q12Y","Q12N"],["Q13Y","Q13N"]],"allNumericField":["dobYear","dobMonth","dobDay","SRBScore"],"allMatch":[[0,9999,"dobYear"],[0,12,"dobMonth"],[0,31,"dobDay"],[0,100,"SRBScore"]],"pages":[{"answers":[["sexM","sexF"],["spouseY","otherY"],["resideY","resideN"],["healthEx","healthP"]],"numericFields":["dobYear","dobMonth","dobDay"],"ranges":[[0,9999,"dobYear"],[0,12,"dobMonth"],[0,31,"dobDay"]],"checks":[{"start":"sexM","end":"healthP","minCheck":4,"minText":3}]},{"answers":[["Q1Y","Q1N"],["Q2Y","Q2N"],["Q3Y","Q3N"],["Q4Y","Q4N"],["Q5Y","Q5N"],["Q6Y","Q6N"],["Q7Y","Q7N"],["Q8Y","Q8N"],["Q9Y","Q9N"],["Q10Y","Q10N"],["Q11Y","Q11N"],["Q12Y","Q12N"],["Q13Y","Q13N"]],"checks":[{"start":"Q1Y","end":"score1","minCheck":13,"minText":1}]},{"checks":[{"start":"SRBScore","end":"SRBScore","minCheck":0,"minText":1}],"saveChecksCurrent":true}]}'>

    <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="Caregiver"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
<input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="740px"
               height="710px">
            <tr>
                <td>
                    <table border="0" cellspacing="0" cellpadding="0" width="740px">
                        <tr>
                            <th class="subject">Caregiver Questionnaire</th>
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
                                <table width="740px" height="630px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4">Caregiver Demographic Questions:</th>
                                    </tr>
                                    <tr>
                                    <tr class="question">
                                        <th class="question" width="4%">1.</th>
                                        <th class="question">Sex</th>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="sexM" ${page.checked('sexM')} /> M
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="sexF" ${page.checked('sexF')} /> F
                                        </td>
                                    </tr>

                                    <tr class="question">
                                        <th class="question" width="4%">2.</th>
                                        <th class="question">Date of Birth: (yyyy/mm/dd)</th>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="text" name="dobYear"
                                                                  size="5"
                                                                  value="<carlos:encode value="${page.values.dobYear}" context="htmlAttribute"/>"/>/
                                            <input
                                                    type="text" name="dobMonth" size="5"
                                                    value="<carlos:encode value="${page.values.dobMonth}" context="htmlAttribute"/>"/>/ <input
                                                    aria-label="Date of birth day"
                                                    type="text" name="dobDay" size="5"
                                                    value="<carlos:encode value="${page.values.dobDay}" context="htmlAttribute"/>"/></td>
                                    </tr>

                                    <tr class="question">
                                        <th class="question" width="4%">3.</th>
                                        <th class="question">What is your relationship to the
                                            patient?
                                        </th>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="spouseY" ${page.checked('spouseY')} />
                                            Spouse
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="childY" ${page.checked('childY')} />
                                            Child
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="grandchildY" ${page.checked('grandchildY')} />
                                            Grandchild
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="siblingY" ${page.checked('siblingY')} />
                                            Sibling
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="friendY" ${page.checked('friendY')} />
                                            Friend
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="otherY" ${page.checked('otherY')} />
                                            Other,
                                            please specify: <input type="text" name="otherRelation"
                                                                   value="<carlos:encode value="${page.values.otherRelation}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr class="question">
                                        <th class="question" width="4%">4.</th>
                                        <th class="question">Do you reside with the patient?</th>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="resideY" ${page.checked('resideY')} />
                                            Yes
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="resideN" ${page.checked('resideN')} />
                                            No
                                        </td>
                                    </tr>
                                    <tr class="question">
                                        <th class="question">5.</th>
                                        <th class="question">In general, would you say your health
                                            is: (check one)
                                        </th>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="healthEx" ${page.checked('healthEx')} />
                                            Excellent
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="healthVG" ${page.checked('healthVG')} />
                                            Very
                                            Good
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="healthG" ${page.checked('healthG')} />
                                            Good
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="healthF" ${page.checked('healthF')} />
                                            Fair
                                        </td>
                                    </tr>
                                    <tr class="answer">
                                        <td></td>
                                        <td class="answer"><input type="checkbox" class="checkbox"
                                                                  name="healthP" ${page.checked('healthP')} />
                                            Poor
                                        </td>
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
                                        <th colspan="4">Caregiver Strain Index:</th>
                                    </tr>
                                    <tr>
                                        <th colspan="2" class="question">Below is a list of things
                                            that other people have found to be difficult. <br>
                                            Would you please check of any that apply to you?
                                        </th>
                                        <th>Yes (1)</th>
                                        <th>No (0)</th>
                                    </tr>
                                    <tr>
                                        <td class="question" width="2%">1.</td>
                                        <td class="question" width="80%">Sleep is disturbed (e.g.,
                                            because _____ is in and out of bed or wanders around at night)
                                        </td>
                                        <td class="answerYN" width="9%"><input type="checkbox"
                                                                               data-on-change="rehab-part-a.caregiver-score"
                                                                               class="checkbox" name="Q1Y"
                                                ${page.checked('Q1Y')} /></td>
                                        <td class="answerYN" width="9%"><input type="checkbox"
                                                                               class="checkbox"
                                                                               name="Q1N" ${page.checked('Q1N')} />
                                        </td>
                                    </tr>

                                    <tr>
                                        <td class="question">2.</td>
                                        <td class="question">It is inconvenient (e.g., because
                                            helping takes so much time or it's a long drive over to help)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q2Y"
                                                ${page.checked('Q2Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q2N" ${page.checked('Q2N')} />
                                        </td>
                                    </tr>

                                    <tr>
                                        <td class="question">3.</td>
                                        <td class="question">It is a physical strain (e.g. because
                                            of lifting in and out of a chair; effort or concentration is
                                            required)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q3Y"
                                                ${page.checked('Q3Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q3N" ${page.checked('Q3N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">4.</td>
                                        <td class="question">It is confining (e.g., helping
                                            restricts free time or canno go visiting)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q4Y"
                                                ${page.checked('Q4Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q4N" ${page.checked('Q4N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">5.</td>
                                        <td class="question">There have been family adjustments
                                            (e.g., because helping has disrupted routine; there has been no
                                            privacy)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q5Y"
                                                ${page.checked('Q5Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q5N" ${page.checked('Q5N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">6.</td>
                                        <td class="question">There have been changes in personal
                                            plans (e.g. had to turn down a job; could not go on vacation)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q6Y"
                                                ${page.checked('Q6Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q6N" ${page.checked('Q6N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">7.</td>
                                        <td class="question">There have been other demands on my
                                            time (e.g., from other family members)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q7Y"
                                                ${page.checked('Q7Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q7N" ${page.checked('Q7N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">8.</td>
                                        <td class="question">There have been emotional adjustments
                                            (e.g., because of severe arguments)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q8Y"
                                                ${page.checked('Q8Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q8N" ${page.checked('Q8N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">9.</td>
                                        <td class="question">Some behaviour is upsetting (e.g.,
                                            because of incontinence; _____ has trouble remmebering things; or
                                            _____ accuses people of taking things
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q9Y"
                                                ${page.checked('Q9Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q9N" ${page.checked('Q9N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">10.</td>
                                        <td class="question">It is upsetting to find _____ has
                                            changed so much from his/her former self (e.g., he/she is a
                                            different person than he/she used to be)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q10Y"
                                                ${page.checked('Q10Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q10N" ${page.checked('Q10N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">11.</td>
                                        <td class="question">There have been work adjustments (e.g.,
                                            because of having to take time off)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q11Y"
                                                ${page.checked('Q11Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q11N" ${page.checked('Q11N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">12.</td>
                                        <td class="question">It is a financial strain</td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q12Y"
                                                ${page.checked('Q12Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q12N" ${page.checked('Q12N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question">13.</td>
                                        <td class="question">Feeling completely overwhelmed (e.g.,
                                            because of worry about _____; concerns about how you will manage)
                                        </td>
                                        <td class="answerYN"><input type="checkbox"
                                                                    data-on-change="rehab-part-a.caregiver-score" class="checkbox"
                                                                    name="Q13Y"
                                                ${page.checked('Q13Y')} /></td>
                                        <td class="answerYN"><input type="checkbox" class="checkbox"
                                                                    name="Q13N" ${page.checked('Q13N')} />
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="question" colspan="2"><font
                                                style="font-weight: bold">TOTAL SCORE</font> (Count yes
                                            responses. Any positive answer may indicate a need for
                                            intervention in that area. A score of 7 or higher indicates a
                                            high level of stress.)
                                        </td>
                                        <td class="answerYN" colspan="2"><input type="text"
                                                                                name="score1" size="10"
                                                                                value="<carlos:encode value="${page.values.score1}" context="htmlAttribute"/>"/>
                                        </td>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td align="left"><button type="button" class="link-button" data-on-click="rehab-part-a.previous"><<
                                Previous Page</button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="rehab-part-a.next">Next
                                Page >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="660px" id="page3">
                        <tr>
                            <td valign="top" colspan='2'>
                                <table width="740px" height="40%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th valign="top" colspan="8">Self-rate burden (SRB)</th>
                                    </tr>
                                    <tr>
                                        <td align="left">On the scale below '0' means that you feel
                                            that caring for or accompanying _____ at the moment is not hard
                                            at all; '100' means that you feel that caring for or accompanying
                                            _____ at the moment is much too hard. Please indicate with an 'X'
                                            one the scale <i> how burdensome you feel caring for or
                                                accompanying your family member/friend is at the moment.</i></td>
                                    </tr>
                                    <tr class="answer" align="center">
                                        <td><fmt:message key="form.original.pictureMissing"/></td>
                                    </tr>
                                    <tr>
                                        <td class="answer">SRB Score <input type="text"
                                                                            name="SRBScore"
                                                                            value="<carlos:encode value="${page.values.SRBScore}" context="htmlAttribute"/>"/>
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
