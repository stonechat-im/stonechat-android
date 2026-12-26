# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""Prints the unit test task of every module with Stonechat's code or an edited Element file in it, one per line.

A file counts when its path names stonechat, or when it holds the STONECHAT mark that RULES.md asks for on every edit. So
the list follows the code, and nobody has to add a module by hand. Left out: modules without unit tests, and
features/networks/uitests, whose previews have a job of their own (stonechat-build.yml).
"""

import os
import subprocess
import sys


def git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout.splitlines()


def module_of(path):
    """The folder of the Gradle module that holds the file, or None for a file outside every module."""
    folder = os.path.dirname(path)
    while folder and not os.path.exists(os.path.join(folder, "build.gradle.kts")):
        folder = os.path.dirname(folder)
    return folder or None


def test_task(module):
    if module == "app":
        # The app comes in two flavours; Stonechat is the fdroid one.
        return "testFdroidDebugUnitTest"
    with open(os.path.join(module, "build.gradle.kts"), encoding="utf-8") as script:
        return "test" if "jvm-library" in script.read() else "testDebugUnitTest"


def main():
    files = set(git("grep", "-l", "STONECHAT"))
    files.update(path for path in git("ls-files") if "stonechat" in path.lower())
    edited = {module_of(path) for path in files}
    tested = {module_of(path) for path in git("ls-files", "*Test.kt") if "/src/test/" in path}
    modules = sorted(module for module in edited & tested if module and not module.endswith("/uitests"))
    if not modules:
        sys.exit("No module found: run this from the repository's root.")
    for module in modules:
        print(f":{module.replace('/', ':')}:{test_task(module)}")


if __name__ == "__main__":
    main()
