# Security

Run Midas locally and use test data only. Do not expose it to the internet or use real bank details, money or personal information.

## Access

- Set a random operator token in the environment. It grants full operator access.
- Customer tokens are tied to one account, expire after 24 hours and can be revoked. Only their hashes are stored.
- Delegated consent tokens expire after 15 minutes and allow limited account reads or one bounded payment.
- The browser keeps tokens in memory, not persistent storage.

## Limits

HTTP and Kafka do not use TLS in this setup. The database user has broad privileges and can bypass journal guards. Use an idempotency key for each money operation; unkeyed operator requests can be repeated.

The consent module does not implement an OAuth/FAPI authorization server, customer onboarding, MFA or production identity checks. Optional-profile deletion does not erase all customer data, backups or financial records.

The EUR XML parser uses a local schema and blocks external resource access. It does not implement an official ISO 20022 schema. CDC uses a privileged replication account and a loopback-only Connect endpoint. Use it only on a disposable research stack.

## Reporting a problem

Report suspected vulnerabilities privately through GitHub security reporting, if enabled. Do not include tokens, passwords or personal information in public issues.
