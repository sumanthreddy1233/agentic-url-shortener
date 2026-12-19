from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from verify_reports import inspect


class ReportChecks(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.target = Path(temp.name)
        self.tests = self.target / "surefire-reports/TEST-integration.xml"
        self.coverage = self.target / "site/jacoco/jacoco.xml"
        for path in (self.tests, self.coverage):
            path.parent.mkdir(parents=True)
        self.tests.write_text(
            '<testsuite name="Integration" tests="1" skipped="0" failures="0" errors="0">'
            '<testcase name="scenario"/></testsuite>'
        )
        self.coverage.write_text(
            '<report><counter type="LINE" covered="80" missed="20"/>'
            '<counter type="BRANCH" covered="60" missed="40"/></report>'
        )

    def test_exact_threshold_passes(self):
        self.assertEqual(inspect(self.target, "Integration"), (1, {"LINE": 80, "BRANCH": 60}))

    def test_missing_integration_suite_fails(self):
        with self.assertRaisesRegex(ValueError, "Missing integration"):
            inspect(self.target, "AnotherSuite")

    def test_skips_errors_and_failures_are_rejected(self):
        original = self.tests.read_text()
        for outcome in ("skipped", "errors", "failures"):
            with self.subTest(outcome=outcome):
                self.tests.write_text(original.replace(f'{outcome}="0"', f'{outcome}="1"'))
                with self.assertRaisesRegex(ValueError, outcome):
                    inspect(self.target, "Integration")

    def test_each_coverage_threshold_is_enforced(self):
        original = self.coverage.read_text()
        for metric, threshold in (("LINE", 80), ("BRANCH", 60)):
            with self.subTest(metric=metric):
                self.coverage.write_text(original.replace(f'covered="{threshold}"', 'covered="1"'))
                with self.assertRaisesRegex(ValueError, metric):
                    inspect(self.target, "Integration")

    def test_empty_coverage_is_rejected(self):
        self.coverage.write_text("<report/>")
        with self.assertRaisesRegex(ValueError, "Missing LINE"):
            inspect(self.target, "Integration")
