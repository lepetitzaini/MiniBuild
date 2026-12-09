"""Check Maven -> MiniBuild -> sample, in isolated workspaces without stale outputs."""

import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile

BUNDLE = Path("target/bundle").resolve()
BOOTSTRAP = ["java", "-jar", BUNDLE / "minibuild-cli.jar"]
REPO = BUNDLE / "repo"
SAMPLE_MODULES = ("base", "parser", "report", "app")


def capture(command, cwd):
    print("+", *command, flush=True)
    result = subprocess.run(command, cwd=cwd, text=True, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, timeout=300)
    print(result.stdout, flush=True)
    result.check_returncode()
    return result.stdout


def classes(jar):
    with ZipFile(jar) as archive:
        files = {n: archive.read(n) for n in archive.namelist() if n.endswith(".class")}
    if not files:
        raise RuntimeError(f"No compiled classes in {jar}")
    return files


def signatures(jar):
    # Maven emits synthetic classes for documentation-only package-info.java files.
    names = [n[:-6].replace("/", ".") for n in sorted(classes(jar))
             if not n.endswith("/package-info.class")]
    return subprocess.check_output(["javap", "-public", "-s", "-classpath", jar, *names], text=True)


def rebuild(root):
    descriptor = Path("minibuild.json")
    modules = json.loads(descriptor.read_text(encoding="utf-8"))["modules"]
    shutil.copy(descriptor, root)
    for module in modules:
        source = Path(module["directory"]) / "src"
        shutil.copytree(source, root / source)
    # The test suites load the checked-in descriptor and sources relative to each module.
    shutil.copytree("samples", root / "samples", ignore=shutil.ignore_patterns("target", ".minibuild", "*.jar"))
    log = capture([*BOOTSTRAP, "build", "minibuild.json", REPO], root)
    jars = []
    for module in modules:
        name = module["name"]
        jar = root / module["directory"] / "target" / f"{name}.jar"
        if f"{name}:package SUCCEEDED" not in log.splitlines():
            raise RuntimeError(f"Missing successful package task for {name}")
        # Compiler debug tables and Maven archive metadata can differ.
        if signatures(BUNDLE / "reference" / jar.name) != signatures(jar):
            raise RuntimeError(f"Maven and MiniBuild public APIs differ for {name}")
        jars.append(jar)
    junit, = REPO.glob("org/junit/platform/junit-platform-console-standalone/*/*.jar")
    return ["java", "-cp", os.pathsep.join(map(str, [*jars, junit])),
            "org.example.minibuild.cli.MiniBuild"]


def prepare_sample_jars(root):
    for metadata in root.glob("local/demo/text/*/dependencies.json"):
        jar = metadata.parent / f"text-{metadata.parent.name}.jar"
        if jar.exists():
            continue
        with ZipFile(jar, "x") as archive:
            archive.write(metadata, "dependencies.json")


def build_sample(cli, root):
    shutil.copytree("samples", root, ignore=shutil.ignore_patterns("target", ".minibuild", "*.jar"))
    prepare_sample_jars(root)
    inputs = ["four-module/minibuild.json", "local"]
    for policy, expected in [("nearest-wins", "1.0"), ("highest-version", "2.0")]:
        report = capture([*cli, "inspect", *inputs, policy], root)
        if f"app\n  demo:text:{expected}" not in report or "app -> report -> demo:text:2.0" not in report:
            raise RuntimeError(f"Unexpected conflict explanation for {policy}")
    capture([*cli, "build", *inputs], root)
    jars = [root / "four-module" / name / "target" / f"{name}.jar" for name in SAMPLE_MODULES]
    result = capture(["java", "-cp", os.pathsep.join(map(str, jars)), "sample.Main"], root)
    if result.strip() != "Hello, MiniBuild!":
        raise RuntimeError("Unexpected sample output")
    return [classes(jar) for jar in jars]


def main():
    with tempfile.TemporaryDirectory() as temp:
        root = Path(temp)
        rebuilt = rebuild(root)
        baseline = build_sample(BOOTSTRAP, root / "first")
        actual = build_sample(rebuilt, root / "second")
        if baseline != actual:
            raise RuntimeError("Sample class files differ between CLI generations")
        print("Self-build verified across all modules and both CLI generations.")


if __name__ == "__main__":
    main()
