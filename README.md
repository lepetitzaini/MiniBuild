# MiniBuild

MiniBuild is a Java build tool with a command-line interface and a JavaFX desktop application.
The initial Maven build compiles the shared API and runs its contract tests.

## Build

Use JDK 21 and Maven. Run this command from the repository root.

```sh
mvn clean verify
```

To run just the shared contract tests, use `mvn -pl core test`. Azure runs the full
verification on pushes and pull requests and publishes the JUnit results.

## Module ownership

| Path | Owner | Responsibility |
| --- | --- | --- |
| `core/` | All three | Shared contracts in `org.example.minibuild.core`. Review API changes with the owners of the affected callers. |
| `resolver/`, descriptor fixtures | Descriptor and resolution owner | Handwritten parser, local metadata, version comparison, ranges, exclusions, cycles, selected JARs and explanations. |
| `engine/` | Build engine owner | Planning, thread pool, SHA-256 cache, clean, compile, forked tests, packaging and custom tasks. |
| `cli/`, `fx/`, `packaging/`, Azure | Frontends and delivery owner | Command-line commands, JavaFX views, acceptance tests, installers, self-build verification and releases. |

The engine receives a `DescriptorReader` and a `DependencyResolver` through its
constructor. Both frontends wire these into the same `BuildService` implementation.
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
`demo:text` versions `1.0` and `2.0`. The acceptance-test owner supplies the
fixture JARs and module sources when connecting the first end-to-end build.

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
  Finish every planned task exactly once. JavaFX marshals worker events onto
  its application thread.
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

The engine owner covers incremental behavior with temporary-directory tests. The
delivery owner extends the Azure pipeline with coverage, a Maven-to-MiniBuild
self-build and sample comparison, Windows and Ubuntu packaging, and release jobs.
