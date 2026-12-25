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
  // The element Ocean's toolbar draws itself into.
  const TOOLBAR_ID = 'ocean_div';
  const CONSULTATION_FORM_ID = 'EctConsultationFormRequest2Form';
  // The letter /encounter/eRefer expects before the value of each kind of attachment on the form.
  const ATTACHMENT_LETTERS = { docNo: 'D', labNo: 'L', eFormNo: 'E', hrmNo: 'H', formNo: 'F' };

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

  function attachmentInputs() {
    return root.document.getElementById(CONSULTATION_FORM_ID).querySelectorAll('.delegateAttachment');
  }

  /**
   * Posts the attachments now on the form to /encounter/eRefer.
   *
   * @param {string} methodName "attachOceanEReferralConsult" | "editOceanEReferralConsult"
   * @param {string} [requestId] the stored consultation; none for a new referral
   * @param {string} [waitingBatches] see postEReferAttachments
   * @returns {Promise<boolean>} false when attachments of another referral still wait for Ocean; rejected
   *   when the attachments were not taken over
   */
  async function sendAttachments(methodName, requestId, waitingBatches) {
    const doc = root.document;
    let documents = '';
    attachmentInputs().forEach(function (input) {
      // A lab goes out with its source, because labs of several sources can share a number. Ocean takes
      // HL7 labs only. The server passes over a form without an error: a new referral would leave without
      // it, while a form stored on an existing referral simply stays there.
      if (!/^(?:HL7:)?\d+$/.test(input.value) || (input.name === 'formNo' && !requestId)) {
        throw new Error('Ocean cannot take this attachment');
      }
      documents += ATTACHMENT_LETTERS[input.name] + input.value + '|';
    });
    const token = doc.getElementById(CONSULTATION_FORM_ID).querySelector('input[name="CSRF-TOKEN"]');
    // A lone separator is an empty list; an empty value would leave the stored attachments as they are.
    const response = await root.CarlosOceanBridge.postEReferAttachments(resolveContextPath(doc), methodName,
      doc.getElementById('demographicNo').value, documents || '|', 'CSRF-TOKEN', token && token.value, requestId,
      waitingBatches);
    if (response.status === 409) {
      return false;
    }
    // A lost session answers with a redirect to the login page.
    if (!response.ok || response.redirected) {
      const refused = new Error('The attachments were refused');
      refused.reason = await refusalReason(response);
      throw refused;
    }
    return true;
  }

  /** The text /encounter/eRefer gives the user with a refusal; none for an error page. */
  async function refusalReason(response) {
    const isText = response.status === 403 && /^text\/plain\b/.test(response.headers.get('Content-Type') || '');
    return isText ? response.text() : '';
  }

  function reportAttachmentFailure(error) {
    root.alert(error.reason || root.document.getElementById('ocean').getAttribute('data-attachments-failed'));
  }

  let queueingAttachments = false;
  let attachmentsQueued = false;
  // Whether this form has queued attachments, which a later click replaces without asking.
  let mayRemoveWaiting = false;

  /**
   * Queues the attachments of a new referral. Ocean names only the patient when it fetches attachments, so
   * those of an earlier, unfinished referral would go along with this one, also when this one has none.
   *
   * @returns {Promise<boolean>} whether Ocean may open
   */
  async function queueAttachments() {
    const attach = 'attachOceanEReferralConsult';
    const hasAttachments = attachmentInputs().length > 0;
    if (!await sendAttachments(attach, undefined, mayRemoveWaiting ? 'remove' : 'ask')) {
      if (!root.confirm(root.document.getElementById('ocean').getAttribute('data-attachments-waiting'))) {
        return false;
      }
      await sendAttachments(attach, undefined, 'remove');
    }
    mayRemoveWaiting = hasAttachments;
    return true;
  }

  /**
   * The toolbar binds this page function to its Refer link, ahead of its own handler, which opens Ocean
   * and closes this window. Ocean then fetches the queued attachments, so the click is held until they
   * are queued and then repeated.
   *
   * @param {Event} event the click on the Refer link
   */
  function eRefer(event) {
    if (attachmentsQueued) {
      return;
    }
    event.stopImmediatePropagation();
    if (queueingAttachments) {
      return;
    }
    const referLink = event.currentTarget;
    queueingAttachments = true;
    queueAttachments().catch(function (error) {
      // Nothing is lost when this referral has no attachments.
      if (attachmentInputs().length > 0) {
        throw error;
      }
      return true;
    }).then(function (mayOpen) {
      if (mayOpen) {
        attachmentsQueued = true;
        referLink.click();
        attachmentsQueued = false;
      }
    }, reportAttachmentFailure).finally(function () {
      queueingAttachments = false;
    });
  }

  /**
   * Saves the attachments of an existing Ocean eReferral. ConsultationFormRequest.jsp calls this when the
   * attachment picker closes, because Ocean manages the referral and the form has no save button.
   */
  function attachOceanAttachments() {
    sendAttachments('editOceanEReferralConsult', root.document.getElementById('requestId').value)
      .catch(reportAttachmentFailure);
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

    // The toolbar uses the page's jQuery as soon as it runs.
    if (oceanAnchor && typeof root.jQuery === 'function' && !targetDoc.getElementById(CONREQ_TOOLBAR_SCRIPT_ID)) {
      // What the toolbar reads from the page. Without the section it waits for the notes of a chart.
      root.oceanHost = origin;
      root.section = 'consultation';
      if (!targetDoc.getElementById(TOOLBAR_ID)) {
        // #ocean stays hidden: the toolbar moves its Refer and Edit controls into the visible
        // #oceanReferButton and #editOnOcean.
        const toolbar = targetDoc.createElement('div');
        toolbar.setAttribute('id', TOOLBAR_ID);
        oceanAnchor.appendChild(toolbar);
      }
      const script = targetDoc.createElement('script');
      script.setAttribute('id', CONREQ_TOOLBAR_SCRIPT_ID);
      script.setAttribute('type', 'text/javascript');
      script.async = true;
      script.src = origin + '/oscar_resources/OscarToolbar.js';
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
    root.eRefer = eRefer;
    root.attachOceanAttachments = attachOceanAttachments;
    if (root.document.readyState === 'loading') {
      root.document.addEventListener('DOMContentLoaded', function () {
        bootstrapConsultationOcean(root.document);
      });
    } else {
      bootstrapConsultationOcean(root.document);
    }
  }
})(typeof window !== 'undefined' ? window : globalThis);
