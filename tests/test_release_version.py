import unittest
from tools.release_version import next_version


class AutomaticReleaseVersionTests(unittest.TestCase):
    def test_first_release_needs_no_tag_or_version_input(self):
        self.assertEqual(next_version("1.2.0", [], 1), "1.2.1")

    def test_new_runs_have_distinct_versions_even_after_an_unpublished_failure(self):
        self.assertEqual(next_version("1.2.0", [], 20), "1.2.20")
        self.assertEqual(next_version("1.2.0", [], 21), "1.2.21")

    def test_published_tags_and_failed_drafts_are_reserved(self):
        self.assertEqual(next_version("1.2.0", ["v1.2.1", "v1.2.7"], 2), "1.2.8")

    def test_rerunning_a_published_version_automatically_moves_forward(self):
        self.assertEqual(next_version("1.2.0", ["v1.2.1"], 1), "1.2.2")

    def test_larger_historical_versions_and_counter_rollover(self):
        self.assertEqual(next_version("1.2.0", ["v4.9.999"], 1), "4.10.0")
        self.assertEqual(next_version("1.2.0", ["v1.999.999"], 1), "2.0.0")

    def test_unrelated_tags_do_not_break_a_release(self):
        self.assertEqual(next_version("1.2.0", ["latest", "android-test", "v2.0.0-beta"], 1), "1.2.1")

    def test_invalid_counter_or_exhausted_version_range_is_rejected(self):
        with self.assertRaises(ValueError):
            next_version("1.2.0", [], 0)
        with self.assertRaises(ValueError):
            next_version("1.2.0", ["v999.999.999"], 1)


if __name__ == "__main__":
    unittest.main()
