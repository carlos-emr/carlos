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
<%-- The SF-36 health questionnaire of the rehabilitation study. data-parts has the first and the last box of each
     question, see js/form/questionnaire.js. --%>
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
        <title><fmt:message key="form.sf36.title"/></title>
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
    <form action="${pageContext.request.contextPath}/form/formname" method="post" data-start="questionnaire" data-parts='[
        {"answers": [["Q1Ex", "Q1G"], ["Q2MuchBetter", "Q2Same"]], "end": "Q2Cmt"},
        {"answers": [["Q3aYesLot", "Q3aNo"], ["Q3bYesLot", "Q3bNo"],
            ["Q3cYesLot", "Q3cNo"], ["Q3dYesLot", "Q3dNo"], ["Q3eYesLot", "Q3eNo"],
            ["Q3fYesLot", "Q3fNo"], ["Q3gYesLot", "Q3gNo"], ["Q3hYesLot", "Q3hNo"],
            ["Q3iYesLot", "Q3iNo"], ["Q3jYesLot", "Q3jNo"]], "end": "Q3jCmt"},
        {"answers": [["Q4aAll", "Q4aNone"], ["Q4bAll", "Q4bNone"],
            ["Q4cAll", "Q4cNone"], ["Q4dAll", "Q4dNone"], ["Q5aAll", "Q5aNone"],
            ["Q5bAll", "Q5bNone"], ["Q5cAll", "Q5cNone"]], "end": "Q5cCmt"},
        {"answers": [["Q6NotAtAll", "Q6Moderately"], ["Q7None", "Q7VerySevere"],
            ["Q8NotAtAll", "Q8Moderately"]], "end": "Q8Cmt"},
        {"answers": [["Q9aAll", "Q9aNone"], ["Q9bAll", "Q9bNone"],
            ["Q9cAll", "Q9cNone"], ["Q9dAll", "Q9dNone"], ["Q9eAll", "Q9eNone"],
            ["Q9fAll", "Q9fNone"], ["Q9gAll", "Q9gNone"], ["Q9hAll", "Q9hNone"],
            ["Q9iAll", "Q9iNone"]], "end": "Q9iCmt"},
        {"answers": [["Q10All", "Q10None"], ["Q11aDefTrue", "Q11aDefFalse"],
            ["Q11bDefTrue", "Q11bDefFalse"], ["Q11cDefTrue", "Q11cDefFalse"],
            ["Q11dDefTrue", "Q11dDefFalse"], ["Q12aNotAns", "Q12aMuch"]], "end": "Q12aMuch"}]'>
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="${carlos:forHtmlAttribute(page.formClass)}"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 740px; height: 95%">
            <tr>
                <td>
                    <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 740px; height: 10%">
                        <tr>
                            <td class="heading-cell subject"><fmt:message key="form.sf36.title"/>
                            </td>
                        </tr>
                        <tr class="title">
                            <td class="heading-cell" colspan="4"><fmt:message key="form.sf36.heading"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="valign-top">
                    <table role="presentation" id="page1" class="cell-spacing-0 cell-padding-0" style="height: 85%; width: 740px">
                        <tr>
                            <td colspan="2">
                                <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 740px; height: 620px">
                                    <tr>
                                        <td colspan="4"><fmt:message key="form.sf36.intro1"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="4"><fmt:message key="form.sf36.intro2"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="heading-cell">1.</td>
                                        <td id="q1" colspan="3" class="heading-cell question"><fmt:message key="form.sf36.q1Prompt"/>
                                        </td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q1 Q1Ex-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q1Ex"
                                                ${page.checked('Q1Ex')} /></td>
                                        <td id="Q1Ex-text" style="width: 45%"><fmt:message key="form.sf36.opt.excellent"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q1 Q1F-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q1F"
                                                ${page.checked('Q1F')} /></td>
                                        <td id="Q1F-text" style="width: 45%"><fmt:message key="form.sf36.opt.fair"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q1 Q1VG-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q1VG"
                                                ${page.checked('Q1VG')} /></td>
                                        <td id="Q1VG-text" style="width: 45%"><fmt:message key="form.sf36.opt.veryGood"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q1 Q1P-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q1P"
                                                ${page.checked('Q1P')} /></td>
                                        <td id="Q1P-text" style="width: 45%"><fmt:message key="form.sf36.opt.poor"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q1 Q1G-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q1G"
                                                ${page.checked('Q1G')} /></td>
                                        <td id="Q1G-text" style="width: 45%"><fmt:message key="form.sf36.opt.good"/></td>
                                        <td style="width: 5%"></td>
                                        <td style="width: 45%"></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td></td>
                                        <td colspan="3"><span id="Q1Cmt-text"><fmt:message key="form.sf36.opt.comments"/>:</span> <input aria-labelledby="q1 Q1Cmt-text" type="text" class="textbox"
                                                                         size="80" name="Q1Cmt"
                                                                         value="<carlos:encode value="${page.values.Q1Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="heading-cell">2.</td>
                                        <td id="q2" colspan="3" class="heading-cell question"><span
                                                style="text-decoration: underline"><fmt:message key="form.sf36.q2CompareToOneYearAgo"/></span>, <fmt:message key="form.sf36.q2Prompt"/>
                                        </td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q2 Q2MuchBetter-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q2MuchBetter"
                                                ${page.checked('Q2MuchBetter')} /></td>
                                        <td id="Q2MuchBetter-text" style="width: 45%"><fmt:message key="form.sf36.opt.muchBetter"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q2 Q2Worse-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q2Worse"
                                                ${page.checked('Q2Worse')} /></td>
                                        <td id="Q2Worse-text" style="width: 45%"><fmt:message key="form.sf36.opt.somewhatWorse"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q2 Q2Better-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q2Better"
                                                ${page.checked('Q2Better')} /></td>
                                        <td id="Q2Better-text" style="width: 45%"><fmt:message key="form.sf36.opt.somewhatBetter"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q2 Q2MuchWorse-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q2MuchWorse"
                                                ${page.checked('Q2MuchWorse')} /></td>
                                        <td id="Q2MuchWorse-text" style="width: 45%"><fmt:message key="form.sf36.opt.muchWorse"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q2 Q2Same-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q2Same"
                                                ${page.checked('Q2Same')} /></td>
                                        <td id="Q2Same-text" style="width: 45%"><fmt:message key="form.sf36.opt.same"/></td>
                                        <td style="width: 5%"></td>
                                        <td style="width: 45%"></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td></td>
                                        <td colspan="3"><span id="Q2Cmt-text"><fmt:message key="form.sf36.opt.comments"/>:</span> <input aria-labelledby="q2 Q2Cmt-text" type="text" class="textbox"
                                                                         size="80" name="Q2Cmt"
                                                                         value="<carlos:encode value="${page.values.Q2Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr class="subject">
                            <td></td>
                            <td class="align-right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.sf36.nextPage"/></button></td>
                        </tr>
                    </table>

                    <table role="presentation" style="width: 740px; height: 85%; display: none" id="page2" class="cell-spacing-0 cell-padding-0">
                        <tr>
                            <td colspan="2">
                                <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 740px; height: 620px">
                                    <tr>
                                        <td class="heading-cell valign-top" style="width: 3%">3.</td>
                                        <td id="q3" class="heading-cell valign-top question"><fmt:message key="form.sf36.q3Prompt"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="align-right" style="width: 100%">&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="valign-top">
                                            <table>
                                                <tr class="question">
                                                    <td style="width: 3%"></td>
                                                    <td style="width: 36%"></td>
                                                    <th id="q3-yesLimitedALot" scope="col" class="align-center" style="width: 12%"><fmt:message key="form.sf36.opt.yesLimitedALot"/></th>
                                                    <th id="q3-yesLimitedALittle" scope="col" class="align-center" style="width: 12%"><fmt:message key="form.sf36.opt.yesLimitedALittle"/></th>
                                                    <th id="q3-noNotLimitedAtAll" scope="col" class="align-center" style="width: 12%"><fmt:message key="form.sf36.opt.noNotLimitedAtAll"/></th>
                                                    <th id="q3-comments" scope="col" class="align-center" style="width: 25%"><fmt:message key="form.sf36.opt.comments"/></th>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">a.</td>
                                                    <td id="q3a"><span style='text-decoration: underline'><fmt:message key="form.sf36.q3a"/></span>, such as running, lifting heavy objects,
                                                        participating in strenuous sports
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3a q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3aYesLot"
                                                            ${page.checked('Q3aYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3a q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3aYesLittle"
                                                            ${page.checked('Q3aYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3a q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3aNo"
                                                            ${page.checked('Q3aNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3a q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3aCmt"><carlos:encode value="${page.values.Q3aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">b.</td>
                                                    <td id="q3b"><span style='text-decoration: underline'><fmt:message key="form.sf36.q3b"/></span>, such as moving a table, pushing a vacuum
                                                        cleaner,
                                                        bowling, or playing golf
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3b q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3bYesLot"
                                                            ${page.checked('Q3bYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3b q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3bYesLittle"
                                                            ${page.checked('Q3bYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3b q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3bNo"
                                                            ${page.checked('Q3bNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3b q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3bCmt"><carlos:encode value="${page.values.Q3bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">c.</td>
                                                    <td id="q3c" class="valign-middle"><fmt:message key="form.sf36.q3c"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3c q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3cYesLot"
                                                            ${page.checked('Q3cYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3c q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3cYesLittle"
                                                            ${page.checked('Q3cYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3c q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3cNo"
                                                            ${page.checked('Q3cNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3c q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3cCmt"><carlos:encode value="${page.values.Q3cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">d.</td>
                                                    <td id="q3d" class="valign-middle"><fmt:message key="form.sf36.q3d"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3d q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3dYesLot"
                                                            ${page.checked('Q3dYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3d q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3dYesLittle"
                                                            ${page.checked('Q3dYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3d q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3dNo"
                                                            ${page.checked('Q3dNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3d q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3dCmt"><carlos:encode value="${page.values.Q3dCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">e.</td>
                                                    <td id="q3e" class="valign-middle"><fmt:message key="form.sf36.q3e"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3e q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3eYesLot"
                                                            ${page.checked('Q3eYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3e q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3eYesLittle"
                                                            ${page.checked('Q3eYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3e q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3eNo"
                                                            ${page.checked('Q3eNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3e q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3eCmt"><carlos:encode value="${page.values.Q3eCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">f.</td>
                                                    <td id="q3f" class="valign-middle"><fmt:message key="form.sf36.q3f"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3f q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3fYesLot"
                                                            ${page.checked('Q3fYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3f q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3fYesLittle"
                                                            ${page.checked('Q3fYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3f q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3fNo"
                                                            ${page.checked('Q3fNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3f q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3fCmt"><carlos:encode value="${page.values.Q3fCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">g.</td>
                                                    <td id="q3g" class="valign-middle"><fmt:message key="form.sf36.q3g"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3g q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3gYesLot"
                                                            ${page.checked('Q3gYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3g q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3gYesLittle"
                                                            ${page.checked('Q3gYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3g q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3gNo"
                                                            ${page.checked('Q3gNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3g q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3gCmt"><carlos:encode value="${page.values.Q3gCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">h.</td>
                                                    <td id="q3h" class="valign-middle"><fmt:message key="form.sf36.q3h"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3h q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3hYesLot"
                                                            ${page.checked('Q3hYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3h q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3hYesLittle"
                                                            ${page.checked('Q3hYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3h q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3hNo"
                                                            ${page.checked('Q3hNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3h q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3hCmt"><carlos:encode value="${page.values.Q3hCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">i.</td>
                                                    <td id="q3i" class="valign-middle"><fmt:message key="form.sf36.q3i"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3i q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3iYesLot"
                                                            ${page.checked('Q3iYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3i q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3iYesLittle"
                                                            ${page.checked('Q3iYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3i q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3iNo"
                                                            ${page.checked('Q3iNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3i q3-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q3iCmt"><carlos:encode value="${page.values.Q3iCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">j.</td>
                                                    <td id="q3j" class="valign-middle"><fmt:message key="form.sf36.q3j"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3j q3-yesLimitedALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3jYesLot"
                                                            ${page.checked('Q3jYesLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3j q3-yesLimitedALittle" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3jYesLittle"
                                                            ${page.checked('Q3jYesLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q3j q3-noNotLimitedAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q3jNo"
                                                            ${page.checked('Q3jNo')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q3j q3-comments"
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
                            <td class="align-left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><fmt:message key="form.sf36.previousPage"/></button></td>
                            <td class="align-right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.sf36.nextPage"/></button></td>
                        </tr>
                    </table>

                    <table role="presentation" style="width: 740px; height: 85%; display: none" id="page3" class="cell-spacing-0 cell-padding-0">
                        <tr>
                            <td colspan="2">
                                <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 740px; height: 620px">
                                    <tr>
                                        <td class="heading-cell valign-top" style="width: 3%">4.</td>
                                        <td id="q4" class="heading-cell valign-top question">During the <span
                                                style="text-decoration: underline">past 4 weeks</span>, how much
                                            of the time have you had any of the following problems with your
                                            work or other regular daily activities <span
                                                    style="text-decoration: underline">as a result of your
                                                physical health</span>?
                                        </td>
                                    </tr>

                                    <tr>
                                        <td colspan="2" class="valign-top">
                                            <table>
                                                <tr class="question">
                                                    <td style="width: 3%"></td>
                                                    <td style="width: 35%"></td>
                                                    <th id="q4-allOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.allOfTheTime"/></th>
                                                    <th id="q4-mostOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.mostOfTheTime"/></th>
                                                    <th id="q4-someOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.someOfTheTime"/></th>
                                                    <th id="q4-aLittleOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.aLittleOfTheTime"/></th>
                                                    <th id="q4-noneOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.noneOfTheTime"/></th>
                                                    <th id="q4-comments" scope="col" class="align-center" style="width: 22%"><fmt:message key="form.sf36.opt.comments"/></th>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">a.</td>
                                                    <td id="q4a">Cut down on the <span
                                                            style='text-decoration: underline'>amount of time</span> you
                                                        spent on work or other activities
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4a q4-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aAll"
                                                            ${page.checked('Q4aAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4a q4-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aMost"
                                                            ${page.checked('Q4aMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4a q4-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aSome"
                                                            ${page.checked('Q4aSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4a q4-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aLittle"
                                                            ${page.checked('Q4aLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4a q4-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4aNone"
                                                            ${page.checked('Q4aNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q4a q4-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q4aCmt"><carlos:encode value="${page.values.Q4aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">b.</td>
                                                    <td id="q4b"><fmt:message key="form.sf36.q4b"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4b q4-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bAll"
                                                            ${page.checked('Q4bAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4b q4-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bMost"
                                                            ${page.checked('Q4bMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4b q4-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bSome"
                                                            ${page.checked('Q4bSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4b q4-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bLittle"
                                                            ${page.checked('Q4bLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4b q4-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4bNone"
                                                            ${page.checked('Q4bNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q4b q4-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q4bCmt"><carlos:encode value="${page.values.Q4bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">c.</td>
                                                    <td id="q4c"><fmt:message key="form.sf36.q4c"/>
                                                    </td>

                                                    <td class="align-center bg-white"><input aria-labelledby="q4c q4-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cAll"
                                                            ${page.checked('Q4cAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4c q4-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cMost"
                                                            ${page.checked('Q4cMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4c q4-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cSome"
                                                            ${page.checked('Q4cSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4c q4-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cLittle"
                                                            ${page.checked('Q4cLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4c q4-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4cNone"
                                                            ${page.checked('Q4cNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q4c q4-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q4cCmt"><carlos:encode value="${page.values.Q4cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">d.</td>
                                                    <td id="q4d"><fmt:message key="form.sf36.q4d"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4d q4-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dAll"
                                                            ${page.checked('Q4dAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4d q4-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dMost"
                                                            ${page.checked('Q4dMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4d q4-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dSome"
                                                            ${page.checked('Q4dSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4d q4-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dLittle"
                                                            ${page.checked('Q4dLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q4d q4-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q4dNone"
                                                            ${page.checked('Q4dNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q4d q4-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q4dCmt"><carlos:encode value="${page.values.Q4dCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="heading-cell valign-top" style="width: 3%">5.</td>
                                        <td id="q5" class="heading-cell valign-top question"><fmt:message key="form.sf36.q4Prompt"/>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td colspan="2" class="valign-top">
                                            <table>
                                                <tr class="question">
                                                    <td style="width: 3%"></td>
                                                    <td style="width: 35%"></td>
                                                    <th id="q5-allOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.allOfTheTime"/></th>
                                                    <th id="q5-mostOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.mostOfTheTime"/></th>
                                                    <th id="q5-someOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.someOfTheTime"/></th>
                                                    <th id="q5-aLittleOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.aLittleOfTheTime"/></th>
                                                    <th id="q5-noneOfTheTime" scope="col" class="align-center" style="width: 8%"><fmt:message key="form.sf36.opt.noneOfTheTime"/></th>
                                                    <th id="q5-comments" scope="col" class="align-center" style="width: 22%"><fmt:message key="form.sf36.opt.comments"/></th>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">a.</td>
                                                    <td id="q5a">Cut down on the <span
                                                            style='text-decoration: underline'>amount of time</span> you
                                                        spent on work or other activities
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5a q5-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aAll"
                                                            ${page.checked('Q5aAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5a q5-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aMost"
                                                            ${page.checked('Q5aMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5a q5-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aSome"
                                                            ${page.checked('Q5aSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5a q5-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aLittle"
                                                            ${page.checked('Q5aLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5a q5-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5aNone"
                                                            ${page.checked('Q5aNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q5a q5-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q5aCmt"><carlos:encode value="${page.values.Q5aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">b.</td>
                                                    <td id="q5b"><fmt:message key="form.sf36.q4b"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5b q5-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bAll"
                                                            ${page.checked('Q5bAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5b q5-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bMost"
                                                            ${page.checked('Q5bMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5b q5-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bSome"
                                                            ${page.checked('Q5bSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5b q5-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bLittle"
                                                            ${page.checked('Q5bLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5b q5-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5bNone"
                                                            ${page.checked('Q5bNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q5b q5-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q5bCmt"><carlos:encode value="${page.values.Q5bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">c.</td>
                                                    <td id="q5c"><fmt:message key="form.sf36.q5c"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5c q5-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cAll"
                                                            ${page.checked('Q5cAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5c q5-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cMost"
                                                            ${page.checked('Q5cMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5c q5-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cSome"
                                                            ${page.checked('Q5cSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5c q5-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cLittle"
                                                            ${page.checked('Q5cLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q5c q5-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q5cNone"
                                                            ${page.checked('Q5cNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q5c q5-comments"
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
                            <td class="align-left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><fmt:message key="form.sf36.previousPage"/></button></td>
                            <td class="align-right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.sf36.nextPage"/></button></td>
                        </tr>
                    </table>

                    <table role="presentation" style="width: 740px; height: 85%; display: none" id="page4" class="cell-spacing-0 cell-padding-0">
                        <tr>
                            <td colspan='2'>
                                <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 740px; height: 620px">
                                    <tr>
                                        <td class="heading-cell valign-top">6.</td>
                                        <td id="q6" colspan="3" class="heading-cell valign-top question"><fmt:message key="form.sf36.q6Prompt"/>
                                        </td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q6 Q6NotAtAll-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q6NotAtAll"
                                                ${page.checked('Q6NotAtAll')} /></td>
                                        <td id="Q6NotAtAll-text" style="width: 45%"><fmt:message key="form.sf36.opt.notAtAll"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q6 Q6QuiteABit-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q6QuiteABit"
                                                ${page.checked('Q6QuiteABit')} /></td>
                                        <td id="Q6QuiteABit-text" style="width: 45%"><fmt:message key="form.sf36.opt.quiteABit"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q6 Q6Slightly-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q6Slightly"
                                                ${page.checked('Q6Slightly')} /></td>
                                        <td id="Q6Slightly-text" style="width: 45%"><fmt:message key="form.sf36.opt.slightly"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q6 Q6Extremely-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q6Extremely"
                                                ${page.checked('Q6Extremely')} /></td>
                                        <td id="Q6Extremely-text" style="width: 45%"><fmt:message key="form.sf36.opt.extremely"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q6 Q6Moderately-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q6Moderately"
                                                ${page.checked('Q6Moderately')} /></td>
                                        <td id="Q6Moderately-text" style="width: 45%"><fmt:message key="form.sf36.opt.moderately"/></td>
                                        <td style="width: 5%"></td>
                                        <td style="width: 45%"></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td></td>
                                        <td colspan="3"><span id="Q6Cmt-text"><fmt:message key="form.sf36.opt.comments"/>:</span> <input aria-labelledby="q6 Q6Cmt-text" type="text" class="textbox"
                                                                         size="80" name="Q6Cmt"
                                                                         value="<carlos:encode value="${page.values.Q6Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="heading-cell">7.</td>
                                        <td id="q7" colspan="3" class="heading-cell question"><fmt:message key="form.sf36.q7Prompt"/>
                                        </td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q7 Q7None-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q7None"
                                                ${page.checked('Q7None')} /></td>
                                        <td id="Q7None-text" style="width: 45%"><fmt:message key="form.sf36.opt.none"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q7 Q7Moderate-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q7Moderate"
                                                ${page.checked('Q7Moderate')} /></td>
                                        <td id="Q7Moderate-text" style="width: 45%"><fmt:message key="form.sf36.opt.moderate"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q7 Q7VeryMild-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q7VeryMild"
                                                ${page.checked('Q7VeryMild')} /></td>
                                        <td id="Q7VeryMild-text" style="width: 45%"><fmt:message key="form.sf36.opt.veryMild"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q7 Q7Severe-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q7Severe"
                                                ${page.checked('Q7Severe')} /></td>
                                        <td id="Q7Severe-text" style="width: 45%"><fmt:message key="form.sf36.opt.severe"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q7 Q7Mild-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q7Mild"
                                                ${page.checked('Q7Mild')} /></td>
                                        <td id="Q7Mild-text" style="width: 45%"><fmt:message key="form.sf36.opt.mild"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q7 Q7VerySevere-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q7VerySevere"
                                                ${page.checked('Q7VerySevere')} /></td>
                                        <td id="Q7VerySevere-text" style="width: 45%"><fmt:message key="form.sf36.opt.verySevere"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td></td>
                                        <td colspan="3"><span id="Q7Cmt-text"><fmt:message key="form.sf36.opt.comments"/>:</span> <input aria-labelledby="q7 Q7Cmt-text" type="text" class="textbox"
                                                                         size="80" name="Q7Cmt"
                                                                         value="<carlos:encode value="${page.values.Q7Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="heading-cell valign-top">8.</td>
                                        <td id="q8" colspan="3" class="heading-cell valign-top question"><fmt:message key="form.sf36.q8Prompt"/>
                                        </td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q8 Q8NotAtAll-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q8NotAtAll"
                                                ${page.checked('Q8NotAtAll')} /></td>
                                        <td id="Q8NotAtAll-text" style="width: 45%"><fmt:message key="form.sf36.opt.notAtAll"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q8 Q8QuiteABit-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q8QuiteABit"
                                                ${page.checked('Q8QuiteABit')} /></td>
                                        <td id="Q8QuiteABit-text" style="width: 45%"><fmt:message key="form.sf36.opt.quiteABit"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q8 Q8Slightly-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q8Slightly"
                                                ${page.checked('Q8Slightly')} /></td>
                                        <td id="Q8Slightly-text" style="width: 45%"><fmt:message key="form.sf36.opt.aLittleBit"/></td>
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q8 Q8Extremely-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q8Extremely"
                                                ${page.checked('Q8Extremely')} /></td>
                                        <td id="Q8Extremely-text" style="width: 45%"><fmt:message key="form.sf36.opt.extremely"/></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td class="align-right" style="width: 5%"><input aria-labelledby="q8 Q8Moderately-text" type="checkbox"
                                                                            class="bigCheckbox" name="Q8Moderately"
                                                ${page.checked('Q8Moderately')} /></td>
                                        <td id="Q8Moderately-text" style="width: 45%"><fmt:message key="form.sf36.opt.moderately"/></td>
                                        <td style="width: 5%"></td>
                                        <td style="width: 45%"></td>
                                    </tr>
                                    <tr class="bg-white">
                                        <td></td>
                                        <td colspan="3"><span id="Q8Cmt-text"><fmt:message key="form.sf36.opt.comments"/>:</span> <input aria-labelledby="q8 Q8Cmt-text" type="text" class="textbox"
                                                                         size="80" name="Q8Cmt"
                                                                         value="<carlos:encode value="${page.values.Q8Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table role="presentation" class="cell-spacing-0 cell-padding-0" style="height: 100px">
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
                            <td class="align-left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><fmt:message key="form.sf36.previousPage"/></button></td>
                            <td class="align-right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.sf36.nextPage"/></button></td>
                        </tr>
                    </table>

                    <table role="presentation" style="width: 740px; height: 85%; display: none" id="page5" class="cell-spacing-0 cell-padding-0">
                        <tr>
                            <td colspan="2">
                                <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 740px; height: 620px">
                                    <tr>
                                        <td class="heading-cell valign-top" style="width: 2%">9.</td>
                                        <td id="q9" class="heading-cell valign-top question">These questions are about
                                            how you feel and how things have been with you <span
                                                    style="text-decoration: underline">during the past month</span>.
                                            For each question, please give the one answer that comes closest
                                            to the way you have been feeling. How much of the time during the
                                            <span style="text-decoration: underline">past 4 weeks</span>...
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="valign-top">
                                            <table>
                                                <tr class="question">
                                                    <td style="width: 2%"></td>
                                                    <td style="width: 35%"></td>
                                                    <th id="q9-allOfTheTime" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.allOfTheTime"/></th>
                                                    <th id="q9-mostOfTheTime" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.mostOfTheTime"/></th>
                                                    <th id="q9-someOfTheTime" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.someOfTheTime"/></th>
                                                    <th id="q9-aLittleOfTheTime" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.aLittleOfTheTime"/></th>
                                                    <th id="q9-noneOfTheTime" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.noneOfTheTime"/></th>
                                                    <th id="q9-comments" scope="col" class="valign-top align-center" style="width: 22%"><fmt:message key="form.sf36.opt.comments"/></th>
                                                </tr>
                                                <tr>
                                                    <td>a.</td>
                                                    <td id="q9a"><fmt:message key="form.sf36.q9a"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9a q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aAll"
                                                            ${page.checked('Q9aAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9a q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aMost"
                                                            ${page.checked('Q9aMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9a q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aSome"
                                                            ${page.checked('Q9aSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9a q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aLittle"
                                                            ${page.checked('Q9aLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9a q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9aNone"
                                                            ${page.checked('Q9aNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9a q9-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9aCmt"><carlos:encode value="${page.values.Q9aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">b.</td>
                                                    <td id="q9b"><fmt:message key="form.sf36.q9b"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9b q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bAll"
                                                            ${page.checked('Q9bAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9b q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bMost"
                                                            ${page.checked('Q9bMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9b q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bSome"
                                                            ${page.checked('Q9bSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9b q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bLittle"
                                                            ${page.checked('Q9bLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9b q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9bNone"
                                                            ${page.checked('Q9bNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9b q9-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9bCmt"><carlos:encode value="${page.values.Q9bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">c.</td>
                                                    <td id="q9c"><fmt:message key="form.sf36.q9c"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9c q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cAll"
                                                            ${page.checked('Q9cAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9c q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cMost"
                                                            ${page.checked('Q9cMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9c q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cSome"
                                                            ${page.checked('Q9cSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9c q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cLittle"
                                                            ${page.checked('Q9cLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9c q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9cNone"
                                                            ${page.checked('Q9cNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9c q9-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9cCmt"><carlos:encode value="${page.values.Q9cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">d.</td>
                                                    <td id="q9d"><fmt:message key="form.sf36.q9d"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9d q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dAll"
                                                            ${page.checked('Q9dAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9d q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dMost"
                                                            ${page.checked('Q9dMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9d q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dSome"
                                                            ${page.checked('Q9dSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9d q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dLittle"
                                                            ${page.checked('Q9dLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9d q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9dNone"
                                                            ${page.checked('Q9dNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9d q9-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9dCmt"><carlos:encode value="${page.values.Q9dCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>e.</td>
                                                    <td id="q9e"><fmt:message key="form.sf36.q9e"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9e q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eAll"
                                                            ${page.checked('Q9eAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9e q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eMost"
                                                            ${page.checked('Q9eMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9e q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eSome"
                                                            ${page.checked('Q9eSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9e q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eLittle"
                                                            ${page.checked('Q9eLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9e q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9eNone"
                                                            ${page.checked('Q9eNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9e q9-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9eCmt"><carlos:encode value="${page.values.Q9eCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">f.</td>
                                                    <td id="q9f"><fmt:message key="form.sf36.q9f"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9f q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fAll"
                                                            ${page.checked('Q9fAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9f q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fMost"
                                                            ${page.checked('Q9fMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9f q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fSome"
                                                            ${page.checked('Q9fSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9f q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fLittle"
                                                            ${page.checked('Q9fLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9f q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9fNone"
                                                            ${page.checked('Q9fNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9f q9-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9fCmt"><carlos:encode value="${page.values.Q9fCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>g.</td>
                                                    <td id="q9g"><fmt:message key="form.sf36.q9g"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9g q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gAll"
                                                            ${page.checked('Q9gAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9g q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gMost"
                                                            ${page.checked('Q9gMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9g q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gSome"
                                                            ${page.checked('Q9gSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9g q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gLittle"
                                                            ${page.checked('Q9gLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9g q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9gNone"
                                                            ${page.checked('Q9gNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9g q9-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9gCmt"><carlos:encode value="${page.values.Q9gCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>h.</td>
                                                    <td id="q9h"><fmt:message key="form.sf36.q9h"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9h q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hAll"
                                                            ${page.checked('Q9hAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9h q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hMost"
                                                            ${page.checked('Q9hMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9h q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hSome"
                                                            ${page.checked('Q9hSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9h q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hLittle"
                                                            ${page.checked('Q9hLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9h q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9hNone"
                                                            ${page.checked('Q9hNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9h q9-comments"
                                                            class="textbox" cols="15" rows="2"
                                                            name="Q9hCmt"><carlos:encode value="${page.values.Q9hCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>i.</td>
                                                    <td id="q9i"><fmt:message key="form.sf36.q9i"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9i q9-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iAll"
                                                            ${page.checked('Q9iAll')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9i q9-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iMost"
                                                            ${page.checked('Q9iMost')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9i q9-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iSome"
                                                            ${page.checked('Q9iSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9i q9-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iLittle"
                                                            ${page.checked('Q9iLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q9i q9-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q9iNone"
                                                            ${page.checked('Q9iNone')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q9i q9-comments"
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
                            <td class="align-left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><fmt:message key="form.sf36.previousPage"/></button></td>
                            <td class="align-right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.sf36.nextPage"/></button></td>
                        </tr>
                    </table>

                    <table role="presentation" style="width: 740px; height: 85%; display: none" id="page6" class="cell-spacing-0 cell-padding-0">
                        <tr>
                            <td colspan="2" class="valign-top">
                                <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 740px; height: 620px">
                                    <tr>
                                        <td class="heading-cell valign-top" style="width: 3%">10.</td>
                                        <td id="q10" class="heading-cell valign-top question"><fmt:message key="form.sf36.q10Prompt"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="valign-top">
                                            <table>
                                                <tr class="question">
                                                    <td style="width: 3%"></td>
                                                    <th id="q10-allOfTheTime" scope="col" class="valign-top align-center" style="width: 14%"><fmt:message key="form.sf36.opt.allOfTheTime"/></th>
                                                    <th id="q10-mostOfTheTime" scope="col" class="valign-top align-center" style="width: 14%"><fmt:message key="form.sf36.opt.mostOfTheTime"/></th>
                                                    <th id="q10-someOfTheTime" scope="col" class="valign-top align-center" style="width: 14%"><fmt:message key="form.sf36.opt.someOfTheTime"/></th>
                                                    <th id="q10-aLittleOfTheTime" scope="col" class="valign-top align-center" style="width: 14%"><fmt:message key="form.sf36.opt.aLittleOfTheTime"/>
                                                    </th>
                                                    <th id="q10-noneOfTheTime" scope="col" class="valign-top align-center" style="width: 14%"><fmt:message key="form.sf36.opt.noneOfTheTime"/></th>
                                                    <th id="q10-comments" scope="col" class="valign-top align-center" style="width: 27%"><fmt:message key="form.sf36.opt.comments"/></th>
                                                </tr>
                                                <tr>
                                                    <td></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q10 q10-allOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10All"
                                                            ${page.checked('Q10All')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q10 q10-mostOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10Most"
                                                            ${page.checked('Q10Most')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q10 q10-someOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10Some"
                                                            ${page.checked('Q10Some')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q10 q10-aLittleOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10Little"
                                                            ${page.checked('Q10Little')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q10 q10-noneOfTheTime" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q10None"
                                                            ${page.checked('Q10None')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q10 q10-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q10Cmt"><carlos:encode value="${page.values.Q10Cmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="heading-cell valign-top" style="width: 3%">11.</td>
                                        <td id="q11" class="heading-cell valign-top question"><fmt:message key="form.sf36.q11Prompt"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="valign-top">
                                            <table>
                                                <tr class="question">
                                                    <td style="width: 3%"></td>
                                                    <td style="width: 30%"></td>
                                                    <th id="q11-definitelyTrue" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.definitelyTrue"/></th>
                                                    <th id="q11-mostlyTrue" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.mostlyTrue"/></th>
                                                    <th id="q11-dontKnow" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.dontKnow"/></th>
                                                    <th id="q11-mostlyFalse" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.mostlyFalse"/></th>
                                                    <th id="q11-definitelyFalse" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.definitelyFalse"/>
                                                    </th>
                                                    <th id="q11-comments" scope="col" class="valign-top align-center" style="width: 27%"><fmt:message key="form.sf36.opt.comments"/></th>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">a.</td>
                                                    <td id="q11a"><fmt:message key="form.sf36.q11a"/>
                                                    </td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11a q11-definitelyTrue" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aDefTrue"
                                                            ${page.checked('Q11aDefTrue')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11a q11-mostlyTrue" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aMostTrue"
                                                            ${page.checked('Q11aMostTrue')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11a q11-dontKnow" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aNotSure"
                                                            ${page.checked('Q11aNotSure')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11a q11-mostlyFalse" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aMostFalse"
                                                            ${page.checked('Q11aMostFalse')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11a q11-definitelyFalse" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11aDefFalse"
                                                            ${page.checked('Q11aDefFalse')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q11a q11-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q11aCmt"><carlos:encode value="${page.values.Q11aCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">b.</td>
                                                    <td id="q11b"><fmt:message key="form.sf36.q11b"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11b q11-definitelyTrue" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bDefTrue"
                                                            ${page.checked('Q11bDefTrue')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11b q11-mostlyTrue" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bMostTrue"
                                                            ${page.checked('Q11bMostTrue')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11b q11-dontKnow" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bNotSure"
                                                            ${page.checked('Q11bNotSure')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11b q11-mostlyFalse" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bMostFalse"
                                                            ${page.checked('Q11bMostFalse')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11b q11-definitelyFalse" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11bDefFalse"
                                                            ${page.checked('Q11bDefFalse')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q11b q11-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q11bCmt"><carlos:encode value="${page.values.Q11bCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="valign-top">c.</td>
                                                    <td id="q11c"><fmt:message key="form.sf36.q11c"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11c q11-definitelyTrue" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cDefTrue"
                                                            ${page.checked('Q11cDefTrue')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11c q11-mostlyTrue" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cMostTrue"
                                                            ${page.checked('Q11cMostTrue')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11c q11-dontKnow" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cNotSure"
                                                            ${page.checked('Q11cNotSure')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11c q11-mostlyFalse" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cMostFalse"
                                                            ${page.checked('Q11cMostFalse')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11c q11-definitelyFalse" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11cDefFalse"
                                                            ${page.checked('Q11cDefFalse')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q11c q11-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q11cCmt"><carlos:encode value="${page.values.Q11cCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>d.</td>
                                                    <td id="q11d"><fmt:message key="form.sf36.q11d"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11d q11-definitelyTrue" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dDefTrue"
                                                            ${page.checked('Q11dDefTrue')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11d q11-mostlyTrue" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dMostTrue"
                                                            ${page.checked('Q11dMostTrue')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11d q11-dontKnow" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dNotSure"
                                                            ${page.checked('Q11dNotSure')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11d q11-mostlyFalse" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dMostFalse"
                                                            ${page.checked('Q11dMostFalse')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q11d q11-definitelyFalse" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q11dDefFalse"
                                                            ${page.checked('Q11dDefFalse')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q11d q11-comments"
                                                            class="textbox" cols="20" rows="2"
                                                            name="Q11dCmt"><carlos:encode value="${page.values.Q11dCmt}" context="html"/></textarea>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="heading-cell valign-top" style="width: 3%">12.</td>
                                        <td id="q12" class="heading-cell valign-top question"><fmt:message key="form.sf36.q12Prompt"/> <input aria-labelledby="q12" type="checkbox" class="bigCheckbox" name="Q12aNotAns"
                                                    ${page.checked('Q12aNotAns')} /></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="valign-top">
                                            <table>
                                                <tr class="question">
                                                    <td style="width: 3%"></td>
                                                    <td style="width: 30%"></td>
                                                    <th id="q12-notAtAll" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.notAtAll"/></th>
                                                    <th id="q12-aLittleBit" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.aLittleBit"/></th>
                                                    <th id="q12-somewhat" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.somewhat"/></th>
                                                    <th id="q12-quiteALot" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.quiteALot"/></th>
                                                    <th id="q12-veryMuch" scope="col" class="valign-top align-center" style="width: 8%"><fmt:message key="form.sf36.opt.veryMuch"/></th>
                                                    <th id="q12-comments" scope="col" class="valign-top align-center" style="width: 27%"><fmt:message key="form.sf36.opt.comments"/></th>
                                                </tr>
                                                <tr>
                                                    <td class="valign-middle">a.</td>
                                                    <td id="q12a"><fmt:message key="form.sf36.q12a"/></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q12a q12-notAtAll" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aNot"
                                                            ${page.checked('Q12aNot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q12a q12-aLittleBit" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aLittle"
                                                            ${page.checked('Q12aLittle')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q12a q12-somewhat" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aSome"
                                                            ${page.checked('Q12aSome')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q12a q12-quiteALot" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aLot"
                                                            ${page.checked('Q12aLot')} /></td>
                                                    <td class="align-center bg-white"><input aria-labelledby="q12a q12-veryMuch" type="checkbox"
                                                                                              class="bigCheckbox"
                                                                                              name="Q12aMuch"
                                                            ${page.checked('Q12aMuch')} /></td>
                                                    <td class="align-center bg-white"><textarea aria-labelledby="q12a q12-comments"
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
                            <td class="align-left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><fmt:message key="form.sf36.previousPage"/></button></td>
                            <td>&nbsp;</td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="valign-top">
                    <table role="presentation" class="Head" style="height: 5%">
                        <tr>
                            <td class="align-left">
                                <c:if test="${!page.viewOnly}">
                                <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="questionnaire.save"/>
                                <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="questionnaire.save-exit"/>
                                </c:if>
                                <input type="button" value="<fmt:message key='global.btnExit'/>" data-on-click="questionnaire.exit"/>
                                <input type="button" value="<fmt:message key='global.btnPrint'/>" data-on-click="print-page"/>
                            </td>
                            <td class="align-right"><fmt:message key="form.sf36.studyId"/> <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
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
