/*
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/web/inboxhub/InboxhubListMode.jsp.
 */
/* global carlosPage, jQuery, submitForward, submitFile, toggleAcknowledged, toggleRapidReview,
   filterByType, fetchInboxhubListData, stopInboxhubListProgress, checkAllLabs,
   inboxhubItemElement, dropAcknowledgedInboxhubItem, isInboxhubItemHandled,
   fetchInboxhubData, rapidReviewState, armPendingRapidReview, inboxhubResultSetGeneration */
    //Opens a popup window to a given inbox item.
    function reportWindow(page, height, width) {
        if (height && width) {
            windowprops = "height=" + height + ", width=" + width + ", location=no, scrollbars=yes, menubars=no, toolbars=no, resizable=yes, top=0, left=0";
        } else {
            windowprops = "height=660, width=960, location=no, scrollbars=yes, menubars=no, toolbars=no, resizable=yes, top=0, left=0";
        }
        // InboxResultsLoader already URL-encodes each parameter, including duplicateLabIds.
        var popup = window.open(page, "labreport", windowprops);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    let inboxhubSortingRegistered = false;

    function registerInboxhubSorting() {
        if (inboxhubSortingRegistered || typeof jQuery === 'undefined' || !jQuery.fn.dataTable) {
            return;
        }
        inboxhubSortingRegistered = true;

        // DataTables requests keys in row-index order on every sort, including a redraw
        // after adding or acknowledging rows. Read the already decoded cell text once per
        // row. Only raw blanks sort last: punctuation and empty links still have a key.
        jQuery.fn.dataTable.ext.order['inboxhub-text'] = function (settings, column) {
            return this.api().column(column, {order: 'index'}).nodes().map(function (cell) {
                const text = cell.textContent;
                if (!text.trim() && !cell.innerHTML.trim()) return null;
                return text.replace(/[^a-zA-Z0-9]/g, '').toLowerCase();
            });
        };

        // Data table custom sorting to move empty or null slots on any selected sort to the bottom.
        jQuery.extend(jQuery.fn.dataTableExt.oSort, {
            "non-empty-string-asc": function (a, b) {
                return compareInboxhubText(a, b, 1);
            },
            "non-empty-string-desc": function (a, b) {
                return compareInboxhubText(a, b, -1);
            },
            "custom-date-asc": function (str1, str2) {
                // Handle empty strings for dates: empty strings go to the end
                if (!str1.trim()) return 1; // 'str1' is empty, move it to the end
                if (!str2.trim()) return -1; // 'str2' is empty, move it to the end

                //this code assumes the following:
                //in this scenario (2023-09-21 / 2023-09-21), use the 10 characters following the /
                //in any other scenario, just use the original string
                let dateA = stringToDate(str1);
                let dateB = stringToDate(str2);

                return dateA - dateB;
            },
            "custom-date-desc": function (str1, str2) {
                // Handle empty strings for dates: empty strings go to the end
                if (!str1.trim()) return 1; // 'str1' is empty, move it to the end
                if (!str2.trim()) return -1; // 'str2' is empty, move it to the end

                //this code assumes the following:
                //in this scenario (2023-09-21 / 2023-09-21), use the 10 characters following the /
                //in any other scenario, just use the original string
                let dateA = stringToDate(str1);
                let dateB = stringToDate(str2);

                return dateB - dateA; // Reverse order for descending
            }
        });
    }

    function compareInboxhubText(a, b, direction) {
        if (a === b) return 0;
        if (a === null) return 1;
        if (b === null) return -1;
        return a < b ? -direction : direction;
    }

    //this code assumes the following:
    //in this scenario (2023-09-21 / 2023-09-21), use the 10 characters following the /
    //in any other scenario, just use the original string
    function stringToDate(str) {
        return new Date(str.includes("/") ? str.split(" / ")[0] : str);
    }

    // Loading another window must never select its reports implicitly. Reflect the
    // actual selection after additions and removals, including a boundary repair.
    function updateInboxhubSelection() {
        const all = document.querySelector('#inbox_table input[name="checkA"]');
        if (!all) { return; }
        const boxes = document.querySelectorAll('#inbox_table input[name="flaggedLabs"]:enabled');
        let selected = 0;
        for (const box of boxes) { if (box.checked) { selected++; } }
        all.disabled = boxes.length === 0;
        all.checked = selected > 0 && selected === boxes.length;
        all.indeterminate = selected > 0 && selected < boxes.length;
    }

    function initInboxhubListTable(tableEl) {
        if (!tableEl) { return; }
        registerInboxhubSorting();
        const labels = tableEl.dataset || {};
        jQuery(tableEl).on('change', 'input[name="flaggedLabs"]', updateInboxhubSelection);

        // Initialise synchronously. A language.url callback could re-bind a table after
        // switching to preview, or arrive after Rapid Review has resolved the next row.
        jQuery(tableEl).DataTable({
            autoWidth: false,
            searching: false,
            scrollCollapse: true,
            paging: false,
            info: false,
            drawCallback: updateInboxhubSelection,
            columnDefs: [
                {type: 'non-empty-string', orderDataType: 'inboxhub-text', targets: [1, 2, 3, 4, 6, 7, 8, 9]},
                // Don't rely on first-row attribute detection. The initial window may
                // contain only reports hidden by permissions.
                {type: 'custom-date', targets: 5, data: {_: '5.display', sort: '5.@data-order', type: '5.@data-order'}},
                {className: 'text-nowrap', targets: [1, 5, 6, 7, 8]},
                {width: '100px', targets: [3, 4]},
                {width: '10px', targets: [2, 9]},
                {orderable: false, targets: 0}
            ],
            order: window.inboxhubListOrder || [[5, 'desc']],
            language: {
                emptyTable: labels.noRows || '',
                aria: {
                    sortAscending: ' ' + (labels.ascending || ''),
                    sortDescending: ' ' + (labels.descending || '')
                }
            }
        });
    }

    if (typeof carlosPage !== 'undefined') {
        carlosPage.start('inboxhub.list', initInboxhubListTable);
        carlosPage.on('click', {
            'inboxhub.forward': (button) => submitForward(button.dataset.providerNo),
            'inboxhub.file': (button) => submitFile(button.dataset.providerNo),
            'inboxhub.filter-type': (button) => filterByType(button.dataset.filterType),
            'inboxhub.load-more': () => fetchInboxhubListData(),
            'inboxhub.stop-loading': () => stopInboxhubListProgress(),
            'inboxhub.check-all': () => checkAllLabs(0),
            'inboxhub.open-report': (link, event) => {
                event.preventDefault();
                reportWindow(link.href, window.innerHeight, window.innerWidth);
            }
        });
        carlosPage.on('change', {
            'inboxhub.toggle-ack': (checkbox) => toggleAcknowledged(checkbox.checked),
            'inboxhub.toggle-rapid': (checkbox) => toggleRapidReview(checkbox.checked)
        });
    }

    /**
     * Drops one acknowledged/signed-off item from the inbox table and from its counters.
     *
     * This is the legacy window.opener entry point: popups call it once per id they cleared.
     * Each call therefore means exactly one routing row, which is the unit the counters
     * count — so it counts one, whether or not a row was on screen to remove. Acknowledging
     * a lab calls it once per version in the chain, and the older versions have no row of
     * their own (the inbox collapses a chain to one row) but do each hold a routing row that
     * the badge is counting. Tying the count to a row being removed left those behind.
     *
     * The count is taken off the STORED total (see countAcknowledgedInboxhubItem in
     * InboxhubForm.jsp), not off the rendered badge: the badges are repainted from those
     * hidden inputs on every list draw, so a badge-only edit is undone by the next refresh
     * and the acknowledged item keeps being counted until a full page reload. That helper
     * also keeps the count to once per item, since a popup calls this directly AND
     * broadcasts, and the row may already be gone by the time the broadcast lands.
     *
     * It goes through dropAcknowledgedInboxhubItem, the same contract the BroadcastChannel
     * listener and the no-BroadcastChannel fallback use, so a popup that can reach the inbox
     * only this way still gets the preview boundary re-sync and the Rapid Review advance. The
     * cleared count is left unsaid: one call is one routing row, which is what the helper
     * assumes when the sender does not say. In New, refresh only for a row
     * that was on screen so older hidden versions do not each start a request.
     * Other statuses require the server to recompute membership and totals.
     *
     * @param {string} reportId segment id of the item to drop
     * @param {string} labType its report type; segment ids are not unique across types, so
     *                 without one this can only fall back to whatever row carries the id
     */
    function removeReport(reportId, labType) {
        const resolvedType = labType || inboxhubItemElement(reportId, labType).data('labType');
        const settled = dropAcknowledgedInboxhubItem(reportId, resolvedType);
        if (!settled && (isInboxhubItemHandled(reportId, resolvedType) || globalThis.inboxhubTotalsDirty)) {
            fetchInboxhubData();
            if (rapidReviewState) {
                armPendingRapidReview(inboxhubResultSetGeneration);
            }
        }
    }
