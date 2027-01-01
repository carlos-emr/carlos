<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
<%--
    Purpose:
        Administration > Labs/Inbox > Lab Forwarding Rules: view and change any provider's
        incoming-lab forwarding rules (ForwardingRulesController).

    Features:
        Choosing a provider reloads the rules for that provider, into the administration panel
        (#dynamic-content) or, when opened as a stand-alone popup, by navigating the window;
        only the latest request may fill the panel.

    Parameters:
        providerNo  the provider whose rules are shown ("0" or absent: none chosen yet).

    @since CARLOS heritage page; documented 2026-10 for issue #4131
--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.labFwdRules.confirmRemovePrefix" var="confirmRemovePrefixLabel"/>
<fmt:message key="admin.labFwdRules.confirmClear" var="confirmClearLabel"/>
<fmt:message key="admin.labFwdRules.mustSelectProvider" var="mustSelectProviderLabel"/>
<fmt:message key="admin.labFwdRules.confirmUpdate" var="confirmUpdateLabel"/>
<fmt:message key="admin.labFwdRules.mustSelectForwardingProvider" var="mustSelectForwardingProviderLabel"/>
<fmt:message key="admin.labFwdRules.doctors" var="doctorsLabel"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>

<html>
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>

    <title><fmt:message key="admin.admin.labFwdRules"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/labforwardingrules.js" defer="defer"/>
</head>

<body>

<h3><fmt:message key="admin.admin.labFwdRules"/></h3>


<form id="ForwardRulesForm" name="RULES" action="${ctx}/admin/ForwardingRulesUpdate" method="post"
      data-start="admin.labForwardingRules"
      data-update-url="${ctx}/admin/ForwardingRulesUpdate"
      data-remove-url="${ctx}/admin/ForwardingRulesRemoveProvider"
      data-clear-url="${ctx}/admin/ForwardingRulesClear"
      data-load-url="${ctx}/admin/labForwardingRules"
      data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}"
      data-auto-file-labs="${carlos:forHtmlAttribute(page.autoFileLabs)}"
      data-has-forwarded-providers="${carlos:forHtmlAttribute(not empty page.forwardedProviders)}"
      data-confirm-remove-prefix="${carlos:forHtmlAttribute(confirmRemovePrefixLabel)}"
      data-confirm-clear="${carlos:forHtmlAttribute(confirmClearLabel)}"
      data-must-select-provider="${carlos:forHtmlAttribute(mustSelectProviderLabel)}"
      data-confirm-update="${carlos:forHtmlAttribute(confirmUpdateLabel)}"
      data-must-select-forwarding-provider="${carlos:forHtmlAttribute(mustSelectForwardingProviderLabel)}">

    <input type="hidden" name="remProviderNum" value="">


    <div class="card card-body bg-body-tertiary">
        <h5><fmt:message key="oscarMDS.selectProvider.title"/></h5>
        <fmt:message key="admin.labFwdRules.instructions"/>

        <select name="providerNo" id="provider-selection" data-on-change="admin.selectForwardingProvider">
            <option value="0"><fmt:message key="admin.manageCodeStyles.NoneSelected"/></option>
            <c:forEach var="prov" items="${page.allProviders}">
                <option value="${carlos:forHtmlAttribute(prov.providerNo)}"
                        <c:if test="${prov.providerNo eq page.providerNo}">selected</c:if>><carlos:encode value="${prov.firstName}"/>
                    <carlos:encode value="${prov.lastName}"/>
                </option>
            </c:forEach>
        </select>

        <i class="fa-solid fa-circle-question"></i>
        <br>

    </div>


    <div class="card card-body bg-body-tertiary">
        <h5><fmt:message key="admin.labFwdRules.currentRules"/></h5>
        <c:choose>
            <c:when test="${page.providerNo eq '0'}">
                <p><fmt:message key="admin.labFwdRules.noProviderSelected"/></p>
            </c:when>
            <c:when test="${not page.rulesSet}">
                <p class="text-info"><fmt:message key="admin.labFwdRules.noneConfigured"/></p>
            </c:when>
            <c:otherwise>
                <c:choose>
                    <c:when test="${not empty page.forwardedProviders}">
                        <table class="table table-sm table-striped" style="width:44%;">

                            <thead>
                            <tr>
                                <th><fmt:message key="admin.labFwdRules.provider"/></th>
                                <th><fmt:message key="admin.labFwdRules.incomingStatus"/></th>
                                <th></th>
                            </tr>
                            </thead>

                            <tbody>
                            <c:forEach var="prov" items="${page.forwardedProviders}">
                                <tr>
                                    <td><carlos:encode value="${prov.firstName}"/> <carlos:encode value="${prov.lastName}"/>
                                    </td>
                                    <td>
                                        <c:choose>
                                            <c:when test="${page.status eq 'N'}"><fmt:message key="oscarMDS.search.formReportStatusNew"/></c:when>
                                            <c:otherwise><fmt:message key="inbox.inboxmanager.msgFiled"/></c:otherwise>
                                        </c:choose>
                                    </td>
                                    <td>
                                        <button type="submit" class="btn btn-sm"
                                                data-on-click="admin.removeForwardingProvider"
                                                data-provider-no="${carlos:forHtmlAttribute(prov.providerNo)}"
                                                data-provider-name="${carlos:forHtmlAttribute(prov.firstName)} ${carlos:forHtmlAttribute(prov.lastName)}"
                                                title="<fmt:message key='admin.labFwdRules.removeTitle'/>"><i class="fa-solid fa-trash"></i> <fmt:message key="admin.labFwdRules.remove"/>
                                        </button>
                                    </td>
                                </tr>
                            </c:forEach>
                            </tbody>
                        </table>
                    </c:when>
                    <c:otherwise>
                        <div class="alert alert-danger">
                            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                            <strong><fmt:message key="global.warning"/></strong> <fmt:message key="admin.labFwdRules.notForwarding"/>
                        </div>
                    </c:otherwise>
                </c:choose>
                <br/>
                <button type="submit" class="btn btn-danger" data-on-click="admin.clearForwardingRules"><i class="fa-solid fa-trash"></i> <fmt:message key="global.clear"/>
                    <fmt:message key="admin.labFwdRules.allForwardingRules"/>
                </button>
            </c:otherwise>
        </c:choose>

    </div>


    <div class="card card-body bg-body-tertiary">

        <h5><fmt:message key="admin.labFwdRules.updateRules"/></h5>

        <fmt:message key="admin.labFwdRules.setIncomingStatus"/>
        <input type="radio" name="status" value="N" ${page.status eq 'F' ? '' : 'checked'}> <fmt:message key="oscarMDS.search.formReportStatusNew"/>
        <input type="radio" name="status" value="F" ${page.status eq 'F' ? 'checked' : ''}> <fmt:message key="inbox.inboxmanager.msgFiled"/>

        <br/>

        <fmt:message key="admin.labFwdRules.forwardTo"/><br/>

        <small><fmt:message key="admin.labFwdRules.holdCtrl"/></small>
        <br/>

        <select multiple name="providerNums" style="height: 200px">
            <optgroup label="&#160;&#160;${carlos:forHtmlAttribute(doctorsLabel)}&#160;&#160;&#160;&#160;&#160;&#160;&#160;&#160;">
                <c:forEach var="prov" items="${page.availableProviders}">
                    <option value="${carlos:forHtmlAttribute(prov.providerNo)}"><carlos:encode value="${prov.firstName}"/>
                        <carlos:encode value="${prov.lastName}"/>
                    </option>
                </c:forEach>
            </optgroup>
        </select>

        <br/>
        <input type="submit" class="btn btn-primary" value="<fmt:message key='global.update'/>" data-on-click="admin.updateForwardingRules">

    </div>

</form>

</body>
</html>
