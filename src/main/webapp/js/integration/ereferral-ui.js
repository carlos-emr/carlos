/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
(function (root) {
  'use strict';

  function bindConfirmForms(doc) {
    const targetDoc = doc || root.document;
    if (!targetDoc || typeof targetDoc.querySelectorAll !== 'function') {
      return;
    }
    const forms = targetDoc.querySelectorAll('form[data-confirm-action="revoke"]');
    for (let i = 0; i < forms.length; i += 1) {
      forms[i].addEventListener('submit', function (event) {
        if (typeof root.confirm === 'function' && !root.confirm('Revoke this referral and erase stored PHI?')) {
          event.preventDefault();
        }
      });
    }
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { bindConfirmForms: bindConfirmForms };
  } else if (root.document) {
    if (root.document.readyState === 'loading') {
      root.document.addEventListener('DOMContentLoaded', function () {
        bindConfirmForms(root.document);
      });
    } else {
      bindConfirmForms(root.document);
    }
  }
})(typeof window !== 'undefined' ? window : globalThis);
