<%-- Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. --%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.pageUtil.DemographicPhonePostback" %>
<%@ page import="org.owasp.csrfguard.CsrfGuard" %>
<%@ page import="java.util.Map" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<c:choose>
    <c:when test="${patientPhoneEdit}"><c:import url="/WEB-INF/jsp/demographic/edit.jsp" var="renderedEditor"/></c:when>
    <c:otherwise><c:import url="/WEB-INF/jsp/demographic/add.jsp" var="renderedEditor"/></c:otherwise>
</c:choose>
<%
    // The normal authorized editor has rendered its own markup and current CSRF token. The
    // postback only fills its controls, using HTML attribute or text escaping at each sink.
    String formId = Boolean.TRUE.equals(request.getAttribute("patientPhoneEdit")) ? "updatedelete" : "adddemographic";
    out.write(DemographicPhonePostback.restore((String) pageContext.getAttribute("renderedEditor"),
            request, formId, CsrfGuard.getInstance().getTokenName(),
            (Map<String, String>) request.getAttribute("phoneMessagesByInput")));
%>
