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
        <title><fmt:message key="form.homeFalls.stable.title"/></title>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="questionnaire" data-parts='[{"answers": [["floor1Y","floor1N"],["floor2Y","floor2N"],["floor3Y","floor3N"],["floor4Y","floor4NA"]],"end": "floor4NA"},{"answers": [["furniture5Y","furniture5NA"],["furniture6Y","furniture6NA"],["lighting7Y","lighting7N"],["lighting8Y","lighting8N"],["lighting9Y","lighting9NA"]],"end": "lighting9NA"},{"answers": [["bathroom10Y","bathroom10NA"],["bathroom11Y","bathroom11NA"],["bathroom12Y","bathroom12NA"],["bathroom13Y","bathroom13N"],["bathroom14Y","bathroom14N"],["bathroom15Y","bathroom15N"]],"end": "bathroom15N"},{"answers": [["storage16Y","storage16N"],["storage17Y","storage17N"],["stairway18Y","stairway18NA"],["stairway19Y","stairway19NA"],["stairway20Y","stairway20NA"]],"end": "stairway20NA"},{"answers": [["stairway21Y","stairway21NA"],["stairway22Y","stairway22N"],["mobility23Y","mobility23NA"],["mobility24Y","mobility24N"],["mobility25Y","mobility25NA"]],"end": "mobility25NA"}]'>
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="HomeFalls"/>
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
                            <th class="subject">The Home Falls and Accidents Screening
                                Tool (HOME FAST)
                            </th>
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
                                        <td colspan="4">
                                            <table width="100%">
                                                <tr>
                                                    <td valign="top" width="15%"><font
                                                            style="font-weight: bold"><fmt:message key="form.homeFalls.definitionLabel"/></font></td>
                                                    <td valign="top" width="85%"><fmt:message key="${page.formId gt 0 ? 'form.homeFalls.unmarked.definitionText' : 'form.homeFalls.stable.definitionText'}"/></td>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.homeFalls.floors"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">1.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q1"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><font style="font-style: italic"><fmt:message key="form.homeFalls.definitions"/></font>
                                            <fmt:message key="form.homeFalls.d1"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="floor1Y" ${page.checked('floor1Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="floor1N" ${page.checked('floor1N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">2.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q2"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d2"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="floor2Y" ${page.checked('floor2Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="floor2N" ${page.checked('floor2N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">3.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q3"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d3"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="floor3Y" ${page.checked('floor3Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="floor3N" ${page.checked('floor3N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">4.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q4"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d4"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="floor4Y" ${page.checked('floor4Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="floor4N" ${page.checked('floor4N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="floor4NA" ${page.checked('floor4NA')} /><fmt:message key="global.na"/>
                                            (there are no mats in the house)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="7">
                                            <table height="30">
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
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.homeFalls.nextPage"/> >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page2">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.homeFalls.furniture"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">5.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q5"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d5"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="furniture5Y" ${page.checked('furniture5Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="furniture5N" ${page.checked('furniture5N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="furniture5NA" ${page.checked('furniture5NA')} /><fmt:message key="global.na"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">6.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q6"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d6"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="furniture6Y" ${page.checked('furniture6Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="furniture6N" ${page.checked('furniture6N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="furniture6NA" ${page.checked('furniture6NA')} /><fmt:message key="global.na"/>
                                            (person uses wheelchair constantly)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>&nbsp;</td>
                                    </tr>
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.homeFalls.lighting"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">7.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q7"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d7"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="lighting7Y" ${page.checked('lighting7Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="lighting7N" ${page.checked('lighting7N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">8.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q8"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><font style="font-style: italic"><fmt:message key="form.homeFalls.definitions"/></font>
                                            <fmt:message key="form.homeFalls.d8"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="lighting8Y" ${page.checked('lighting8Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="lighting8N" ${page.checked('lighting8N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th scope="col" class="question" width="5%">9.</th>
                                        <th scope="col" class="question" colspan="3"><fmt:message key="${page.formId gt 0 ? 'form.homeFalls.unmarked.q9' : 'form.homeFalls.stable.q9'}"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><font style="font-style: italic"><fmt:message key="form.homeFalls.definitions"/></font>
                                            <fmt:message key="form.homeFalls.d9"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="lighting9Y" ${page.checked('lighting9Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="lighting9N" ${page.checked('lighting9N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%">
                                            <table width="100%">
                                                <tr>
                                                    <td width="3%"><input type="checkbox" class="checkbox"
                                                                          name="lighting9NA" ${page.checked('lighting9NA')} />
                                                    </td>
                                                    <td width="97%"><fmt:message key="global.na"/> (no outside path, step or entrance =
                                                        access door opens straight onto public footpath)
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="7">
                                            <table height="30">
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
                                <fmt:message key="form.homeFalls.previousPage"/></button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.homeFalls.nextPage"/> >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page3">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.homeFalls.bathroom"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">10.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q10"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d10"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom10Y" ${page.checked('bathroom10Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom10N" ${page.checked('bathroom10N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="bathroom10NA" ${page.checked('bathroom10NA')} /><fmt:message key="global.na"/>
                                            (person uses commode constantly)
                                        </td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">11.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q11"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><font style="font-style: italic"><fmt:message key="form.homeFalls.definitions"/></font>
                                            <fmt:message key="form.homeFalls.d11"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom11Y" ${page.checked('bathroom11Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom11N" ${page.checked('bathroom11N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="bathroom11NA" ${page.checked('bathroom11NA')} /><fmt:message key="global.na"/>
                                            (no bath in the home, or bath never used)
                                        </td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">12.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q12"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            Person can step over shower hob, or screen tracks without risk
                                            and without having to hold onto anything for support.
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom12Y" ${page.checked('bathroom12Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom12N" ${page.checked('bathroom12N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="bathroom12NA" ${page.checked('bathroom12NA')} /><fmt:message key="global.na"/>
                                            <fmt:message key="form.homeFalls.naShowerRecess"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">13.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q13"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d13"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom13Y" ${page.checked('bathroom13Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom13N" ${page.checked('bathroom13N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">14.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q14"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d14"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom14Y" ${page.checked('bathroom14Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom14N" ${page.checked('bathroom14N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">15.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q15"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d15"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom15Y" ${page.checked('bathroom15Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="bathroom15N" ${page.checked('bathroom15N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <td colspan="7">
                                            <table height="30">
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
                                <fmt:message key="form.homeFalls.previousPage"/></button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.homeFalls.nextPage"/> >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page4">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.homeFalls.storage"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%" valign="top">16.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q16"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d16"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="storage16Y" ${page.checked('storage16Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="storage16N" ${page.checked('storage16N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">17.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q17"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d17"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="storage17Y" ${page.checked('storage17Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="storage17N" ${page.checked('storage17N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <td>&nbsp;</td>
                                    </tr>
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.homeFalls.stairwaysSteps"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%" valign="top">18.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q18"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d18"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway18Y" ${page.checked('stairway18Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway18N" ${page.checked('stairway18N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="stairway18NA" ${page.checked('stairway18NA')} /><fmt:message key="global.na"/>
                                            (no steps or stairs exist inside the home)
                                        </td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%" valign="top">19.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q19"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d19"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway19Y" ${page.checked('stairway19Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway19N" ${page.checked('stairway19N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="stairway19NA" ${page.checked('stairway19NA')} /><fmt:message key="global.na"/>
                                            (no steps or stairs exist outside the home)
                                        </td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%" valign="top">20.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q20"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d20"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway20Y" ${page.checked('stairway20Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway20N" ${page.checked('stairway20N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="stairway20NA" ${page.checked('stairway20NA')} /><fmt:message key="global.na"/>
                                            (no steps or stairs exist)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="7">
                                            <table height="5">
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
                            <td align="left"><button type="button" class="link-button" data-on-click="questionnaire.previous"><<
                                <fmt:message key="form.homeFalls.previousPage"/></button></td>
                            <td align="right"><button type="button" class="link-button" data-on-click="questionnaire.next"><fmt:message key="form.homeFalls.nextPage"/> >></button></td>
                        </tr>
                    </table>

                    <table border="0" cellspacing="0" cellpadding="0"
                           style="display: none" width="740px" height="85%" id="page5">
                        <tr>
                            <td colspan="2">
                                <table width="740px" height="620px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.homeFalls.stairwaysStepsContinue"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">21.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q21"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d21"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway21Y" ${page.checked('stairway21Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway21N" ${page.checked('stairway21N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="stairway21NA" ${page.checked('stairway21NA')} /><fmt:message key="global.na"/>
                                            (no steps or stairs exist)
                                        </td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">22.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q22"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d22"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway22Y" ${page.checked('stairway22Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="stairway22N" ${page.checked('stairway22N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <td>&nbsp;</td>
                                    </tr>
                                    <tr class="title">
                                        <th colspan="4"><fmt:message key="form.homeFalls.mobility"/></th>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">23.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q23"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d23"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="mobility23Y" ${page.checked('mobility23Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="mobility23N" ${page.checked('mobility23N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="mobility23NA" ${page.checked('mobility23NA')} /><fmt:message key="global.na"/>
                                            (no garden, path or yard exists)
                                        </td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%">24.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.q24"/>
                                        </th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d24"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="mobility24Y" ${page.checked('mobility24Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="mobility24N" ${page.checked('mobility24N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"></td>
                                    </tr>
                                    <tr>
                                        <th class="question" width="5%" valign="top">25.</th>
                                        <th class="question" colspan="3"><fmt:message key="form.homeFalls.petQuestion"/></th>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td colspan="3"><fmt:message key="form.homeFalls.definitions"/>
                                            <fmt:message key="form.homeFalls.d25"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%"></td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="mobility25Y" ${page.checked('mobility25Y')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                        <td width="10%"><input type="checkbox" class="checkbox"
                                                               name="mobility25N" ${page.checked('mobility25N')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                        <td width="75%"><input type="checkbox" class="checkbox"
                                                               name="mobility25NA" ${page.checked('mobility25NA')} /><fmt:message key="global.na"/>
                                            (there are no pets/animals)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3">
                                            <table height="40">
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
                                <fmt:message key="form.homeFalls.previousPage"/></button></td>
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
                                          data-on-click="questionnaire.save"/> <input type="submit"
                                                                                          value="<fmt:message key='global.saveExit'/>"
                                                                                          data-on-click="questionnaire.save-exit"/>
                                </c:if> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          data-on-click="questionnaire.exit"/> <input type="button"
                                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                                         data-on-click="print-page"/>
                            </td>
                            <td align="right"><fmt:message key="form.homeFalls.studyId"/>: <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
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
