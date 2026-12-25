/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the page's settings and its requests to the server.
 *
 * Every request goes to a same-origin /schedule/workspace/* route with credentials and asks for
 * JSON. A write carries the CSRF token in the CSRF-TOKEN header (fetch is not covered by
 * CSRFGuard's XMLHttpRequest hook) and X-Requested-With, so the login filter answers an ended
 * session with 401 instead of the login page. Every failure becomes a WorkspaceError whose kind
 * the page turns into a visible notice: nothing here fails silently.
 */
(function (root, factory) {
  'use strict';
  var api = factory(root);
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.CarlosScheduleWorkspace = root.CarlosScheduleWorkspace || {};
    root.CarlosScheduleWorkspace.api = api;
  }
})(typeof window !== 'undefined' ? window : globalThis, function (root) {
  'use strict';

  /**
   * A request that did not give the page what it asked for.
   *
   * kind is one of: session (signed out), csrf (the token was refused or could not be had),
   * forbidden, notFound, stale (someone else changed it first), confirm (the server needs the user
   * to acknowledge something first; see confirm), invalid (a rule refused it; see error),
   * badRequest, network (no answer) or failed (any other answer).
   */
  class WorkspaceError extends Error {
    constructor(kind, status, error, confirm) {
      super('Schedule Workspace request failed: ' + kind);
      this.name = 'WorkspaceError';
      this.kind = kind;
      this.status = status || 0;
      this.error = error || '';
      this.confirm = Array.isArray(confirm) ? confirm.slice() : [];
    }
  }

  /**
   * How long a request may go without its whole answer before it counts as lost (kind network), in
   * milliseconds. Without a limit one that never answers would hold up every later refresh, and the
   * page would not say so. A write that is lost may still be stored: the caller says that.
   */
  var READ_LIMIT = 60000;
  var WRITE_LIMIT = 30000;

  /** Reads the settings the server put on the body (data-sw-config); throws when absent or broken. */
  function readConfig(doc) {
    var raw = doc && doc.body ? doc.body.getAttribute('data-sw-config') : null;
    if (!raw) {
      throw new Error('Schedule Workspace settings are missing');
    }
    var config = JSON.parse(raw);
    if (!config || typeof config !== 'object' || typeof config.contextPath !== 'string') {
      throw new Error('Schedule Workspace settings are malformed');
    }
    config.labels = config.labels && typeof config.labels === 'object' ? config.labels : {};
    return config;
  }

  /** The label the server sent for key, else the fallback. Labels are text, never markup. */
  function label(config, key, fallback) {
    var labels = config && config.labels;
    var value = labels && Object.prototype.hasOwnProperty.call(labels, key) ? labels[key] : null;
    return typeof value === 'string' && value !== '' ? value : (fallback || key);
  }

  /**
   * An application address: the context path, a path that starts with "/", and the parameters
   * whose value is neither null nor undefined.
   */
  function appUrl(contextPath, path, params) {
    if (typeof path !== 'string' || path.charAt(0) !== '/' || path.charAt(1) === '/') {
      throw new Error('Not an application path: ' + path);
    }
    var query = new URLSearchParams();
    Object.keys(params || {}).forEach(function (name) {
      var value = params[name];
      if (value !== null && value !== undefined) {
        query.append(name, String(value));
      }
    });
    var text = query.toString();
    return (contextPath || '') + path + (text ? '?' + text : '');
  }

  /**
   * Whether an address the server sent is one the page may open: a path inside this application
   * (never another origin, never javascript:). Links come from the server already encoded.
   */
  function isApplicationUrl(contextPath, url) {
    if (typeof url !== 'string' || url === '' || /[\u0000-\u001f\\]/.test(url)) {
      return false;
    }
    if (url.charAt(0) !== '/' || url.charAt(1) === '/') {
      return false;
    }
    var prefix = (contextPath || '') + '/';
    return url.indexOf(prefix) === 0;
  }

  function isLoginAddress(url) {
    return typeof url === 'string' && /\/(?:logoutPage|index(?:\.jsp)?|login|logout)(?:[?#;]|$)/.test(url);
  }

  /**
   * What an answer means, from its status, whether it was redirected, where it ended, its content
   * type, for JSON its body and for a page whether it is the permission page. Pure, so the rules are
   * tested on their own.
   *
   * @returns {{kind: string, error: string, confirm: string[]}}
   */
  function classify(answer) {
    var status = answer.status;
    var json = /application\/json/i.test(answer.contentType || '');
    var body = json && answer.body && typeof answer.body === 'object' ? answer.body : null;
    var error = body && typeof body.error === 'string' ? body.error : '';
    var confirm = body && Array.isArray(body.confirm) ? body.confirm.filter(function (c) {
      return typeof c === 'string';
    }) : [];
    if (answer.redirected && isLoginAddress(answer.url)) {
      return {kind: 'session', error: error, confirm: confirm};
    }
    if (status === 401) {
      return {kind: 'session', error: error, confirm: confirm};
    }
    if (status >= 200 && status < 300) {
      // A JSON route that answers with a page was sent somewhere else on the way (the CSRF guard's
      // error page, or a sign-in page the redirect check did not recognise). A 204 holds no page.
      if (!json && status !== 204) {
        return {kind: answer.write ? 'csrf' : 'failed', error: '', confirm: []};
      }
      return {kind: 'ok', error: '', confirm: []};
    }
    if (status === 428 && error === 'confirm' && confirm.length) {
      return {kind: 'confirm', error: error, confirm: confirm};
    }
    if (status === 403) {
      // The workspace's own refusals are JSON, and a missing privilege answers with CARLOS's
      // permission page; any other HTML 403 to a write is the CSRF guard's.
      if (json || answer.denied) {
        return {kind: 'forbidden', error: error, confirm: confirm};
      }
      return {kind: answer.write ? 'csrf' : 'forbidden', error: '', confirm: []};
    }
    if (status === 404) {
      return {kind: 'notFound', error: error, confirm: confirm};
    }
    if (status === 409) {
      return {kind: 'stale', error: error, confirm: confirm};
    }
    if (status === 422) {
      return {kind: 'invalid', error: error, confirm: confirm};
    }
    if (status === 400) {
      return {kind: 'badRequest', error: error, confirm: confirm};
    }
    return {kind: 'failed', error: error, confirm: confirm};
  }

  async function readAnswer(response, write) {
    var contentType = response.headers.get('Content-Type') || '';
    var body = null;
    var denied = false;
    if (/application\/json/i.test(contentType)) {
      try {
        body = await response.json();
      } catch (malformed) {
        if (malformed && malformed.name === 'AbortError') {
          throw malformed;
        }
        if (response.status >= 200 && response.status < 300) {
          throw new WorkspaceError('failed', response.status);
        }
      }
    } else {
      // Read it in any case: an unread body is reported by the browser as an aborted request. The
      // one thing looked for is the permission page's marker (WEB-INF/jsp/error/securityError.jsp).
      try {
        denied = (await response.text()).indexOf('id="carlos-permission-denied"') !== -1;
      } catch (failure) {
        if (failure && failure.name === 'AbortError') {
          throw failure;
        }
        // The status already says what happened.
      }
    }
    var verdict = classify({status: response.status, redirected: response.redirected, url: response.url,
      contentType: contentType, body: body, write: write, denied: denied});
    if (verdict.kind !== 'ok') {
      throw new WorkspaceError(verdict.kind, response.status, verdict.error, verdict.confirm);
    }
    return body;
  }

  /** Sends a request and reads its answer, within a time limit; signal, if any, cancels it sooner. */
  async function exchange(url, options, write, limit, signal) {
    var controller = new root.AbortController();
    var late = false;
    function cancel() {
      controller.abort();
    }
    if (signal && signal.aborted) {
      cancel();
    } else if (signal) {
      signal.addEventListener('abort', cancel, {once: true});
    }
    var timer = root.setTimeout(function () {
      late = true;
      cancel();
    }, limit);
    try {
      var response = await root.fetch(url, Object.assign({signal: controller.signal}, options));
      return await readAnswer(response, write);
    } catch (failure) {
      if (late || !failure || (failure.name !== 'AbortError' && failure.name !== 'WorkspaceError')) {
        throw new WorkspaceError('network', 0);
      }
      throw failure;
    } finally {
      root.clearTimeout(timer);
      if (signal) {
        signal.removeEventListener('abort', cancel);
      }
    }
  }

  /** GETs JSON. The signal cancels it (an AbortError is passed through, not converted). */
  function getJson(url, signal) {
    return exchange(url, {
      method: 'GET',
      credentials: 'same-origin',
      cache: 'no-store',
      headers: {'Accept': 'application/json', 'X-Requested-With': 'XMLHttpRequest'}
    }, false, READ_LIMIT, signal);
  }

  /**
   * Whether a failed write may have been stored all the same: it got no answer, one that could not be
   * read, or a server error, which names no reason: a commit whose own answer was lost ends in a 500,
   * and a gateway puts its 502 or 504 in place of CARLOS's answer. Every other failure is a refusal
   * that stored nothing, a 503 (CARLOS not taking requests) included.
   */
  function unanswered(failure) {
    return !!failure && (failure.kind === 'network' || (failure.kind === 'failed'
      && ((failure.status >= 200 && failure.status < 300) || (failure.status >= 500 && failure.status !== 503))));
  }

  function domReady(doc) {
    if (!doc || doc.readyState !== 'loading') {
      return Promise.resolve();
    }
    return new Promise(function (resolve) {
      doc.addEventListener('DOMContentLoaded', resolve, {once: true});
    });
  }

  /**
   * The page's CSRF token. csrf-token.jspf starts fetching it at DOMContentLoaded and publishes the
   * promise as window.csrfTokenReady (null before then; it rejects when the fetch fails). That fetch
   * has no time limit of its own, so the wait for it has one here: a move counts as under way from
   * its drop, and would otherwise hold up every refresh without a word.
   */
  async function csrfToken(doc) {
    var page = doc || root.document;
    await domReady(page);
    var ready = root.csrfTokenReady;
    if (ready && typeof ready.then === 'function') {
      var timer;
      var limit = new Promise(function (resolve) {
        timer = root.setTimeout(resolve, WRITE_LIMIT);
      });
      try {
        await Promise.race([ready, limit]);
      } catch (unavailable) {
        // Checked below: an empty input is the failure the user is told about.
      } finally {
        root.clearTimeout(timer);
      }
    }
    // The first that carries a value: a page can hold more than one (the menu's forms and the
    // bootstrap input), and an early one may still be empty, as csrfTokenFetch.js allows.
    var token = '';
    var inputs = page.querySelectorAll('input[name="CSRF-TOKEN"]');
    for (var i = 0; i < inputs.length && !token; i++) {
      token = inputs[i].value || '';
    }
    if (!token) {
      throw new WorkspaceError('csrf', 0);
    }
    return token;
  }

  /** What the promise gives, or an AbortError as soon as the signal, if any, cancels the request. */
  function unlessCancelled(promise, signal) {
    if (!signal) {
      return promise;
    }
    return new Promise(function (resolve, reject) {
      function cancel() {
        reject(signal.reason);
      }
      function settle(done) {
        return function (value) {
          signal.removeEventListener('abort', cancel);
          done(value);
        };
      }
      promise.then(settle(resolve), settle(reject));
      if (signal.aborted) {
        cancel();
      } else {
        signal.addEventListener('abort', cancel, {once: true});
      }
    });
  }

  /**
   * POSTs form fields with the CSRF token and returns the JSON answer, null for a 204. The signal, if any, cancels it,
   * the wait for the token included (an AbortError is passed through, not converted).
   */
  async function postForm(url, fields, signal) {
    var token = await unlessCancelled(csrfToken(), signal);
    var body = new URLSearchParams();
    Object.keys(fields || {}).forEach(function (name) {
      var value = fields[name];
      if (value !== null && value !== undefined) {
        body.append(name, String(value));
      }
    });
    return exchange(url, {
      method: 'POST',
      credentials: 'same-origin',
      cache: 'no-store',
      headers: {
        'Accept': 'application/json',
        'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
        'X-Requested-With': 'XMLHttpRequest',
        'CSRF-TOKEN': token
      },
      body: body.toString()
    }, true, WRITE_LIMIT, signal);
  }

  return {
    WorkspaceError: WorkspaceError,
    READ_LIMIT: READ_LIMIT,
    WRITE_LIMIT: WRITE_LIMIT,
    unanswered: unanswered,
    readConfig: readConfig,
    label: label,
    appUrl: appUrl,
    isApplicationUrl: isApplicationUrl,
    classify: classify,
    readAnswer: readAnswer,
    getJson: getJson,
    postForm: postForm,
    csrfToken: csrfToken
  };
});
