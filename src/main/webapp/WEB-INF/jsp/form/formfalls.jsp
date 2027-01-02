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
        <title>History of Falls Questionnaire</title>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="rehab-part-a" data-config='{"choiceFormat":[["fallenLast12MY","fallenLast12MNotRemember"],["injuredY","injuredN"],["medAttnY","medAttnN"],["hospitalizedY","hospitalizedN"],["limitActY","limitActN"]],"checks":[{"start":"fallenLast12MY","end":"limitActN","minCheck":2,"minText":0}],"height":670}'>
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="Falls"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
<input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="1" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">
                <th align='Left'><font face="Arial, Helvetica, sans-serif"
                                       color="#FFFFFF">History of Falls Questionaire</font></th>
            </tr>
        </table>


        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td colspan="2">1. Have you fallen in the last 6 months?</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    name="fallenLast12MY" class="checkbox"
                        ${page.checked('fallenLast12MY')} /></td>
                <td>Yes</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    name="fallenLast12MN" class="checkbox"
                        ${page.checked('fallenLast12MN')} /></td>
                <td>No - go to #5</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="fallenLast12MNotRemember"
                        ${page.checked('fallenLast12MNotRemember')} /></td>
                <td>Cannot Remember - go to #5</td>
            </tr>
            <tr>
                <td colspan="2">If Yes,</td>
            </tr>
            <tr>
                <td colspan="2">2. Were you injured because of your fall?</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="injuredY"
                        ${page.checked('injuredY')} /></td>
                <td>Yes</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="injuredN"
                        ${page.checked('injuredN')} /></td>
                <td>No</td>
            </tr>
            <tr>
                <td colspan="2">3. Did you receive medical attention due to the
                    fall?
                </td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="medAttnY"
                        ${page.checked('medAttnY')} /></td>
                <td>Yes</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="medAttnN"
                        ${page.checked('medAttnN')} /></td>
                <td>No</td>
            </tr>
            <tr>
                <td colspan="2">4. Were you hospitalized because of the fall?</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="hospitalizedY"
                        ${page.checked('hospitalizedY')} /></td>
                <td>Yes</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="hospitalizedN"
                        ${page.checked('hospitalizedN')} /></td>
                <td>No</td>
            </tr>
            <tr>
                <td colspan="2">5. Do you limit your activities because of a
                    fear of falling?
                </td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="limitActY"
                        ${page.checked('limitActY')} /></td>
                <td>Yes</td>
            </tr>
            <tr bgcolor="white">
                <td width="5%" align="right"><input type="checkbox"
                                                    class="checkbox" name="limitActN"
                        ${page.checked('limitActN')} /></td>
                <td>No</td>
            </tr>
        </table>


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
                                                                             data-on-click="print-page"/></td>
                <td align="right">Study ID: <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
                    <input type="hidden" name="studyID"
                           value="<carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="htmlAttribute"/>"/></td>
            </tr>
        </table>


    </form>
    </body>
</html>
