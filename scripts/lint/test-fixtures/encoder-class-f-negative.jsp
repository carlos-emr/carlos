<%--
  Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
  NEGATIVE fixture for Class F (FormPropertyEncoder / SafeEncode / carlos:encode in clinical form JSP).
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<input type="text" name="patientName" value="<%= FormPropertyEncoder.propAttr(props, "patientName") %>"/>
<textarea name="comments"><%= FormPropertyEncoder.propHtml(props, "comments") %></textarea>
<script>var dob = "<%= FormPropertyEncoder.propJs(props, "dateOfBirth") %>";</script>
<input type="hidden" name="legacy" value="<carlos:encode value='<%= props.getProperty("legacy", "") %>' context="htmlAttribute"/>"/>
<input type="hidden" name="reordered" value="<carlos:encode context="htmlAttribute" value='<%= props.getProperty("reordered", "") %>'/>"/>
<%-- The state of a tick and a choice between two literals hold no text of the record. --%>
<input type="checkbox" name="smoker" onclick="if (this.value > 0) mark('smoker');" <%= props.getProperty("smoker", "") %>/>
<INPUT <%= props.getProperty("diet", "") %>
       TYPE='radio' name="diet" title="<%= FormPropertyEncoder.propAttr(props, "dietNote") %>">
<option value="2" <%= props.getProperty("visits", "").equals("2") ? "selected=\"selected\"" : "" %>>2</option>
