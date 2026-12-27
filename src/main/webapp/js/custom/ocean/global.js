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

  /**
   * Validates and normalizes an external Ocean toolbar host strictly to an HTTPS origin.
   * Rejects non-HTTPS schemes, embedded credentials, paths/queries, dotted IPv4 literals,
   * private/local TLD hostnames (.localhost, .local, .internal), and invalid hostnames.
   *
   * @param {string|null|undefined} rawHost
   * @returns {string|null} canonical HTTPS origin (e.g. "https://ocean.example.org") or null
   */
  function normalizeHttpsOrigin(rawHost) {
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
    let parsed;
    try {
      parsed = new URL(candidate);
    } catch (_err) {
      return null;
    }
    if (parsed.protocol !== 'https:' || parsed.username || parsed.password) {
      return null;
    }
    if (isBlockedOceanHost(parsed.hostname)) {
      return null;
    }
    return parsed.origin;
  }

  /**
   * Reads the validated HTTPS Ocean origin from the page's #mainScript ocean-host attribute.
   *
   * @param {Document} doc
   * @returns {string|null}
   */
  function readOceanOrigin(doc) {
    const targetDoc = doc || root.document;
    if (!targetDoc) {
      return null;
    }
    const scriptTag = targetDoc.getElementById('mainScript');
    if (!scriptTag) {
      return null;
    }
    return normalizeHttpsOrigin(scriptTag.getAttribute('ocean-host'));
  }

  /**
   * Resolves CARLOS's application context path safely from #mainScript's src attribute.
   *
   * @param {Document} doc
   * @returns {string}
   */
  function resolveContextPath(doc) {
    const targetDoc = doc || root.document;
    if (!targetDoc) {
      return '';
    }
    const scriptTag = targetDoc.getElementById('mainScript');
    const src = scriptTag ? (scriptTag.getAttribute('src') || '') : '';
    const marker = '/js/custom/ocean/';
    const idx = src.indexOf(marker);
    if (idx > 0) {
      const prefix = src.slice(0, idx);
      if (prefix.startsWith('/')) {
        return prefix;
      }
      try {
        return new URL(prefix, root.location ? root.location.href : 'https://localhost').pathname.replace(/\/$/, '');
      } catch (_err) {
        return '';
      }
    }
    return '';
  }

  /**
   * Appends an external HTTPS script safely using DOM element creation only.
   *
   * @param {Document} doc
   * @param {string} scriptId
   * @param {string} httpsUrl
   * @returns {HTMLScriptElement|null}
   */
  function loadExternalScript(doc, scriptId, httpsUrl) {
    const targetDoc = doc || root.document;
    if (!targetDoc || typeof httpsUrl !== 'string' || !httpsUrl.startsWith('https://')) {
      return null;
    }
    if (scriptId && targetDoc.getElementById(scriptId)) {
      return targetDoc.getElementById(scriptId);
    }
    const script = targetDoc.createElement('script');
    if (scriptId) {
      script.setAttribute('id', scriptId);
    }
    script.setAttribute('type', 'text/javascript');
    script.async = true;
    script.src = httpsUrl;
    const container = targetDoc.head || targetDoc.body;
    if (!container) {
      return null;
    }
    container.appendChild(script);
    return script;
  }

  /**
   * Submits queued Ocean eReferral attachment tokens to CARLOS's /encounter/eRefer POST endpoint
   * using URL-encoded form parameters and same-origin credentials.
   *
   * @param {string} contextPath
   * @param {string} methodName ("attachOceanEReferralConsult" | "editOceanEReferralConsult")
   * @param {string|number} demographicNo
   * @param {string} documentsTokenList
   * @param {string} [csrfHeaderName]
   * @param {string} [csrfTokenValue]
   * @param {string|number} [requestId]
   * @param {string} [waitingBatches] for a new referral, what to do about attachments Ocean has not
   *   fetched yet: "ask" is answered with 409 when there are any, "remove" takes them out first
   * @returns {Promise<Response>}
   */
  function postEReferAttachments(
    contextPath,
    methodName,
    demographicNo,
    documentsTokenList,
    csrfHeaderName,
    csrfTokenValue,
    requestId,
    waitingBatches
  ) {
    const base = typeof contextPath === 'string' ? contextPath.replace(/\/$/, '') : '';
    const body = new URLSearchParams();
    body.set('method', String(methodName || ''));
    body.set('demographicNo', String(demographicNo || ''));
    body.set('documents', String(documentsTokenList || ''));
    if (requestId !== undefined && requestId !== null && String(requestId).trim() !== '') {
      body.set('requestId', String(requestId).trim());
    }
    if (waitingBatches) {
      body.set('waitingBatches', waitingBatches);
    }

    const headers = {
      'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
      'X-Requested-With': 'XMLHttpRequest'
    };
    if (csrfHeaderName && csrfTokenValue) {
      headers[csrfHeaderName] = csrfTokenValue;
    }
    return root.fetch(base + '/encounter/eRefer', {
      method: 'POST',
      credentials: 'same-origin',
      headers: headers,
      body: body.toString()
    });
  }

  const bridge = {
    normalizeHttpsOrigin: normalizeHttpsOrigin,
    readOceanOrigin: readOceanOrigin,
    resolveContextPath: resolveContextPath,
    loadExternalScript: loadExternalScript,
    postEReferAttachments: postEReferAttachments
  };

  if (typeof module === 'object' && module.exports) {
    module.exports = bridge;
  } else {
    root.CarlosOceanBridge = bridge;
  }
})(typeof window !== 'undefined' ? window : globalThis);
