/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * Schedule Workspace (#7452): the DOM of an appointment, a provider header and a tooltip.
 *
 * Patient values only ever become text nodes (textContent) and link addresses only ever come from
 * the server and are checked to be addresses inside CARLOS (or, for a clinic quick link, an http or
 * https address). Nothing here parses markup, sets innerHTML or builds script: the page's policy
 * would refuse inline script anyway, and patient text must never become markup.
 */
(function (root, factory) {
  'use strict';
  var renderers = factory();
  if (typeof module === 'object' && module.exports) {
    module.exports = renderers;
  } else {
    root.CarlosScheduleWorkspace = root.CarlosScheduleWorkspace || {};
    root.CarlosScheduleWorkspace.render = renderers;
  }
})(typeof window !== 'undefined' ? window : globalThis, function () {
  'use strict';

  /** An element with an optional class and text. */
  function el(doc, tag, className, text) {
    var node = doc.createElement(tag);
    if (className) {
      node.className = className;
    }
    if (text !== undefined && text !== null && text !== '') {
      node.textContent = String(text);
    }
    return node;
  }

  /** A CSS colour the page may apply: a hex colour or a plain colour name, nothing else. */
  function safeColour(value) {
    if (typeof value !== 'string') {
      return '';
    }
    var colour = value.trim();
    return /^#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/.test(colour)
      || /^[a-zA-Z]{3,30}$/.test(colour) ? colour : '';
  }

  /**
   * Whether a link may be opened: an address inside this application, or for a clinic quick link
   * an absolute http or https address (the server already refused anything else).
   */
  function openable(link, contextPath, base) {
    if (!link || typeof link.url !== 'string' || link.url === '') {
      return false;
    }
    var url = link.url;
    if (/[\u0000-\u001f\\]/.test(url)) {
      return false;
    }
    if (url.charAt(0) === '/') {
      return url.charAt(1) !== '/' && url.indexOf((contextPath || '') + '/') === 0;
    }
    if (link.kind !== 'quickLink') {
      return false;
    }
    try {
      var parsed = new URL(url, base || 'http://localhost/');
      return parsed.protocol === 'http:' || parsed.protocol === 'https:';
    } catch (invalid) {
      return false;
    }
  }

  /** "HH:mm" for a Date, in the page's (the clinic's) wall clock. */
  function hhmm(date) {
    return String(date.getHours()).padStart(2, '0') + ':' + String(date.getMinutes()).padStart(2, '0');
  }

  /** "yyyy-MM-dd" for a Date's local calendar day. */
  function isoDate(date) {
    return date.getFullYear() + '-' + String(date.getMonth() + 1).padStart(2, '0') + '-'
      + String(date.getDate()).padStart(2, '0');
  }

  /** "yyyy-MM-ddTHH:mm" for a Date's local wall-clock minute (what /move expects). */
  function isoMinute(date) {
    return isoDate(date) + 'T' + hhmm(date);
  }

  /** "09:15am" for a minute of the day, as the legacy time column prints it (12:30 is "12:30pm"). */
  function ampm(minute) {
    var hour = Math.floor(minute / 60) % 24;
    var shown = hour > 12 ? hour - 12 : hour;
    return String(shown).padStart(2, '0') + ':' + String(minute % 60).padStart(2, '0') + (hour < 12 ? 'am' : 'pm');
  }

  /** The legacy time column's hover text for a slot: "09:00am - 09:14am". */
  function slotRangeTitle(startMinute, slotMinutes) {
    var length = Math.max(1, Number(slotMinutes) || 1);
    return ampm(startMinute) + ' - ' + ampm((startMinute + length - 1) % 1440);
  }

  /**
   * The link element for a server link: a real address (so it can be opened in a new tab by hand)
   * whose click the page turns into the legacy popup.
   */
  function linkElement(doc, link, opts) {
    var anchor = el(doc, 'a', 'sw-link sw-link-' + link.kind, link.label || '');
    anchor.href = link.url;
    if (link.title) {
      anchor.title = link.title;
    }
    if (link.warning) {
      anchor.classList.add('sw-link-warning');
    }
    anchor.addEventListener('click', function (event) {
      event.preventDefault();
      event.stopPropagation();
      opts.open(link);
    });
    return anchor;
  }

  /** The text a restricted (hidden) appointment shows. */
  function restrictedNodes(doc, appointment, opts) {
    var holder = el(doc, 'div', 'sw-appt sw-appt-restricted');
    holder.appendChild(el(doc, 'span', 'sw-appt-name', opts.label('restricted', 'Occupied (Restricted)')));
    return [holder];
  }

  /**
   * An appointment cell: status, short letters, name, badges, links and the reason, in the legacy
   * cell's order.
   *
   * opts: contextPath, canEdit, showReason (boolean), label(key, fallback), open(link),
   *       changeStatus(appointment), compact (week and timeline views), base (page address)
   */
  function appointmentNodes(doc, appointment, opts) {
    if (appointment.restricted) {
      return restrictedNodes(doc, appointment, opts);
    }
    var holder = el(doc, 'div', 'sw-appt');
    // The appointment number, as the cell's own edit link already carries it: lets a reader of the
    // DOM (assistive tooling, the browser check) find one cell without matching on a patient's name.
    // A restricted block never carries it.
    holder.setAttribute('data-sw-appointment', String(appointment.id));
    var line = el(doc, 'div', 'sw-appt-line');
    holder.appendChild(line);

    if (appointment.statusIcon) {
      var icon = el(doc, 'img', 'sw-status-icon');
      icon.src = (opts.contextPath || '') + '/' + String(appointment.statusIcon).replace(/^\/+/, '');
      icon.alt = appointment.statusTitle || appointment.status || '';
      icon.width = 12;
      icon.height = 12;
      if (opts.canEdit && appointment.nextStatus) {
        var button = el(doc, 'button', 'sw-status');
        button.type = 'button';
        button.title = appointment.statusTitle || '';
        button.setAttribute('aria-label', appointment.statusTitle || appointment.status || '');
        button.appendChild(icon);
        button.addEventListener('click', function (event) {
          event.preventDefault();
          event.stopPropagation();
          opts.changeStatus(appointment);
        });
        line.appendChild(button);
      } else {
        icon.title = appointment.statusTitle || '';
        line.appendChild(icon);
      }
    }
    if (appointment.site) {
      // The legacy cell's chip: the site's colour beside the status, its name on hover. The name
      // itself ends the line, where a short appointment may have no room for it.
      var chip = el(doc, 'span', 'sw-site-chip');
      chip.title = appointment.site;
      chip.setAttribute('aria-hidden', 'true');
      chip.style.backgroundColor = safeColour(appointment.siteColour) || '';
      line.appendChild(chip);
    }
    if (appointment.shortLetters) {
      var letters = el(doc, 'span', 'sw-short-letters', appointment.shortLetters);
      var letterColour = safeColour(appointment.shortLetterColour);
      if (letterColour) {
        letters.style.color = letterColour;
      }
      line.appendChild(letters);
    }
    if (appointment.urgency === 'critical') {
      var urgent = el(doc, 'span', 'sw-urgent fa-solid fa-triangle-exclamation');
      urgent.setAttribute('aria-hidden', 'true');
      line.appendChild(urgent);
    }
    var name = el(doc, 'span', 'sw-appt-name', appointment.name || '');
    var doctorColour = safeColour(appointment.doctorColour);
    if (doctorColour) {
      name.style.color = doctorColour;
    }
    line.appendChild(name);
    if (appointment.age) {
      line.appendChild(el(doc, 'span', 'sw-appt-age', appointment.age));
    }
    if (appointment.birthday) {
      var cake = el(doc, 'span', 'sw-birthday fa-solid fa-cake-candles');
      cake.setAttribute('aria-hidden', 'true');
      line.appendChild(cake);
    }
    (appointment.badges || []).forEach(function (badge) {
      line.appendChild(badgeNode(doc, badge, opts));
    });

    var links = (appointment.links || []).filter(function (link) {
      return link.kind !== 'edit' && link.label && openable(link, opts.contextPath, opts.base);
    });
    if (links.length) {
      var linkLine = el(doc, 'span', 'sw-appt-links');
      links.forEach(function (link) {
        linkLine.appendChild(el(doc, 'span', 'sw-link-separator', '|'));
        linkLine.appendChild(linkElement(doc, link, opts));
      });
      line.appendChild(linkLine);
    }
    if (appointment.reason) {
      var reason = el(doc, 'span', 'sw-appt-reason', appointment.reason);
      reason.hidden = !opts.showReason;
      line.appendChild(reason);
    }
    if (appointment.site) {
      var site = el(doc, 'span', 'sw-appt-site', appointment.site);
      line.appendChild(site);
    }
    return [holder];
  }

  /** Badges whose title only explains the sign: a health card version or a roster status. */
  var PLAIN_BADGES = {version: true, feeForService: true, notRostered: true};

  /** The badges whose title is patient text, and the general name each has while reasons are hidden. */
  var BADGE_NAMES = {
    tickler: ['badge.tickler', 'Tickler'],
    alert: ['badge.alert', 'Alert'],
    notes: ['badge.notes', 'Notes'],
    prevention: ['badge.prevention', 'Prevention warning']
  };

  /**
   * One badge. The prevention warning is the legacy page's stop sign, with the warning as its title
   * and its text alternative; every other badge is its letter or sign. While the provider's reasons
   * are hidden the title says only what kind of badge it is: the tickler, alert, note or warning
   * itself could be read over a shoulder, as in the tooltip (tooltipLines).
   */
  function badgeNode(doc, badge, opts) {
    var name = BADGE_NAMES[badge.kind];
    var title = opts.showReason || !badge.title || PLAIN_BADGES[badge.kind] === true ? badge.title || ''
      : name ? (opts.label ? opts.label(name[0], name[1]) : name[1]) : '';
    if (badge.kind === 'prevention') {
      var sign = el(doc, 'img', 'sw-prevention-icon');
      sign.src = (opts.contextPath || '') + '/images/stop_sign.png';
      sign.width = 14;
      sign.height = 14;
      sign.alt = title;
      if (title) {
        sign.title = title;
      }
      return sign;
    }
    var mark = el(doc, 'span', 'sw-badge sw-badge-' + badge.kind, badge.text);
    if (title) {
      mark.title = title;
    }
    return mark;
  }

  /** The edit link of an appointment, or null. */
  function editLink(appointment, contextPath) {
    var links = appointment && appointment.links ? appointment.links : [];
    for (var i = 0; i < links.length; i++) {
      if (links[i].kind === 'edit' && openable(links[i], contextPath)) {
        return links[i];
      }
    }
    return null;
  }

  /** The tooltip lines shown while the provider's reasons are hidden (ScheduleRangeDto.TooltipLineDto). */
  var SHORT_TOOLTIP = {name: true, time: true};

  /**
   * The tooltip lines for an appointment. Without the reason shown, only the name and the time are
   * left, an allowlist: the type, reason, notes, tickler, alert, patient notes and prevention lines
   * (and any kind added later) can be read aloud over a shoulder.
   */
  function tooltipLines(appointment, showReason) {
    if (!appointment || appointment.restricted) {
      return [];
    }
    return (appointment.tooltip || []).filter(function (line) {
      return showReason || SHORT_TOOLTIP[line.kind] === true;
    });
  }

  function tooltipNodes(doc, lines) {
    return lines.map(function (line) {
      return el(doc, 'div', 'sw-tooltip-line sw-tooltip-' + line.kind, line.text);
    });
  }

  /**
   * A provider column header in the day and timeline views: week button, day sheet, search, flip
   * view, the name (zoom; double-click flips), the count, the reason toggle and "not on schedule".
   *
   * opts: label, open(link), week(resourceId), zoom(resourceId), flip(link), toggleReason(resourceId),
   *       zoomed (boolean), toggleReasonByProvider, contextPath
   */
  function resourceHeaderNodes(doc, resource, day, opts) {
    var holder = el(doc, 'div', 'sw-resource-header');
    var tools = el(doc, 'span', 'sw-resource-tools noprint');
    var week = el(doc, 'button', 'sw-header-button', opts.label('weekLetter', 'W'));
    week.type = 'button';
    week.title = opts.label('weekView', 'Week view');
    week.addEventListener('click', function (event) {
      event.preventDefault();
      opts.week(resource.id);
    });
    tools.appendChild(week);
    var flipLink = null;
    (resource.links || []).forEach(function (link) {
      if (!openable(link, opts.contextPath)) {
        return;
      }
      if (link.kind === 'flip') {
        flipLink = link;
        var flip = el(doc, 'button', 'sw-header-button sw-flip');
        flip.type = 'button';
        flip.title = link.title || '';
        flip.setAttribute('aria-label', (link.title || '') + ' \u2014 ' + resource.title);
        var flipIcon = el(doc, 'span', 'fa-solid fa-table-columns');
        flipIcon.setAttribute('aria-hidden', 'true');
        flip.appendChild(flipIcon);
        flip.addEventListener('click', function (event) {
          event.preventDefault();
          opts.flip(link);
        });
        tools.appendChild(flip);
        return;
      }
      var button = el(doc, 'button', 'sw-header-button sw-header-' + link.kind, link.label || '');
      button.type = 'button';
      button.title = link.title || '';
      button.addEventListener('click', function (event) {
        event.preventDefault();
        opts.open(link);
      });
      tools.appendChild(button);
    });
    holder.appendChild(tools);

    var name = el(doc, 'button', 'sw-resource-name');
    name.type = 'button';
    name.title = opts.zoomed ? opts.label('groupView', 'View all providers in the group') : opts.label('zoomView', 'zoom view');
    name.textContent = resource.title + (day ? ' (' + day.count + ')' : '');
    name.addEventListener('click', function (event) {
      event.preventDefault();
      opts.zoom(resource.id);
    });
    if (flipLink) {
      name.addEventListener('dblclick', function (event) {
        event.preventDefault();
        opts.flip(flipLink);
      });
    }
    holder.appendChild(name);

    if (opts.toggleReasonByProvider) {
      var reason = el(doc, 'button', 'sw-header-button sw-reason-toggle noprint', '*');
      reason.type = 'button';
      reason.title = opts.label('expandReason', 'Expand Reason');
      reason.setAttribute('aria-pressed', opts.reasonShown(resource.id) ? 'true' : 'false');
      reason.addEventListener('click', function (event) {
        event.preventDefault();
        opts.toggleReason(resource.id);
      });
      holder.appendChild(reason);
    }
    if (day && !day.scheduled) {
      holder.appendChild(el(doc, 'span', 'sw-not-scheduled', '[' + opts.label('notOnSchedule', 'not on Schedule') + ']'));
    }
    return [holder];
  }

  /** The template strip label (the code letter), with the description as its hover text. */
  function templateNodes(doc, template) {
    var code = el(doc, 'span', 'sw-template-code', template.code || '');
    if (template.description) {
      code.title = template.description;
    }
    return [code];
  }

  /** A month-view shift: the provider, the template and, in a multisite clinic, the site. */
  function shiftNodes(doc, shift) {
    var holder = el(doc, 'div', 'sw-shift');
    holder.appendChild(el(doc, 'span', 'sw-shift-name', shift.title));
    if (shift.template) {
      holder.appendChild(el(doc, 'span', 'sw-shift-template', shift.template));
    }
    if (shift.siteShort) {
      var site = el(doc, 'span', 'sw-shift-site', shift.siteShort);
      site.title = shift.site || shift.siteShort;
      var colour = safeColour(shift.siteColour);
      if (colour) {
        site.style.backgroundColor = colour;
      }
      holder.appendChild(site);
    }
    return [holder];
  }

  /** A number that does something when the login may (a button), else the plain number. */
  function miniLink(doc, text, action, date, title) {
    if (!action) {
      return el(doc, 'span', 'sw-mini-text', text);
    }
    var button = el(doc, 'button', 'sw-mini-link', text);
    button.type = 'button';
    if (title) {
      button.title = title;
    }
    button.addEventListener('click', function () {
      action(date);
    });
    return button;
  }

  /**
   * One month of the strip the legacy month page draws below its calendar: a Week column, then
   * Sunday to Saturday. A week number opens the week that row starts and a day number its day,
   * through onWeek and onDay when the login may see them; otherwise they are plain numbers. The
   * day numbered highlightDay is marked, as the legacy strip marks the day shown.
   *
   * @param {Document} doc the page
   * @param {number} year the year
   * @param {number} month the month, 0 for January
   * @param {Object} options weekdays (seven names from Sunday), weekLabel, weekTitle, dayTitle,
   *     highlightDay, onWeek(date) and onDay(date)
   * @returns {HTMLTableElement} the month
   */
  function miniMonthGrid(doc, year, month, options) {
    var table = el(doc, 'table', 'sw-mini-grid');
    var head = el(doc, 'thead');
    var headRow = el(doc, 'tr');
    var weekHead = el(doc, 'th', 'sw-mini-weekhead', options.weekLabel);
    weekHead.scope = 'col';
    headRow.appendChild(weekHead);
    options.weekdays.forEach(function (name, dow) {
      var cell = el(doc, 'th', dow === 0 ? 'sw-dow-sun' : dow === 6 ? 'sw-dow-sat' : '', name);
      cell.scope = 'col';
      headRow.appendChild(cell);
    });
    head.appendChild(headRow);
    table.appendChild(head);
    var body = el(doc, 'tbody');
    var lead = new Date(year, month, 1).getDay();
    var days = new Date(year, month + 1, 0).getDate();
    var rows = Math.ceil((lead + days) / 7);
    for (var row = 0; row < rows; row++) {
      var line = el(doc, 'tr');
      // Any day of the row opens its week; the first row starts on the 1st, as the legacy strip.
      var rowStart = Math.max(1, row * 7 - lead + 1);
      var week = el(doc, 'th', 'sw-mini-week');
      week.scope = 'row';
      week.appendChild(miniLink(doc, String(row + 1), options.onWeek, new Date(year, month, rowStart),
        options.weekTitle));
      line.appendChild(week);
      for (var dow = 0; dow < 7; dow++) {
        var day = row * 7 + dow - lead + 1;
        if (day < 1 || day > days) {
          line.appendChild(el(doc, 'td', 'sw-mini-blank'));
          continue;
        }
        var cell = el(doc, 'td', day === options.highlightDay ? 'sw-mini-day sw-mini-current' : 'sw-mini-day');
        cell.appendChild(miniLink(doc, String(day), options.onDay, new Date(year, month, day), options.dayTitle));
        line.appendChild(cell);
      }
      body.appendChild(line);
    }
    table.appendChild(body);
    return table;
  }

  return {
    el: el,
    safeColour: safeColour,
    openable: openable,
    hhmm: hhmm,
    isoDate: isoDate,
    isoMinute: isoMinute,
    slotRangeTitle: slotRangeTitle,
    appointmentNodes: appointmentNodes,
    editLink: editLink,
    tooltipLines: tooltipLines,
    tooltipNodes: tooltipNodes,
    resourceHeaderNodes: resourceHeaderNodes,
    templateNodes: templateNodes,
    shiftNodes: shiftNodes,
    miniMonthGrid: miniMonthGrid
  };
});
