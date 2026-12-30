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

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscarprevention.addpreventiondata.completed" var="completed"/>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>close</title>
    <script LANGUAGE="JavaScript">
        function closeWin() {
            // A prevention can also be edited in a standalone tab, or its
            // parent window may have been closed before the save completed.
            if (!self.opener || self.opener.closed) return;
            // Only a flowsheet that opened this form has registered its window with
            // the chart. Deliver the committed result before refreshing that sheet.
            if (self.document.body.dataset.patient) {
                try {
                    var chart = self.opener.opener;
                    if (chart && !chart.closed && typeof chart.completeFlowsheetPrevention === 'function') {
                        chart.completeFlowsheetPrevention(self, self.document.body.dataset);
                    }
                } catch (ignored) {
                    // The chart may have navigated away while this prevention was being saved.
                }
            }
            if (typeof self.opener.refreshInfo === 'function') {
                self.opener.refreshInfo();
                self.setTimeout(closeThisWindow, 5000);
            } else if (self.opener.reloadWindows && self.opener.reloadWindows[self.name]) {
                // Opened from a tracked eChart Preventions row or heading. Reloading the
                // eChart would discard an unsaved encounter note; its reloadWindows poller notices
                // this popup closing and refreshes only the Preventions box.
                self.close();
            } else {
                self.opener.location.reload();
                self.close();
            }
        }

        function closeThisWindow() {
            self.close();
        }
    </script>

</head>
<body onload="closeWin();"
      data-patient="${carlos:forHtmlAttribute(requestScope.completedPrevention.patient)}"
      data-provider="${carlos:forHtmlAttribute(requestScope.completedPrevention.provider)}"
      data-type="${carlos:forHtmlAttribute(requestScope.completedPrevention.type)}"
      data-date="${carlos:forHtmlAttribute(requestScope.completedPrevention.date)}"
      data-completed="${carlos:forHtmlAttribute(completed)}">
Click to
<a href="javascript: function myFunction() {return false; }"
   onclick="window.close();">Close</a>
window
</body>
</html>
