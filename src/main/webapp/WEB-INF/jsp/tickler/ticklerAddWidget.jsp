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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
<carlos:stylesheet href="/css/tickler/ticklerAddWidget.css"/>
<carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/js/tickler/ticklerAddWidget.js" defer="defer"/>

<form name="ticklerAddForm" id="ticklerAddForm" data-start="tickler.addWidget">
    <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(param.demographicNo)}"/>
    <div class="row">
        <div class="col-12">
            <div class="mb-3">
                <label for="ticklerWidgetCategoryId">Action:</label>
                <select id="ticklerWidgetCategoryId" class="form-select required" name="categoryId" required="required">
                    <option value="" selected="selected"></option>
                    <c:forEach items="${ticklerCategories}" var="ticklerCategory">
                        <option title="${carlos:forHtmlAttribute(ticklerCategory.description)}" value="${carlos:forHtmlAttribute(ticklerCategory.id)}">
                            <carlos:encode value="${ticklerCategory.category}"/>
                        </option>
                    </c:forEach>
                </select>
            </div>
        </div>
    </div>

    <div class="row">
        <div class="col-6">
            <div class="mb-3">
                <label for="ticklerWidgetTaskAssignedTo">Assign to:</label>
                <select id="ticklerWidgetTaskAssignedTo" class="form-select required" name="taskAssignedTo" required="required">
                    <option value=""></option>
                    <c:forEach items="${providers}" var="provider">
                        <option value="${carlos:forHtmlAttribute(provider.providerNo)}">
                            <carlos:encode value="${provider.formattedName}"/>
                        </option>
                    </c:forEach>
                </select>
            </div>
        </div>

        <div class="col-6">
            <div class="mb-3">
                <label for="ticklerWidgetPriority">Priority:</label>
                <select id="ticklerWidgetPriority" class="form-select required" name="priority" required="required">
                    <option value="Low">Low</option>
                    <option value="Normal" selected="selected">Normal</option>
                    <option value="High">High</option>
                </select>
            </div>
        </div>
    </div>

    <div class="row">
        <div class="col-6">
            <div class="mb-3">
                <label for="datePickerServiceDate" class="form-label">
                    Service Date:
                </label>
                <div>
                    <div class="input-group">
                        <input name="serviceDate" id="datePickerServiceDate" type="text"
                               class="date-picker form-control required" required="required"/>
                        <label for="datePickerServiceDate" class="input-group-text">
                            <span class="fa-solid fa-calendar"></span>
                        </label>
                    </div>
                </div>
            </div>
        </div>

        <div class="col-6">
            <div class="mb-3">
                <label for="ticklerTime" class="form-label"> Time:</label>
                <div>
                    <div class="input-group">
                        <input type="text" name="serviceTime" id="ticklerTime" class="time-picker form-control required"
                               required="required"/>
                        <label for="ticklerTime" class="input-group-text btn">
                            <span class="fa-solid fa-clock"></span>
                        </label>
                    </div>
                </div>
            </div>
        </div>
    </div>

    <div class="row">
        <div class="col-12">
            <div class="mb-3">
                <label for="message">Message:</label>
                <div class="input-group">
                    <input type="text" id="message" name="message" class="form-control" aria-label="Message" required="required"/>
                    <button type="button" class="btn btn-secondary dropdown-toggle" data-bs-toggle="dropdown"
                            aria-haspopup="true" aria-expanded="false" aria-label="Suggested messages">
                    </button>
                    <ul class="dropdown-menu tickler-message-dropdown">
                        <c:forEach items="${textSuggestions}" var="textSuggestion">
                            <li>
                                <button type="button" class="dropdown-item select-tickler-message" data-on-click="tickler.selectMessage"><carlos:encode value="${textSuggestion.suggestedText}"/></button>
                            </li>
                        </c:forEach>
                    </ul>
                </div>
            </div>
        </div>
    </div>

    <div class="row">
        <div class="col-12">
            <div class="mb-3">
                <label for="ticklerWidgetComments">Encounter Note:</label>
                <textarea id="ticklerWidgetComments" name="comments" class="form-control" rows="6" placeholder="Additional comments."></textarea>
            </div>
        </div>
    </div>
</form>
