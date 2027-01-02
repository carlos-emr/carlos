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
        <title><fmt:message key="form.2MinWalk.stable.title"/></title>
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
    <fmt:message key="form.2MinWalk.stable.msgDistanceFormat" var="distanceFormatMessage"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="rehab-part-a" data-config='{"choiceFormat":[["Q1tried","Q1SemiTandem10"],["Q3Unable","Q3From13To16s"]],"checks":[{"start":"distance","end":"Q3Cmt","minCheck":2,"minText":3}],"saveChecksForm":true,"distanceField":"distance"}' data-distance-format-message="${carlos:forHtmlAttribute(distanceFormatMessage)}">
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="2MinWalk"/>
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
                            <th class="subject"><fmt:message key="form.2MinWalk.stable.heading"/></th>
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
                                        <th colspan="5"><fmt:message key="form.2MinWalk.stable.section.walk"/></th>
                                    </tr>
                                    <tr>
                                        <td valign="top" align="right">
                                            <ul aria-hidden="true" style="margin: 0; padding: 0; list-style-position: inside"><li></li></ul>
                                        </td>
                                        <td valign="top" colspan="4">"Please walk as quickly and as
                                            safely as possible for 2 minutes. I will let you know when the
                                            time is up."
                                        </td>
                                    </tr>
                                    <tr>
                                        <td valign="top" align="right">
                                            <ul aria-hidden="true" style="margin: 0; padding: 0; list-style-position: inside"><li></li></ul>
                                        </td>
                                        <td valign="top" colspan="4">Assessor should time and
                                            measure the distance the respondent walks
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td></td>
                                        <td colspan="4"><fmt:message key="form.2MinWalk.distance"/>: <input type="text" size="10"
                                                                         name="distance"
                                                                         value="<carlos:encode value="${page.values.distance}" context="htmlAttribute"/>"/>
                                            <fmt:message key="form.2MinWalk.stable.unitMeter"/>
                                        </td>
                                    </tr>
                                    <tr class="title">
                                        <th colspan="5"><fmt:message key="form.2MinWalk.section.lowerExtremityFunctionTest"/></th>
                                    </tr>
                                    <tr>
                                        <th>1.</th>
                                        <th colspan="4" class="question" id="walk-balance"><fmt:message key="form.2MinWalk.balance"/></th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1tried"
                                                ${page.checked('Q1tried')} /></td>
                                        <td width="40%"><fmt:message key="form.2MinWalk.triedButUnable"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1FullTandem3To9"
                                                ${page.checked('Q1FullTandem3To9')} /></td>
                                        <td style="width: 55%"><fmt:message key="form.2MinWalk.stable.fullTandem3To9Secs"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1SideBySide10"
                                                ${page.checked('Q1SideBySide10')} /></td>
                                        <td style="width: 40%"><fmt:message key="form.2MinWalk.stable.sideBySide10Secs"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1FullTandem10"
                                                ${page.checked('Q1FullTandem10')} /></td>
                                        <td style="width: 55%"><fmt:message key="form.2MinWalk.stable.fullTandem10Secs"/></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q1SemiTandem10"
                                                ${page.checked('Q1SemiTandem10')} /></td>
                                        <td style="width: 40%"><fmt:message key="form.2MinWalk.stable.semiTandem10Secs"/></td>
                                        <td width="5%"></td>
                                        <td width="55%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <label id="walk-comments-1-label" for="walk-comments-1"><fmt:message key="form.2MinWalk.stable.comments"/></label>
                                            <input type="text" size="80" id="walk-comments-1"
                                                   name="Q1Cmt" aria-labelledby="walk-balance walk-comments-1-label"
                                                   value="<carlos:encode value="${page.values.Q1Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th>2.</th>
                                        <th colspan="4" class="question" id="walk-measured" lang="en">Measured Walk (May use
                                            walking aids)
                                        </th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <ul style="margin: 0; padding: 0; list-style-position: inside">
                                                <li>Measure 8 feet (But allow 10 feet in which they can
                                                    walk)
                                                </li>
                                                <li><fmt:message key="${page.formId gt 0 ? 'form.2MinWalk.unmarked.walkPrompt' : 'form.2MinWalk.stable.walkPrompt'}"/></li>
                                                <li><fmt:message key="${page.formId gt 0 ? 'form.2MinWalk.unmarked.beginTiming' : 'form.2MinWalk.stable.beginTiming'}"/></li>
                                                <li><fmt:message key="form.2MinWalk.stable.recordSeconds"/></li>
                                                <li>Repeat walk</li>
                                            </ul>
                                            <br>
                                            * Should begin with feet together and end when both feet past the
                                            end of the ruler
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="2">Time 1:<input type="text" size="10"
                                                                      name="Q2time1"
                                                                      value="<carlos:encode value="${page.values.Q2time1}" context="htmlAttribute"/>"/>
                                        </td>
                                        <td width="5%" align="right"></td>
                                        <td width="55%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="2">Time 2:<input type="text" size="10"
                                                                      name="Q2time2"
                                                                      value="<carlos:encode value="${page.values.Q2time2}" context="htmlAttribute"/>"/>
                                        </td>
                                        <td width="5%" align="right"></td>
                                        <td width="55%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <span hidden id="walk-measured-section"><fmt:message key="form.2MinWalk.section.measuredWalk"/></span>
                                            <label id="walk-comments-2-label" for="walk-comments-2"><fmt:message key="form.2MinWalk.stable.comments"/></label>
                                            <input type="text" size="80" id="walk-comments-2"
                                                   name="Q2Cmt" aria-labelledby="walk-measured-section walk-comments-2-label"
                                                   value="<carlos:encode value="${page.values.Q2Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th>3.</th>
                                        <th colspan="4" class="question" id="walk-stands" lang="en">Chair Stands</th>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <ul style="margin: 0; padding: 0; list-style-position: inside">
                                                <li>Armless at front and straight backed chair 18" high and
                                                    16" deep
                                                </li>
                                                <li><fmt:message key="${page.formId gt 0 ? 'form.2MinWalk.unmarked.standPrompt' : 'form.2MinWalk.stable.standPrompt'}"/></li>
                                                <li>If they are not able to stand unaided, code "Can't
                                                    stand"
                                                </li>
                                                <li><fmt:message key="${page.formId gt 0 ? 'form.2MinWalk.unmarked.recordUnsafe' : 'form.2MinWalk.stable.recordUnsafe'}"/></li>
                                            </ul>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3Unable"
                                                ${page.checked('Q3Unable')} /></td>
                                        <td style="width: 40%"><fmt:message key="${page.formId gt 0 ? 'form.2MinWalk.unmarked.unableToStand' : 'form.2MinWalk.stable.unableToStand'}"/></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3From11To13s"
                                                ${page.checked('Q3From11To13s')} /></td>
                                        <td width="55%">(11.2 - 13.6 seconds)</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3LessThan16s"
                                                ${page.checked('Q3LessThan16s')} /></td>
                                        <td width="40%">(Greater than or equal to 16.7 seconds)</td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3LessThan11s"
                                                ${page.checked('Q3LessThan11s')} /></td>
                                        <td width="55%">(Less than or equal to 11.1 seconds)</td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="5%" align="right"><input type="checkbox"
                                                                            class="checkbox" name="Q3From13To16s"
                                                ${page.checked('Q3From13To16s')} /></td>
                                        <td width="40%">(13.7 - 16.6 seconds)</td>
                                        <td width="5%"></td>
                                        <td width="55%"></td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td colspan="4">
                                            <span hidden id="walk-stands-section"><fmt:message key="form.2MinWalk.section.chairStands"/></span>
                                            <label id="walk-comments-3-label" for="walk-comments-3"><fmt:message key="form.2MinWalk.stable.comments"/></label>
                                            <input type="text" size="80" id="walk-comments-3"
                                                   name="Q3Cmt" aria-labelledby="walk-stands-section walk-comments-3-label"
                                                   value="<carlos:encode value="${page.values.Q3Cmt}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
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
                                          data-on-click="rehab-part-a.save"/>
                                <input type="submit" value="<fmt:message key='global.saveExit'/>"
                                       data-on-click="rehab-part-a.save-exit"/>
                                </c:if> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          data-on-click="rehab-part-a.exit"/> <input type="button"
                                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                                         data-on-click="print-page"/>
                            </td>
                            <td style="text-align: right"><fmt:message key="form.common.studyId"/>: <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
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
