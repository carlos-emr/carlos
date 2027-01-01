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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>


<%@ taglib uri="carlos" prefix="carlos" %>
<div class="lookupListItemsWrapper">

    <div class="row lookupListItemHeading">
        <div class="lookupListName row">
            <h3>${carlos:forHtml(lookuplist.listTitle)}</h3>
        </div>
        <div class="lookupListTitle row">
			<span class="lookupListDescription">
				${carlos:forHtml(lookuplist.description)}
			</span>
            <%-- 			<a class="showHideEdit" id="edit_${ lookuplist.id }" href="javascript:void(0);" >edit</a> --%>
            <%-- 			<a class="showHideEdit" id="cancel_${ lookuplist.id }" style="display: none;" href="javascript:void(0);" >cancel</a>			 --%>
        </div>
    </div>

    <div class="row lookupListItems" id="lookupListItems_${carlos:forHtmlAttribute(lookuplist.id)}">
        <ul>
            <c:forEach var="lookupListItem" items="${ lookuplist.items }">
                <c:if test="${ lookupListItem.active }">
                    <li class="lookupListItem" id="lookupListItem_${carlos:forHtmlAttribute(lookupListItem.displayOrder)}">
						<span class="label">
							${carlos:forHtml(lookupListItem.label)}
						</span>
                        <a href="#"
                           id="removeLookupListItem_${carlos:forHtmlAttribute(lookupListItem.id)}_${carlos:forHtmlAttribute(lookuplist.id)}"
                           class="removeLookupListItem">X</a>
                    </li>
                </c:if>
            </c:forEach>
        </ul>
    </div>

    <div class="addLookupListItemTools">
        <div class="addInput">
            <input type="text" class="lookupListItemLabel" id="lookupListItemLabel_${carlos:forHtmlAttribute(lookuplist.id)}"
                   name="lookupListItemLabel_${carlos:forHtmlAttribute(lookuplist.id)}" value=""/>
        </div>
        <div class="addInputButton">
            <input type="button" class="addLookupListItemButton" id="addLookupListItemButton_${carlos:forHtmlAttribute(lookuplist.id)}"
                   value="add">
        </div>
    </div>

</div>		