<!--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (c) 2024. Magenta Health. All Rights Reserved.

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

# MCEDT and health number validation tests

The [former JUnit 4 suite](test/legacy-test-reference.md#tests-that-were-excluded)
excluded the live MCEDT conformance tests and `HinValidatorTest` from regular
Maven runs. Those exclusions ended with the JUnit 4 migration. The archived
MCEDT classes and their sample files are available in Git history.

## Running the current tests

Run the transport tests against a local HTTPS server with Java 25 and Maven.

```sh
mvn test -Dtest=EdtClientBuilderTransportUnitTest
```

The [Ontario SOAP checks](soap-metro-comparison.md#outgoing-ontario-requests)
exercise all eight EDT operations and both health card validation ports.
They run offline. Ministry conformance testing is a separate process.
