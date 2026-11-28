"""Compile the real reflection helper and exercise JVM class-loader boundaries."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
with tempfile.TemporaryDirectory() as directory:
    subprocess.run(['javac', '-d', directory,
                    str(ROOT / 'app/src/main/java/com/lijinmu/arashi/xposed/Reflect.java'),
                    str(ROOT / 'tests/ReflectCheck.java')], check=True)
    subprocess.run(['java', '-cp', directory, 'ReflectCheck'], check=True)
