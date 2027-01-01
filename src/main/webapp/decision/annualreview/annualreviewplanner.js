/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Modifications by CARLOS Contributors, 2026.
 */
function restoreCheckboxStates() {
  const dataEl = document.getElementById('checked_fields');
  if (!dataEl) return;

  const raw = dataEl.dataset.checkedFields || dataEl.textContent;
  if (!raw) return;

  let checkedNames;
  try {
    // JSON.parse is not an HTML sink, preventing DOM-based XSS (js/xss-through-dom)
    checkedNames = JSON.parse(raw);
  } catch {
    return;
  }

  if (!Array.isArray(checkedNames) || !checkedNames.length) return;

  // set matching checkboxes in one pass
  checkedNames.forEach(function(name) {
    if (typeof name !== 'string') return;
    // note the [i] for case-insensitive attr match in modern browsers
    const selector = 'input[type="checkbox"][name="' + CSS.escape(name) + '" i]';
    document.querySelectorAll(selector).forEach(cb => cb.checked = true);
  });
}

// attach once
window.addEventListener('load', restoreCheckboxStates, false);