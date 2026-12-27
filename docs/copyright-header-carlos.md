# CARLOS Project Copyright Header

## For New Files

Check [NOTICE.md](../NOTICE.md#licence-of-each-file) and the applicable `REUSE.toml` for the
component licence. The new JDBC connection factories, checkout logic, HikariCP bridge and
generated forwarding classes use `AGPL-3.0-or-later`. The inherited `CarlosDataSource` keeps
its St. Michael's Hospital notice and `GPL-3.0-or-later` licence.

The following header applies to new files under `GPL-3.0-or-later`.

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

### Accepted short form

New files may instead carry the SPDX short form, which states the same licence and copyright
holder in two lines and is what most files added since 2026 use:

```java
/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
```

For new CARLOS files under the AGPL, use `SPDX-License-Identifier: AGPL-3.0-or-later` in the
short form. Choose one header per file. The
short form is **only** for files CARLOS created. A file inherited from OSCAR or OpenO keeps its
original notice in full (see below), and a short form must never replace an existing header.

### Files under `scripts/`

New files in `scripts/` use **AGPL-3.0-or-later**, on one line after any `#!` line:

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

Code samples in a page keep the licence of the code they come from.

## When Modifying Existing Files

When making **functional changes** (not just namespace changes) to existing files:

1. **Preserve the copyright notice** (required by GPL)
2. **Add a modification notice** after the existing copyright
3. **Update the "written for" section** to acknowledge heritage and current project

### Example - Modified McMaster File:

```java
/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

1. **New files** use the CARLOS header for the component licence listed in `NOTICE.md`.
2. **Modified files**: Preserve copyright AND GPL version, update "written for", add modification notice
3. **Namespace-only changes**: Do NOT add modification notices (documented in NOTICE.md)
4. **Never remove**: Existing copyright notices (GPL requirement)
5. **Never change**: The GPL version (GPL2, GPL3, GPL3+, etc.) - preserve exactly as-is. The one
   exception was deliberate: on `release/2026.08` every GPL-2.0-or-later notice took up its "any later
   version" option and now names version 3 (`scripts/legal/relicense_gpl3_headers.py --check` keeps it
   that way). A GPL-2.0-only notice is never changed
6. **Year**: Use the current year (2026+) for new contributions
