#!/bin/bash
# Test-only wrapper: re-enable Chromium's legacy unload handlers so a check exercises the
# page under test instead of failing on the browser's own deprecation console error.
args=(); merged=0
for a in "$@"; do
  if [[ "$a" == --disable-features=* ]]; then a="$a,DeprecateUnload"; merged=1; fi
  args+=("$a")
done
[ "$merged" = 0 ] && args+=("--disable-features=DeprecateUnload")
exec /opt/pw-browsers/chromium "${args[@]}"
