#!/usr/bin/env python3
"""Validate the production locator against the two original launcher APKs.

Usage: python tests/check_launcher_system_mask.py path/to/a12.apk path/to/a14.apk
The APK samples are not redistributed in the repository.
"""
import pathlib
import subprocess
import sys
import tempfile

root = pathlib.Path(__file__).resolve().parents[1]
source = root / 'app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherMaskLocator.java'
if len(sys.argv) != 3:
    raise SystemExit(__doc__)
with tempfile.TemporaryDirectory() as tmp:
    runner = pathlib.Path(tmp) / 'LocatorTest.java'
    runner.write_text('''
package com.lijinmu.arashi.xposed.hooks;
public class LocatorTest {
    public static void main(String[] args) throws Exception {
        var a12 = LauncherMaskLocator.find(args[0]);
        var a14 = LauncherMaskLocator.find(args[1]);
        if (!new LauncherMaskLocator.Target("d8.a0", "d8.z", "c").equals(a12))
            throw new AssertionError("7.13.0: " + a12);
        if (!new LauncherMaskLocator.Target("b8.s0", "b8.r0", "b").equals(a14))
            throw new AssertionError("9.1.2: " + a14);
        if (LauncherMaskLocator.find(args[0], args[1]) != null)
            throw new AssertionError("Ambiguous fingerprints must be rejected");
        System.out.println("Both launcher APK fingerprints and ambiguity rejection passed");
    }
}
''')
    subprocess.run(['javac', '-d', tmp, str(source), str(runner)], check=True)
    subprocess.run(['java', '-cp', tmp, 'com.lijinmu.arashi.xposed.hooks.LocatorTest', *sys.argv[1:]], check=True)
