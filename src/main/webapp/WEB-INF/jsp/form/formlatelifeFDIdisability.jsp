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
        <title>Late Life FDI: Disability component</title>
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
          data-start="rehabPartB.form" data-rehab-form="disability">
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="LateLifeFDIDisability"/>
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
                            <th class="subject">Late Life FDI: Disability Component</th>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td bgcolor="#A9A9A9" valign="top" align="center" width="17%"
                    style="border-right: 2px solid #A9A9A9;">
                    <table>
                        <tr>
                            <td class="leftcol"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="instruction">Instructions</button></td>
                        </tr>
                        <tr>
                            <td></td>
                        </tr>
                        <tr>
                            <td class="leftcol"><a href="${pageContext.request.contextPath}/form/formlatelifedisabilityvisualAid1" target="_blank" rel="noopener"
                                                   data-on-click="open-window" data-window="disabilityVisualAid1" data-window-size="640x500"
                                                   title="for core questions">Visual Aid 1</a></td>
                        </tr>
                        <tr>
                            <td></td>
                        </tr>
                        <tr>
                            <td class="leftcol"><a href="${pageContext.request.contextPath}/form/formlatelifedisabilityvisualAid2" target="_blank" rel="noopener"
                                                   data-on-click="open-window" data-window="disabilityVisualAid2" data-window-size="640x768"
                                                   title="for additional device questions">Visual Aid 2</a></td>
                        </tr>
                        <tr>
                            <td></td>
                        </tr>
                        <tr>
                            <td class="leftcol"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page1">Questionnaire</button></td>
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
                                            <table width="100%" height="650px" border="0" cellspacing="0"
                                                   cellpadding="0">
                                                <tr class="title">
                                                    <th colspan="6">Instruction for Disability Questions</th>
                                                </tr>
                                                <tr>
                                                    <td>In this set of questions, I will ask you about
                                                        everyday things you do at this time in your life. <br>
                                                        There are <font style="text-decoration: underline">two</font>
                                                        parts to each question. <br>
                                                        First, I will ask you <font style="font-style: italic">How
                                                            often</font> you do a certain activity. <br>
                                                        Next, I will ask you <font style="font-style: italic">To
                                                            what extent do you feel limited</font> in doing this
                                                        activity. <br>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>
                                                        <table height="10px">
                                                            <tr>
                                                                <td></td>
                                                            </tr>
                                                        </table>
                                                    </td>
                                                <tr>
                                                <tr>
                                                    <td valign="center" align="center">
                                                        <table style="border: 1px solid #000000" cellpadding="2"
                                                               width="90%" height="55%">
                                                            <tr>
                                                                <td width="3%"></td>
                                                                <td class="instruction" colspan="2"><font
                                                                        style="font-weight: bold">Explain each question
                                                                    and
                                                                    subsequent answer options:</font> <br>
                                                                    <br>
                                                                    For the first question (<font
                                                                            style="font-style: italic">How
                                                                        often do you do the activity?</font>), please
                                                                    choose from these
                                                                    answers:
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">Very
                                                                    often</font></td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">Often</font>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">Once
                                                                    in a while</font></td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">Almost
                                                                    never</font></td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">Never</font>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td class="instruction" colspan="2">[Show visual aid to
                                                                    interviewee]
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                            </tr>
                                                            <tr>
                                                                <td width="3%"></td>
                                                                <td class="instruction" colspan="2">For the second
                                                                    question (<font style="font-style: italic">To what
                                                                        extent do you feel limited in doing the
                                                                        activity?</font>), please
                                                                    choose from these answers:
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">Not
                                                                    at all</font></td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">A
                                                                    little</font></td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">Somewhat</font>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">A
                                                                    lot</font></td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td width="10%"></td>
                                                                <td class="instruction"><font style="font-weight: bold">Completely</font>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td class="instruction" colspan="2">[Show visual aid to
                                                                    interviewee]
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                            </tr>
                                                            <tr>
                                                                <td></td>
                                                                <td class="instruction" colspan="2">For example, you
                                                                    might feel limited because of your health, or
                                                                    because it
                                                                    takes a lot of mental and physical energy. Please
                                                                    keep in
                                                                    mind that you can also feel limited by factors
                                                                    outside of
                                                                    yourself. Your environment could restrict you from
                                                                    doing the
                                                                    things; for instance, transportation issues,
                                                                    accessibility,
                                                                    and social or economic circumstances could limit you
                                                                    from
                                                                    doing things you would like to do. Think of all
                                                                    these factors
                                                                    when you answer this section.
                                                                </td>
                                                            </tr>
                                                        </table>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>
                                                        <table height="10px">
                                                            <tr>
                                                                <td></td>
                                                            </tr>
                                                        </table>
                                                    </td>
                                                <tr>
                                                <tr>
                                                    <td>For each question, please select the one answer that
                                                        comes closest to the way you have been feeling. <br>
                                                        <br>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>Let's begin...</td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                                <table border="0" cellspacing="0" cellpadding="0"
                                       style="display: none" height="85%" width="100%" id="page1">
                                    <tr>
                                        <td valign="top" colspan="2">
                                            <table width="100%" height="612px" border="0" cellspacing="1px"
                                                   cellpadding="0">
                                                <tr class="title">
                                                    <th colspan="2" rowspan="2"></th>
                                                    <th colspan="5" style="border-right: 2px solid #F2F2F2">How
                                                        often Do you...?
                                                    </th>
                                                    <th colspan="5">To what extent do you feel limit in...?</th>
                                                </tr>
                                                <tr class="title">
                                                    <td width="6%"><font style="font-size: 60%;">Very
                                                        Often</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Often</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Once
                                                        in a while</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Almost
                                                        never</font></td>
                                                    <td width="6%" style="border-right: 2px solid #F2F2F2"><font
                                                            style="font-size: 60%;">Never</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Not at
                                                        all</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">A
                                                        little</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Somewhat</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">A lot</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Completely</font></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D1.</td>
                                                    <td class="question" valign="top" width="33%">Keep
                                                        (Keeping) in touch with others through letters, phone, or email
                                                    </td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1VeryOften"
                                                            ${page.checked('D1VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1Often"
                                                            ${page.checked('D1Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1OnceInAWhile"
                                                            ${page.checked('D1OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1AlmostNever"
                                                            ${page.checked('D1AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D1Never"
                                                            ${page.checked('D1Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1Not"
                                                            ${page.checked('D1Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1Little"
                                                            ${page.checked('D1Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1Somewhat"
                                                            ${page.checked('D1Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1Alot"
                                                            ${page.checked('D1Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D1Completely"
                                                            ${page.checked('D1Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D2.</td>
                                                    <td class="question" valign="top">Visit (Visiting)
                                                        friends and family in their homes.
                                                    </td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2VeryOften"
                                                            ${page.checked('D2VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2Often"
                                                            ${page.checked('D2Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2OnceInAWhile"
                                                            ${page.checked('D2OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2AlmostNever"
                                                            ${page.checked('D2AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D2Never"
                                                            ${page.checked('D2Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2Not"
                                                            ${page.checked('D2Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2Little"
                                                            ${page.checked('D2Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2Somewhat"
                                                            ${page.checked('D2Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2Alot"
                                                            ${page.checked('D2Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D2Completely"
                                                            ${page.checked('D2Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D3.</td>
                                                    <td class="question" valign="top">Provide (Providing)
                                                        care or assistance to others. <font class="instruction">This
                                                            may include providing personal care, transportation, and
                                                            running errands for family members or friends.</font></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3VeryOften"
                                                            ${page.checked('D3VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3Often"
                                                            ${page.checked('D3Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3OnceInAWhile"
                                                            ${page.checked('D3OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3AlmostNever"
                                                            ${page.checked('D3AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D3Never"
                                                            ${page.checked('D3Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3Not"
                                                            ${page.checked('D3Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3Little"
                                                            ${page.checked('D3Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3Somewhat"
                                                            ${page.checked('D3Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3Alot"
                                                            ${page.checked('D3Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D3Completely"
                                                            ${page.checked('D3Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D4.</td>
                                                    <td class="question" valign="top">Take (Taking) care of
                                                        the inside of your home. <font class="instruction">This
                                                            includes managing and taking responsibility for home making,
                                                            laundry, housecleaning and minor household repairs.</font>
                                                    </td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4VeryOften"
                                                            ${page.checked('D4VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4Often"
                                                            ${page.checked('D4Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4OnceInAWhile"
                                                            ${page.checked('D4OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4AlmostNever"
                                                            ${page.checked('D4AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D4Never"
                                                            ${page.checked('D4Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4Not"
                                                            ${page.checked('D4Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4Little"
                                                            ${page.checked('D4Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4Somewhat"
                                                            ${page.checked('D4Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4Alot"
                                                            ${page.checked('D4Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D4Completely"
                                                            ${page.checked('D4Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D5.</td>
                                                    <td class="question" valign="top" width="35%">Work
                                                        (Working) at a volunteer job outside your home.
                                                    </td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5VeryOften"
                                                            ${page.checked('D5VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5Often"
                                                            ${page.checked('D5Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5OnceInAWhile"
                                                            ${page.checked('D5OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5AlmostNever"
                                                            ${page.checked('D5AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D5Never"
                                                            ${page.checked('D5Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5Not"
                                                            ${page.checked('D5Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5Little"
                                                            ${page.checked('D5Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5Somewhat"
                                                            ${page.checked('D5Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5Alot"
                                                            ${page.checked('D5Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D5Completely"
                                                            ${page.checked('D5Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D6.</td>
                                                    <td class="question" valign="top">Take (Taking) part in
                                                        active recreation. <font class="instruction">This may
                                                            include bowling, golf, tennis, hiking, jogging, or
                                                            swimming.</font></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6VeryOften"
                                                            ${page.checked('D6VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6Often"
                                                            ${page.checked('D6Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6OnceInAWhile"
                                                            ${page.checked('D6OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6AlmostNever"
                                                            ${page.checked('D6AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D6Never"
                                                            ${page.checked('D6Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6Not"
                                                            ${page.checked('D6Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6Little"
                                                            ${page.checked('D6Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6Somewhat"
                                                            ${page.checked('D6Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6Alot"
                                                            ${page.checked('D6Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D6Completely"
                                                            ${page.checked('D6Completely')} /></td>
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
                                            <table width="100%" height="612px" border="0" cellspacing="1px"
                                                   cellpadding="0">
                                                <tr class="title">
                                                    <th colspan="2" rowspan="2"></th>
                                                    <th colspan="5" style="border-right: 2px solid #F2F2F2">How
                                                        often Do you...?
                                                    </th>
                                                    <th colspan="5">To what extent do you feel limit in...?</th>
                                                </tr>
                                                <tr class="title">
                                                    <td width="6%"><font style="font-size: 60%;">Very
                                                        Often</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Often</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Once
                                                        in a while</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Almost
                                                        never</font></td>
                                                    <td width="6%" style="border-right: 2px solid #F2F2F2"><font
                                                            style="font-size: 60%;">Never</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Not at
                                                        all</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">A
                                                        little</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Somewhat</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">A lot</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Completely</font></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D7.</td>
                                                    <td class="question" valign="top" width="33%">Take
                                                        (Taking) care of household business and finances. <font
                                                                class="instruction">This may include managing and
                                                            taking responsibility for your money, paying bills, dealing
                                                            with a landlord or tenants, dealing with utility companies
                                                            or
                                                            governmental agencies.</font></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7VeryOften"
                                                            ${page.checked('D7VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7Often"
                                                            ${page.checked('D7Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7OnceInAWhile"
                                                            ${page.checked('D7OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7AlmostNever"
                                                            ${page.checked('D7AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D7Never"
                                                            ${page.checked('D7Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7Not"
                                                            ${page.checked('D7Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7Little"
                                                            ${page.checked('D7Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7Somewhat"
                                                            ${page.checked('D7Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7Alot"
                                                            ${page.checked('D7Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D7Completely"
                                                            ${page.checked('D7Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D8.</td>
                                                    <td class="question" valign="top">Take (Taking) care of
                                                        your own health. <font class="instruction">This may
                                                            include managing daily medications, following a special
                                                            diet,
                                                            scheduling doctor's appointments.</font></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8VeryOften"
                                                            ${page.checked('D8VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8Often"
                                                            ${page.checked('D8Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8OnceInAWhile"
                                                            ${page.checked('D8OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8AlmostNever"
                                                            ${page.checked('D8AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D8Never"
                                                            ${page.checked('D8Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8Not"
                                                            ${page.checked('D8Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8Little"
                                                            ${page.checked('D8Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8Somewhat"
                                                            ${page.checked('D8Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8Alot"
                                                            ${page.checked('D8Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D8Completely"
                                                            ${page.checked('D8Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D9.</td>
                                                    <td class="question" valign="top">Travel (Traveling) out
                                                        of town for at least an overnight stay.
                                                    </td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9VeryOften"
                                                            ${page.checked('D9VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9Often"
                                                            ${page.checked('D9Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9OnceInAWhile"
                                                            ${page.checked('D9OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9AlmostNever"
                                                            ${page.checked('D9AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D9Never"
                                                            ${page.checked('D9Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9Not"
                                                            ${page.checked('D9Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9Little"
                                                            ${page.checked('D9Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9Somewhat"
                                                            ${page.checked('D9Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9Alot"
                                                            ${page.checked('D9Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D9Completely"
                                                            ${page.checked('D9Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D10.</td>
                                                    <td class="question" valign="top">Take (Taking) part in a
                                                        regular fitness program. <font class="instruction">This
                                                            may include walking for exercise, stationary biking, weight
                                                            lifting, or exercise classes.</font></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10VeryOften"
                                                            ${page.checked('D10VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10Often"
                                                            ${page.checked('D10Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10OnceInAWhile"
                                                            ${page.checked('D10OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10AlmostNever"
                                                            ${page.checked('D10AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D10Never"
                                                            ${page.checked('D10Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10Not"
                                                            ${page.checked('D10Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10Little"
                                                            ${page.checked('D10Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10Somewhat"
                                                            ${page.checked('D10Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10Alot"
                                                            ${page.checked('D10Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D10Completely"
                                                            ${page.checked('D10Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D11.</td>
                                                    <td class="question" valign="top">Invite (Inviting)
                                                        people into your home for a meal or entertainment.
                                                    </td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11VeryOften"
                                                            ${page.checked('D11VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11Often"
                                                            ${page.checked('D11Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11OnceInAWhile"
                                                            ${page.checked('D11OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11AlmostNever"
                                                            ${page.checked('D11AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D11Never"
                                                            ${page.checked('D11Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11Not"
                                                            ${page.checked('D11Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11Little"
                                                            ${page.checked('D11Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11Somewhat"
                                                            ${page.checked('D11Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11Alot"
                                                            ${page.checked('D11Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D11Completely"
                                                            ${page.checked('D11Completely')} /></td>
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
                                            <table width="100%" height="612px" border="0" cellspacing="1px"
                                                   cellpadding="0">
                                                <tr class="title">
                                                    <th colspan="2" rowspan="2"></th>
                                                    <th colspan="5" style="border-right: 2px solid #F2F2F2">How
                                                        often Do you...?
                                                    </th>
                                                    <th colspan="5">To what extent do you feel limit in...?</th>
                                                </tr>
                                                <tr class="title">
                                                    <td width="6%"><font style="font-size: 60%;">Very
                                                        Often</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Often</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Once
                                                        in a while</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Almost
                                                        never</font></td>
                                                    <td width="6%" style="border-right: 2px solid #F2F2F2"><font
                                                            style="font-size: 60%;">Never</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Not at
                                                        all</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">A
                                                        little</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Somewhat</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">A lot</font></td>
                                                    <td width="6%"><font style="font-size: 60%;">Completely</font></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D12.</td>
                                                    <td class="question" valign="top" width="33%">Go (Going)
                                                        out with others to public places such as restaurants or movies.
                                                    </td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12VeryOften"
                                                            ${page.checked('D12VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12Often"
                                                            ${page.checked('D12Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12OnceInAWhile"
                                                            ${page.checked('D12OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12AlmostNever"
                                                            ${page.checked('D12AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D12Never"
                                                            ${page.checked('D12Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12Not"
                                                            ${page.checked('D12Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12Little"
                                                            ${page.checked('D12Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12Somewhat"
                                                            ${page.checked('D12Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12Alot"
                                                            ${page.checked('D12Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D12Completely"
                                                            ${page.checked('D12Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D13.</td>
                                                    <td class="question" valign="top">Take (Taking) care of
                                                        your own personal care needs. <font class="instruction">
                                                            This includes bathing, dressing, and toileting.</font></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13VeryOften"
                                                            ${page.checked('D13VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13Often"
                                                            ${page.checked('D13Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13OnceInAWhile"
                                                            ${page.checked('D13OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13AlmostNever"
                                                            ${page.checked('D13AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D13Never"
                                                            ${page.checked('D13Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13Not"
                                                            ${page.checked('D13Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13Little"
                                                            ${page.checked('D13Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13Somewhat"
                                                            ${page.checked('D13Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13Alot"
                                                            ${page.checked('D13Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D13Completely"
                                                            ${page.checked('D13Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D14.</td>
                                                    <td class="question" valign="top">Take (Taking) part in
                                                        organized social activities. <font class="instruction">
                                                            This may include clubs, card playing, senior center events,
                                                            community or religious groups.</font></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14VeryOften"
                                                            ${page.checked('D14VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14Often"
                                                            ${page.checked('D14Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14OnceInAWhile"
                                                            ${page.checked('D14OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14AlmostNever"
                                                            ${page.checked('D14AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D14Never"
                                                            ${page.checked('D14Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14Not"
                                                            ${page.checked('D14Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14Little"
                                                            ${page.checked('D14Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14Somewhat"
                                                            ${page.checked('D14Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14Alot"
                                                            ${page.checked('D14Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D14Completely"
                                                            ${page.checked('D14Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D15.</td>
                                                    <td class="question" valign="top">Take (Taking) care of
                                                        local errands. <font class="instruction"> This may
                                                            include managing and taking responsibility for shopping for
                                                            food and personal items, and going to the bank, library, or
                                                            dry
                                                            cleaner.</font></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15VeryOften"
                                                            ${page.checked('D15VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15Often"
                                                            ${page.checked('D15Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15OnceInAWhile"
                                                            ${page.checked('D15OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15AlmostNever"
                                                            ${page.checked('D15AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D15Never"
                                                            ${page.checked('D15Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15Not"
                                                            ${page.checked('D15Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15Little"
                                                            ${page.checked('D15Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15Somewhat"
                                                            ${page.checked('D15Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15Alot"
                                                            ${page.checked('D15Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D15Completely"
                                                            ${page.checked('D15Completely')} /></td>
                                                </tr>
                                                <tr>
                                                    <td class="question" valign="top" width="5%">D16.</td>
                                                    <td class="question" valign="top">Prepare (Preparing)
                                                        meals for yourself. <font class="instruction"> This
                                                            includes planning, cooking, serving, and cleaning up.</font>
                                                    </td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16VeryOften"
                                                            ${page.checked('D16VeryOften')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16Often"
                                                            ${page.checked('D16Often')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16OnceInAWhile"
                                                            ${page.checked('D16OnceInAWhile')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16AlmostNever"
                                                            ${page.checked('D16AlmostNever')} /></td>
                                                    <td bgcolor="white" align="center"
                                                        style="border-right: 2px solid #F2F2F2"><input
                                                            type="checkbox" class="checkbox" name="D16Never"
                                                            ${page.checked('D16Never')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16Not"
                                                            ${page.checked('D16Not')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16Little"
                                                            ${page.checked('D16Little')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16Somewhat"
                                                            ${page.checked('D16Somewhat')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16Alot"
                                                            ${page.checked('D16Alot')} /></td>
                                                    <td bgcolor="white" align="center"><input type="checkbox"
                                                                                              class="checkbox"
                                                                                              name="D16Completely"
                                                            ${page.checked('D16Completely')} /></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr class="subject">
                                        <td align="left"><button type="button" class="link-button" data-on-click="rehabPartB.show" data-page="page2"><<
                                            Previous Page</button></td>
                                        <td align="right"></td>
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
