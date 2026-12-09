"""Build and exercise the native application image before creating its installer."""

import os
from pathlib import Path
import shutil
import subprocess
import tempfile

from self_build import BUNDLE, build_sample


def make_image(work, version):
    app = work / "app"
    javafx = app / "javafx"
    javafx.mkdir(parents=True)
    shutil.copyfile(BUNDLE / "reference/fx.jar", app / "fx.jar")
    shutil.copyfile(BUNDLE / "minibuild-cli.jar", app / "minibuild-cli.jar")
    for module in ("base", "graphics", "controls"):
        jar, = (BUNDLE / "repo/org/openjfx" / f"javafx-{module}").glob("*/*.jar")
        shutil.copyfile(jar, javafx / f"javafx-{module}.jar")

    launcher = work / "cli.properties"
    launcher.write_text("main-jar=minibuild-cli.jar\n"
                        "main-class=org.example.minibuild.cli.MiniBuild\n"
                        "win-console=true\n", encoding="utf-8")
    # Retain bin/java for forked tests. The default jpackage runtime strips it.
    subprocess.run([
        "jpackage", "--type", "app-image", "--dest", work, "--name", "MiniBuild",
        "--app-version", version, "--input", app, "--main-jar", "fx.jar",
        "--main-class", "org.example.minibuild.fx.MiniBuildApp",
        "--java-options", "--module-path=$APPDIR/javafx",
        "--java-options", "--add-modules=javafx.controls",
        "--add-modules", "ALL-MODULE-PATH",
        "--jlink-options", "--strip-debug --no-man-pages --no-header-files",
        "--add-launcher", f"minibuild-cli={launcher}",
    ], check=True)
    return work / "MiniBuild"


def main():
    windows = os.name == "nt"
    kind = "msi" if windows else "deb"
    output = Path("target/release").resolve()
    output.mkdir(parents=True, exist_ok=True)
    # Windows Installer allows 8, 8 and 16 bits respectively.
    build = int(os.environ.get("BUILD_BUILDID", "1"))
    major, lower = divmod(build, 1 << 24)
    minor, patch = divmod(lower, 1 << 16)
    version = f"{major + 1}.{minor}.{patch}"
    with tempfile.TemporaryDirectory() as directory:
        work = Path(directory)
        image = make_image(work, version)
        cli = image / ("minibuild-cli.exe" if windows else "bin/minibuild-cli")
        build_sample([cli], work / "sample")
        options = (["--win-menu", "--win-shortcut", "--win-upgrade-uuid",
                    "4578c10a-9571-4d4d-ad28-11b90e05e773"] if windows else
                   ["--linux-shortcut", "--linux-package-name", "minibuild",
                    "--linux-package-deps", "libgtk-3-0 | libgtk-3-0t64"])
        subprocess.run(["jpackage", "--type", kind, "--dest", output, "--name", "MiniBuild",
                        "--app-image", image, "--app-version", version, *options], check=True)
    installer, = output.glob(f"*.{kind}")
    installer.replace(output / f"MiniBuild.{kind}")
    shutil.copyfile(BUNDLE / "minibuild-cli.jar", output / "minibuild-cli.jar")


if __name__ == "__main__":
    main()
