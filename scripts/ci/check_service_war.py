#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Verify the candidate WAR itself, including classes inside renamed dependency JARs."""
import argparse
from io import BytesIO
from pathlib import Path
import re
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
RETIRED = (
    "com/sun/xml/ws/",
    "org/apache/cxf/",
    "javax/wsdl/",
    "com/ibm/wsdl/",
    "org/glassfish/ha/",
    "org/glassfish/jersey/",
    "org/glassfish/hk2/",
    "jakarta/ws/rs/",
    "javax/ws/rs/",
    "com/fasterxml/jackson/jakarta/rs/",
    "org/apache/struts2/",
    "ognl/",
    "freemarker/",
)
REQUIRED = {
    "org/springframework/web/servlet/DispatcherServlet.class",
}


def check(war_path):
    missing = REQUIRED.copy()

    def inspect(origin, name):
        name = re.sub(r"^META-INF/versions/[0-9]+/", "", name)
        if name.endswith(".class") and name.startswith(RETIRED):
            raise ValueError(f"{origin} includes retired classes: {name}")
        missing.discard(name)

    with ZipFile(war_path) as war:
        for entry in war.namelist():
            if entry.startswith("WEB-INF/classes/"):
                inspect("WEB-INF/classes", entry.removeprefix("WEB-INF/classes/"))
            if entry.startswith("WEB-INF/lib/") and entry.endswith(".jar"):
                if re.match(r"(?:jaxws-rt|cxf|wsdl4j|ha-api|jersey|hk2|(?:jakarta|javax)\.ws\.rs|jackson-jakarta-rs"
                            r"|struts2|ognl|freemarker)(?:-|[.])", Path(entry).name):
                    raise ValueError(f"Retired library: {entry}")
                with ZipFile(BytesIO(war.read(entry))) as jar:
                    for name in jar.namelist():
                        inspect(entry, name)
        if missing:
            raise ValueError(f"Missing service classes: {sorted(missing)}")
        archive = ROOT / "archive/config/MCEDT-WSDL-SNAPSHOT"
        for service in ("edt", "hcv"):
            for snapshot in sorted((archive / service).iterdir()):
                if snapshot.suffix not in {".wsdl", ".xsd"}:
                    continue
                entry = "WEB-INF/classes/META-INF/ontario/" + snapshot.relative_to(archive).as_posix()
                if war.read(entry) != snapshot.read_bytes():
                    raise ValueError(f"Packaged Ontario contract differs from the archive: {entry}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("war", type=Path)
    check(parser.parse_args().war)
    print("Verified Spring MVC and packaged Ontario contracts. "
          "No Metro, CXF, wsdl4j, ha-api, Jersey, HK2, JAX-RS or Struts in the WAR.")
