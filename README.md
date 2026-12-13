# MiniBuild

MiniBuild is a Java build tool with a command-line interface and a JavaFX desktop application.
The five Maven modules share a synchronous build API and immutable events.

## Build

Use JDK 21 and Maven. Run this command from the repository root.

```sh
mvn clean verify
```

Run the shared contracts with `mvn -pl core test`. Use
`mvn -Pcoverage,distribution clean verify` to run the suite, generate per-module
JaCoCo reports under `target/site/jacoco/` and build an executable
`cli/target/minibuild-cli-*-all.jar`. The test suite uses isolated temporary
projects for compiler, forked JUnit, custom task and incremental build checks.

Azure Pipelines validates pushes and pull requests, rebuilds MiniBuild with
its own CLI and packages Linux and Windows installers. See
[Azure setup and release instructions](packaging/README.md) for the required
GitHub check, release credentials and local reproduction commands.

## Docker

Run these commands from the repository root with Docker Engine, BuildKit and
Docker Compose v2. The containers supply Maven 3.9.11 and JDK 21. On Linux,
set the host IDs in each shell so generated files belong to your user.
The defaults are 1000 for both IDs.

```sh
export LOCAL_UID="$(id -u)" LOCAL_GID="$(id -g)"
docker compose run --rm --build verify
```

The `verify` service runs `mvn clean verify` against the working tree, including
uncommitted changes. All five modules compile, including the JavaFX module.
Maven writes its dependency cache to `.minibuild/maven/` and test reports to
each module's `target/surefire-reports/`. For a faster test cycle, pass Maven
arguments, for example `docker compose run --rm verify -pl resolver -am test`.
Launch the JavaFX desktop window on the host as described below.

### Run the CLI with Docker

Build the CLI image after changing MiniBuild itself. The image build runs
the full Maven verification and prepares both sample JARs. The runtime uses
a full JDK for compilation and includes the standalone JUnit runner.

```sh
docker compose build cli
docker compose run --rm cli
docker compose run --rm cli inspect samples/four-module/minibuild.json /opt/minibuild/samples/local highest-version
docker compose run --rm cli build samples/four-module/minibuild.json /opt/minibuild/samples/local nearest-wins app:package
```

The default inspection selects `demo:text:1.0` for `app`. Highest-version
selects `2.0`. Repeat the build command to see cache hits. The working tree
is mounted at `/workspace`, so the sample's outputs and incremental cache
survive container removal. For your own project, pass its descriptor and
local artifact repository as paths relative to the repository root.
The Maven cache and MiniBuild's artifact repository use different layouts.

## Module ownership

| Path | Owner | Responsibility |
| --- | --- | --- |
| `core/` | All three | Shared contracts in `org.example.minibuild.core`. Review API changes with the owners of the affected callers. |
| `resolver/`, descriptor fixtures | Descriptor and resolution owner | Handwritten parser, local metadata, version comparison, ranges, exclusions, cycles, selected JARs and explanations. |
| `engine/` | Build engine owner | Planning, thread pool, SHA-256 cache, clean, compile, forked tests, packaging and custom tasks. |
| `cli/`, `fx/`, `packaging/`, Azure | Frontends and delivery owner | Command-line commands, JavaFX views, acceptance tests, installers, self-build verification and releases. |

The engine receives a `DescriptorReader` and a `DependencyResolver` through its
constructor. Both frontends call `BuildServices.create()` in the engine. This factory wires the JSON reader
and local resolver into `DefaultBuildService`.
The engine owner can use stub readers and resolvers. The frontends can exercise
their views and commands with a fake service and real event types.

## Descriptor and repository conventions

`minibuild.json` describes this repository. The four-module example is in
`samples/four-module/minibuild.json`. The root contains a `modules` array in
declaration order. Each module requires `name` and `directory`. Resolve the directory
relative to the descriptor's parent. `dependencies` and `customTasks` default to empty arrays.

| JSON form | Meaning |
| --- | --- |
| `{"module":"base"}` | Workspace module dependency. |
| `{"artifact":{"group":"demo","name":"text"},"version":"[1.0,2.0)"}` | Local library dependency with a version request. |
| `"exclusions":[{"group":"demo","name":"text"}]` | Optional field on either dependency form. Excludes the library below that edge. |
| `{"name":"generate","dependsOn":[{"module":"base","name":"compile"}],"command":["tool","arg"],"inputs":["schema.txt"],"outputs":["generated.txt"]}` | Custom task. The command is an argument vector. Run it in the module directory and resolve input and output paths there. |

The local repository uses `<group path>/<name>/<version>/<name>-<version>.jar`.
Dots in the group become directory separators. A sibling `dependencies.json`
holds a `dependencies` array of library requests. The sample has metadata for
`demo:text` versions `1.0` and `2.0`. To exercise resolution from the repository root, create two metadata-only
fixture JARs using JDK 21. Each command packages the adjacent metadata as a resource.
Run these commands on a fresh checkout before the first inspection.

```sh
jar --create --file samples/local/demo/text/1.0/text-1.0.jar -C samples/local/demo/text/1.0 dependencies.json
jar --create --file samples/local/demo/text/2.0/text-2.0.jar -C samples/local/demo/text/2.0 dependencies.json
```

After `mvn clean verify`, run the CLI from the repository root. This example uses
a POSIX shell and the default Maven repository. On Windows use the platform
classpath separator and the corresponding local paths.

```sh
cli_cp="cli/target/classes:engine/target/classes:resolver/target/classes:core/target/classes"
cli_cp="$cli_cp:$HOME/.m2/repository/org/junit/platform/junit-platform-console-standalone/1.11.4/junit-platform-console-standalone-1.11.4.jar"
java -cp "$cli_cp" org.example.minibuild.cli.MiniBuild inspect samples/four-module/minibuild.json samples/local nearest-wins
java -cp "$cli_cp" org.example.minibuild.cli.MiniBuild inspect samples/four-module/minibuild.json samples/local highest-version
java -cp "$cli_cp" org.example.minibuild.cli.MiniBuild build samples/four-module/minibuild.json samples/local nearest-wins app:package
```

The sample compiles four Java modules and runs a JUnit test in a separate JVM.
Its `sample.Main` entry point prints `Hello, MiniBuild!`.
MiniBuild writes classes to `target/minibuild/` and packages `target/<module>.jar`.
A build returns exit code 0 on success, 1 for project or task failure and 2 for invalid arguments.

## JavaFX dependency explorer

On a Linux or Windows desktop with JDK 21, Maven and Python 3, run these
commands from the repository root. On Windows use `python` for `python3`.

```sh
mvn -Pdistribution clean verify
python3 -B ci/run_fx.py
```

The launcher uses the Maven artifacts and the platform's JavaFX libraries.
Set `MAVEN_REPO` if your local Maven repository differs from `~/.m2/repository`.
It creates any missing sample JARs under `samples/local/demo/text` and opens
the four-module sample for inspection. It runs no build tasks until you click **Build**.

1. Expand a module to see its dependency paths. The conflict button cycles
   through conflicting libraries, counted once per consuming module and artifact.
2. Under `app`, select either occurrence of `demo:text`. **Why this version?**
   shows the selected JAR, the resolver's explanation and all requests.
   The outlined path identifies the row you clicked. **Omitted** means that
   version is absent from this module's effective classpath.
3. Switch from **Nearest wins** to **Highest version**. The view refreshes
   automatically. The selected version for `app` changes from 1.0 to 2.0.
   Inspect the separate `report` root to see why its own classpath stays at 2.0.
4. To inspect your own project, choose the descriptor and local repository,
   then click **Inspect**. **Build** opens **Build timeline** and refreshes
   **Dependencies** with the resolution used for that build.

### Inspect parallel work

1. Keep **Workers** at 2 and build the four-module sample. The chart uses
   one lane per worker that started a task. The shared horizontal axis measures
   elapsed time from the build request, including resolution and idle gaps.
   Blue bars are running, green bars succeeded and red bars failed.
2. When tasks overlap on different workers, **Show overlap** centers the chart
   on the longest overlapping pair after the build finishes. Use **+** and
   **−** to zoom, then scroll horizontally. Hover for exact task names, start
   offsets and durations. Very short tasks have a minimum two-pixel marker.
3. Click a bar or double-click a **Tasks** row to filter **Live log**. Choose
   **All tasks** to reset the filter. Turn off **Follow** to pause scrolling.
   Select a row and press Ctrl+C to copy its message with task and timing.
   The log keeps the latest 5,000 events. The task list retains every outcome.
4. Build again with unchanged inputs. The sample should report 12 skipped
   tasks. Skipped and blocked tasks have no start event, so their worker and
   duration are blank in **Tasks** and they occupy no time on the chart.
   Edit a source in `parser` to see `parser` and `app` rebuild while `base`
   and `report` stay cached. Changing the worker limit alone keeps caches valid.

Tree model tests run without a display. Azure's Test stage also runs the
JavaFX control tests on a virtual display. On a Linux desktop run
`mvn -pl fx -am -Dminibuild.uiTests=true test` or prefix it with
`xvfb-run -a` on a headless machine with Xvfb, xauth and GTK 3.

## Self-build and resolution

For a self-build, populate a separate local repository with JUnit Platform Console
Standalone 1.11.4 and the platform-specific JavaFX 21.0.5 controls, graphics and
base JARs using the layout above. Declare controls → graphics → base in the
corresponding metadata. Run the CLI with `build minibuild.json <repository>`.

Resolve each consuming module separately. Each range nominates the highest local
version that matches it. Nearest-wins uses the shortest path from the consuming
module, resolving equal depths by descriptor declaration order. Highest-version
uses numeric version comparison. The resolver returns the ordered external
classpath and a tree rooted at the consuming module. Keep losing requests and
their paths available for the conflict explanation. A rejected version contributes
no dependencies to the effective classpath.

Descriptor errors include the file and one-based line. Anchor a missing-field
error to the opening line of its object. The parser and version rules get their
test tables before their implementations.

## Build behavior

- A target identifies a module and a task, such as `app:package`. Build its
  prerequisites first. An empty list selects `package` in all modules. Run
  `clean` only when requested.
- Validate both input and output hashes before reporting a cache hit. A changed
  source invalidates its module and its dependents. A missing or altered output
  invalidates the cached result. Store build state under `.minibuild/`.
- A running task emits `Started`, any `LogLine` events, and one `Finished`.
  The worker and timestamps identify its timeline lane. A cache hit emits
  `Finished(SKIPPED)`. A failed prerequisite yields `Finished(BLOCKED)`.
  Finish every planned task exactly once. Workers send events to a synchronized
  per-build trace. JavaFX drains snapshots every 100 ms and once on completion.
- Return compile and test failures in `BuildResult`. The test action supplies
  JUnit on its test compilation and forked execution classpaths.

## Four-module acceptance fixture

| Action | Expected observation |
| --- | --- |
| Inspect `app` with nearest-wins | Its direct request for `demo:text:1.0` wins over `app → report → demo:text:2.0`. |
| Inspect `app` with highest-version | Version `2.0` wins. Both request paths appear in the explanation. |
| Build with two workers | After `base` is ready, `parser` and `report` can overlap. `app` waits for both. |
| Build again with the same inputs | All four modules are skipped. |
| Edit a source in `parser` and rebuild | `parser` and `app` rebuild. `base` and `report` are skipped. |
