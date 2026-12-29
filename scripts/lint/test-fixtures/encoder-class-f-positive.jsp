<%--
  Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
  POSITIVE fixture for Class F (raw props.getProperty in clinical form JSP). Seven outputs are raw.
--%>
<input type="text" name="patientName" value="<%= props.getProperty("patientName", "") %>"/>
<input type="text" name="bare" <%= props.getProperty("bare", "") %>/>
<input type="checkbox" name="tick" value="<%= props.getProperty("tick", "") %>"/>
<textarea name="note"><%= props.getProperty("note", "") %></textarea>
<%= props.getProperty("visits", "").equals("2") ? props.getProperty("reason", "") : "" %>
<%-- This box is not closed: the browser reads the tick below as a part of it. --%>
<input type="text" name="visitDate" value="2026-01-01"
<input type="checkbox" name="swallowed" <%= props.getProperty("swallowed", "") %>/>
<%= props.getProperty("plan", "") + (first ? "a" : "b") %>
