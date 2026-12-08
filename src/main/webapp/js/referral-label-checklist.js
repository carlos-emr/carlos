/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
(function () {
    'use strict';

    var queue = [];
    var sending = false;
    var failed = false;
    var heldAction = null;
    var list = document.getElementById('checked_items');
    var revision = list.dataset.revision;
    var revisionHeader = 'X-Carlos-Checklist-Revision';
    var status = document.getElementById('labelUpdateError');
    var batchFull = document.getElementById('labelBatchFull');
    var search = document.getElementById('referralSearch');
    var printButton = document.getElementById('printReferralLabels');

    function hold(action) {
        if (failed || heldAction) return;
        heldAction = action;
        printButton.disabled = true;
    }

    function release() {
        var action = heldAction;
        heldAction = null;
        printButton.disabled = false;
        return action;
    }

    function render(rows) {
        var body = document.querySelector('#checked_items_tbl tbody');
        var ids = new Set(rows.map(function (row) { return String(row.id); }));
        body.replaceChildren();
        rows.forEach(function (row) {
            body.insertRow().insertCell().textContent = row.formattedName;
        });
        if (!rows.length) body.insertRow().insertCell().textContent = list.dataset.empty;
        document.querySelectorAll('input[data-referral-id]').forEach(function (box) {
            box.checked = ids.has(box.dataset.referralId);
        });
    }

    function refuse() {
        sending = false;
        failed = true;
        release();
        batchFull.hidden = true;
        status.hidden = false;
    }

    function validRows(rows) {
        return Array.isArray(rows) && rows.every(function (row) {
            return row && row.id != null && typeof row.formattedName === 'string';
        });
    }

    function sendNext() {
        if (sending || failed || !queue.length) return;
        sending = true;
        var update = queue[0];
        $.ajax({url: search.action, method: 'POST', data: Object.assign({revision: revision}, update), dataType: 'json', timeout: 15000})
            .fail(function (xhr) {
                // Only the server's capacity refusal carries the unchanged checklist
                // and revision. An ambiguous failure must keep the update for Retry.
                if (xhr && xhr.status === 400 && update.checked && validRows(xhr.responseJSON)
                        && xhr.getResponseHeader(revisionHeader) === revision) {
                    sending = false;
                    queue.shift();
                    release();
                    batchFull.hidden = false;
                    if (!queue.length) render(xhr.responseJSON);
                    return sendNext();
                }
                if (xhr && xhr.status === 409) {
                    var current = xhr.getResponseHeader(revisionHeader);
                    if (current && /^\d+$/.test(current)) revision = current;
                }
                refuse();
            })
            .done(function (rows, statusText, xhr) {
                var current = xhr.getResponseHeader(revisionHeader);
                if (!current || !/^\d+$/.test(current)) return refuse();
                revision = current;
                if (!validRows(rows)) return refuse();
                var confirmed = update.clear ? rows.length === 0 : rows.some(function (row) {
                    return String(row.id) === update.id;
                }) === update.checked;
                if (!confirmed) return refuse();
                sending = false;
                queue.shift();
                batchFull.hidden = true;
                if (queue.length) return sendNext();
                render(rows);
                var action = release();
                if (action) action();
            });
    }

    function enqueue(update) {
        if (failed && (update.clear || (update.id === queue[0].id && !update.checked))) {
            // Clear supersedes the entire pending batch. An uncheck supersedes a
            // rejected check for the same specialist, including a deleted referral.
            if (update.clear) queue = [];
            else queue = queue.filter(function (pending) { return pending.id !== update.id; });
            failed = false;
            status.hidden = true;
        }
        queue.push(update);
        sendNext();
    }

    document.addEventListener('change', function (event) {
        var box = event.target;
        if (box.matches('input[data-referral-id]')) {
            enqueue({method: 'modifyBatch', id: box.dataset.referralId, checked: box.checked});
        }
    });
    document.getElementById('clearReferralLabels').addEventListener('click', function () {
        enqueue({method: 'modifyBatch', clear: true});
    });
    document.getElementById('retryLabelUpdate').addEventListener('click', function () {
        failed = false;
        status.hidden = true;
        sendNext();
    });

    // The shared pager handles submit in the bubble phase. Only replay a confirmed
    // selection, and keep the original submitter (including its page or sort value).
    document.addEventListener('submit', function (event) {
        var form = event.target;
        if (!queue.length || !(form === search || form.matches('[data-server-page-form]'))) return;
        event.preventDefault();
        event.stopImmediatePropagation();
        var submitter = event.submitter;
        hold(function () {
            if (form.isConnected) form.requestSubmit(submitter || undefined);
        });
    }, true);
    printButton.addEventListener('click', function () {
        function print() {
            var url = list.dataset.printUrl;
            window.location.assign(url + (url.includes('?') ? '&' : '?') + 'revision=' + encodeURIComponent(revision));
        }
        if (!queue.length) print();
        else hold(print);
    });
}());
