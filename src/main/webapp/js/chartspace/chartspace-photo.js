/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * The Photo widget (#4349): one photo of the patient in the box, under a bar with a camera button
 * and a "+" button; the photo opens its document. It is the newest photo the widget filed
 * (PhotoWidgetType), drawn by the legacy document display, which checks access and audits each
 * view. A new photo replaces it in the box; the earlier ones stay in the chart's documents.
 *
 * The camera opens the webcam in a dialog, takes a still and, once the user keeps it, files it in
 * the chart; "+" picks an image file and files that. Both POST multipart to
 * encounter/chartspace/photo, which stores a "photo" document (ChartSpacePhotoController); the widget
 * and the Documents box are then reloaded, so the new photo shows here and in Documents.
 *
 * Size: the box shares its column's height like any box (chartspace.js). It asks for the rows the
 * shown photo would like at the column's width (wantRows) and scales the photo, keeping its
 * proportions, to the height it gets (fitTo); when a photo loads or another is chosen, the page
 * fits again (onResize). The camera button
 * appears only where the browser offers a camera API (a secure page; the ChartSpace page's
 * Permissions-Policy allows the camera for this origin), and the browser asks before opening it.
 * The stream is stopped whenever the dialog closes. Nothing here is written as markup.
 */
(function (root) {
  'use strict';

  var ACCEPT = 'image/jpeg,image/png,image/webp';
  var JPEG_QUALITY = 0.9;
  var UPLOAD_TIMEOUT_MS = 60000;
  // The photo's height before it has loaded (its proportions unknown), and the least it is drawn at
  // however little room the box gets.
  var DEFAULT_PHOTO_PX = 216;
  var MIN_PHOTO_PX = 54;

  function element(doc, tag, className, content) {
    var el = doc.createElement(tag);
    if (className) {
      el.className = className;
    }
    if (content !== undefined) {
      el.textContent = content;
    }
    return el;
  }

  function hasCamera() {
    var media = root.navigator && root.navigator.mediaDevices;
    return !!(media && typeof media.getUserMedia === 'function');
  }

  var fetchBlock = typeof module === 'object' && module.exports
    ? require('./chartspace-block-fetch.js').fetchBlock
    : function () { return root.ChartSpace.fetchBlock.apply(null, arguments); };

  /** Only the server's own document links are drawn: a path within the application. */
  function safePath(path) {
    return typeof path === 'string' && /^\/documentManager\/ManageDocument\?/.test(path) ? path : '';
  }

  /**
   * The block's view model: its photo (title, date, path), at most one. A provider who may add photos gets the
   * box even before the patient has any (state OK, no photos), so the bar is there to add the first;
   * one who may only look gets EMPTY, and the box is tucked away like any empty box.
   *
   * @param {*} json     the block's answer (RowBlockDto)
   * @param {boolean} canWrite whether the bar is shown
   */
  function toViewModel(json, canWrite) {
    var status = json && json.status;
    if (status === 'NO_ACCESS' || status === 'CHANGED') {
      // CHANGED: the widget this box was built from is not one the server still has (chartspace.js).
      return { state: status, items: [] };
    }
    if (status !== 'OK' && status !== 'EMPTY') {
      return { state: 'ERROR', items: [] };
    }
    var items = (status === 'OK' && Array.isArray(json.items) ? json.items : []).map(function (item) {
      return {
        title: typeof item.title === 'string' ? item.title : '',
        date: typeof item.date === 'string' ? item.date : '',
        path: safePath(item.path)
      };
    }).filter(function (item) {
      return item.path;
    });
    return { state: items.length || canWrite ? 'OK' : 'EMPTY', items: items };
  }

  /**
   * The block API for the layout's Photo widget.
   *
   * @param {string} id   the widget id (w1, w2...)
   * @param {object} opts contextPath, demographicNo, canWrite (decided by the server: _edoc w for the
   *        patient), and onSaved(), called after a photo is filed
   */
  function photoBlock(id, opts) {
    var options = opts || {};
    // Kept across renders: a reload after a save draws the box again, and "Photo saved" stays.
    var lastMessage = '';
    var status = null;
    // The large photo now drawn, if any: what wantRows measures and fitTo scales.
    var shownImage = null;
    // A photo being sent: a second one waits until it has settled, or a slow save chosen twice
    // would file the photo twice. Kept across renders, as the buttons of the latest render are.
    var uploading = false;
    var buttons = [];

    /** The box's height other than the photo's: the bar and the caption. */
    function othersPx(bodyEl) {
      if (!bodyEl || !bodyEl.getBoundingClientRect || !shownImage || !shownImage.getBoundingClientRect) {
        return 0;
      }
      return Math.max(0, bodyEl.getBoundingClientRect().height - shownImage.getBoundingClientRect().height);
    }

    /**
     * The rows the box would like: everything but the photo, and the photo at the box's width in
     * its own proportions (a default height until it has loaded). 0 without photos: the bar alone
     * keeps its own height.
     */
    function wantRows(bodyEl, rowPx) {
      if (!shownImage || !(rowPx > 0)) {
        return 0;
      }
      var width = shownImage.clientWidth || 0;
      var photo = shownImage.naturalWidth > 0 && width > 0
        ? width * shownImage.naturalHeight / shownImage.naturalWidth : DEFAULT_PHOTO_PX;
      return (othersPx(bodyEl) + Math.max(MIN_PHOTO_PX, photo)) / rowPx;
    }

    /** Scales the photo so the box's body fits px (Infinity: as large as the box's width allows). */
    function fitTo(bodyEl, px) {
      if (!shownImage || !shownImage.style) {
        return;
      }
      shownImage.style.maxHeight = px === Infinity ? 'none'
        : Math.max(MIN_PHOTO_PX, Math.floor(px - othersPx(bodyEl))) + 'px';
    }

    function resized() {
      if (typeof options.onResize === 'function') {
        options.onResize();
      }
    }

    /**
     * The CSRF token for the upload. The page's own token request (csrf-token.jspf) is waited for;
     * when it failed, the token is asked for again, within a time limit (carlosEnsureCsrfParam),
     * so a retry once the network is back is not sent with the same empty token and refused.
     */
    function csrfToken(doc) {
      var ready = root.csrfTokenReady ? Promise.resolve(root.csrfTokenReady).catch(function () {}) : Promise.resolve();
      return ready.then(function () {
        if (typeof root.carlosEnsureCsrfParam !== 'function') {
          var input = doc.querySelector('input[name="CSRF-TOKEN"]');
          return input ? input.value : '';
        }
        return root.carlosEnsureCsrfParam(new root.URLSearchParams(), options.contextPath).then(function (params) {
          return params.get('CSRF-TOKEN');
        });
      });
    }

    function upload(blob, name) {
      var doc = root.document;
      var body = new root.FormData();
      body.append('demographicNo', String(options.demographicNo));
      body.append('photo', blob, name);
      return csrfToken(doc).then(function (token) {
        // A browser can replay this POST on a dropped connection. Each user choice gets a
        // fresh ID, which stays the same on a transport retry of that particular request.
        var bytes = root.crypto.getRandomValues(new Uint8Array(16));
        var uploadId = Array.from(bytes, function (byte) {
          return byte.toString(16).padStart(2, '0');
        }).join('');
        return root.fetch(options.contextPath + '/encounter/chartspace/photo', {
          method: 'POST',
          credentials: 'same-origin',
          // fetch() is not hijacked by CSRFGuard's script: the token goes in the header itself.
          headers: { 'CSRF-TOKEN': token, 'X-Requested-With': 'XMLHttpRequest', 'X-ChartSpace-Upload': uploadId },
          body: body
        }).then(confirmUpload, unconfirmed);
      });
    }

    // Once the POST starts the document may be stored even if the reply never reaches us.
    function unconfirmed() {
      throw new Error('unknown');
    }

    function confirmUpload(response) {
      // 415: not a JPEG, PNG or WebP image; 413: over the size limit. The same message names both
      // the accepted types and the limit, so the provider knows not to send the same file again.
      if (response.status === 415 || response.status === 413) {
        throw new Error('type');
      }
      // 422: the image's metadata (location, device, time) could not be removed, so it was refused
      // rather than filed with them; nothing was stored.
      if (response.status === 422) {
        throw new Error('unreadable');
      }
      // Request errors that reject the upload before the action can store the document (404: no
      // such patient).
      if ([400, 401, 403, 404, 405].indexOf(response.status) !== -1) {
        throw new Error('failed');
      }
      var type = response.headers.get('Content-Type') || '';
      if (!response.ok || type.indexOf('application/json') !== 0) {
        throw new Error('unknown');
      }
      return response.json().then(function (receipt) {
        if (!receipt || !Number.isSafeInteger(receipt.id) || receipt.id <= 0) {
          throw new Error('unknown');
        }
      }, unconfirmed);
    }

    function render(bodyEl, viewModel, i18n) {
      var labels = i18n || {};
      var t = labels.photo || {};
      var doc = root.document;
      while (bodyEl.firstChild) {
        bodyEl.removeChild(bodyEl.firstChild);
      }
      if (viewModel.state !== 'OK') {
        var key = { NO_ACCESS: 'msgNoAccess', CHANGED: 'msgChanged' }[viewModel.state] || 'msgError';
        var note = element(doc, 'p', 'cs-state cs-state-'
          + ({ NO_ACCESS: 'no-access', CHANGED: 'changed' }[viewModel.state] || 'error'));
        note.appendChild(element(doc, 'span', 'cs-state-text', typeof labels[key] === 'string' ? labels[key] : ''));
        bodyEl.appendChild(note);
        return;
      }
      var contextPath = typeof options.contextPath === 'string' ? options.contextPath : '';
      shownImage = null;
      if (options.sample) {
        // The template editor's made-up patient: where the photo would be, with no image to load
        // and nothing to file it in.
        var frame = element(doc, 'div', 'cs-photos');
        frame.appendChild(element(doc, 'div', 'cs-photo-sample', t.sample || ''));
        bodyEl.appendChild(frame);
        return;
      }
      var bar = element(doc, 'div', 'cs-photo-bar');
      status = element(doc, 'span', 'cs-photo-status', lastMessage);
      status.setAttribute('role', 'status');
      status.setAttribute('aria-live', 'polite');

      function say(text) {
        lastMessage = text || '';
        status.textContent = lastMessage;
      }

      function file(blob, name) {
        if (uploading) {
          return Promise.reject(new Error('busy'));
        }
        uploading = true;
        enable(false);
        say(t.saving);
        var timer;
        var uncertain = false;
        function markUncertain() {
          if (uncertain) {
            return;
          }
          uncertain = true;
          say(t.unknown);
          if (typeof options.onUncertain === 'function') {
            options.onUncertain();
          }
        }
        var deadline = new Promise(function (_, reject) {
          timer = (root.setTimeout || setTimeout)(function () {
            reject(new Error('unknown'));
            markUncertain();
          }, UPLOAD_TIMEOUT_MS);
        });
        var request = upload(blob, name).then(function () {
          uploading = false;
          enable(true);
          say(t.saved);
          if (typeof options.onSaved === 'function') {
            options.onSaved();
          }
        }, function (error) {
          if (error && error.message === 'unknown') {
            // Keep the controls locked across redraws so a retry cannot file a duplicate.
            markUncertain();
            throw error;
          }
          uploading = false;
          enable(true);
          say(refusal(t, error));
          throw error;
        });
        return Promise.race([request, deadline]).finally(function () {
          (root.clearTimeout || clearTimeout)(timer);
        });
      }

      function enable(on) {
        buttons.forEach(function (button) {
          button.disabled = !on;
        });
      }
      buttons = [];

      if (hasCamera()) {
        var camera = element(doc, 'button', 'btn btn-sm btn-outline-secondary cs-photo-camera', '📷');
        camera.setAttribute('type', 'button');
        camera.setAttribute('title', t.take || '');
        camera.setAttribute('aria-label', t.take || '');
        camera.addEventListener('click', function () {
          openCamera(doc, t, say, file);
        });
        camera.disabled = uploading;
        buttons.push(camera);
        bar.appendChild(camera);
      }

      var picker = element(doc, 'input', 'cs-photo-file');
      picker.setAttribute('type', 'file');
      picker.setAttribute('accept', ACCEPT);
      picker.hidden = true;
      picker.addEventListener('change', function () {
        var chosen = picker.files && picker.files[0];
        picker.value = '';
        if (chosen) {
          file(chosen, chosen.name || 'photo').catch(function () {});
        }
      });
      var add = element(doc, 'button', 'btn btn-sm btn-outline-secondary cs-photo-add', '+');
      add.setAttribute('type', 'button');
      add.setAttribute('title', t.upload || '');
      add.setAttribute('aria-label', t.upload || '');
      add.addEventListener('click', function () {
        picker.click();
      });
      add.disabled = uploading;
      buttons.push(add);
      bar.appendChild(add);
      bar.appendChild(picker);
      bar.appendChild(status);
      if (options.canWrite) {
        bodyEl.appendChild(bar);
      }
      if (viewModel.items.length) {
        var shown = single(doc, viewModel.items[0], contextPath, t, resized);
        shownImage = shown.image;
        bodyEl.appendChild(shown.holder);
      }
    }

    return {
      id: id,
      // Loads through the shared block request, so the page may ask for it together with others.
      batchable: true,
      toViewModel: function (json) {
        // The template editor's placeholder is always shown, as a photo would be.
        return options.sample ? { state: 'OK', items: [] } : toViewModel(json, !!options.canWrite);
      },
      load: function (contextPath, demographicNo, fetchImpl, fetchOptions) {
        return fetchBlock(contextPath, id, demographicNo, fetchImpl, fetchOptions);
      },
      render: render,
      wantRows: wantRows,
      fitTo: fitTo
    };
  }

  /**
   * The message for an upload the server refused without storing it.
   *
   * @param {Object} t the photo labels
   * @param {Error} error the refusal, as confirmUpload names it
   * @return {string} the label to show
   */
  function refusal(t, error) {
    var reason = error && error.message;
    if (reason === 'type') {
      return t.wrongType || t.failed || '';
    }
    if (reason === 'unreadable') {
      return t.unreadable || t.failed || '';
    }
    return t.failed || '';
  }

  function caption(item) {
    return item.title + (item.date ? ' \u00b7 ' + item.date : '');
  }

  /**
   * The photo: a link that opens the document in a new tab, and its caption.
   *
   * @param {function()} onLoad called when the photo has loaded, so the box is sized to it
   * @return {{holder: Element, image: Element}} the photo, and its image
   */
  function single(doc, item, contextPath, t, onLoad) {
    var holder = element(doc, 'div', 'cs-photos');
    var link = element(doc, 'a', 'cs-photo-main');
    link.setAttribute('target', '_blank');
    link.setAttribute('rel', 'noopener');
    link.setAttribute('href', contextPath + item.path);
    link.setAttribute('title', (t.open || '') + ': ' + caption(item));
    var image = element(doc, 'img', 'cs-photo-img');
    image.setAttribute('decoding', 'async');
    // Its proportions are known once it has loaded: the box is sized again.
    image.addEventListener('load', function () {
      onLoad();
    });
    image.setAttribute('src', contextPath + item.path);
    image.setAttribute('alt', caption(item));
    link.appendChild(image);
    holder.appendChild(link);
    holder.appendChild(element(doc, 'p', 'cs-photo-caption', caption(item)));
    return { holder: holder, image: image };
  }

  /** The webcam dialog: live view, then the still with Save / Retake. */
  function openCamera(doc, t, say, file) {
    var dialog = element(doc, 'dialog', 'cs-dialog cs-camera');
    dialog.setAttribute('aria-label', t.take || '');
    var video = element(doc, 'video', 'cs-camera-view');
    video.setAttribute('autoplay', '');
    video.setAttribute('playsinline', '');
    video.muted = true;
    var still = element(doc, 'canvas', 'cs-camera-view');
    still.hidden = true;
    var message = element(doc, 'p', 'cs-camera-msg');
    message.setAttribute('role', 'status');
    var actions = element(doc, 'div', 'cs-dialog-actions');
    var snap = element(doc, 'button', 'btn btn-sm btn-primary', t.snap || '');
    var keep = element(doc, 'button', 'btn btn-sm btn-primary', t.keep || '');
    var retake = element(doc, 'button', 'btn btn-sm btn-outline-secondary', t.retake || '');
    var cancel = element(doc, 'button', 'btn btn-sm btn-outline-secondary', t.cancel || '');
    [snap, keep, retake, cancel].forEach(function (b) {
      b.setAttribute('type', 'button');
    });
    keep.hidden = true;
    retake.hidden = true;
    snap.disabled = true;
    actions.appendChild(snap);
    actions.appendChild(keep);
    actions.appendChild(retake);
    actions.appendChild(cancel);
    dialog.appendChild(video);
    dialog.appendChild(still);
    dialog.appendChild(message);
    dialog.appendChild(actions);
    doc.body.appendChild(dialog);
    var stream = null;

    function stop() {
      if (stream) {
        stream.getTracks().forEach(function (track) {
          track.stop();
        });
        stream = null;
      }
    }

    function showLive(live) {
      video.hidden = !live;
      still.hidden = live;
      snap.hidden = !live;
      keep.hidden = live;
      retake.hidden = live;
    }

    dialog.addEventListener('close', function () {
      stop();
      if (dialog.parentNode) {
        dialog.parentNode.removeChild(dialog);
      }
    });
    cancel.addEventListener('click', function () {
      dialog.close();
    });
    snap.addEventListener('click', function () {
      still.width = video.videoWidth;
      still.height = video.videoHeight;
      still.getContext('2d').drawImage(video, 0, 0, still.width, still.height);
      showLive(false);
    });
    retake.addEventListener('click', function () {
      showLive(true);
    });
    keep.addEventListener('click', function () {
      keep.disabled = true;
      retake.disabled = true;
      snap.disabled = true;
      still.toBlob(function (blob) {
        if (!dialog.open) {
          return; // Cancel was pressed while the still was being encoded: nothing is filed
        }
        if (!blob) {
          keep.disabled = false;
          retake.disabled = false;
          snap.disabled = false;
          message.textContent = t.failed || '';
          return;
        }
        // From here the photo is sent: closing the dialog no longer takes it back, so the dialog
        // says so, and its Cancel becomes Close.
        message.textContent = t.savingContinues || t.saving || '';
        cancel.textContent = t.close || t.cancel || '';
        file(blob, 'photo.jpg').then(function () {
          dialog.close();
        }).catch(function (error) {
          if (error.message === 'unknown') {
            dialog.close();
            return;
          }
          keep.disabled = false;
          retake.disabled = false;
          snap.disabled = false;
          cancel.textContent = t.cancel || '';
          message.textContent = refusal(t, error);
        });
      }, 'image/jpeg', JPEG_QUALITY);
    });

    dialog.showModal();
    // A message left by an earlier try (no camera, a failed save) no longer applies.
    say('');
    message.textContent = t.cameraStarting || '';
    root.navigator.mediaDevices.getUserMedia({ video: true, audio: false }).then(function (media) {
      if (!dialog.open) {
        media.getTracks().forEach(function (track) {
          track.stop();
        });
        return;
      }
      stream = media;
      // A still needs the picture's size, known once the stream has started.
      video.addEventListener('loadedmetadata', function () {
        snap.disabled = false;
        message.textContent = '';
      });
      video.srcObject = media;
    }).catch(function () {
      // Refused by the user or the browser, or no camera: the "+" button still works.
      message.textContent = t.noCamera || '';
      say(t.noCamera);
    });
  }

  var api = { ACCEPT: ACCEPT, MIN_PHOTO_PX: MIN_PHOTO_PX, DEFAULT_PHOTO_PX: DEFAULT_PHOTO_PX, photoBlock: photoBlock, toViewModel: toViewModel, hasCamera: hasCamera, safePath: safePath };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.photoBlock = photoBlock;
  }
})(typeof window !== 'undefined' ? window : this);
