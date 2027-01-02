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
<%--
    Purpose: Allows scheduling staff to apply a schedule template to a provider's calendar by
             selecting days of the week, date ranges, and site locations.

    Features:
    - View and delete existing recurring schedules (rschedule) for a provider
    - Apply a schedule template to one or more days of the week
    - Supports alternate-week scheduling (A/B weeks)
    - Multi-site location selection per day
    - Displays a live template preview via scheduleDisplayTemplate.jsp

    Parameters:
    - provider_no  (String) — provider number from session/URL
    - provider_name (String) — display name of the provider
    - sdate        (String, optional) — schedule start date (yyyy-MM-dd)
    - alternate    (String, optional) — "checked" to enable alternate-week mode
    - delete       (String, optional) — "1" to delete the current schedule
    - deldate      (String, optional) — "b" or "all" to also delete schedule dates

    The completed provider selection is published for the subsequent Apply request.

    @since 2001-02-01
--%>
<!DOCTYPE html>
<%@ page import="java.util.*" %>
<%@ page import="java.net.*" %>
<%@ page import="java.lang.*" %>
<%@ page import="java.nio.charset.StandardCharsets" %>
<%@ page import="io.github.carlos_emr.*" %>
<%@ page import="io.github.carlos_emr.carlos.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ScheduleDate" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.RSchedule" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.RScheduleDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.ScheduleTemplate" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SiteDao" %>
<%@ page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Site" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%@ page import="io.github.carlos_emr.carlos.schedule.web.ScheduleCalendarCache" %>
<%@ page import="io.github.carlos_emr.carlos.utility.RefusalNotice" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%
    ScheduleDateDao scheduleDateDao = SpringUtils.getBean(ScheduleDateDao.class);
    RScheduleDao rScheduleDao = SpringUtils.getBean(RScheduleDao.class);
    ScheduleTemplateDao scheduleTemplateDao = SpringUtils.getBean(ScheduleTemplateDao.class);
%>
<html lang="<%= SafeEncode.forHtmlAttribute(request.getLocale().toLanguageTag()) %>">

    <%
        if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
        String CurProviderNo = (String) session.getAttribute("user");

        if (session.getAttribute("userrole") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
        String CurRoleName = session.getAttribute("userrole") + "," + session.getAttribute("user");

        boolean bMultisites = IsPropertiesOn.isMultisitesEnable();
        boolean isSiteAccessPrivacy = false;
    %>


    <security:oscarSec objectName="_site_access_privacy" roleName="<%=CurRoleName%>" rights="r" reverse="false">
        <%isSiteAccessPrivacy = bMultisites; %>
    </security:oscarSec>


    <%
        // All variables are request-local (NOT instance variables — avoids thread-safety issues)
        String[] bgColors = null;
        List<String> excludedSites = new ArrayList<>();

        String weekdaytag[] = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
        boolean bAlternate = (request.getParameter("alternate") != null && request.getParameter("alternate").equals("checked")) ? true : false;
        boolean bOrigAlt = false;

        CarlosProperties props = CarlosProperties.getInstance();

        boolean bMoreAddr = bMultisites
                ? true
                : (props.getProperty("scheduleSiteID", "").equals("") ? false : true);
        String[] addr;

        String reqProviderNo = request.getParameter("provider_no");
        if (reqProviderNo == null || reqProviderNo.isBlank()) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        if (bMultisites) {
            // Upfront authorization: when site-access privacy is enabled, verify the current user
            // shares at least one site with the requested provider before loading any provider-scoped data.
            if (isSiteAccessPrivacy) {
                if (!reqProviderNo.equals(CurProviderNo)) {
                    SiteDao authCheck = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);
                    List<Site> targetSites = authCheck.getActiveSitesByProviderNo(reqProviderNo);
                    List<Site> curUserSites = authCheck.getActiveSitesByProviderNo(CurProviderNo);
                    boolean canAccess = false;
                    for (Site site : targetSites) {
                        if (curUserSites.contains(site)) {
                            canAccess = true;
                            break;
                        }
                    }
                    if (!canAccess) {
                        response.sendError(HttpServletResponse.SC_FORBIDDEN);
                        return;
                    }
                }
            }

            //multisite starts =====================
            SiteDao siteDao = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);
            List<Site> sites = siteDao.getActiveSitesByProviderNo(reqProviderNo);
            List<Site> managerSites;

            if (isSiteAccessPrivacy) {
                // login user have site manager role
                managerSites = siteDao.getActiveSitesByProviderNo(CurProviderNo);
                //build excluded sites list for sites that not in current site manager
                for (Site site : sites) {
                    if (!managerSites.contains(site)) {
                        excludedSites.add(site.getName());
                    }
                }

            }

            //login user have admin role
            addr = new String[sites.size() + 1];
            bgColors = new String[sites.size() + 1];

            for (int i = 0; i < sites.size(); i++) {
                addr[i] = sites.get(i).getName();
                bgColors[i] = sites.get(i).getBgColor();
            }
            addr[sites.size()] = "NONE";
            bgColors[sites.size()] = "white";


            //multisite ends =====================
        } else {
            addr = props.getProperty("scheduleSiteID", "").split("\\|");
        }

    %>
    <%
        String today = UtilDateUtilities.DateToString(new java.util.Date(), "yyyy-MM-dd");
        String lastYear = (Integer.parseInt(today.substring(0, today.indexOf('-'))) - 2) + today.substring(today.indexOf('-'));
        String providerNoForJavaScript = SafeEncode.forJavaScriptBlock(StringUtils.noNull(request.getParameter("provider_no")));
        String providerNameForJavaScript = SafeEncode.forJavaScriptBlock(StringUtils.noNull(request.getParameter("provider_name")));

        if (request.getParameter("delete") != null && request.getParameter("delete").equals("1")) { //delete rschedule

            // Authorization: when site privacy is enabled, verify the current user manages
            // at least one of the target provider's sites before allowing the delete.
            if (isSiteAccessPrivacy) {
                SiteDao authSiteDao = (SiteDao) WebApplicationContextUtils.getWebApplicationContext(application).getBean(SiteDao.class);
                String deleteProviderNo = request.getParameter("provider_no");
                boolean canManage = CurProviderNo.equals(deleteProviderNo);
                if (!canManage && deleteProviderNo != null) {
                    List<Site> targetSites = authSiteDao.getActiveSitesByProviderNo(deleteProviderNo);
                    List<Site> curUserSites = authSiteDao.getActiveSitesByProviderNo(CurProviderNo);
                    for (Site site : targetSites) {
                        if (curUserSites.contains(site)) {
                            canManage = true;
                            break;
                        }
                    }
                }
                if (!canManage) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return;
                }
            }

            String[] param = new String[2];
            String edate = null;
            param[0] = request.getParameter("provider_no");
            param[1] = request.getParameter("sdate") != null ? request.getParameter("sdate") : today;
            RSchedule rs1 = rScheduleDao.search_rschedule_current1(request.getParameter("provider_no"), ConversionUtils.fromDateString(request.getParameter("sdate") != null ? request.getParameter("sdate") : today));


            if (rs1 != null) {
                param[1] = ConversionUtils.toDateString(rs1.getsDate());
                edate = ConversionUtils.toDateString(rs1.geteDate());
            }

            List<RSchedule> rsl = rScheduleDao.findByProviderNoAndDates(request.getParameter("provider_no"), MyDateFormat.getSysDate(request.getParameter("sdate") != null ? request.getParameter("sdate") : today));

            for (RSchedule rs : rsl) {
                rs.setStatus("D");
                rScheduleDao.merge(rs);
            }

            rsl = rScheduleDao.findByProviderAvailableAndDate(request.getParameter("provider_no"), "A", MyDateFormat.getSysDate(request.getParameter("sdate") != null ? request.getParameter("sdate") : today));
            for (RSchedule rs : rsl) {
                rs.setStatus("D");
                rScheduleDao.merge(rs);
            }

            if (request.getParameter("deldate") != null && (request.getParameter("deldate").equals("b") || request.getParameter("deldate").equals("all"))) { //delete scheduledate
                if (request.getParameter("deldate").equals("b")) {
                    List<ScheduleDate> sds = scheduleDateDao.findByProviderPriorityAndDateRange(request.getParameter("provider_no"), 'b', MyDateFormat.getSysDate(request.getParameter("sdate") != null ? request.getParameter("sdate") : today), MyDateFormat.getSysDate(edate));
                    for (ScheduleDate sd : sds) {
                        sd.setStatus('D');
                        scheduleDateDao.merge(sd);
                    }
                } else {
                    List<ScheduleDate> sds = scheduleDateDao.findByProviderAndDateRange(request.getParameter("provider_no"), MyDateFormat.getSysDate(request.getParameter("sdate") != null ? request.getParameter("sdate") : today), MyDateFormat.getSysDate(edate));
                    for (ScheduleDate sd : sds) {
                        sd.setStatus('D');
                        scheduleDateDao.merge(sd);
                    }
                }
            }
            String providerNoParam = URLEncoder.encode(StringUtils.noNull(param.length > 0 ? param[0] : ""), StandardCharsets.UTF_8);
            String providerNameParam = URLEncoder.encode(StringUtils.noNull(request.getParameter("provider_name")), StandardCharsets.UTF_8);
            response.sendRedirect(request.getContextPath() + "/schedule/TemplateApplying?provider_no=" + providerNoParam + "&provider_name=" + providerNameParam);
            return;
        } else {
            RscheduleBean scheduleRscheduleBean = new RscheduleBean();
            java.util.Date selectedDate = ConversionUtils.fromDateString(request.getParameter("sdate") != null ? request.getParameter("sdate") : today);
            RSchedule selectedRule = rScheduleDao.search_rschedule_current1(reqProviderNo, selectedDate);
            if (selectedRule == null) {
                selectedRule = rScheduleDao.search_rschedule_current2(reqProviderNo, selectedDate);
            }
            if (selectedRule == null) {
                scheduleRscheduleBean.provider_no = reqProviderNo;
            } else {
                scheduleRscheduleBean.setRscheduleBean(selectedRule.getProviderNo(), ConversionUtils.toDateString(selectedRule.getsDate()),
                        ConversionUtils.toDateString(selectedRule.geteDate()), selectedRule.getAvailable(), selectedRule.getDayOfWeek(),
                        selectedRule.getAvailHourB(), selectedRule.getAvailHour(), selectedRule.getCreator());
                bOrigAlt = "A".equals(selectedRule.getAvailable()) && request.getParameter("bFirstDisp") == null;
            }
            String templateSelection = ScheduleCalendarCache.selectTemplate(session, reqProviderNo, scheduleRscheduleBean);
            if (templateSelection == null) {
                RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT,
                        "error.refusal.scheduleCalendarChanged", "The calendar open in this session is for another provider.");
                return;
            }
    %>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title><fmt:message key="schedule.scheduletemplateapplying.title"/></title>
        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <fmt:message key="schedule.scheduletemplateapplying.msgDeleteConfirmation" var="jsDeleteConfirmation"/>
        <fmt:message key="schedule.scheduletemplateapplying.previewUnavailable" var="previewUnavailable"/>
        <fmt:message key="schedule.scheduletemplateapplying.msgIncorrectOutput" var="jsIncorrectOutput"/>
        <fmt:message key="schedule.scheduletemplateapplying.msgInputDate" var="jsInputDate"/>
        <fmt:message key="schedule.scheduletemplateapplying.msgInputCorrectDate" var="jsInputCorrectDate"/>
        <fmt:message key="schedule.scheduletemplateapplying.msgDateOrder" var="jsDateOrder"/>
        <fmt:message key="schedule.scheduletemplateapplying.msgSelectDay" var="jsSelectDay"/>
        <fmt:message key="schedule.scheduletemplateapplying.btnDelete" var="btnDelete"/>
        <fmt:message key="schedule.scheduletemplateapplying.btnNext" var="btnNext"/>
        <script>
            // i18n messages — encoded server-side to be safe for JS string literals
            var i18n = {
                msgDeleteConfirmation: "<carlos:encode value='<%= (String)pageContext.getAttribute("jsDeleteConfirmation") %>' context="javaScriptBlock"/>",
                msgIncorrectOutput:    "<carlos:encode value='<%= (String)pageContext.getAttribute("jsIncorrectOutput") %>' context="javaScriptBlock"/>",
                msgInputDate:          "<carlos:encode value='<%= (String)pageContext.getAttribute("jsInputDate") %>' context="javaScriptBlock"/>",
                msgInputCorrectDate:   "<carlos:encode value='<%= (String)pageContext.getAttribute("jsInputCorrectDate") %>' context="javaScriptBlock"/>",
                msgDateOrder:          "<carlos:encode value='<%= (String)pageContext.getAttribute("jsDateOrder") %>' context="javaScriptBlock"/>",
                msgSelectDay:          "<carlos:encode value='<%= (String)pageContext.getAttribute("jsSelectDay") %>' context="javaScriptBlock"/>"
            };

            <c:set var="__enc_1"><carlos:encode value='<%= StringUtils.noNull(request.getParameter("provider_no")) %>' context="uriComponent"/></c:set>
            var previewRequest = 0;
            async function displayTemplate(s) {
                var requestId = ++previewRequest;
                var preview = document.getElementById("template");
                preview.replaceChildren();
                if (s.selectedIndex < 0) return;
                var templateName = encodeURIComponent(s.value);
                var url = "${pageContext.request.contextPath}/schedule/DisplayTemplate?name=" + templateName + "&providerid=<carlos:encode value='${__enc_1}' context="javaScript"/>";
                try {
                    var response = await fetch(url);
                    if (!response.ok || response.redirected) throw new Error("Template preview unavailable");
                    var html = await response.text();
                    if (requestId === previewRequest) preview.innerHTML = html;
                } catch (error) {
                    if (requestId === previewRequest) {
                        preview.textContent = "<carlos:encode value='<%= (String)pageContext.getAttribute("previewUnavailable") %>' context="javaScriptBlock"/>";
                    }
                }
            }

            function selectrschedule(s) {
                var ref = "${pageContext.request.contextPath}/schedule/TemplateApplying";
                ref += "?provider_no=<%=URLEncoder.encode(StringUtils.noNull(request.getParameter("provider_no")), StandardCharsets.UTF_8)%>&provider_name=<%=URLEncoder.encode(StringUtils.noNull(request.getParameter("provider_name")), StandardCharsets.UTF_8)%>";
                ref += "&sdate=" + s.options[s.selectedIndex].value;
                window.location.href = ref;
            }

            function setFormValue(form, name, value) {
                var controls = Array.prototype.slice.call(form.elements).filter(function(control) {
                    return control.name === name;
                });
                if (controls.length > 0) {
                    controls[0].value = value;
                    for (var i = 1; i < controls.length; i++) {
                        if (controls[i].type === 'hidden') {
                            controls[i].parentNode.removeChild(controls[i]);
                        }
                    }
                    return;
                }
                var input = document.createElement('input');
                input.type = 'hidden';
                input.name = name;
                input.value = value;
                form.appendChild(input);
            }

            function onBtnDelete(s) {
                if (confirm(i18n.msgDeleteConfirmation)) {
                    var form = document.forms['schedule'];
                    if (!form) {
                        return;
                    }
                    form.method = 'post';
                    form.action = "${pageContext.request.contextPath}/schedule/TemplateApplying";
                    setFormValue(form, 'provider_no', '<%= providerNoForJavaScript %>');
                    setFormValue(form, 'provider_name', '<%= providerNameForJavaScript %>');
                    setFormValue(form, 'sdate', s.options[s.selectedIndex].value);
                    setFormValue(form, 'delete', '1');
                    setFormValue(form, 'deldate', 'all');
                    form.submit();
                }
            }

            function checkDate(y, m, d) {
                var days = new Array(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31);
                var year, month, day;

                //do we have sane values for date?
                if (isNaN(year = parseInt(y)) || isNaN(month = parseInt(m)) || isNaN(day = parseInt(d)))
                    return false;

                //are we dealing with a leap year?
                if ((year % 4 == 0) && (year % 100 != 0))
                    days[1] = 29;
                else if ((year % 4 == 0) && (year % 100 == 0) && (year % 400 == 0))
                    days[1] = 29;

                if ((year < 1970) || (month < 1) || (month > 12) || (day < 1) || (day > days[month - 1]))
                    return false;

                return true;
            }

            function onChangeDates() {
                if (!checkDate(document.schedule.syear.value, document.schedule.smonth.value, document.schedule.sday.value)) {
                    alert(i18n.msgIncorrectOutput);
                }
            }

            function onChangeDatee() {
                if (!checkDate(document.schedule.eyear.value, document.schedule.emonth.value, document.schedule.eday.value)) {
                    alert(i18n.msgIncorrectOutput);
                }
            }

            function onAlternate() {
                if (document.schedule.alternate.checked) {
                    a = window.location.href.lastIndexOf("&bFirstDisp=") > 0 ? "" : "&bFirstDisp=0";
                    if (window.location.href.lastIndexOf("&alternate=") > 0) c = window.location.href;
                    else c = window.location.href;
                    window.location.href = c + a + "&alternate=checked";
                } else {
                    a = window.location.href.lastIndexOf("&bFirstDisp=") > 0 ? "" : "&bFirstDisp=0";
                    if (window.location.href.lastIndexOf("&alternate=") > 0) c = window.location.href.substring(0, window.location.href.lastIndexOf("&alternate="));
                    else c = window.location.href;
                    window.location.href = c + a;
                }
            }

            function upCaseCtrl(ctrl) {
                ctrl.value = ctrl.value.toUpperCase();
            }

            function addDataString() {
                var str = "";
                var str1 = "";
                if (document.schedule.checksun.checked) {
                    str += "1 ";
                    str1 += "<SUN>" + document.schedule.sunfrom1.value + "</SUN>";
                    <%=bMoreAddr? getJSstr("A7", "sunaddr1") : "" %>
                    //alert("<A7>"+document.schedule.sunaddr1[document.schedule.sunaddr1.selectedIndex].text+"</A7>");
                }
                if (document.schedule.checksun.unchecked) {
                    str = str.replace("1 ", "");
//	str1 = str1.replace();
                }
                if (document.schedule.checkmon.checked) {
                    str += "2 ";
                    str1 += "<MON>" + document.schedule.monfrom1.value + "</MON>";
                    <%=bMoreAddr? getJSstr("A1", "monaddr1") : "" %>
                }
                if (document.schedule.checkmon.unchecked) {
                    str = str.replace("2 ", "");
                }
                if (document.schedule.checktue.checked) {
                    str += "3 ";
                    str1 += "<TUE>" + document.schedule.tuefrom1.value + "</TUE>";
                    <%=bMoreAddr? getJSstr("A2", "tueaddr1") : "" %>
                }
                if (document.schedule.checktue.unchecked) {
                    str = str.replace("3 ", "");
                }
                if (document.schedule.checkwed.checked) {
                    str += "4 ";
                    str1 += "<WED>" + document.schedule.wedfrom1.value + "</WED>";
                    <%=bMoreAddr? getJSstr("A3", "wedaddr1") : "" %>
                }
                if (document.schedule.checkwed.unchecked) {
                    str = str.replace("4 ", "");
                }
                if (document.schedule.checkthu.checked) {
                    str += "5 ";
                    str1 += "<THU>" + document.schedule.thufrom1.value + "</THU>";
                    <%=bMoreAddr? getJSstr("A4", "thuaddr1") : "" %>
                }
                if (document.schedule.checkthu.unchecked) {
                    str = str.replace("5 ", "");
                }
                if (document.schedule.checkfri.checked) {
                    str += "6 ";
                    str1 += "<FRI>" + document.schedule.frifrom1.value + "</FRI>";
                    <%=bMoreAddr? getJSstr("A5", "friaddr1") : "" %>
                }
                if (document.schedule.checkfri.unchecked) {
                    str = str.replace("6 ", "");
                }
                if (document.schedule.checksat.checked) {
                    str += "7 ";
                    str1 += "<SAT>" + document.schedule.satfrom1.value + "</SAT>";
                    <%=bMoreAddr? getJSstr("A6", "sataddr1") : "" %>
                }
                if (document.schedule.checksat.unchecked) {
                    str = str.replace("7 ", "");
                }

                document.schedule.day_of_week.value = str;
                document.schedule.avail_hour.value = str1;

                if (document.schedule.syear.value == "" || document.schedule.smonth.value == "" || document.schedule.sday.value == "") {
//	  alert("<fmt:message key="schedule.scheduletemplateapplying.msgInputDate"/>"); return false;
                } else {
                    return true;
                }
            }

            function addDataStringB() {
                var strB = "";
                var str1 = "";
                if (document.schedule.checksun2.checked) {
                    strB += "1 ";
                    str1 += "<SUN>" + document.schedule.sunfrom2.value + "</SUN>";
                    <%=bMoreAddr? getJSstr("A7", "sunaddr2") : "" %>
                }
                if (document.schedule.checksun2.unchecked) {
                    strB = strB.replace("1 ", "");
//	str1 = str1.replace();
                }
                if (document.schedule.checkmon2.checked) {
                    strB += "2 ";
                    str1 += "<MON>" + document.schedule.monfrom2.value + "</MON>";
                    <%=bMoreAddr? getJSstr("A1", "monaddr2") : "" %>
                }
                if (document.schedule.checkmon2.unchecked) {
                    strB = strB.replace("2 ", "");
                }
                if (document.schedule.checktue2.checked) {
                    strB += "3 ";
                    str1 += "<TUE>" + document.schedule.tuefrom2.value + "</TUE>";
                    <%=bMoreAddr? getJSstr("A2", "tueaddr2") : "" %>
                }
                if (document.schedule.checktue2.unchecked) {
                    strB = strB.replace("3 ", "");
                }
                if (document.schedule.checkwed2.checked) {
                    strB += "4 ";
                    str1 += "<WED>" + document.schedule.wedfrom2.value + "</WED>";
                    <%=bMoreAddr? getJSstr("A3", "wedaddr2") : "" %>
                }
                if (document.schedule.checkwed2.unchecked) {
                    strB = strB.replace("4 ", "");
                }
                if (document.schedule.checkthu2.checked) {
                    strB += "5 ";
                    str1 += "<THU>" + document.schedule.thufrom2.value + "</THU>";
                    <%=bMoreAddr? getJSstr("A4", "thuaddr2") : "" %>
                }
                if (document.schedule.checkthu2.unchecked) {
                    strB = strB.replace("5 ", "");
                }
                if (document.schedule.checkfri2.checked) {
                    strB += "6 ";
                    str1 += "<FRI>" + document.schedule.frifrom2.value + "</FRI>";
                    <%=bMoreAddr? getJSstr("A5", "friaddr2") : "" %>
                }
                if (document.schedule.checkfri2.unchecked) {
                    strB = strB.replace("6 ", "");
                }
                if (document.schedule.checksat2.checked) {
                    strB += "7 ";
                    str1 += "<SAT>" + document.schedule.satfrom2.value + "</SAT>";
                    <%=bMoreAddr? getJSstr("A6", "sataddr2") : "" %>
                }
                if (document.schedule.checksat2.unchecked) {
                    strB = strB.replace("7 ", "");
                }

                document.schedule.day_of_weekB.value = strB;
                document.schedule.avail_hourB.value = str1;
                if (document.schedule.syear.value == "" || document.schedule.smonth.value == "" || document.schedule.sday.value == "") {
//	  alert("<fmt:message key="schedule.scheduletemplateapplying.msgInputDate"/>"); return false;
                } else {
                    return true;
                }
            }

            function addDataString1() {
                if (document.schedule.syear.value == "" || document.schedule.smonth.value == "" || document.schedule.sday.value == "" || document.schedule.eyear.value == "" || document.schedule.emonth.value == "" || document.schedule.eday.value == "") {
                    alert(i18n.msgInputDate);
                    return false;
                } else if (!checkDate(document.schedule.syear.value, document.schedule.smonth.value, document.schedule.sday.value) || !checkDate(document.schedule.eyear.value, document.schedule.emonth.value, document.schedule.eday.value)) {
                    alert(i18n.msgInputCorrectDate);
                    return false;
                }

                var sDate = new Date(document.schedule.syear.value, document.schedule.smonth.value - 1, document.schedule.sday.value);
                var eDate = new Date(document.schedule.eyear.value, document.schedule.emonth.value - 1, document.schedule.eday.value);

                if (sDate > eDate) {
                    alert(i18n.msgDateOrder);
                    return false;
                }

                var isAlternate = document.schedule.available.value === "A";
                if ((!isAlternate && document.schedule.day_of_week.value == "") ||
                        (isAlternate && document.schedule.day_of_week.value == "" && document.schedule.day_of_weekB.value == "")) {
                    alert(i18n.msgSelectDay);
                    return false;
                }

                return true;
            }

        </script>
    </head>
    <body>
    <div class="container-fluid py-3">
    <form method="post" name="schedule" action="${pageContext.request.contextPath}/schedule/CreateDate"
          onSubmit="<%=bAlternate||bOrigAlt?"addDataStringB();":""%>addDataString();return(addDataString1())">

        <h4><fmt:message key="schedule.scheduletemplateapplying.msgMainLabel"/></h4>
        <div class="alert alert-info">
            <fmt:message key="schedule.scheduletemplateapplying.msgStepOne"/>
            <br>
            <fmt:message key="schedule.scheduletemplateapplying.msgStepTwo"/>
            <br>
            <fmt:message key="schedule.scheduletemplateapplying.msgStepThree"/>
            <br>
            <fmt:message key="schedule.scheduletemplateapplying.msgStepFour"/>
        </div>
        <div class="card card-body bg-body-tertiary">
            <div class="row">
            <div class="col-md-10">


                        <%

                            String syear = "", smonth = "", sday = "", eyear = "", emonth = "", eday = "";
                            String[] param2 = new String[7];
                            for (int i = 0; i < 7; i++) {
                                param2[i] = "";
                            }
                            String[][] param3 = new String[7][2];
                            String[][] param4 = new String[7][2];
                            for (int i = 0; i < 7; i++) {
                                for (int j = 0; j < 2; j++) {
                                    param3[i][j] = "";
                                    param4[i][j] = "";
                                }
                            }
                            if (selectedRule != null) {
                                syear = "" + MyDateFormat.getYearFromStandardDate(scheduleRscheduleBean.sdate);
                                smonth = "" + MyDateFormat.getMonthFromStandardDate(scheduleRscheduleBean.sdate);
                                sday = "" + MyDateFormat.getDayFromStandardDate(scheduleRscheduleBean.sdate);
                                eyear = "" + MyDateFormat.getYearFromStandardDate(scheduleRscheduleBean.edate);
                                emonth = "" + MyDateFormat.getMonthFromStandardDate(scheduleRscheduleBean.edate);
                                eday = "" + MyDateFormat.getDayFromStandardDate(scheduleRscheduleBean.edate);

                                String availhour = scheduleRscheduleBean.avail_hour;
                                //String availhourB = scheduleRscheduleBean.avail_hourB;

                                StringTokenizer st = new StringTokenizer(scheduleRscheduleBean.day_of_week.substring(0, scheduleRscheduleBean.day_of_week.indexOf("|") == -1 ? scheduleRscheduleBean.day_of_week.length() : scheduleRscheduleBean.day_of_week.indexOf("|")));
                                while (st.hasMoreTokens()) {
                                    int j = Integer.parseInt(st.nextToken()) - 1;
                                    int i = j == 7 ? 0 : j;
                                    param2[i] = "checked";
                                    if (SxmlMisc.getXmlContent(availhour, ("<" + weekdaytag[i] + ">"), "</" + weekdaytag[i] + ">") != null) {
                                        StringTokenizer sthour = new StringTokenizer(SxmlMisc.getXmlContent(availhour, ("<" + weekdaytag[i] + ">"), "</" + weekdaytag[i] + ">"), "^"); //not "-"
                                        j = 0;
                                        while (sthour.hasMoreTokens()) {
                                            param3[i][j] = sthour.nextToken();
                                            j++;
                                        }

                                        if (bMoreAddr) {
                                            if (SxmlMisc.getXmlContent(availhour, ("<A" + (i == 0 ? 7 : i) + ">"), "</A" + (i == 0 ? 7 : i) + ">") != null) {
                                                sthour = new StringTokenizer(SxmlMisc.getXmlContent(availhour, ("<A" + (i == 0 ? 7 : i) + ">"), "</A" + (i == 0 ? 7 : i) + ">"), "^");
                                                j = 0;
                                                while (sthour.hasMoreTokens()) {
                                                    param4[i][j] = sthour.nextToken();
                                                    j++;
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                        %>
                        <table style="width:99%">
                            <tr>
                                <td class="bg-success-subtle"><b><carlos:encode value='<%= StringUtils.noNull(request.getParameter("provider_name")) %>' context="html"/>
                                </b>
                                    <input type="hidden" name="provider_name"
                                           value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("provider_name")) %>' context="htmlAttribute"/>"></td>
                                <td class="bg-success-subtle text-end"><select
                                        name="select" onChange="selectrschedule(this)">
                                    <%

                                        List<RSchedule> rss = rScheduleDao.search_rschedule_future1(request.getParameter("provider_no"), ConversionUtils.fromDateString(lastYear));

                                        for (RSchedule rs : rss) {
                                    %>
                                    <option value="<%=ConversionUtils.toDateString(rs.getsDate())%>"
                                            <%=request.getParameter("sdate") != null ? (ConversionUtils.toDateString(rs.getsDate()).equals(request.getParameter("sdate")) ? "selected" : "") : (ConversionUtils.toDateString(rs.getsDate()).equals(scheduleRscheduleBean.sdate) ? "selected" : "")%><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>>
                                        <%=ConversionUtils.toDateString(rs.getsDate()) + " ~ " + ConversionUtils.toDateString(rs.geteDate())%>
                                    </option>
                                    <%
                                        }
                                    %>
                                </select> <input type="button" name="command" class="btn btn-secondary"
                                                 value="<carlos:encode value='<%= (String)pageContext.getAttribute("btnDelete") %>' context="htmlAttribute"/>"
                                                 onClick="onBtnDelete(document.forms['schedule'].elements['select'])">
                                </td>
                            </tr>
                            <tr>
                                <td style="color: red" colspan="2">
                                    <%
                                        if(request.getParameter("overlap") != null) {
                                    %>
                                    <fmt:message key="schedule.scheduletemplateapplying.msgScheduleConflict"/>
                                    <%
                                        } else {
                                            out.print("&nbsp;");
                                        }
                                    %>
                                </td>
                            </tr>
                            <tr>
                                <td class="bg-success-subtle" colspan="2"><fmt:message key="schedule.scheduletemplateapplying.msgDate"/> <fmt:message key="schedule.scheduletemplateapplying.msgFrom"/>:
                                    <input
                                            type="text" name="syear" maxlength="4" value="<%=syear%>"
                                            style="width: 40px;"> -
                                    <input type="text" name="smonth"
                                           maxlength="2" value="<%=smonth%>" style="width: 30px;"> -
                                    <input
                                            type="text" name="sday" maxlength="2" value="<%=sday%>"
                                            onChange="onChangeDates()" style="width: 30px;"> <fmt:message key="schedule.scheduletemplateapplying.msgDateFormat"/> &nbsp;
                                    &nbsp; <fmt:message key="schedule.scheduletemplateapplying.msgTo"/>:
                                    <input type="text" name="eyear" maxlength="4"
                                           value="<%=eyear%>" style="width: 40px;">
                                    <input type="hidden"
                                           name="origeyear" value="<%=eyear%>"> -
                                    <input type="text"
                                           name="emonth" size="2" maxlength="2" value="<%=emonth%>"
                                           style="width: 30px;">
                                    <input type="hidden" name="origemonth"
                                           value="<%=emonth%>"> -
                                    <input type="text" name="eday"
                                           maxlength="2" value="<%=eday%>" onChange="onChangeDatee()"
                                           style="width: 30px;">
                                    <input type="hidden" name="origeday"
                                           value="<%=eday%>"></td>
                            </tr>
                            <tr>
                                <td colspan="2">&nbsp;</td>
                            </tr>
                            <tr>
                                <td colspan="2"><fmt:message key="schedule.scheduletemplateapplying.msgAvaiableEvery"/> (<fmt:message key="schedule.scheduletemplateapplying.msgDayOfWeek"/>):
                                    <input
                                            type="checkbox" name="alternate" value="checked"
                                            onClick="onAlternate()" <%=bOrigAlt||bAlternate?"checked":""%>><fmt:message key="schedule.scheduletemplateapplying.msgAlternateWeekSetting"/></td>
                            </tr>
                            <tr>
                                <td style="text-align:center; white-space:nowrap" colspan="2">
                                    <table class="table table-sm talbe-bordered">
                                        <tr>
                                            <td style="width:70%">
                                                <script>
                                                    function tranbutton_click(myfield) {
                                                        var dow = document.schedule;
                                                        if (dow.mytemplate.selectedIndex > -1) {
                                                            myfield.value = dow.mytemplate.value;
                                                        }
                                                    }

                                                    function tranbutton1_click() {
                                                        tranbutton_click(document.schedule.sunfrom1);
                                                    }

                                                    function tranbutton2_click() {
                                                        tranbutton_click(document.schedule.monfrom1);
                                                    }

                                                    function tranbutton3_click() {
                                                        tranbutton_click(document.schedule.tuefrom1);
                                                    }

                                                    function tranbutton4_click() {
                                                        tranbutton_click(document.schedule.wedfrom1);
                                                    }

                                                    function tranbutton5_click() {
                                                        tranbutton_click(document.schedule.thufrom1);
                                                    }

                                                    function tranbutton6_click() {
                                                        tranbutton_click(document.schedule.frifrom1);
                                                    }

                                                    function tranbutton7_click() {
                                                        tranbutton_click(document.schedule.satfrom1);
                                                    }

                                                </script>
                                                <table class="table table-bordered">
                                                    <tr class="table-success">
                                                        <td>
                                                            <p><input type="checkbox"
                                                                      name="checksun" value="1"
                                                                      onClick="addDataString()"
                                                                    <%=param2[0]%>>
                                                                    <fmt:message key="schedule.scheduletemplateapplying.msgSunday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="sunfrom1" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[0][0])%>"
                                                                   readonly>
                                                            <input type="button" class="btn btn-secondary" name="sunto1" value="<<"
                                                                   onclick="javascript:tranbutton1_click();">
                                                            <%=bMoreAddr ? getSelectAddr("sunaddr1", addr, param4[0][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr>
                                                        <td><input type="checkbox"
                                                                   name="checkmon" value="2" onClick="addDataString()"
                                                                <%=param2[1]%>> <fmt:message key="schedule.scheduletemplateapplying.msgMonday"/></td>
                                                        <td><input type="text"
                                                                   name="monfrom1" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[1][0])%>"
                                                                   readonly>
                                                            <input type="button" class="btn btn-secondary" name="monto1" value="<<"
                                                                   onclick="javascript:tranbutton2_click();">
                                                            <%=bMoreAddr ? getSelectAddr("monaddr1", addr, param4[1][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr class="table-success">
                                                        <td><input type="checkbox"
                                                                   name="checktue" value="3" onClick="addDataString()"
                                                                <%=param2[2]%>> <fmt:message key="schedule.scheduletemplateapplying.msgTuesday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="tuefrom1" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[2][0])%>"
                                                                   readonly>
                                                            <input type="button" class="btn btn-secondary" name="tueto1" value="<<"
                                                                   onclick="javascript:tranbutton3_click();">
                                                            <%=bMoreAddr ? getSelectAddr("tueaddr1", addr, param4[2][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr>
                                                        <td><input type="checkbox"
                                                                   name="checkwed" value="4" onClick="addDataString()"
                                                                <%=param2[3]%>> <fmt:message key="schedule.scheduletemplateapplying.msgWednesday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="wedfrom1" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[3][0])%>"
                                                                   readonly>
                                                            <input type="button" class="btn btn-secondary" name="wedto1" value="<<"
                                                                   onclick="javascript:tranbutton4_click();">
                                                            <%=bMoreAddr ? getSelectAddr("wedaddr1", addr, param4[3][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr class="table-success">
                                                        <td><input type="checkbox"
                                                                   name="checkthu" value="5" onClick="addDataString()"
                                                                <%=param2[4]%>> <fmt:message key="schedule.scheduletemplateapplying.msgThursday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="thufrom1" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[4][0])%>"
                                                                   readonly>
                                                            <input type="button" class="btn btn-secondary" name="thuto1" value="<<"
                                                                   onclick="javascript:tranbutton5_click();">
                                                            <%=bMoreAddr ? getSelectAddr("thuaddr1", addr, param4[4][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr>
                                                        <td><input type="checkbox"
                                                                   name="checkfri" value="6" onClick="addDataString()"
                                                                <%=param2[5]%>> <fmt:message key="schedule.scheduletemplateapplying.msgFriday"/></td>
                                                        <td><input type="text"
                                                                   name="frifrom1" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[5][0])%>"
                                                                   readonly>
                                                            <input type="button" class="btn btn-secondary" name="frito1" value="<<"
                                                                   onclick="javascript:tranbutton6_click();">
                                                            <%=bMoreAddr ? getSelectAddr("friaddr1", addr, param4[5][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr class="table-success">
                                                        <td><input type="checkbox"
                                                                   name="checksat" value="7" onClick="addDataString()"
                                                                <%=param2[6]%>> <fmt:message key="schedule.scheduletemplateapplying.msgSaturday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="satfrom1" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[6][0])%>"
                                                                   readonly>
                                                            <input type="button" class="btn btn-secondary" name="satto1" value="<<"
                                                                   onclick="javascript:tranbutton7_click();">
                                                            <%=bMoreAddr ? getSelectAddr("sataddr1", addr, param4[6][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <%
                                                        if (bOrigAlt && request.getParameter("bFirstDisp") == null || bAlternate && request.getParameter("bFirstDisp") != null) {
                                                            String availhour = scheduleRscheduleBean.avail_hourB;
                                                            //String availhourB = scheduleRscheduleBean.avail_hourB;

                                                            String stToken = "";
                                                            if (scheduleRscheduleBean.day_of_week.indexOf("|") != -1)
                                                                stToken = scheduleRscheduleBean.day_of_week.substring(scheduleRscheduleBean.day_of_week.indexOf("|") + 1);
//scheduleRscheduleBean.day_of_week.indexOf("|")==-1?scheduleRscheduleBean.day_of_week.length():()
                                                            for (int i = 0; i < 7; i++) {
                                                                param2[i] = "";
                                                            }
                                                            for (int i = 0; i < 7; i++) {
                                                                for (int j = 0; j < 2; j++) {
                                                                    param3[i][j] = "";
                                                                    param4[i][j] = "";
                                                                }
                                                            }

                                                            StringTokenizer st = new StringTokenizer(stToken);
                                                            while (st.hasMoreTokens()) {
                                                                int j = Integer.parseInt(st.nextToken()) - 1;
                                                                int i = j == 7 ? 0 : j;
                                                                param2[i] = "checked";
                                                                if (SxmlMisc.getXmlContent(availhour, ("<" + weekdaytag[i] + ">"), "</" + weekdaytag[i] + ">") != null) {
                                                                    StringTokenizer sthour = new StringTokenizer(SxmlMisc.getXmlContent(availhour, ("<" + weekdaytag[i] + ">"), "</" + weekdaytag[i] + ">"), "^");
                                                                    j = 0;
                                                                    while (sthour.hasMoreTokens()) {
                                                                        param3[i][j] = sthour.nextToken();
                                                                        j++;
                                                                    }

                                                                    if (bMoreAddr) {
                                                                        sthour = new StringTokenizer(SxmlMisc.getXmlContent(availhour, ("<A" + (i == 0 ? 7 : i) + ">"), "</A" + (i == 0 ? 7 : i) + ">"), "^");
                                                                        j = 0;
                                                                        while (sthour.hasMoreTokens()) {
                                                                            param4[i][j] = sthour.nextToken();
                                                                            j++;
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                            //}
                                                    %>
                                                    <script>
                                                        function tranbuttonb1_click() {
                                                            tranbutton_click(document.schedule.sunfrom2);
                                                        }

                                                        function tranbuttonb2_click() {
                                                            tranbutton_click(document.schedule.monfrom2);
                                                        }

                                                        function tranbuttonb3_click() {
                                                            tranbutton_click(document.schedule.tuefrom2);
                                                        }

                                                        function tranbuttonb4_click() {
                                                            tranbutton_click(document.schedule.wedfrom2);
                                                        }

                                                        function tranbuttonb5_click() {
                                                            tranbutton_click(document.schedule.thufrom2);
                                                        }

                                                        function tranbuttonb6_click() {
                                                            tranbutton_click(document.schedule.frifrom2);
                                                        }

                                                        function tranbuttonb7_click() {
                                                            tranbutton_click(document.schedule.satfrom2);
                                                        }

                                                    </script>
                                                    <tr class="table-info">
                                                        <td>
                                                            <p><input type="checkbox"
                                                                      name="checksun2" value="1"
                                                                      onClick="addDataString()"
                                                                    <%=param2[0]%>>
                                                                    <fmt:message key="schedule.scheduletemplateapplying.msgSunday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="sunfrom2" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[0][0])%>">
                                                            <input
                                                                    type="button" name="sunto2" value="<<"
                                                                    onclick="javascript:tranbuttonb1_click();">
                                                            <%=bMoreAddr ? getSelectAddr("sunaddr2", addr, param4[0][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr>
                                                        <td><input type="checkbox"
                                                                   name="checkmon2" value="2" onClick="addDataString()"
                                                                <%=param2[1]%>> <fmt:message key="schedule.scheduletemplateapplying.msgMonday"/></td>
                                                        <td><input type="text"
                                                                   name="monfrom2" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[1][0])%>">
                                                            <input
                                                                    type="button" name="monto2" value="<<"
                                                                    onclick="javascript:tranbuttonb2_click();">
                                                            <%=bMoreAddr ? getSelectAddr("monaddr2", addr, param4[1][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr class="table-info">
                                                        <td><input type="checkbox"
                                                                   name="checktue2" value="3" onClick="addDataString()"
                                                                <%=param2[2]%>> <fmt:message key="schedule.scheduletemplateapplying.msgTuesday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="tuefrom2" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[2][0])%>">
                                                            <input
                                                                    type="button" name="tueto2" value="<<"
                                                                    onclick="javascript:tranbuttonb3_click();">
                                                            <%=bMoreAddr ? getSelectAddr("tueaddr2", addr, param4[2][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr>
                                                        <td><input type="checkbox"
                                                                   name="checkwed2" value="4" onClick="addDataString()"
                                                                <%=param2[3]%>> <fmt:message key="schedule.scheduletemplateapplying.msgWednesday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="wedfrom2" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[3][0])%>">
                                                            <input
                                                                    type="button" name="wedto2" value="<<"
                                                                    onclick="javascript:tranbuttonb4_click();">
                                                            <%=bMoreAddr ? getSelectAddr("wedaddr2", addr, param4[3][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr class="table-info">
                                                        <td><input type="checkbox"
                                                                   name="checkthu2" value="5" onClick="addDataString()"
                                                                <%=param2[4]%>> <fmt:message key="schedule.scheduletemplateapplying.msgThursday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="thufrom2" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[4][0])%>">
                                                            <input
                                                                    type="button" name="thuto2" value="<<"
                                                                    onclick="javascript:tranbuttonb5_click();">
                                                            <%=bMoreAddr ? getSelectAddr("thuaddr2", addr, param4[4][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr>
                                                        <td><input type="checkbox"
                                                                   name="checkfri2" value="6" onClick="addDataString()"
                                                                <%=param2[5]%>> <fmt:message key="schedule.scheduletemplateapplying.msgFriday"/></td>
                                                        <td><input type="text"
                                                                   name="frifrom2" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[5][0])%>">
                                                            <input
                                                                    type="button" name="frito2" value="<<"
                                                                    onclick="javascript:tranbuttonb6_click();">
                                                            <%=bMoreAddr ? getSelectAddr("friaddr2", addr, param4[5][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <tr class="table-info">
                                                        <td><input type="checkbox"
                                                                   name="checksat2" value="7" onClick="addDataString()"
                                                                <%=param2[6]%>> <fmt:message key="schedule.scheduletemplateapplying.msgSaturday"/>
                                                        </td>
                                                        <td><input type="text"
                                                                   name="satfrom2" size="20" value="<%=SafeEncode.forHtmlAttribute(param3[6][0])%>">
                                                            <input
                                                                    type="button" name="satto2" value="<<"
                                                                    onclick="javascript:tranbuttonb7_click();">
                                                            <%=bMoreAddr ? getSelectAddr("sataddr2", addr, param4[6][0], bgColors, excludedSites, bMultisites) : ""  %>
                                                        </td>
                                                    </tr>
                                                    <% }
                                                    %>

                                                </table>

                                            </td>
                                            <td><select style="width:100%;height:100%"
                                                        size=<%=bOrigAlt||bAlternate?22:11%>
                                                                onclick="displayTemplate(this)" name="mytemplate">
                                                <%

                                                    for (ScheduleTemplate st : scheduleTemplateDao.findByProviderNo("Public")) {

                                                %>
                                                <option value="<carlos:encode value='<%= st.getId().getName() %>' context="htmlAttribute"/>"><%=SafeEncode.forHtml(st.getId().getName()) + " |" + SafeEncode.forHtml(st.getSummary())%>
                                                </option>
                                                <%
                                                    }

                                                    for (ScheduleTemplate st : scheduleTemplateDao.findByProviderNo(request.getParameter("provider_no"))) {

                                                %>
                                                <option value="<carlos:encode value='<%= st.getId().getName() %>' context="htmlAttribute"/>"><%=SafeEncode.forHtml(st.getId().getName()) + " |" + SafeEncode.forHtml(st.getSummary())%>
                                                </option>
                                                <% } %>
                                            </select></td>


                                        </tr>
                                    </table>

                                    <input type="hidden" name="day_of_week" value="">
                                    <input type="hidden" name="avail_hour" value="">
                                    <input type="hidden" name="day_of_weekB" value="">
                                    <input type="hidden" name="avail_hourB" value="">

                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">&nbsp;</td>
                            </tr>
                            <tr>
                                <td colspan="2">&nbsp;</td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <div class="text-end">
                                        <input type="hidden" name="templateSelection" value="<carlos:encode value='<%= templateSelection %>' context="htmlAttribute"/>">
                                        <input type="hidden" name="provider_no" value="<carlos:encode value='<%= StringUtils.noNull(request.getParameter("provider_no")) %>' context="htmlAttribute"/>">
                                        <input type="hidden" name="available" value="<%=bAlternate||bOrigAlt?"A":"1"%>">
                                        <input type="submit" class="btn btn-primary" value="<carlos:encode value='<%= (String)pageContext.getAttribute("btnNext") %>' context="htmlAttribute"/>">
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </div>
            </div><!-- col-md-10 -->
            <div class="col-md-2">
                <div id="template" aria-live="polite"></div>
            </div><!-- col-md-2 -->
            </div><!-- row -->
        </div><!-- card -->
    </form>
    </div><!-- container-fluid -->
    <%
        } //end if
    %>
    </body>
    <%! String getSelectAddr(String s, String[] site, String sel, String[] bgColors, List<String> excludedSites, boolean bMultisites) {

        boolean isExcludedSiteSelected = false;
        if (bMultisites && excludedSites.contains(sel))
            isExcludedSiteSelected = true; //"; text-decoration:line-through;";

        String ret = "<select name='" + s + "' " + (isExcludedSiteSelected ? " disabled style='text-decoration:line-through;'  " : "")
                + " onchange='this.style.backgroundColor=this.options[this.selectedIndex].style.backgroundColor'>";
        int ind = 0;
        boolean isSiteSel = false;

        for (int i = 0; i < site.length; i++) {
            String t = site[i].equals(sel) ? " selected" : "";
            if (site[i].equals(sel)) {
                ind = i;
                isSiteSel = true;
            }
            if (i == site.length - 1 && isSiteSel == false) {
                //if None of the site has been selected, default select to the last one "None"
                ind = i;
                t = " selected";
            }

            if ((isExcludedSiteSelected) || (!excludedSites.contains(site[i]))) {
                ret += "<option value='" + SafeEncode.forHtmlAttribute(site[i]) + "'" + t + (bMultisites ? " style='background-color:" + SafeEncode.forCssString(bgColors[i]) + "'" : "") + ">" + SafeEncode.forHtml(site[i]) + "</option>";
            }
        }
        ret += "</select>";
        if (bMultisites)
            ret += "<script>document.schedule." + s + ".style.backgroundColor='" + SafeEncode.forJavaScript(SafeEncode.forCssString(bgColors[ind])) + "';</script>";
        if (isExcludedSiteSelected) {
            // For week-B addr inputs (e.g. "sunaddr2"), the checkbox name is "checksun2"; for week-A it's "checksun".
            // Uncheck before disabling so serializers don't pick up the checked+disabled state.
            String checkboxName = "check" + s.substring(0, 3) + (s.endsWith("2") ? "2" : "");
            ret += "<script>document.schedule." + checkboxName + ".checked=false;"
                    + "document.schedule." + checkboxName + ".disabled=true;</script>";
        }
        return ret;
    }
    %>
    <%! String getJSstr(String s, String obj) {
        String ret = "";
        ret += "str1 +=" + "\"<" + s + ">\"" + "+" + "document.schedule." + obj
                + "[" + "document.schedule." + obj + ".selectedIndex" + "].text" + "+" + "\"</" + s + ">\";";
        return ret;
    }
    %>
</html>
