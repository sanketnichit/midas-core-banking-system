# Reproduce the v1.1.0 experiment

Use release commit `9211a98422eafdf12cbb68d1bde3e28acd70488e`, not the current development head.

The [release](https://github.com/sanketnichit/midas-core-banking-system/releases/tag/v1.1.0) contains the executable, raw research ZIP and SHA256SUMS. The archive workflow packages the exact tagged source, research ZIP and release checksum file; its own manifest hashes the included files. It does not modify the release. The separate CSV lists median run percentiles transcribed from the release research logs; it is not the raw dataset.

## Run the experiments

Install Java 17, Docker with Compose and Python 3.11+. Check out the release commit and follow the README. The application CI workflow runs the Java tests, packaged application, browser, Docker and recovery checks. The relay research workflow creates fresh disposable databases, runs each relay independently, uses both orders, and saves all measured samples. See `.github/workflows/relay-research.yml` in the tagged source for the exact commands. Do not stop shared infrastructure or use real accounts.

The [application run](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978328) passed 83 tests. The [research run](https://github.com/sanketnichit/midas-core-banking-system/actions/runs/46412978279) validated 576 measured transfers across 24 runs.

## Publication

The manuscript is a preprint draft. Confirm author details, contributions and rights before depositing it. The later [licensing notice](../../LICENSING.md) covers the author's original material in the unchanged release snapshot. The archive includes the MIT, CC BY 4.0 and Apache Maven Wrapper notices. Third-party rights remain unchanged. Research record: [Zenodo preprint](https://zenodo.org/records/24683649), DOI `10.5281/zenodo.24683649`. The DOI identifies the preprint and research deposit, not the software.

## Zenodo deposit scope

Use the [research-only package](evidence-deposit.md) for the preprint deposit. It excludes the software source and binaries while the rights to inherited simulation material are reviewed. See the [source provenance check](source-provenance.md). The earlier complete reproduction archive is not the recommended Zenodo upload.
