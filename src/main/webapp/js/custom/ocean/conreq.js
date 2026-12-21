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

  const CONREQ_TOOLBAR_SCRIPT_ID = 'carlosOceanConreqScript';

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

  function resolveContextPath(doc) {
    if (root.CarlosOceanBridge && typeof root.CarlosOceanBridge.resolveContextPath === 'function') {
      return root.CarlosOceanBridge.resolveContextPath(doc);
    }
    const scriptTag = doc.getElementById('mainScript');
    const src = scriptTag ? (scriptTag.getAttribute('src') || '') : '';
    const idx = src.indexOf('/js/custom/ocean/');
    return idx > 0 && src.startsWith('/') ? src.slice(0, idx) : '';
  }

  /**
   * Wires the ConsultationFormRequest.jsp Ocean launch containers (#oceanReferButton and
   * #editOnOcean with #ereferral_ref) and safely injects the external HTTPS Ocean toolbar script.
   *
   * @param {Document} doc
   * @returns {boolean}
   */
  function bootstrapConsultationOcean(doc) {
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
      return false;
    }

    const oceanAnchor = targetDoc.getElementById('ocean');
    const referContainer = targetDoc.getElementById('oceanReferButton');
    const editContainer = targetDoc.getElementById('editOnOcean');
    const refInput = targetDoc.getElementById('ereferral_ref');
    const contextPath = resolveContextPath(targetDoc);

    if (oceanAnchor) {
      oceanAnchor.setAttribute('data-ocean-origin', origin);
      oceanAnchor.setAttribute('data-erefer-endpoint', contextPath + '/encounter/eRefer');
    }
    if (referContainer) {
      referContainer.setAttribute('data-ocean-origin', origin);
    }
    if (editContainer && refInput && refInput.value) {
      editContainer.setAttribute('data-ocean-origin', origin);
      editContainer.setAttribute('data-ereferral-ref', refInput.value);
    }

    if (!targetDoc.getElementById(CONREQ_TOOLBAR_SCRIPT_ID)) {
      const script = targetDoc.createElement('script');
      script.setAttribute('id', CONREQ_TOOLBAR_SCRIPT_ID);
      script.setAttribute('type', 'text/javascript');
      script.async = true;
      script.src = origin + '/ocean/js/oscar/OscarToolbar.js';
      const parent = targetDoc.head || targetDoc.body;
      if (parent) {
        parent.appendChild(script);
      }
    }
    return true;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = {
      CONREQ_TOOLBAR_SCRIPT_ID: CONREQ_TOOLBAR_SCRIPT_ID,
      normalizeHttpsOrigin: normalizeHttpsOrigin,
      bootstrapConsultationOcean: bootstrapConsultationOcean
    };
  } else if (root.document) {
    if (root.document.readyState === 'loading') {
      root.document.addEventListener('DOMContentLoaded', function () {
        bootstrapConsultationOcean(root.document);
      });
    } else {
      bootstrapConsultationOcean(root.document);
    }
  }
})(typeof window !== 'undefined' ? window : globalThis);
