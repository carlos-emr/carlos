<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">


<%@ page session="false" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
</head>
<body>
<c:set var="parentAjaxId" value="${not empty param.parentAjaxId ? param.parentAjaxId : parentAjaxId}" />
<center>Closing Window, Please Wait....</center>
<script type="text/javascript" language="javascript">
    // Let shared scripts finish loading before the save response closes this window.
    document.addEventListener('DOMContentLoaded', function () {
        const parentAjaxId = "<carlos:encode value='${parentAjaxId}' context="javaScriptBlock"/>";
        if (window.opener && !window.opener.closed) {
            if (parentAjaxId !== "") {
                window.opener.reloadNav(parentAjaxId);
            } else {
                window.opener.location.reload();
            }
            window.opener.focus();
        }
        window.close();
    }, {once: true});
</script>
Click
<a href="javascript:window.close();">here</a>
to close this window.
</body>
</html>