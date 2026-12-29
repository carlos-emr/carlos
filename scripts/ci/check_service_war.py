#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Verify the candidate WAR itself, including classes inside renamed dependency JARs."""
import argparse
from io import BytesIO
from pathlib import Path
import re
from zipfile import ZipFile

from wsdl.providers import STAX_CLASSES, STAX_SERVICES, VERSIONED, WOODSTOX, check_descriptor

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
    "com/ctc/wstx/",
)
MAIL_TRANSPORT = "io.github.carlos_emr.carlos.email.helpers.CarlosSmtpTransport"
MAIL_DESCRIPTORS = {
    "META-INF/javamail.providers": [
        f"protocol={protocol}; type=transport; class={MAIL_TRANSPORT}; vendor=CARLOS;"
        for protocol in ("smtp", "smtps")
    ],
    "META-INF/javamail.address.map": ["rfc822=smtp"],
    "META-INF/services/jakarta.mail.util.StreamProvider": ["org.apache.geronimo.mail.util.MailStreamProvider"],
}
MAIL_CLASSES = {
    MAIL_TRANSPORT.replace(".", "/") + ".class",
    "jakarta/mail/Session.class",
    "org/apache/geronimo/mail/util/MailStreamProvider.class",
    "org/apache/commons/net/smtp/AuthenticatingSMTPClient.class",
}
REQUIRED = {
    *MAIL_DESCRIPTORS,
    *MAIL_CLASSES,
    "org/springframework/web/servlet/DispatcherServlet.class",
    *STAX_CLASSES,
    *STAX_SERVICES,
}


def check(war_path):
    missing = REQUIRED.copy()
    mail_classes = set()

    def inspect(origin, name, archive, entry):
        name = VERSIONED.sub("", name)
        if name in MAIL_DESCRIPTORS:
            lines = [line.strip() for line in archive.read(entry).decode().splitlines()
                     if line.strip() and not line.lstrip().startswith("#")]
            if name not in missing or lines != MAIL_DESCRIPTORS[name]:
                raise ValueError(f"Unexpected mail registration in {origin}: {name}")
        if name in {"META-INF/javamail.default.providers", "META-INF/services/jakarta.mail.Provider"}:
            raise ValueError(f"Competing mail provider in {origin}: {name}")
        if name in MAIL_CLASSES or (name.startswith("jakarta/mail/") and name.endswith(".class")):
            if name in mail_classes:
                raise ValueError(f"Duplicate mail class in {origin}: {name}")
            mail_classes.add(name)
        if name.startswith("META-INF/services/") and not name.endswith("/"):
            check_descriptor(origin, name, archive.read(entry))
        if name not in missing and (name in STAX_CLASSES or name in STAX_SERVICES):
            raise ValueError(f"Duplicate StAX provider in {origin}: {name}")
        if name.endswith(".class") and name.startswith(RETIRED):
            raise ValueError(f"{origin} includes retired classes: {name}")
        missing.discard(name)

    with ZipFile(war_path) as war:
        for item in war.infolist():
            entry = item.filename
            if entry.startswith("WEB-INF/classes/"):
                inspect("WEB-INF/classes", entry.removeprefix("WEB-INF/classes/"), war, item)
            if entry.startswith("WEB-INF/lib/") and entry.endswith(".jar"):
                library = Path(entry).name
                if WOODSTOX.match(library) or re.match(
                        r"(?:jakarta\.mail-api|angus-mail|geronimo-mail_2\.1_(?:provider|mail)|"
                        r"jaxws-rt|cxf|wsdl4j|ha-api|jersey|hk2|(?:jakarta|javax)\.ws\.rs|jackson-jakarta-rs"
                        r"|struts2|ognl|freemarker)(?:-|[.])",
                        library):
                    raise ValueError(f"Retired library: {entry}")
                with ZipFile(BytesIO(war.read(item))) as jar:
                    for member in jar.infolist():
                        inspect(entry, member.filename, jar, member)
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
    print("Verified Spring MVC, Aalto, StAX2 and packaged Ontario contracts. "
          "No Metro, CXF, wsdl4j, ha-api, Jersey, HK2, JAX-RS, Struts or Woodstox in the WAR.")
