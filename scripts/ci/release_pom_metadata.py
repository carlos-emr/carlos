#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Print a release's project.version or project.scm.tag straight from pom.xml, without Maven.

The release tag validation used `mvn help:evaluate` for these two values. That made a tag's
first check wait on Maven Central: a cold runner had to download the help plugin and its
dependencies, and a Central 429 failed the release before anything was built.

Reading the POM is exact only while both values are literal text in the POM itself. This
script therefore refuses a POM that has a parent (whose version or SCM it could inherit),
a value that is missing or blank, or a value that names a property (`${...}`): any of those
would need Maven's model building to resolve, so the release must not guess. The POM is the
tagged source being released, which this repository wrote, so the standard library parser
is enough here.
"""
import argparse
from pathlib import Path
import sys
import xml.etree.ElementTree as ElementTree

POM_NAMESPACE = {"m": "http://maven.apache.org/POM/4.0.0"}
FIELDS = {"version": "m:version", "scm-tag": "m:scm/m:tag"}


class PomMetadataError(Exception):
    pass


def read_field(pom, field):
    root = ElementTree.parse(pom).getroot()
    if root.tag != "{%s}project" % POM_NAMESPACE["m"]:
        raise PomMetadataError(f"{pom} is not a Maven 4.0.0 POM")
    if root.find("m:parent", POM_NAMESPACE) is not None:
        raise PomMetadataError(f"{pom} has a parent POM; its {field} may be inherited")
    value = (root.findtext(FIELDS[field], namespaces=POM_NAMESPACE) or "").strip()
    if not value:
        raise PomMetadataError(f"{pom} has no literal {field}")
    if "${" in value:
        raise PomMetadataError(f"{pom} {field} names a property ({value}); Maven would have to resolve it")
    return value


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--field", choices=sorted(FIELDS), required=True)
    parser.add_argument("pom", nargs="?", type=Path, default=Path("pom.xml"))
    args = parser.parse_args(argv)
    try:
        print(read_field(args.pom, args.field))
    except (OSError, ElementTree.ParseError, PomMetadataError) as error:
        print(f"::error::Cannot read the release metadata from the POM: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
