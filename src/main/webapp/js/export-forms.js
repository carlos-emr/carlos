/*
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
 */

/** Reset the opt-in when the operator changes format or returns to this page. */
(() => {
    'use strict';
    const choice = document.getElementById('choice');
    const options = document.getElementById('xmlOptions');
    function updateXmlOptions() {
        const xml = choice.value.includes('/xml-');
        for (const option of options.querySelectorAll('input[type="checkbox"]')) {
            option.checked = false;
            option.disabled = !xml;
        }
        options.hidden = !xml;
    }
    choice.addEventListener('change', updateXmlOptions);
    // A ZIP download leaves this page open. Reset only after the browser has collected this submission.
    choice.form.addEventListener('formdata', updateXmlOptions);
    window.addEventListener('pageshow', updateXmlOptions);
    updateXmlOptions();
})();
