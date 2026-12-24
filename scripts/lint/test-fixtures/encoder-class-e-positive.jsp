<%--
  Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
  POSITIVE fixture for Class E (forJavaScript in double-quoted HTML event attribute).
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<a href="javascript:void(0)" onclick="removeItem('${carlos:forJavaScript(item.id)}')">Delete</a>
<a href="javascript:void(0)" onclick="editItem('<carlos:encode value="${item.code}" context="javaScript"/>')">Edit</a>
<a href="javascript:void(0)" onClick='openItem("${carlos:forJavaScript(item.name)}")'>Open</a>
