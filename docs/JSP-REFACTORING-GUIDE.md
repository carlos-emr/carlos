<!--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (c) 2026. Magenta Health. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; either version 3
  of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program; if not, write to the Free Software
  Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

  This software was written for
  Magenta Health
  Toronto, Ontario, Canada

  Modifications by CARLOS Contributors, 2026.
-->
# A new look for an old page

[Pages that only draw](architecture/pages.md) is the standard for the inside of a page: its Java, its values, its scripts,
its events and its windows. Read that first.

This page is about the outside: the HTML and the style. Change the two in separate commits. While the Java and the scripts
move out of a page, its HTML stays the same, because that is how you prove that nothing else has changed. A new look comes
afterwards, or before, and the user sees it.

## What has to stay

- The `name` of every form field, hidden fields included. The handler reads them.
- The addresses, and which button sends the form.
- The ids, names and classes that scripts, other windows and browser checks use. Search `src/main/webapp` and `scripts/`.
- The order of the Tab key, the focus after opening, and what Enter does.
- What is printed, if the page is printed.

## HTML

Begin with `<!DOCTYPE html>` and `<html lang="${pageContext.response.locale.language}">`. Put the texts into the bundles, see
[the translation standards](I18N-STANDARDS.md) and [the checklist](I18N-CONVERSION-CHECKLIST.md).

| Old | New |
| --- | --- |
| `<table>` for the layout | `<div class="row">` with `<div class="col-…">`. Tables stay for data |
| `<font>`, `bgcolor`, `width` | Classes |
| `<center>` | `text-center` |
| `<b>`, `<i>` for emphasis | `<strong>`, `<em>` |
| `<br>` for space | `mb-3` and other spacing classes |
| A text beside a field | `<label for="…">` |

## Bootstrap

`WEB-INF/jsp/includes/global-head.jspf` links Bootstrap 5, the icons and the styles of CARLOS from the application. Do not
link anything from another server. A page that shows an eForm must not have Bootstrap, see
[eForm chrome](eform-chrome-bootstrap-scope.md).

| Old | New |
| --- | --- |
| A text field, `<textarea>` | `form-control` |
| `<select>` | `form-select` |
| A button | `btn btn-primary` for the main one, `btn-secondary` for the others, `btn-danger` to delete |
| A message | `alert alert-warning` |
| A box | `card` with `card-header`, `card-body`, `card-footer` |
| Two columns | `col-12 col-md-6`, so that they stack on a small screen |

```jsp
<div class="mb-3 row">
    <label for="appointmentDate" class="col-sm-3 col-form-label"><fmt:message key="appointment.date"/></label>
    <div class="col-sm-9">
        <input type="date" class="form-control" id="appointmentDate" name="appointment_date"
               value="${carlos:forHtmlAttribute(page.date)}">
    </div>
</div>
```

A form needs no code for the CSRF token if it has `method="post"` and a real address, see
[CSRF protection](csrf-protection-architecture.md).

## Check it

Use the page with the mouse, with the keyboard alone, in a narrow window and in print. Take a picture before and after in
the same size. [Clinical workflow browser checks](ui-tests/clinical-workflow-browser-checks.md) says how to run and write
the checks.
