# EUR payment simulation

This module is a local, operator-only research sandbox inspired by European credit-transfer workflows. It does not connect to banks, TIPS, RT1, SEPA clearing or a real verification network. It is not certified against ISO 20022, SCT Inst or the EPC Verification of Payee scheme. No real account identifiers or personal data should be entered.

## Workflow

1. Create two synthetic EUR accounts using supported IT or DE IBAN structure and checksum.
2. Request payee verification against the local registered holder.
3. Submit a UUID-keyed payment instruction, explicitly acknowledging a known name discrepancy if proceeding.
4. Atomically debit and credit the local accounts and append a balanced EUR journal posting.
5. Retrieve the simulated settlement and reconcile both accounts.

Name matching is a deliberately narrow heuristic: Unicode normalization, case folding, whitespace normalization, and a single-substitution close match. Unknown accounts return NOT_POSSIBLE and cannot be settled internally. This is not an implementation of the EPC matching specification. A known discrepancy requires explicit acknowledgment; no real-world policy is inferred from this local design.

## API

All routes are under /api/operator/euro and require the existing operator bearer token.

| Method | Route | Purpose |
|---|---|---|
| POST | /accounts | Synthetic account: iban, holder, balance |
| GET | /accounts/{iban} | EUR balance |
| POST | /verification | iban, name |
| POST | /payments | id (UUID), debtorIban, creditorIban, creditorName, amount, acknowledgeDiscrepancy |
| POST | /payments/xml | Local XML instruction |
| GET | /payments/{id} | Simulated settlement record |
| GET | /accounts/{iban}/reconciliation | Account-to-journal comparison |

The XML profile uses a private namespace, urn:midas:lab:credit-transfer:1. EndToEndId, DebtorIBAN, CreditorIBAN, CreditorName, InstdAmt (Ccy="EUR"), and AcknowledgeDiscrepancy are required exactly once. XML is limited to 8192 characters at the parser boundary and external entities/DOCTYPE are forbidden. This is inspired by payment-message concepts, not a pain.001, pacs.008 or pacs.002 implementation.

## Integrity

EUR tables and journals are separate from INR; no FX or cross-currency transfers. PostgreSQL row locks are taken in lexicographic IBAN order, and payment UUID advisory locks serialize retries. Reusing a UUID with different instructions conflicts. Settlement is synchronous and internal, not interbank settlement. Journal and payment records reject update/delete/truncate. As with the rest of the local project, privileged database administrators can bypass guards.

## Further work

Actual ISO 20022 schema validation, message lifecycle and clearing simulation, broader registry support, multi-party settlement, stronger name matching, customer-scoped EUR credentials, and timed recovery experiments remain separate research tasks.

References:
- SWIFT IBAN registry: https://www.swift.com/standards/data-standards/iban-international-bank-account-number
- ECB Instant Payments Regulation: https://www.ecb.europa.eu/paym/retail/instant_payments/html/instant_payments_regulation.en.html
- EPC Verification of Payee: https://www.europeanpaymentscouncil.eu/what-we-do/other-schemes/verification-payee-vop

The candidate validates the private XML structure using the bundled [XSD](../../src/main/resources/schemas/midas-credit-transfer-v1.xsd), plus parser checks and business validation. [Example message](../../research/examples/euro-credit-transfer.xml). This is still not an official ISO 20022 schema.
