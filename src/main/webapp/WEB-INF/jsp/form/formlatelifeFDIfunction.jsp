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
        <title><fmt:message key="form.lateLifeFDI.function.title"/></title>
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
          data-start="rehabPartB.form" data-rehab-form="function">
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="LateLifeFDIFunction"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="1" cellpadding="0" width="735px"
               height="95%">
            <tr>
                <td valign="top" colspan="2">
                    <table border="0" cellspacing="0" cellpadding="0" width="735px"
                           height="10%">
                        <tr>
                            <th class="lefttopCell" width="17%">&nbsp;</th>
                            <th class="subject"><fmt:message key="form.lateLifeFDI.function.heading"/> <br>
                                <table style="display: none" id="subject2">
                                    <tr>
                                        <th class="subject" style="border: 0px">For those who use
                                            walking devices <br>
                                            <font style="font-size: 60%"> The following are questions
                                                only for people using canes, walkers, or other walking devices </font>.

                </td>
            </tr>
        </table>
        </th>
        </tr>
        </table>
        </td>
        </tr>
        <tr>
            <td bgcolor="#A9A9A9" valign="top" align="center" width="17%"
                style="border-right: 2px solid #A9A9A9;">
                <table>
                    <tr>
                        <td class="leftcol"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="instruction"><fmt:message key="form.lateLifeFDI.function.instructions"/></button></td>
                    </tr>
                    <tr>
                        <td></td>
                    </tr>
                    <tr>
                        <td class="leftcol"><a href="${pageContext.request.contextPath}/form/formlatelifefunctionvisualAid1" target="_blank" rel="noopener"
                                               data-on-click="open-window" data-window="functionVisualAid1" data-window-size="640x768"
                                               title="for core questions">Visual Aid 1</a></td>
                    </tr>
                    <tr>
                        <td></td>
                    </tr>
                    <tr>
                        <td class="leftcol"><a href="${pageContext.request.contextPath}/form/formlatelifefunctionvisualAid2" target="_blank" rel="noopener"
                                               data-on-click="open-window" data-window="functionVisualAid2" data-window-size="600x768"
                                               title="for additional device questions">Visual Aid 2</a></td>
                    </tr>
                    <tr>
                        <td></td>
                    </tr>
                    <tr>
                        <td class="leftcol"><button type="button" class="link-button" data-on-click="rehabPartB.toggle" data-target="questionnaire"><fmt:message key="form.lateLifeFDI.function.questionnaire"/></button></td>
                    </tr>
                    <tr>
                        <td>
                            <table width="100%" style="display: none" id="questionnaire">
                                <tr>
                                    <td width="10%"></td>
                                    <td><a href="#page1" data-on-click="rehabPartB.show" data-page="page1"
                                           title="Core questions">&bull; <font style="font-size: 70%">Core</font></a>
                                    </td>
                                </tr>
                                <tr>
                                    <td width="10%"></td>
                                    <td><a href="#page5" data-on-click="rehabPartB.show" data-page="page5" data-validate="true"
                                           title="Additional questions for users of assistive devices">&bull;
                                        <font style="font-size: 70%">Additional</font></a></td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
            </td>
            <td width="83%">
                <table border="0" cellspacing="0" cellpadding="0" height="100%"
                       width="100%">
                    <tr>
                        <td valign="top">
                            <table border="0" cellspacing="0" cellpadding="0" height="85%"
                                   width="100%" id="instruction">
                                <tr>
                                    <td valign="top" colspan="2">
                                        <table width="100%" height="590px" border="0" cellspacing="0"
                                               cellpadding="0">
                                            <tr class="title">
                                                <th colspan="6"><fmt:message key="form.lateLifeFDI.function.instructions"/></th>
                                            </tr>
                                            <tr>
                                                <td>In this following section, I will ask you about your
                                                    ability to do specific activities as part of your daily
                                                    routines. I am interested in your <font
                                                            style="font-style: italic">sense of your ability</font> to
                                                    do
                                                    it on a typical day. It is not important that you actually do
                                                    the activity on a daily basis. In fact, I may mention some
                                                    activities that you do not do at all. You can still answer
                                                    these questions by assessing how difficult you <font
                                                            style="text-decoration: underline"> think</font> they would
                                                    be
                                                    for you to do on an average day. <br>
                                                    <br>
                                                    Factors that influence the level of difficulty you have may
                                                    include: pain, fatigue, fear, weakness, soreness, ailments,
                                                    health conditions, or disabilities. <br>
                                                    <br>
                                                    I want you to know how difficult the activity would be for you
                                                    to do <font style="text-decoration: underline"> without</font>
                                                    the help of someone else, and <font
                                                            style="text-decoration: underline">without</font> the use of
                                                    a
                                                    cane, walker or any other assistive walking device (or
                                                    wheelchair or scooter). <br>
                                                    <br>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td style="border: 1px solid #000000"><br>
                                                    <table>
                                                        <tr>
                                                            <td width="3%"></td>
                                                            <td><font style="font-weight: bold">Interviewer
                                                                personal note:</font> <br>
                                                                For the Function items, using fixed support is
                                                                acceptable
                                                                (e.g. holding onto furniture, walls), unless otherwise
                                                                specified in the item. <br>
                                                                <br>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td><br>
                                                    <fmt:message key="form.lateLifeFDI.function.showVisualAid"/> <br>
                                                    <br>
                                                    <table>
                                                        <tr>
                                                            <td width="10%"></td>
                                                            <td colspan="2"><fmt:message key="form.lateLifeFDI.function.chooseAnswers"/></td>
                                                        </tr>
                                                        <tr>
                                                            <td></td>
                                                            <td width="10%"></td>
                                                            <td><font style="font-weight: bold"><fmt:message key="form.lateLifeFDI.function.none"/></font>
                                                        </tr>
                                                        <tr>
                                                            <td></td>
                                                            <td width="10%"></td>
                                                            <td><font style="font-weight: bold"><fmt:message key="form.lateLifeFDI.function.aLittle"/></font>
                                                        </tr>
                                                        <tr>
                                                            <td></td>
                                                            <td width="10%"></td>
                                                            <td><font style="font-weight: bold"><fmt:message key="form.lateLifeFDI.function.some"/></font>
                                                        </tr>
                                                        <tr>
                                                            <td></td>
                                                            <td width="10%"></td>
                                                            <td><font style="font-weight: bold"><fmt:message key="form.lateLifeFDI.function.quiteALot"/></font>
                                                        </tr>
                                                        <tr>
                                                            <td></td>
                                                            <td width="10%"></td>
                                                            <td><span style="font-weight: bold"><fmt:message key="form.lateLifeFDI.disability.cannotDo"/></span>
                                                        </tr>
                                                    </table>
                                                    <br>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td><fmt:message key="form.lateLifeFDI.function.letsBegin"/></td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                            <table border="0" cellspacing="0" cellpadding="0"
                                   style="display: none" height="85%" width="100%" id="page1">
                                <tr>
                                    <td valign="top" colspan="2">
                                        <table width="100%" height="590px" border="0" cellspacing="1px"
                                               cellpadding="0">
                                            <tr class="title">
                                                <th colspan="7">
                                                    <table border="0" cellspacing="0" cellpadding="0">
                                                        <tr class="title">
                                                            <th><fmt:message key="form.lateLifeFDI.function.questionPrompt"/></th>
                                                        </tr>
                                                        <tr class="title">
                                                            <th align="left"><font
                                                                    style="font-size: 65%; text-align: left;"><fmt:message key="form.lateLifeFDI.function.withoutAssistiveDevice"/></font>
                                                        </tr>
                                                </th>
                                        </table>
                                        </th>
                                </tr>
                                <tr class="title">
                                    <td colspan="2"></td>
                                    <td width="5%"><font style="font-size: 65%;">None</font></td>
                                    <td width="5%"><font style="font-size: 65%;">A
                                        little</font></td>
                                    <td width="5%"><font style="font-size: 65%;">Some</font></td>
                                    <td width="5%"><font style="font-size: 65%;">Quite
                                        a lot</font></td>
                                    <td width="5%"><font style="font-size: 65%;">Cannot
                                        do</font></td>
                                </tr>
                                <tr>
                                    <td class="question" valign="top" width="5%">F1.</td>
                                    <td class="question" valign="top" width="45%">Unscrewing
                                        the lid off a previously unopened jar without using any devices
                                    </td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F1None"
                                            ${page.checked('F1None')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F1ALittle"
                                            ${page.checked('F1ALittle')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F1Some"
                                            ${page.checked('F1Some')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F1ALot"
                                            ${page.checked('F1ALot')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F1Cannot"
                                            ${page.checked('F1Cannot')} /></td>
                                </tr>
                                <tr>
                                    <td class="question" valign="top" width="5%">F2.</td>
                                    <td class="question" valign="top" width="45%">Going up &
                                        down a flight of stairs inside, using a handrail
                                    </td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F2None"
                                            ${page.checked('F2None')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F2ALittle"
                                            ${page.checked('F2ALittle')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F2Some"
                                            ${page.checked('F2Some')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F2ALot"
                                            ${page.checked('F2ALot')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F2Cannot"
                                            ${page.checked('F2Cannot')} /></td>
                                </tr>
                                <tr>
                                    <td class="question" valign="top" width="5%">F3.</td>
                                    <td class="question" valign="top" width="45%">Putting on
                                        and taking off long pants (including managing fasteners)
                                    </td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F3None"
                                            ${page.checked('F3None')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F3ALittle"
                                            ${page.checked('F3ALittle')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F3Some"
                                            ${page.checked('F3Some')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F3ALot"
                                            ${page.checked('F3ALot')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F3Cannot"
                                            ${page.checked('F3Cannot')} /></td>
                                </tr>
                                <tr>
                                    <td class="question" valign="top" width="5%">F4.</td>
                                    <td class="question" valign="top" width="45%">Running 1/2
                                        mile or more
                                    </td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F4None"
                                            ${page.checked('F4None')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F4ALittle"
                                            ${page.checked('F4ALittle')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F4Some"
                                            ${page.checked('F4Some')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F4ALot"
                                            ${page.checked('F4ALot')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F4Cannot"
                                            ${page.checked('F4Cannot')} /></td>
                                </tr>
                                <tr>
                                    <td class="question" valign="top" width="5%">F5.</td>
                                    <td class="question" valign="top">Using common utensils
                                        for preparing meals (e.g., can opener, potato peeler, or sharp
                                        knife)
                                    </td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F5None"
                                            ${page.checked('F5None')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F5ALittle"
                                            ${page.checked('F5ALittle')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F5Some"
                                            ${page.checked('F5Some')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F5ALot"
                                            ${page.checked('F5ALot')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F5Cannot"
                                            ${page.checked('F5Cannot')} /></td>
                                </tr>
                                <tr>
                                    <td class="question" valign="top" width="5%">F6.</td>
                                    <td class="question" valign="top">Holding a full glass of
                                        water in one hand
                                    </td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F6None"
                                            ${page.checked('F6None')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F6ALittle"
                                            ${page.checked('F6ALittle')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F6Some"
                                            ${page.checked('F6Some')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F6ALot"
                                            ${page.checked('F6ALot')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F6Cannot"
                                            ${page.checked('F6Cannot')} /></td>
                                </tr>
                                <tr>
                                    <td class="question" valign="top" width="5%">F7.</td>
                                    <td class="question" valign="top">Walking a mile, taking
                                        rests as necessary
                                    </td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F7None"
                                            ${page.checked('F7None')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F7ALittle"
                                            ${page.checked('F7ALittle')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F7Some"
                                            ${page.checked('F7Some')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F7ALot"
                                            ${page.checked('F7ALot')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F7Cannot"
                                            ${page.checked('F7Cannot')} /></td>
                                </tr>
                                <tr>
                                    <td class="question" valign="top" width="5%">F8.</td>
                                    <td class="question" valign="top">Going up & down a flight
                                        of stairs outside, without using a handrail
                                    </td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F8None"
                                            ${page.checked('F8None')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F8ALittle"
                                            ${page.checked('F8ALittle')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F8Some"
                                            ${page.checked('F8Some')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F8ALot"
                                            ${page.checked('F8ALot')} /></td>
                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                              class="checkbox" name="F8Cannot"
                                            ${page.checked('F8Cannot')} /></td>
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
                       style="display: none" width="100%" height="85%" id="page2">
                    <tr>
                        <td valign="top" colspan="2">
                            <table width="100%" height="590px" border="0" cellspacing="1px"
                                   cellpadding="0">
                                <tr class="title">
                                    <th colspan="7">
                                        <table border="0" cellspacing="0" cellpadding="0">
                                            <tr class="title">
                                                <th><fmt:message key="form.lateLifeFDI.function.questionPrompt"/></th>
                                            </tr>
                                            <tr class="title">
                                                <th align="left"><font
                                                        style="font-size: 65%; text-align: left;">(Remember
                                                    this is without the help of someone else and without the use
                                                    of any assistive walking device.)</font>
                                            </tr>
                                    </th>
                            </table>
                            </th>
                    </tr>
                    <tr class="title">
                        <td colspan="2"></td>
                        <td width="5%"><font style="font-size: 65%;">None</font></td>
                        <td width="5%"><font style="font-size: 65%;">A
                            little</font></td>
                        <td width="5%"><font style="font-size: 65%;">Some</font></td>
                        <td width="5%"><font style="font-size: 65%;">Quite
                            a lot</font></td>
                        <td width="5%"><font style="font-size: 65%;">Cannot
                            do</font></td>
                    </tr>
                    <tr>
                        <td class="question" valign="top" width="5%">F9.</td>
                        <td class="question" valign="top" width="45%">Running a
                            short distance, such as to catch a bus
                        </td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F9None"
                                ${page.checked('F9None')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F9ALittle"
                                ${page.checked('F9ALittle')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F9Some"
                                ${page.checked('F9Some')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F9ALot"
                                ${page.checked('F9ALot')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F9Cannot"
                                ${page.checked('F9Cannot')} /></td>
                    </tr>
                    <tr>
                        <td class="question" valign="top" width="5%">F10.</td>
                        <td class="question" valign="top">Reaching overhead while
                            standing, as if to pull a light cord
                        </td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F10None"
                                ${page.checked('F10None')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F10ALittle"
                                ${page.checked('F10ALittle')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F10Some"
                                ${page.checked('F10Some')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F10ALot"
                                ${page.checked('F10ALot')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F10Cannot"
                                ${page.checked('F10Cannot')} /></td>
                    </tr>
                    <tr>
                        <td class="question" valign="top" width="5%">F11.</td>
                        <td class="question" valign="top">Sitting down in and
                            standing up from a low, soft couch
                        </td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F11None"
                                ${page.checked('F11None')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F11ALittle"
                                ${page.checked('F11ALittle')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F11Some"
                                ${page.checked('F11Some')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F11ALot"
                                ${page.checked('F11ALot')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F11Cannot"
                                ${page.checked('F11Cannot')} /></td>
                    </tr>
                    <tr>
                        <td class="question" valign="top" width="5%">F12.</td>
                        <td class="question" valign="top">Putting on and taking
                            off a coat or jacket
                        </td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F12None"
                                ${page.checked('F12None')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F12ALittle"
                                ${page.checked('F12ALittle')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F12Some"
                                ${page.checked('F12Some')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F12ALot"
                                ${page.checked('F12ALot')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F12Cannot"
                                ${page.checked('F12Cannot')} /></td>
                    </tr>
                    <tr>
                        <td class="question" valign="top" width="5%">F13.</td>
                        <td class="question" valign="top">Reaching behind your
                            back as if to put a belt through a belt loop
                        </td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F13None"
                                ${page.checked('F13None')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F13ALittle"
                                ${page.checked('F13ALittle')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F13Some"
                                ${page.checked('F13Some')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F13ALot"
                                ${page.checked('F13ALot')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F13Cannot"
                                ${page.checked('F13Cannot')} /></td>
                    </tr>
                    <tr>
                        <td class="question" valign="top" width="5%">F14.</td>
                        <td class="question" valign="top">Stepping up and down
                            from a curb
                        </td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F14None"
                                ${page.checked('F14None')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F14ALittle"
                                ${page.checked('F14ALittle')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F14Some"
                                ${page.checked('F14Some')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F14ALot"
                                ${page.checked('F14ALot')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F14Cannot"
                                ${page.checked('F14Cannot')} /></td>
                    </tr>
                    <tr>
                        <td class="question" valign="top" width="5%">F15.</td>
                        <td class="question" valign="top">Opening a heavy, outside
                            door
                        </td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F15None"
                                ${page.checked('F15None')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F15ALittle"
                                ${page.checked('F15ALittle')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F15Some"
                                ${page.checked('F15Some')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F15ALot"
                                ${page.checked('F15ALot')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F15Cannot"
                                ${page.checked('F15Cannot')} /></td>
                    </tr>
                    <tr>
                        <td class="question" valign="top" width="5%">F16.</td>
                        <td class="question" valign="top">Rip open a package of
                            snack food (e.g. cellophane wrapping on crackers) using only
                            your hands
                        </td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F16None"
                                ${page.checked('F16None')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F16ALittle"
                                ${page.checked('F16ALittle')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F16Some"
                                ${page.checked('F16Some')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F16ALot"
                                ${page.checked('F16ALot')} /></td>
                        <td bgcolor="white" align="center"><input type="checkbox"
                                                                  class="checkbox" name="F16Cannot"
                                ${page.checked('F16Cannot')} /></td>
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
               style="display: none" width="100%" height="85%" id="page3">
            <tr>
                <td valign="top" colspan="2">
                    <table width="100%" height="590px" border="0" cellspacing="1px"
                           cellpadding="0">
                        <tr class="title">
                            <th colspan="7">
                                <table border="0" cellspacing="0" cellpadding="0">
                                    <tr class="title">
                                        <th><fmt:message key="form.lateLifeFDI.function.questionPrompt"/></th>
                                    </tr>
                                    <tr class="title">
                                        <th align="left"><font
                                                style="font-size: 65%; text-align: left;"><fmt:message key="form.lateLifeFDI.function.withoutAssistiveDevice"/></font>
                                    </tr>
                            </th>
                    </table>
                    </th>
            </tr>
            <tr class="title">
                <td colspan="2"></td>
                                    <td width="5%"><font style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.function.none"/></font></td>
                                    <td width="5%"><font style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.function.aLittle"/></font></td>
                                    <td width="5%"><font style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.function.some"/></font></td>
                                    <td width="5%"><font style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.function.quiteALot"/></font></td>
                                    <td width="5%"><span style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.disability.cannotDo"/></span></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F17.</td>
                <td class="question" valign="top" width="45%">Pouring from
                    a large pitcher
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F17None"
                        ${page.checked('F17None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F17ALittle"
                        ${page.checked('F17ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F17Some"
                        ${page.checked('F17Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F17ALot"
                        ${page.checked('F17ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F17Cannot"
                        ${page.checked('F17Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F18.</td>
                <td class="question" valign="top">Getting into and out of
                    a car/taxi (sedan)
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F18None"
                        ${page.checked('F18None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F18ALittle"
                        ${page.checked('F18ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F18Some"
                        ${page.checked('F18Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F18ALot"
                        ${page.checked('F18ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F18Cannot"
                        ${page.checked('F18Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F19.</td>
                <td class="question" valign="top">Hiking a couple of miles
                    on uneven surfaces, including hills
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F19None"
                        ${page.checked('F19None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F19ALittle"
                        ${page.checked('F19ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F19Some"
                        ${page.checked('F19Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F19ALot"
                        ${page.checked('F19ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F19Cannot"
                        ${page.checked('F19Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F20.</td>
                <td class="question" valign="top">Going up and down 3
                    flights of stairs inside, using a handrail
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F20None"
                        ${page.checked('F20None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F20ALittle"
                        ${page.checked('F20ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F20Some"
                        ${page.checked('F20Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F20ALot"
                        ${page.checked('F20ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F20Cannot"
                        ${page.checked('F20Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F21.</td>
                <td class="question" valign="top">Picking up a kitchen
                    chair and moving it, in order to clean
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F21None"
                        ${page.checked('F21None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F21ALittle"
                        ${page.checked('F21ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F21Some"
                        ${page.checked('F21Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F21ALot"
                        ${page.checked('F21ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F21Cannot"
                        ${page.checked('F21Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F22.</td>
                <td class="question" valign="top">Using a step stool to
                    reach into a high cabinet
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F22None"
                        ${page.checked('F22None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F22ALittle"
                        ${page.checked('F22ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F22Some"
                        ${page.checked('F22Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F22ALot"
                        ${page.checked('F22ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F22Cannot"
                        ${page.checked('F22Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F23.</td>
                <td class="question" valign="top">Making a bed, including
                    spreading and tucking in bed sheets
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F23None"
                        ${page.checked('F23None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F23ALittle"
                        ${page.checked('F23ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F23Some"
                        ${page.checked('F23Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F23ALot"
                        ${page.checked('F23ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F23Cannot"
                        ${page.checked('F23Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F24.</td>
                <td class="question" valign="top">Carrying something in
                    both arms while climbing a flight of stairs (e.g. laundry
                    basket)
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F24None"
                        ${page.checked('F24None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F24ALittle"
                        ${page.checked('F24ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F24Some"
                        ${page.checked('F24Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F24ALot"
                        ${page.checked('F24ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F24Cannot"
                        ${page.checked('F24Cannot')} /></td>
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
               style="display: none" width="100%" height="85%" id="page4">
            <tr>
                <td valign="top" colspan="2">
                    <table width="100%" height="590px" border="0" cellspacing="1px"
                           cellpadding="0">
                        <tr class="title">
                            <th colspan="7">
                                <table border="0" cellspacing="0" cellpadding="0">
                                    <tr class="title">
                                        <th><fmt:message key="form.lateLifeFDI.function.questionPrompt"/></th>
                                    </tr>
                                    <tr class="title">
                                        <th align="left"><font
                                                style="font-size: 65%; text-align: left;">(Remember
                                            this is without the help of someone else and without the use
                                            of any assistive walking device.)</font>
                                    </tr>
                            </th>
                    </table>
                    </th>
            </tr>
            <tr class="title">
                <td colspan="2"></td>
                <td width="5%"><font style="font-size: 65%;">None</font></td>
                <td width="5%"><font style="font-size: 65%;">A
                    little</font></td>
                <td width="5%"><font style="font-size: 65%;">Some</font></td>
                <td width="5%"><font style="font-size: 65%;">Quite
                    a lot</font></td>
                <td width="5%"><font style="font-size: 65%;">Cannot
                    do</font></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F25.</td>
                <td class="question" valign="top" width="45%">Bending over
                    from a standing position to pick up a piece of clothing from
                    the floor
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F25None"
                        ${page.checked('F25None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F25ALittle"
                        ${page.checked('F25ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F25Some"
                        ${page.checked('F25Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F25ALot"
                        ${page.checked('F25ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F25Cannot"
                        ${page.checked('F25Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F26.</td>
                <td class="question" valign="top">Walking around one floor
                    of your home, taking into consideration thresholds, doors,
                    furniture, and a variety of floor coverings
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F26None"
                        ${page.checked('F26None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F26ALittle"
                        ${page.checked('F26ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F26Some"
                        ${page.checked('F26Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F26ALot"
                        ${page.checked('F26ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F26Cannot"
                        ${page.checked('F26Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F27.</td>
                <td class="question" valign="top">Getting up from the
                    floor (as if you were laying on the ground)
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F27None"
                        ${page.checked('F27None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F27ALittle"
                        ${page.checked('F27ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F27Some"
                        ${page.checked('F27Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F27ALot"
                        ${page.checked('F27ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F27Cannot"
                        ${page.checked('F27Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F28.</td>
                <td class="question" valign="top">Washing dishes, pots,
                    and utensils by hand while standing at sink
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F28None"
                        ${page.checked('F28None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F28ALittle"
                        ${page.checked('F28ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F28Some"
                        ${page.checked('F28Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F28ALot"
                        ${page.checked('F28ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F28Cannot"
                        ${page.checked('F28Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F29.</td>
                <td class="question" valign="top"><fmt:message key="form.lateLifeFDI.function.walkingSeveralBlocks"/></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F29None"
                        ${page.checked('F29None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F29ALittle"
                        ${page.checked('F29ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F29Some"
                        ${page.checked('F29Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F29ALot"
                        ${page.checked('F29ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F29Cannot"
                        ${page.checked('F29Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F30.</td>
                <td class="question" valign="top">Taking a 1 mile, brisk
                    walk without stopping to rest
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F30None"
                        ${page.checked('F30None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F30ALittle"
                        ${page.checked('F30ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F30Some"
                        ${page.checked('F30Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F30ALot"
                        ${page.checked('F30ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F30Cannot"
                        ${page.checked('F30Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F31.</td>
                <td class="question" valign="top">Stepping on and off a
                    bus
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F31None"
                        ${page.checked('F31None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F31ALittle"
                        ${page.checked('F31ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F31Some"
                        ${page.checked('F31Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F31ALot"
                        ${page.checked('F31ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F31Cannot"
                        ${page.checked('F31Cannot')} /></td>
            </tr>
            <tr>
                <td class="question" valign="top" width="5%">F32.</td>
                <td class="question" valign="top">Walking on a slippery
                    surface outdoors
                </td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F32None"
                        ${page.checked('F32None')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F32ALittle"
                        ${page.checked('F32ALittle')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F32Some"
                        ${page.checked('F32Some')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F32ALot"
                        ${page.checked('F32ALot')} /></td>
                <td bgcolor="white" align="center"><input type="checkbox"
                                                          class="checkbox" name="F32Cannot"
                        ${page.checked('F32Cannot')} /></td>
            </tr>
        </table>
        </td>
        </tr>
        <tr class="subject">
            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page3"><fmt:message key="global.previousPage"/></button></td>
            <td align="right"><button type="button" class="link-button" data-on-click="rehabPartB.calculateFdiScore"><fmt:message key="form.lateLifeFDI.function.calculateTotalScore"/></button></td>
        </tr>
        </table>
        <table border="0" cellspacing="0" cellpadding="0"
               style="display: none" width="100%" height="85%" id="totalScore">
            <tr>
                <td valign="top" colspan="2">
                    <table width="100%" height="590px" border="0" cellspacing="1px"
                           cellpadding="0">
                        <tr class="title">
                            <th>
                                <table border="0" cellspacing="0" cellpadding="0">
                                    <tr class="title">
                                        <th><fmt:message key="form.lateLifeFDI.function.questionPrompt"/></th>
                                    </tr>
                                    <tr class="title">
                                        <th align="left"><font
                                                style="font-size: 65%; text-align: left;">(Remember
                                            this is without the help of someone else and without the use
                                            of any assistive walking device.)</font>
                                    </tr>
                            </th>
                    </table>
                    </th>
            </tr>
            <tr>
                    <td class="question" valign="top" width="5%"><fmt:message key="form.lateLifeFDI.function.totalRawScore"/> <input class="finalScore" type="text"
                                         readonly="readonly" name="score"/></td>
            </tr>
            <tr>
                <td>
                    <table height="520px">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page4"><fmt:message key="global.previousPage"/></button></td>
            <td align="right">&nbsp;</td>
        </tr>
        </table>
        <table border="0" cellspacing="0" cellpadding="0"
               style="display: none" width="100%" height="85%" id="page5">
            <tr>
                <td valign="top" colspan="2">
                    <table width="100%" height="590px" border="0" cellspacing="1px"
                           cellpadding="0">
                        <tr class="title">
                            <th colspan="7">
                                <table border="0" cellspacing="0" cellpadding="0">
                                    <tr class="title">
                                        <th><fmt:message key="form.lateLifeFDI.function.walkingWithDevicePrompt"/>
                                        </th>
                                    </tr>
                                </table>
                            </th>
                        </tr>
                        <tr class="title">
                            <td colspan="2"></td>
                            <td width="5%"><font style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.function.none"/></font></td>
                            <td width="5%"><font style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.function.aLittle"/></font></td>
                            <td width="5%"><font style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.function.some"/></font></td>
                            <td width="5%"><font style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.function.quiteALot"/></font></td>
                            <td width="5%"><span style="font-size: 65%;"><fmt:message key="form.lateLifeFDI.disability.cannotDo"/></span></td>
                        </tr>
                        <tr>
                            <td class="question" valign="top" width="5%">FD7.</td>
                            <td class="question" valign="top" width="45%">Walking a
                                mile, taking rests as necessary
                            </td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD7None"
                                    ${page.checked('FD7None')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD7ALittle"
                                    ${page.checked('FD7ALittle')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD7Some"
                                    ${page.checked('FD7Some')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD7ALot"
                                    ${page.checked('FD7ALot')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD7Cannot"
                                    ${page.checked('FD7Cannot')} /></td>
                        </tr>
                        <tr>
                            <td class="question" valign="top" width="5%">FD8.</td>
                            <td class="question" valign="top">Going up & down a
                                flight of stairs outside, without using a handrail
                            </td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD8None"
                                    ${page.checked('FD8None')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD8ALittle"
                                    ${page.checked('FD8ALittle')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD8Some"
                                    ${page.checked('FD8Some')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD8ALot"
                                    ${page.checked('FD8ALot')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD8Cannot"
                                    ${page.checked('FD8Cannot')} /></td>
                        </tr>
                        <tr>
                            <td class="question" valign="top" width="5%">FD14.</td>
                            <td class="question" valign="top">Stepping up and down
                                from a curb
                            </td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD14None"
                                    ${page.checked('FD14None')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD14ALittle"
                                    ${page.checked('FD14ALittle')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD14Some"
                                    ${page.checked('FD14Some')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD14ALot"
                                    ${page.checked('FD14ALot')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD14Cannot"
                                    ${page.checked('FD14Cannot')} /></td>
                        </tr>
                        <tr>
                            <td class="question" valign="top" width="5%">FD15.</td>
                            <td class="question" valign="top">Opening a heavy, outside
                                door
                            </td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD15None"
                                    ${page.checked('FD15None')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD15ALittle"
                                    ${page.checked('FD15ALittle')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD15Some"
                                    ${page.checked('FD15Some')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD15ALot"
                                    ${page.checked('FD15ALot')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD15Cannot"
                                    ${page.checked('FD15Cannot')} /></td>
                        </tr>
                        <tr>
                            <td class="question" valign="top" width="5%">FD26.</td>
                            <td class="question" valign="top">Walking around one floor
                                of your home, taking into consideration thresholds, doors,
                                furniture, and a variety of floor coverings
                            </td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD26None"
                                    ${page.checked('FD26None')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD26ALittle"
                                    ${page.checked('FD26ALittle')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD26Some"
                                    ${page.checked('FD26Some')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD26ALot"
                                    ${page.checked('FD26ALot')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD26Cannot"
                                    ${page.checked('FD26Cannot')} /></td>
                        </tr>
                        <tr>
                            <td class="question" valign="top" width="5%">FD29.</td>
                            <td class="question" valign="top"><fmt:message key="form.lateLifeFDI.function.walkingSeveralBlocks"/></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD29None"
                                    ${page.checked('FD29None')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD29ALittle"
                                    ${page.checked('FD29ALittle')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD29Some"
                                    ${page.checked('FD29Some')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD29ALot"
                                    ${page.checked('FD29ALot')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD29Cannot"
                                    ${page.checked('FD29Cannot')} /></td>
                        </tr>
                        <tr>
                            <td class="question" valign="top" width="5%">FD30.</td>
                            <td class="question" valign="top">Taking a 1 mile, brisk
                                walk without stopping to rest
                            </td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD30None"
                                    ${page.checked('FD30None')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD30ALittle"
                                    ${page.checked('FD30ALittle')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD30Some"
                                    ${page.checked('FD30Some')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD30ALot"
                                    ${page.checked('FD30ALot')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD30Cannot"
                                    ${page.checked('FD30Cannot')} /></td>
                        </tr>
                        <tr>
                            <td class="question" valign="top" width="5%">FD32.</td>
                            <td class="question" valign="top">Walking on a slippery
                                surface outdoors
                            </td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD32None"
                                    ${page.checked('FD32None')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD32ALittle"
                                    ${page.checked('FD32ALittle')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD32Some"
                                    ${page.checked('FD32Some')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD32ALot"
                                    ${page.checked('FD32ALot')} /></td>
                            <td bgcolor="white" align="center"><input type="checkbox"
                                                                      class="checkbox" name="FD32Cannot"
                                    ${page.checked('FD32Cannot')} /></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr class="subject">
                <td align="left">&nbsp;</td>
                <td align="right">&nbsp;</td>
            </tr>
        </table>
        </td>
        </tr>
        <tr>
            <td valign="top">
                <table class="Head" style="display: none" width="100%" height="15%"
                       id="functionBar">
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
                    <tr>
                        <td><font style="font-size: 70%">&copy; Copyright
                            2002 Trustees of Boston University, All Right Reserved</font></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td valign="top">
                <table class="Head" valign="bottom" width="100%" height="15%"
                       id="copyRight">
                    <tr>
                        <td><font style="font-size: 70%">&copy; Copyright
                            2002 Trustees of Boston University, All Right Reserved</font></td>
                    </tr>
                </table>
            </td>
        </tr>
        </table>
        </td>
        </tr>
        </table>
    </form>
    </body>
</html>
