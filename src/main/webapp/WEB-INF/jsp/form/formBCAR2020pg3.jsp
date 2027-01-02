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
        <title><fmt:message key="form.formBCAR2020pg3.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">

        <carlos:stylesheet media="all" href="/share/calendar/calendar.css" title="win2k-cold-1"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/css/formBCAR2020.css"/>

        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <fmt:message key="global.javascript.calendar" var="calendarTexts"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/js/jquery.are-you-sure.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/formBCAR2020Record.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcar2020Page.js" defer="defer"/>

        <!-- Field Naming Scheme throughout BCAR2020
                c_XXXX Is a checkbox field
                d_XXXX Is a textbox field containing a date
                t_XXXX Is a textbox field containing text
                s_XXXX Is a drop down field (select field)
        -->
    </head>

<body bgproperties="fixed">
    <div id="maincontent">
        <div id="content_bar" class="innertube">
            <form action="${pageContext.request.contextPath}/form/BCAR2020Save" method="post" data-start="bcar2020" data-settings="${carlos:forJsonAttribute(page.settings)}">
                <input type="hidden" id="demographicNo" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                <input type="hidden" id="formId" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
                <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
                <input type="hidden" id="user" name="provNo" value="${carlos:forHtmlAttribute(page.provNo)}"/>

                <input type="hidden" name="forwardTo" value="${carlos:forHtmlAttribute(page.pageNo)}"/>
                <input type="hidden" name="pageNo" value="${carlos:forHtmlAttribute(page.pageNo)}"/>
                <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>

                <input type="hidden" id="printPg1" name="printPg1" value=""/>
                <input type="hidden" id="printPg2" name="printPg2" value=""/>
                <input type="hidden" id="printPg3" name="printPg3" value=""/>
                <input type="hidden" id="printPg4" name="printPg4" value=""/>
                <input type="hidden" id="printPg5" name="printPg5" value=""/>
                <input type="hidden" id="printPg6" name="printPg6" value=""/>

                <!-- Option Header -->
                <table class="sectionHeader hidePrint">
                    <tr>
                        <td align="left" rowspan="2" width="58%" style="padding:10px !important;">
                            <input type="submit" class="btn btn-primary" data-bcar-button="save" data-on-click="bcar2020.save" value="<fmt:message key='global.save'/>"/>
                            <input type="submit" class="btn btn-secondary" data-bcar-button="save-exit" data-on-click="bcar2020.save-exit" value="<fmt:message key='global.saveExit'/>"/>

                            <input type="submit" class="btn btn-danger" data-bcar-button="exit" data-on-click="bcar2020.exit" value="<fmt:message key='global.btnExit'/>"/>
                            <input type="submit" class="btn btn-secondary" data-on-click="bcar2020.print" value="<fmt:message key='global.btnPrint'/>"/>
                            <span style="display:none"><input id="printBtn" type="submit" value="PrintIt"/></span>

                        </td>

                        <td align="right" rowspan="2" width="5%" valign="top">
                            <b>
                                <fmt:message key="form.formBCAR2020pg3.label.edit"/>
                            </b>
                        </td>
                        <td align="right" width="37%">
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="1"><fmt:message key="form.formBCAR2020pg3.link.part1"/></a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="2"><fmt:message key="form.formBCAR2020pg3.link.part2page1"/></a>
                            |
                            <b>
                                <a href="#" data-on-click="bcar2020.page-change" data-page-no="3"><fmt:message key="form.formBCAR2020pg3.link.part2page2"/></a>
                            </b>
                        </td>
                    </tr>
                    <tr>
                        <td align="right">
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="6" class="small10"><fmt:message key="form.formBCAR2020pg3.link.attachments"/></a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="4" class="small10"><fmt:message key="form.formBCAR2020pg3.link.referencePage1"/></a>
                            |
                            <a href="#" data-on-click="bcar2020.page-change" data-page-no="5" class="small10"><fmt:message key="form.formBCAR2020pg3.link.referencePage2"/></a>
                        </td>
                    </tr>
                </table>

                <!-- Page Heading -->
                <table width="100%">
                    <tr>
                        <th align="left"><fmt:message key="form.formBCAR2020pg3.heading.record"/> <font size="-2"><fmt:message key="form.formBCAR2020pg3.heading.subtitle"/></font></th>
                    </tr>
                </table>

                <table width="100%" class="small9">
                    <tr>
                        <td width="60%" valign="top">
                            <!-- Planned place of birth -->
                            <table width="100%" class="outside-border">
                                <tr>
                                    <td colspan="2">
                                        <span class="title"><fmt:message key="form.formBCAR2020pg3.section.perinatalConsiderationsAndReferrals"/></span><span
                                            class="sub-text"> (cont'd)</span>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="2">
                                        <div class="div-right">
                                            <span class="title"><fmt:message key="form.formBCAR2020pg3.label.confirmedEDD"/></span>
                                            <span class="sub-text">(dd/mm/yyyy)</span>
                                            <input type="text" id="d_confirmedEDD" name="d_confirmedEDD"
                                                   title="Section 16 - Confirmed EDD" size="10" maxlength="150"
                                                   value="${carlos:forHtmlAttribute(page.values['d_confirmedEDD'])}"/>
                                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="d_confirmedEDD_cal">
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <fmt:message key="form.formBCAR2020pg3.label.lifestyleSubstanceUse"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_considerationsContdLifestyle" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_considerationsContdLifestyle'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <fmt:message key="form.formBCAR2020pg3.label.pregnancy"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_considerationsContdPregnancy" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_considerationsContdPregnancy'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <fmt:message key="form.formBCAR2020pg3.label.labourBirth"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_considerationsContdLabour" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_considerationsContdLabour'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <fmt:message key="form.formBCAR2020pg3.label.breastfeeding"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_considerationsContdBreastfeeding" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_considerationsContdBreastfeeding'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <fmt:message key="form.formBCAR2020pg3.label.postpartum"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_considerationsContdPostpartum" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_considerationsContdPostpartum'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <fmt:message key="form.formBCAR2020pg3.label.contraceptionPlan"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_considerationsContdContraception" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_considerationsContdContraception'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <fmt:message key="form.formBCAR2020pg3.label.newborn"/>
                                    </td>
                                    <td>
                                        <input type="text" name="t_considerationsContdNewborn" class="text-style"
                                               size="60" maxlength="150"
                                               value="${carlos:forHtmlAttribute(page.values['t_considerationsContdNewborn'])}"/>
                                    </td>
                                </tr>
                            </table>
                        </td>
                        <td width="40%" valign="top">
                            <!-- Addressograph/Label -->
                            <table width="100%" class="no-border">
                                <tr>
                                    <td valign="top" width="50%">
                                        <fmt:message key="form.formBCAR2020pg3.label.surname"/><br/>
                                        <input type="text" name="t_patientSurname" class="text-style" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientSurname'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                    <td valign="top" width="50%" colspan="2">
                                        <fmt:message key="form.formBCAR2020pg3.label.givenName"/><br/>
                                        <input type="text" name="t_patientGivenName" class="text-style" size="30"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientGivenName'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <fmt:message key="form.formBCAR2020pg3.label.addressNumberStreetName"/><br/>
                                        <input type="text" name="t_patientAddress" class="text-style" size="60"
                                               maxlength="100"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientAddress'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td width="50%">
                                        <fmt:message key="form.formBCAR2020pg3.label.city"/><br/>
                                        <input type="text" name="t_patientCity" class="text-style" size="60"
                                               maxlength="50"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientCity'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg3.label.province"/><br/>
                                        <input type="text" name="t_patientProvince" class="text-style" size="60"
                                               maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientProvince'])}"/>
                                    </td>
                                    <td width="25%">
                                        <fmt:message key="form.formBCAR2020pg3.label.postalCode"/><br/>
                                        <input type="text" name="t_patientPostal" class="text-style" size="60"
                                               maxlength="10"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientPostal'])}"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <table width="100%" cellpadding="0">
                                            <tr>
                                                <td width="33%">
                                                    <fmt:message key="form.formBCAR2020pg3.label.homePhoneNumber"/>
                                                </td>
                                                <td width="33%">
                                                    <fmt:message key="form.formBCAR2020pg3.label.workPhoneNumber"/>
                                                </td>
                                                <td width="34%">
                                                    <fmt:message key="form.formBCAR2020pg3.label.cellPhoneNumber"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <input type="text" name="t_patientPhone" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhone'])}"/>
                                                </td>
                                                <td>
                                                    <input type="text" name="t_patientPhoneWork" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhoneWork'])}"/>
                                                </td>
                                                <td>
                                                    <input type="text" name="t_patientPhoneCell" style="width: 100%"
                                                           size="60" maxlength="15"
                                                           value="${carlos:forHtmlAttribute(page.values['t_patientPhoneCell'])}"/>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <fmt:message key="form.formBCAR2020pg3.label.personalHealthNumber"/><br/>
                                        <input type="text" name="t_patientHIN" class="text-style" size="60"
                                               maxlength="10"
                                               value="${carlos:forHtmlAttribute(page.values['t_patientHIN'])}"
                                               title="This field is readonly, please update the master demographic"
                                               readonly/>
                                    </td>
                                </tr>
                            </table>

                            <br/>
                            <br/>
                        </td>
                    </tr>
                </table>

                <table width="100%" class="outside-border">
                    <tr>
                        <td>
                            <div class="div-center"><i><fmt:message key="form.formBCAR2020pg3.label.continuedFromPreviousPage"/></i></div>
                        </td>
                    </tr>
                </table>

                <!-- 17 Prenatal Visits Summary -->
                <table width="100%" border="1" class="prenatalVisits">
                    <tr>
                        <th width="11%">
                            <span class="title">17.</span>
                            <fmt:message key="form.formBCAR2020pg3.label.date"/>
                            <br/>
                            <span class="sub-text">(dd/mm/yyyy)</span>
                        </th>
                        <th width="4%">
                            GA
                            <br/>
                            <span class="sub-text">(wks/days)</span>
                        </th>
                        <th width="6%">
                            BP
                        </th>
                            <th width="7%">
                            <fmt:message key="form.formBCAR2020pg3.label.urine"/>
                            <br/>
                            <span class="sub-text">(if indicated)</span>
                        </th>
                        <th width="4%">
                            WT
                            <br/>
                            <span class="sub-text">(kg)</span>
                        </th>
                        <th width="4%">
                            <fmt:message key="form.formBCAR2020pg3.label.fundus"/>
                            <br/>
                            <span class="sub-text">(cm)</span>
                        </th>
                        <th width="5%">
                            FHR
                            <br/>
                            <span class="sub-text">(per min)</span>
                        </th>
                        <th width="4%">
                            <fmt:message key="form.formBCAR2020pg3.header.fm"/>
                        </th>
                        <th width="7%">
                            <fmt:message key="form.formBCAR2020pg3.header.presentation"/> &
                            <br/>
                            <fmt:message key="form.formBCAR2020pg3.header.position"/>
                        </th>
                        <th width="40%">
                            <fmt:message key="form.formBCAR2020pg3.header.comments"/>
                        </th>
                        <th width="5%">
                            <fmt:message key="form.formBCAR2020pg3.header.next"/><br/>
                            <fmt:message key="form.formBCAR2020pg3.header.visit"/>
                        </th>
                        <th width="3%">
                            <fmt:message key="form.formBCAR2020pg3.header.initials"/>
                        </th>
                    </tr>
                    <c:forEach items="${page.visitRows}" var="row">
                    <tr>
                        <td>
                            <div class="div-center">
                                <input type="text" id="d_prenatalVisitDate${carlos:forHtmlAttribute(row.number)}" name="d_prenatalVisitDate${carlos:forHtmlAttribute(row.number)}" title="17. Prenatal Visit Line ${carlos:forHtmlAttribute(row.number)} - Visit Date" size="9" maxlength="150" value="${carlos:forHtmlAttribute(row.date)}"/>
                                <img src="images/cal.gif" id="d_prenatalVisitDate${carlos:forHtmlAttribute(row.number)}_cal">
                            </div>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitGA${carlos:forHtmlAttribute(row.number)}" title="17. Prenatal Visit Line ${carlos:forHtmlAttribute(row.number)} - GA" class="calcField" size="8" maxlength="150" value="${carlos:forHtmlAttribute(row.ga)}" data-on-dblclick="bcar2020.calc-ga" data-result="t_prenatalVisitGA${carlos:forHtmlAttribute(row.number)}" data-edd="d_confirmedEDD" data-comparison="d_prenatalVisitDate${carlos:forHtmlAttribute(row.number)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitBP${carlos:forHtmlAttribute(row.number)}" class="text-style" size="10" maxlength="150" value="${carlos:forHtmlAttribute(row.bp)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitUrine${carlos:forHtmlAttribute(row.number)}" class="text-style" size="10" maxlength="150" value="${carlos:forHtmlAttribute(row.urine)}"/>
                        </td>
                        <td>
                            <input type="text" title="Enter a value in pounds(lbs) then double click to convert to kilograms(kg)" name="t_prenatalVisitWt${carlos:forHtmlAttribute(row.number)}" class="calcField" size="10" maxlength="150" data-on-dblclick="bcar2020.wt-to-metric" value="${carlos:forHtmlAttribute(row.wt)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitFundus${carlos:forHtmlAttribute(row.number)}" class="text-style" size="10" maxlength="150" value="${carlos:forHtmlAttribute(row.fundus)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitFHR${carlos:forHtmlAttribute(row.number)}" class="text-style" size="10" maxlength="150" value="${carlos:forHtmlAttribute(row.fhr)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitFM${carlos:forHtmlAttribute(row.number)}" class="text-style" size="10" maxlength="150" value="${carlos:forHtmlAttribute(row.fm)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitPosition${carlos:forHtmlAttribute(row.number)}" class="text-style" size="10" maxlength="150" value="${carlos:forHtmlAttribute(row.position)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitComments${carlos:forHtmlAttribute(row.number)}" class="text-style" size="30" maxlength="150" value="${carlos:forHtmlAttribute(row.comments)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitNextVisit${carlos:forHtmlAttribute(row.number)}" class="text-style" size="10" maxlength="150" value="${carlos:forHtmlAttribute(row.nextVisit)}"/>
                        </td>
                        <td>
                            <input type="text" name="t_prenatalVisitInitials${carlos:forHtmlAttribute(row.number)}" class="text-style" size="3" maxlength="150" value="${carlos:forHtmlAttribute(row.initials)}"/>
                        </td>
                    </tr>
                    </c:forEach>
</table>
                <table width="100%" class="outside-border">
                    <tr>
                        <td colspan="5">
                            <span class="title"><fmt:message key="form.formBCAR2020pg3.section.signOffs"/></span>
                        </td>
                    </tr>
                    <tr>
                        <td width="40%">
                            <div class="divFlex">
                                1.
                                <span class="sub-text"><fmt:message key="form.formBCAR2020pg3.label.nameHint"/></span>
                                <input type="text" name="t_signOffsName1" class="text-style" size="30" maxlength="150"
                                       value="${carlos:forHtmlAttribute(page.values['t_signOffsName1'])}"/>
                            </div>
                        </td>
                        <td width="40%">
                            <div class="divFlex">
                                <span class="sub-text"><fmt:message key="form.formBCAR2020pg3.label.signatureHint"/></span>
                                <input type="text" name="t_signOffsSignature1" class="text-style" size="30"
                                       maxlength="150"
                                       value="${carlos:forHtmlAttribute(page.values['t_signOffsSignature1'])}"/>
                            </div>
                        </td>
                        <td width="6%">
                            <input type="checkbox"
                                   name="c_signOffsMD1" ${page.checked('c_signOffsMD1')} />
                            <fmt:message key="form.formBCAR2020pg3.label.md"/>
                        </td>
                        <td width="7%">
                            <input type="checkbox"
                                   name="c_signOffsRM1" ${page.checked('c_signOffsRM1')} />
                            <fmt:message key="form.formBCAR2020pg3.label.rm"/>
                        </td>
                        <td width="7%">
                            <input type="checkbox"
                                   name="c_signOffsNP1" ${page.checked('c_signOffsNP1')} />
                            <fmt:message key="form.formBCAR2020pg3.label.np"/>
                        </td>
                    </tr>
                    <tr>
                        <td width="40%">
                            <div class="divFlex">
                                2.
                                <span class="sub-text"><fmt:message key="form.formBCAR2020pg3.label.nameHint"/></span>
                                <input type="text" name="t_signOffsName2" class="text-style" size="30" maxlength="150"
                                       value="${carlos:forHtmlAttribute(page.values['t_signOffsName2'])}"/>
                            </div>
                        </td>
                        <td width="40%">
                            <div class="divFlex">
                                <span class="sub-text"><fmt:message key="form.formBCAR2020pg3.label.signatureHint"/></span>
                                <input type="text" name="t_signOffsSignature2" class="text-style" size="30"
                                       maxlength="150"
                                       value="${carlos:forHtmlAttribute(page.values['t_signOffsSignature2'])}"/>
                            </div>
                        </td>
                        <td width="6%">
                            <input type="checkbox"
                                   name="c_signOffsMD2" ${page.checked('c_signOffsMD2')} />
                            <fmt:message key="form.formBCAR2020pg3.label.md"/>
                        </td>
                        <td width="7%">
                            <input type="checkbox"
                                   name="c_signOffsRM2" ${page.checked('c_signOffsRM2')} />
                            <fmt:message key="form.formBCAR2020pg3.label.rm"/>
                        </td>
                        <td width="7%">
                            <input type="checkbox"
                                   name="c_signOffsNP2" ${page.checked('c_signOffsNP2')} />
                            <fmt:message key="form.formBCAR2020pg3.label.np"/>
                        </td>
                    </tr>
                    <tr>
                        <td width="40%">
                            <div class="divFlex">
                                3.
                                <span class="sub-text"><fmt:message key="form.formBCAR2020pg3.label.nameHint"/></span>
                                <input type="text" name="t_signOffsName3" class="text-style" size="30" maxlength="150"
                                       value="${carlos:forHtmlAttribute(page.values['t_signOffsName3'])}"/>
                            </div>
                        </td>
                        <td width="40%">
                            <div class="divFlex">
                                <span class="sub-text"><fmt:message key="form.formBCAR2020pg3.label.signatureHint"/></span>
                                <input type="text" name="t_signOffsSignature3" class="text-style" size="30"
                                       maxlength="150"
                                       value="${carlos:forHtmlAttribute(page.values['t_signOffsSignature3'])}"/>
                            </div>
                        </td>
                        <td width="6%">
                            <input type="checkbox"
                                   name="c_signOffsMD3" ${page.checked('c_signOffsMD3')} />
                            <fmt:message key="form.formBCAR2020pg3.label.md"/>
                        </td>
                        <td width="7%">
                            <input type="checkbox"
                                   name="c_signOffsRM3" ${page.checked('c_signOffsRM3')} />
                            <fmt:message key="form.formBCAR2020pg3.label.rm"/>
                        </td>
                        <td width="7%">
                            <input type="checkbox"
                                   name="c_signOffsNP3" ${page.checked('c_signOffsNP3')} />
                            <fmt:message key="form.formBCAR2020pg3.label.np"/>
                        </td>
                    </tr>
                </table>
            </form>
        </div>
    </div>

    <div id="print-dialog" title="<fmt:message key='form.formBCAR2020pg3.title.print'/>">
        <p class="validateTips"></p>
        <p><fmt:message key="form.formBCAR2020pg3.msg.saveBeforePrint"/></p>
        <div>
            <input type="checkbox" data-on-click="bcar2020.print-select-all" id="print_all"
                   class="text ui-widget-content ui-corner-all"/>
            <label for="print_all" class="small10"><fmt:message key="form.formBCAR2020pg3.label.selectAll"/></label>
        </div>
        <form>
            <fieldset>
                <input type="checkbox" name="print_pr1" id="print_pr1" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr1"><fmt:message key="form.formBCAR2020pg3.link.part1"/></label>
                <br/>
                <input type="checkbox" name="print_pr2" id="print_pr2" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr2"><fmt:message key="form.formBCAR2020pg3.link.part2page1"/></label>
                <br/>
                <input type="checkbox" name="print_pr3" id="print_pr3" checked="checked"
                       class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr3"><fmt:message key="form.formBCAR2020pg3.link.part2page2"/></label>
                <br/>
                <input type="checkbox" name="print_att" id="print_att" class="text ui-widget-content ui-corner-all"/>
                <label for="print_att"><fmt:message key="form.formBCAR2020pg3.label.attachmentsAdditionalInfo"/></label>
                <br/>
                <input type="checkbox" name="print_pr4" id="print_pr4" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr4"><fmt:message key="form.formBCAR2020pg3.link.referencePage1"/></label>
                <br/>
                <input type="checkbox" name="print_pr5" id="print_pr5" class="text ui-widget-content ui-corner-all"/>
                <label for="print_pr5"><fmt:message key="form.formBCAR2020pg3.link.referencePage2"/></label>
                <br/>
            </fieldset>
        </form>
    </div>
    </body>


</html>
