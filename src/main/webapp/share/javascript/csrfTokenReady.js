/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function (contextPath) {
  'use strict';
  window.csrfTokenReady = null;
  document.addEventListener('DOMContentLoaded', function () {
    window.csrfTokenReady = fetchCsrfToken(contextPath);
    window.csrfTokenReady.catch(function () { /* Awaiting callers handle the failure. */ });
  });
})(document.currentScript.dataset.contextPath);
