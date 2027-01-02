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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="form.formmhreferralprint.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:stylesheet href="/form/mhStyles.css" media="screen"/>
        <style>
            /* Comments comes from a textarea: keep its line breaks on screen and on paper. */
            .mhRefComments { white-space: pre-wrap; }
        </style>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
    </head>

    <body>
    <table class="Head hidePrint">
        <tr>
            <td align="left">
                <input type="button" value="<fmt:message key='global.btnExit'/>" data-on-click="close-window"/>
                <input type="button" value="<fmt:message key='global.btnPrint'/>" data-on-click="print-page"/>
            </td>
        </tr>
    </table>

    <table cellpadding="5" cellspacing="0">
        <tr>
            <th align="left"><big><fmt:message key="form.formmhreferralprint.heading"/></big><br/><br/></th>
        </tr>
        <tr>
            <td>
                <table border="0" cellpadding="5" cellspacing="0" class="tableWithBorder">
                    <tr>
                        <td><fmt:message key="form.formmhreferralprint.label.name"/></td>
                        <td align="left"><carlos:encode value="${page.values.c_pName}"/>&nbsp;</td>
                    </tr>
                    <tr>
                        <td><fmt:message key="form.formmhreferralprint.label.sex"/></td>
                        <td align="left"><carlos:encode value="${page.values.c_sex}"/>&nbsp;</td>
                    </tr>
                    <tr>
                        <td><fmt:message key="form.formmhreferralprint.label.address"/></td>
                        <td align="left"><carlos:encode value="${page.values.c_address}"/>&nbsp;</td>
                    </tr>
                    <tr>
                        <td><fmt:message key="form.formmhreferralprint.label.homePhone"/></td>
                        <td align="left"><carlos:encode value="${page.values.c_homePhone}"/>&nbsp;</td>
                    </tr>
                    <tr>
                        <td><fmt:message key="form.formmhreferralprint.label.birthDate"/> <small><fmt:message key="form.formmhreferralprint.label.dateFormat"/></small>:</td>
                        <td align="left"><carlos:encode value="${page.values.c_birthDate}"/>&nbsp;</td>
                    </tr>
                    <tr>
                        <td><fmt:message key="form.formmhreferralprint.label.referralDate"/><small><fmt:message key="form.formmhreferralprint.label.dateFormat"/></small>:</td>
                        <td align="left"><carlos:encode value="${page.values.c_referralDate}"/>&nbsp;</td>
                    </tr>
                    <tr>
                        <td><fmt:message key="form.formmhreferralprint.label.referredBy"/></td>
                        <td align="left"><carlos:encode value="${page.values.c_referredBy}"/>&nbsp;</td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td>
                <table>
                    <tr>
                        <td class="mhSelect"><fmt:message key="form.formmhreferralprint.section.psychSymptoms"/><br/>
                            1. <b><carlos:encode value="${page.selectedLabels.r_rps1}"/></b><br/>
                            2. <b><carlos:encode value="${page.selectedLabels.r_rps2}"/></b><br/>
                            3. <b><carlos:encode value="${page.selectedLabels.r_rps3}"/></b>
                        </td>
                    </tr>
                    <tr>
                        <td class="mhSelect"><fmt:message key="form.formmhreferralprint.section.psychosocialIssues"/><br/>
                            1. <b><carlos:encode value="${page.selectedLabels.r_rpi1}"/></b><br/>
                            2. <b><carlos:encode value="${page.selectedLabels.r_rpi2}"/></b><br/>
                            3. <b><carlos:encode value="${page.selectedLabels.r_rpi3}"/></b>
                        </td>
                    </tr>
                    <tr>
                        <td class="mhSelect"><fmt:message key="form.formmhreferralprint.section.medPhyIssues"/><br/>
                            1. <b><carlos:encode value="${page.selectedLabels.r_rmpi1}"/></b><br/>
                            2. <b><carlos:encode value="${page.selectedLabels.r_rmpi2}"/></b><br/>
                            3. <b><carlos:encode value="${page.selectedLabels.r_rmpi3}"/></b>
                        </td>
                    </tr>
                    <tr>
                        <td class="mhSelect"><fmt:message key="form.formmhreferralprint.section.interventionsRequested"/><br/>
                            1. <b><carlos:encode value="${page.selectedLabels.r_ir1}"/></b><br/>
                            2. <b><carlos:encode value="${page.selectedLabels.r_ir2}"/></b><br/>
                            3. <b><carlos:encode value="${page.selectedLabels.r_ir3}"/></b>
                        </td>
                    </tr>
                    <tr>
                        <td class="mhSelect"><fmt:message key="form.formmhreferralprint.section.adviceRegardingManagement"/><br/>
                            1. <b><carlos:encode value="${page.selectedLabels.r_arm1}"/></b><br/>
                            2. <b><carlos:encode value="${page.selectedLabels.r_arm2}"/></b><br/>
                            3. <b><carlos:encode value="${page.selectedLabels.r_arm3}"/></b>
                        </td>
                    </tr>
                    <tr>
                        <td class="mhSelect"><fmt:message key="form.formmhreferralprint.section.comments"/><br/>
                            <span class="mhRefComments"><carlos:encode value="${page.values.r_refComments}"/></span>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    <table class="Head hidePrint">
        <tr>
            <td align="left">
                <input type="button" value="<fmt:message key='global.btnExit'/>" data-on-click="close-window"/>
                <input type="button" value="<fmt:message key='global.btnPrint'/>" data-on-click="print-page"/>
            </td>
        </tr>
    </table>
    </body>
</html>
