/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
function copyToClip(text, el) {
    var orig = el.title;
    function showFeedback() {
        el.title = el.closest(".echart-header-bar").dataset.copied;
        el.style.opacity = '0.5';
        setTimeout(function() { el.style.opacity = '1'; el.title = orig; }, 600);
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(showFeedback).catch(function() {
            fallbackCopy(text);
            showFeedback();
        });
    } else {
        fallbackCopy(text);
        showFeedback();
    }
}
function fallbackCopy(text) {
    var ta = document.createElement('textarea');
    ta.value = text;
    ta.style.position = 'fixed';
    ta.style.left = '-9999px';
    document.body.appendChild(ta);
    ta.select();
    document.execCommand('copy');
    document.body.removeChild(ta);
}

document.getElementById('header-top-row').addEventListener('click', function (event) {
    const button = event.target.closest('[data-copy]');
    if (button) copyToClip(button.dataset.copy, button);
});
document.getElementById('chartOmdButton')?.addEventListener('click', function () {
    popupPage(600, 175, 'Calculators', this.dataset.popupUrl);
});
