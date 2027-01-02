<%--
    Edits the prescribing session provider's favorite medication templates.
    The parameter-free GET renders this page; saving posts favoriteId and the edited
    dose, duration/unit, quantity, repeat and instruction fields to saveFavorite.
    Duration options retain the saved unit independently from its numeric duration.
    All free-text medication fields are encoded for their HTML output context.
    Each editable control has a row-specific id and an associated accessible label.
--%>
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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:if test="${not page.sessionValid}">
    <c:redirect url="error.html"/>
</c:if>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Edit Favorites</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/rx/styles.css"/>
        <carlos:stylesheet href="/css/rx/editFavorites.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/editFavorites.js" defer="defer"/>
    </head>
    <body data-start="rx.editFavorites"
          data-settings="${carlos:forJsonAttribute(page.settings)}">
    <p><a href="${carlos:forHtmlAttribute(page.favoriteGroupsUrl)}"><fmt:message key="oscarRx.groups.title"/></a></p>
    <form name="RxDeleteFavoriteForm" action="${carlos:forHtmlAttribute(page.deleteFavoriteAction)}" method="post">
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
        <input type="hidden" name="favoriteId"/>
    </form>

    <table role="presentation" class="rx-favorite-layout" id="AutoNumber1">
        <tr>
            <td>
                <h1><fmt:message key="StaticScript.title.EditFavorites"/></h1>
            </td>
        </tr>
        <tr>
            <td class="rx-favorite-fill">
                <table role="presentation" class="rx-favorite-fill">
                    <tr>
                        <td class="rx-favorite-breadcrumbs-cell">
                            <div class="DivCCBreadCrumbs"><a href="${carlos:forHtmlAttribute(page.searchDrugUrl)}"> <fmt:message key="SearchDrug.title"/></a> &gt; <b><fmt:message key="StaticScript.title.EditFavorites"/></b></div>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <div class="DivContentPadding">
                                <input type="button" value="Back to Search For Drug" class="ControlPushButton"
                                       data-on-click="rx.editFavorites.back"/>
                            </div>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <div class="DivContentPadding">
                                <form name="DispForm">
                                    <table role="presentation">
                                        <c:forEach var="fav" items="${page.favorites}" varStatus="status">
                                            <tr class="tblRow rx-favorite-row" name="record${status.index}Line1">
                                                <td colspan="2">
                                                    <label for="fldFavoriteName${status.index}"><b>Favorite Name:</b></label>
                                                    <input type="hidden" name="fldFavoriteId${status.index}" value="${carlos:forHtmlAttribute(fav.favoriteId)}"/>
                                                    <input type="text" size="50" name="fldFavoriteName${status.index}" id="fldFavoriteName${status.index}"
                                                           class="tblRow" value="${carlos:forHtmlAttribute(fav.favoriteName)}"/>&nbsp;&nbsp;&nbsp;
                                                </td>
                                                <td>
                                                    <span id="saveSuccess_${status.index}" class="rx-favorite-saved">Changes saved!</span>
                                                </td>
                                                <td colspan="5">
                                                    <button type="button" class="rx-favorite-action-link"
                                                            data-on-click="rx.editFavorites.save"
                                                            data-row="${status.index}">Save Changes</button>&nbsp;&nbsp;&nbsp;
                                                    <button type="button" class="rx-favorite-action-link"
                                                            data-on-click="rx.editFavorites.delete"
                                                            data-row="${status.index}">Delete Favorite</button>
                                                </td>
                                            </tr>
                                            <c:choose>
                                                <c:when test="${not fav.custom}">
                                                    <tr class="tblRow rx-favorite-row" name="record${status.index}Line2">
                                                        <td><b>Brand Name:</b><carlos:encode value="${fav.brandName}"/></td>
                                                        <td colspan="5"><b>Generic Name:</b><carlos:encode value="${fav.genericName}"/></td>
                                                        <td>&nbsp; <input type="hidden" name="fldCustomName${status.index}" value="${carlos:forHtmlAttribute(fav.customName)}"/></td>
                                                    </tr>
                                                </c:when>
                                                <c:otherwise>
                                                    <tr class="tblRow rx-favorite-row" name="record${status.index}Line2">
                                                        <td colspan="7">
                                                            <label for="fldCustomName${status.index}"><b>Custom Drug Name:</b></label>
                                                            <input type="text" size="50" id="fldCustomName${status.index}" name="fldCustomName${status.index}"
                                                                   class="tblRow" value="${carlos:forHtmlAttribute(fav.customName)}"/>
                                                        </td>
                                                    </tr>
                                                </c:otherwise>
                                            </c:choose>
                                            <tr class="tblRow rx-favorite-row" name="record${status.index}Line3">
                                                <td class="rx-favorite-nowrap">
                                                    <label for="fldTakeMin${status.index}"><b>Take:</b></label>
                                                    <input type="text" id="fldTakeMin${status.index}" name="fldTakeMin${status.index}" class="tblRow" size="3"
                                                           value="${carlos:forHtmlAttribute(fav.takeMin)}"/>
                                                    <span>to</span>
                                                    <label class="rx-favorite-label-hidden" for="fldTakeMax${status.index}">Maximum dose</label>
                                                    <input type="text" id="fldTakeMax${status.index}" name="fldTakeMax${status.index}" class="tblRow" size="3"
                                                           value="${carlos:forHtmlAttribute(fav.takeMax)}"/>
                                                    <label class="rx-favorite-label-hidden" for="fldFrequencyCode${status.index}">Frequency</label>
                                                    <select id="fldFrequencyCode${status.index}" name="fldFrequencyCode${status.index}" class="tblRow">
                                                        <c:forEach var="opt" items="${fav.frequencyOptions}">
                                                            <option value="${carlos:forHtmlAttribute(opt.value)}" ${opt.selected ? 'selected="selected"' : ''}><carlos:encode value="${opt.label}"/></option>
                                                        </c:forEach>
                                                    </select>
                                                    <label for="fldDuration${status.index}"><b>Duration:</b></label>
                                                    <input type="text" id="fldDuration${status.index}" name="fldDuration${status.index}" class="tblRow" size="3"
                                                           value="${carlos:forHtmlAttribute(fav.duration)}"/>
                                                    <label class="rx-favorite-label-hidden" for="fldDurationUnit${status.index}">Duration unit</label>
                                                    <select id="fldDurationUnit${status.index}" name="fldDurationUnit${status.index}" class="tblRow">
                                                        <c:forEach var="opt" items="${fav.durationUnitOptions}">
                                                            <option value="${carlos:forHtmlAttribute(opt.value)}" ${opt.selected ? 'selected="selected"' : ''}><carlos:encode value="${opt.label}"/></option>
                                                        </c:forEach>
                                                    </select>
                                                </td>
                                                <td></td>
                                                <td class="rx-favorite-nowrap">
                                                    <label for="fldQuantity${status.index}"><b>Quantity:</b></label>
                                                    <input type="text" id="fldQuantity${status.index}" name="fldQuantity${status.index}" class="tblRow"
                                                           data-has-dispense-unit="${fav.hasDispenseUnit ? 'true' : 'false'}"
                                                           size="5" value="${carlos:forHtmlAttribute(fav.quantityWithUnit)}"/>
                                                </td>
                                                <td></td>
                                                <td>
                                                    <label for="fldRepeat${status.index}"><b>Repeats:</b></label>
                                                    <input type="text" id="fldRepeat${status.index}" name="fldRepeat${status.index}" class="tblRow" size="3"
                                                           value="${carlos:forHtmlAttribute(fav.recordedRepeat)}"/>
                                                </td>
                                                <td>
                                                    <label for="fldNosubs${status.index}"><b>No Subs:</b></label>
                                                    <input type="checkbox" id="fldNosubs${status.index}" name="fldNosubs${status.index}"
                                                           ${fav.nosubs ? 'checked' : ''} class="tblRow" value="on"/>
                                                </td>
                                                <td>
                                                    <label for="fldPrn${status.index}"><b>PRN:</b></label>
                                                    <input type="checkbox" id="fldPrn${status.index}" name="fldPrn${status.index}"
                                                           ${fav.prn ? 'checked' : ''} class="tblRow" value="on"/>
                                                </td>
                                            </tr>
                                            <tr class="rx-favorite-row">
                                                <td colspan="7">
                                                    <table role="presentation">
                                                        <tr>
                                                            <td>
                                                                <label for="fldSpecial${status.index}"><b>Special Instructions:</b></label><br/>
                                                                <label for="customInstr${status.index}">Custom Instructions:</label>&nbsp;<input type="checkbox"
                                                                       id="customInstr${status.index}" name="customInstr${status.index}" ${fav.customInstr ? 'checked' : ''}/>
                                                            </td>
                                                            <td class="rx-favorite-special-cell">
                                                                <textarea id="fldSpecial${status.index}" name="fldSpecial${status.index}" class="rx-favorite-special-input"
                                                                          rows="5"><carlos:encode value="${fav.special}"/></textarea>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="7"><hr/></td>
                                            </tr>
                                            <tr><td colspan="7"></td></tr>
                                            <tr><td colspan="7"></td></tr>
                                        </c:forEach>
                                    </table>
                                </form>
                            </div>
                        </td>
                    </tr>

                    <tr>
                        <td>
                            <div class="DivContentPadding">
                                <input type="button" value="Back to Search For Drug" class="ControlPushButton"
                                       data-on-click="rx.editFavorites.back"/>
                            </div>
                        </td>
                    </tr>

                    <tr class="rx-favorite-spacer">
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    </body>
</html>
