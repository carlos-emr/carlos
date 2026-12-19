/*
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

/* Clean-room split document viewer controller with plugin-free HTML5 Canvas 2D rotation. */
var selected = [];
var splitSaveController = null;

window.popup = function (height, width, url, name) {
    var features = 'height=' + height + ',width=' + width
        + ',location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0';
    var popupWin = window.open(url, name, features);
    if (popupWin && typeof popupWin.focus === 'function') {
        popupWin.focus();
    }
    return popupWin;
};

(function (window, document, $) {
    'use strict';

    var SVG_NS = 'http://www.w3.org/2000/svg';
    var SHA256_HEX = /^[0-9a-f]{64}$/;
    var MAX_SAFE_DOC_ID = 2147483647;

    var pinnedToken = '';
    var pinnedRevision = '';

    function getMessages() {
        var m = window.CarlosDocumentMutationMessages || {};
        return {
            sourceChanged: m.sourceChanged || 'The document changed. Reload it and check the pages before trying again.',
            sourceUnavailable: m.sourceUnavailable || 'The document version could not be verified. Reload it before making changes.',
            pending: m.pending || 'Saving document changes.',
            waiting: m.waiting || 'Waiting for document capacity. Changes will continue automatically.',
            cancel: m.cancel || 'Cancel waiting',
            cancelled: m.cancelled || 'Waiting cancelled. No document changes were accepted.',
            rejected: m.rejected || 'The document change was not accepted. Check the selection and try again.',
            uncertain: m.uncertain || 'The document change could not be confirmed. Check the document before trying again.',
            saved: m.saved || 'Document changes saved.'
        };
    }

    function createSvgIcon(pathData) {
        var svg = document.createElementNS(SVG_NS, 'svg');
        svg.setAttribute('viewBox', '0 0 16 16');
        svg.setAttribute('width', '14');
        svg.setAttribute('height', '14');
        svg.setAttribute('aria-hidden', 'true');
        svg.setAttribute('focusable', 'false');
        var path = document.createElementNS(SVG_NS, 'path');
        path.setAttribute('fill', 'currentColor');
        path.setAttribute('d', pathData);
        svg.appendChild(path);
        return svg;
    }

    function isLocked() {
        return Boolean(splitSaveController && splitSaveController.isLocked());
    }

    function clearSelection() {
        for (var i = 0; i < selected.length; i++) {
            selected[i].classList.remove('selected');
        }
        selected.length = 0;
    }

    function selectWrapper(wrapper, additive) {
        if (isLocked() || !wrapper) {
            return;
        }
        if (!additive) {
            clearSelection();
            wrapper.classList.add('selected');
            selected.push(wrapper);
            return;
        }
        var existingIdx = selected.indexOf(wrapper);
        if (existingIdx >= 0) {
            wrapper.classList.remove('selected');
            selected.splice(existingIdx, 1);
        } else {
            wrapper.classList.add('selected');
            selected.push(wrapper);
        }
    }

    function rotateWrapperClockwise(wrapper) {
        if (isLocked() || !wrapper) {
            return;
        }
        var visual = wrapper.querySelector('canvas.page, img.page, canvas, img');
        if (!visual) {
            return;
        }
        var isImage = visual.tagName === 'IMG';
        if (isImage && (!visual.complete || !visual.naturalWidth || !visual.naturalHeight)) {
            return;
        }

        var srcW = isImage ? visual.naturalWidth : visual.width;
        var srcH = isImage ? visual.naturalHeight : visual.height;
        if (!srcW || !srcH) {
            return;
        }

        var prevAngle = Number(typeof visual.angle === 'number' ? visual.angle : (wrapper.getAttribute('rotate') || 0));
        if (!Number.isFinite(prevAngle)) {
            prevAngle = 0;
        }
        var nextAngle = (prevAngle + 90) % 360;

        var canvas = document.createElement('canvas');
        canvas.className = 'page';
        canvas.width = srcH;
        canvas.height = srcW;
        canvas.angle = nextAngle;

        var ctx2d = canvas.getContext('2d');
        if (!ctx2d) {
            return;
        }
        ctx2d.translate(canvas.width / 2, canvas.height / 2);
        ctx2d.rotate(Math.PI / 2);
        ctx2d.drawImage(visual, -srcW / 2, -srcH / 2, srcW, srcH);

        if (window.CarlosDocumentImages && typeof window.CarlosDocumentImages.retain === 'function') {
            window.CarlosDocumentImages.retain(visual, canvas);
        }
        wrapper.setAttribute('rotate', String(nextAngle));
        visual.parentNode.replaceChild(canvas, visual);
    }

    function openZoomDialog(wrapper) {
        if (!wrapper) {
            return;
        }
        var visual = wrapper.querySelector('canvas.page, img.page, canvas, img');
        if (!visual) {
            return;
        }

        var previewNode;
        if (visual.tagName === 'CANVAS') {
            previewNode = document.createElement('canvas');
            previewNode.width = visual.width;
            previewNode.height = visual.height;
            previewNode.angle = visual.angle;
            previewNode.className = 'split-zoom-media';
            var previewCtx = previewNode.getContext('2d');
            if (previewCtx) {
                previewCtx.drawImage(visual, 0, 0);
            }
        } else {
            if (!visual.complete || !visual.naturalWidth) {
                return;
            }
            previewNode = document.createElement('img');
            previewNode.src = visual.src;
            previewNode.alt = visual.alt || 'Page preview';
            previewNode.className = 'split-zoom-media';
        }

        if (window.CarlosDocumentImages && typeof window.CarlosDocumentImages.retain === 'function') {
            window.CarlosDocumentImages.retain(visual, previewNode);
        }

        var dialogHost = document.createElement('div');
        dialogHost.className = 'split-zoom-dialog';
        dialogHost.appendChild(previewNode);
        document.body.appendChild(dialogHost);

        var numEl = wrapper.querySelector('span.num');
        var pageLabel = numEl ? ('Page ' + numEl.textContent.trim()) : 'Page Preview';

        $(dialogHost).dialog({
            modal: true,
            title: pageLabel,
            width: Math.min(900, Math.max(480, window.innerWidth - 80)),
            height: Math.min(780, Math.max(420, window.innerHeight - 80)),
            close: function () {
                $(this).dialog('destroy').remove();
            }
        });
    }

    function moveBuilderItem(wrapper, direction) {
        if (isLocked() || !wrapper) {
            return;
        }
        var item = wrapper.closest('li');
        var builder = document.getElementById('builder');
        if (!item || item.parentNode !== builder) {
            return;
        }
        if (direction < 0 && item.previousElementSibling) {
            builder.insertBefore(item, item.previousElementSibling);
        } else if (direction > 0 && item.nextElementSibling) {
            builder.insertBefore(item.nextElementSibling, item);
        }
    }

    function createJogButton(label, pathData, handler) {
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'jog-btn';
        btn.setAttribute('aria-label', label);
        btn.setAttribute('title', label);
        btn.appendChild(createSvgIcon(pathData));
        btn.addEventListener('click', function (event) {
            event.stopPropagation();
            if (isLocked()) {
                return;
            }
            handler();
        });
        return btn;
    }

    function wrapPickerPages() {
        var images = document.querySelectorAll('#picker img.page');
        for (var i = 0; i < images.length; i++) {
            var img = images[i];
            var li = img.parentNode;
            if (!li || li.tagName !== 'LI') {
                continue;
            }
            var wrapper = document.createElement('div');
            wrapper.setAttribute('rotate', '0');
            wrapper.className = 'split-page-card';

            var numBadge = document.createElement('span');
            numBadge.className = 'num';
            numBadge.textContent = String(i + 1);

            var controls = document.createElement('div');
            controls.className = 'jog-control';
            controls.appendChild(createJogButton(
                'Move page earlier',
                'M10.5 3.5L6 8l4.5 4.5-1.06 1.06L3.88 8l5.56-5.56L10.5 3.5z',
                (function (w) { return function () { moveBuilderItem(w, -1); }; })(wrapper)));
            controls.appendChild(createJogButton(
                'Move page later',
                'M5.5 3.5L10 8l-4.5 4.5 1.06 1.06L12.12 8 6.56 2.44 5.5 3.5z',
                (function (w) { return function () { moveBuilderItem(w, 1); }; })(wrapper)));
            controls.appendChild(createJogButton(
                'Rotate page 90 degrees clockwise',
                'M13.5 2.5v4h-4l1.55-1.55A4.5 4.5 0 1 0 12.4 9h1.52A6 6 0 1 1 12.1 3.9L13.5 2.5z',
                (function (w) { return function () { rotateWrapperClockwise(w); }; })(wrapper)));

            wrapper.addEventListener('click', (function (w) {
                return function (event) {
                    selectWrapper(w, Boolean(event.shiftKey));
                };
            })(wrapper));
            wrapper.addEventListener('dblclick', (function (w) {
                return function (event) {
                    event.stopPropagation();
                    openZoomDialog(w);
                };
            })(wrapper));

            li.insertBefore(wrapper, img);
            wrapper.appendChild(img);
            wrapper.appendChild(numBadge);
            wrapper.appendChild(controls);
        }
    }

    function readCurrentCsrfToken() {
        var input = document.querySelector('input[name="CSRF-TOKEN"]');
        return input ? input.value : '';
    }

    function readCurrentRevision() {
        var input = document.getElementById('splitSourceRevision');
        return input ? input.value.trim() : '';
    }

    function initSplitController() {
        var toolsContainer = document.getElementById('pickertoolscontainer');
        var builder = document.getElementById('builder');
        var messages = getMessages();

        var statusEl = document.createElement('div');
        statusEl.id = 'split-save-status';
        statusEl.setAttribute('role', 'status');
        statusEl.setAttribute('aria-live', 'polite');

        var cancelBtn = document.createElement('button');
        cancelBtn.id = 'split-save-cancel';
        cancelBtn.type = 'button';
        cancelBtn.hidden = true;
        cancelBtn.textContent = messages.cancel;

        if (toolsContainer) {
            toolsContainer.appendChild(statusEl);
            toolsContainer.appendChild(cancelBtn);
        }

        function setStatus(role, text) {
            statusEl.setAttribute('role', role);
            statusEl.textContent = text || '';
        }

        function setToolbarDisabled(locked) {
            var items = document.querySelectorAll('#pickertools li:not(#tool_done)');
            for (var i = 0; i < items.length; i++) {
                if (locked) {
                    items[i].setAttribute('aria-disabled', 'true');
                } else {
                    items[i].removeAttribute('aria-disabled');
                }
            }
        }

        var factory = window.CarlosDocumentMutation;
        splitSaveController = factory.create({
            beforeSend: function () {
                return Boolean(pinnedToken)
                    && readCurrentCsrfToken() === pinnedToken
                    && SHA256_HEX.test(pinnedRevision)
                    && readCurrentRevision() === pinnedRevision;
            },
            send: function (body) {
                var endpoint = (window.ctx || '') + '/documentManager/SplitDocument';
                return window.fetch(endpoint, {
                    method: 'POST',
                    credentials: 'same-origin',
                    redirect: 'error',
                    headers: {
                        'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8',
                        'CSRF-TOKEN': pinnedToken
                    },
                    body: body
                }).then(function (response) {
                    return response.text().then(function (text) {
                        var parsed = null;
                        try {
                            parsed = JSON.parse(text);
                        } catch (ignored) {
                            parsed = null;
                        }
                        return {
                            status: response.status,
                            retryAfter: response.headers.get('Retry-After'),
                            data: parsed
                        };
                    });
                });
            },
            isSuccess: function (data) {
                return Boolean(data)
                    && Number.isSafeInteger(data.newDocNum)
                    && data.newDocNum > 0
                    && data.newDocNum <= MAX_SAFE_DOC_ID;
            },
            onState: function (state) {
                var locked = state !== 'idle';
                setToolbarDisabled(locked);
                if (builder) {
                    if (state === 'pending' || state === 'waiting') {
                        builder.setAttribute('aria-busy', 'true');
                    } else {
                        builder.removeAttribute('aria-busy');
                    }
                }
                cancelBtn.hidden = state !== 'waiting';
                if (state === 'pending') {
                    setStatus('status', messages.pending);
                } else if (state === 'waiting') {
                    setStatus('status', messages.waiting);
                } else if (state === 'uncertain') {
                    setStatus('alert', messages.uncertain);
                }
            },
            onWaiting: function () {
                cancelBtn.hidden = false;
                setStatus('status', messages.waiting);
            },
            onCancelled: function () {
                cancelBtn.hidden = true;
                setStatus('status', messages.cancelled);
            },
            onRejected: function (data) {
                cancelBtn.hidden = true;
                var text = (data && data.sourceChanged)
                    ? messages.sourceChanged
                    : ((data && data.error) ? String(data.error) : messages.rejected);
                setStatus('alert', text);
            },
            onUncertain: function () {
                cancelBtn.hidden = true;
                setStatus('alert', messages.uncertain);
            },
            onSuccess: function (data) {
                cancelBtn.hidden = true;
                if (builder) {
                    while (builder.firstChild) {
                        builder.removeChild(builder.firstChild);
                    }
                }
                clearSelection();
                setStatus('status', messages.saved);
                var demoName = $('#demoName').val() || '';
                var url = (window.ctx || '')
                    + '/documentManager/ViewShowDocument?segmentID=' + encodeURIComponent(String(data.newDocNum))
                    + '&demoName=' + encodeURIComponent(demoName)
                    + '&inWindow=true';
                window.popup(700, 960, url, 'Document');
            }
        });

        cancelBtn.addEventListener('click', function () {
            splitSaveController.cancelWaiting();
        });

        window.addEventListener('pagehide', function () {
            if (splitSaveController) {
                splitSaveController.hide();
            }
        });
        window.addEventListener('pageshow', function () {
            if (splitSaveController) {
                splitSaveController.show();
            }
        });
        window.addEventListener('beforeunload', function (event) {
            if (isLocked()) {
                event.preventDefault();
                event.returnValue = '';
            }
        });
    }

    function wireToolbarActions() {
        var builder = document.getElementById('builder');
        var picker = document.getElementById('picker');

        function handleAdd() {
            if (isLocked() || !builder) {
                return;
            }
            var toMove = selected.slice();
            for (var i = 0; i < toMove.length; i++) {
                var li = toMove[i].closest('li');
                if (li && li.parentNode !== builder) {
                    builder.appendChild(li);
                }
            }
            clearSelection();
        }

        function handleRemove() {
            if (isLocked() || !picker || !builder) {
                return;
            }
            var toMove = selected.slice();
            for (var i = 0; i < toMove.length; i++) {
                var li = toMove[i].closest('li');
                if (li && li.parentNode === builder) {
                    picker.appendChild(li);
                }
            }
            clearSelection();
        }

        function handleRotate() {
            if (isLocked()) {
                return;
            }
            var targets = selected.slice();
            for (var i = 0; i < targets.length; i++) {
                rotateWrapperClockwise(targets[i]);
            }
        }

        function handleSaveContinue() {
            if (isLocked() || !builder || !splitSaveController) {
                return;
            }
            var items = builder.querySelectorAll(':scope > li');
            if (!items.length) {
                return;
            }
            var messages = getMessages();
            var statusEl = document.getElementById('split-save-status');

            var token = readCurrentCsrfToken();
            var revision = readCurrentRevision();
            if (!token || !SHA256_HEX.test(revision)) {
                if (statusEl) {
                    statusEl.setAttribute('role', 'alert');
                    statusEl.textContent = messages.sourceUnavailable;
                }
                return;
            }

            pinnedToken = token;
            pinnedRevision = revision;

            var params = new URLSearchParams();
            for (var i = 0; i < items.length; i++) {
                var item = items[i];
                var numNode = item.querySelector('span.num');
                var card = item.querySelector('div[rotate]');
                if (!numNode || !card) {
                    continue;
                }
                var pageNum = numNode.textContent.trim();
                var rotateDeg = card.getAttribute('rotate') || '0';
                params.append('page', pageNum + ',' + rotateDeg);
            }
            params.append('method', 'split');
            params.append('document', String($('#document_no').val() || ''));
            params.append('queueID', String($('#queueID').val() || '1'));
            params.append('CSRF-TOKEN', pinnedToken);
            params.append('sourceRevision', pinnedRevision);

            splitSaveController.start(params.toString());
        }

        function handleDone() {
            if (window.confirm('Close the document split viewer? Any unsaved selections will be discarded.')) {
                window.close();
            }
        }

        function bindAction(id, handler) {
            var el = document.getElementById(id);
            if (!el) {
                return;
            }
            el.addEventListener('click', handler);
            el.addEventListener('keydown', function (event) {
                if (event.key === 'Enter' || event.key === ' ') {
                    event.preventDefault();
                    handler();
                }
            });
        }

        bindAction('tool_add', handleAdd);
        bindAction('tool_remove', handleRemove);
        bindAction('tool_rotate', handleRotate);
        bindAction('tool_savecontinue', handleSaveContinue);
        bindAction('tool_done', handleDone);
    }

    $(function () {
        wrapPickerPages();
        initSplitController();
        wireToolbarActions();
    });
})(window, document, window.jQuery);
