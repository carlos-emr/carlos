/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    function selectedGroupIds() {
        const select = document.getElementById('viewSelect');
        if (!select || select.value === 'all') {
            return null;
        }
        return new Set(select.value.split(',').filter(Boolean));
    }

    function filterRows() {
        const table = document.getElementById('tableData');
        if (!table) {
            return;
        }
        const searchInput = document.getElementById('userSearch');
        const term = searchInput ? searchInput.value.toLowerCase() : '';
        const groupIds = selectedGroupIds();

        for (const row of table.rows) {
            const idCell = row.cells[3];
            const tid = idCell ? (idCell.dataset.templateId || idCell.id || '') : '';
            const matchesGroup = groupIds === null || (tid !== '' && groupIds.has(tid));
            const matchesSearch = term === '' || row.textContent.toLowerCase().indexOf(term) > -1;
            row.style.display = matchesGroup && matchesSearch ? '' : 'none';
        }
    }

    function sortTable(columnIndex) {
        const table = document.getElementById('tableData');
        if (!table) {
            return;
        }
        const rows = Array.from(table.rows);
        if (rows.length <= 1 || !rows[0].cells[columnIndex]) {
            return;
        }
        const currentCol = Number(table.dataset.sortCol);
        const nextDir = currentCol === columnIndex && table.dataset.sortDir === 'asc' ? 'desc' : 'asc';
        table.dataset.sortCol = String(columnIndex);
        table.dataset.sortDir = nextDir;

        const factor = nextDir === 'asc' ? 1 : -1;
        rows.sort((a, b) => {
            const cellA = a.cells[columnIndex];
            const cellB = b.cells[columnIndex];
            if (!cellA || !cellB) {
                return 0;
            }
            const textA = cellA.textContent.trim();
            const textB = cellB.textContent.trim();
            if (columnIndex === 0) {
                return (Number(textA) - Number(textB)) * factor;
            }
            return textA.toLowerCase().localeCompare(textB.toLowerCase()) * factor;
        });

        for (const row of rows) {
            table.appendChild(row);
        }
    }

    window.carlosPage.on('change', {
        'rbt.library.filter': () => filterRows()
    });

    window.carlosPage.on('keyup', {
        'rbt.library.search': () => filterRows()
    });

    window.carlosPage.on('click', {
        'rbt.library.sort': (control, event) => {
            event.preventDefault();
            const col = Number(control.dataset.sortCol);
            if (!Number.isNaN(col)) {
                sortTable(col);
            }
        }
    });
}());
