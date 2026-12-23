#!/usr/bin/env python3
"""Puts the mockup into one file that opens without a checkout.

SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: AGPL-3.0-or-later

Usage: python3 docs/carlosrx/mockup/single-file.py OUTPUT.html
The result holds Bootstrap and Font Awesome with their own notices. Send it to people; do not commit it.
"""
import base64
import pathlib
import re
import sys

here = pathlib.Path(__file__).resolve().parent
web = here.parents[2] / "src/main/webapp"
read = lambda path: path.read_text(encoding="utf-8")

if len(sys.argv) != 2:
    sys.exit(__doc__)
script = read(here / "rx-mockup-data.js") + read(here / "rx-mockup.js")
bootstrap = read(web / "library/bootstrap/5.3.8/css/bootstrap.min.css").replace("/*# sourceMappingURL=bootstrap.min.css.map */", "")
awesome = read(web / "css/fontawesome-all.min.css")
rules = {}
for names, value in re.findall(r"((?:\.fa-[a-z0-9-]+,?)+)\{(--fa:\"\\[0-9a-f]+\"[^}]*)\}", awesome):
    for name in names.split(","):
        rules[name[4:]] = value
used = sorted(set(re.findall(r"['\"]([a-z0-9-]+)['\"]", script)) & set(rules))
font = base64.b64encode((web / "webfonts/fa-solid-900.woff2").read_bytes()).decode()
icons = (
    awesome[: awesome.index("*/") + 2]
    + '@font-face{font-family:"Font Awesome 6 Free";font-style:normal;font-weight:900;font-display:block;'
    + "src:url(data:font/woff2;base64," + font + ') format("woff2")}'
    + ".fa-solid{-moz-osx-font-smoothing:grayscale;-webkit-font-smoothing:antialiased;display:inline-block;font-style:normal;"
    + 'font-variant:normal;line-height:1;text-rendering:auto;font-family:"Font Awesome 6 Free";font-weight:900}'
    + ".fa-solid:before{content:var(--fa)}"
    + "".join(".fa-%s{%s}" % (name, rules[name]) for name in used)
)
page = read(here / "rx-mockup.html")
styles = "".join("<style>" + css + "</style>\n" for css in (bootstrap, read(web / "share/css/global.css"), icons, read(here / "rx-mockup.css")))
page = re.sub(r'(?:<link rel="stylesheet"[^>]*>\n)+', lambda _: styles, page, count=1)
page = re.sub(r'(?:<script src="[^"]*"></script>\n)+', lambda _: "<script>" + script + "</script>\n", page, count=1)
pathlib.Path(sys.argv[1]).write_text(page, encoding="utf-8")
print(len(page), "characters,", len(used), "icons")
