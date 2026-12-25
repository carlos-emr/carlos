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

# Decision Support Guideline XSD Schema

## Overview
The `dsGuideline.xsd` file is an XML Schema Definition that validates the structure of decision support guidelines used by the CARLOS EMR system. These guidelines are used to provide clinical decision support based on various patient conditions.

## Location History
- **Originally**: `/src/main/resources/k2a/dsGuideline.xsd` - Was incorrectly placed in a K2A-specific directory
- **Current**: `/src/main/resources/dsGuideline.xsd` - Moved to resources root as part of K2A removal (August 2025)

## Purpose
This schema is used by the `DSServiceMyDrugref` service to validate XML guideline documents retrieved from the MyDrugref service. The validation ensures that guideline XML documents conform to the expected structure before they are processed and stored in the system.

## Schema Structure
The schema defines a guideline structure with the following components:

### Condition Types
- **age**: Age-based conditions for guidelines
- **sex**: Gender-specific conditions
- **dxcodes**: Diagnosis code conditions (ICD codes)
- **drugs**: Drug/medication-related conditions
- **notes**: Clinical note-based conditions

### Consequence Types
- **warning**: Clinical warnings to display
- **strength**: Strength recommendations
- **patientConsent**: Patient consent requirements

## Usage
The schema is referenced in:
- `org.oscarehr.decisionSupport.service.DSServiceMyDrugref.java` - Method `isValidGuidelineXml()`

## Example Guideline XML
```xml
<guideline>
    <conditions>
        <condition type="age">
            <value>65</value>
            <operator>greater_than</operator>
        </condition>
        <condition type="drugs">
            <value>warfarin</value>
        </condition>
    </conditions>
    <consequences>
        <consequence type="warning">
            <value>Monitor INR closely</value>
        </consequence>
    </consequences>
</guideline>
```

## Note
This schema is NOT specific to K2A integration. It's a general-purpose schema for decision support guidelines that happens to have been stored in the k2a directory historically. The schema is used for validating guidelines from MyDrugref and potentially other decision support sources.