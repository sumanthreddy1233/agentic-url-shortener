"""Check freshly generated Maven reports without external Python dependencies."""

from pathlib import Path
import sys
import xml.etree.ElementTree as ET

REQUIRED = {
    "orchestrator-service": "dev.sdlc.orchestrator.WorkflowInfrastructureTest",
    "url-shortener-service": "dev.sdlc.urlshortener.LinkInfrastructureTest",
    "analytics-service": "dev.sdlc.analytics.AnalyticsInfrastructureTest",
}
MINIMUM = {"LINE": 80, "BRANCH": 60}


def inspect(target, required_suite):
    suites = set()
    total = 0
    for path in sorted((target / "surefire-reports").glob("TEST-*.xml")):
        suite = ET.parse(path).getroot()
        name = suite.attrib["name"]
        count = int(suite.attrib["tests"])
        if count <= 0 or count != len(suite.findall("testcase")):
            raise ValueError(f"{name} has an empty or incomplete test report")
        for outcome in ("skipped", "failures", "errors"):
            if int(suite.attrib[outcome]) != 0:
                raise ValueError(f"{name} reports {outcome}")
        suites.add(name)
        total += count
    if required_suite not in suites:
        raise ValueError(f"Missing integration suite {required_suite}")

    report = ET.parse(target / "site/jacoco/jacoco.xml").getroot()
    values = {}
    for metric, threshold in MINIMUM.items():
        counter = report.find(f"./counter[@type='{metric}']")
        if counter is None:
            raise ValueError(f"Missing {metric} coverage")
        covered = int(counter.attrib["covered"])
        missed = int(counter.attrib["missed"])
        if covered < 0 or missed < 0 or covered + missed == 0:
            raise ValueError(f"Invalid {metric} coverage")
        pct = 100 * covered / (covered + missed)
        if pct < threshold:
            raise ValueError(f"{metric} coverage {pct:.2f}% below {threshold}%")
        values[metric] = pct
    return total, values


def main():
    print("| Service | Passed | Line coverage | Branch coverage |")
    print("| --- | ---: | ---: | ---: |")
    failed = False
    for module, required in REQUIRED.items():
        try:
            passed, pct = inspect(Path(module) / "target", required)
            print(f"| {module} | {passed} | {pct['LINE']:.2f}% | {pct['BRANCH']:.2f}% |")
        except (OSError, ET.ParseError, ValueError, KeyError) as error:
            failed = True
            print(f"{module}: {error}", file=sys.stderr)
            print(f"| {module} | Failed | — | — |")
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
