<%--

    Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
    
    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada
    

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<!DOCTYPE html>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages the script shows in alert() boxes. Each is captured here (var= writes nothing)
     and encoded for the JavaScript string it is used in, never written raw into one: a
     translation may contain a quote, as French often does, which ended the string and
     stopped the whole script from parsing, so every check on the page was silently skipped
     in that language. --%>
<fmt:message key="admin.securityrecord.formPassword" var="passwordLabel"/>
<fmt:message key="admin.securityrecord.msgIsRequired" var="isRequiredMessage"/>
<fmt:message key="provider.providerchangepassword.errorConfirmPasswordMismatch" var="passwordNotConfirmedMessage"/>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
    <title>Update MCEDT Password</title>
    <link href="mailbox/css/mcedt.css" rel="stylesheet" type="text/css">
    <script type="text/javascript">
        function goHome() {
            window.location.href = '${carlos:forJavaScript(pageContext.request.contextPath)}/mcedt/kaimcedt';
        }

        function isConfirmed() {
            var password = document.getElementById('password').value;
            if (password === '') {
                alert('${carlos:forJavaScript(passwordLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                return false;
            }
            if (password !== document.getElementById('conPassword').value) {
                alert('${carlos:forJavaScript(passwordNotConfirmedMessage)}');
                return false;
            }
            return true;
        }
        <c:if test="${passwordChanged}">
        window.addEventListener('load', function () {
            alert('EDT Password has been changed successfully.');
            goHome();
        });
        </c:if>
    </script>
</head>
<body>
<div class="greyBox">
    <div class="center">
        <div class="row" style="text-align: center;">
            <h1>Update MCEDT Password</h1>
        </div>

        <div class="center" style="width:45%">
            <jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
            <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/kaichpassChangePassword" method="post"
                  onsubmit="return isConfirmed();">
                <table class="password" role="presentation">
                    <tr>
                        <td><label class="inline" for="userName">User Name:</label></td>
                        <td><input type="text" class="readonly" id="userName" value="${carlos:forHtmlAttribute(userName)}" readonly></td>
                    </tr>
                    <tr>
                        <td><label class="inline" for="password">New Password:</label></td>
                        <td><input name="password" type="password" id="password"></td>
                    </tr>
                    <tr>
                        <td><label class="inline" for="conPassword">Confirm Password:</label></td>
                        <td><input name="conPassword" type="password" id="conPassword"></td>
                    </tr>
                    <tr>
                        <td colspan=2>
                            <button type="submit" class="noBorder greenBox flatLink font12 rightMargin5">
                                Update Password
                            </button>
                            <button type="button" class="noBorder blackBox flatLink font12" onclick="goHome();">
                                Cancel
                            </button>
                        </td>
                    </tr>
                </table>
            </form>
        </div>
    </div>
</div>
</body>
</html>
