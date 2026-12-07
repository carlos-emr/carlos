/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

/*
 * The Photos widget (#4349): a bar with a camera button and a "+" button. The camera opens the
 * webcam in a dialog, takes a still and, once the user keeps it, files it in the chart; "+" picks an
 * image file and files that. Both POST multipart to encounter/chartspace/photo, which stores a
 * "photo" document (ChartSpacePhoto2Action); the Documents box is then reloaded. The camera button
 * appears only where the browser offers a camera API (a secure page; the ChartSpace page's
 * Permissions-Policy allows the camera for this origin), and the browser asks before opening it.
 * The stream is stopped whenever the dialog closes. Nothing here is written as markup.
 */
(function (root) {
  'use strict';

  var ACCEPT = 'image/jpeg,image/png,image/webp';
  var JPEG_QUALITY = 0.9;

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

  function toViewModel(json) {
    var state = json && (json.status === 'OK' || json.status === 'NO_ACCESS') ? json.status : 'ERROR';
    return { state: state, items: [] };
  }

  /**
   * The block API for the layout's Photos widget.
   *
   * @param {string} id   the widget id (w1, w2...)
   * @param {object} opts contextPath, demographicNo, canWrite (decided by the server: _edoc w for the
   *        patient), and onSaved(), called after a photo is filed
   */
  function photoBlock(id, opts) {
    var options = opts || {};

    function upload(blob, name) {
      var doc = root.document;
      var input = doc.querySelector('input[name="CSRF-TOKEN"]');
      var body = new root.FormData();
      body.append('demographicNo', String(options.demographicNo));
      body.append('photo', blob, name);
      var ready = root.csrfTokenReady ? Promise.resolve(root.csrfTokenReady).catch(function () {}) : Promise.resolve();
      return ready.then(function () {
        return root.fetch(options.contextPath + '/encounter/chartspace/photo', {
          method: 'POST',
          credentials: 'same-origin',
          // fetch() is not hijacked by CSRFGuard's script: the token goes in the header itself.
          headers: { 'CSRF-TOKEN': input ? input.value : '', 'X-Requested-With': 'XMLHttpRequest' },
          body: body
        });
      }).then(function (response) {
        if (response.status === 415) {
          throw new Error('type');
        }
        var type = response.headers.get('Content-Type') || '';
        if (!response.ok || type.indexOf('application/json') !== 0) {
          throw new Error('failed');
        }
        return response.json();
      });
    }

    function render(bodyEl, viewModel, i18n) {
      var labels = i18n || {};
      var t = labels.photo || {};
      var doc = root.document;
      while (bodyEl.firstChild) {
        bodyEl.removeChild(bodyEl.firstChild);
      }
      if (viewModel.state !== 'OK') {
        var key = viewModel.state === 'NO_ACCESS' ? 'msgNoAccess' : 'msgError';
        var note = element(doc, 'p', 'cs-state cs-state-' + (viewModel.state === 'NO_ACCESS' ? 'no-access' : 'error'));
        note.appendChild(element(doc, 'span', 'cs-state-text', typeof labels[key] === 'string' ? labels[key] : ''));
        bodyEl.appendChild(note);
        return;
      }
      var bar = element(doc, 'div', 'cs-photo-bar');
      var status = element(doc, 'span', 'cs-photo-status');
      status.setAttribute('role', 'status');
      status.setAttribute('aria-live', 'polite');

      function say(text) {
        status.textContent = text || '';
      }

      function file(blob, name) {
        say(t.saving);
        return upload(blob, name).then(function () {
          say(t.saved);
          if (typeof options.onSaved === 'function') {
            options.onSaved();
          }
        }).catch(function (error) {
          say(error && error.message === 'type' ? t.wrongType : t.failed);
          throw error;
        });
      }

      if (hasCamera()) {
        var camera = element(doc, 'button', 'btn btn-sm btn-outline-secondary cs-photo-camera', '📷');
        camera.setAttribute('type', 'button');
        camera.setAttribute('title', t.take || '');
        camera.setAttribute('aria-label', t.take || '');
        camera.addEventListener('click', function () {
          openCamera(doc, t, say, file);
        });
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
      bar.appendChild(add);
      bar.appendChild(picker);
      bar.appendChild(status);
      bodyEl.appendChild(bar);
    }

    return {
      id: id,
      toViewModel: toViewModel,
      load: function () {
        return Promise.resolve({ status: options.canWrite ? 'OK' : 'NO_ACCESS' });
      },
      render: render
    };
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
      still.toBlob(function (blob) {
        if (!blob) {
          keep.disabled = false;
          message.textContent = t.failed || '';
          return;
        }
        file(blob, 'photo.jpg').then(function () {
          dialog.close();
        }).catch(function () {
          keep.disabled = false;
          message.textContent = t.failed || '';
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

  var api = { ACCEPT: ACCEPT, photoBlock: photoBlock, toViewModel: toViewModel, hasCamera: hasCamera };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.photoBlock = photoBlock;
  }
})(typeof window !== 'undefined' ? window : this);
