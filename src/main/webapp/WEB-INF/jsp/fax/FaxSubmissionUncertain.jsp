<%-- Copyright (c) 2026 CARLOS Contributors. GPL version 3 or later. --%>
<%--
    Purpose: explain an unconfirmed fax queue transaction without enabling a duplicate send.
    Features: localized warning, accessible alert, no retry form or automatic navigation.
    Parameters: none; text is fixed and localized, not derived from request data.
    @since 2026-09-12
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.toLanguageTag())}">
<head>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <title><fmt:message key="consultation.fax.uncertain.title"/></title>
</head>
<body>
<main class="container py-4">
    <div id="fax-queue-uncertain" class="alert alert-warning" role="alert">
        <h1 class="h4"><fmt:message key="consultation.fax.uncertain.title"/></h1>
        <p><fmt:message key="fax.queue.uncertain.message"/></p>
    </div>
    <%-- Deliberately no fax form, retry control or automatic navigation. --%>
</main>
</body>
</html>
