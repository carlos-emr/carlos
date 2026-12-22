#!/bin/bash
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
# Isolated MariaDB rehearsal. No external database, host sockets or host credentials.
set -euo pipefail
umask 077
: "${JAVA_HOME:?Select JDK 25}"
web_inf=$(realpath -e "${1:?Expected a built, exploded CARLOS WEB-INF directory}")
here=$(cd "$(dirname "$0")" && pwd)
ddl=$(realpath -e "$here/../../database/mysql/migration/common/V1.0.59.100__native_form_ledger.sql")
test -d "$web_inf/classes" && test -d "$web_inf/lib"
docker run --rm --network none --hostname localhost --read-only --user mysql --pids-limit 96 \
  --tmpfs /var/lib/mysql:rw,noexec,nosuid,nodev,mode=1777,size=280m \
  --tmpfs /tmp:rw,noexec,nosuid,nodev,mode=1777,size=32m \
  -v "$here:/test:ro" -v "$web_inf:/web:ro" -v "$ddl:/ledger.sql:ro" -v "$JAVA_HOME:/jdk:ro" \
  --entrypoint /bin/bash -i mariadb:11.8 -eu -o pipefail <<'REHEARSE'
umask 077
cd /tmp
cp='/web/classes:/web/lib/*'
/jdk/bin/javac -J-Xmx144m -J-XX:ActiveProcessorCount=1 -proc:none -cp "$cp" -d . /test/NativeFormRecovery.java
mariadb-install-db --no-defaults --datadir=/var/lib/mysql --auth-root-authentication-method=socket \
    --auth-root-socket-user=mysql >/dev/null
mariadbd --no-defaults --datadir=/var/lib/mysql --bind-address=127.0.0.1 --skip-name-resolve \
    --socket=/tmp/db.sock --pid-file=/tmp/db.pid --innodb-buffer-pool-size=24M --log-error=/tmp/db.log &
pid=$!
trap 'mariadb-admin --no-defaults --socket=/tmp/db.sock -u mysql shutdown && wait "$pid"' EXIT
sql=(mariadb --no-defaults --socket=/tmp/db.sock -u mysql)
for attempt in $(seq 1 100); do
    if "${sql[@]}" -e 'SELECT 1' >/dev/null 2>&1; then break; fi
    kill -0 "$pid"
    sleep 0.2
done
export CARLOS_RECOVERY_USER=reader CARLOS_RECOVERY_PASSWORD=$(cat /proc/sys/kernel/random/uuid)
export CARLOS_RECOVERY_JDBC='jdbc:mariadb://127.0.0.1:3306/synthetic?sslMode=disable&connectionTimeZone=UTC'
"${sql[@]}" <<SQL
CREATE DATABASE synthetic;
CREATE USER 'reader'@'127.0.0.1' IDENTIFIED BY '$CARLOS_RECOVERY_PASSWORD';
GRANT SELECT ON synthetic.* TO 'reader'@'127.0.0.1';
SQL
"${sql[@]}" synthetic </ledger.sql
digest=$(printf 'ab%.0s' {1..32})
cat >catalog.json <<JSON
{"format":2,"releases":[
  {"id":"s","table":"formTest","family":"native-row","active":"$digest","manifests":["$digest"]},
  {"id":"p","table":"formFlags","family":"native-row-and-flags","active":"$digest","manifests":["$digest"]}
]}
JSON
"${sql[@]}" synthetic <<SQL
CREATE TABLE formTest (ID INT PRIMARY KEY, demographic_no INT, formEdited TIMESTAMP, answer TEXT);
INSERT INTO formTest VALUES (4,123,FROM_UNIXTIME(1793511000),NULL),(7,123,FROM_UNIXTIME(1793514600),'');
INSERT INTO native_form_ledger (native_table,demographic_no,record_id,form_key,edition,manifest_sha256,
  origin,security_no,provider_no,editor_id,source_id,command_sha256,lastUpdateUser) VALUES
('formTest',123,4,'s','a',UNHEX('$digest'),'OSCAR19',1,'1',NULL,NULL,NULL,'1'),
('formTest',123,7,'s','a',UNHEX('$digest'),'MOUNTED',1,'1',UUID(),4,UNHEX('$digest'),'1'),
('formFlags',123,5,'p','a',UNHEX('$digest'),'CARLOS',1,'1',NULL,NULL,NULL,'1');
SQL
tool=(/jdk/bin/java -Xmx128m -XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=1 -cp ".:$cp" NativeFormRecovery)
args=(catalog.json America/Toronto test.zip)
"${tool[@]}" capture "${args[@]}" | tee report
grep -Fxq 'Ledger receipts 3, XML copies 2, receipt-only 1' report
test "$(stat -c %a test.zip)" = 600
sum=$(awk '/^SHA-256 / {print $2}' report)
test "${#sum}" -eq 64
"${tool[@]}" verify "${args[@]}" "$sum"
function expectFailure() {
    if "${tool[@]}" "$@" >/dev/null 2>failure; then echo 'Expected refusal' >&2; exit 1; fi
    grep -q '^Recovery check stopped' failure
}
expectFailure capture "${args[@]}"
expectFailure verify "${args[@]}" wrong
expectFailure verify catalog.json America/Vancouver test.zip "$sum"
"${sql[@]}" synthetic -e "UPDATE formTest SET answer='' WHERE ID=4"
expectFailure verify "${args[@]}" "$sum"
"${sql[@]}" synthetic -e "UPDATE formTest SET answer=NULL WHERE ID=4; UPDATE native_form_ledger SET source_id=0 WHERE record_id=7"
expectFailure verify "${args[@]}" "$sum"
"${sql[@]}" synthetic -e 'DELETE FROM formTest WHERE ID=4'
expectFailure capture catalog.json America/Toronto incomplete.zip
test ! -e incomplete.zip
echo 'Recovery rehearsal passed'
REHEARSE
