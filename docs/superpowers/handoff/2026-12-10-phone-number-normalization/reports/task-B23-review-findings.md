# B23 independent review

Reviewed the four commits from `4234e2e506e` to `a197f336a15`. The native Ontario and BC import and export receipts and the combined 106-test run passed. Four findings require a correction.

1. Comparing raw contact maps treats equivalent complete text and multipart representations as different. The prior code retained one native slot for these equivalent repetitions.
2. The import originally wrote a conflict detail that the review DAO does not recognize. A row already archived for a typo or moved text can also lack the conflict marker. Retain both extensions and identify the physical peer through the review contract.
3. Multiple starred phone fields cause an import diagnostic. Their originals also need the ambiguity marker used by the authorized review page.
4. Parts normalized for parsing can differ from their source spelling. Use the raw multipart spelling for the protected original and the “as received” comment, including when the number is discarded.
