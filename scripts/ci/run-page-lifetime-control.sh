#!/usr/bin/env bash
set -euo pipefail
. /etc/os-release
test "$ID/$VERSION_ID" = ubuntu/26.04
sed -i -e 's#http://#https://#g' -e 's#https://security.ubuntu.com/ubuntu#https://archive.ubuntu.com/ubuntu#g' /etc/apt/sources.list.d/ubuntu.sources
printf '%s\n' 'Acquire::https::CaInfo "/run/carlos-ci-ca.crt";' 'Acquire::Retries "3";' 'Acquire::https::Timeout "30";' > /etc/apt/apt.conf.d/80-carlos-qa
apt-get -o APT::Update::Error-Mode=any update -qq
DEBIAN_FRONTEND=noninteractive apt-get install -q -y --no-install-recommends ca-certificates nodejs openjdk-25-jdk-headless libtomcat11-java fonts-dejavu-core fontconfig libc6 libgcc-s1 libasound2t64 libatk-bridge2.0-0t64 libatk1.0-0t64 libatspi2.0-0t64 libcairo2 libcups2t64 libdbus-1-3 libexpat1 libgbm1 libglib2.0-0t64 libnspr4 libnss3 libpango-1.0-0 libudev1 libx11-6 libxcb1 libxcomposite1 libxdamage1 libxext6 libxfixes3 libxkbcommon0 libxrandr2
web=/payload/usr/share/carlos-emr/webapp/carlos/WEB-INF
export CHROME_PATH=/payload/usr/lib/carlos-emr/chromium/chrome
test -x "$CHROME_PATH"
export BROWSER_FIXTURES=/data/fixture
export RENDERED_HEARTBEAT=/tmp/page-lifetime-rendered.html
cp -a /data/qa/scripts/ci/RenderHeartbeat.java /tmp/
classes="$web/classes:$web/lib/*:/usr/share/java/*"
javac -proc:none -cp "$classes" -d /tmp /tmp/RenderHeartbeat.java
java -cp "/tmp:$classes" RenderHeartbeat "$RENDERED_HEARTBEAT"
printf 'Ubuntu %s, ' "$VERSION_ID"
node --version
"$CHROME_PATH" --version
for mode in fixed old unrelated old fixed; do
  node /data/qa/scripts/ci/heartbeat-page-lifetime.cjs "$mode"
done

