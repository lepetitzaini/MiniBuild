"""Launch the desktop demo from the repository root after a distribution build."""

import os
from pathlib import Path
import subprocess

from self_build import BUNDLE, REPO, prepare_sample_jars
from stage import stage


def main():
    if not any(Path("cli/target").glob("minibuild-cli-*-all.jar")):
        raise SystemExit("Run mvn -Pdistribution clean verify from the repository root first.")
    stage()
    prepare_sample_jars(Path("samples"))
    javafx = sorted((REPO / "org/openjfx").glob("*/*/*.jar"))
    classpath = [BUNDLE / "reference/fx.jar", BUNDLE / "minibuild-cli.jar"]
    subprocess.run([
        "java", "--module-path", os.pathsep.join(map(str, javafx)),
        "--add-modules", "javafx.controls", "-cp", os.pathsep.join(map(str, classpath)),
        "org.example.minibuild.fx.MiniBuildApp",
    ], check=True)


if __name__ == "__main__":
    main()
