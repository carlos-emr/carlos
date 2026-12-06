<%--
  Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
  NEGATIVE fixture for Class E (forJavaScriptAttribute in double-quoted HTML event attribute).
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<a href="javascript:void(0)" onclick="removeItem('${carlos:forJavaScriptAttribute(item.id)}')">Delete</a>
<script>var id = '${carlos:forJavaScriptBlock(item.id)}';</script>
