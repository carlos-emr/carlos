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
        <title><fmt:message key="form.mhAssessment.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/mhStyles.css" media="screen"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosMentalHealthForm.js" defer="defer"/>
        <carlos:script src="/js/form/carlosMhAssessmentPrint.js" defer="defer"/>
    </head>

    <body>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="mental-health-form"
          data-on-submit="mentalHealth.validate"
          data-settings="${carlos:forJsonAttribute(page.settings)}">

        <input type="hidden" name="demographic_no"
               value="<carlos:encode value="${page.values.getOrDefault('demographic_no', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="ID"
               value="<carlos:encode value="${page.values.getOrDefault('ID', '0')}" context="htmlAttribute"/>"/>
        <input type="hidden" name="provider_no"
               value="<carlos:encode value="${page.providerNoParam}" context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated"
               value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="MentalHealth"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="c_lastVisited"
               value="<carlos:encode value="${page.lastVisited}" context="htmlAttribute"/>"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="mentalHealth.save"/>
                    <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="mentalHealth.saveExit"/>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="mentalHealth.exit"/>
                    <input type="submit" value="<fmt:message key='global.btnPrint'/>" data-on-click="mentalHealth.print"/>
                </td>
                <td align="right">
                    <a href="${pageContext.request.contextPath}/form/formmhreferral?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Referral</a>
                    &nbsp;|&nbsp; Assessment &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/form/formmhoutcome?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Outcome</a>
                </td>
            </tr>
        </table>

        <table cellpadding="1" cellspacing="0" class="mainTable" bgcolor="#F0F8FF">
            <tr>
                <th align="center"><big><fmt:message key="form.mhAssessment.heading"/></big><br/><br/></th>
            </tr>
            <tr>
                <td colspan="4">
                    <table border="0" cellpadding="2" cellspacing="0" width="100%">
                        <tr>
                            <td width="50%" rowspan="5">&nbsp;</td>
                            <td><fmt:message key="form.mhAssessment.name"/>:</td>
                            <td align="right"><input type="text" name="c_pName" size="40"
                                                     value="<carlos:encode value="${page.values.c_pName}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="form.mhAssessment.sex"/>:</td>
                            <td align="right"><input type="text" name="c_sex" size="40"
                                                     value="<carlos:encode value="${page.values.c_sex}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="form.mhAssessment.address"/>:</td>
                            <td align="right"><input type="text" name="c_address" size="40"
                                                     value="<carlos:encode value="${page.values.c_address}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="form.mhAssessment.homePhone"/>:</td>
                            <td align="right"><input type="text" name="c_homePhone" size="40"
                                                     value="<carlos:encode value="${page.values.c_homePhone}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="form.mhAssessment.birthDate"/> <small>(yyyy/mm/dd)</small>:</td>
                            <td align="right"><input type="text" name="c_birthDate" size="40"
                                                     value="<carlos:encode value="${page.values.c_birthDate}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td>
                    <table class="TableWithBorder" cellpadding="2" cellspacing="0" width="100%">
                        <tr>
                            <td><fmt:message key="form.mhAssessment.referralDate"/> <small>(yyyy/mm/dd)</small>:</td>
                            <td><input type="text" name="c_referralDate" size="40"
                                       value="<carlos:encode value="${page.values.c_referralDate}" context="htmlAttribute"/>"
                                       readonly="readonly"/></td>
                            <td><fmt:message key="form.mhAssessment.referredBy"/>:</td>
                            <td align="right"><input type="text" name="c_referredBy" size="40"
                                                     value="<carlos:encode value="${page.values.c_referredBy}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td>Assessment Date<small>(yyyy/mm/dd)</small>:</td>
                            <td><input type="text" name="a_formDate" size="40"
                                       value="<carlos:encode value="${page.values.a_formDate}" context="htmlAttribute"/>"/></td>
                            <td>HSO Specialist:</td>
                            <td align="right"><input type="text" name="a_specialist" size="40"
                                                     value="<carlos:encode value="${page.values.a_specialist}" context="htmlAttribute"/>"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td colspan="4">
                    <table border="1" cellpadding="2" cellspacing="0" width="100%">
                        <tr>
                            <td class="mhList" valign="top"><fmt:message key="form.mhAssessment.psychSymptoms"/>:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="a_aps1"
                                                                         value="<carlos:encode value="${page.values.a_aps1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="a_aps2"
                                          value="<carlos:encode value="${page.values.a_aps2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="a_aps3"
                                          value="<carlos:encode value="${page.values.a_aps3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.a_aps}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="a_aps"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="a_apsOther"
                                             value="<carlos:encode value="${page.values.a_apsOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" valign="top"><fmt:message key="form.mhAssessment.psychosocialIssues"/>:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="a_api1"
                                                                         value="<carlos:encode value="${page.values.a_api1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="a_api2"
                                          value="<carlos:encode value="${page.values.a_api2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="a_api3"
                                          value="<carlos:encode value="${page.values.a_api3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.a_api}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="a_api"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="a_apiOther"
                                             value="<carlos:encode value="${page.values.a_apiOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" valign="top"><fmt:message key="form.mhAssessment.medPhyIssues"/>:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="a_ampi1"
                                                                         value="<carlos:encode value="${page.values.a_ampi1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="a_ampi2"
                                          value="<carlos:encode value="${page.values.a_ampi2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="a_ampi3"
                                          value="<carlos:encode value="${page.values.a_ampi3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.a_ampi}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="a_ampi"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="a_ampiOther"
                                             value="<carlos:encode value="${page.values.a_ampiOther}" context="htmlAttribute"/>"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="mhSelect"><br/></td>
                            <td class="mhSelect"><br/></td>
                            <td class="mhSelect"><br/></td>
                        </tr>
                        <tr>
                            <td class="mhList" valign="top"><fmt:message key="form.mhAssessment.treatmentPlan"/>:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="a_tp1"
                                                                         value="<carlos:encode value="${page.values.a_tp1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="a_tp2"
                                          value="<carlos:encode value="${page.values.a_tp2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="a_tp3"
                                          value="<carlos:encode value="${page.values.a_tp3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.a_tp}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="a_tp"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="a_tpOther"
                                             value="<carlos:encode value="${page.values.a_tpOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td colspan="2" rowspan="2" class="mhList" valign="top">
                                <fmt:message key="form.mhAssessment.comments"/>:<br/>
                                <textarea class="mhAssTextarea" name="a_assComments"><carlos:encode value="${page.values.a_assComments}"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td class="mhSelect"><br/></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="mentalHealth.save"/>
                    <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="mentalHealth.saveExit"/>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="mentalHealth.exit"/>
                    <input type="submit" value="<fmt:message key='global.btnPrint'/>" data-on-click="mentalHealth.print"/>
                </td>
                <td align="right">
                    <a href="${pageContext.request.contextPath}/form/formmhreferral?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Referral</a>
                    &nbsp;|&nbsp; Assessment &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/form/formmhoutcome?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Outcome</a>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
