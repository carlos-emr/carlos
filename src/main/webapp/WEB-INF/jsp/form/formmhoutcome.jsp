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
        <title>Mental Health Outcome</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/mhStyles.css" media="screen"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosMentalHealthForm.js" defer="defer"/>
        <carlos:script src="/js/form/carlosMhOutcomePrint.js" defer="defer"/>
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
                    &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/form/formmhassessment?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Assessment</a>
                    &nbsp;|&nbsp; Outcome
                </td>
            </tr>
        </table>

        <table cellpadding="1" cellspacing="0" class="mainTable" bgcolor="#FFF8DC">
            <tr>
                <th align="center"><big>MENTAL HEALTH OUTCOME</big><br/><br/></th>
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
                            <td align="left"><input type="text" name="c_referralDate"
                                                    value="<carlos:encode value="${page.values.c_referralDate}" context="htmlAttribute"/>"
                                                    readonly="readonly"/></td>
                            <td>Referred By:</td>
                            <td align="left"><input type="text" name="c_referredBy"
                                                    value="<carlos:encode value="${page.values.c_referredBy}" context="htmlAttribute"/>"
                                                    readonly="readonly"/></td>
                            <td>Number of Visits:</td>
                            <td align="left"><input type="text" name="o_numVisits"
                                                    value="<carlos:encode value="${page.values.o_numVisits}" context="htmlAttribute"/>"/></td>
                        </tr>
                        <tr>
                            <td>Termination Date<small>(yyyy/mm/dd)</small>:</td>
                            <td align="left"><input type="text" name="o_formDate"
                                                    value="<carlos:encode value="${page.values.o_formDate}" context="htmlAttribute"/>"/></td>
                            <td>HSO Specialist:</td>
                            <td align="left"><input type="text" name="o_specialist"
                                                    value="<carlos:encode value="${page.values.o_specialist}" context="htmlAttribute"/>"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td colspan="4">
                    <table border="1" cellpadding="2" cellspacing="0" width="100%">
                        <tr>
                            <td class="mhList" valign="top">Services Provided:<br/><br/>
                                &nbsp; 1. <input type="text" name="o_sp1"
                                                 value="<carlos:encode value="${page.values.o_sp1}" context="htmlAttribute"/>"
                                                 size="2"/> &nbsp;
                                2. <input type="text" name="o_sp2"
                                          value="<carlos:encode value="${page.values.o_sp2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="o_sp3"
                                          value="<carlos:encode value="${page.values.o_sp3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.o_sp}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="o_sp"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="o_spOther"
                                             value="<carlos:encode value="${page.values.o_spOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" valign="top">Problems Encountered:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="o_pe1"
                                                                         value="<carlos:encode value="${page.values.o_pe1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="o_pe2"
                                          value="<carlos:encode value="${page.values.o_pe2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="o_pe3"
                                          value="<carlos:encode value="${page.values.o_pe3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.o_pe}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="o_pe"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="o_peOther"
                                             value="<carlos:encode value="${page.values.o_peOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" valign="top">Disposition:<br/><br/>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp; 1. <input type="text" name="o_d1"
                                                                         value="<carlos:encode value="${page.values.o_d1}" context="htmlAttribute"/>"
                                                                         size="2"/> &nbsp;
                                2. <input type="text" name="o_d2"
                                          value="<carlos:encode value="${page.values.o_d2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="o_d3"
                                          value="<carlos:encode value="${page.values.o_d3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.o_d}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="o_d"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="o_dOther"
                                             value="<carlos:encode value="${page.values.o_dOther}" context="htmlAttribute"/>"/>
                            </td>
                            <td class="mhList" valign="top">Patient Not Seen:<br/><br/>
                                &nbsp; 1. <input type="text" name="o_pns1"
                                                 value="<carlos:encode value="${page.values.o_pns1}" context="htmlAttribute"/>"
                                                 size="2"/> &nbsp;
                                2. <input type="text" name="o_pns2"
                                          value="<carlos:encode value="${page.values.o_pns2}" context="htmlAttribute"/>"
                                          size="2"/> &nbsp;
                                3. <input type="text" name="o_pns3"
                                          value="<carlos:encode value="${page.values.o_pns3}" context="htmlAttribute"/>"
                                          size="2"/><br/><br/>
                                <c:forEach items="${page.options.o_pns}" var="item">
                                    <a href="#" class="mhlink" data-on-click="mentalHealth.insert" data-group="o_pns"
                                       data-num="${carlos:forHtmlAttribute(item.number)}"><carlos:encode value="${item.number}"/>.
                                        <carlos:encode value="${item.label}"/></a><br/>
                                </c:forEach>
                                &nbsp;<input type="text" name="o_pnsOther"
                                             value="<carlos:encode value="${page.values.o_pnsOther}" context="htmlAttribute"/>"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="mhSelect"><br/></td>
                            <td class="mhSelect"><br/></td>
                            <td class="mhSelect"><br/></td>
                            <td class="mhSelect"><br/></td>
                        </tr>
                        <tr>
                            <td colspan="4" class="mhList" valign="top">Assessment Comments:<br/>
                                <textarea class="mhOutTextarea" name="o_outComments"><carlos:encode value="${page.values.o_outComments}"/></textarea>
                            </td>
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
                    &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/form/formmhassessment?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">Assessment</a>
                    &nbsp;|&nbsp; Outcome
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
