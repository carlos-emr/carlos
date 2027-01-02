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
        <title>Mental Health Referral</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/mhStyles.css" media="screen"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosMentalHealthForm.js" defer="defer"/>
        <carlos:script src="/js/form/carlosMhReferralPrint.js" defer="defer"/>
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
                <td align="right">Referral &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/form/formmhassessment?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Assessment</a>
                    &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/form/formmhoutcome?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Outcome</a>
                </td>
            </tr>
        </table>

        <table cellpadding="1" cellspacing="0" class="mainTable" bgcolor="#E0EEE0">
            <tr>
                <th align="center"><big>MENTAL HEALTH REFERRAL</big><br/><br/></th>
            </tr>
            <tr>
                <td colspan="4">
                    <table border="0" cellpadding="2" cellspacing="0" width="100%">
                        <tr>
                            <td width="50%" rowspan="5">&nbsp;</td>
                            <td>Name:</td>
                            <td align="right"><input type="text" name="c_pName" size="40"
                                                     value="<carlos:encode value="${page.values.c_pName}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td>Sex:</td>
                            <td align="right"><input type="text" name="c_sex" size="40"
                                                     value="<carlos:encode value="${page.values.c_sex}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td>Address:</td>
                            <td align="right"><input type="text" name="c_address" size="40"
                                                     value="<carlos:encode value="${page.values.c_address}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td>Home Phone:</td>
                            <td align="right"><input type="text" name="c_homePhone" size="40"
                                                     value="<carlos:encode value="${page.values.c_homePhone}" context="htmlAttribute"/>"
                                                     readonly="readonly"/></td>
                        </tr>
                        <tr>
                            <td>Birth Date <small>(yyyy/mm/dd)</small>:</td>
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
                            <td>Referral Date<small>(yyyy/mm/dd)</small>:</td>
                            <td><input type="text" name="c_referralDate" size="40"
                                       value="<carlos:encode value="${page.values.c_referralDate}" context="htmlAttribute"/>"/></td>
                            <td>Referred By:</td>
                            <td align="right"><input type="text" name="c_referredBy" size="40"
                                                     value="<carlos:encode value="${page.values.c_referredBy}" context="htmlAttribute"/>"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td colspan="4">
                    <table border="1" cellpadding="2" cellspacing="0" width="100%">
                        <tr>
                            <td class="mhList" valign="top">Psychiatric Symptoms:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="r_rps1"
                                                                         value="<carlos:encode value="${page.values.r_rps1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="r_rps2"
                                          value="<carlos:encode value="${page.values.r_rps2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="r_rps3"
                                          value="<carlos:encode value="${page.values.r_rps3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.r_rps}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="r_rps"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="r_rpsOther"
                                             value="<carlos:encode value="${page.values.r_rpsOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" valign="top">Psychosocial Issues:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="r_rpi1"
                                                                         value="<carlos:encode value="${page.values.r_rpi1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="r_rpi2"
                                          value="<carlos:encode value="${page.values.r_rpi2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="r_rpi3"
                                          value="<carlos:encode value="${page.values.r_rpi3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.r_rpi}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="r_rpi"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="r_rpiOther"
                                             value="<carlos:encode value="${page.values.r_rpiOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" valign="top">Med/Phy Issues:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="r_rmpi1"
                                                                         value="<carlos:encode value="${page.values.r_rmpi1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="r_rmpi2"
                                          value="<carlos:encode value="${page.values.r_rmpi2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="r_rmpi3"
                                          value="<carlos:encode value="${page.values.r_rmpi3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.r_rmpi}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="r_rmpi"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="r_rmpiOther"
                                             value="<carlos:encode value="${page.values.r_rmpiOther}" context="htmlAttribute"/>"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="mhSelect"><br/></td>
                            <td class="mhSelect"><br/></td>
                            <td class="mhSelect"><br/></td>
                        </tr>
                        <tr>
                            <td class="mhList" valign="top">Interventions Requested:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="r_ir1"
                                                                         value="<carlos:encode value="${page.values.r_ir1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="r_ir2"
                                          value="<carlos:encode value="${page.values.r_ir2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="r_ir3"
                                          value="<carlos:encode value="${page.values.r_ir3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.r_ir}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="r_ir"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="r_irOther"
                                             value="<carlos:encode value="${page.values.r_irOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" valign="top">Advice Regarding Management:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="r_arm1"
                                                                         value="<carlos:encode value="${page.values.r_arm1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="r_arm2"
                                          value="<carlos:encode value="${page.values.r_arm2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="r_arm3"
                                          value="<carlos:encode value="${page.values.r_arm3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.r_arm}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="r_arm"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="r_armOther"
                                             value="<carlos:encode value="${page.values.r_armOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" rowspan="2" valign="top">Comments:<br/>
                                <textarea class="mhRefTextarea" name="r_refComments"><carlos:encode value="${page.values.r_refComments}"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td class="mhSelect"><br/></td>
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
                <td align="right">Referral &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/form/formmhassessment?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Assessment</a>
                    &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/form/formmhoutcome?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Outcome</a>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
