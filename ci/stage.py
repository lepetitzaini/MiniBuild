"""Stage Maven outputs and the local repository needed for an offline self-build."""

import json
import os
from pathlib import Path
import shutil
import sys


def stage():
    output = Path("target/bundle")
    reference = output / "reference"
    reference.mkdir(parents=True, exist_ok=True)
    modules = json.loads(Path("minibuild.json").read_text(encoding="utf-8"))["modules"]
    versions = {}
    for module in modules:
        name = module["name"]
        target = Path(module["directory"]) / "target"
        jar, = [file for file in target.glob(f"minibuild-{name}-*.jar")
                if not file.name.endswith("-all.jar")]
        shutil.copyfile(jar, reference / f"{name}.jar")
        for edge in module["dependencies"]:
            if "artifact" in edge:
                versions[edge["artifact"]["name"]] = edge["version"]

    cli, = Path("cli/target").glob("minibuild-cli-*-all.jar")
    shutil.copyfile(cli, output / "minibuild-cli.jar")

    maven = Path(os.environ.get("MAVEN_REPO", Path.home() / ".m2/repository"))
    platform = {"linux": "linux", "win32": "win"}[sys.platform]
    javafx = versions["javafx-controls"]
    # Maven uses platform classifiers. MiniBuild expects unclassified JAR names
    # and reads the selected version's direct edges from dependencies.json.
    artifacts = [
        ("org.junit.platform", "junit-platform-console-standalone",
         versions["junit-platform-console-standalone"], "", []),
        ("org.openjfx", "javafx-base", javafx, f"-{platform}", []),
        ("org.openjfx", "javafx-graphics", javafx, f"-{platform}", ["javafx-base"]),
        ("org.openjfx", "javafx-controls", javafx, f"-{platform}", ["javafx-graphics"]),
    ]
    for group, name, version, suffix, dependencies in artifacts:
        relative = Path(*group.split(".")) / name / version
        destination = output / "repo" / relative
        destination.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(maven / relative / f"{name}-{version}{suffix}.jar",
                        destination / f"{name}-{version}.jar")
        edges = [{"name": dep, "group": group, "version": version} for dep in dependencies]
        (destination / "dependencies.json").write_text(
            json.dumps({"dependencies": edges}), encoding="utf-8")


if __name__ == "__main__":
    stage()
