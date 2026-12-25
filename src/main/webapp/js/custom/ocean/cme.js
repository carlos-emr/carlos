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

  const PLACEHOLDER_ID = 'ocean_placeholder';
  // The element Ocean's toolbar draws itself into.
  const TOOLBAR_ID = 'ocean_div';
  const TOOLBAR_SCRIPT_ID = 'carlosOceanToolbarScript';
  const MESSAGE_ID = 'ocean_message';
  // The page puts its own words for a toolbar that cannot be shown on the placeholder.
  const UNAVAILABLE_TEXT = 'data-unavailable-message';
  const ADDRESS_REFUSED_TEXT = 'data-address-refused-message';
  const POLL_INTERVAL_MS = 250;
  const MAX_POLL_ATTEMPTS = 40; // 10 seconds total matching chartspace-ocean.js contract

  const HOST_PATTERN = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$/i;
  const IPV4_PATTERN = /^\d{1,3}(?:\.\d{1,3}){3}$/;

  function isBlockedOceanHost(hostname) {
    const lower = String(hostname || '').toLowerCase();
    if (!lower || !HOST_PATTERN.test(lower) || IPV4_PATTERN.test(lower)) {
      return true;
    }
    return lower === 'localhost'
      || lower.endsWith('.localhost')
      || lower.endsWith('.local')
      || lower.endsWith('.internal');
  }

  function normalizeHttpsOrigin(rawHost) {
    if (root.CarlosOceanBridge && typeof root.CarlosOceanBridge.normalizeHttpsOrigin === 'function') {
      return root.CarlosOceanBridge.normalizeHttpsOrigin(rawHost);
    }
    if (typeof rawHost !== 'string') {
      return null;
    }
    let decoded = rawHost.trim();
    if (!decoded) {
      return null;
    }
    try {
      decoded = decodeURIComponent(decoded).trim();
    } catch (_err) {
      return null;
    }
    if (!decoded || /[\s\u0000-\u001f]/.test(decoded)) {
      return null;
    }
    const candidate = /^https?:\/\//i.test(decoded) ? decoded : 'https://' + decoded;
    try {
      const parsed = new URL(candidate);
      if (parsed.protocol !== 'https:' || parsed.username || parsed.password) {
        return null;
      }
      if (isBlockedOceanHost(parsed.hostname)) {
        return null;
      }
      return parsed.origin;
    } catch (_err) {
      return null;
    }
  }

  /** Shows the page's words for a missing toolbar in the placeholder; without them it stays as it is. */
  function showMessage(doc, placeholder, attribute) {
    const text = placeholder.getAttribute(attribute);
    if (!text || doc.getElementById(MESSAGE_ID)) {
      return;
    }
    const message = doc.createElement('p');
    message.setAttribute('id', MESSAGE_ID);
    message.setAttribute('role', 'status');
    message.textContent = text;
    placeholder.appendChild(message);
    placeholder.style.display = '';
  }

  /** Calls back with the placeholder once the page has it and is ready, for at most ten seconds. */
  function whenPlaceholder(doc, isReady, callback) {
    let attempts = 0;
    function look() {
      const placeholder = doc.getElementById(PLACEHOLDER_ID);
      if (placeholder && isReady()) {
        callback(placeholder);
        return;
      }
      attempts += 1;
      if (attempts < MAX_POLL_ATTEMPTS && typeof root.setTimeout === 'function') {
        root.setTimeout(look, POLL_INTERVAL_MS);
      }
    }
    look();
  }

  function injectToolbarScript(doc, origin, onFailure) {
    if (doc.getElementById(TOOLBAR_SCRIPT_ID)) {
      return;
    }
    const script = doc.createElement('script');
    script.setAttribute('id', TOOLBAR_SCRIPT_ID);
    script.setAttribute('type', 'text/javascript');
    script.async = true;
    script.onerror = onFailure;
    script.src = origin + '/oscar_resources/OscarToolbar.js';
    const parent = doc.head || doc.body;
    if (parent) {
      parent.appendChild(script);
    }
  }

  function bootstrapCmeToolbar(doc) {
    const targetDoc = doc || root.document;
    if (!targetDoc) {
      return false;
    }
    const mainScript = targetDoc.getElementById('mainScript');
    if (!mainScript) {
      return false;
    }
    const origin = normalizeHttpsOrigin(mainScript.getAttribute('ocean-host'));
    if (!origin) {
      whenPlaceholder(targetDoc, function () { return true; }, function (placeholder) {
        showMessage(targetDoc, placeholder, ADDRESS_REFUSED_TEXT);
      });
      return false;
    }

    // The toolbar uses the page's jQuery as soon as it runs.
    whenPlaceholder(targetDoc, function () { return typeof root.jQuery === 'function'; }, function (placeholder) {
      placeholder.setAttribute('data-ocean-origin', origin);
      // The toolbar also reads its host from here, and does not create its own container.
      root.oceanHost = origin;
      if (!targetDoc.getElementById(TOOLBAR_ID)) {
        const toolbar = targetDoc.createElement('div');
        toolbar.setAttribute('id', TOOLBAR_ID);
        placeholder.appendChild(toolbar);
      }
      placeholder.style.display = '';
      injectToolbarScript(targetDoc, origin, function () {
        showMessage(targetDoc, placeholder, UNAVAILABLE_TEXT);
      });
    });
    return true;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = {
      PLACEHOLDER_ID: PLACEHOLDER_ID,
      TOOLBAR_SCRIPT_ID: TOOLBAR_SCRIPT_ID,
      normalizeHttpsOrigin: normalizeHttpsOrigin,
      bootstrapCmeToolbar: bootstrapCmeToolbar
    };
  } else if (root.document) {
    if (root.document.readyState === 'loading') {
      root.document.addEventListener('DOMContentLoaded', function () {
        bootstrapCmeToolbar(root.document);
      });
    } else {
      bootstrapCmeToolbar(root.document);
    }
  }
})(typeof window !== 'undefined' ? window : globalThis);
