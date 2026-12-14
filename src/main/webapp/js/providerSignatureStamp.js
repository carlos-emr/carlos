/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
(function() {
    var sigStampUrl = document.currentScript.dataset.base + '/provider/providerSignatureStamp';

    var _msg = document.currentScript.dataset;

    // ── Canvas drawing ──
    var canvas = document.getElementById('sigCanvas');
    if (canvas) {
        var ctx = canvas.getContext('2d');
        var drawing = false;
        var hasDrawn = false;

        ctx.strokeStyle = '#000';
        ctx.lineWidth = 2.5;
        ctx.lineCap = 'round';
        ctx.lineJoin = 'round';

        function getPos(e) {
            var rect = canvas.getBoundingClientRect();
            var clientX, clientY;
            if (e.touches && e.touches.length > 0) {
                clientX = e.touches[0].clientX;
                clientY = e.touches[0].clientY;
            } else {
                clientX = e.clientX;
                clientY = e.clientY;
            }
            return {
                x: (clientX - rect.left) * (canvas.width / rect.width),
                y: (clientY - rect.top) * (canvas.height / rect.height)
            };
        }

        function startDraw(e) {
            e.preventDefault();
            drawing = true;
            hasDrawn = true;
            var pos = getPos(e);
            ctx.beginPath();
            ctx.moveTo(pos.x, pos.y);
        }

        function draw(e) {
            if (!drawing) return;
            e.preventDefault();
            var pos = getPos(e);
            ctx.lineTo(pos.x, pos.y);
            ctx.stroke();
        }

        function stopDraw(e) {
            if (drawing) {
                e.preventDefault();
                drawing = false;
            }
        }

        canvas.addEventListener('mousedown', startDraw);
        canvas.addEventListener('mousemove', draw);
        canvas.addEventListener('mouseup', stopDraw);
        canvas.addEventListener('mouseleave', stopDraw);
        canvas.addEventListener('touchstart', startDraw);
        canvas.addEventListener('touchmove', draw);
        canvas.addEventListener('touchend', stopDraw);
    }

    // ── Status message helper ──
    function showStatus(msg, type) {
        var el = document.getElementById('sigStatusMsg');
        if (!el) {
            return;
        }
        el.className = 'alert alert-' + type;
        el.textContent = msg;
        el.style.display = 'block';
        setTimeout(function() { el.style.display = 'none'; }, 4000);
    }

    function updatePreview(imageUrl) {
        if (!imageUrl) {
            return;
        }
        var img = document.getElementById('sigPreviewImg');
        var placeholder = document.getElementById('sigPlaceholder');
        img.src = imageUrl + (imageUrl.indexOf('?') >= 0 ? '&' : '?') + 't=' + Date.now();
        img.style.display = '';
        if (placeholder) placeholder.style.display = 'none';

        // Show delete button if not already present
        if (!document.getElementById('sigDeleteSection')) {
            var body = document.querySelector('#secSignatureStamp .accordion-body');
            var div = document.createElement('div');
            div.className = 'mb-0';
            div.id = 'sigDeleteSection';
            var btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'btn btn-sm btn-outline-danger';
            btn.addEventListener('click', window.deleteSignature);
            var icon = document.createElement('i');
            icon.className = 'fas fa-trash-alt';
            btn.appendChild(icon);
            btn.appendChild(document.createTextNode(' ' + _msg.btnDelete));
            div.appendChild(btn);
            body.appendChild(div);
        }
    }

    // ── XHR helper (CSRFGuard 4.5 auto-injects CSRF token into XMLHttpRequest) ──
    // Accepts FormData (multipart, for file uploads) or a plain params string (url-encoded).
    function sigXhr(body, onSuccess, onError) {
        var xhr = new XMLHttpRequest();
        xhr.open('POST', sigStampUrl, true);
        if (typeof body === 'string') {
            xhr.setRequestHeader('Content-Type', 'application/x-www-form-urlencoded');
        }
        xhr.onload = function() {
            if (xhr.status === 200) {
                try {
                    var data = JSON.parse(xhr.responseText);
                    onSuccess(data);
                } catch (e) {
                    onError();
                }
            } else {
                onError();
            }
        };
        xhr.onerror = onError;
        xhr.send(body);
    }

    // ── Upload file ──
    window.uploadSignatureFile = function() {
        var fileInput = document.getElementById('sigFileInput');
        if (!fileInput.files || fileInput.files.length === 0) {
            showStatus(_msg.selectFirst, 'warning');
            return;
        }
        var formData = new FormData();
        formData.append('image', fileInput.files[0]);
        formData.append('method', 'upload');

        sigXhr(formData, function(data) {
            if (data.success) {
                updatePreview(data.imageUrl);
                showStatus(_msg.uploadSuccess, 'success');
                fileInput.value = '';
            } else {
                showStatus(data.error || _msg.uploadFailed, 'danger');
            }
        }, function() { showStatus(_msg.uploadError, 'danger'); });
    };

    // ── Save drawn signature ──
    window.saveDrawnSignature = function() {
        if (!hasDrawn) {
            showStatus(_msg.drawFirst, 'warning');
            return;
        }
        var dataUrl = canvas.toDataURL('image/png');
        var params = 'method=saveDrawn&signatureData=' + encodeURIComponent(dataUrl);

        sigXhr(params, function(data) {
            if (data.success) {
                updatePreview(data.imageUrl);
                showStatus(_msg.saveSuccess, 'success');
                clearCanvas();
                hasDrawn = false;
            } else {
                showStatus(data.error || _msg.saveFailed, 'danger');
            }
        }, function() { showStatus(_msg.saveError, 'danger'); });
    };

    // ── Clear canvas ──
    window.clearCanvas = function() {
        if (canvas) {
            ctx.clearRect(0, 0, canvas.width, canvas.height);
            hasDrawn = false;
        }
    };

    // ── Delete signature ──
    window.deleteSignature = function() {
        if (!confirm(_msg.deleteConfirm)) return;

        var params = 'method=delete';

        sigXhr(params, function(data) {
            if (data.success) {
                var img = document.getElementById('sigPreviewImg');
                img.style.display = 'none';
                img.src = '';
                var placeholder = document.getElementById('sigPlaceholder');
                if (!placeholder) {
                    placeholder = document.createElement('span');
                    placeholder.id = 'sigPlaceholder';
                    placeholder.style.cssText = 'color:#999;font-style:italic;';
                    placeholder.textContent = _msg.noSigUploaded;
                    document.getElementById('sigPreviewArea').appendChild(placeholder);
                }
                placeholder.style.display = '';
                var delSection = document.getElementById('sigDeleteSection');
                if (delSection) delSection.remove();
                showStatus(_msg.deleteSuccess, 'success');
            } else {
                showStatus(data.error || _msg.deleteFailed, 'danger');
            }
        }, function() { showStatus(_msg.deleteError, 'danger'); });
    };
    document.querySelectorAll('[data-pref-action="uploadSignatureFile"]').forEach(button =>
        button.addEventListener('click', window.uploadSignatureFile));
    document.querySelectorAll('[data-pref-action="saveDrawnSignature"]').forEach(button =>
        button.addEventListener('click', window.saveDrawnSignature));
    document.querySelectorAll('[data-pref-action="clearCanvas"]').forEach(button =>
        button.addEventListener('click', window.clearCanvas));
    document.querySelectorAll('[data-pref-action="deleteSignature"]').forEach(button =>
        button.addEventListener('click', window.deleteSignature));
})();
