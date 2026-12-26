# Phase 1.11 verification run

- Execution timestamp (UTC): 2026-12-25T22:11:14Z
- Repository: /Users/j/Documents/projects/DocumentParserService/DocumentParserService
- Git commit: 35f2e8abbd172868583f8d5a59722ace743b4fc9
- Required Java version: 21
- Evidence directory: target/phase-1.11


## Java version

Command: `java -version`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Java_version.log`

```text
openjdk version "21.0.13.1" 2026-11-17
OpenJDK Runtime Environment Homebrew (build 21.0.13.1)
OpenJDK 64-Bit Server VM Homebrew (build 21.0.13.1, mixed mode, sharing)

```

## Maven version

Command: `mvn -version`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Maven_version.log`

```text
Apache Maven 3.10.2 (61b8bc355f4c4325463c22aa9afe4e7811a290f8)
Maven home: /opt/homebrew/Cellar/maven/3.10.2/libexec
Java version: 21.0.13.1, vendor: Homebrew, runtime: /opt/homebrew/Cellar/openjdk@21/21.0.13.1/libexec/openjdk.jdk/Contents/Home
Default locale: en_US, platform encoding: UTF-8, time zone: America/Los_Angeles
OS name: "mac os x", version: "15.7.3", arch: "aarch64", family: "mac"

```

## Docker engine access

Command: `docker info`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Docker_engine_access.log`

```text
  ::1/128
 Live Restore Enabled: false
 Product License: Community Engine
 Default Address Pools:
   Base: 192.168.97.0/24, Size: 24
   Base: 192.168.107.0/24, Size: 24
   Base: 192.168.117.0/24, Size: 24
   Base: 192.168.147.0/24, Size: 24
   Base: 192.168.148.0/24, Size: 24
   Base: 192.168.155.0/24, Size: 24
   Base: 192.168.156.0/24, Size: 24
   Base: 192.168.158.0/24, Size: 24
   Base: 192.168.163.0/24, Size: 24
   Base: 192.168.164.0/24, Size: 24
   Base: 192.168.165.0/24, Size: 24
   Base: 192.168.166.0/24, Size: 24
   Base: 192.168.167.0/24, Size: 24
   Base: 192.168.171.0/24, Size: 24
   Base: 192.168.172.0/24, Size: 24
   Base: 192.168.181.0/24, Size: 24
   Base: 192.168.183.0/24, Size: 24
   Base: 192.168.186.0/24, Size: 24
   Base: 192.168.207.0/24, Size: 24
   Base: 192.168.214.0/24, Size: 24
   Base: 192.168.215.0/24, Size: 24
   Base: 192.168.216.0/24, Size: 24
   Base: 192.168.223.0/24, Size: 24
   Base: 192.168.227.0/24, Size: 24
   Base: 192.168.228.0/24, Size: 24
   Base: 192.168.229.0/24, Size: 24
   Base: 192.168.237.0/24, Size: 24
   Base: 192.168.239.0/24, Size: 24
   Base: 192.168.242.0/24, Size: 24
   Base: 192.168.247.0/24, Size: 24
   Base: fd07:b51a:cc66:d000::/56, Size: 64
 Firewall Backend: iptables
  EnableUserlandProxy: true
  UserlandProxyPath: /opt/orbstack-guest/pstub

WARNING: DOCKER_INSECURE_NO_IPTABLES_RAW is set

```

## Docker Compose services

Command: `docker compose ps`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Docker_Compose_services.log`

```text
NAME                              IMAGE                                          COMMAND                  SERVICE   CREATED             STATUS             PORTS
documentparserservice-api-1       documentparserservice-api                      "java -jar app.jar"      api       About an hour ago   Up About an hour   127.0.0.1:8080->8080/tcp
documentparserservice-docling-1   ghcr.io/docling-project/docling-serve:v1.0.0   "container-entrypoin…"   docling   22 hours ago        Up 18 hours        127.0.0.1:5001->5001/tcp, 8080/tcp

```

## Dependency resolution and compilation

Command: `mvn -B -DskipTests test-compile`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Dependency_resolution_and_compilation.log`

```text
[INFO] Scanning for projects...
[INFO] Loaded 25058 auto-discovered prefixes for remote repository central (prefixes-central.txt)
[INFO]
[INFO] ----------------------< service:document-parser >-----------------------
[INFO] Building document-parser 1.0.0
[INFO]   from pom.xml
[INFO] --------------------------------[ jar ]---------------------------------
[INFO]
[INFO] --- resources:3.3.1:resources (default-resources) @ document-parser ---
[INFO] Copying 1 resource from src/main/resources to target/classes
[INFO] Copying 2 resources from src/main/resources to target/classes
[INFO]
[INFO] --- compiler:3.13.0:compile (default-compile) @ document-parser ---
[INFO] Nothing to compile - all classes are up to date.
[INFO]
[INFO] --- resources:3.3.1:testResources (default-testResources) @ document-parser ---
[INFO] Copying 3 resources from src/test/resources to target/test-classes
[INFO]
[INFO] --- compiler:3.13.0:testCompile (default-testCompile) @ document-parser ---
[INFO] Nothing to compile - all classes are up to date.
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
[INFO] Total time:  0.464 s
[INFO] Finished at: 2026-12-25T14:11:16-08:00
[INFO] ------------------------------------------------------------------------

```

## Offline Java suite

Command: `mvn -B -o test`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Offline_Java_suite.log`

```text
14:11:20.586 [main] ERROR service.FailureLog - Document processing failed: DOCLING_HTTP_502 origin=service.DocumentControllerTest.dependencyFailureReturnsCodeWithoutDecisionAndReleasesSlot(DocumentControllerTest.java:85)
14:11:21.036 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
14:11:21.232 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
14:11:21.479 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
14:11:21.545 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
14:11:21.750 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
14:11:22.100 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
14:11:22.162 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
14:11:22.357 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
14:11:22.698 [main] ERROR service.FailureLog - Document processing failed: OCR_UNAVAILABLE origin=service.DocumentController.lambda$readOcr$0(DocumentController.java:209)
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 4.625 s -- in service.DocumentControllerTest
[INFO] Running service.PhaseOnePointTwoTest
[WARNING] Tests run: 31, Failures: 0, Errors: 0, Skipped: 1, Time elapsed: 0.424 s -- in service.PhaseOnePointTwoTest
[INFO] Running service.ReviewLifecycleTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.023 s -- in service.ReviewLifecycleTest
[INFO] Running service.AssessmentTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.003 s -- in service.AssessmentTest
[INFO] Running service.PhaseOneRegressionTest
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.003 s -- in service.PhaseOneRegressionTest
[INFO] Running service.PhaseOnePointEightTest
[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.003 s -- in service.PhaseOnePointEightTest
[INFO] Running service.TransactionDiscoveryTest
[INFO] Tests run: 10, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.007 s -- in service.TransactionDiscoveryTest
[INFO] Running service.GroundingExtendedTest
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.002 s -- in service.GroundingExtendedTest
[INFO] Running service.GroundingTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.001 s -- in service.GroundingTest
[INFO] Running service.PhaseOnePointSixTest
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.051 s -- in service.PhaseOnePointSixTest
[INFO]
[INFO] Results:
[INFO]
[WARNING] Tests run: 157, Failures: 0, Errors: 0, Skipped: 2
[INFO]
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
[INFO] Total time:  6.348 s
[INFO] Finished at: 2026-12-25T14:11:23-08:00
[INFO] ------------------------------------------------------------------------

```

## Live API suite

Command: `mvn -B -Pintegration verify`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Live_API_suite.log`

```text
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.001 s -- in service.GroundingExtendedTest
[INFO] Running service.GroundingTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.001 s -- in service.GroundingTest
[INFO] Running service.PhaseOnePointSixTest
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.052 s -- in service.PhaseOnePointSixTest
[INFO]
[INFO] Results:
[INFO]
[WARNING] Tests run: 157, Failures: 0, Errors: 0, Skipped: 2
[INFO]
[INFO]
[INFO] --- jar:3.4.2:jar (default-jar) @ document-parser ---
[INFO] Building jar: /Users/j/Documents/projects/DocumentParserService/DocumentParserService/target/document-parser-1.0.0.jar
[INFO]
[INFO] --- spring-boot:3.4.5:repackage (repackage) @ document-parser ---
[INFO] Replacing main artifact /Users/j/Documents/projects/DocumentParserService/DocumentParserService/target/document-parser-1.0.0.jar with repackaged archive, adding nested dependencies in BOOT-INF/.
[INFO] The original artifact has been renamed to /Users/j/Documents/projects/DocumentParserService/DocumentParserService/target/document-parser-1.0.0.jar.original
[INFO]
[INFO] --- failsafe:3.5.3:integration-test (default) @ document-parser ---
[INFO] Using auto detected provider org.apache.maven.surefire.junitplatform.JUnitPlatformProvider
[INFO]
[INFO] -------------------------------------------------------
[INFO]  T E S T S
[INFO] -------------------------------------------------------
[INFO] Running service.LocalStackIT
Standard Commons Logging discovery in action with spring-jcl: please remove commons-logging.jar from classpath in order to avoid potential conflicts
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 15.13 s -- in service.LocalStackIT
[INFO]
[INFO] Results:
[INFO]
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO]
[INFO] --- failsafe:3.5.3:verify (default) @ document-parser ---
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
[INFO] Total time:  22.664 s
[INFO] Finished at: 2026-12-25T14:11:46-08:00
[INFO] ------------------------------------------------------------------------

```

## Development evaluation

Command: `mvn -B -Pevaluation verify`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Development_evaluation.log`

```text
[INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.001 s -- in service.GroundingExtendedTest
[INFO] Running service.GroundingTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.001 s -- in service.GroundingTest
[INFO] Running service.PhaseOnePointSixTest
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.055 s -- in service.PhaseOnePointSixTest
[INFO]
[INFO] Results:
[INFO]
[WARNING] Tests run: 157, Failures: 0, Errors: 0, Skipped: 2
[INFO]
[INFO]
[INFO] --- jar:3.4.2:jar (default-jar) @ document-parser ---
[INFO] Building jar: /Users/j/Documents/projects/DocumentParserService/DocumentParserService/target/document-parser-1.0.0.jar
[INFO]
[INFO] --- spring-boot:3.4.5:repackage (repackage) @ document-parser ---
[INFO] Replacing main artifact /Users/j/Documents/projects/DocumentParserService/DocumentParserService/target/document-parser-1.0.0.jar with repackaged archive, adding nested dependencies in BOOT-INF/.
[INFO] The original artifact has been renamed to /Users/j/Documents/projects/DocumentParserService/DocumentParserService/target/document-parser-1.0.0.jar.original
[INFO]
[INFO] --- failsafe:3.5.3:integration-test (default) @ document-parser ---
[INFO] Using auto detected provider org.apache.maven.surefire.junitplatform.JUnitPlatformProvider
[INFO]
[INFO] -------------------------------------------------------
[INFO]  T E S T S
[INFO] -------------------------------------------------------
[INFO] Running service.StarterPackEvaluationIT
Standard Commons Logging discovery in action with spring-jcl: please remove commons-logging.jar from classpath in order to avoid potential conflicts
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 402.2 s -- in service.StarterPackEvaluationIT
[INFO]
[INFO] Results:
[INFO]
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO]
[INFO]
[INFO] --- failsafe:3.5.3:verify (default) @ document-parser ---
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
[INFO] Total time:  06:49 min
[INFO] Finished at: 2026-12-25T14:18:36-08:00
[INFO] ------------------------------------------------------------------------

```

## Phase 1.8 evaluation checks

Command: `python3 scripts/test_phase18_evaluation.py`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Phase_1.8_evaluation_checks.log`

```text
.
----------------------------------------------------------------------
Ran 1 test in 0.002s

OK

```

## Phase 1.7 metrics checks

Command: `python3 scripts/test_phase17_metrics.py`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Phase_1.7_metrics_checks.log`

```text
.......
----------------------------------------------------------------------
Ran 7 tests in 0.000s

OK

```

## Runner shell syntax

Command: `bash -n scripts/verify-phase111.sh`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Runner_shell_syntax.log`

```text

```

## Git whitespace validation

Command: `git diff --check`

Result: **PASS** (exit 0)

Log: `logs/20261225T221114Z-Git_whitespace_validation.log`

```text

```

## Release invariants

- `bank_01`: retain `INCOMPLETE` until source count discrepancy is resolved.
- `bank_02`: retain `UNKNOWN` until independent completeness evidence exists.
- Security owner and assessment: external governance gates; this script does not assign an owner or perform the assessment.
- Real-world bank corpus: external data gate; this script does not create or relabel evaluation data.
