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
   * any page of this server or an absolute http or https address (the server already refused
   * anything else).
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
      // A clinic quick link may also name another page of this server: the server has checked it.
      return url.charAt(1) !== '/' && (link.kind === 'quickLink' || url.indexOf((contextPath || '') + '/') === 0);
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

  /**
   * A time of the clinic's clock ("2026-12-21T09:00:00") as a Date. Every Date of the page keeps that
   * clock in its UTC fields, FullCalendar's among them: the browser's own time zone can skip or repeat an
   * hour that the clinic's does not, and a Date of that zone cannot hold the hour skipped.
   */
  function wallTime(text) {
    return new Date(text + 'Z');
  }

  /** "HH:mm" for a Date, in the clinic's clock. */
  function hhmm(date) {
    return String(date.getUTCHours()).padStart(2, '0') + ':' + String(date.getUTCMinutes()).padStart(2, '0');
  }

  /** "yyyy-MM-dd" for a Date's day in the clinic's clock. */
  function isoDate(date) {
    return date.getUTCFullYear() + '-' + String(date.getUTCMonth() + 1).padStart(2, '0') + '-'
      + String(date.getUTCDate()).padStart(2, '0');
  }

  /** "yyyy-MM-ddTHH:mm" for a Date's minute in the clinic's clock (what /move expects). */
  function isoMinute(date) {
    return isoDate(date) + 'T' + hhmm(date);
  }

  /** "09:15am" for a minute of the day, as the legacy time column prints it (12:30 is "12:30pm"). */
  function ampm(minute) {
    var hour = Math.floor(minute / 60) % 24;
    var shown = hour > 12 ? hour - 12 : hour;
    return String(shown).padStart(2, '0') + ':' + String(minute % 60).padStart(2, '0') + (hour < 12 ? 'am' : 'pm');
  }

  /** The legacy time column's hover text for a slot: "09:00am - 09:14am". One cut short by midnight ends there. */
  function slotRangeTitle(startMinute, slotMinutes) {
    var length = Math.max(1, Number(slotMinutes) || 1);
    return ampm(startMinute) + ' - ' + ampm(Math.min(1439, startMinute + length - 1));
  }

  /**
   * Keeps Enter and Space on a control inside an appointment to that control: the appointment opens
   * its edit form for the same keys, and would open it instead of what the control is for.
   */
  function ownKeys(node) {
    node.addEventListener('keydown', function (event) {
      if (event.key === 'Enter' || event.key === ' ') {
        event.stopPropagation();
      }
    });
    return node;
  }

  /**
   * The address a link shows while it is only pointed at: a browser writes it at the foot of the window,
   * where the patient's reason would be read while reasons are hidden, and a health number at any time.
   */
  function shownAddress(link, showReason) {
    if (link.warning) {
      return '#';
    }
    return showReason ? link.url : link.url.replace(/([?&](?:reason|reasonCode)=)[^&#]*/g, '$1');
  }

  // The elements that show more or less with the provider's reason setting, each with what it does for
  // either: a list of function(shown).
  var reasonParts = new WeakMap();

  /** Draws a part for the reason setting, now and each time showReasons is told another. */
  function followReasons(node, shown, draw) {
    reasonParts.set(node, (reasonParts.get(node) || []).concat(draw));
    draw(!!shown);
  }

  /** Shows or hides, in an appointment or a heading already drawn, all that the reason setting decides. */
  function showReasons(node, shown) {
    (reasonParts.get(node) || []).forEach(function (draw) {
      draw(!!shown);
    });
    Array.prototype.forEach.call(node.childNodes || [], function (child) {
      showReasons(child, shown);
    });
  }

  /**
   * Reversing a bill: a button, because the server takes it only as a POST, which the page sends once
   * the question before it is answered. A link's address, opened in a new tab by hand, would be refused.
   */
  function unbillButton(doc, link, opts) {
    var button = el(doc, 'button', 'sw-link sw-link-' + link.kind, link.label || '');
    button.type = 'button';
    button.setAttribute('data-sw-control', link.kind + ' ' + (link.label || ''));
    if (link.title) {
      button.title = link.title;
    }
    button.addEventListener('click', function (event) {
      event.preventDefault();
      event.stopPropagation();
      opts.open(link);
    });
    return ownKeys(button);
  }

  /**
   * The link element for a server link: a real address (so it can be opened in a new tab by hand)
   * whose click the page turns into the legacy popup. opts.byHand(link, event), if given, is told when
   * the middle button or the right one's menu is used on it, and answers whether the page opens it itself.
   */
  function linkElement(doc, link, opts) {
    var anchor = el(doc, 'a', 'sw-link sw-link-' + link.kind, link.label || '');
    var shown = '';
    followReasons(anchor, opts.showReason, function (reasons) {
      shown = shownAddress(link, reasons);
      if (anchor.getAttribute('aria-disabled') !== 'true') {
        anchor.href = shown;
      }
    });
    var whole = shownAddress(link, false) === link.url;
    if (!whole || opts.held || opts.byHand) {
      // Opened by hand, with the middle button or from the right one's menu, it is the whole address: the
      // browser reads it right after these events. A link the page holds back opens neither way: it answers
      // as its click does.
      ['auxclick', 'contextmenu'].forEach(function (type) {
        anchor.addEventListener(type, function (event) {
          if (anchor.getAttribute('aria-disabled') === 'true') {
            return;
          }
          if (opts.held && opts.held(link)) {
            event.preventDefault();
            opts.open(link);
            return;
          }
          if (opts.byHand && opts.byHand(link, event)) {
            event.preventDefault();
            return;
          }
          if (whole) {
            return;
          }
          anchor.href = link.url;
          setTimeout(function () {
            if (anchor.getAttribute('aria-disabled') !== 'true') {
              anchor.href = shown;
            }
          }, 0);
        });
      });
    }
    anchor.setAttribute('data-sw-control', link.kind + ' ' + (link.label || ''));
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
    return ownKeys(anchor);
  }

  /** A line of an appointment's tooltip, or an empty text. */
  function tooltipText(appointment, kind) {
    return (appointment.tooltip || []).filter(function (line) {
      return line.kind === kind;
    }).map(function (line) {
      return line.text;
    }).join(' ');
  }

  /** The patient's whole name: the cell has it cut to the provider's limit. */
  function fullName(appointment) {
    return tooltipText(appointment, 'name') || appointment.name || '';
  }

  /** Text announced by a screen reader for an appointment's time and whole name. */
  function spokenText(appointment, name) {
    var time = tooltipText(appointment, 'time')
      || String(appointment.start).slice(11, 16) + '-' + String(appointment.end).slice(11, 16);
    var labelName = name !== undefined ? name : (appointment.restricted ? '' : fullName(appointment));
    return time + ' ' + (labelName ? labelName + ' ' : '');
  }

  /**
   * An appointment's time and whole name for a screen reader. The page shows the time only by the place
   * the appointment is in, and two patients' cut names can be the same.
   */
  function spokenNode(doc, appointment, name) {
    var node = el(doc, 'span', 'sw-spoken', spokenText(appointment, name));
    node.setAttribute('data-sw-spoken', 'true');
    return node;
  }

  /** The text a restricted (hidden) appointment shows. */
  function restrictedNodes(doc, appointment, opts) {
    var holder = el(doc, 'div', 'sw-appt sw-appt-restricted');
    holder.appendChild(spokenNode(doc, appointment, ''));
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
    line.appendChild(spokenNode(doc, appointment, fullName(appointment)));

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
        // Which control this is, so that it can be found again once the visit has been drawn again.
        button.setAttribute('data-sw-control', 'status');
        button.setAttribute('aria-label', appointment.statusTitle || appointment.status || '');
        button.appendChild(icon);
        button.addEventListener('click', function (event) {
          event.preventDefault();
          event.stopPropagation();
          opts.changeStatus(appointment);
        });
        line.appendChild(ownKeys(button));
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
      line.appendChild(namedIcon(doc, 'sw-urgent fa-solid fa-triangle-exclamation',
        opts.label('critical', 'Critical appointment')));
    }
    var doctorColour = safeColour(appointment.doctorColour);
    if (doctorColour) {
      // A swatch beside the name, as in the legacy cell. As the name's own colour it could match the
      // status colour behind it, and the name could not be read.
      var doctor = el(doc, 'span', 'sw-doctor-chip');
      doctor.setAttribute('aria-hidden', 'true');
      doctor.style.backgroundColor = doctorColour;
      line.appendChild(doctor);
    }
    // Both are in the spoken name (sw-spoken).
    var name = el(doc, 'span', 'sw-appt-name', appointment.name || '');
    name.setAttribute('aria-hidden', 'true');
    line.appendChild(name);
    if (appointment.age) {
      var age = el(doc, 'span', 'sw-appt-age', appointment.age);
      age.setAttribute('aria-hidden', 'true');
      line.appendChild(age);
    }
    if (appointment.birthday) {
      line.appendChild(namedIcon(doc, 'sw-birthday fa-solid fa-cake-candles', opts.label('birthday', "Patient's birthday")));
    }
    var tickler = (appointment.links || []).filter(function (link) {
      return link.kind === 'tickler' && openable(link, opts.contextPath, opts.base);
    })[0];
    (appointment.badges || []).forEach(function (badge) {
      line.appendChild(badgeNode(doc, badge, opts, badge.kind === 'tickler' ? tickler : null));
    });

    var links = (appointment.links || []).filter(function (link) {
      return link.kind !== 'edit' && link.label
        && (link.kind === 'blockedQuickLink' || openable(link, opts.contextPath, opts.base));
    });
    if (links.length) {
      var linkLine = el(doc, 'span', 'sw-appt-links');
      links.forEach(function (link) {
        linkLine.appendChild(el(doc, 'span', 'sw-link-separator', '|'));
        if (link.kind === 'blockedQuickLink') {
          var blocked = el(doc, 'span', 'sw-blocked-quick-link blocked-quick-link', link.label);
          blocked.tabIndex = 0;
          blocked.setAttribute('data-sw-control', link.kind + ' ' + link.label);
          blocked.setAttribute('role', 'link');
          blocked.setAttribute('aria-disabled', 'true');
          blocked.title = link.title;
          blocked.addEventListener('click', function (event) {event.stopPropagation();});
          blocked.addEventListener('keydown', function (event) {
            if (event.key === 'Enter' || event.key === ' ') {
              event.preventDefault();
              event.stopPropagation();
            }
          });
          linkLine.appendChild(blocked);
          var explanation = el(doc, 'span', 'blocked-quick-link-reason', link.title);
          explanation.setAttribute('aria-hidden', 'true');
          linkLine.appendChild(explanation);
          return;
        }
        linkLine.appendChild(link.kind === 'unbill' ? unbillButton(doc, link, opts) : linkElement(doc, link, opts));
      });
      line.appendChild(linkLine);
    }
    if (appointment.reason) {
      var reason = el(doc, 'span', 'sw-appt-reason', appointment.reason);
      followReasons(reason, opts.showReason, function (shown) {
        reason.hidden = !shown;
      });
      line.appendChild(reason);
    }
    if (appointment.site) {
      var site = el(doc, 'span', 'sw-appt-site', appointment.site);
      line.appendChild(site);
    }
    // Shown only at the end of a line that is cut off, and for the mouse: the keyboard opens the line
    // by coming to it, and a screen reader reads all of it in any case.
    var more = el(doc, 'button', 'sw-appt-more noprint', '\u2026');
    more.type = 'button';
    more.tabIndex = -1;
    more.setAttribute('aria-hidden', 'true');
    more.setAttribute('data-sw-more', 'true');
    // A mouse click leaves the focus on it.
    holder.appendChild(ownKeys(more));
    return [holder];
  }

  /** An icon that means something: its meaning on hover and to a screen reader. */
  function namedIcon(doc, className, name) {
    var icon = el(doc, 'span', className);
    icon.setAttribute('role', 'img');
    icon.setAttribute('aria-label', name);
    icon.title = name;
    return icon;
  }

  /**
   * Puts a sign with a name over each link of a visit that waits for the server, and takes it off again.
   * Over the link, which keeps its size: the next click must not land on a neighbour that moved.
   */
  function showOpening(doc, visit, name, opening) {
    Array.prototype.forEach.call(visit.querySelectorAll('[data-sw-control]'), function (link) {
      var sign = link.querySelector('[data-sw-opening]');
      var waits = opening(link.getAttribute('data-sw-control').split(' ')[0]);
      if (waits && !sign) {
        sign = namedIcon(doc, 'sw-opening noprint fa-solid fa-hourglass-half', name);
        sign.setAttribute('data-sw-opening', 'true');
        link.appendChild(sign);
      } else if (sign && !waits) {
        link.removeChild(sign);
      }
    });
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
   * itself could be read over a shoulder, as in the tooltip (tooltipLines). With a link, the badge
   * opens it: the tickler sign opens the patient's ticklers, as on the legacy day sheet.
   */
  function badgeNode(doc, badge, opts, link) {
    var name = BADGE_NAMES[badge.kind];
    function title(shown) {
      return shown || !badge.title || PLAIN_BADGES[badge.kind] === true ? badge.title || ''
        : name ? (opts.label ? opts.label(name[0], name[1]) : name[1]) : '';
    }
    if (badge.kind === 'prevention') {
      var sign = el(doc, 'img', 'sw-prevention-icon');
      sign.src = (opts.contextPath || '') + '/images/stop_sign.png';
      sign.width = 14;
      sign.height = 14;
      followReasons(sign, opts.showReason, function (shown) {
        sign.alt = title(shown);
        sign.title = title(shown);
      });
      return sign;
    }
    var mark = link ? linkElement(doc, {kind: link.kind, url: link.url, label: badge.text, window: link.window,
      width: link.width, height: link.height}, opts) : el(doc, 'span', '', badge.text);
    mark.className += (link ? ' ' : '') + 'sw-badge sw-badge-' + badge.kind;
    followReasons(mark, opts.showReason, function (shown) {
      mark.title = title(shown);
      if (link && title(shown)) {
        mark.setAttribute('aria-label', title(shown));
      }
    });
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
   * Adds the site a provider works at that day, in a multisite clinic: its short name on its colour, the
   * whole name on hover. A visit dragged there keeps its own site, so the two must be easy to compare.
   */
  function addDaySite(doc, holder, day) {
    if (!day || !day.site) {
      return;
    }
    var site = el(doc, 'span', 'sw-day-site', day.siteShort || day.site);
    site.title = day.site;
    var colour = safeColour(day.siteColour);
    if (colour) {
      site.style.backgroundColor = colour;
    }
    holder.appendChild(site);
  }

  /**
   * A provider column header in the day and timeline views: week button, day sheet, search, flip
   * view, the name (zoom; double-click flips), the count, the day's site, the reason toggle and
   * "not on schedule".
   *
   * opts: label, open(link), week(resourceId), zoom(resourceId), flip(link), toggleReason(resourceId),
   *       zoomed (boolean), toggleReasonByProvider, contextPath
   */
  function resourceHeaderNodes(doc, resource, day, opts) {
    var holder = el(doc, 'div', 'sw-resource-header');
    var tools = el(doc, 'span', 'sw-resource-tools noprint');

    /** Says on hover what a button does. Every column has the same ones: its name adds whose it is. */
    function describe(button, title) {
      button.title = title;
      button.setAttribute('aria-label', (title ? title + ' \u2014 ' : '') + resource.title);
    }

    var week = el(doc, 'button', 'sw-header-button', opts.label('weekLetter', 'W'));
    week.type = 'button';
    describe(week, opts.label('weekView', 'Week view'));
    week.setAttribute('data-sw-control', 'week');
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
        describe(flip, link.title || '');
        flip.setAttribute('data-sw-control', 'flip');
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
      describe(button, link.title || link.label || '');
      button.setAttribute('data-sw-control', link.kind);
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
    name.setAttribute('data-sw-control', 'zoom');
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
    addDaySite(doc, holder, day);

    if (opts.toggleReasonByProvider) {
      var reason = el(doc, 'button', 'sw-header-button sw-reason-toggle noprint', '*');
      reason.type = 'button';
      describe(reason, opts.label('expandReason', 'Expand Reason'));
      reason.setAttribute('data-sw-control', 'reason');
      followReasons(reason, opts.reasonShown(resource.id), function (shown) {
        reason.setAttribute('aria-pressed', shown ? 'true' : 'false');
      });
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

  /** The colour the legacy day sheet gives a template code that has none of its own. */
  var TEMPLATE_COLOUR = '#486ebd';

  /** The minute of the day of a server time ("2026-12-21T09:15:00"). */
  function minuteOfDay(time) {
    return Number(String(time).slice(11, 13)) * 60 + Number(String(time).slice(14, 16));
  }

  /** The minute of the day of a clock time ("08:00:00", "24:00:00"). */
  function clockMinute(time) {
    return Number(String(time).slice(0, 2)) * 60 + Number(String(time).slice(3, 5));
  }

  /**
   * The template strip of one interval, as the legacy day sheet draws it: a narrow band in the code's
   * full colour with its letter on every slot, and its description on hover. Beside the
   * appointments, never under them, so a booked slot still says what its time was kept for.
   *
   * @param {Document} doc the page
   * @param {Object} template the interval (ScheduleRangeDto.TemplateEventDto)
   * @param {Object} grid the column's slots: slotMinutes, slotMinTime and slotMaxTime
   * @param {boolean} row whether the slots run along a row (the timeline), not down a column
   * @returns {HTMLElement[]} the strip, its cells sized by the minutes each covers
   */
  function templateNodes(doc, template, grid, row) {
    var strip = el(doc, 'div', 'sw-template-strip' + (row ? ' sw-template-row' : ''));
    var colour = safeColour(template.colour) || TEMPLATE_COLOUR;
    // White letters on the legacy sheet's own blue, black on a colour the clinic chose.
    var plain = colour.toLowerCase() === TEMPLATE_COLOUR;
    var first = clockMinute(grid.slotMinTime);
    var from = Math.max(first, minuteOfDay(template.start));
    var to = Math.min(clockMinute(grid.slotMaxTime), endMinute(template));
    var slot = Math.max(1, Number(grid.slotMinutes) || 15);
    while (from < to) {
      var next = Math.min(to, first + (Math.floor((from - first) / slot) + 1) * slot);
      var cell = el(doc, 'span', 'sw-template-code' + (plain ? ' sw-template-plain' : ''), template.code || '');
      cell.style.backgroundColor = colour;
      cell.style.flexGrow = String(next - from);
      cell.title = (template.description ? template.description + ', ' : '') + slotRangeTitle(from, next - from);
      strip.appendChild(cell);
      from = next;
    }
    return [strip];
  }

  /**
   * A column's own slots, drawn when the providers on the screen do not all have the same slot length:
   * a line and its time for each, as every provider's column of the legacy day sheet has.
   *
   * @param {Document} doc the page
   * @param {number} slotMinutes the column's slot length
   * @param {Object} grid the hours on the screen: slotMinTime and slotMaxTime
   * @returns {HTMLElement[]} the rows, sized by the minutes each covers
   */
  function slotNodes(doc, slotMinutes, grid) {
    var rows = el(doc, 'div', 'sw-slot-rows');
    var end = clockMinute(grid.slotMaxTime);
    for (var from = clockMinute(grid.slotMinTime); from < end; from += slotMinutes) {
      var row = el(doc, 'div', 'sw-slot-row');
      row.style.flexGrow = String(Math.min(slotMinutes, end - from));
      row.appendChild(el(doc, 'span', 'sw-slot-time ' + (from % 60 === 0 ? 'sw-time-00' : 'sw-time-not00'),
        clockText(from)));
      rows.appendChild(row);
    }
    return [rows];
  }

  function clockText(minute) {
    return String(Math.floor(minute / 60)).padStart(2, '0') + ':' + String(minute % 60).padStart(2, '0');
  }

  /** The minute a visit or an interval ends: one that ends at midnight ends on the next date. */
  function endMinute(item) {
    return String(item.end).slice(0, 10) === String(item.start).slice(0, 10) ? minuteOfDay(item.end) : 1440;
  }

  /**
   * A day sheet, or a provider's week, for paper. To a printer FullCalendar's grid is one picture: a page
   * break cuts through the visits it falls on, only the first sheet says whose column is whose, and a
   * timeline ends at the paper's edge. The rows of a table stay whole and its head is on every sheet.
   *
   * @param {Document} doc the page
   * @param {Object} grid the hours and the slot length: slotMinTime, slotMaxTime and slotMinutes
   * @param {Object[]} columns each with heading (nodes), scheduled, templates (as the server sends them)
   *   and visits: start, end, colour, name and nodes. A visit outside the hours goes in the row nearest it.
   * @returns {HTMLElement} the table
   */
  function paperTable(doc, grid, columns) {
    var first = clockMinute(grid.slotMinTime);
    var last = clockMinute(grid.slotMaxTime);
    var table = el(doc, 'table', 'sw-paper');
    var head = el(doc, 'thead');
    var titles = el(doc, 'tr');
    titles.appendChild(el(doc, 'th', 'sw-paper-time'));
    columns.forEach(function (column) {
      var title = el(doc, 'th', column.scheduled ? '' : 'sw-lane-unscheduled');
      column.heading.forEach(function (node) {
        title.appendChild(node);
      });
      titles.appendChild(title);
    });
    head.appendChild(titles);
    table.appendChild(head);
    var body = el(doc, 'tbody');
    var slot = Math.max(1, Number(grid.slotMinutes) || 15);
    for (var from = first; from < last; from += slot) {
      body.appendChild(paperRow(doc, from, Math.min(last, from + slot), first, last, columns));
    }
    table.appendChild(body);
    return table;
  }

  function paperRow(doc, from, to, first, last, columns) {
    var row = el(doc, 'tr');
    row.appendChild(el(doc, 'th', 'sw-paper-time', clockText(from)));
    columns.forEach(function (column) {
      var cell = el(doc, 'td', column.scheduled ? '' : 'sw-lane-unscheduled');
      var line = el(doc, 'div', 'sw-paper-line');
      column.templates.forEach(function (template) {
        if (minuteOfDay(template.start) < to && endMinute(template) > from) {
          line.appendChild(el(doc, 'span', 'sw-paper-code', template.code || ''));
        }
      });
      column.visits.forEach(function (visit) {
        var start = minuteOfDay(visit.start);
        var end = endMinute(visit);
        var placed = Math.min(Math.max(start, first), last - 1);
        var part = null;
        if (placed >= from && placed < to) {
          part = el(doc, 'div', 'sw-paper-visit');
          if (start !== from || end !== to) {
            part.appendChild(el(doc, 'span', 'sw-paper-span', clockText(start) + '\u2013' + clockText(end)));
          }
          visit.nodes.forEach(function (node) {
            part.appendChild(node);
          });
        } else if (placed < from && end > from) {
          // The visit goes on: its time must not look free.
          part = el(doc, 'div', 'sw-paper-visit', '\u2193 ' + visit.name);
        }
        if (part) {
          part.style.backgroundColor = visit.colour || '';
          line.appendChild(part);
        }
      });
      cell.appendChild(line);
      row.appendChild(cell);
    });
    return row;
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

  /**
   * A number that does something when the login may (a button), else the plain number. The button is
   * announced by its name: read out on its own, a number says neither its month nor what it opens.
   */
  function miniLink(doc, text, action, date, name, control, title) {
    if (!action) {
      return el(doc, 'span', 'sw-mini-text', text);
    }
    var button = el(doc, 'button', 'sw-mini-link', text);
    button.type = 'button';
    button.setAttribute('data-sw-control', control);
    button.setAttribute('aria-label', name);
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
   * @param {Object} options weekdays (seven names from Sunday), weekLabel, weekTitle, highlightDay,
   *     side ('prev' or 'next', which starts the key of each control), onWeek(date) and onDay(date),
   *     and with them weekName(date, number) and dayName(date): what each is announced as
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
    var lead = new Date(Date.UTC(year, month, 1)).getUTCDay();
    var days = new Date(Date.UTC(year, month + 1, 0)).getUTCDate();
    var rows = Math.ceil((lead + days) / 7);
    for (var row = 0; row < rows; row++) {
      var line = el(doc, 'tr');
      // Any day of the row opens its week; the first row starts on the 1st, as the legacy strip.
      var rowStart = Math.max(1, row * 7 - lead + 1);
      var weekDate = new Date(Date.UTC(year, month, rowStart));
      var week = el(doc, 'th', 'sw-mini-week');
      week.scope = 'row';
      week.appendChild(miniLink(doc, String(row + 1), options.onWeek, weekDate,
        options.onWeek && options.weekName(weekDate, row + 1), options.side + ' week ' + isoDate(weekDate), options.weekTitle));
      line.appendChild(week);
      for (var dow = 0; dow < 7; dow++) {
        var day = row * 7 + dow - lead + 1;
        if (day < 1 || day > days) {
          line.appendChild(el(doc, 'td', 'sw-mini-blank'));
          continue;
        }
        var cell = el(doc, 'td', day === options.highlightDay ? 'sw-mini-day sw-mini-current' : 'sw-mini-day');
        var date = new Date(Date.UTC(year, month, day));
        cell.appendChild(miniLink(doc, String(day), options.onDay, date, options.onDay && options.dayName(date),
          options.side + ' ' + isoDate(date)));
        line.appendChild(cell);
      }
      body.appendChild(line);
    }
    table.appendChild(body);
    return table;
  }

  return {
    TEMPLATE_COLOUR: TEMPLATE_COLOUR,
    el: el,
    safeColour: safeColour,
    openable: openable,
    wallTime: wallTime,
    hhmm: hhmm,
    isoDate: isoDate,
    isoMinute: isoMinute,
    slotRangeTitle: slotRangeTitle,
    appointmentNodes: appointmentNodes,
    showReasons: showReasons,
    showOpening: showOpening,
    editLink: editLink,
    tooltipLines: tooltipLines,
    tooltipNodes: tooltipNodes,
    addDaySite: addDaySite,
    resourceHeaderNodes: resourceHeaderNodes,
    clockMinute: clockMinute,
    templateNodes: templateNodes,
    slotNodes: slotNodes,
    fullName: fullName,
    spokenText: spokenText,
    paperTable: paperTable,
    shiftNodes: shiftNodes,
    miniMonthGrid: miniMonthGrid
  };
});
