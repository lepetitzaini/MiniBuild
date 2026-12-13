"""Verify that every module ran tests and stage a common source root for Azure."""

from pathlib import Path
import shutil
import xml.etree.ElementTree as ET


def main():
    covered = total = 0
    modules = [Path(entry.text) for entry in ET.parse("pom.xml").findall("{*}modules/{*}module")]
    if Path("architecture-tests") not in modules:
        raise SystemExit("Architecture tests are missing from the Maven reactor")
    for module in modules:
        reports = (module / "target/surefire-reports").glob("TEST-*.xml")
        suites = [ET.parse(report).getroot() for report in reports]
        executed = sum(int(s.get("tests")) - int(s.get("skipped", 0)) for s in suites)
        if executed == 0:
            raise SystemExit(f"No tests executed for {module}")
        # The architecture suite has no production classes to instrument.
        if module.name == "architecture-tests":
            if (module / "src/main").exists():
                raise SystemExit("Keep architecture-tests test-only")
            if executed != sum(int(s.get("tests")) for s in suites):
                raise SystemExit("Architecture tests must run without skips")
            print(f"{module}: {executed} tests (test-only module)")
            continue
        report = ET.parse(module / "target/site/jacoco/jacoco.xml")
        counter = report.find("counter[@type='LINE']")
        if counter is None or not int(counter.get("covered")):
            raise SystemExit(f"No line coverage recorded for {module}")
        hits = int(counter.get("covered"))
        lines = hits + int(counter.get("missed"))
        print(f"{module}: {executed} tests, {hits}/{lines} lines")
        covered += hits
        total += lines
        shutil.copytree(module / "src/main/java", "target/coverage-sources", dirs_exist_ok=True)
    print(f"Overall line coverage: {covered}/{total} ({covered / total:.2%})")


if __name__ == "__main__":
    main()
