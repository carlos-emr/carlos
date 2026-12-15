<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

--%>
<%--
    myCarlos clinic key

    Shows the clinic's myCarlos signing key (the PDF-signing keystore's key), the clinic's public key
    inventory and whether the portal has it. Phones cannot link until the clinic has an inventory.
    When there is none, an administrator with _admin write can add the current signing key as the
    first key. Adding a further key, which the old key must vouch for, is not offered here.

    Rendered by PortalMyCarlosClinicKey2Action (GET /admin/mycarlosClinicKey, _admin read). The add
    form posts method=addFirstKey with the generation shown, and the action redirects back with
    ?result=<outcome>, so a reload never posts twice.

    Request attributes: clinicKey (PortalMyCarlosClinicKeyAdminService.View), clinicKeyResult
    (an outcome name, optional).

    @since 2026-12-09
--%>
<!DOCTYPE HTML>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    // Tag attributes read the role string as EL, so this page adds no raw expression output
    // to the raw-scriptlet baseline (JspOutputEncodingPolicyUnitTest).
    pageContext.setAttribute("roleName", session.getAttribute("userrole") + "," + session.getAttribute("user"));
    boolean authed = true;
%>
<security:oscarSec roleName="${roleName}" objectName="_admin" rights="r" reverse="true">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<% pageContext.setAttribute("pageLocale", LocaleUtils.resolveBundleLocale(request)); %>
<fmt:setLocale value="${pageLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<c:set var="canWrite" value="false"/>
<security:oscarSec roleName="${roleName}" objectName="_admin" rights="w" reverse="false">
    <c:set var="canWrite" value="true"/>
</security:oscarSec>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${carlos:forHtmlAttribute(ctx)}/images/favicon.ico"/>
        <title><fmt:message key="admin.mycarlosClinicKey.title"/></title>
        <link href="${carlos:forHtmlAttribute(ctx)}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
    </head>

    <body class="BodyStyle">
    <h4><fmt:message key="admin.mycarlosClinicKey.title"/></h4>
    <p class="text-muted" style="max-width: 720px;"><fmt:message key="admin.mycarlosClinicKey.intro"/></p>

    <c:if test="${not empty clinicKeyResult}">
        <div id="clinicKeyResult" role="status" style="max-width: 720px;"
             class="alert ${clinicKeyResult == 'added' || clinicKeyResult == 'already_listed' ? 'alert-success' : 'alert-warning'}">
            <fmt:message key="admin.mycarlosClinicKey.result.${clinicKeyResult}"/>
        </div>
    </c:if>

    <div class="card mb-3" style="max-width: 720px;">
        <div class="card-body">
            <dl class="row mb-0">
                <dt class="col-sm-4"><fmt:message key="admin.mycarlosClinicKey.clinicId"/></dt>
                <dd class="col-sm-8" id="clinicId">
                    <c:choose>
                        <c:when test="${empty clinicKey.clinicId}"><fmt:message key="admin.mycarlosClinicKey.clinicId.missing"/></c:when>
                        <c:otherwise><code><carlos:encode value="${clinicKey.clinicId}"/></code></c:otherwise>
                    </c:choose>
                    <%-- The inventory names the clinic it was made for; after patient_portal.clinic_id changes, the
                         background publication refuses it, so say so here rather than list its keys as if current. --%>
                    <c:if test="${clinicKey.clinicMismatch}">
                        <div id="clinicMismatch" class="alert alert-warning mt-2 mb-0">
                            <fmt:message key="admin.mycarlosClinicKey.clinicMismatch">
                                <fmt:param><carlos:encode value="${clinicKey.inventoryClinicId}"/></fmt:param>
                            </fmt:message>
                        </div>
                    </c:if>
                </dd>

                <dt class="col-sm-4"><fmt:message key="admin.mycarlosClinicKey.signer"/></dt>
                <dd class="col-sm-8" id="signerKid">
                    <c:choose>
                        <c:when test="${empty clinicKey.signerKid}"><fmt:message key="admin.mycarlosClinicKey.signer.missing"/></c:when>
                        <c:otherwise>
                            <code style="word-break: break-all;"><carlos:encode value="${clinicKey.signerKid}"/></code>
                            <div class="form-text"><fmt:message key="admin.mycarlosClinicKey.signer.help"/></div>
                        </c:otherwise>
                    </c:choose>
                </dd>

                <dt class="col-sm-4"><fmt:message key="admin.mycarlosClinicKey.publication"/></dt>
                <dd class="col-sm-8" id="publication">
                    <fmt:message key="admin.mycarlosClinicKey.publication.${clinicKey.publication}"/>
                </dd>
            </dl>
        </div>
    </div>

    <div class="card mb-3" style="max-width: 720px;">
        <div class="card-body">
            <h5 class="card-title"><fmt:message key="admin.mycarlosClinicKey.inventory"/></h5>
            <c:choose>
                <c:when test="${empty clinicKey.keys}">
                    <p id="inventoryNone" class="mb-0"><fmt:message key="admin.mycarlosClinicKey.inventory.none"/></p>
                </c:when>
                <c:otherwise>
                    <p class="text-muted">
                        <fmt:message key="admin.mycarlosClinicKey.generation"><fmt:param value="${clinicKey.generation}"/></fmt:message>
                    </p>
                    <ul id="inventoryKeys" class="list-unstyled mb-0">
                        <c:forEach var="key" items="${clinicKey.keys}">
                            <li class="mb-2">
                                <code style="word-break: break-all;"><carlos:encode value="${key.kid}"/></code>
                                <span class="badge ${key.status == 'active' ? 'bg-success' : 'bg-secondary'}">
                                    <fmt:message key="admin.mycarlosClinicKey.key.${key.status}"/>
                                </span>
                                <c:if test="${key.kid == clinicKey.signerKid}">
                                    <span class="badge bg-primary"><fmt:message key="admin.mycarlosClinicKey.key.current"/></span>
                                </c:if>
                            </li>
                        </c:forEach>
                    </ul>
                    <c:if test="${not empty clinicKey.signerKid && !clinicKey.signerListed}">
                        <div id="signerNotListed" class="alert alert-warning mt-3 mb-0">
                            <fmt:message key="admin.mycarlosClinicKey.signerNotListed"/>
                        </div>
                    </c:if>
                </c:otherwise>
            </c:choose>
        </div>
    </div>

    <c:if test="${clinicKey.canAddFirstKey}">
        <div class="card mb-3" style="max-width: 720px;">
            <div class="card-body">
                <h5 class="card-title"><fmt:message key="admin.mycarlosClinicKey.add.heading"/></h5>
                <p><fmt:message key="admin.mycarlosClinicKey.add.body"/></p>
                <c:choose>
                    <c:when test="${canWrite}">
                        <%-- A real action and POST, so CSRFGuard injects the token. The generation shown
                             lets the server refuse a page rendered before the inventory changed. --%>
                        <form id="addFirstKeyForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/admin/mycarlosClinicKey">
                            <input type="hidden" name="method" value="addFirstKey">
                            <input type="hidden" name="expectedGeneration" value="<carlos:encode value="${clinicKey.generation}" context="htmlAttribute"/>">
                            <div class="form-check mb-3">
                                <input class="form-check-input" type="checkbox" id="declaredComplete" name="declaredComplete" value="true" required>
                                <label class="form-check-label" for="declaredComplete"><fmt:message key="admin.mycarlosClinicKey.add.declare"/></label>
                            </div>
                            <button type="submit" class="btn btn-primary"><fmt:message key="admin.mycarlosClinicKey.add.action"/></button>
                        </form>
                    </c:when>
                    <c:otherwise>
                        <p id="readOnly" class="text-muted mb-0"><fmt:message key="admin.mycarlosClinicKey.readOnly"/></p>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>
    </c:if>
    </body>
</html>
