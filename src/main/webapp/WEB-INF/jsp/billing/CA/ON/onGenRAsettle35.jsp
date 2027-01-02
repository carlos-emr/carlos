<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Supports onGenRAsettle35 in the Ontario billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/onGenRAsettle.js" defer="defer"/>
    <title>Billing Reconciliation</title>
</head>
<body>
<%-- Opened as a popup (the legacy admin menu), refresh the opener and close.
     Opened in the Administration panel's frame or a tab there is no opener,
     the unguarded self.opener.refresh() threw and left a blank page after a
     settle that had already succeeded (issue #4130); return to the RA list,
     which now shows the remittance's new status. --%>
<div data-start="billing.raSettle" data-ra-list="${pageContext.request.contextPath}/billing/CA/ON/ViewGenRA"></div>
</body>
</html>
