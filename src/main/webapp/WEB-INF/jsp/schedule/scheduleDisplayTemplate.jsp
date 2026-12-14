<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

<%@page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderPreference" %>
<%@ page import="java.util.*" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ScheduleTemplate" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    ScheduleTemplateDao scheduleTemplateDao = SpringUtils.getBean(ScheduleTemplateDao.class);
    ScheduleTemplateCodeDao scheduleTemplateCodeDao = SpringUtils.getBean(ScheduleTemplateCodeDao.class);
%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">

<jsp:useBean id="templateBean" class="io.github.carlos_emr.ScheduleTemplateBean"
             scope="page"/>
<jsp:useBean id="dateTimeCodeBean" class="java.util.Hashtable"
             scope="page"/>

<%
    ProviderPreference providerPreference = (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
    int startHour = providerPreference.getStartHour();
    int endHour = providerPreference.getEndHour();

    String provider = request.getParameter("providerid");

    List<ScheduleTemplate> sts = scheduleTemplateDao.findByProviderNoAndName(provider, request.getParameter("name"));


    String bgcolordef = "#486ebd";

    if (sts.isEmpty()) {
        sts = scheduleTemplateDao.findByProviderNoAndName("Public", request.getParameter("name"));
    }
    if (sts.isEmpty()) {
        response.sendError(404);
        return;
    }
    String hourCode = sts.get(0).getTimecode();
    if (hourCode == null || hourCode.isEmpty() || 1440 % hourCode.length() != 0) {
        response.sendError(422);
        return;
    }
    // Each character encodes one slot, starting at midnight.
    int depth = 1440 / hourCode.length();

    List<ScheduleTemplateCode> stcs = scheduleTemplateCodeDao.findAll();
    Collections.sort(stcs, ScheduleTemplateCode.CodeComparator);


    for (ScheduleTemplateCode stc : stcs) {
        dateTimeCodeBean.put("description" + stc.getCode(), stc.getDescription());
        dateTimeCodeBean.put("duration" + stc.getCode(), stc.getDuration());
        dateTimeCodeBean.put("color" + stc.getCode(), (stc.getColor() == null || stc.getColor().equals("")) ? bgcolordef : stc.getColor());
        dateTimeCodeBean.put("confirm" + stc.getCode(), stc.getConfirm());
    }


%>

<table border="1" bgcolor="#486ebd" width="100%">
        <%
            int hourCursor, minuteCursor;
            boolean bColorHour;
            int firstMinute = Math.max(0, startHour) * 60;
            int lastMinute = (Math.min(23, endHour) + 1) * 60;
            for (int slot = (firstMinute + depth - 1) / depth; slot * depth < lastMinute; slot++) {
                hourCursor = slot * depth / 60;
                minuteCursor = slot * depth % 60;
                String hourmin = hourCode.substring(slot, slot + 1);
                bColorHour = minuteCursor == 0;
         %>
    <tr>
        <td style="color: white; font-size: xx-small" align="RIGHT"
            bgcolor="<%=bColorHour?"#3EA4E1":"#00A488"%>" width="5%" NOWRAP><b>
            <%=(hourCursor < 10 ? "0" : "") + hourCursor + ":"%><%=(minuteCursor < 10 ? "0" : "") + minuteCursor%>&nbsp;</a></b>
        </td>
        </td>
        <td style="font-size: xx-small" width='1%'
            <%=dateTimeCodeBean.get("color"+hourmin)!=null?("bgcolor=\""+SafeEncode.forHtmlAttribute((String)dateTimeCodeBean.get("color"+hourmin))+"\"" ):""%>
            title='<carlos:encode value='<%= dateTimeCodeBean.get("description"+hourmin) != null ? (String)dateTimeCodeBean.get("description"+hourmin) : "" %>' context="htmlAttribute"/>'><font
                color='<%=(dateTimeCodeBean.get("color"+hourmin)!=null && !dateTimeCodeBean.get("color"+hourmin).equals(bgcolordef) )?"black":"white" %>'><carlos:encode value='<%= hourmin %>' context="html"/>
        </font>
    </tr>
        <%  }%>
    </body>
    </html>
