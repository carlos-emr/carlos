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
        <title><fmt:message key="form.gripStrength.title"/></title>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="rehab-part-a" data-config='{"allNumericField":["dom1","nonDom1","dom2","nonDom2","dom3","nonDom3","domAvg","nonDomAvg"],"checks":[{"start":"dom1","end":"nonDomAvg","minCheck":0,"minText":8}]}'>
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="GripStrength"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
<input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="740px"
               height="710px">
            <tr>
                <td>
                    <table border="0" cellspacing="0" cellpadding="0" width="740px">
                        <tr>
                            <th class="subject"><fmt:message key="form.gripStrength.title"/></th>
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
                                <table width="100%" height="300px" border="0" cellspacing="1px"
                                       cellpadding="0">
                                    <tr class="title">
                                        <th colspan="2"><fmt:message key="form.gripStrength.time1"/></th>
                                    </tr>
                                    <tr class="title">
                                        <th align="center"><font style="font-size: 85%">
                                            <fmt:message key="form.gripStrength.dominantLimb"/> </font></th>
                                        <th align="center"><font style="font-size: 85%">
                                            <fmt:message key="form.gripStrength.nonDominantLimb"/> </font></th>
                                    </tr>
                                    <tr>
                                        <td bgcolor="white" align="center">1 = <input type="text"
                                                                                      data-on-change="rehab-part-a.grip-avg" data-group="dom"
                                                                                      name="dom1"
                                                                                      value="<carlos:encode value="${page.values.dom1}" context="htmlAttribute"/>"/>
                                        </td>
                                        <td bgcolor="white" align="center">1 = <input type="text"
                                                                                      data-on-change="rehab-part-a.grip-avg" data-group="nonDom"
                                                                                      name="nonDom1"
                                                                                      value="<carlos:encode value="${page.values.nonDom1}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td bgcolor="white" align="center">2 = <input type="text"
                                                                                      data-on-change="rehab-part-a.grip-avg" data-group="dom"
                                                                                      name="dom2"
                                                                                      value="<carlos:encode value="${page.values.dom2}" context="htmlAttribute"/>"/>
                                        </td>
                                        <td bgcolor="white" align="center">2 = <input type="text"
                                                                                      data-on-change="rehab-part-a.grip-avg" data-group="nonDom"
                                                                                      name="nonDom2"
                                                                                      value="<carlos:encode value="${page.values.nonDom2}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td bgcolor="white" align="center">3 = <input type="text"
                                                                                      data-on-change="rehab-part-a.grip-avg" data-group="dom"
                                                                                      name="dom3"
                                                                                      value="<carlos:encode value="${page.values.dom3}" context="htmlAttribute"/>"/>
                                        </td>
                                        <td bgcolor="white" align="center">3 = <input type="text"
                                                                                      data-on-change="rehab-part-a.grip-avg" data-group="nonDom"
                                                                                      name="nonDom3"
                                                                                      value="<carlos:encode value="${page.values.nonDom3}" context="htmlAttribute"/>"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>&nbsp;</td>
                                    </tr>
                                    <tr>
                                        <td bgcolor="white" align="center"><fmt:message key="form.gripStrength.average"/> = <input
                                                type="text" readonly="true" name="domAvg"
                                                value="<carlos:encode value="${page.values.domAvg}" context="htmlAttribute"/>"/></td>
                                        <td bgcolor="white" align="center"><fmt:message key="form.gripStrength.average"/> = <input
                                                type="text" readonly="true" name="nonDomAvg"
                                                value="<carlos:encode value="${page.values.nonDomAvg}" context="htmlAttribute"/>"/></td>
                                    </tr>
                                </table>
                            </td>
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
                            <td align="right"><fmt:message key="form.gripStrength.studyId"/> <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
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
