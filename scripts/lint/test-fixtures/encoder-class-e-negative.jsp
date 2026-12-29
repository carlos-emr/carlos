<%--
  Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
  NEGATIVE fixture for Class E (forJavaScriptAttribute in double-quoted HTML event attribute).
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<a href="javascript:void(0)" onclick="removeItem('${carlos:forJavaScriptAttribute(item.id)}')">Delete</a>
<a href="javascript:void(0)" onClick='openItem("${carlos:forJavaScriptAttribute(item.name)}")'>Open</a>
<script>var id = '${carlos:forJavaScriptBlock(item.id)}'; const ongoingConcernsPosition = '${carlos:forJavaScript(pos)}';</script>
