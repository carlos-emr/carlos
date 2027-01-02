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
        <title>Treatment Preference</title>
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
          data-start="rehabPartB.form" data-rehab-form="treatmentPref">
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="TreatmentPref"/>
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
                            <th class="subject">Treatment Preference</th>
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
                                        <td width="5%" valign="top" align="right"></td>
                                        <td valign="top">You will be randomly assigned to a
                                            treatment group or a control group. <br>
                                            We are interested in your preference which will in no way
                                            influence which group you are ultimately assigned by chance
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="treatmentGr" ${page.checked('treatmentGr')} />
                                            I would prefer to be assigned to the treatment group
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="controlGr" ${page.checked('controlGr')} />
                                            I would prefer to be assigned to the control group
                                        </td>
                                    </tr>
                                    <tr bgcolor="white">
                                        <td width="5%" align="right"></td>
                                        <td width="95%"><input type="checkbox" class="checkbox"
                                                               name="eitherGr" ${page.checked('eitherGr')} />
                                            I have no preference for either group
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
                                <c:if test="${!page.viewOnly}">
                                    <input type="submit" value="<fmt:message key='global.save'/>"
                                           data-on-click="rehabPartB.save"/>
                                    <input type="submit" value="<fmt:message key='global.saveExit'/>"
                                           data-on-click="rehabPartB.saveExit"/>
                                </c:if>
                                <input type="button" value="<fmt:message key='global.btnExit'/>"
                                       data-on-click="rehabPartB.exit"/>
                                <input type="button" value="<fmt:message key='global.btnPrint'/>"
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
