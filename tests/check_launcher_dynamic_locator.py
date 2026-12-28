"""Validate the fail-closed Quickstep DEX locator against supplied launcher APKs.

Usage: python3 tests/check_launcher_dynamic_locator.py <launcher.apk> [launcher.apk ...]
"""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
if len(sys.argv) < 2:
    raise SystemExit("usage: check_launcher_dynamic_locator.py <launcher.apk> [launcher.apk ...]")

probe = r'''
package com.lijinmu.arashi.xposed.hooks;
public final class LocatorProbe {
  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
  private static void check(String path) throws Exception {
    LauncherMaskLocator.Features found = LauncherMaskLocator.findFeatures(path);
    require(found.mask() != null, "missing native icon-mask target");
    require(!found.renderers().isEmpty(), "missing icon renderers");
    require(found.folder() != null, "missing folder background target");
    require(found.wallpaperSnapshot() != null && found.wallpaperCaller() != null,
        "missing wallpaper coroutine targets");
    require(found.itemTypeOwner() != null && found.itemTypeField() != null,
        "missing item-type target");
    require(found.iconMenu() != null, "missing workspace app-menu listener target");
    require(!found.iconMenu().itemOwner().isEmpty(), "missing app model owner");
    require(!found.iconMenu().dragOwner().isEmpty() && !found.iconMenu().dragMethod().isEmpty(),
        "missing native drag entry target");
    require(!found.iconMenu().dragOptionsOwner().isEmpty(), "missing drag options type");
    require(found.iconMenu().preDragField() == null || !found.iconMenu().preDragField().isEmpty(),
        "invalid native pre-drag condition");
    boolean hasPrimary = false;
    for (LauncherMaskLocator.Renderer renderer : found.renderers()) {
      require(renderer.owner().indexOf('.') > 0 && !renderer.drawMethod().isEmpty(),
          "incomplete renderer target");
      if (renderer.primary()) {
        hasPrimary = true;
        require(renderer.paintField() != null && !renderer.paintField().isEmpty(),
            "primary renderer has no paint field");
      }
    }
    require(hasPrimary, "missing primary renderer");
    System.out.println("dynamic launcher locator passed: " + path + " -> " + found.iconMenu());
  }
  public static void main(String[] paths) throws Exception {
    for (String path : paths) check(path);
  }
}
'''

with tempfile.TemporaryDirectory(prefix="arashi-dex-locator-") as directory:
    work = Path(directory)
    source = work / "com/lijinmu/arashi/xposed/hooks/LocatorProbe.java"
    source.parent.mkdir(parents=True)
    source.write_text(probe)
    compiler = [shutil.which("javac")] if shutil.which("javac") else ["java", "com.sun.tools.javac.Main"]
    subprocess.run(compiler + ["-d", directory, str(source), str(ROOT /
        "app/src/main/java/com/lijinmu/arashi/xposed/hooks/LauncherMaskLocator.java")], check=True)
    for apk in sys.argv[1:]:
        if not Path(apk).is_file():
            raise SystemExit(f"APK does not exist: {apk}")
    subprocess.run(["java", "-cp", directory,
                    "com.lijinmu.arashi.xposed.hooks.LocatorProbe", *sys.argv[1:]], check=True)
