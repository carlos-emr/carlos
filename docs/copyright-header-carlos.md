# CARLOS Project Copyright Header

## For New Files

### Which licence a new file gets

Truly new work is under **AGPL-3.0-or-later**. If a file is derived from a file under the GPL, technically or in its
creative expression, it is under **GPL-3.0-or-later**. That holds whether the notice of the source says
"version 2 or any later version" or "version 3 or any later version". Notices of the first kind in this repository were
changed to version 3, so most sources name version 3 today.

What counts is where the content comes from, not whether git shows a new file.

- **Truly new**: written for CARLOS and not along an older text. A class that only calls older code is new.
- **Derived**: copied, moved, split off, merged, translated or rewritten along an older text. It stays derived when
  names and form have changed and only the structure, the order of the steps, the texts or the SQL come from there.
- A file with both kinds of content is under GPL-3.0-or-later as a whole.
- A file derived from an AGPL file is under AGPL-3.0-or-later.
- When in doubt, treat the file as derived.
- Take nothing out of a file that allows GPL version 2 **only**. Leave the code in that file and ask the project owner.

A derived file carries the original copyright notice in full, then the modification notice and the name of the file it
comes from. If it comes from several files, it carries every notice that differs. Where CARLOS wrote a part of the file,
CARLOS's own copyright line stands below the original one. The [short form](#header-of-a-truly-new-file) never takes the
place of an original notice.

Three examples:

- `billings/ca/bc/service/BcBillingCodeService.java` searches diagnoses, service codes and referral doctors for a bill. The
  class was newly written, but the search patterns and the way a description is changed come from
  `billingDigNewSearch.jsp` and similar pages of McMaster University. It is under GPL-3.0-or-later with McMaster's notice.
- `appointment/service/AppointmentSlotLockService.java` locks a time slot while somebody books it. It shares hardly a line
  with `PageMonitoring2Action.java`, but takes the same steps in the same order. It is under GPL-3.0-or-later with
  McMaster's notice.
- `app/mvc/PageDispatcherServlet.java` and most of the package `app/mvc` were written for CARLOS against the interfaces of
  Spring. They are under AGPL-3.0-or-later. `PageExceptionResolver.java` in the same package tells failures apart as the
  older `CarlosExceptionMappingInterceptor.java` did, in the same order. It is under GPL-3.0-or-later with CARLOS's notice.

[NOTICE.md](../NOTICE.md#licence-of-each-file) and the applicable `REUSE.toml` name the licence of the existing
components. The new JDBC connection factories, checkout logic, HikariCP bridge and
generated forwarding classes use `AGPL-3.0-or-later`. The inherited `CarlosDataSource` keeps
its St. Michael's Hospital notice and `GPL-3.0-or-later` licence.

### Header of a truly new file

This is the short form:

```java
/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
```

### Header of a file derived from a CARLOS file under the GPL

A file derived from a file of somebody else keeps that notice instead: see the
[example below](#example---modified-mcmaster-file).

```java
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
```

Many CARLOS files under the GPL carry only the short form with `GPL-3.0-or-later`. A file derived from one of them may do
the same and adds the name of the file it comes from. The short form alone is **only** for content CARLOS wrote. It must
never replace an existing header: a file inherited from OSCAR or OpenO keeps its original notice in full (see below).

### Files under `scripts/`

Truly new files in `scripts/` use **AGPL-3.0-or-later**, on one line after any `#!` line:

```python
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
```

List a file that cannot hold a comment in [`scripts/REUSE.toml`](../scripts/REUSE.toml).

### Documentation

New pages in `docs/` use **CC BY 4.0**:

```html
<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->
```

Code samples in a page keep the licence of the code they come from, and text taken over from an older page keeps the
terms of that page.

## When Modifying Existing Files

When making **functional changes** (not just namespace changes) to existing files:

1. **Preserve the copyright notice** (required by GPL)
2. **Add a modification notice** after the existing copyright
3. **Update the "written for" section** to acknowledge heritage and current project

### Example - Modified McMaster File:

```java
/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */
```

### Example - Modified CRICH/St. Michael's File:

```java
/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * [GPL text preserved...]
 *
 * Originally written for Centre for Research on Inner City Health, St. Michael's Hospital.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */
```

## Guidelines

1. **New files**: ask first [where the content comes from](#which-licence-a-new-file-gets). Truly new work is under the AGPL,
   derived work under the GPL with the original notice.
2. **Modified files**: Preserve copyright AND GPL version, update "written for", add modification notice
3. **Namespace-only changes**: Do NOT add modification notices (documented in NOTICE.md)
4. **Never remove**: Existing copyright notices (GPL requirement)
5. **Never change**: The GPL version (GPL2, GPL3, GPL3+, etc.) - preserve exactly as-is. The one
   exception was deliberate: on `release/2026.08` every GPL-2.0-or-later notice took up its "any later
   version" option and now names version 3 (`scripts/legal/relicense_gpl3_headers.py --check` keeps it
   that way). A GPL-2.0-only notice is never changed
6. **Year**: Use the current year (2026+) for new contributions
