#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
"""Seed the rows the two myCarlos sender MariaDB tests need, and write the credentials file they read.

PortalMyCarlosDeliveryMariaIntegrationTest and PortalMyCarlosDeliverySyncMariaIntegrationTest are
skipped unless -Dmycarlos.sender.test.credentials names that file. How to run them is in the first
class's Javadoc.

The schema must be named as the tests assert (SCHEMA_NAME), freshly migrated (common plus one
province) and used for nothing else: the script refuses a schema that already holds a patient binding.
It adds:
  - demographic 123, the patient every test delivers for;
  - patient binding 1 for clinic "clinic-a", with the configuration hash the tests' settings produce
    (SHA-256 of the length-framed clinic, internal origin and public base, as
    PortalMyCarlosDeviceApprovalService.Current.hash());
  - accepted devices 1 and 2 on that binding (the contract's "device" and "other_device" keys), each
    with its approval challenge and a stored clinic acceptance;
  - the clinic's public signing-key inventory, with the contract's signer as its active key.

Everything is synthetic and derived from delivery-contract.json beside this file. The signatures are
all zero bytes: these tests never verify them.

Every connection value is an argument and none has a default, so nothing is written to a database
that was not named. The password is read from the environment variable FIXTURE_DB_PASSWORD.

  FIXTURE_DB_PASSWORD=... python3 mycarlos-sender-maria-fixture.py --host 127.0.0.1 --port PORT \\
      --user USER --schema a1_send_delete_runtime_20261026 --out target/mycarlos-sender-credentials.json
"""
import argparse
import base64
import hashlib
import json
import os
import struct
import subprocess
import sys
from pathlib import Path

SCHEMA_NAME = "a1_send_delete_runtime_20261026"  # the name the tests assert; they refuse any other
CLINIC = "clinic-a"
BASE = "https://portal.example.test"  # public base and internal origin in the tests' settings
DEMOGRAPHIC_NO = 123
PASSWORD_VARIABLE = "FIXTURE_DB_PASSWORD"


def b64url(text):
    return base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))


def frame(*values):
    """PortalMyCarlosDeviceApprovalCrypto.frame: each value after its 8-byte big-endian length."""
    return b"".join(struct.pack(">Q", len(value)) + value for value in values)


def sha256(data):
    return hashlib.sha256(data).digest()


def compact(payload):
    """The stored form of a signed message, payload "." signature, both unpadded base64url. The product
    refuses to load anything else."""
    def part(raw):
        return base64.urlsafe_b64encode(raw).rstrip(b"=")
    return part(payload) + b"." + part(bytes(64))


def lit(data):
    return "X'" + data.hex() + "'"


def accepted_device(row_id, key, recipient, config_hash, acceptance, label):
    """SQL for one consumed approval challenge and the accepted device that came from it."""
    kid = key["device_key_id"]
    x25519 = b64url(key["x25519_public_key"])
    ed25519 = b64url(key["ed25519_public_key"])
    assert len(x25519) == 32 and len(ed25519) == 32 and len(kid) == 43
    challenge_id = sha256(f"FAKE sender fixture challenge {label}".encode())
    request_id = sha256(f"FAKE sender fixture request {label}".encode())[:16]
    intent = compact(b"FAKE candidate intent")
    signed = compact(b"FAKE signed challenge")
    return f"""
INSERT INTO mycarlos_device_approval_challenge
  (challenge_id, request_id, binding_id, clinic_id, demographic_no, recipient_id, public_portal_base_url,
   config_binding_sha256, candidate_device_key_id, candidate_x25519_public_key, candidate_ed25519_public_key,
   candidate_intent, candidate_intent_sha256, signed_challenge, challenge_sha256, approval_kind,
   issued_at, expires_at, consumed_at)
  VALUES ({lit(challenge_id)}, {lit(request_id)}, 1, '{CLINIC}', {DEMOGRAPHIC_NO}, '{recipient}', '{BASE}',
          {lit(config_hash)}, '{kid}', {lit(x25519)}, {lit(ed25519)},
          {lit(intent)}, {lit(sha256(intent))}, {lit(signed)}, {lit(sha256(signed))}, 'staff_first',
          '2026-10-19 11:55:00.000000', '2026-10-19 12:00:00.000000', '2026-10-19 11:59:00.000000');
INSERT INTO mycarlos_accepted_device
  (id, binding_id, device_key_id, x25519_public_key, ed25519_public_key, approval_kind, approval_challenge_id,
   approved_by_provider_no, approved_by_security_no, staff_verification_method, clinic_acceptance,
   clinic_acceptance_sha256, accepted_at, version)
  VALUES ({row_id}, 1, '{kid}', {lit(x25519)}, {lit(ed25519)}, 'staff_first', {lit(challenge_id)},
          '999998', 1, 'in_person_device_comparison', {lit(acceptance)},
          {lit(sha256(acceptance))}, '2026-10-19 11:59:00.000000', 0);
"""


def fixture_sql(contract, config_hash, acceptance):
    claims = contract["sender"]["manifest_claims"]
    assert claims["clinic_id"] == CLINIC
    recipient = claims["recipient_id"]
    first = contract["keys"]["device"]
    sql = f"""
INSERT INTO demographic (demographic_no, last_name, first_name, sex, lastUpdateDate)
  VALUES ({DEMOGRAPHIC_NO}, 'FAKE-Jones', 'FAKE-Jacky', 'F', NOW())
  ON DUPLICATE KEY UPDATE demographic_no=demographic_no;
INSERT INTO mycarlos_patient_binding
  (id, clinic_id, demographic_no, recipient_id, public_portal_base_url, internal_portal_origin,
   config_binding_sha256, root_device_key_id, created_at, version)
  VALUES (1, '{CLINIC}', {DEMOGRAPHIC_NO}, '{recipient}', '{BASE}', '{BASE}',
          {lit(config_hash)}, '{first["device_key_id"]}', '2026-10-19 12:00:00.000000', 0);
"""
    sql += accepted_device(1, first, recipient, config_hash, acceptance, "one")
    # A second accepted device with no queued copy: the feed test removes it and expects a block on its key.
    sql += accepted_device(2, contract["keys"]["other_device"], recipient, config_hash, acceptance, "two")
    # Staging refuses a copy whose signer is not an active key of this inventory.
    signer = contract["keys"][contract["sender"]["signing_key"]]
    inventory = json.dumps({"schema_version": 1, "publication": None, "catalogue": {
        "schema_version": 1, "clinic_id": CLINIC, "generation": 1, "keys": [{
            "kid": signer["kid"], "spki": signer["spki"], "status": "active",
            "replaces_kid": None, "replacement_signature": None}]}}, separators=(",", ":"))
    sql += ("INSERT INTO property (name, value) VALUES "
            f"('mycarlos.clinic_public_key_inventory', {lit(inventory.encode())});\n")
    return sql


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n", 1)[0])
    parser.add_argument("--host", required=True)
    parser.add_argument("--port", required=True, type=int)
    parser.add_argument("--user", required=True)
    parser.add_argument("--schema", required=True)
    parser.add_argument("--out", required=True, help="the credentials file to write (holds the password)")
    parser.add_argument("--jdbc-url", help="when the tests reach the database by another address")
    args = parser.parse_args()
    if args.schema != SCHEMA_NAME:
        sys.exit("the tests assert the schema name " + SCHEMA_NAME)
    password = os.environ.get(PASSWORD_VARIABLE)
    if password is None:
        sys.exit("set " + PASSWORD_VARIABLE + " (it may be empty)")

    client = ["mariadb", "--protocol=TCP", "--host", args.host, "--port", str(args.port),
              "--user", args.user, "--batch", "--skip-column-names", args.schema]
    environment = dict(os.environ, MYSQL_PWD=password)

    def run(sql):
        return subprocess.run(client, input=sql.encode(), env=environment, check=True,
                              stdout=subprocess.PIPE).stdout.decode().strip()

    if run("SELECT COUNT(*) FROM mycarlos_patient_binding;") != "0":
        sys.exit("this schema already holds a patient binding: seed a freshly migrated, disposable one")

    contract = json.loads(Path(__file__).with_name("delivery-contract.json").read_text(encoding="utf-8"))
    config_hash = sha256(frame(CLINIC.encode(), BASE.encode(), BASE.encode()))
    acceptance = compact(b"FAKE clinic acceptance for the sender test fixture")
    # One transaction: a failed statement leaves the schema as it was.
    run("START TRANSACTION;\n" + fixture_sql(contract, config_hash, acceptance) + "COMMIT;\n")

    credentials = {
        "schema": args.schema,
        "url": args.jdbc_url or f"jdbc:mariadb://{args.host}:{args.port}/{args.schema}",
        "username": args.user,
        "password": password,
        "config_sha256": config_hash.hex(),
        "acceptance_sha256": sha256(acceptance).hex(),
    }
    descriptor = os.open(args.out, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(descriptor, "w", encoding="utf-8") as out:
        json.dump(credentials, out)
    print("seeded binding 1 and accepted devices 1 and 2 in", args.schema)


if __name__ == "__main__":
    main()
