"""Summarize Gradle JUnit XML without replaying application logs or full stack traces."""

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def report(gradle_status):
    failures = []
    missing = False
    print("### JVM & Server tests\n")
    for module, task in (("core", "jvmTest"), ("server", "test"), ("app/shared", "jvmTest")):
        directory = Path(module) / "build/test-results" / task
        reports = sorted(directory.glob("TEST-*.xml"))
        if not reports:
            missing = True
            print(f"    {module}: no test report generated")
            continue

        total = skipped = failed = 0
        for path in reports:
            suite = ET.parse(path).getroot()
            total += int(suite.attrib["tests"])
            skipped += int(suite.get("skipped", 0))
            failed += int(suite.get("failures", 0)) + int(suite.get("errors", 0))
            for case in suite.iterfind("testcase"):
                for error in case.findall("failure") + case.findall("error"):
                    test_class = re.escape(case.get("classname", ""))
                    location = re.search(rf"at {test_class}[.$].*?\(([^()]+:\d+)\)", error.text or "")
                    source = f" ({location[1]})" if location else ""
                    message = error.get("message") or error.get("type") or "Test failed"
                    failures.append(
                        f"    {module}: {case.get('classname')} > {case.get('name')}{source}\n"
                        f"      {' '.join(message.split())[:500]}"
                    )
        print(f"    {module}: {total - skipped - failed} passed, {failed} failed, {skipped} skipped")

    if failures:
        print("\n### Failed tests\n")
        print("\n\n".join(failures))

    # Settings, dependency and compilation failures may leave no JUnit XML.
    if gradle_status and (missing or not failures):
        sys.stderr.write(sys.stdin.read())
    return gradle_status or int(missing or bool(failures))


if __name__ == "__main__":
    sys.exit(report(int(sys.argv[1])))
