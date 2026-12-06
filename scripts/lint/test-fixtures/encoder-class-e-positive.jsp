<%--
  Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later.
  POSITIVE fixture for Class E (forJavaScript in double-quoted HTML event attribute).
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<a href="javascript:void(0)" onclick="removeItem('${carlos:forJavaScript(item.id)}')">Delete</a>
