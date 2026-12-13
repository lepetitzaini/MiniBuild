# MiniBuild distribution and Azure setup

The distribution contains a standalone CLI JAR, an Ubuntu x64 DEB and a
Windows x64 MSI. Each installer bundles JavaFX, a Java 21 runtime with the compiler,
the MiniBuild desktop launcher and a second launcher named `minibuild-cli`.
The standalone JAR requires JDK 21 on the user's machine.

## Azure DevOps setup

1. Connect Azure Pipelines to the team's GitHub repository using the Azure Pipelines
   GitHub App. Select the existing `azure-pipelines.yml` at the repository root.
2. In **Pipelines → Environments**, create `minibuild-releases`. Authorize the
   MiniBuild pipeline and add an **Exclusive lock** check to serialize deployments.
3. In **Pipelines → Library**, create the variable group `minibuild-release`.
   Add `MINIBUILD_RELEASE_TOKEN` as a **secret**. Use a fine-grained GitHub token
   scoped to this repository with **Contents** read and write access. Authorize
   only this pipeline. Protect access to the group and the environment using
   Azure checks that restrict release jobs to trusted main and release tag refs.
   Protect tag creation on GitHub and keep secrets disabled for fork builds.
4. Run the pipeline, then open a pull request to register its status check.
   In GitHub **Settings → Rules → Rulesets**, target `main`, require a pull
   request and require the successful Azure Pipelines check shown on that PR.
   Enable the ruleset. These repository settings enforce the merge requirement.

## Pipeline behavior

| Stage | Work and outputs |
| --- | --- |
| Build | Maven packages all modules and a runnable CLI. The bootstrap artifact includes the reference JARs and a local repository for the self-build. |
| Test | Surefire runs the suite. Azure publishes JUnit results and merges the five JaCoCo reports. A missing test suite or empty module coverage fails verification. |
| Quality | The Build artifact rebuilds all five modules in a fresh directory. The check compares public signatures and runs the same sample with both CLI generations, comparing class bytes and program output. |
| Package | Ubuntu and Windows independently verify the reactor. Each builds an application image, runs the sample through its packaged CLI, then creates an installer and publishes the installer and CLI JAR. |
| Deploy | Successful main builds refresh the reserved `latest` prerelease. Tag builds create a GitHub Release or upload to the existing one. PRs and other branches stop after Package. |

The two pipeline artifacts are `release-linux` and `release-windows`.
GitHub receives both installers and one portable JAR from the Linux job.
Reserve the movable `latest` tag for automation and allow the release identity to
update it. The tag is excluded from CI to prevent a release loop. Reruns replace
the three named assets. Native packages are unsigned.

## Reproduce the checks locally

Use JDK 21 with `java`, `javap`, `javac` and `jpackage` on the path, Maven 3.9
and Python 3.12. Run the following commands from the checkout root on Linux x64
or Windows x64. Set `MAVEN_REPO` to your Maven local repository if it differs
from the default `~/.m2/repository`.

```sh
mvn -B -ntp -Pcoverage,distribution clean verify
python ci/coverage_reports.py
python ci/stage.py
python ci/self_build.py
```

The automated checks create their fixtures in temporary directories.
To produce the native installer, install `fakeroot` and `dpkg-dev` on Ubuntu
or put WiX 3.14's `candle.exe` and `light.exe` on the Windows path, then run

```sh
python -B ci/package.py
```

Find the native package and standalone JAR in `target/release/`. CI derives the
numeric installer version from the Azure build ID. Local builds default to 1.0.1.
