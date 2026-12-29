<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
  Forwards encounter navigation to the case-management chart with URI-encoded parameters.
  Preserves the patient, provider, appointment and message context across the redirect.
  Parameters: demographicNo, providerNo, reason, msgId, reasonCode, appointmentNo,
              appointmentDate, start_time, apptProvider, providerview, chartspaceNotes
              (ChartSpace's notes-only frame, passed on unchanged), noteId (the note the chart
              opens on, passed on with openingNote=true).
  @since 2026-07-07
--%>



<%@ include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<%@ page import="java.net.URLEncoder" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="java.nio.charset.StandardCharsets" %>

<%
    // An acknowledged Rx paste names its committed revision. Retain the hint across
    // this redirect so the editor authorizes that note instead of restoring a sibling draft.
    // The address keeps it for as long as the chart is open: openingNote lets a reload open the
    // note's newest version, or the provider's draft of it, once the named one has been replaced.
    String selectedNote = request.getParameter("noteId");
    String redirectURL = request.getContextPath() +
        "/CaseManagementEntry?method=setUpMainEncounter&from=casemgmt&chain=list" +
        (io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) == null ? "" : "&chartContext=" + SafeEncode.forUriComponent(io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request))) +
        (selectedNote != null && selectedNote.matches("[1-9][0-9]{0,9}")
            ? "&noteId=" + SafeEncode.forUriComponent(selectedNote) + "&openingNote=true" : "") +
        "&demographicNo=" + (request.getParameter("demographicNo") != null ? URLEncoder.encode(request.getParameter("demographicNo"), StandardCharsets.UTF_8) : "") +
        "&providerNo=" + (request.getParameter("providerNo") != null ? URLEncoder.encode(request.getParameter("providerNo"), StandardCharsets.UTF_8) : "") +
        "&reason=" + (request.getParameter("reason") != null ? URLEncoder.encode(request.getParameter("reason"), StandardCharsets.UTF_8) : "") +
        (request.getParameter("msgId") != null && !request.getParameter("msgId").isEmpty() ? "&msgId=" + SafeEncode.forUriComponent(request.getParameter("msgId")) : "") +
        "&reasonCode=" + (request.getParameter("reasonCode") != null ? URLEncoder.encode(request.getParameter("reasonCode"), StandardCharsets.UTF_8) : "") +
        "&appointmentNo=" + (request.getParameter("appointmentNo") != null ? URLEncoder.encode(request.getParameter("appointmentNo"), StandardCharsets.UTF_8) : "") +
        "&appointmentDate=" + (request.getParameter("appointmentDate") != null ? URLEncoder.encode(request.getParameter("appointmentDate"), StandardCharsets.UTF_8) : "") +
        "&start_time=" + (request.getParameter("start_time") != null ? URLEncoder.encode(request.getParameter("start_time"), StandardCharsets.UTF_8) : "") +
        "&apptProvider=" + (request.getParameter("apptProvider") != null ? URLEncoder.encode(request.getParameter("apptProvider"), StandardCharsets.UTF_8) : "") +
        "&providerview=" + (request.getParameter("providerview") != null ? URLEncoder.encode(request.getParameter("providerview"), StandardCharsets.UTF_8) : "") +
        // ChartSpace's notes frame (#4349): the chart layout renders its notes and editor only.
        (io.github.carlos_emr.carlos.chartspace.ChartViewRoute.notesOnlyRequested(request) ? "&chartspaceNotes=true" : "");
    response.sendRedirect(redirectURL);
%>
