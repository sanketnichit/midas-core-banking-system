# Midas research evidence

This package supports the preprint "Transactional outbox polling and change data capture in a local banking workload."

Release commit: 9211a98422eafdf12cbb68d1bde3e28acd70488e

- Release: https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0
- Research run: https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978279
- Application verification: https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978328

The evidence ZIP preserves the original JSON measurements from both relay orders. The CSV contains median run percentiles from the release research logs. Each order block contains 288 measured transfers, for 576 total. Warmups are not included in that count.

The measurements use synthetic transactions in a local test environment. No real banking data is used. The test runs compare the same application and consumer with polling or CDC enabled. Polling uses a two-second scheduling delay. Each order block uses a separate hosted runner.

To inspect the files, extract relay-research-evidence.zip. Each order directory contains polling.json, cdc.json, summary.json and evidence-manifest.json. Check the manifest's hashes and source commit. PACKAGE_SHA256SUMS verifies the outer research package. Use the linked release and workflow for the original experimental setup.

The research package intentionally excludes the banking source code, executable JAR, third-party dependencies and Forage starter materials. The project originated from a JPMorgan Chase job simulation on Forage. Neither organization endorses this research.

Original research material is licensed CC BY 4.0 to the extent that the author holds the necessary rights. Third-party rights remain unaffected. See the included license notice.
