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
      const form = forms[i];
      form.addEventListener('submit', function (event) {
        const msg = form.getAttribute('data-confirm-message') || '';
        if (typeof root.confirm === 'function' && msg && !root.confirm(msg)) {
          event.preventDefault();
        }
      });
    }
  }

  function handleDataRedirect(doc) {
    const targetDoc = doc || root.document;
    if (!targetDoc || typeof targetDoc.querySelector !== 'function') {
      return false;
    }
    const el = targetDoc.querySelector('[data-redirect-url]');
    if (!el) {
      return false;
    }
    const raw = (el.getAttribute('data-redirect-url') || '').trim();
    if (!raw) {
      return false;
    }
    try {
      const parsed = new URL(raw);
      if (parsed.protocol !== 'https:' || parsed.username || parsed.password) {
        return false;
      }
      if (root.location && typeof root.location.replace === 'function') {
        root.location.replace(parsed.href);
        return true;
      }
    } catch (_err) {
      return false;
    }
    return false;
  }

  function init(doc) {
    bindConfirmForms(doc);
    handleDataRedirect(doc);
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = {
      bindConfirmForms: bindConfirmForms,
      handleDataRedirect: handleDataRedirect
    };
  } else if (root.document) {
    if (root.document.readyState === 'loading') {
      root.document.addEventListener('DOMContentLoaded', function () {
        init(root.document);
      });
    } else {
      init(root.document);
    }
  }
})(typeof window !== 'undefined' ? window : globalThis);
