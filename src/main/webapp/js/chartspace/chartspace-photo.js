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
 * The Photos widget (#4349): the patient's photos in the box, under a bar with a camera button and
 * a "+" button. The newest photo is shown large, with the others (up to twelve in all, newest
 * first) as thumbnails below it; choosing a thumbnail shows it large, and the large one opens the
 * document. The photos come from the widget's block (PhotoWidgetType: the patient's "photo"
 * documents) and are drawn by the legacy document display, which checks access and audits each view.
 *
 * The camera opens the webcam in a dialog, takes a still and, once the user keeps it, files it in
 * the chart; "+" picks an image file and files that. Both POST multipart to
 * encounter/chartspace/photo, which stores a "photo" document (ChartSpacePhoto2Action); the widget
 * and the Documents box are then reloaded, so the new photo shows here first and in Documents.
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
   * The block's view model: its photos (title, date, path). A provider who may add photos gets the
   * box even before the patient has any (state OK, no photos), so the bar is there to add the first;
   * one who may only look gets EMPTY, and the box is tucked away like any empty box.
   *
   * @param {*} json     the block's answer (RowBlockDto)
   * @param {boolean} canWrite whether the bar is shown
   */
  function toViewModel(json, canWrite) {
    var status = json && json.status;
    if (status === 'NO_ACCESS' || status === 'ERROR' || (status !== 'OK' && status !== 'EMPTY')) {
      return { state: status === 'NO_ACCESS' ? 'NO_ACCESS' : 'ERROR', items: [] };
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
   * The block API for the layout's Photos widget.
   *
   * @param {string} id   the widget id (w1, w2...)
   * @param {object} opts contextPath, demographicNo, canWrite (decided by the server: _edoc w for the
   *        patient), and onSaved(), called after a photo is filed
   */
  function photoBlock(id, opts) {
    var options = opts || {};
    // Kept across renders: a reload after a save draws the box again, and "Photo saved" stays.
    var lastMessage = '';
    // The large photo now drawn, if any: what wantRows measures and fitTo scales.
    var shownImage = null;

    /** The box's height other than the large photo's: the bar, the caption and the thumbnails. */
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
      var contextPath = typeof options.contextPath === 'string' ? options.contextPath : '';
      shownImage = null;
      var bar = element(doc, 'div', 'cs-photo-bar');
      var status = element(doc, 'span', 'cs-photo-status', lastMessage);
      status.setAttribute('role', 'status');
      status.setAttribute('aria-live', 'polite');

      function say(text) {
        lastMessage = text || '';
        status.textContent = lastMessage;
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
      if (options.canWrite) {
        bodyEl.appendChild(bar);
      }
      if (viewModel.items.length) {
        var shown = gallery(doc, viewModel.items, contextPath, t, resized);
        shownImage = shown.image;
        bodyEl.appendChild(shown.holder);
      }
    }

    return {
      id: id,
      // Loads through the shared block request, so the page may ask for it together with others.
      batchable: true,
      toViewModel: function (json) {
        return toViewModel(json, !!options.canWrite);
      },
      load: function (contextPath, demographicNo, fetchImpl, fetchOptions) {
        return fetchBlock(contextPath, id, demographicNo, fetchImpl, fetchOptions);
      },
      render: render,
      wantRows: wantRows,
      fitTo: fitTo
    };
  }

  function caption(item) {
    return item.title + (item.date ? ' \u00b7 ' + item.date : '');
  }

  /**
   * The photos: the first large (a link that opens the document in a new tab), the rest as
   * thumbnail buttons that show their photo large. Thumbnails load only as they come into view.
   *
   * @param {function()} onLoad called when the large photo has loaded, so the box is sized to it
   * @return {{holder: Element, image: Element}} the photos, and the large photo's image
   */
  function gallery(doc, items, contextPath, t, onLoad) {
    var holder = element(doc, 'div', 'cs-photos');
    var link = element(doc, 'a', 'cs-photo-main');
    link.setAttribute('target', '_blank');
    link.setAttribute('rel', 'noopener');
    var big = element(doc, 'img', 'cs-photo-img');
    big.setAttribute('decoding', 'async');
    // Its proportions are known once it has loaded: the box is sized again.
    big.addEventListener('load', function () {
      onLoad();
    });
    link.appendChild(big);
    var label = element(doc, 'p', 'cs-photo-caption');
    holder.appendChild(link);
    holder.appendChild(label);
    var thumbs = element(doc, 'div', 'cs-photo-thumbs');
    var buttons = [];

    function show(index) {
      var item = items[index];
      link.setAttribute('href', contextPath + item.path);
      link.setAttribute('title', (t.open || '') + ': ' + caption(item));
      big.setAttribute('src', contextPath + item.path);
      big.setAttribute('alt', caption(item));
      label.textContent = caption(item);
      buttons.forEach(function (button, at) {
        button.setAttribute('aria-pressed', at === index ? 'true' : 'false');
      });
    }

    if (items.length > 1) {
      items.forEach(function (item, index) {
        var button = element(doc, 'button', 'cs-photo-thumb');
        button.setAttribute('type', 'button');
        button.setAttribute('title', caption(item));
        button.setAttribute('aria-label', caption(item));
        var img = element(doc, 'img');
        img.setAttribute('src', contextPath + item.path);
        img.setAttribute('alt', '');
        img.setAttribute('loading', 'lazy');
        img.setAttribute('decoding', 'async');
        button.appendChild(img);
        button.addEventListener('click', function () {
          show(index);
        });
        buttons.push(button);
        thumbs.appendChild(button);
      });
      holder.appendChild(thumbs);
    }
    show(0);
    return { holder: holder, image: big };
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

  var api = { ACCEPT: ACCEPT, MIN_PHOTO_PX: MIN_PHOTO_PX, DEFAULT_PHOTO_PX: DEFAULT_PHOTO_PX, photoBlock: photoBlock, toViewModel: toViewModel, hasCamera: hasCamera, safePath: safePath };

  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  } else {
    root.ChartSpace = root.ChartSpace || {};
    root.ChartSpace.photoBlock = photoBlock;
  }
})(typeof window !== 'undefined' ? window : this);
