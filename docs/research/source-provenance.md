# Source provenance check

Checked on 30 November 2026 before the research deposit.

The project originated from the JPMorgan Chase software engineering job simulation on Forage. The research experiments examine the later Midas banking backend, not the original job simulation.

## Compared snapshots

| Repository | Commit | Tracked files |
|---|---|---:|
| Midas v1.1.0 | 9211a98422eafdf12cbb68d1bde3e28acd70488e | 140 |
| [Forage starter](https://github.com/theforage/forage-jpm-midas-core) | 336acb93a68dc74757c6742b8ec5e2f1cd6cf81e | 29 |
| [Alternate starter](https://github.com/vagabond-systems/forage-midas) | baa4898c091340872d0ed6938418b63354a4c4bf | 29 |

Git blob hashes were compared across all tracked files in each snapshot, regardless of path. Neither starter shared an identical blob with the Midas release. Both shared six filenames at the same paths: .gitignore, README.md, pom.xml, mvnw, mvnw.cmd and .mvn/wrapper/maven-wrapper.properties. The only common Java filename was MidasCoreApplication.java. Midas does not contain the supplied transaction-incentive-api.jar or the starter test-data files.

The repository's initial commit (8e826f8b7bcce72708611b39ce58a301ad9b6570) contains only README.md and .gitignore. The first backend commit (1d4ee5f8d5cb3c993dcbb5ae64a0a544f92fb74a) contains the com.sanket.midas implementation and its tests.

## Limits of the check

Different hashes do not prove that code was independently written or that modified portions are free of third-party rights. This is not a line-by-line similarity audit or a legal determination. Neither checked starter repository declares a license in its GitHub metadata. The Maven Wrapper has its own Apache license and notices.

Forage terms: https://www.theforage.com/terms

The research deposit should contain the original manuscript and experimental measurements only, not the source-code archive or executable. The software release is referenced by URL. The licensing notice applies only to material for which the author holds the necessary rights; third-party rights remain unchanged.

This project is not affiliated with or endorsed by JPMorgan Chase or Forage.
