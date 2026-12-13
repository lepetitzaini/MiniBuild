# MiniBuild

MiniBuild is a Java 21 build tool for multi-module projects. It reads a
`minibuild.json` file, resolves dependencies from a local directory, and
compiles, tests, and packages each module in dependency order. Independent
tasks can run in parallel. On subsequent builds, MiniBuild checks SHA-256
hashes of inputs and outputs to skip work that is still up to date.

Use the **CLI** to run builds in a terminal or CI. The **JavaFX desktop app**
lets you trace a version conflict, see which tasks ran in parallel, and read
the logs for a single task. Both interfaces use the same build engine.

[Installation](#installation-and-setup) · [First build](#your-first-build) ·
[CLI](#command-line-manual) · [Desktop app](#desktop-manual) ·
[Project format](#configure-your-own-project) · [Troubleshooting](#troubleshooting)

## Installation and setup

### Build from source

Install **Git**, a **JDK 21** with `java`, `javac`, and `jar` on your path,
and **Maven 3.9**. The desktop launcher also uses **Python 3** on Linux x64
or Windows x64. Maven downloads JavaFX and the other build dependencies on
the first run.

```sh
git clone https://github.com/lepetitzaini/MiniBuild.git
cd MiniBuild
mvn -version
mvn -Pdistribution clean verify
```

Check that `mvn -version` reports Java 21. The `distribution` profile runs
the build with packaging enabled for the standalone CLI. After the tests
pass, look for `cli/target/minibuild-cli-0.1.0-SNAPSHOT-all.jar`.
Run the examples below from the repository root.

### Use a packaged release

When a [release](https://github.com/lepetitzaini/MiniBuild/releases) is
available, choose `MiniBuild.deb` for Ubuntu x64 or `MiniBuild.msi` for
Windows x64. Open the installer with your system package manager. Both
packages include the desktop app, a `minibuild-cli` launcher, JavaFX, and
a Java runtime with the compiler.

For the standalone `minibuild-cli.jar`, install JDK 21 and run
`java -jar minibuild-cli.jar` followed by the [CLI arguments](#command-line-manual).
The walkthrough uses the sample files from the source checkout.

## Your first build

The [four-module sample](samples/four-module/minibuild.json) contains a
version conflict. Both `parser` and `report` depend on `base`. The application
uses both modules and asks for `demo:text:1.0` directly, while `report` asks
for `demo:text:2.0`.

**1. Prepare the sample libraries.** Run these commands once in a fresh
checkout. They package the supplied metadata into two small JARs so you can
try dependency resolution locally.

```sh
jar --create --file samples/local/demo/text/1.0/text-1.0.jar -C samples/local/demo/text/1.0 dependencies.json
jar --create --file samples/local/demo/text/2.0/text-2.0.jar -C samples/local/demo/text/2.0 dependencies.json
```

**2. Compare the two strategies.** Set the CLI path once for this terminal
session. In PowerShell, use `$cli = "cli/target/minibuild-cli-0.1.0-SNAPSHOT-all.jar"`
in place of the first line.

```sh
cli="cli/target/minibuild-cli-0.1.0-SNAPSHOT-all.jar"
java -jar "$cli" inspect samples/four-module/minibuild.json samples/local nearest-wins
java -jar "$cli" inspect samples/four-module/minibuild.json samples/local highest-version
```

Look under `app` in each result. MiniBuild lists the selected version and
the dependency paths that requested each candidate.

| Strategy | Selected for `app` | Reason |
| --- | --- | --- |
| `nearest-wins` | `1.0` | The direct request is one edge closer than the request through `report`. Declaration order breaks ties. |
| `highest-version` | `2.0` | The resolver compares the candidate versions numerically and selects the highest. |

MiniBuild resolves each module separately, so `report` uses `2.0` in both runs.

**3. Build all four modules.** Run this command twice.

```sh
java -jar "$cli" build samples/four-module/minibuild.json samples/local
```

On a fresh checkout, the first build runs `compile`, `test`, and `package`
for each module. Look for `app:package SUCCEEDED` and
`samples/four-module/app/target/app.jar`. The second build reports
`SKIPPED` for all 12 tasks.

**4. Run the application.** Each module has its own JAR. Put all four on
the classpath. On Windows, replace the three `:` separators with `;`.

```sh
java -cp "samples/four-module/base/target/base.jar:samples/four-module/parser/target/parser.jar:samples/four-module/report/target/report.jar:samples/four-module/app/target/app.jar" sample.Main
```

The program prints `Hello, MiniBuild!`.

To try an incremental build, change `input.strip()` to `input.trim()` in
[Parser.java](samples/four-module/parser/src/main/java/sample/Parser.java)
and repeat step 3. Only `parser` and its consumer `app` rebuild. Restore the
original line when you finish.

## Command-line manual

```text
java -jar <cli.jar> inspect <descriptor> <repository> [strategy]
java -jar <cli.jar> build   <descriptor> <repository> [strategy [module:task ...]]
```

- `inspect` resolves dependencies and explains version choices without running tasks.
- `build` runs the requested targets and their prerequisites. With no targets, it packages every module.
- `descriptor` is the path to your JSON file. `repository` is the root directory containing local libraries. An empty directory works for projects with only workspace modules.
- The default strategy is `nearest-wins`. **Specify a strategy before the first target**, even when using the default.

For example, run the tests for `parser`, then clean and repackage `app` in a separate build.

```sh
java -jar "$cli" build samples/four-module/minibuild.json samples/local nearest-wins parser:test
java -jar "$cli" build samples/four-module/minibuild.json samples/local nearest-wins app:clean app:package
```

| Target | What it does |
| --- | --- |
| `app:compile` | Compiles prerequisite modules first, then compiles `app/src/main/java` into `app/target/minibuild/classes/`. |
| `app:test` | Compiles `app`, compiles tests from `app/src/test/java`, and runs JUnit in a separate JVM when tests are present. |
| `app:package` | Runs the test prerequisite and packages the module's compiled classes in `app/target/app.jar`. |
| `app:clean` | Removes `app/target/minibuild/` and `app/target/app.jar`. Runs only when requested. |

Targeting `app:package` compiles the modules that `app` needs. Use the
untargeted build in step 3 to produce all four JARs.

**Exit codes** are `0` for success, `1` for a project or build failure, and
`2` for invalid arguments. A task marked `BLOCKED` depends on a failed task.
Find the first `FAILED` entry and read its compiler, test, or command output.

## Desktop manual

After the Maven distribution build, launch the desktop app from the checkout.
On Windows, use `python` in place of `python3`.

```sh
python3 -B ci/run_fx.py
```

The launcher prepares any missing sample JARs and opens the sample in
**Dependencies**. Set `MAVEN_REPO` to your Maven cache directory if it
differs from `~/.m2/repository`.

1. **Inspect a project.** Use the **…** buttons to choose a **Project descriptor** and **Local repository**, then click **Inspect**.
2. **Trace a conflict.** In the sample, expand `app` and select `demo:text`. **Why this version?** shows the winning JAR and the paths that requested it. **Omitted** marks a version excluded from this module's classpath. Change **Conflict strategy** to **Highest version** to see the selection update.
3. **Watch a build.** Set **Workers** to 2 and click **Build**. The app packages every module. **Build timeline** shows one lane per active worker. Hover over a bar for timing. If tasks overlap, **Show overlap** zooms in on the longest overlap.
4. **Read the logs.** Click a bar or double-click a **Tasks** row to filter **Live log**. Choose **All tasks** to clear the filter. Turn off **Follow** to pause scrolling.

If you already built the sample in the CLI, the desktop app can reuse its
cache. Skipped and blocked tasks appear in **Tasks** without timeline bars.
Change a source file to see work on the next build.

## Configure your own project

Place `minibuild.json` at the project root. Give each module a unique name
and a distinct directory relative to that root. In this example, put Java
sources in `lib/src/main/java/` and `app/src/main/java/`.

```json
{
  "modules": [
    { "name": "lib", "directory": "lib" },
    {
      "name": "app",
      "directory": "app",
      "dependencies": [{ "module": "lib" }]
    }
  ]
}
```

By default, the directory containing the descriptor is the project root.
Use the optional top-level `rootDirectory` field to point elsewhere.
MiniBuild stores task fingerprints in `.minibuild/cache/` under that root.
A missing or modified output invalidates its cache entry.

For example, if you saved the descriptor in `demo/minibuild.json` under the
checkout, create an empty `demo/repo/` directory and run these commands
with the [CLI path set in step 2](#your-first-build).

```sh
java -jar "$cli" inspect demo/minibuild.json demo/repo
java -jar "$cli" build demo/minibuild.json demo/repo
```

### Local libraries

Add a library request to a module's `dependencies` array. The following
request accepts versions from `1.0` inclusive to `2.0` exclusive.

```json
{
  "artifact": { "group": "demo", "name": "text" },
  "version": "[1.0,2.0)"
}
```

MiniBuild picks the highest matching local version for each request before
applying the conflict strategy. Use `"version": "1.0"` for an exact request.
Place each JAR under `<repository>/<group path>/<name>/<version>/<name>-<version>.jar`.
Dots in a group name become directory separators.

For example, `demo:text:1.0` lives at `demo/text/1.0/text-1.0.jar` under the
repository. An optional sibling `dependencies.json` lists its own library
dependencies. If absent, MiniBuild treats the library as having none.
For a library with one transitive dependency, the file might contain

```json
{
  "dependencies": [
    { "group": "org.example", "name": "util", "version": "1.2" }
  ]
}
```

To exclude that library along one dependency path, add
`"exclusions": ["org.example:util"]` to the relevant dependency object.
Supply the JARs locally. MiniBuild reads JSON metadata and does not download
dependencies from Maven Central.

### Custom tasks

Add a `customTasks` array to a module. For example, this entry creates a
source archive after compilation using the JDK's `jar` command.

```json
{
  "name": "sources",
  "dependsOn": ["compile"],
  "command": ["jar", "--create", "--file", "target/sources.jar", "-C", "src/main/java", "."],
  "inputs": ["src/main/java"],
  "outputs": ["target/sources.jar"]
}
```

After adding the entry to `app` in the two-module example, run

```sh
java -jar "$cli" build demo/minibuild.json demo/repo nearest-wins app:sources
```

The result is `demo/app/target/sources.jar`. Commands run in the module directory.
Give each argument its own array element. Paths are relative to the module.
Use `{"module":"lib","name":"test"}` in `dependsOn` for a task in another
module. Tasks with no declared outputs run every time they are requested.

## Docker

With Docker Engine, BuildKit, and Docker Compose v2, you can run the CLI
without installing Java or Maven on the host. On Linux, run
`export LOCAL_UID="$(id -u)" LOCAL_GID="$(id -g)"` first so generated files
belong to your user.

```sh
docker compose build cli
docker compose run --rm cli
docker compose run --rm cli build samples/four-module/minibuild.json /opt/minibuild/samples/local
```

The default command inspects the bundled sample. The build above uses the
sample libraries inside the image and writes outputs to the mounted checkout.
Rebuild the image after changing MiniBuild's source. To run Maven verification
against the working tree, use `docker compose run --rm --build verify`.

## Troubleshooting

| Symptom | What to check |
| --- | --- |
| `No matching JAR` | Check the repository root, requested version, and JAR filename. For the sample, run the two `jar` commands in step 1. |
| `Unable to access jarfile` | Run `mvn -Pdistribution clean verify` from the repository root and check the `-all.jar` filename and `cli` variable. |
| `Java compilation requires a JDK` | Check `java -version`, `javac -version`, and `mvn -version`. Point `JAVA_HOME` and your path at JDK 21. |
| `Dependency cycle` or `Task cycle` | Follow the reported path and remove the dependency that leads back to an earlier module, library, or task. |
| `Build already running` | Wait for the other CLI or desktop build in the same project root to finish. |

## Development

The Maven build covers seven modules. `core` defines the shared API,
`resolver` reads descriptors and resolves libraries, and `engine` schedules
and executes tasks. `bootstrap` connects these components for `cli` and `fx`.
`architecture-tests` checks the boundaries between modules.

- Run the test suite with `mvn clean verify`. Each module writes test reports to `target/surefire-reports/`.
- Run `mvn -Pcoverage,distribution clean verify` for JaCoCo reports under each covered module's `target/site/jacoco/` and the executable CLI.
- After a distribution build, run `python3 ci/stage.py` followed by `python3 ci/self_build.py` to rebuild MiniBuild with its own CLI and compare the results with Maven's build.

See the [packaging and Azure Pipelines guide](packaging/README.md) for
installer prerequisites and release instructions.

## License

MiniBuild is distributed under the [MIT License](LICENSE).
