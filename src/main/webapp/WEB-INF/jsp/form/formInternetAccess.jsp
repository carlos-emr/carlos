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
        <title><fmt:message key="form.internetAccess.title"/></title>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="rehab-part-a" data-config='{"choiceFormat":[["computerY","computerN"],["internetY","internetN"],["infoY","infoN"]],"allNumericField":["timeDaily","timeWeekly"]}'>
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="InternetAccess"/>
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
                            <th class="subject"><fmt:message key="form.internetAccess.title"/></th>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td valign="top">
                    <table border="0" cellspacing="0" cellpadding="0" height="85%"
                           width="740px" id="page1">
                        <tr>
                            <td colspan="2" valign="top">
                                <table width="740px" height="200px" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="5%" valign="top" align="right">1.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q1"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="computerY" ${page.checked('computerY')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="computerN" ${page.checked('computerN')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="5%" valign="top" align="right">2.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q2"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetY" ${page.checked('internetY')} />
                                            <fmt:message key="global.yes"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetN" ${page.checked('internetN')} />
                                            <fmt:message key="global.no"/>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td width="5%" valign="top" align="right">2.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q3"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetHome" ${page.checked('internetHome')} />
                                            <fmt:message key="form.internetAccess.home"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetWork" ${page.checked('internetWork')} />
                                            <fmt:message key="form.internetAccess.work"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="internetOther"
                                                ${page.checked('internetOther')} /><label for="internet-other-location"> <fmt:message key="form.internetAccess.other"/>; <fmt:message key="form.internetAccess.stable.specifyWhere"/> </label><input type="text" size="20" id="internet-other-location" name="internetOtherTx"
                                                          value="<carlos:encode value="${page.values.internetOtherTx}" context="htmlAttribute"/>"/></td>
                                    </tr>

                                    <tr>
                                        <td width="5%" valign="top" align="right">3.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q4"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%">a. Daily: <input type="text" size="10"
                                                                         name="timeDaily"
                                                                         value="<carlos:encode value="${page.values.timeDaily}" context="htmlAttribute"/>"/>
                                            <fmt:message key="form.internetAccess.hours"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%">b. Weekly: <input type="text" size="10"
                                                                          name="timeWeekly"
                                                                          value="<carlos:encode value="${page.values.timeWeekly}" context="htmlAttribute"/>"/>
                                            <fmt:message key="form.internetAccess.hours"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="5%" valign="top" align="right">4.</td>
                                        <td valign="top"><fmt:message key="form.internetAccess.q5"/></td>
                                    </tr>
                                    <tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="infoY" ${page.checked('infoY')} /> <fmt:message key="global.yes"/>
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="infoN" ${page.checked('infoN')} /> <fmt:message key="global.no"/>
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
                                          data-on-click="rehab-part-a.save"/> <input type="submit"
                                                                                          value="<fmt:message key='global.saveExit'/>"
                                                                                          data-on-click="rehab-part-a.save-exit"/>
                                </c:if> <input type="button" value="<fmt:message key='global.btnExit'/>"
                                          data-on-click="rehab-part-a.exit"/> <input type="button"
                                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                                         data-on-click="print-page"/>
                            </td>
                            <td style="text-align: right">Study ID: <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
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
