# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""One size for the statement digest inventory of the installed CDS gates.

run-cds-performance-ci.py starts its owned MariaDB server with SERVER_DIGESTS_SIZE digests, and
the import and export gates (run-cds-performance.py, run-cds-export-scaling.py) read the whole
inventory before and after each measured case. The server never forgets a digest: the migrations
leave about 2,900 of them before the first case, and the first export adds about 1,000, because it
reads every catalogued source table. A gate that reads fewer digests than the server keeps would
refuse a complete inventory, so every limit below follows from that size.

A gate still refuses an inventory that could be incomplete: more rows than the server can keep, the
server's own overflow row, or Performance_schema_digest_lost above zero.
"""

SERVER_DIGESTS_SIZE = 10000

# One row more than the server can keep, so that an inventory above the bound is seen, not cut.
INVENTORY_LIMIT_CLAUSE = "LIMIT " + str(SERVER_DIGESTS_SIZE + 1)

# The longest row a snapshot accepts: two 64-digit hashes, a class name, two unsigned 64-bit
# decimals, four tabs and the newline. The metric client's output is bounded by a full inventory.
INVENTORY_ROW_BYTES = 192
METRIC_OUTPUT_BYTES = (SERVER_DIGESTS_SIZE + 1) * INVENTORY_ROW_BYTES
