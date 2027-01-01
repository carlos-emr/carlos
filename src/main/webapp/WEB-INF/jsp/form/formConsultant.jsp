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

--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_form" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_form");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.0 Transitional//EN" "http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd">
<%@ page import="io.github.carlos_emr.carlos.form.*" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmConsultantRecord" %>
<%@ page import="io.github.carlos_emr.carlos.form.FrmRecordFactory" %>
<%
    String formClass = "Consultant";
    String formLink = "formConsultant.jsp";

    int demoNo = Integer.parseInt(request.getParameter("demographic_no"));
    int formId = Integer.parseInt(request.getParameter("formId")); // If <= 0, it means a new form is created, otherwise its an old form that is being editted
    String provNo = (String) session.getAttribute("user");
    FrmRecord rec = (new FrmRecordFactory()).factory(formClass);
    java.util.Properties props = rec.getFormRecord(LoggedInInfo.getLoggedInInfoFromSession(request), demoNo, formId);
    FrmConsultantRecord rec1 = new FrmConsultantRecord();
    String doctor_name = rec1.getProvName(provNo);          // Retrieve the doctors name from provNo
    if (formId <= 0) {
        props = rec1.getInitRefDoc(props, demoNo);
        String refdocNo = props.getProperty("refdocno", "");
        if (!"".equals(refdocNo)) {
            props = rec1.getDocInfo(props, refdocNo);
        }
        props.setProperty("doc_name", doctor_name);
    }

    props.setProperty("formId", "" + formId);
    props.setProperty("provNo", provNo);
    int i, k;
    String doctor, bill;
    String project_home = request.getContextPath().substring(1);
%>


<html>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
    <script type="text/javascript"
            src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key='global.javascript.calendar'/>"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Letterhead</title>
    </head>
    <body onload="cleanForm(); start();">
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post">
            <%//The action of the form is important.  Keep the same%>
        <input type="hidden" name="demographic_no" value="<carlos:encode value='<%= props.getProperty("demographic_no", "0") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="formCreated" value="<carlos:encode value='<%= props.getProperty("formCreated", "") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="form_class" value="<%=formClass%>"/>
        <input type="hidden" name="form_link" value="<%=formLink%>"/>
        <input type="hidden" name="formId" value="<%=formId%>"/>
        <input type="hidden" name="provider_no" value="<carlos:encode value='<%= provNo %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="submit" value="exit"/>
        <input type="hidden" name="billingreferral_no" value="<carlos:encode value='<%= props.getProperty("billingreferral_no", "") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="doc_name" value="<carlos:encode value='<%= props.getProperty("doc_name", "") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="cl_name" value="<carlos:encode value='<%= props.getProperty("cl_name", "") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="cl_address1" value="<carlos:encode value='<%= props.getProperty("cl_address1", "") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="cl_address2" value="<carlos:encode value='<%= props.getProperty("cl_address2", "") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="cl_phone" value="<carlos:encode value='<%= props.getProperty("cl_phone", "") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="cl_fax" value="<carlos:encode value='<%= props.getProperty("cl_fax", "") %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="project_home" value="<%=project_home%>"/>
        <div style="font-size: 24px; font-family: arial, helvetica, sans-serif;">
            <center>
                <b><carlos:encode value='<%= props.getProperty("doc_name", "") %>' context="html"/>
                </b>
            </center>
        </div>
        <div style="font-size: 19px; font-family: arial, helvetica, sans-serif;">
            <center>
                <b><i><carlos:encode value='<%= props.getProperty("cl_name", "") %>' context="html"/>
                </i></b>
            </center>
        </div>
        <font face="Arial, Helvetica, sans-serif">
            <TABLE WIDTH="100%" align="center" cellpadding="0" cellspacing="0" style="font-size: 13px;">
                <TR>
                    <TD><carlos:encode value='<%= props.getProperty("cl_address1", "") %>' context="html"/>
                    </TD>
                    <TD ALIGN="right">Phone: <carlos:encode value='<%= props.getProperty("cl_phone", "") %>' context="html"/>
                    </TD>
                </TR>

                <TR>
                    <TD><carlos:encode value='<%= props.getProperty("cl_address2", "") %>' context="html"/>
                    </TD>
                    <TD ALIGN="right">Fax: <carlos:encode value='<%= props.getProperty("cl_fax", "") %>' context="html"/>
                    </TD>
                </TR>

            </TABLE>
            <center>
                <TABLE WIDTH="100%" cols="2" style="font-size: 13px;">
                    <TD>
                        <TABLE align="center" width="100%" style="border: 1px solid;">
                            <TR>
                                <TD align="left" width="20%">Date:</TD>
                                <TD align="left">
                                    <INPUT name="consultTime" id="consultTime"
                                           style="border: none; font-size: 12px; text-decoration: underline; width: 80%;"
                                           TYPE="text" value="<carlos:encode value='<%= props.getProperty("consultTime", "") %>' context="htmlAttribute"/>"/><span
                                        id="dating"><a href="javascript: function myFunction() {return false; }"
                                                       id="hlSDate"><small>Select Date</small></a></span>
                                </TD>
                            </TR>
                            <TR>
                                <TD align="left">To:</TD>
                                <TD align="left">
                                    <INPUT name="t_name"
                                           style="border: none; font-size: 13px; text-decoration: underline; width: 80%; "
                                           type="text" value="<carlos:encode value='<%= props.getProperty("t_name", "") %>' context="htmlAttribute"/>">&nbsp;</INPUT><span
                                        id="searching"><a
                                        href="javascript:search('billingreferral_no', 't_name', 't_address1', 't_phone', 't_fax')"><small>Search #</small></a></span>

                                </TD>
                            </TR>
                            <TR>
                                <TD align="left">Address:</TD>
                                <TD align="left">

                                    <textarea id="t_address1" name="t_address1"
                                              style="font-size: 13px; text-decoration: underline; width: 90%;"><carlos:encode value='<%= props.getProperty("t_address1", "") %>' context="html"/></textarea>

                                </TD>
                            </TR>
                            <TR>
                                <TD align="left"><label for="t_phone">Phone:</label></TD>
                                <TD align="left">

                                    <INPUT value="<carlos:encode value='<%= props.getProperty("t_phone", "") %>' context="htmlAttribute"/>" id="t_phone" name="t_phone"
                                           style="border: none; font-size: 13px; text-decoration: underline; width: 90%;"
                                           TYPE="text">&nbsp;</INPUT>

                                </TD>
                            </TR>
                            <TR>
                                <TD align="left"><label for="t_fax">Fax:</label></TD>
                                <TD align="left">

                                    <INPUT value="<carlos:encode value='<%= props.getProperty("t_fax", "") %>' context="htmlAttribute"/>" id="t_fax" name="t_fax"
                                           style="border: none; font-size: 13px; text-decoration: underline; width: 90%;"
                                           TYPE="text">&nbsp;</INPUT>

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
                                           TYPE="text" value="<carlos:encode value='<%= props.getProperty("p_name", "") %>' context="htmlAttribute"/>">
                                    </INPUT>

                                </TD>
                            </TR>
                            <TR>
                                <TD align="left">Address:</TD>
                                <TD align="left">

                                    <INPUT NAME="p_address1"
                                           style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                           TYPE="text" value="<carlos:encode value='<%= props.getProperty("p_address1", "") %>' context="htmlAttribute"/>">
                                    </INPUT>

                                </TD>
                            </TR>
                            <TR>
                                <TD align="left">&nbsp;</TD>
                                <TD align="left">

                                    <INPUT NAME="p_address2"
                                           style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                           TYPE="text" value="<carlos:encode value='<%= props.getProperty("p_address2", "") %>' context="htmlAttribute"/>">
                                    </INPUT>

                                </TD>
                            </TR>
                            <TR>
                                <TD align="left">Phone:</TD>
                                <TD align="left">
                                    <INPUT NAME="p_phone"
                                           style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                           TYPE="text" value="<carlos:encode value='<%= props.getProperty("p_phone", "") %>' context="htmlAttribute"/>">
                                    </INPUT>

                                </TD>
                            </TR>
                            <TR>
                                <TD align="left"><fmt:message key="form.consultant.birthdate"/></TD>
                                <TD align="left">
                                    <INPUT NAME="p_birthdate"
                                           style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                           TYPE="text" value="<carlos:encode value='<%= props.getProperty("p_birthdate", "") %>' context="htmlAttribute"/>">
                                    </INPUT>
                                </TD>
                            </TR>
                            <TR>
                                <TD align="left"><fmt:message key="form.consultant.healthCardNo"/></TD>
                                <TD align="left">
                                    <INPUT NAME="p_healthcard"
                                           style="border: none; font-size: 13px; text-decoration: underline; width: 100%;"
                                           TYPE="text" value="<carlos:encode value='<%= props.getProperty("p_healthcard", "") %>' context="htmlAttribute"/>">
                                    </INPUT>
                                </TD>
                            </TR>
                        </TABLE>
                    </TD>
                </TABLE>
            </center>
            <br>
            <div id="textDiv"
                 style="visibility: hidden; font-size: 13px; font-family: arial, helvetica, sans-serif; align: left; position: absolute;">
            </div>
            <script type="text/javascript">
                document.forms[0].t_name.value = "<carlos:encode value='<%= props.getProperty("t_name", "") %>' context="javaScript"/>";
                document.forms[0].t_address1.value = "<carlos:encode value='<%= props.getProperty("t_address", props.getProperty("t_address1", "")) %>' context="javaScript"/>";
                document.forms[0].t_phone.value = "<carlos:encode value='<%= props.getProperty("t_phone", "") %>' context="javaScript"/>";
                document.forms[0].t_fax.value = "<carlos:encode value='<%= props.getProperty("t_fax", "") %>' context="javaScript"/>";
            </script>
            <div id="textareaDiv" style="position: relative;">
    <%-- A newline straight after the opening tag is dropped by the browser, so one is always emitted: a saved value
         that itself starts with a line break then survives. The value must sit flush against the closing tag; any
         newline or indentation before it is saved with the letter and lengthens it on every redisplay + Save
         (finding 233, #4592). --%>
    <textarea id="comments" name="comments" class="ta1" rows="60">
<carlos:encode value='<%= props.getProperty("comments", "") %>' context="html"/></textarea>
            </div>
            <div id="buttons">
                <input id="savebut" type="submit" value="<fmt:message key="global.save"/>" onclick="javascript: return onSave();"/>
                <input id="saveexitbut" type="submit" value="<fmt:message key="global.saveExit"/>" onclick="javascript: return onSaveExit();"/>
                <input id="exitbut" type="submit" value="<fmt:message key="global.btnExit"/>" onclick="javascript: return onExit();"/>
                <input id="printbut" type="button" value="<fmt:message key="global.btnPrint"/>" onclick="javascript: return onPrint();"/>
            </div>
        </body>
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
        </font>


        <script type="text/javascript">
            // Print never saves: it shows the print view, prints, then asks whether to go back to editing. OK used to
            // submit the form with submit=save as well, so "make changes?" saved the letter unasked (issue #4370);
            // only Save and Save & Exit save now. Returning false keeps the Print submit button from posting.
            function onPrint() {
                setVisibility('buttons', 'hidden');
                setVisibility('textareaDiv', 'hidden');
                setVisibility('textDiv', 'visible');
                setVisibility('searching', 'hidden');
                setVisibility('dating', 'hidden');

                const textDiv = document.getElementById("textDiv");
                const commentText = document.getElementById("comments").value;
                textDiv.innerHTML = "";

                // Replace newlines valid <br> tags
                commentText.split("\n").forEach((line, index, array) => {
                    textDiv.appendChild(document.createTextNode(line));
                    if (index < array.length - 1) {
                        textDiv.appendChild(document.createElement("br"));
                    }
                });

                setStyle('textDiv', 'position', 'absolute');
                setStyle('textareaDiv', 'position', 'relative');
                window.print();

                const ret = confirm("<fmt:message key='global.msgDoYouWishMakeChanges'/>");
                if (ret) {
                    setStyle('textareaDiv', 'position', 'absolute');
                    setStyle('textDiv', 'position', 'absolute');
                    setVisibility('textDiv', 'hidden');
                    setVisibility('textareaDiv', 'visible');
                    setVisibility('buttons', 'visible');
                    setVisibility('dating', 'visible');
                    setVisibility('searching', 'visible');
                } else {
                    setVisibility('buttons', 'visible');
                }
                return false;
            }

            function onSave() {
                document.forms[0].submit.value = "save";
                document.forms[0].action = "${pageContext.request.contextPath}/form/SaveForm";
                const ret = confirm("<fmt:message key='global.msgWannaSave'/>");
                return ret;
            }

            function onExit() {
                if (confirm("<fmt:message key='global.msgNotSave'/>") == true) {
                    window.close();
                }
                return (false);
            }

            function onSaveExit() {
                document.forms[0].submit.value = "exit";
                document.forms[0].action = "${pageContext.request.contextPath}/form/SaveFormAndClose";
                const ret = confirm("<fmt:message key='global.msgSaveExit'/>");
                return ret;
            }

            function setStyle(obj, style, value) {
                getRef(obj).style[style] = value;
            }

            function getRef(obj) {
                return (typeof obj == "string") ?
                    document.getElementById(obj) : obj;
            }

            function setClassName(objId, className) {
                document.getElementById(objId).className = className;
            }

            function setVisibility(objId, sVisibility) {
                var obj = document.getElementById(objId);
                obj.style.visibility = sVisibility;
            }

            function countLines(strtocount, cols) {
                var hard_lines = 1;
                var last = 0;
                while (true) {
                    last = strtocount.indexOf("\n", last + 1);
                    hard_lines++;
                    if (last == -1) break;
                }
                var soft_lines = Math.round(strtocount.length / (cols - 1));
                var hard = eval("hard_lines  " + unescape("%3e") + "soft_lines;");
                if (hard) soft_lines = hard_lines;
                return soft_lines;
            }

            function cleanForm() {
                var the_form = document.forms[0];
                for (var x in the_form) {
                    if (!the_form[x]) continue;
                    if (typeof the_form[x].rows != "number") continue;
                    the_form[x].rows = countLines(the_form[x].value, the_form[x].cols) + 1;
                }
                setTimeout("cleanForm();", 300);
            }

            function rs(n, u, w, h, x) {
                args = "width=" + w + ",height=" + h + ",resizable=yes,scrollbars=yes,status=0,top=60,left=30";
                remote = window.open(u, n, args);
            }

            function search(billno, toname, toaddress, tophone, tofax) {
                t0 = escape("document.forms[0].elements[\'" + billno + "\'].value");
                t2 = escape("document.forms[0].elements[\'" + toname + "\'].value");
                t3 = escape("document.forms[0].elements[\'" + toaddress + "\'].value");
                t5 = escape("document.forms[0].elements[\'" + tophone + "\'].value");
                t6 = escape("document.forms[0].elements[\'" + tofax + "\'].value");
                //rs('att',('<%= request.getContextPath() %>/billing/CA/ON/ViewSearchRefDoc?param='+t0+'&toname='+t2),600,600,1);
                rs('att', ('<%= request.getContextPath() %>/billing/CA/ON/ViewSearchRefDoc?param=' + t0 + '&toname=' + t2 + '&toaddress1=' + t3 + '&tophone=' + t5 + '&tofax=' + t6 + '&keyword=' + encodeURIComponent(document.forms[0].elements[toname].value)), 600, 600, 1);
            }

            function start() {

            }
        </script>
        <script language='javascript'>
            Calendar.setup({
                inputField: "consultTime",
                ifFormat: "%Y/%m/%d",
                showsTime: false,
                button: "hlSDate",
                singleClick: true,
                step: 1
            });
        </script>
    </form>
</html>
