<%--
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
--%>
<%--
    billingDeleteNoAppt.jsp (view) - BC billing deletion result (no appointment).
    Displays success and closes the popup with BroadcastChannel refresh.
    Rendered by BillingDeleteNoApptController (BC).
    @since 2026
--%>
<%@ page contentType="text/html;charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
</head>
<body>
<center>
    <table border="0" cellspacing="0" cellpadding="0" width="90%">
        <tr bgcolor="#486ebd">
            <th align="CENTER"><font face="Helvetica" color="#FFFFFF">DELETE A BILLING RECORD</font></th>
        </tr>
    </table>
    <p>
    <h1>Successful deletion of a billing record.</h1>

    <script type="text/javascript">
        self.close();
        try {
            if (self.opener && self.opener.refresh) {
                self.opener.refresh();
            } else {
                new BroadcastChannel('carlos_schedule_refresh').postMessage('refresh');
            }
        } catch(e) {
            new BroadcastChannel('carlos_schedule_refresh').postMessage('refresh');
        }
    </script>
    <p></p>
    <hr width="90%">
    <input type="button" value="Close this window" onClick="window.close()">
</center>
</body>
</html>
