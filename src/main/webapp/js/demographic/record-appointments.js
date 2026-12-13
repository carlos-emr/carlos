// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
// Only the authorized workflow-enhanced page includes this script.
document.addEventListener('DOMContentLoaded', () => {
    for (const day of document.querySelectorAll('.record-appointment-day')) {
        const times = document.getElementById(day.getAttribute('aria-controls'));
        day.addEventListener('click', () => times.showModal());
        times.querySelector('button').addEventListener('click', () => times.close());
        day.hidden = false;
    }
});
