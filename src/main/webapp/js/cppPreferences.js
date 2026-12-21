/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
document.getElementById('cppPreferences').addEventListener('submit', function (event) {
    const positions = Array.from(this.querySelectorAll('select'), select => select.value);
    for (const row of [1, 2]) {
        for (const column of [1, 2]) {
            const position = 'R' + row + 'I' + column;
            if (positions.indexOf(position) !== positions.lastIndexOf(position)) {
                event.preventDefault();
                window.alert('You have a duplicate for Row ' + row + ', Column ' + column + '. Please fix.');
                return;
            }
        }
    }
});
