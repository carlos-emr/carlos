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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
<fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
<fmt:message key="global.msgNotSave" var="msgNotSave"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="form.counseling.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <style type="text/css" media="print">
            .DoNotPrint {
                display: none;
            }
        </style>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartA.js" defer="defer"/>
        <carlos:script src="/js/form/carlosCounselingPrint.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0" bgcolor="#eeeeee">
        <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="clinical-part-a"
              data-resize="768x768"
              data-reset-target="empty"
              data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}">

            <div class="DoNotPrint">
                <p><fmt:message key="form.counseling.dateNote"/></p>
            </div>
            <input type="text" name="formCreated" value="${carlos:forHtmlAttribute(page.valueOrDefault('formCreated', ''))}"/>
            <input type="hidden" name="form_class" value="Counseling"/>
            <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
            <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
            <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.valueOrDefault('demographic_no', '0'))}"/>
            <input type="hidden" name="doc_name" value="${carlos:forHtmlAttribute(page.valueOrDefault('doc_name', ''))}"/>
            <input type="hidden" name="cl_name" value="${carlos:forHtmlAttribute(page.valueOrDefault('clinicName', ''))}"/>
            <input type="hidden" name="cl_address1" value="${carlos:forHtmlAttribute(page.valueOrDefault('clinicAddress', ''))}"/>
            <input type="hidden" name="cl_address2" value="${carlos:forHtmlAttribute(page.valueOrDefault('clinicCity', ''))}"/>
            <input type="hidden" name="cl_phone" value="${carlos:forHtmlAttribute(page.valueOrDefault('clinicPhone', ''))}"/>
            <input type="hidden" name="cl_fax" value="${carlos:forHtmlAttribute(page.valueOrDefault('clinicFax', ''))}"/>
            <input type="hidden" name="submit" value="exit"/>

            <div style="font-size: 24px; font-family: arial, helvetica, sans-serif;">
                <center>
                    <b><fmt:message key="form.counseling.note"/></b>
                </center>
            </div>
            <div style="font-size: 19px; font-family: arial, helvetica, sans-serif;">
                <center>
                    <b><i><carlos:encode value="${page.valueOrDefault('clinicName', '')}" context="html"/></i></b>
                </center>
            </div>
            <font face="Arial, Helvetica, sans-serif">
                <TABLE WIDTH="100%" align="center" cellpadding="0" cellspacing="0" style="font-size: 13px;">
                    <TR>
                        <TD><carlos:encode value="${page.valueOrDefault('clinicAddress', '')}" context="html"/></TD>
                        <TD ALIGN="right"><fmt:message key="global.phoneLabel"/> <carlos:encode value="${page.valueOrDefault('clinicPhone', '')}" context="html"/></TD>
                    </TR>
                    <TR>
                        <TD><carlos:encode value="${page.valueOrDefault('clinicCity', '')}" context="html"/></TD>
                        <TD ALIGN="right"><fmt:message key="global.faxLabel"/> <carlos:encode value="${page.valueOrDefault('clinicFax', '')}" context="html"/></TD>
                    </TR>
                </TABLE>
                <center>
                    <TABLE WIDTH="100%" cols="2" style="font-size: 13px;">
                        <TR>
                            <TD>
                                <TABLE WIDTH="100%" align="center" style="border: 1px solid;">
                                    <TR>
                                        <TD align="left" width="40%"><fmt:message key="global.patientLabel"/></TD>
                                        <TD align="left">
                                            <INPUT NAME="p_name"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="${carlos:forHtmlAttribute(page.patientName)}"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left"><fmt:message key="global.addressLabel"/></TD>
                                        <TD align="left">
                                            <INPUT NAME="p_address1"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="${carlos:forHtmlAttribute(page.patientAddressLine1)}"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left">&nbsp;</TD>
                                        <TD align="left">
                                            <INPUT NAME="p_address2"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="${carlos:forHtmlAttribute(page.patientAddressLine2)}"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left"><fmt:message key="global.phoneLabel"/></TD>
                                        <TD align="left">
                                            <INPUT NAME="p_phone"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="${carlos:forHtmlAttribute(page.patientPhone)}"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left"><fmt:message key="global.birthdateLabel"/></TD>
                                        <TD align="left">
                                            <INPUT NAME="p_birthdate"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="${carlos:forHtmlAttribute(page.patientBirthdate)}"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left"><fmt:message key="global.healthCardLabel"/></TD>
                                        <TD align="left">
                                            <INPUT NAME="p_healthcard"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="${carlos:forHtmlAttribute(page.patientHealthCard)}"/>
                                        </TD>
                                    </TR>
                                </TABLE>
                            </TD>
                        </TR>
                    </TABLE>
                </center>
                <br>

                <div id="textareaDiv" style="position: relative;width:800px">
                    <textarea id="comments" name="comments" cols="100" rows="60"
                              style="overflow:hidden; font-family:courier new; font-size:12px;"><carlos:encode value="${page.valueOrDefault('comments', '')}" context="html"/></textarea>
                </div>

                <div id="buttons">
                    <input id="savebut" type="submit" value="<fmt:message key='global.save'/>" data-on-click="clinical.save"/>
                    <input id="saveexitbut" type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="clinical.save-exit"/>
                    <input id="exitbut" type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="clinical.exit"/>
                    <input id="printPDF" type="submit" value="<fmt:message key='global.printPdf'/>" data-on-click="clinical.print-pdf"/>
                </div>
            </font>
        </form>
    </body>
</html>
