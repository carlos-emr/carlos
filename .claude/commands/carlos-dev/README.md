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

# CARLOS Developer Commands

This namespace contains slash commands for CARLOS EMR developer workflow automation.

## Available Commands

| Command | Description |
|---------|-------------|
| `/carlos-dev:resetsql-developer` | Reset dev database data and reload development.sql with FAKE name patch |

## Command Details

### `/carlos-dev:resetsql-developer`

Resets the developer database to a clean state by:
1. Truncating all data tables (schema preserved)
2. Loading fresh demo data from `development.sql`
3. Applying the FAKE name sanitization patch

**Use when:**
- Database data is corrupted or inconsistent
- You need a fresh start with known test data
- After testing destructive operations on patient data

**Safe to use:**
- Schema is preserved (TRUNCATE, not DROP)
- Reference data tables are not affected
- FAKE patch is idempotent

**Login after reset:**
- Username: `carlosdoc`
- Password: `carlos2026`

## Adding New Commands

To add a new developer command:

1. Create a new `.md` file in this directory
2. Add YAML frontmatter with:
   - `description`: Brief description shown in command list
   - `allowed-tools`: List of Bash commands the command can execute
3. Document the execution steps clearly
4. Test the command in a devcontainer environment

## Security Notes

These commands are designed for **isolated devcontainer environments only**:
- Passwords are hardcoded for development convenience
- Commands operate on synthetic/test data only
- Do NOT use in production or shared environments
