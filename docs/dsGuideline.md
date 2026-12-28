<!--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (c) 2025. Magenta Health. All Rights Reserved.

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
-->

# Decision Support Guideline XML

[`DSGuidelineFactory.createGuidelineFromXml`](../src/main/java/io/github/carlos_emr/carlos/decisionSupport/model/DSGuidelineFactory.java)
parses guideline XML directly. The retired MyDrugref service used a separate
XML schema to check downloads. CARLOS no longer ships that schema.

## Example

```xml
<guideline title="Example">
    <conditions>
        <condition type="dxcodes" any="icd9:250"/>
    </conditions>
    <consequence>
        <warning strength="warning">Example message</warning>
    </consequence>
</guideline>
```

The `type` attribute selects a [condition module](../src/main/java/io/github/carlos_emr/carlos/decisionSupport/model/DSDemographicAccess.java).
Operators such as `any`, `all` and `not` are attributes on the condition.
The parser accepts `warning` and `recommendation` as warning strengths and
defaults to `warning` when the attribute is absent.
