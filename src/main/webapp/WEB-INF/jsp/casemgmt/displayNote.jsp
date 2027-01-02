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

<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.casemgmt.common.NoteMarkdown" %>
<%
    String rawNote = (String) request.getAttribute("noteStr");
    if (rawNote == null) {
        ScreenInput.badRequest(response, out, "Open a note from the chart.");
        return;
    }
    String noteStr = SafeEncode.forHtmlContent(rawNote);
    boolean raw = Boolean.TRUE.equals(request.getAttribute("raw"));
    // Set by CaseManagementView2Action.viewNote: an encounter note, with formatting on for this
    // provider (OSCAR 19's opt-in, encounter.render_markdown and the provider's own setting).
    boolean formattedNote = Boolean.TRUE.equals(request.getAttribute("formattedNote"));
    String shown;
    if (raw) {
        shown = noteStr;
    } else if (formattedNote) {
        // Formatted (NoteMarkdown, #4349), with the stored text kept for the editor; both escaped.
        shown = "<div class=\"note-md\">" + NoteMarkdown.toHtml(rawNote) + "</div><template class=\"note-src\">"
                + noteStr + "</template>";
    } else {
        shown = noteStr.replaceAll("\n", "<br>");
    }
%>
<%=shown%>
