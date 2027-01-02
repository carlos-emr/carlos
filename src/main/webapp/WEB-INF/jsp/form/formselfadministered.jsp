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
        <title>Self Administered Questions Used in Self-Report Risk Index</title>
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
          data-start="rehabPartB.form" data-rehab-form="selfAdministered">
        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="SelfAdministered"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table border="0" cellspacing="0" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">
                <th align="left"><span style="font-family: Arial, Helvetica, sans-serif; color: #FFFFFF"><fmt:message key="form.selfAdministered.heading"/></span></th>
            </tr>
        </table>

        <table>
            <tr>
                <td>
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td align="right">1.</td>
                            <td><fmt:message key="form.selfAdministered.q1"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="healthEx"
                                    ${page.checked('healthEx')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.excellent"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="healthVG"
                                    ${page.checked('healthVG')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.veryGood"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="healthG"
                                    ${page.checked('healthG')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.good"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="healthF"
                                    ${page.checked('healthF')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.fair"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="healthP"
                                    ${page.checked('healthP')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.poor"/></td>
                        </tr>
                        <tr>
                            <td align="right">2.</td>
                            <td><fmt:message key="form.selfAdministered.q2"/>
                            </td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="stayInHospNo"
                                    ${page.checked('stayInHospNo')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.notAtAll"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="stayInHosp1"
                                    ${page.checked('stayInHosp1')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.oneTime"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="stayInHosp2Or3"
                                    ${page.checked('stayInHosp2Or3')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.twoOrThreeTimes"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="stayInHospMore3"
                                    ${page.checked('stayInHospMore3')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.moreThanThreeTimes"/></td>
                        </tr>
                        <tr>
                            <td align="right">3.</td>
                            <td><fmt:message key="form.selfAdministered.q3"/>
                            </td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="visitPhyNo"
                                    ${page.checked('visitPhyNo')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.notAtAll"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="visitPhy1"
                                    ${page.checked('visitPhy1')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.oneTime"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="visitPhy2Or3"
                                    ${page.checked('visitPhy2Or3')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.twoOrThreeTimes"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="visitPhyMore3"
                                    ${page.checked('visitPhyMore3')} /></td>
                            <td><fmt:message key="form.selfAdministered.opt.moreThanThreeTimes"/></td>
                        </tr>
                        <tr>
                            <td align="right">4.</td>
                            <td><fmt:message key="form.selfAdministered.q4"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="diabetesY"
                                    ${page.checked('diabetesY')} /></td>
                            <td><fmt:message key="global.yes"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="diabetesN"
                                    ${page.checked('diabetesN')} /></td>
                            <td><fmt:message key="global.no"/></td>
                        </tr>
                        <tr>
                            <td align="right">5.</td>
                            <td><fmt:message key="form.selfAdministered.q5"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td colspan="2">
                                <table bgcolor="white">
                                    <tr>
                                        <td width="30%"><fmt:message key="form.selfAdministered.opt.coronaryHeartDisease"/></td>
                                        <td width="20%"><fmt:message key="form.selfAdministered.opt.anginaPectoris"/></td>
                                        <td width="25%"><fmt:message key="form.selfAdministered.opt.myocardialInfarction"/></td>
                                        <td width="25%"><fmt:message key="form.selfAdministered.opt.anyOtherHeartAttack"/></td>
                                    </tr>
                                    <tr>
                                        <td align="left"><input type="checkbox" class="checkbox"
                                                                name="heartDiseaseY"
                                                ${page.checked('heartDiseaseY')} /> <fmt:message key="global.yes"/> <br>
                                            <input type="checkbox" class="checkbox" name="heartDiseaseN"
                                                    ${page.checked('heartDiseaseN')} /> <fmt:message key="global.no"/>
                                        </td>
                                        <td align="left"><input type="checkbox" class="checkbox"
                                                                name="anginaPectorisY"
                                                ${page.checked('anginaPectorisY')} /> <fmt:message key="global.yes"/><br>
                                            <input type="checkbox" class="checkbox" name="anginaPectorisN"
                                                    ${page.checked('anginaPectorisN')} /> <fmt:message key="global.no"/>
                                        </td>
                                        <td align="left"><input type="checkbox" class="checkbox"
                                                                name="myocardialInfarctionY"
                                                ${page.checked('myocardialInfarctionY')} /> <fmt:message key="global.yes"/><br>
                                            <input type="checkbox" class="checkbox"
                                                   name="myocardialInfarctionN"
                                                    ${page.checked('myocardialInfarctionN')} /> <fmt:message key="global.no"/>
                                        </td>
                                        <td align="left"><input type="checkbox" class="checkbox"
                                                                name="anyHeartAttackY"
                                                ${page.checked('anyHeartAttackY')} /> <fmt:message key="global.yes"/><br>
                                            <input type="checkbox" class="checkbox" name="anyHeartAttackN"
                                                    ${page.checked('anyHeartAttackN')} /> <fmt:message key="global.no"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td align="right" valign="top">6.</td>
                            <td><fmt:message key="form.selfAdministered.q6"/>: <carlos:encode value="${page.values.sex}" context="html"/>
                            </td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right">&nbsp;</td>
                            <td></td>
                        </tr>
                        <tr>
                            <td align="right" valign="top">7.</td>
                            <td><fmt:message key="form.selfAdministered.q7"/>
                            </td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="relativeTakeCareY"
                                    ${page.checked('relativeTakeCareY')} /></td>
                            <td><fmt:message key="global.yes"/></td>
                        </tr>
                        <tr bgcolor="white">
                            <td width="5%" align="right"><input type="checkbox"
                                                                class="checkbox" name="relativeTakeCareN"
                                    ${page.checked('relativeTakeCareN')} /></td>
                            <td><fmt:message key="global.no"/></td>
                        </tr>
                        <tr>
                            <td align="right" valign="top">8.</td>
                            <td><fmt:message key="form.selfAdministered.q8"/>: <carlos:encode value="${page.values.dob}" context="html"/>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <table class="Head hidePrint">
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
                <td align="right"><fmt:message key="form.common.studyId"/>: <carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="html"/>
                    <input type="hidden" name="studyID"
                           value="<carlos:encode value="${page.values.getOrDefault('studyID', 'N/A')}" context="htmlAttribute"/>"/>
                    <input type="hidden" name="sex"
                           value="<carlos:encode value="${page.values.sex}" context="htmlAttribute"/>"/>
                    <input type="hidden" name="dob"
                           value="<carlos:encode value="${page.values.dob}" context="htmlAttribute"/>"/></td>
            </tr>
        </table>
    </form>
    </body>
</html>
