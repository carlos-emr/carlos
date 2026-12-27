<%--
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
--%>
<%@ tag pageEncoding="UTF-8" body-content="empty" trimDirectiveWhitespaces="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ attribute name="birthDate" type="java.lang.String" required="true" %>
<%@ attribute name="chooseByAge" type="java.lang.Boolean" required="true" %>
<jsp:useBean id="ageDisplay" class="io.github.carlos_emr.carlos.form.LegacyRourkeAge" scope="page"/>
<c:set var="completed" value="${ageDisplay.completed(birthDate)}"/>
<script data-adaptive="${carlos:forHtmlAttribute(chooseByAge)}"
        data-day="${carlos:forHtmlAttribute(completed.day)}"
        data-week="${carlos:forHtmlAttribute(completed.week)}"
        data-month="${carlos:forHtmlAttribute(completed.month)}"
        data-year="${carlos:forHtmlAttribute(completed.year)}">
    window.calcAge = (() => {
        const age = document.currentScript.dataset;
        const units = ['day', 'week', 'month', 'year'];
        const pages = ['currentAge', 'currentAge2', 'currentAge3', 'currentAge4'];
        // The 2017 edition starts in days. The 2020 edition switches at one and 24 completed months.
        let index = 0;
        if (age.adaptive === 'true' && Number(age.month) >= 1) {
            index = Number(age.month) < 24 ? 2 : 3;
        }
        return () => {
            const unit = units[index];
            const count = age[unit];
            const suffix = count === '1' ? '' : 's';
            const label = count ? count + ' ' + unit + suffix : 'N/A';
            for (const id of pages) document.getElementById(id).value = label;
            index = (index + 1) % units.length;
        };
    })();
</script>
