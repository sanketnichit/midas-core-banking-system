# Security model

Midas is a local educational banking service. Do not expose it publicly or use real account information, money, identities or production credentials.

- Operator access is privileged and configured by an environment token; choose a high-entropy random value.
- Customers receive operator-provisioned random account-scoped tokens. Only token hashes are persisted; credentials expire after 24 hours and can be revoked.
- Customer routes derive the sender from authentication. Operator routes are role-restricted. The dashboard holds credentials only in page memory.
- The local HTTP and Kafka connections do not use TLS. Docker host ports bind to loopback.
- The database role is privileged in this demonstration; the append-only journal trigger does not stop an administrator from altering the schema.
- Keyed transfers and cash operations are deduplicated; unkeyed operator requests are not.
- Customer onboarding, MFA, distributed rate limits, external payment authorization, comprehensive penetration testing and production secret management are out of scope.

Report suspected vulnerabilities privately through GitHub's repository security reporting feature if enabled. Avoid publishing credentials or personal data in an issue.

- Delegated consent credentials are short-lived opaque bearer tokens, not an OAuth/FAPI authorization server. Optional-profile erasure is not full account erasure or statutory retention enforcement.
- The EUR XML endpoint validates a private bundled schema with external resource resolution disabled; it is not an official ISO 20022 schema.
- CDC mode uses privileged local replication access and a loopback-only Connect endpoint, exclusively for disposable research stacks.
