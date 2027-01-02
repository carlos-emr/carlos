<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarTexts"/>
<fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
<fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
<fmt:message key="global.msgNotSave" var="msgNotSave"/>
<fmt:message key="global.msgDoYouWishMakeChanges" var="msgMakeChanges"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Letterhead</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <style type="text/css">
            .tb1 {
                border: 1px solid;
                width: 100%;
            }

            .tb2 {
                width: 100%;
                border: 1px solid;
            }

            .ip {
                border: none;
                font-size: 13px;
                text-decoration: underline;
                font-family: arial, helvetica, sans-serif;
                width: 100%;
            }

            .ta1 {
                width: 100%;
                align: center;
                font-size: 13px;
                color: black;
                border: 1px dotted;
                font-family: arial, helvetica, sans-serif;
            }

            .ta2 {
                width: 100%;
                align: center;
                font-size: 13px;
                color: black;
                border: none;
                font-family: arial, helvetica, sans-serif;
            }
        </style>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosConsultantForm.js" defer="defer"/>
    </head>
    <body>
        <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="consultant-form"
              data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
              data-msg-make-changes="${carlos:forHtmlAttribute(msgMakeChanges)}">
            <%-- The action of the form is important. Keep the same. --%>
            <input type="hidden" name="demographic_no" value="<carlos:encode value="${page.values.demographic_no}" context="htmlAttribute"/>"/>
            <input type="hidden" name="formCreated" value="<carlos:encode value="${page.values.formCreated}" context="htmlAttribute"/>"/>
            <input type="hidden" name="form_class" value="Consultant"/>
            <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
            <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
            <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
            <input type="hidden" name="submit" value="exit"/>
            <input type="hidden" name="billingreferral_no" value="<carlos:encode value="${page.values.billingreferral_no}" context="htmlAttribute"/>"/>
            <input type="hidden" name="doc_name" value="<carlos:encode value="${page.values.doc_name}" context="htmlAttribute"/>"/>
            <input type="hidden" name="cl_name" value="<carlos:encode value="${page.values.cl_name}" context="htmlAttribute"/>"/>
            <input type="hidden" name="cl_address1" value="<carlos:encode value="${page.values.cl_address1}" context="htmlAttribute"/>"/>
            <input type="hidden" name="cl_address2" value="<carlos:encode value="${page.values.cl_address2}" context="htmlAttribute"/>"/>
            <input type="hidden" name="cl_phone" value="<carlos:encode value="${page.values.cl_phone}" context="htmlAttribute"/>"/>
            <input type="hidden" name="cl_fax" value="<carlos:encode value="${page.values.cl_fax}" context="htmlAttribute"/>"/>
            <input type="hidden" name="project_home" value="${carlos:forHtmlAttribute(page.projectHome)}"/>
            <div style="font-size: 24px; font-family: arial, helvetica, sans-serif;">
                <center>
                    <b><carlos:encode value="${page.values.doc_name}" context="html"/></b>
                </center>
            </div>
            <div style="font-size: 19px; font-family: arial, helvetica, sans-serif;">
                <center>
                    <b><i><carlos:encode value="${page.values.cl_name}" context="html"/></i></b>
                </center>
            </div>
            <font face="Arial, Helvetica, sans-serif">
                <TABLE WIDTH="100%" align="center" cellpadding="0" cellspacing="0" style="font-size: 13px;">
                    <TR>
                        <TD><carlos:encode value="${page.values.cl_address1}" context="html"/></TD>
                        <TD ALIGN="right">Phone: <carlos:encode value="${page.values.cl_phone}" context="html"/></TD>
                    </TR>
                    <TR>
                        <TD><carlos:encode value="${page.values.cl_address2}" context="html"/></TD>
                        <TD ALIGN="right">Fax: <carlos:encode value="${page.values.cl_fax}" context="html"/></TD>
                    </TR>
                </TABLE>
                <center>
                    <TABLE WIDTH="100%" cols="2" style="font-size: 13px;">
                        <TR>
                            <TD>
                                <TABLE align="center" width="100%" style="border: 1px solid;">
                                    <TR>
                                        <TD align="left" width="20%">Date:</TD>
                                        <TD align="left">
                                            <INPUT name="consultTime" id="consultTime"
                                                   style="border: none; font-size: 12px; text-decoration: underline; width: 80%;"
                                                   TYPE="text" value="<carlos:encode value="${page.values.consultTime}" context="htmlAttribute"/>"/><span
                                                id="dating"><a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/formConsultant"
                                                               id="hlSDate"
                                                               data-on-click="consultant.noop"><small>Select Date</small></a></span>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left">To:</TD>
                                        <TD align="left">
                                            <INPUT name="t_name"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 80%;"
                                                   type="text" value="<carlos:encode value="${page.values.t_name}" context="htmlAttribute"/>">&nbsp;<span
                                                id="searching"><a
                                                href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/ViewSearchRefDoc"
                                                data-on-click="consultant.search-ref-doc"
                                                data-search-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/ViewSearchRefDoc"><small>Search #</small></a></span>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left">Address:</TD>
                                        <TD align="left">
                                            <textarea id="t_address1" name="t_address1"
                                                      style="font-size: 13px; text-decoration: underline; width: 90%;"><carlos:encode value="${page.values.t_address1}" context="html"/></textarea>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left"><label for="t_phone">Phone:</label></TD>
                                        <TD align="left">
                                            <INPUT value="<carlos:encode value="${page.values.t_phone}" context="htmlAttribute"/>" id="t_phone" name="t_phone"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 90%;"
                                                   TYPE="text">&nbsp;
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left"><label for="t_fax">Fax:</label></TD>
                                        <TD align="left">
                                            <INPUT value="<carlos:encode value="${page.values.t_fax}" context="htmlAttribute"/>" id="t_fax" name="t_fax"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 90%;"
                                                   TYPE="text">&nbsp;
                                        </TD>
                                    </TR>
                                </TABLE>
                            </TD>
                            <TD>
                                <TABLE WIDTH="100%" align="center" style="border: 1px solid;">
                                    <TR>
                                        <TD align="left" width="40%">Patient:</TD>
                                        <TD align="left">
                                            <INPUT NAME="p_name"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="<carlos:encode value="${page.values.p_name}" context="htmlAttribute"/>"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left">Address:</TD>
                                        <TD align="left">
                                            <INPUT NAME="p_address1"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="<carlos:encode value="${page.values.p_address1}" context="htmlAttribute"/>"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left">&nbsp;</TD>
                                        <TD align="left">
                                            <INPUT NAME="p_address2"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="<carlos:encode value="${page.values.p_address2}" context="htmlAttribute"/>"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left">Phone:</TD>
                                        <TD align="left">
                                            <INPUT NAME="p_phone"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="<carlos:encode value="${page.values.p_phone}" context="htmlAttribute"/>"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left"><fmt:message key="form.consultant.birthdate"/></TD>
                                        <TD align="left">
                                            <INPUT NAME="p_birthdate"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="<carlos:encode value="${page.values.p_birthdate}" context="htmlAttribute"/>"/>
                                        </TD>
                                    </TR>
                                    <TR>
                                        <TD align="left"><fmt:message key="form.consultant.healthCardNo"/></TD>
                                        <TD align="left">
                                            <INPUT NAME="p_healthcard"
                                                   style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                                   TYPE="text" value="<carlos:encode value="${page.values.p_healthcard}" context="htmlAttribute"/>"/>
                                        </TD>
                                    </TR>
                                </TABLE>
                            </TD>
                        </TR>
                    </TABLE>
                </center>
                <br>
                <div id="textDiv"
                     style="visibility: hidden; font-size: 13px; font-family: arial, helvetica, sans-serif; align: left; position: absolute;">
                </div>
                <div id="textareaDiv" style="position: relative;">
                    <%-- A newline straight after the opening tag is dropped by the browser, so one is always emitted: a saved value
                         that itself starts with a line break then survives. The value must sit flush against the closing tag; any
                         newline or indentation before it is saved with the letter and lengthens it on every redisplay + Save
                         (finding 233, #4592). --%>
                    <textarea id="comments" name="comments" class="ta1" rows="60">
<carlos:encode value="${page.values.comments}" context="html"/></textarea>
                </div>
                <div id="buttons">
                    <input id="savebut" type="submit" value="<fmt:message key='global.save'/>" data-on-click="consultant.save"/>
                    <input id="saveexitbut" type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="consultant.save-exit"/>
                    <input id="exitbut" type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="consultant.exit"/>
                    <input id="printbut" type="button" value="<fmt:message key='global.btnPrint'/>" data-on-click="consultant.print"/>
                </div>
            </font>
        </form>
    </body>
</html>
