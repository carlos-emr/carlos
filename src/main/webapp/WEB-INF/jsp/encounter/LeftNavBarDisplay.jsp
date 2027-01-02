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
    AJAX fragment rendering one configured chart navigation module and its patient-specific items.
    Requires `leftNavBar` (CarlosLeftNavBarViewModel) in request scope, assembled by
    EctDisplayController via CarlosLeftNavBarViewModelAssembler.
    @since 2026-10-14 (issue-heading reset behavior)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/encounter/carlosLeftNavBarDisplay.js" defer="defer"/>

<c:if test="${not empty leftNavBar}">
<c:if test="${leftNavBar.hasAutoComplete()}">
<div hidden data-start="encounter.left-nav"
     data-autocomplete="${carlos:forJsonAttribute(leftNavBar.autoCompletePayload())}"></div>
</c:if>
<input type="hidden" name="reloadUrl" value="${carlos:forHtmlAttribute(leftNavBar.reloadUrl())}"/>
<%-- The title is white, so the coloured bar holds it whether or not a '+' stands beside it. --%>
<div class="nav-menu-heading"<c:if test="${leftNavBar.hasHeadingColour()}"> style="${carlos:forHtmlAttribute(leftNavBar.headingStyle())}"</c:if>>
    <c:choose>
        <c:when test="${leftNavBar.showAddButton()}">
            <div class="nav-menu-add-button" id="${carlos:forHtmlAttribute(leftNavBar.menuTitleId())}">
                <c:choose>
                    <c:when test="${leftNavBar.rightEventIsHover()}">
                        <h3><a href="#"
                               data-on-mouseover="encounter.nav-action"
                               data-on-click="encounter.nav-prevent-default"
                               data-nav-action="${carlos:forJsonAttribute(leftNavBar.rightAction())}">&#43;</a></h3>
                    </c:when>
                    <c:otherwise>
                        <h3><a href="#"
                               data-on-click="encounter.nav-action"
                               data-nav-action="${carlos:forJsonAttribute(leftNavBar.rightAction())}">&#43;</a></h3>
                    </c:otherwise>
                </c:choose>
            </div>
            <c:if test="${not empty leftNavBar.menuItems()}">
                <div id="${carlos:forHtmlAttribute(leftNavBar.menuId())}" class="menu"
                     style="${carlos:forHtmlAttribute(leftNavBar.menuStyle())}"
                     data-on-click="encounter.nav-stop-propagation">
                    <h3 style="text-align: center"><carlos:encode value="${leftNavBar.menuHeader()}"/></h3>
                    <c:forEach var="menuItem" items="${leftNavBar.menuItems()}">
                        <a href="#" class="${carlos:forHtmlAttribute(menuItem.cssClass())}"
                           <c:if test="${menuItem.encounterFormItem()}">
                           data-encounter-form-url="${carlos:forHtmlAttribute(menuItem.formUrl())}"
                           data-encounter-form-window="${carlos:forHtmlAttribute(menuItem.formWindow())}"
                           data-encounter-form-name="${carlos:forHtmlAttribute(menuItem.formName())}"
                           </c:if>
                           data-on-mouseover="encounter.nav-menu-item-hover"
                           data-on-mouseout="encounter.nav-menu-item-unhover"
                           data-on-click="encounter.nav-action"
                           data-nav-action="${carlos:forJsonAttribute(menuItem.action())}"><carlos:encode value="${menuItem.text()}"/></a>
                        <c:if test="${menuItem.lineBreakAfter()}"><br></c:if>
                    </c:forEach>
                </div>
            </c:if>
        </c:when>
        <c:when test="${not empty leftNavBar.rightHeadingId()}">
            <div id="${carlos:forHtmlAttribute(leftNavBar.menuTitleId())}" style="width:10%;">
                <h3 style="${carlos:forHtmlAttribute(leftNavBar.spacerHeadingStyle())}">&nbsp;</h3>
            </div>
        </c:when>
    </c:choose>

    <div class="nav-menu-title">
        <c:choose>
            <c:when test="${leftNavBar.leftHeadingKind() eq 'CLEAR_ISSUE_FILTER'}">
                <%-- These two modules clear the notes filter. Keep the handler fixed rather
                     than treating the legacy DAO leftURL statement as executable input. --%>
                <h3><button type="button" data-on-click="encounter.clear-issue-filter"
                            style="display: block; width: 100%; text-align: left; white-space: nowrap; margin: 0; padding: 1px 10px; border: 0; background: inherit; color: inherit; font: inherit; cursor: pointer;"><carlos:encode value="${leftNavBar.leftHeading()}"/></button></h3>
            </c:when>
            <c:otherwise>
                <h3><a href="#"
                       data-on-click="encounter.nav-action"
                       data-nav-action="${carlos:forJsonAttribute(leftNavBar.leftAction())}"><carlos:encode value="${leftNavBar.leftHeading()}"/></a></h3>
            </c:otherwise>
        </c:choose>
    </div>
</div>

<ul id="${carlos:forHtmlAttribute(leftNavBar.listId())}"
    data-filed-in-folders="${leftNavBar.filedInFolders() ? 'true' : 'false'}">
    <c:choose>
        <c:when test="${leftNavBar.filedInFolders()}">
            <c:forEach var="folder" items="${leftNavBar.folders()}">
                <li class="nav-folder">
                    <button type="button" class="nav-folder-toggle" aria-expanded="false"
                            aria-controls="${carlos:forHtmlAttribute(folder.listId())}"
                            data-on-click="encounter.nav-folder-toggle"><carlos:encode value="${folder.name()}"/> (<carlos:encode value="${folder.itemCount()}"/>)</button>
                    <ul id="${carlos:forHtmlAttribute(folder.listId())}" class="nav-folder-items" hidden>
                        <c:forEach var="row" items="${folder.rows()}">
                            <li style="${carlos:forHtmlAttribute(row.rowStyle())}">
                                <c:choose>
                                    <c:when test="${row.controlKind() eq 'COLLAPSE'}">
                                        <a href="#" data-on-click="encounter.nav-collapse"
                                           data-navbar-name="${carlos:forHtmlAttribute(leftNavBar.navbarName())}"
                                           data-threshold="${carlos:forHtmlAttribute(row.controlThreshold())}"
                                           style="${carlos:forHtmlAttribute(row.controlStyle())}"><img id="${carlos:forHtmlAttribute(row.controlImgId())}" src="${pageContext.request.contextPath}/messenger/img/collapse.gif"/>&nbsp;&nbsp;</a>
                                    </c:when>
                                    <c:when test="${row.controlKind() eq 'EXPAND'}">
                                        <a href="#" data-on-click="encounter.nav-expand"
                                           data-navbar-name="${carlos:forHtmlAttribute(leftNavBar.navbarName())}"
                                           data-reload-url="${carlos:forHtmlAttribute(row.controlReloadUrl())}"
                                           title="${carlos:forHtmlAttribute(row.controlTitle())}"
                                           style="${carlos:forHtmlAttribute(row.controlStyle())}"><img id="${carlos:forHtmlAttribute(row.controlImgId())}" src="${pageContext.request.contextPath}/encounter/graphics/expand.gif"/>&nbsp;&nbsp;</a>
                                    </c:when>
                                    <c:otherwise>
                                        <a style="${carlos:forHtmlAttribute(row.controlStyle())}"><img id="${carlos:forHtmlAttribute(row.controlImgId())}" src="${pageContext.request.contextPath}/images/clear.gif"/>&nbsp;&nbsp;</a>
                                    </c:otherwise>
                                </c:choose>
                                <span style="z-index: 1; position:relative; order:1; flex:1; min-width:0; overflow:hidden; height:1.2em; white-space:nowrap; float:left; text-align:left;">
                                    <c:choose>
                                        <c:when test="${row.externalLink()}">
                                            <a class="links" style="${carlos:forHtmlAttribute(row.linkStyle())}"
                                               data-on-mouseover="encounter.nav-link-hover"
                                               data-on-mouseout="encounter.nav-link-unhover"
                                               href="${carlos:forHtmlAttribute(row.action().externalUrl())}"
                                               title="${carlos:forHtmlAttribute(row.linkTitle())}"
                                               target="_blank" rel="noopener noreferrer"><c:forEach var="node" items="${row.titleNodes()}"><c:choose><c:when test="${node.tag() eq 'text'}"><carlos:encode value="${node.text()}"/></c:when><c:when test="${node.tag() eq 'br'}"><br/></c:when><c:when test="${node.tag() eq 'b'}"><b<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></b></c:when><c:when test="${node.tag() eq 'i'}"><i<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.role()}"> role="${carlos:forHtmlAttribute(node.role())}"</c:if><c:if test="${not empty node.ariaLabel()}"> aria-label="${carlos:forHtmlAttribute(node.ariaLabel())}"</c:if><c:if test="${not empty node.ariaHidden()}"> aria-hidden="${carlos:forHtmlAttribute(node.ariaHidden())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></i></c:when><c:otherwise><span<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.role()}"> role="${carlos:forHtmlAttribute(node.role())}"</c:if><c:if test="${not empty node.ariaLabel()}"> aria-label="${carlos:forHtmlAttribute(node.ariaLabel())}"</c:if><c:if test="${not empty node.ariaHidden()}"> aria-hidden="${carlos:forHtmlAttribute(node.ariaHidden())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></span></c:otherwise></c:choose></c:forEach></a>
                                        </c:when>
                                        <c:otherwise>
                                            <a class="links" style="${carlos:forHtmlAttribute(row.linkStyle())}"
                                               data-on-mouseover="encounter.nav-link-hover"
                                               data-on-mouseout="encounter.nav-link-unhover"
                                               href="#"
                                               data-on-click="encounter.nav-action"
                                               data-nav-action="${carlos:forJsonAttribute(row.action())}"
                                               title="${carlos:forHtmlAttribute(row.linkTitle())}"><c:forEach var="node" items="${row.titleNodes()}"><c:choose><c:when test="${node.tag() eq 'text'}"><carlos:encode value="${node.text()}"/></c:when><c:when test="${node.tag() eq 'br'}"><br/></c:when><c:when test="${node.tag() eq 'b'}"><b<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></b></c:when><c:when test="${node.tag() eq 'i'}"><i<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.role()}"> role="${carlos:forHtmlAttribute(node.role())}"</c:if><c:if test="${not empty node.ariaLabel()}"> aria-label="${carlos:forHtmlAttribute(node.ariaLabel())}"</c:if><c:if test="${not empty node.ariaHidden()}"> aria-hidden="${carlos:forHtmlAttribute(node.ariaHidden())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></i></c:when><c:otherwise><span<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.role()}"> role="${carlos:forHtmlAttribute(node.role())}"</c:if><c:if test="${not empty node.ariaLabel()}"> aria-label="${carlos:forHtmlAttribute(node.ariaLabel())}"</c:if><c:if test="${not empty node.ariaHidden()}"> aria-hidden="${carlos:forHtmlAttribute(node.ariaHidden())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></span></c:otherwise></c:choose></c:forEach></a>
                                        </c:otherwise>
                                    </c:choose>
                                </span>
                                <c:if test="${row.hasDateDisplay()}">
                                    <span style="${carlos:forHtmlAttribute(row.dateSpanStyle())}">
                                        <c:choose>
                                            <c:when test="${row.externalLink()}">
                                                ...<a class="links" style="${carlos:forHtmlAttribute(row.dateLinkStyle())}"
                                                      data-on-mouseover="encounter.nav-link-hover"
                                                      data-on-mouseout="encounter.nav-link-unhover"
                                                      href="${carlos:forHtmlAttribute(row.action().externalUrl())}"
                                                      title="${carlos:forHtmlAttribute(row.linkTitle())}"
                                                      target="_blank" rel="noopener noreferrer"><c:if test="${not empty row.valueText()}"><carlos:encode value="${row.valueText()}"/> </c:if><carlos:encode value="${row.dateDisplay()}"/></a>
                                            </c:when>
                                            <c:otherwise>
                                                ...<a class="links" style="${carlos:forHtmlAttribute(row.dateLinkStyle())}"
                                                      data-on-mouseover="encounter.nav-link-hover"
                                                      data-on-mouseout="encounter.nav-link-unhover"
                                                      href="#"
                                                      data-on-click="encounter.nav-action"
                                                      data-nav-action="${carlos:forJsonAttribute(row.action())}"
                                                      title="${carlos:forHtmlAttribute(row.linkTitle())}"><c:if test="${not empty row.valueText()}"><carlos:encode value="${row.valueText()}"/> </c:if><carlos:encode value="${row.dateDisplay()}"/></a>
                                            </c:otherwise>
                                        </c:choose>
                                    </span>
                                </c:if>
                            </li>
                        </c:forEach>
                    </ul>
                </li>
            </c:forEach>
        </c:when>
        <c:otherwise>
            <c:forEach var="row" items="${leftNavBar.rows()}">
                <li style="${carlos:forHtmlAttribute(row.rowStyle())}">
                    <c:choose>
                        <c:when test="${row.controlKind() eq 'COLLAPSE'}">
                            <a href="#" data-on-click="encounter.nav-collapse"
                               data-navbar-name="${carlos:forHtmlAttribute(leftNavBar.navbarName())}"
                               data-threshold="${carlos:forHtmlAttribute(row.controlThreshold())}"
                               style="${carlos:forHtmlAttribute(row.controlStyle())}"><img id="${carlos:forHtmlAttribute(row.controlImgId())}" src="${pageContext.request.contextPath}/messenger/img/collapse.gif"/>&nbsp;&nbsp;</a>
                        </c:when>
                        <c:when test="${row.controlKind() eq 'EXPAND'}">
                            <a href="#" data-on-click="encounter.nav-expand"
                               data-navbar-name="${carlos:forHtmlAttribute(leftNavBar.navbarName())}"
                               data-reload-url="${carlos:forHtmlAttribute(row.controlReloadUrl())}"
                               title="${carlos:forHtmlAttribute(row.controlTitle())}"
                               style="${carlos:forHtmlAttribute(row.controlStyle())}"><img id="${carlos:forHtmlAttribute(row.controlImgId())}" src="${pageContext.request.contextPath}/encounter/graphics/expand.gif"/>&nbsp;&nbsp;</a>
                        </c:when>
                        <c:otherwise>
                            <a style="${carlos:forHtmlAttribute(row.controlStyle())}"><img id="${carlos:forHtmlAttribute(row.controlImgId())}" src="${pageContext.request.contextPath}/images/clear.gif"/>&nbsp;&nbsp;</a>
                        </c:otherwise>
                    </c:choose>
                    <span style="z-index: 1; position:relative; order:1; flex:1; min-width:0; overflow:hidden; height:1.2em; white-space:nowrap; float:left; text-align:left;">
                        <c:choose>
                            <c:when test="${row.externalLink()}">
                                <a class="links" style="${carlos:forHtmlAttribute(row.linkStyle())}"
                                   data-on-mouseover="encounter.nav-link-hover"
                                   data-on-mouseout="encounter.nav-link-unhover"
                                   href="${carlos:forHtmlAttribute(row.action().externalUrl())}"
                                   title="${carlos:forHtmlAttribute(row.linkTitle())}"
                                   target="_blank" rel="noopener noreferrer"><c:forEach var="node" items="${row.titleNodes()}"><c:choose><c:when test="${node.tag() eq 'text'}"><carlos:encode value="${node.text()}"/></c:when><c:when test="${node.tag() eq 'br'}"><br/></c:when><c:when test="${node.tag() eq 'b'}"><b<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></b></c:when><c:when test="${node.tag() eq 'i'}"><i<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.role()}"> role="${carlos:forHtmlAttribute(node.role())}"</c:if><c:if test="${not empty node.ariaLabel()}"> aria-label="${carlos:forHtmlAttribute(node.ariaLabel())}"</c:if><c:if test="${not empty node.ariaHidden()}"> aria-hidden="${carlos:forHtmlAttribute(node.ariaHidden())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></i></c:when><c:otherwise><span<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.role()}"> role="${carlos:forHtmlAttribute(node.role())}"</c:if><c:if test="${not empty node.ariaLabel()}"> aria-label="${carlos:forHtmlAttribute(node.ariaLabel())}"</c:if><c:if test="${not empty node.ariaHidden()}"> aria-hidden="${carlos:forHtmlAttribute(node.ariaHidden())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></span></c:otherwise></c:choose></c:forEach></a>
                            </c:when>
                            <c:otherwise>
                                <a class="links" style="${carlos:forHtmlAttribute(row.linkStyle())}"
                                   data-on-mouseover="encounter.nav-link-hover"
                                   data-on-mouseout="encounter.nav-link-unhover"
                                   href="#"
                                   data-on-click="encounter.nav-action"
                                   data-nav-action="${carlos:forJsonAttribute(row.action())}"
                                   title="${carlos:forHtmlAttribute(row.linkTitle())}"><c:forEach var="node" items="${row.titleNodes()}"><c:choose><c:when test="${node.tag() eq 'text'}"><carlos:encode value="${node.text()}"/></c:when><c:when test="${node.tag() eq 'br'}"><br/></c:when><c:when test="${node.tag() eq 'b'}"><b<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></b></c:when><c:when test="${node.tag() eq 'i'}"><i<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.role()}"> role="${carlos:forHtmlAttribute(node.role())}"</c:if><c:if test="${not empty node.ariaLabel()}"> aria-label="${carlos:forHtmlAttribute(node.ariaLabel())}"</c:if><c:if test="${not empty node.ariaHidden()}"> aria-hidden="${carlos:forHtmlAttribute(node.ariaHidden())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></i></c:when><c:otherwise><span<c:if test="${not empty node.cssClass()}"> class="${carlos:forHtmlAttribute(node.cssClass())}"</c:if><c:if test="${not empty node.cssStyle()}"> style="${carlos:forHtmlAttribute(node.cssStyle())}"</c:if><c:if test="${not empty node.role()}"> role="${carlos:forHtmlAttribute(node.role())}"</c:if><c:if test="${not empty node.ariaLabel()}"> aria-label="${carlos:forHtmlAttribute(node.ariaLabel())}"</c:if><c:if test="${not empty node.ariaHidden()}"> aria-hidden="${carlos:forHtmlAttribute(node.ariaHidden())}"</c:if><c:if test="${not empty node.title()}"> title="${carlos:forHtmlAttribute(node.title())}"</c:if>><c:choose><c:when test="${not empty node.children()}"><c:forEach var="child" items="${node.children()}"><c:choose><c:when test="${child.tag() eq 'text'}"><carlos:encode value="${child.text()}"/></c:when><c:when test="${child.tag() eq 'br'}"><br/></c:when><c:otherwise><span<c:if test="${not empty child.cssClass()}"> class="${carlos:forHtmlAttribute(child.cssClass())}"</c:if><c:if test="${not empty child.cssStyle()}"> style="${carlos:forHtmlAttribute(child.cssStyle())}"</c:if><c:if test="${not empty child.title()}"> title="${carlos:forHtmlAttribute(child.title())}"</c:if>><carlos:encode value="${child.text()}"/></span></c:otherwise></c:choose></c:forEach></c:when><c:otherwise><carlos:encode value="${node.text()}"/></c:otherwise></c:choose></span></c:otherwise></c:choose></c:forEach></a>
                            </c:otherwise>
                        </c:choose>
                    </span>
                    <c:if test="${row.hasDateDisplay()}">
                        <span style="${carlos:forHtmlAttribute(row.dateSpanStyle())}">
                            <c:choose>
                                <c:when test="${row.externalLink()}">
                                    ...<a class="links" style="${carlos:forHtmlAttribute(row.dateLinkStyle())}"
                                          data-on-mouseover="encounter.nav-link-hover"
                                          data-on-mouseout="encounter.nav-link-unhover"
                                          href="${carlos:forHtmlAttribute(row.action().externalUrl())}"
                                          title="${carlos:forHtmlAttribute(row.linkTitle())}"
                                          target="_blank" rel="noopener noreferrer"><c:if test="${not empty row.valueText()}"><carlos:encode value="${row.valueText()}"/> </c:if><carlos:encode value="${row.dateDisplay()}"/></a>
                                </c:when>
                                <c:otherwise>
                                    ...<a class="links" style="${carlos:forHtmlAttribute(row.dateLinkStyle())}"
                                          data-on-mouseover="encounter.nav-link-hover"
                                          data-on-mouseout="encounter.nav-link-unhover"
                                          href="#"
                                          data-on-click="encounter.nav-action"
                                          data-nav-action="${carlos:forJsonAttribute(row.action())}"
                                          title="${carlos:forHtmlAttribute(row.linkTitle())}"><c:if test="${not empty row.valueText()}"><carlos:encode value="${row.valueText()}"/> </c:if><carlos:encode value="${row.dateDisplay()}"/></a>
                                </c:otherwise>
                            </c:choose>
                        </span>
                    </c:if>
                </li>
            </c:forEach>
        </c:otherwise>
    </c:choose>
    <c:if test="${leftNavBar.numDisplayed() == 0}">
        <li>&nbsp;</li>
    </c:if>
</ul>
<input type="hidden" id="${carlos:forHtmlAttribute(leftNavBar.numInputId())}"
       value="${carlos:forHtmlAttribute(leftNavBar.numDisplayed())}"/>
</c:if>
