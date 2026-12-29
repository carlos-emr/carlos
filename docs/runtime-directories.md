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

  Modifications by CARLOS Contributors, 2026.
-->

# CARLOS EMR Runtime Directories

## Overview

CARLOS EMR requires several directories to exist at runtime with proper read/write permissions. These are **not** the same as classpath resources in `src/main/resources/` - these are filesystem directories where the application stores uploaded files, documents, exports, and other runtime data.

**Key Distinction:**
- **Classpath resources** (`src/main/resources/`) - Static files bundled with the application (forms, configs)
- **Runtime directories** - Filesystem locations where the application reads/writes data during operation

## Directory Properties

All directory properties are configured in `carlos.properties`. Many have **fallback logic** - if not explicitly set, they derive from `BASE_DOCUMENT_DIR`.

### Core Directories

| Property | Default Path | Purpose | Fallback |
|----------|--------------|---------|----------|
| `BASE_DOCUMENT_DIR` | `/var/lib/CarlosDocument` | Base path for all document storage | None (required) |
| `DOCUMENT_DIR` | `{BASE}/carlos/document/` | Primary document storage | `BASE_DOCUMENT_DIR + "/document"` |
| `EFORM_IMAGES_DIR` | `{BASE}/carlos/eform/images/` | Uploaded eForm images | `BASE_DOCUMENT_DIR + "/eform/images"` |
| `DOCUMENT_CACHE_DIR` | - | Document cache directory | None |

### Billing Directories

| Property | Default Path | Purpose |
|----------|--------------|---------|
| `HOME_DIR` | `{BASE}/carlos/billing/download/` | Billing file downloads |
| `INVOICE_DIR` | `{BASE}/carlos/billing/invoices` | Invoice storage |

### Import/Export Directories

| Property | Default Path | Purpose |
|----------|--------------|---------|
| `INCOMINGDOCUMENT_DIR` | `{BASE}/carlos/incomingdocs` | Incoming document imports |
| `TMP_DIR` | `{BASE}/carlos/export/` | Temporary export files |
| `INTEGRATOR_OUTPUT_DIR` | `/var/lib/bc-integrator/export` | BC Integrator export files |

### HL7 Directories (Optional)

| Property | Purpose |
|----------|---------|
| `hl7_a04_build_dir` | HL7 A04 message build directory (`CarlosProperties.getHL7A04BuildDirectory`) |
| `l7_a04_sent_dir` | HL7 A04 sent messages — **no CARLOS reader**; setting it has no effect |
| `hl7_a04_fail_dir` | HL7 A04 failed messages — **no CARLOS reader**; setting it has no effect |
| `spire_download_dir` | Spire integration downloads |

## Permissions Requirements

All runtime directories require:
- **Owner**: The user running Tomcat (typically `tomcat` or `www-data`)
- **Permissions**: Read and write access (typically `755` or `775`)

### Example Setup

```bash
# Create base directory structure
sudo mkdir -p /var/lib/CarlosDocument/carlos/{document,eform/images,billing/{download,invoices},incomingdocs,export}

# Set ownership to tomcat user
sudo chown -R tomcat:tomcat /var/lib/CarlosDocument

# Set permissions
sudo chmod -R 755 /var/lib/CarlosDocument
```

## Fallback Logic

The application uses fallback logic for commonly used directories. From `OscarProperties.java`:

```java
// DOCUMENT_DIR fallback
public String getDocumentDirectory() {
    String documents = getProperty("DOCUMENT_DIR");
    if (documents == null) {
        documents = Paths.get(getProperty("BASE_DOCUMENT_DIR"), "document").toString();
    }
    return documents;
}

// EFORM_IMAGES_DIR fallback
public String getEformImageDirectory() {
    String eform_images = getProperty("EFORM_IMAGES_DIR");
    if (eform_images == null) {
        eform_images = Paths.get(getProperty("BASE_DOCUMENT_DIR"), "eform", "images").toString();
    }
    return eform_images;
}
```

This means you can often just set `BASE_DOCUMENT_DIR` and the application will create appropriate subdirectories.

## Troubleshooting

### Common Errors

**"Could not create directory"**
- The parent directory doesn't exist
- Tomcat user doesn't have write permission
- Check `BASE_DOCUMENT_DIR` is set correctly

**"Upload failed: unable to prepare upload directory"**
- The specific directory (e.g., `EFORM_IMAGES_DIR`) doesn't exist
- Application couldn't create it automatically
- Manually create the directory with proper permissions

**Permission Denied**
- Tomcat user doesn't own the directory
- Directory permissions are too restrictive
- Run: `sudo chown -R tomcat:tomcat /var/lib/CarlosDocument`

### Verification

Check directory configuration:
```bash
# View current properties
grep -E "_DIR|_PATH" /path/to/carlos.properties

# Verify directories exist
ls -la /var/lib/CarlosDocument/

# Check Tomcat user can write
sudo -u tomcat touch /var/lib/CarlosDocument/test && rm /var/lib/CarlosDocument/test
```

## DevContainer Configuration

In the development environment, directories are pre-configured in:
`.devcontainer/development/config/shared/volumes/carlos.properties`

```properties
BASE_DOCUMENT_DIR=/var/lib/CarlosDocument
DOCUMENT_DIR=/var/lib/CarlosDocument/carlos/document/
EFORM_IMAGES_DIR=/var/lib/CarlosDocument/carlos/eform/images/
HOME_DIR=/var/lib/CarlosDocument/carlos/billing/download/
INVOICE_DIR=/var/lib/CarlosDocument/carlos/billing/invoices
INCOMINGDOCUMENT_DIR=/var/lib/CarlosDocument/carlos/incomingdocs
```

The DevContainer automatically creates these directories with appropriate permissions.

## Related Code

Key files that use these directories:
- `io.github.carlos_emr.OscarProperties` - Directory property accessors
- `io.github.carlos_emr.carlos.eform.upload.ImageUploadController` - Uses `EFORM_IMAGES_DIR`
- `io.github.carlos_emr.carlos.documentManager.*` - Uses `DOCUMENT_DIR`

## Related Documentation

- [Resources Directory Overview](resources-directory.md) - Classpath resources (different from runtime directories)
- [carlos.properties](../src/main/resources/carlos.properties) - Default property values with comments
